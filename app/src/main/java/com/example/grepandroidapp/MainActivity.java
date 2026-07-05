package com.example.grepandroidapp;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.UnderlineSpan;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class MainActivity extends Activity {
    private static final int REQUEST_OPEN_TREE = 1001;
    private static final String PREFS_NAME = "grep_prefs";
    private static final String PREF_TREE_URI = "tree_uri";
    private static final String PREF_DARK_MODE = "dark_mode";
    private static final String DEFAULT_SEARCH_TEXT = "TODO";
    private static final String DEFAULT_FILE_PATTERN = "*.txt";
    private static final String DEFAULT_CONTEXT_BEFORE = "2";
    private static final String DEFAULT_CONTEXT_AFTER = "2";

    private SharedPreferences preferences;
    private LinearLayout rootView;
    private LinearLayout headerRow;
    private LinearLayout actionsRow;
    private LinearLayout optionsColumn;
    private LinearLayout resultsContainer;
    private EditText searchInput;
    private EditText filePatternInput;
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
    private TextView titleView;
    private TextView modeIconView;
    private Switch modeSwitch;
    private Uri selectedTreeUri;
    private boolean darkMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        darkMode = preferences.getBoolean(PREF_DARK_MODE, true);
        selectedTreeUri = restorePersistedTreeUri();
        setContentView(createContentView());
        applyThemeColors();

        if (selectedTreeUri != null) {
            statusView.setText("Using saved folder permission. Enter a search and tap Search.");
        }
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
        preferences.edit().putString(PREF_TREE_URI, selectedTreeUri.toString()).apply();
        searchSelectedTree();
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
            preferences.edit().putBoolean(PREF_DARK_MODE, darkMode).apply();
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
        searchInput.setText(DEFAULT_SEARCH_TEXT);
        searchInput.setHint("Search text or pattern");
        searchInput.setTextSize(16);
        searchInput.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams searchInputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        searchInputParams.setMargins(0, 0, 0, dp(8));
        rootView.addView(searchInput, searchInputParams);

        filePatternLabelView = createFieldLabel("File endings");
        rootView.addView(filePatternLabelView);

        filePatternInput = new EditText(this);
        filePatternInput.setSingleLine(true);
        filePatternInput.setText(DEFAULT_FILE_PATTERN);
        filePatternInput.setHint("*.htm, *.html, *.jsp, *.asp");
        filePatternInput.setTextSize(13);
        filePatternInput.setMinHeight(dp(40));
        filePatternInput.setPadding(dp(8), 0, dp(8), 0);
        filePatternInput.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams fileInputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
        );
        fileInputParams.setMargins(0, dp(3), 0, dp(8));
        rootView.addView(filePatternInput, fileInputParams);

        LinearLayout contextRow = new LinearLayout(this);
        contextRow.setOrientation(LinearLayout.HORIZONTAL);
        contextRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout beforeColumn = new LinearLayout(this);
        beforeColumn.setOrientation(LinearLayout.VERTICAL);
        beforeContextLabelView = createFieldLabel("Lines before match");
        beforeColumn.addView(beforeContextLabelView);
        beforeContextInput = createIntegerInput(DEFAULT_CONTEXT_BEFORE);
        beforeColumn.addView(beforeContextInput, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
        ));
        contextRow.addView(beforeColumn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout afterColumn = new LinearLayout(this);
        afterColumn.setOrientation(LinearLayout.VERTICAL);
        afterContextLabelView = createFieldLabel("Lines after match");
        afterColumn.addView(afterContextLabelView);
        afterContextInput = createIntegerInput(DEFAULT_CONTEXT_AFTER);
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
        optionsColumn.addView(regexCheckbox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        ignoreCaseCheckbox = createOptionCheckbox("Ignore case");
        optionsColumn.addView(ignoreCaseCheckbox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        wholeWordCheckbox = createOptionCheckbox("Whole word");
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

        Button chooseFolderButton = new Button(this);
        chooseFolderButton.setText("Choose folder");
        chooseFolderButton.setAllCaps(false);
        chooseFolderButton.setOnClickListener(v -> openFolderPicker());
        actionsRow.addView(chooseFolderButton);

        Button searchButton = new Button(this);
        searchButton.setText("Search");
        searchButton.setAllCaps(false);
        searchButton.setOnClickListener(v -> searchSelectedTree());
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        searchParams.setMargins(dp(8), 0, 0, 0);
        actionsRow.addView(searchButton, searchParams);
        rootView.addView(actionsRow, actionsParams);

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
        String savedUri = preferences.getString(PREF_TREE_URI, null);
        if (savedUri == null) {
            return null;
        }

        Uri uri = Uri.parse(savedUri);
        for (UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            if (permission.isReadPermission() && permission.getUri().equals(uri)) {
                return uri;
            }
        }

        preferences.edit().remove(PREF_TREE_URI).apply();
        return null;
    }

    private void openFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_OPEN_TREE);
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
        resultsContainer.removeAllViews();
        statusView.setText("Searching...");

        List<SearchResult> results = new ArrayList<>();
        try {
            String rootDocumentId = DocumentsContract.getTreeDocumentId(selectedTreeUri);
            searchDocumentTree(rootDocumentId, matcher, fileNameMatcher, beforeContext, afterContext, results);
            renderResults(results);
        } catch (Exception e) {
            statusView.setText("Search failed: " + e.getMessage());
        }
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
            String parentDocumentId,
            SearchMatcher matcher,
            FileNameMatcher fileNameMatcher,
            int beforeContext,
            int afterContext,
            List<SearchResult> results
    ) {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                selectedTreeUri,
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
                String documentId = cursor.getString(0);
                String displayName = cursor.getString(1);
                String mimeType = cursor.getString(2);

                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType)) {
                    searchDocumentTree(documentId, matcher, fileNameMatcher, beforeContext, afterContext, results);
                } else if (displayName != null && fileNameMatcher.matches(displayName)) {
                    Uri documentUri = DocumentsContract.buildDocumentUriUsingTree(
                            selectedTreeUri,
                            documentId
                    );
                    searchTextFile(documentUri, displayName, matcher, beforeContext, afterContext, results);
                }
            }
        }
    }

    private void searchTextFile(Uri documentUri, String fileName, SearchMatcher matcher, int beforeContext, int afterContext, List<SearchResult> results) {
        ContentResolver resolver = getContentResolver();
        try (InputStream inputStream = resolver.openInputStream(documentUri)) {
            if (inputStream == null) {
                return;
            }

            List<String> lines = readLines(inputStream);
            int currentStart = -1;
            int currentEnd = -1;
            List<MatchLine> currentMatches = new ArrayList<>();

            for (int i = 0; i < lines.size(); i++) {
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
                    addMergedResult(lines, currentStart, currentEnd, currentMatches, fileName, documentUri, results);
                    currentStart = start;
                    currentEnd = end;
                    currentMatches.clear();
                }
                currentMatches.add(new MatchLine(i, ranges));
            }

            if (currentStart != -1) {
                addMergedResult(lines, currentStart, currentEnd, currentMatches, fileName, documentUri, results);
            }
        } catch (IOException ignored) {
            // Unreadable files are skipped so one bad file does not stop the whole search.
        }
    }

    private void addMergedResult(
            List<String> lines,
            int start,
            int end,
            List<MatchLine> matchedLines,
            String fileName,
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
        }
        results.add(new SearchResult(spannableSnippet, fileName, documentUri));
    }

    private List<String> readLines(InputStream inputStream) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8)
        )) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    private void renderResults(List<SearchResult> results) {
        if (results.isEmpty()) {
            statusView.setText("No matches found.");
            return;
        }

        statusView.setText(results.size() + " result cards found.");
        for (SearchResult result : results) {
            resultsContainer.addView(createResultCard(result));
        }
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
        fileNameView.setText(result.fileName);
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
        regexCheckbox.setTextColor(text);
        ignoreCaseCheckbox.setTextColor(text);
        wholeWordCheckbox.setTextColor(text);
        searchInput.setTextColor(text);
        searchInput.setHintTextColor(secondaryText);
        searchInput.setBackgroundColor(inputBackground);
        filePatternInput.setTextColor(text);
        filePatternInput.setHintTextColor(secondaryText);
        filePatternInput.setBackgroundColor(inputBackground);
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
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
        final Uri uri;

        SearchResult(CharSequence snippet, String fileName, Uri uri) {
            this.snippet = snippet;
            this.fileName = fileName;
            this.uri = uri;
        }
    }
}