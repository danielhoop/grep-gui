package com.example.grepandroidapp;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.ContentValues;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.UnderlineSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class MainActivity extends Activity {
    private static final int REQUEST_OPEN_TREE = 1001;
    private static final String SETTING_TREE_URI = "tree_uri";
    private static final String SETTING_DARK_MODE = "dark_mode";
    private static final String SETTING_SEARCH_TEXT = "search_text";
    private static final String SETTING_FILE_PATTERN = "file_pattern";
    private static final String SETTING_CONTEXT_BEFORE = "context_before";
    private static final String SETTING_CONTEXT_AFTER = "context_after";
    private static final String SETTING_REGEX = "regex";
    private static final String SETTING_IGNORE_CASE = "ignore_case";
    private static final String SETTING_WHOLE_WORD = "whole_word";
    private static final String DEFAULT_FILE_PATTERN = "*.txt";
    private static final String DEFAULT_CONTEXT_BEFORE = "2";
    private static final String DEFAULT_CONTEXT_AFTER = "2";
    private static final int RESULT_RENDER_BATCH_SIZE = 25;
    private static final long CONTENT_CACHE_LIMIT_BYTES = 50L * 1024L * 1024L;

    private SettingsDatabase settingsDatabase;
    private Map<String, String> savedSettings;
    private final ExecutorService searchExecutor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private LinearLayout rootView;
    private LinearLayout headerRow;
    private LinearLayout actionsRow;
    private LinearLayout optionsColumn;
    private LinearLayout resultsContainer;
    private EditText searchInput;
    private EditText filePatternInput;
    private TextView filePatternHelpButton;
    private EditText beforeContextInput;
    private EditText afterContextInput;
    private CheckBox regexCheckbox;
    private CheckBox ignoreCaseCheckbox;
    private CheckBox wholeWordCheckbox;
    private TextView statusView;
    private TextView searchLabelView;
    private TextView filePatternLabelView;
    private TextView beforeContextLabelView;
    private TextView afterContextLabelView;
    private TextView selectedFolderView;
    private TextView titleView;
    private TextView modeIconView;
    private Switch modeSwitch;
    private ImageButton chooseFolderButton;
    private Button searchButton;
    private Button cancelSearchButton;
    private Button clearCacheButton;
    private Uri selectedTreeUri;
    private boolean darkMode;
    private boolean searchInProgress;
    private int displayedResultCount;
    private int displayedMatchCount;
    private SearchSession activeSearch;
    private Future<?> activeSearchTask;
    private final FolderCache folderCache = new FolderCache(CONTENT_CACHE_LIMIT_BYTES);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settingsDatabase = new SettingsDatabase(this);
        savedSettings = settingsDatabase.readAll();
        darkMode = getSavedBoolean(SETTING_DARK_MODE, true);
        selectedTreeUri = restorePersistedTreeUri();
        setContentView(createContentView());
        installSettingPersistence();
        applyThemeColors();
        searchInput.requestFocus();
        searchInput.setSelection(searchInput.length());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_OPEN_TREE || resultCode != RESULT_OK || data == null) {
            return;
        }

        selectedTreeUri = data.getData();
        if (selectedTreeUri == null) {
            return;
        }

        int flags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
        getContentResolver().takePersistableUriPermission(selectedTreeUri, flags);
        saveSetting(SETTING_TREE_URI, selectedTreeUri.toString());
        updateSelectedFolderText();
        searchSelectedTree();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            View focusedView = getCurrentFocus();
            if (focusedView instanceof EditText && !isTouchInsideView(event, focusedView)) {
                hideKeyboard(focusedView);
                focusedView.clearFocus();
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private View createContentView() {
        rootView = new LinearLayout(this);
        rootView.setOrientation(LinearLayout.VERTICAL);
        rootView.setPadding(dp(20), dp(20), dp(20), dp(12));

        headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        titleView = new TextView(this);
        titleView.setText("Grep");
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextSize(26);
        headerRow.addView(titleView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        modeSwitch = new Switch(this);
        modeSwitch.setChecked(!darkMode);
        modeSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            darkMode = !isChecked;
            saveSetting(SETTING_DARK_MODE, Boolean.toString(darkMode));
            applyThemeColors();
        });
        headerRow.addView(modeSwitch);

        modeIconView = new TextView(this);
        modeIconView.setTextSize(24);
        modeIconView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(32), dp(40));
        iconParams.setMargins(dp(6), 0, 0, 0);
        headerRow.addView(modeIconView, iconParams);
        rootView.addView(headerRow);

        searchLabelView = createFieldLabel("Search text");
        LinearLayout.LayoutParams searchLabelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        searchLabelParams.setMargins(0, dp(14), 0, dp(3));
        rootView.addView(searchLabelView, searchLabelParams);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setText(getSavedString(SETTING_SEARCH_TEXT, ""));
        searchInput.setHint("Search text or pattern");
        searchInput.setTextSize(16);
        searchInput.setSelectAllOnFocus(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                hideKeyboard(view);
                searchSelectedTree();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams searchInputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        searchInputParams.setMargins(0, 0, 0, dp(8));
        rootView.addView(searchInput, searchInputParams);

        filePatternLabelView = createFieldLabel("File endings");
        rootView.addView(filePatternLabelView);

        LinearLayout filePatternRow = new LinearLayout(this);
        filePatternRow.setOrientation(LinearLayout.HORIZONTAL);
        filePatternRow.setGravity(Gravity.CENTER_VERTICAL);

        filePatternInput = new EditText(this);
        filePatternInput.setSingleLine(true);
        filePatternInput.setText(getSavedString(SETTING_FILE_PATTERN, DEFAULT_FILE_PATTERN));
        filePatternInput.setHint("*.htm, *.html, *.jsp, *.asp");
        filePatternInput.setTextSize(13);
        filePatternInput.setMinHeight(dp(40));
        filePatternInput.setPadding(dp(8), 0, dp(8), 0);
        filePatternInput.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams fileInputParams = new LinearLayout.LayoutParams(
                0,
                dp(42),
                1
        );
        filePatternRow.addView(filePatternInput, fileInputParams);

        filePatternHelpButton = new TextView(this);
        filePatternHelpButton.setText("?");
        filePatternHelpButton.setTextSize(16);
        filePatternHelpButton.setGravity(Gravity.CENTER);
        filePatternHelpButton.setClickable(true);
        filePatternHelpButton.setFocusable(true);
        filePatternHelpButton.setContentDescription("File endings help");
        filePatternHelpButton.setOnClickListener(v -> showFilePatternHelp());
        LinearLayout.LayoutParams helpButtonParams = new LinearLayout.LayoutParams(dp(42), dp(42));
        helpButtonParams.setMargins(dp(6), 0, 0, 0);
        filePatternRow.addView(filePatternHelpButton, helpButtonParams);

        LinearLayout.LayoutParams filePatternRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        filePatternRowParams.setMargins(0, 0, 0, dp(8));
        rootView.addView(filePatternRow, filePatternRowParams);

        LinearLayout contextRow = new LinearLayout(this);
        contextRow.setOrientation(LinearLayout.HORIZONTAL);
        contextRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout beforeColumn = new LinearLayout(this);
        beforeColumn.setOrientation(LinearLayout.VERTICAL);
        beforeContextLabelView = createFieldLabel("Lines before match");
        beforeColumn.addView(beforeContextLabelView);
        beforeContextInput = createIntegerInput(getSavedString(SETTING_CONTEXT_BEFORE, DEFAULT_CONTEXT_BEFORE));
        beforeColumn.addView(beforeContextInput, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
        ));
        contextRow.addView(beforeColumn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout afterColumn = new LinearLayout(this);
        afterColumn.setOrientation(LinearLayout.VERTICAL);
        afterContextLabelView = createFieldLabel("Lines after match");
        afterColumn.addView(afterContextLabelView);
        afterContextInput = createIntegerInput(getSavedString(SETTING_CONTEXT_AFTER, DEFAULT_CONTEXT_AFTER));
        afterColumn.addView(afterContextInput, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
        ));
        LinearLayout.LayoutParams afterColumnParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        afterColumnParams.setMargins(dp(10), 0, 0, 0);
        contextRow.addView(afterColumn, afterColumnParams);

        LinearLayout.LayoutParams contextRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        contextRowParams.setMargins(0, 0, 0, dp(6));
        rootView.addView(contextRow, contextRowParams);

        optionsColumn = new LinearLayout(this);
        optionsColumn.setOrientation(LinearLayout.HORIZONTAL);
        optionsColumn.setGravity(Gravity.CENTER_VERTICAL);

        regexCheckbox = createOptionCheckbox("Regex");
        regexCheckbox.setChecked(getSavedBoolean(SETTING_REGEX, false));
        optionsColumn.addView(regexCheckbox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        ignoreCaseCheckbox = createOptionCheckbox("Ignore case");
        ignoreCaseCheckbox.setChecked(getSavedBoolean(SETTING_IGNORE_CASE, false));
        optionsColumn.addView(ignoreCaseCheckbox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        wholeWordCheckbox = createOptionCheckbox("Whole word");
        wholeWordCheckbox.setChecked(getSavedBoolean(SETTING_WHOLE_WORD, false));
        optionsColumn.addView(wholeWordCheckbox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        rootView.addView(optionsColumn);

        actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        actionsParams.setMargins(0, dp(6), 0, 0);

        chooseFolderButton = new ImageButton(this);
        chooseFolderButton.setImageResource(R.drawable.ic_folder);
        chooseFolderButton.setContentDescription("Choose folder");
        chooseFolderButton.setBackgroundColor(Color.TRANSPARENT);
        chooseFolderButton.setOnClickListener(v -> openFolderPicker());
        actionsRow.addView(chooseFolderButton, new LinearLayout.LayoutParams(dp(42), dp(42)));

        clearCacheButton = new Button(this);
        clearCacheButton.setText("Cache");
        clearCacheButton.setAllCaps(false);
        clearCacheButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_delete, 0, 0, 0);
        clearCacheButton.setCompoundDrawablePadding(dp(4));
        clearCacheButton.setOnClickListener(v -> clearFolderCache());
        LinearLayout.LayoutParams clearCacheParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        clearCacheParams.setMargins(dp(4), 0, 0, 0);
        actionsRow.addView(clearCacheButton, clearCacheParams);

        searchButton = new Button(this);
        searchButton.setText("Search");
        searchButton.setAllCaps(false);
        searchButton.setOnClickListener(v -> searchSelectedTree());
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        searchParams.setMargins(dp(8), 0, 0, 0);
        actionsRow.addView(searchButton, searchParams);

        cancelSearchButton = new Button(this);
        cancelSearchButton.setText("Cancel");
        cancelSearchButton.setAllCaps(false);
        cancelSearchButton.setVisibility(View.GONE);
        cancelSearchButton.setOnClickListener(v -> cancelActiveSearch(true));
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cancelParams.setMargins(dp(8), 0, 0, 0);
        actionsRow.addView(cancelSearchButton, cancelParams);
        rootView.addView(actionsRow, actionsParams);

        selectedFolderView = new TextView(this);
        selectedFolderView.setTextSize(12);
        selectedFolderView.setPadding(0, dp(2), 0, 0);
        updateSelectedFolderText();
        rootView.addView(selectedFolderView);

        statusView = new TextView(this);
        statusView.setText("Choose a folder containing matching files.");
        statusView.setTextSize(14);
        statusView.setPadding(0, dp(16), 0, dp(8));
        rootView.addView(statusView);

        ScrollView scrollView = new ScrollView(this);
        resultsContainer = new LinearLayout(this);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(resultsContainer);
        rootView.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1
        ));

        return rootView;
    }

    private TextView createFieldLabel(String label) {
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextSize(12);
        labelView.setTypeface(Typeface.DEFAULT_BOLD);
        labelView.setPadding(0, 0, 0, 0);
        return labelView;
    }

    private EditText createIntegerInput(String value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(value);
        input.setTextSize(13);
        input.setSelectAllOnFocus(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setMinHeight(dp(40));
        input.setPadding(dp(8), 0, dp(8), 0);
        return input;
    }

    private CheckBox createOptionCheckbox(String label) {
        CheckBox checkbox = new CheckBox(this);
        checkbox.setText(label);
        checkbox.setTextSize(14);
        checkbox.setMinHeight(dp(34));
        checkbox.setPadding(0, 0, 0, 0);
        return checkbox;
    }

    private Uri restorePersistedTreeUri() {
        String savedUri = getSavedString(SETTING_TREE_URI, null);
        if (savedUri == null) {
            return null;
        }

        Uri uri = Uri.parse(savedUri);
        for (UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            if (permission.isReadPermission() && permission.getUri().equals(uri)) {
                return uri;
            }
        }

        saveSetting(SETTING_TREE_URI, null);
        return null;
    }

    private void openFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_OPEN_TREE);
    }

    private void hideKeyboard(View view) {
        InputMethodManager inputMethodManager = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (inputMethodManager != null) {
            inputMethodManager.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void showFilePatternHelp() {
        TextView helpView = new TextView(this);
        helpView.setText("Use comma-separated wildcard patterns.\n"
                + "* matches any number of characters.\n\n"
                + "All file types: *.*\n"
                + "One file type: *.txt\n"
                + "Two file types: *.txt, *.md\n"
                + "Specific filename: col*rs.txt");
        helpView.setTextSize(14);
        helpView.setTextColor(darkMode ? Color.rgb(242, 244, 247) : Color.rgb(25, 25, 25));
        helpView.setPadding(dp(14), dp(12), dp(14), dp(12));

        int popupWidth = Math.min(dp(320), getResources().getDisplayMetrics().widthPixels - dp(40));
        PopupWindow popup = new PopupWindow(
                helpView,
                popupWidth,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                true
        );
        popup.setBackgroundDrawable(new ColorDrawable(darkMode ? Color.rgb(34, 38, 44) : Color.WHITE));
        popup.setElevation(dp(8));
        popup.setOutsideTouchable(true);
        popup.showAsDropDown(filePatternHelpButton, -popupWidth + filePatternHelpButton.getWidth(), dp(4));
    }

    private boolean isTouchInsideView(MotionEvent event, View view) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return event.getRawX() >= location[0]
                && event.getRawX() <= location[0] + view.getWidth()
                && event.getRawY() >= location[1]
                && event.getRawY() <= location[1] + view.getHeight();
    }

    private void updateSelectedFolderText() {
        if (selectedFolderView == null) {
            return;
        }
        if (selectedTreeUri == null) {
            selectedFolderView.setText("No folder selected.");
            return;
        }
        try {
            String documentId = DocumentsContract.getTreeDocumentId(selectedTreeUri);
            int separator = documentId.indexOf(':');
            String path = separator >= 0 ? documentId.substring(separator + 1) : documentId;
            selectedFolderView.setText("Folder: /" + path);
        } catch (IllegalArgumentException e) {
            selectedFolderView.setText("Folder: " + selectedTreeUri);
        }
    }

    private void searchSelectedTree() {
        if (selectedTreeUri == null) {
            Toast.makeText(this, "Choose a folder first.", Toast.LENGTH_SHORT).show();
            return;
        }

        SearchMatcher matcher = createMatcher();
        if (matcher == null) {
            return;
        }

        FileNameMatcher fileNameMatcher = createFileNameMatcher();
        if (fileNameMatcher == null) {
            return;
        }

        Integer beforeContext = parseContextLineCount(beforeContextInput, "Lines before match");
        if (beforeContext == null) {
            return;
        }

        Integer afterContext = parseContextLineCount(afterContextInput, "Lines after match");
        if (afterContext == null) {
            return;
        }

        cancelActiveSearch(false);
        Uri treeUri = selectedTreeUri;
        String filePatternSignature = filePatternInput.getText().toString().trim();
        boolean buildFileIndex = folderCache.prepare(treeUri, filePatternSignature, fileNameMatcher);
        resultsContainer.removeAllViews();
        displayedResultCount = 0;
        displayedMatchCount = 0;
        searchInProgress = true;
        chooseFolderButton.setEnabled(false);
        searchButton.setEnabled(true);
        cancelSearchButton.setVisibility(View.VISIBLE);
        statusView.setText("Searching...");

        SearchSession session = new SearchSession();
        activeSearch = session;
        activeSearchTask = searchExecutor.submit(() -> runSearch(
                session,
                treeUri,
                matcher,
                fileNameMatcher,
                beforeContext,
                afterContext,
                buildFileIndex,
                filePatternSignature
        ));
    }

    private void runSearch(
            SearchSession session,
            Uri treeUri,
            SearchMatcher matcher,
            FileNameMatcher fileNameMatcher,
            int beforeContext,
            int afterContext,
            boolean buildFileIndex,
            String filePatternSignature
    ) {
        List<SearchResult> results = new ArrayList<>();
        AtomicInteger scannedFiles = new AtomicInteger();
        try {
            if (buildFileIndex) {
                String rootDocumentId = DocumentsContract.getTreeDocumentId(treeUri);
                searchDocumentTree(session, treeUri, rootDocumentId, "", matcher, fileNameMatcher, beforeContext, afterContext, results, scannedFiles);
                if (!isSearchCancelled(session)) {
                    folderCache.markIndexComplete(treeUri, filePatternSignature);
                }
            } else {
                searchCachedFiles(session, matcher, beforeContext, afterContext, results, scannedFiles);
            }
            if (!isSearchCancelled(session)) {
                mainHandler.post(() -> finishSearch(session, null));
            }
        } catch (Exception e) {
            if (!isSearchCancelled(session)) {
                mainHandler.post(() -> finishSearch(session, e));
            }
        }
    }

    private void finishSearch(SearchSession session, Exception error) {
        if (isFinishing() || isDestroyed() || activeSearch != session) {
            return;
        }
        if (error != null) {
            completeSearch(session);
            statusView.setText("Search failed: " + error.getMessage());
            return;
        }
        statusView.setText(displayedResultCount == 0
                ? "No matches found."
                : "Text was found " + displayedMatchCount + " times:");
        completeSearch(session);
    }

    private SearchMatcher createMatcher() {
        String query = searchInput.getText().toString();
        if (query.isEmpty()) {
            statusView.setText("Enter a search string.");
            return null;
        }

        boolean ignoreCase = ignoreCaseCheckbox.isChecked();
        boolean wholeWord = wholeWordCheckbox.isChecked();
        int flags = ignoreCase ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
        String patternText = regexCheckbox.isChecked() ? query : Pattern.quote(query);
        if (wholeWord) {
            patternText = "(?<!\\w)(?:" + patternText + ")(?!\\w)";
        }

        try {
            Pattern pattern = Pattern.compile(patternText, flags);
            return line -> findMatchRanges(pattern, line);
        } catch (PatternSyntaxException e) {
            statusView.setText("Invalid regex: " + e.getDescription());
            return null;
        }
    }

    private List<MatchRange> findMatchRanges(Pattern pattern, String line) {
        List<MatchRange> ranges = new ArrayList<>();
        java.util.regex.Matcher matcher = pattern.matcher(line);
        while (matcher.find()) {
            if (matcher.start() == matcher.end()) {
                continue;
            }
            ranges.add(new MatchRange(matcher.start(), matcher.end()));
        }
        return ranges;
    }

    private Integer parseContextLineCount(EditText input, String label) {
        String value = input.getText().toString().trim();
        if (value.isEmpty()) {
            statusView.setText(label + " is required.");
            return null;
        }

        try {
            int parsedValue = Integer.parseInt(value);
            if (parsedValue < 0) {
                statusView.setText(label + " must be zero or greater.");
                return null;
            }
            return parsedValue;
        } catch (NumberFormatException e) {
            statusView.setText(label + " must be a whole number.");
            return null;
        }
    }
    private FileNameMatcher createFileNameMatcher() {
        String input = filePatternInput.getText().toString().trim();
        if (input.isEmpty()) {
            statusView.setText("Enter at least one file pattern.");
            return null;
        }

        String[] rawPatterns = input.split(",");
        List<Pattern> patterns = new ArrayList<>();
        for (String rawPattern : rawPatterns) {
            String trimmed = rawPattern.trim();
            if (!trimmed.isEmpty()) {
                patterns.add(Pattern.compile(globToRegex(trimmed), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
            }
        }

        if (patterns.isEmpty()) {
            statusView.setText("Enter at least one file pattern.");
            return null;
        }

        return fileName -> {
            for (Pattern pattern : patterns) {
                if (pattern.matcher(fileName).matches()) {
                    return true;
                }
            }
            return false;
        };
    }

    private String globToRegex(String glob) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                regex.append(".*");
            } else if ("\\.[]{}()+-^$?|".indexOf(c) >= 0) {
                regex.append('\\').append(c);
            } else {
                regex.append(c);
            }
        }
        regex.append('$');
        return regex.toString();
    }

    private void searchDocumentTree(
            SearchSession session,
            Uri treeUri,
            String parentDocumentId,
            String relativeParentPath,
            SearchMatcher matcher,
            FileNameMatcher fileNameMatcher,
            int beforeContext,
            int afterContext,
            List<SearchResult> results,
            AtomicInteger scannedFiles
    ) {
        if (isSearchCancelled(session)) {
            return;
        }
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                parentDocumentId
        );
        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        try (Cursor cursor = getContentResolver().query(childrenUri, projection, null, null, null)) {
            if (cursor == null) {
                return;
            }

            while (cursor.moveToNext()) {
                if (isSearchCancelled(session)) {
                    return;
                }
                String documentId = cursor.getString(0);
                String displayName = cursor.getString(1);
                String mimeType = cursor.getString(2);
                String relativePath = relativeParentPath.isEmpty()
                        ? displayName
                        : relativeParentPath + "/" + displayName;

                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType)) {
                    searchDocumentTree(session, treeUri, documentId, relativePath, matcher, fileNameMatcher, beforeContext, afterContext, results, scannedFiles);
                } else if (displayName != null && fileNameMatcher.matches(displayName)) {
                    Uri documentUri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            documentId
                    );
                    CachedFile cachedFile = folderCache.getOrAddFile(documentUri, displayName, relativePath);
                    int resultStartIndex = results.size();
                    searchCachedFile(session, cachedFile, matcher, beforeContext, afterContext, results);
                    publishNewResults(session, results, resultStartIndex);
                    int count = scannedFiles.incrementAndGet();
                    if (count % 25 == 0) {
                        mainHandler.post(() -> {
                            if (activeSearch == session && !session.cancelled) {
                                statusView.setText("Searching... " + count + " files scanned.");
                            }
                        });
                    }
                }
            }
        }
    }

    private void searchCachedFiles(
            SearchSession session,
            SearchMatcher matcher,
            int beforeContext,
            int afterContext,
            List<SearchResult> results,
            AtomicInteger scannedFiles
    ) {
        for (CachedFile cachedFile : folderCache.getIndexedFiles()) {
            if (isSearchCancelled(session)) {
                return;
            }
            int resultStartIndex = results.size();
            searchCachedFile(session, cachedFile, matcher, beforeContext, afterContext, results);
            publishNewResults(session, results, resultStartIndex);
            int count = scannedFiles.incrementAndGet();
            if (count % 25 == 0) {
                mainHandler.post(() -> {
                    if (activeSearch == session && !session.cancelled) {
                        statusView.setText("Searching cached index... " + count + " files searched.");
                    }
                });
            }
        }
    }

    private void publishNewResults(SearchSession session, List<SearchResult> results, int startIndex) {
        for (int index = startIndex; index < results.size(); index += RESULT_RENDER_BATCH_SIZE) {
            int endIndex = Math.min(index + RESULT_RENDER_BATCH_SIZE, results.size());
            List<SearchResult> batch = new ArrayList<>(results.subList(index, endIndex));
            mainHandler.post(() -> showResultBatch(session, batch));
        }
    }

    private void searchCachedFile(SearchSession session, CachedFile cachedFile, SearchMatcher matcher, int beforeContext, int afterContext, List<SearchResult> results) {
        List<String> lines = folderCache.getContent(cachedFile);
        if (lines == null) {
            lines = readFileLines(session, cachedFile.uri);
            if (lines == null || isSearchCancelled(session)) {
                return;
            }
            folderCache.cacheContent(cachedFile, lines);
        }

        if (isSearchCancelled(session)) {
            return;
        }
        {
            int currentStart = -1;
            int currentEnd = -1;
            List<MatchLine> currentMatches = new ArrayList<>();

            for (int i = 0; i < lines.size(); i++) {
                if (isSearchCancelled(session)) {
                    return;
                }
                List<MatchRange> ranges = matcher.findMatches(lines.get(i));
                if (ranges.isEmpty()) {
                    continue;
                }

                int start = Math.max(0, i - beforeContext);
                int end = Math.min(lines.size() - 1, i + afterContext);
                if (currentStart == -1) {
                    currentStart = start;
                    currentEnd = end;
                } else if (start <= currentEnd + 1) {
                    currentEnd = Math.max(currentEnd, end);
                } else {
                    addMergedResult(lines, currentStart, currentEnd, currentMatches, cachedFile.fileName, cachedFile.relativePath, cachedFile.uri, results);
                    currentStart = start;
                    currentEnd = end;
                    currentMatches.clear();
                }
                currentMatches.add(new MatchLine(i, ranges));
            }

            if (currentStart != -1) {
                addMergedResult(lines, currentStart, currentEnd, currentMatches, cachedFile.fileName, cachedFile.relativePath, cachedFile.uri, results);
            }
        }
    }

    private List<String> readFileLines(SearchSession session, Uri documentUri) {
        ContentResolver resolver = getContentResolver();
        try (InputStream inputStream = resolver.openInputStream(documentUri)) {
            if (inputStream == null) {
                return null;
            }
            return readLines(inputStream, session);
        } catch (IOException ignored) {
            return null;
        }
    }

    private void addMergedResult(
            List<String> lines,
            int start,
            int end,
            List<MatchLine> matchedLines,
            String fileName,
            String relativePath,
            Uri documentUri,
            List<SearchResult> results
    ) {
        StringBuilder snippet = new StringBuilder();
        List<MatchRange> snippetRanges = new ArrayList<>();
        for (int lineIndex = start; lineIndex <= end; lineIndex++) {
            if (snippet.length() > 0) {
                snippet.append('\n');
            }

            int lineTextStart = snippet.length() + String.valueOf(lineIndex + 1).length() + 2;
            snippet.append(lineIndex + 1).append(": ").append(lines.get(lineIndex));
            for (MatchLine matchedLine : matchedLines) {
                if (matchedLine.lineIndex != lineIndex) {
                    continue;
                }
                for (MatchRange range : matchedLine.ranges) {
                    snippetRanges.add(new MatchRange(lineTextStart + range.start, lineTextStart + range.end));
                }
            }
        }

        SpannableString spannableSnippet = new SpannableString(snippet.toString());
        for (MatchRange range : snippetRanges) {
            spannableSnippet.setSpan(new UnderlineSpan(), range.start, range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spannableSnippet.setSpan(new StyleSpan(Typeface.BOLD), range.start, range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spannableSnippet.setSpan(new ForegroundColorSpan(Color.RED), range.start, range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int matchCount = 0;
        for (MatchLine matchedLine : matchedLines) {
            matchCount += matchedLine.ranges.size();
        }
        results.add(new SearchResult(spannableSnippet, fileName, relativePath, documentUri, matchCount));
    }

    private List<String> readLines(InputStream inputStream, SearchSession session) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8)
        )) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (isSearchCancelled(session)) {
                    return null;
                }
                lines.add(line);
            }
        }
        return lines;
    }

    private void showResultBatch(SearchSession session, List<SearchResult> batch) {
        if (isFinishing() || isDestroyed() || activeSearch != session || session.cancelled) {
            return;
        }
        for (SearchResult result : batch) {
            resultsContainer.addView(createResultCard(result));
            displayedMatchCount += result.matchCount;
        }
        displayedResultCount += batch.size();
        if (searchInProgress) {
            statusView.setText("Searching... Text was found " + displayedMatchCount + " times.");
        }
    }

    private void cancelActiveSearch(boolean showStatus) {
        SearchSession session = activeSearch;
        if (session == null) {
            return;
        }
        session.cancelled = true;
        if (activeSearchTask != null) {
            activeSearchTask.cancel(true);
        }
        completeSearch(session);
        if (showStatus) {
            statusView.setText("Search cancelled. Text was found " + displayedMatchCount + " times.");
        }
    }

    private void clearFolderCache() {
        cancelActiveSearch(false);
        folderCache.clear();
        resultsContainer.removeAllViews();
        displayedResultCount = 0;
        displayedMatchCount = 0;
        statusView.setText("Cache cleared.");
    }

    private boolean isSearchCancelled(SearchSession session) {
        return session.cancelled || Thread.currentThread().isInterrupted();
    }

    private void completeSearch(SearchSession session) {
        if (activeSearch != session) {
            return;
        }
        activeSearch = null;
        activeSearchTask = null;
        searchInProgress = false;
        chooseFolderButton.setEnabled(true);
        searchButton.setEnabled(true);
        cancelSearchButton.setVisibility(View.GONE);
    }

    private View createResultCard(SearchResult result) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(darkMode ? Color.rgb(34, 38, 44) : Color.WHITE);
        card.setClickable(true);
        card.setFocusable(true);
        card.setPadding(dp(14), dp(12), dp(14), dp(10));
        card.setTag(result);
        card.setOnClickListener(v -> openResultFile(result.uri));

        TextView snippetView = new TextView(this);
        snippetView.setText(result.snippet);
        snippetView.setTextColor(darkMode ? Color.rgb(235, 238, 242) : Color.rgb(30, 30, 30));
        snippetView.setTextSize(15);
        snippetView.setTypeface(Typeface.MONOSPACE);
        card.addView(snippetView);

        TextView fileNameView = new TextView(this);
        fileNameView.setText(".../" + result.relativePath);
        fileNameView.setTextColor(darkMode ? Color.rgb(158, 166, 176) : Color.rgb(115, 115, 115));
        fileNameView.setTextSize(12);
        fileNameView.setPadding(0, dp(10), 0, 0);
        card.addView(fileNameView);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(params);
        return card;
    }

    private void openResultFile(Uri uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "text/plain");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found for text files.", Toast.LENGTH_SHORT).show();
        }
    }

    private void applyThemeColors() {
        int background = darkMode ? Color.rgb(18, 20, 24) : Color.rgb(250, 250, 250);
        int text = darkMode ? Color.rgb(242, 244, 247) : Color.rgb(25, 25, 25);
        int secondaryText = darkMode ? Color.rgb(172, 179, 188) : Color.rgb(80, 80, 80);
        int inputBackground = darkMode ? Color.rgb(34, 38, 44) : Color.WHITE;

        rootView.setBackgroundColor(background);
        titleView.setTextColor(text);
        statusView.setTextColor(secondaryText);
        searchLabelView.setTextColor(secondaryText);
        filePatternLabelView.setTextColor(secondaryText);
        beforeContextLabelView.setTextColor(secondaryText);
        afterContextLabelView.setTextColor(secondaryText);
        selectedFolderView.setTextColor(secondaryText);
        regexCheckbox.setTextColor(text);
        ignoreCaseCheckbox.setTextColor(text);
        wholeWordCheckbox.setTextColor(text);
        searchInput.setTextColor(text);
        searchInput.setHintTextColor(secondaryText);
        searchInput.setBackgroundColor(inputBackground);
        filePatternInput.setTextColor(text);
        filePatternInput.setHintTextColor(secondaryText);
        filePatternInput.setBackgroundColor(inputBackground);
        filePatternHelpButton.setTextColor(text);
        filePatternHelpButton.setBackground(createHelpButtonBackground(inputBackground));
        beforeContextInput.setTextColor(text);
        beforeContextInput.setHintTextColor(secondaryText);
        beforeContextInput.setBackgroundColor(inputBackground);
        afterContextInput.setTextColor(text);
        afterContextInput.setHintTextColor(secondaryText);
        afterContextInput.setBackgroundColor(inputBackground);
        modeIconView.setText(darkMode ? Character.toString((char) 0x263E) : Character.toString((char) 0x2600));
        modeIconView.setTextColor(text);
        modeSwitch.setChecked(!darkMode);

        Window window = getWindow();
        window.setStatusBarColor(background);
        window.setNavigationBarColor(background);
        int flags = darkMode ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        window.getDecorView().setSystemUiVisibility(flags);

        int count = resultsContainer.getChildCount();
        if (count > 0) {
            List<SearchResult> currentResults = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                Object tag = resultsContainer.getChildAt(i).getTag();
                if (tag instanceof SearchResult) {
                    currentResults.add((SearchResult) tag);
                }
            }
            resultsContainer.removeAllViews();
            for (SearchResult result : currentResults) {
                resultsContainer.addView(createResultCard(result));
            }
        }
    }

    private void installSettingPersistence() {
        watchTextSetting(searchInput, SETTING_SEARCH_TEXT);
        watchTextSetting(filePatternInput, SETTING_FILE_PATTERN);
        watchTextSetting(beforeContextInput, SETTING_CONTEXT_BEFORE);
        watchTextSetting(afterContextInput, SETTING_CONTEXT_AFTER);
        regexCheckbox.setOnCheckedChangeListener((buttonView, isChecked) ->
                saveSetting(SETTING_REGEX, Boolean.toString(isChecked)));
        ignoreCaseCheckbox.setOnCheckedChangeListener((buttonView, isChecked) ->
                saveSetting(SETTING_IGNORE_CASE, Boolean.toString(isChecked)));
        wholeWordCheckbox.setOnCheckedChangeListener((buttonView, isChecked) ->
                saveSetting(SETTING_WHOLE_WORD, Boolean.toString(isChecked)));
    }

    private void watchTextSetting(EditText input, String key) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                saveSetting(key, value.toString());
            }

            @Override
            public void afterTextChanged(Editable value) {
            }
        });
    }

    private String getSavedString(String key, String defaultValue) {
        String value = savedSettings.get(key);
        return value == null ? defaultValue : value;
    }

    private boolean getSavedBoolean(String key, boolean defaultValue) {
        return Boolean.parseBoolean(getSavedString(key, Boolean.toString(defaultValue)));
    }

    private void saveSetting(String key, String value) {
        if (value == null) {
            savedSettings.remove(key);
        } else {
            savedSettings.put(key, value);
        }
        settingsDatabase.write(key, value);
    }

    @Override
    protected void onDestroy() {
        searchExecutor.shutdownNow();
        settingsDatabase.close();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable createHelpButtonBackground(int fillColor) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fillColor);
        background.setCornerRadius(dp(4));
        return background;
    }

    private static class SettingsDatabase extends SQLiteOpenHelper {
        private static final String DATABASE_NAME = "grep_settings.db";
        private static final int DATABASE_VERSION = 1;
        private static final String TABLE_SETTINGS = "settings";

        SettingsDatabase(Activity activity) {
            super(activity.getApplicationContext(), DATABASE_NAME, null, DATABASE_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase database) {
            database.execSQL("CREATE TABLE " + TABLE_SETTINGS + " (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        }

        Map<String, String> readAll() {
            Map<String, String> settings = new HashMap<>();
            try (Cursor cursor = getReadableDatabase().query(
                    TABLE_SETTINGS,
                    new String[]{"key", "value"},
                    null,
                    null,
                    null,
                    null,
                    null
            )) {
                while (cursor.moveToNext()) {
                    settings.put(cursor.getString(0), cursor.getString(1));
                }
            }
            return settings;
        }

        void write(String key, String value) {
            SQLiteDatabase database = getWritableDatabase();
            if (value == null) {
                database.delete(TABLE_SETTINGS, "key = ?", new String[]{key});
                return;
            }
            ContentValues values = new ContentValues();
            values.put("key", key);
            values.put("value", value);
            database.insertWithOnConflict(TABLE_SETTINGS, null, values, SQLiteDatabase.CONFLICT_REPLACE);
        }
    }

    private static class SearchSession {
        volatile boolean cancelled;
    }

    private static class CachedFile {
        final Uri uri;
        final String fileName;
        final String relativePath;
        List<String> lines;
        long contentSizeBytes;

        CachedFile(Uri uri, String fileName, String relativePath) {
            this.uri = uri;
            this.fileName = fileName;
            this.relativePath = relativePath;
        }
    }

    private static class FolderCache {
        private final long contentLimitBytes;
        private final LinkedHashMap<String, CachedFile> indexedFiles = new LinkedHashMap<>();
        private String treeUri;
        private String filePatternSignature;
        private long cachedContentBytes;
        private boolean indexComplete;

        FolderCache(long contentLimitBytes) {
            this.contentLimitBytes = contentLimitBytes;
        }

        synchronized boolean prepare(Uri selectedTreeUri, String patternSignature, FileNameMatcher fileNameMatcher) {
            String selectedTreeUriString = selectedTreeUri.toString();
            if (!selectedTreeUriString.equals(treeUri)) {
                clear();
                treeUri = selectedTreeUriString;
            }
            if (!patternSignature.equals(filePatternSignature)) {
                removeFilesNotMatching(fileNameMatcher);
                filePatternSignature = patternSignature;
                indexComplete = false;
            }
            return !indexComplete;
        }

        synchronized void markIndexComplete(Uri selectedTreeUri, String patternSignature) {
            if (selectedTreeUri.toString().equals(treeUri)
                    && patternSignature.equals(filePatternSignature)) {
                indexComplete = true;
            }
        }

        synchronized CachedFile getOrAddFile(Uri uri, String fileName, String relativePath) {
            String key = uri.toString();
            CachedFile cachedFile = indexedFiles.get(key);
            if (cachedFile == null) {
                cachedFile = new CachedFile(uri, fileName, relativePath);
                indexedFiles.put(key, cachedFile);
            }
            return cachedFile;
        }

        synchronized List<CachedFile> getIndexedFiles() {
            return new ArrayList<>(indexedFiles.values());
        }

        synchronized List<String> getContent(CachedFile cachedFile) {
            return cachedFile.lines;
        }

        synchronized void cacheContent(CachedFile cachedFile, List<String> lines) {
            if (indexedFiles.get(cachedFile.uri.toString()) != cachedFile || cachedFile.lines != null) {
                return;
            }
            long sizeBytes = estimateContentSize(lines);
            if (cachedContentBytes + sizeBytes > contentLimitBytes) {
                return;
            }
            cachedFile.lines = lines;
            cachedFile.contentSizeBytes = sizeBytes;
            cachedContentBytes += sizeBytes;
        }

        synchronized void clear() {
            indexedFiles.clear();
            treeUri = null;
            filePatternSignature = null;
            cachedContentBytes = 0;
            indexComplete = false;
        }

        private void removeFilesNotMatching(FileNameMatcher fileNameMatcher) {
            Iterator<Map.Entry<String, CachedFile>> iterator = indexedFiles.entrySet().iterator();
            while (iterator.hasNext()) {
                CachedFile cachedFile = iterator.next().getValue();
                if (!fileNameMatcher.matches(cachedFile.fileName)) {
                    cachedContentBytes -= cachedFile.contentSizeBytes;
                    iterator.remove();
                }
            }
        }

        private long estimateContentSize(List<String> lines) {
            long sizeBytes = 32L + (long) lines.size() * 16L;
            for (String line : lines) {
                sizeBytes += 40L + (long) line.length() * 2L;
            }
            return sizeBytes;
        }
    }

    private interface SearchMatcher {
        List<MatchRange> findMatches(String line);
    }

    private interface FileNameMatcher {
        boolean matches(String fileName);
    }


    private static class MatchLine {
        final int lineIndex;
        final List<MatchRange> ranges;

        MatchLine(int lineIndex, List<MatchRange> ranges) {
            this.lineIndex = lineIndex;
            this.ranges = ranges;
        }
    }

    private static class MatchRange {
        final int start;
        final int end;

        MatchRange(int start, int end) {
            this.start = start;
            this.end = end;
        }
    }
    private static class SearchResult {
        final CharSequence snippet;
        final String fileName;
        final String relativePath;
        final Uri uri;
        final int matchCount;

        SearchResult(CharSequence snippet, String fileName, String relativePath, Uri uri, int matchCount) {
            this.snippet = snippet;
            this.fileName = fileName;
            this.relativePath = relativePath;
            this.uri = uri;
            this.matchCount = matchCount;
        }
    }
}
