# Project Overview

This project is a small native Android application named **Grep**. Its purpose is to search through text files in a user-selected folder on an Android device, similar to a simplified `grep` tool.

The app lets the user:

- Choose a folder with Android's system folder picker.
- Persist read access to that folder for later app launches.
- Search file contents for a text string or regular expression.
- Filter searched files by glob-style file name patterns such as `*.txt` or `*.html`.
- Enable ignore-case, whole-word, and regex matching options.
- Configure how many context lines are shown before and after each match.
- View matching snippets as result cards.
- Tap a result card to open the matched text file in another app.
- Switch between dark and light themes.

# Project Structure

The repository is a single-module Android Gradle project.

- `settings.gradle` defines the root project name `GrepAndroidApp`, configures plugin and dependency repositories, and includes the `:app` module.
- `build.gradle` declares the Android Gradle Plugin version used by the project.
- `app/build.gradle` configures the Android application module.
- `app/src/main/AndroidManifest.xml` declares the app, launcher activity, icon, label, and theme.
- `app/src/main/java/com/example/grepandroidapp/MainActivity.java` contains the complete app UI and behavior.
- `app/src/main/res/values/strings.xml` defines the app name.
- `app/src/main/res/values/styles.xml` defines the no-action-bar Material-based app theme.
- `app/src/main/res/values/colors.xml` contains launcher icon color resources.
- `app/src/main/res/drawable` and `app/src/main/res/mipmap-*` contain launcher icon assets.

Generated build output is present under `build/` and `app/build/`; it is not source code.

# Build Configuration

The app module is configured as a standard Android application:

- Namespace: `com.example.grepandroidapp`
- Application ID: `com.example.grepandroidapp`
- Minimum SDK: 23
- Target SDK: 36
- Compile SDK: 36
- Version: `1.0` / version code `1`
- Java source and target compatibility: Java 17
- Android Gradle Plugin: `8.12.3`

There are no third-party runtime dependencies declared in `app/build.gradle`.

# Main Application Flow

The entry point is `MainActivity`, declared as the launcher activity in `AndroidManifest.xml`.

When the activity starts:

1. It loads `SharedPreferences` from `grep_prefs`.
2. It restores the saved dark-mode preference.
3. It checks whether a previously selected folder URI still has persisted read permission.
4. It builds the complete screen programmatically in Java.
5. It applies the current theme colors.
6. If a saved folder permission exists, it updates the status text to tell the user they can search immediately.

The app does not use XML layouts. All controls, rows, result containers, and styling are created directly in `MainActivity.createContentView()`.

# Main UI Building Blocks

`MainActivity` creates a vertical root layout containing:

- A header row with the title `Grep`, a theme switch, and a sun/moon text icon.
- A search input with default text `TODO`.
- A file pattern input with default pattern `*.txt`.
- Numeric inputs for context lines before and after each match, both defaulting to `2`.
- Checkboxes for regex mode, ignore-case matching, and whole-word matching.
- Buttons for choosing a folder and running a search.
- A status text area.
- A scrollable results container.

Helper methods keep the programmatic UI creation smaller:

- `createFieldLabel()` creates section labels.
- `createIntegerInput()` creates numeric text fields.
- `createOptionCheckbox()` creates option checkboxes.
- `dp()` converts density-independent pixel values to actual pixels.

# Folder Access

Folder selection uses Android's Storage Access Framework.

- `openFolderPicker()` launches `Intent.ACTION_OPEN_DOCUMENT_TREE`.
- `onActivityResult()` receives the selected tree URI.
- The app calls `takePersistableUriPermission()` so it can keep read access after restart.
- The URI is stored in `SharedPreferences` under `tree_uri`.
- `restorePersistedTreeUri()` verifies that the saved URI still has an active persisted read permission. If it does not, the saved preference is removed.

This means the app does not request broad storage permissions. It only reads folders explicitly chosen by the user through the system picker.

# Search Pipeline

The search starts in `searchSelectedTree()`.

It validates:

- A folder has been selected.
- The search text is non-empty.
- The file pattern input contains at least one usable pattern.
- The before/after context counts are whole numbers greater than or equal to zero.

Then it clears previous results, sets the status to `Searching...`, and recursively walks the selected document tree.

The main search steps are:

- `createMatcher()` builds a `SearchMatcher` from the search input and options.
- `createFileNameMatcher()` builds a `FileNameMatcher` from comma-separated glob patterns.
- `searchDocumentTree()` recursively visits child documents using `DocumentsContract`.
- `searchTextFile()` reads matching files as UTF-8 text and searches each line.
- `addMergedResult()` builds context snippets and underlines matched ranges.
- `renderResults()` displays the result cards or a no-match message.

# Text Matching

Text matching is based on Java regular expressions.

If regex mode is disabled, the search input is escaped with `Pattern.quote()`, so it behaves as a literal text search.

If regex mode is enabled, the search input is compiled directly as a regular expression. Invalid regex syntax is caught and shown in the status text.

The options modify the generated pattern:

- Ignore case adds `Pattern.CASE_INSENSITIVE` and `Pattern.UNICODE_CASE`.
- Whole word wraps the pattern with negative word-character lookbehind and lookahead: `(?<!\w)` and `(?!\w)`.
- Empty zero-width matches are ignored so they do not create meaningless result ranges.

# File Pattern Matching

The file pattern field accepts comma-separated glob-like patterns.

Examples:

- `*.txt`
- `*.htm, *.html`
- `*.java, *.kt, *.xml`

`createFileNameMatcher()` converts each glob pattern into a case-insensitive regular expression through `globToRegex()`.

The glob support is intentionally simple:

- `*` becomes `.*`.
- Regex metacharacters are escaped.
- The resulting regex is anchored with `^` and `$`.

# Result Model and Rendering

The activity uses small nested model/helper types:

- `SearchMatcher` is an interface that returns match ranges for a line.
- `FileNameMatcher` is an interface that checks whether a file name should be searched.
- `MatchRange` stores a start and end offset.
- `MatchLine` stores a matching line index and its match ranges.
- `SearchResult` stores a rendered snippet, file name, and document URI.

`searchTextFile()` merges nearby matches into one result card when their context ranges overlap or touch. Each snippet includes line numbers and the selected context lines.

`addMergedResult()` creates a `SpannableString` and applies `UnderlineSpan` to matching text ranges inside the snippet.

`createResultCard()` renders each result as a clickable vertical layout:

- The snippet is shown in a monospace font.
- The file name is shown below in smaller secondary text.
- Clicking the card calls `openResultFile()`, which sends an `ACTION_VIEW` intent for the file URI with MIME type `text/plain`.

# Theme Handling

The app has a manual light/dark mode switch, independent of system theme.

- The preference is stored under `dark_mode`.
- Dark mode defaults to enabled.
- `applyThemeColors()` updates root, text, input, status, checkbox, result-card, status-bar, and navigation-bar colors.
- Existing result cards are rebuilt when the theme changes so their colors update correctly.

The XML theme in `styles.xml` uses `android:style/Theme.Material.NoActionBar`, while most visual styling is controlled directly in Java.

# Error Handling and Limitations

The app handles several user-facing errors:

- Missing folder selection shows a toast.
- Empty search text updates the status text.
- Invalid regular expressions update the status text.
- Missing or invalid context counts update the status text.
- No app available to open a text file shows a toast.
- General search failures update the status text with the exception message.

Unreadable files are skipped in `searchTextFile()` so one failed file does not stop the entire search.

Important limitations:

- Files are read fully into memory as UTF-8 text.
- Binary files are not detected beyond file name filtering.
- Recursive folder traversal has no explicit depth or file-count limit.
- The UI is built inside one activity, so there is no separate architecture layer such as ViewModel, repository, or service.
- Search runs on the main thread, which can make the UI unresponsive on large folders.

# Suggested Future Improvements

Useful next improvements would be:

- Move searching off the main thread.
- Add cancellation for long-running searches.
- Add binary-file detection or content-type filtering.
- Show the full relative path instead of only the file name.
- Preserve search options and input values in preferences.
- Add tests for glob conversion, match range generation, whole-word behavior, and context merging.
- Split UI, search logic, and result rendering into separate classes as the app grows.
