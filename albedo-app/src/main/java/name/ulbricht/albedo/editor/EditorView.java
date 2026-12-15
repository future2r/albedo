package name.ulbricht.albedo.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Point2D;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Skin;
import javafx.scene.control.Tooltip;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.util.Duration;
import javafx.util.Subscription;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.edit.AutoClose;
import name.ulbricht.albedo.core.edit.Brackets;
import name.ulbricht.albedo.core.edit.Comments;
import name.ulbricht.albedo.core.edit.Indentation;
import name.ulbricht.albedo.core.edit.Lines;
import name.ulbricht.albedo.core.edit.Selections;
import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Highlighter;

import jfx.incubator.scene.control.input.KeyBinding;
import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.LineEnding;
import jfx.incubator.scene.control.richtext.RichTextArea;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import jfx.incubator.scene.control.richtext.model.ContentChange;
import jfx.incubator.scene.control.richtext.model.StyledTextModel;

/// The editor of one document: a [CodeArea] with line numbers and the current line highlighted.
///
/// It counts the edits of the text (see [#version()]) and follows the undo history through the states of the text
/// (see [#state()]); it knows the state that was last loaded or saved, so the text counts as modified unless undo
/// and redo lead back to it. The text of a file is put into a model in the background (see
/// [#model(String)]); the editor only switches to it, so a large file does not stop the user interface.
public final class EditorView {

    // how many characters are added to a model at once, rounded up to the end of a line
    private static final int CHUNK = 1 << 20;
    // how many backgrounds of brackets, matches and differences one line gets at most
    private static final int MAX_SPANS = 1000;
    // how many spaces and tabs of one line are drawn at most, beyond the backgrounds; a longer line shows the rest
    // of its white space plain
    private static final int MAX_WHITESPACE = 1000;
    // no state: versions start at 0
    private static final long NONE = -1;
    // how long the mouse rests on a mark before its message appears, in milliseconds
    private static final double PROBLEM_DELAY = 300;
    // how wide the message of a mark gets before it wraps, in pixels
    private static final double PROBLEM_WIDTH = 600;

    private final CodeArea area = new CodeArea();
    private final int defaultTabSize = this.area.getTabSize();
    private final ReadOnlyBooleanWrapper modified = new ReadOnlyBooleanWrapper(this, "modified");
    private final ReadOnlyBooleanWrapper undoable = new ReadOnlyBooleanWrapper(this, "undoable");
    private final ReadOnlyBooleanWrapper redoable = new ReadOnlyBooleanWrapper(this, "redoable");
    private final StyledTextModel.Listener edits = change -> {
        if (change.isEdit()) {
            this.version++;
            if (!this.stepping) {
                // a new edit: the states that redo would lead to are gone
                this.states.subList(this.position + 1, this.states.size()).clear();
                this.states.add(this.version);
                this.position++;
            }
            updateModified();
            shiftMarks(change);
            this.editListeners.forEach(Runnable::run);
        }
    };
    private final List<Runnable> editListeners = new CopyOnWriteArrayList<>();
    private Optional<Highlighter> highlighter = Optional.empty();
    private final ReadOnlyObjectWrapper<List<Mark>> marks = new ReadOnlyObjectWrapper<>(this, "marks", List.of());
    // the version of the text that the marks were found for, NONE before the first check
    private long marksVersion = NONE;
    // what is done with a correction the user picks
    private Consumer<Fix> onFix = _ -> { };
    // the menu of the right mouse button, and the menu of the corrections at the caret
    private final EditorController menuController = new EditorController(this.area);
    private final ContextMenu contextMenu = Views.load(EditorView.class, this.menuController);
    // the items of the menu of the right mouse button that are always there, from its FXML file
    private final List<MenuItem> editItems = List.copyOf(this.contextMenu.getItems());
    private final ContextMenu fixMenu = new ContextMenu();
    private long version;
    // the states of the text along the undo history, each named by the version that reached it, and where it is
    private final List<Long> states = new ArrayList<>(List.of(0L));
    private int position;
    // the state that was loaded or saved, NONE if no state of the history is
    private long savedState;
    // whether undo or redo is changing the text, which moves through the states instead of adding one
    private boolean stepping;
    private EditingRules rules = EditingRules.NONE;
    // the matches of the search, found in the background, in the order of the text
    private List<Match> matches = List.of();
    // the bracket at the caret and its partner
    private Optional<Brackets.Pair> brackets = Optional.empty();
    // the backgrounds of the lines that differ from a compared text, and the characters that differ, by line
    private Map<Integer, Color> differentLines = Map.of();
    private List<Difference> differences = List.of();
    // whether spaces and tabs are drawn as dots and lines
    private final BooleanProperty whitespaceShown = new SimpleBooleanProperty();
    // whether long lines wrap, and whether wrapping waits while the editor is compared
    private boolean wrapWanted;
    private boolean wrapSuspended;
    // whether brackets and quotes are closed as they are typed, and the partners inserted that follow the caret
    private boolean autoClose = true;
    private AutoClose.Closers closers = AutoClose.Closers.NONE;
    // the messages of the marks under the mouse; installed only while there are any
    private final Tooltip problemTip = new Tooltip();
    private boolean problemTipShown;
    private List<Mark> problemMarks = List.of();
    // the selections before each step of expandSelection, the last on top, and the selection and text version the
    // last step left; another selection or an edit ends the steps
    private final Deque<Selections.Range> expansions = new ArrayDeque<>();
    private Selections.Range expanded;
    private long expandedAt;

    /// Creates an empty editor.
    public EditorView() {
        this.area.getStyleClass().add("editor");
        font(Optional.empty(), OptionalDouble.empty());
        this.area.setLineEnding(LineEnding.LF);
        this.area.setLineNumbersEnabled(true);
        this.area.setHighlightCurrentParagraph(true);
        // without a caret position an empty editor shows no caret and ignores typing
        this.area.select(TextPos.ZERO);
        this.area.getModel().addListener(this.edits);
        this.area.modelProperty().subscribe((previous, model) -> {
            if (previous != null) {
                previous.removeListener(this.edits);
            }
            if (model != null) {
                model.addListener(this.edits);
            }
        });
        // undo and redo from the keyboard, the menu and the API all come here
        this.area.getInputMap().registerFunction(RichTextArea.Tag.UNDO, () -> step(true));
        this.area.getInputMap().registerFunction(RichTextArea.Tag.REDO, () -> step(false));
        // the area deletes a line with Ctrl+D, and on macOS Option+Up and Option+Down move the caret to the start
        // and the end of a line; the Edit menu uses these keys to duplicate and move lines, so on macOS the caret
        // moves of those keys are given up for it
        final var keys = this.area.getInputMap();
        keys.disableKeyBinding(KeyBinding.shortcut(KeyCode.D));
        keys.disableKeyBinding(KeyBinding.alt(KeyCode.UP));
        keys.disableKeyBinding(KeyBinding.alt(KeyCode.DOWN));
        // the Edit menu grows and shrinks the selection with Shift+Alt+Right and Shift+Alt+Left; on macOS these are
        // Shift+Option+Right and Shift+Option+Left, which select to the end of a word, and are given up for it
        keys.disableKeyBinding(KeyBinding.builder(KeyCode.RIGHT).shift().alt().build());
        keys.disableKeyBinding(KeyBinding.builder(KeyCode.LEFT).shift().alt().build());
        this.area.addEventFilter(KeyEvent.KEY_PRESSED, this::keyPressed);
        this.area.addEventFilter(KeyEvent.KEY_TYPED, this::keyTyped);
        this.area.addEventHandler(MouseEvent.MOUSE_MOVED, this::hover);
        this.area.addEventHandler(MouseEvent.MOUSE_EXITED, _ -> showProblems(List.of()));
        // marks that change or go away take their messages along
        this.marks.subscribe(_ -> showProblems(List.of()));
        this.whitespaceShown.subscribe((_, _) -> {
            final var model = this.area.getModel();
            model.fireStyleChangeEvent(TextPos.ZERO, model.getDocumentEnd());
        });
        this.problemTip.setShowDelay(Duration.millis(PROBLEM_DELAY));
        this.problemTip.setWrapText(true);
        this.problemTip.setMaxWidth(PROBLEM_WIDTH);
        this.area.caretPositionProperty().subscribe(_ -> matchBrackets());
        // an edit may change the brackets without moving the caret; the caret is placed after the edit
        addEditListener(() -> Platform.runLater(this::matchBrackets));
        // a menu of its own takes the place of the menu of the area; it starts with the corrections where the mouse is
        this.area.setContextMenu(this.contextMenu);
        this.area.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, this::contextMenuRequested);
        // the menus would inherit the font of the text from the style of the area; they keep that of the interface
        final var font = Font.getDefault();
        final var style = "-fx-font-family: \"" + font.getFamily() + "\"; -fx-font-size: " + font.getSize() + "px;";
        this.contextMenu.setStyle(style);
        this.fixMenu.setStyle(style);
        // the menu may open after a check, when no key is pressed any more: Enter applies the first fix all the same
        this.fixMenu.setOnShown(_ -> Platform.runLater(() -> focusFirstItem(this.fixMenu)));
    }

    // a menu forgets its item after it is shown, even if that kept the focus, and then ignores Enter; as on the down
    // key it goes to the first
    private static void focusFirstItem(final ContextMenu menu) {
        Optional.ofNullable(menu.getSkin()).map(Skin::getNode).ifPresent(content -> content.fireEvent(
                new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.DOWN, false, false, false, false)));
    }

    /// Returns the control.
    ///
    /// @return the code area
    public CodeArea area() {
        return this.area;
    }

    /// Creates the model of a text, for [#load(CodeTextModel)]; it may be called on any thread, and a large text
    /// should be put into its model in the background. The text is added in pieces of whole lines; inside a task
    /// this reports the progress and stops when the task was cancelled.
    ///
    /// @param text the text with `\n` as line separator
    /// @return the model with the text
    public static CodeTextModel model(final String text) {
        final var model = new CodeTextModel();
        // the model, not the area, keeps the line ending that its text uses
        model.setLineEnding(LineEnding.LF);
        var start = 0;
        while (start < text.length()) {
            final var newLine = text.indexOf('\n', Math.min(start + CHUNK, text.length()) - 1);
            final var end = newLine < 0 ? text.length() : newLine + 1;
            model.insertText(model.getDocumentEnd(), text.substring(start, end));
            start = end;
            TaskService.progress(start, text.length());
            TaskService.checkCancelled();
        }
        return model;
    }

    /// Replaces the text by the text of a file, without undo history and without a modification.
    ///
    /// @param text the text with `\n` as line separator
    public void load(final String text) {
        load(model(text));
    }

    /// Shows the model with the text of a file, without undo history and without a modification.
    ///
    /// @param model the model, created with [#model(String)] and not shown in another editor
    public void load(final CodeTextModel model) {
        this.area.setModel(model);
        this.marks.set(List.of());
        decorate(model);
        this.area.clearUndoRedo();
        this.area.select(TextPos.ZERO);
        newHistory();
        saved(state());
    }

    /// Shows the text of the file again, when it differs from the text in the editor: after saving with
    /// substitutes or after the file was changed on the disk. The caret stays in its line, the text counts as
    /// saved and the undo history starts anew.
    ///
    /// @param text the text of the file with `\n` as line separator
    public void showFile(final String text) {
        showFile(model(text));
    }

    /// Shows the model with the text of the file again, like [#showFile(String)].
    ///
    /// @param model the model, created with [#model(String)] and not shown in another editor
    public void showFile(final CodeTextModel model) {
        final var caret = this.area.getCaretPosition();
        load(model);
        if (caret != null && caret.index() < this.area.getParagraphCount()) {
            final var line = caret.index();
            this.area.select(TextPos.ofLeading(line, Math.min(caret.offset(), this.area.getPlainText(line).length())));
        }
    }

    /// Returns the text.
    ///
    /// @return the text with `\n` as line separator
    public String text() {
        return this.area.getText();
    }

    /// Returns the lines of the text, quickly enough for a large text on the thread of the user interface: the
    /// model keeps every line as a string, so they are only collected, not joined.
    ///
    /// @return the lines; joined with `\n` they give [#text()]
    public List<String> lines() {
        final var model = this.area.getModel();
        final var lines = new ArrayList<String>(model.size());
        for (var i = 0; i < model.size(); i++) {
            lines.add(model.getPlainText(i));
        }
        return lines;
    }

    /// Returns the number of edits so far, undo and redo included: work on the text that was taken at one version
    /// counts only while the version is the same.
    ///
    /// @return the number of edits
    public long version() {
        return this.version;
    }

    /// Returns the state of the text in its undo history: undo and redo give back the state the text had before;
    /// pass it to [#saved(long)] when the text of that moment was saved.
    ///
    /// @return the state
    public long state() {
        return this.states.get(this.position);
    }

    /// Colours the text with the highlighter of a language, or shows it plain.
    ///
    /// @param newHighlighter the highlighter, or empty for plain text
    public void highlighter(final Optional<Highlighter> newHighlighter) {
        this.highlighter = newHighlighter;
        decorate((CodeTextModel) this.area.getModel());
    }

    /// Returns the start of the text, for a language to rate it; quick also for a large text.
    ///
    /// @param length how many characters at most
    /// @return the first characters, with `\n` as line separator
    public String head(final int length) {
        final var model = this.area.getModel();
        final var head = new StringBuilder();
        for (var i = 0; i < model.size() && head.length() < length; i++) {
            if (i > 0) {
                head.append('\n');
            }
            head.append(model.getPlainText(i));
        }
        head.setLength(Math.min(head.length(), length));
        return head.toString();
    }

    /// Adds a listener that is called after every edit of the text, on the thread of the user interface.
    ///
    /// @param listener the listener
    /// @return removes the listener again
    public Subscription addEditListener(final Runnable listener) {
        this.editListeners.add(listener);
        return () -> this.editListeners.remove(listener);
    }

    /// Marks the text as modified although the text itself did not change, for example after a new line
    /// separator was chosen.
    public void markModified() {
        this.version++;
        // undo cannot take it back
        this.savedState = NONE;
        updateModified();
    }

    /// Records that the text was saved as it was in the given state.
    ///
    /// @param savedAt the [#state()] when the saved text was taken
    public void saved(final long savedAt) {
        this.savedState = savedAt;
        updateModified();
    }

    // undoes or redoes the last edit; the text goes back to a state it had
    private void step(final boolean back) {
        final var before = this.version;
        this.stepping = true;
        try {
            this.area.executeDefault(back ? RichTextArea.Tag.UNDO : RichTextArea.Tag.REDO);
        } finally {
            this.stepping = false;
        }
        if (this.version != before) {
            this.position = Math.clamp(this.position + (back ? -1L : 1L), 0, this.states.size() - 1);
            updateModified();
        }
    }

    // the undo history starts anew with the text as it is
    private void newHistory() {
        this.states.clear();
        this.states.add(this.version);
        this.position = 0;
        updateHistory();
    }

    // tells whether there is something to undo or redo
    private void updateHistory() {
        this.undoable.set(this.position > 0);
        this.redoable.set(this.position < this.states.size() - 1);
    }

    // called whenever the position in the history or the saved state changed
    private void updateModified() {
        this.modified.set(state() != this.savedState);
        updateHistory();
    }

    /// Whether there is an edit to undo. The history of the editor decides, since the area may still offer a redo
    /// after its history was cleared.
    ///
    /// @return `true` while there is one
    public ObservableValue<Boolean> undoableProperty() {
        return this.undoable.getReadOnlyProperty();
    }

    /// Whether there is an undone edit to redo.
    ///
    /// @return `true` while there is one
    public ObservableValue<Boolean> redoableProperty() {
        return this.redoable.getReadOnlyProperty();
    }

    /// Whether a text is selected that can be cut.
    ///
    /// @return `true` while a text is selected and the text can be edited
    public ObservableValue<Boolean> cuttableProperty() {
        return this.area.editableProperty()
                .flatMap(editable -> editable ? copyableProperty() : new SimpleBooleanProperty());
    }

    /// Whether a text is selected that can be copied.
    ///
    /// @return `true` while a text is selected
    public ObservableValue<Boolean> copyableProperty() {
        return this.area.selectionProperty().map(selection -> !selection.isCollapsed()).orElse(false);
    }

    /// Whether a text can be pasted.
    ///
    /// @return `true` while the text can be edited
    public ObservableValue<Boolean> pasteableProperty() {
        return this.area.editableProperty();
    }

    /// Marks problems in the text, replacing the marks before.
    ///
    /// @param newMarks the marks, ordered by line, of the text as it is now
    public void marks(final List<Mark> newMarks) {
        final var old = this.marks.get();
        this.marksVersion = this.version;
        this.marks.set(List.copyOf(newMarks));
        repaint(old);
        repaint(newMarks);
    }

    /// Tells whether the marks were found for the text as it is now, so their corrections still fit it; after an
    /// edit they only moved with their lines.
    ///
    /// @return `true` if the text was checked since its last edit
    public boolean marksCurrent() {
        return this.marksVersion == this.version;
    }

    /// Returns the corrections offered at a position: those of the marks under the character after it or before it,
    /// otherwise those of every mark of the line. They fit the text only while [#marksCurrent()].
    ///
    /// @param line the index of the line
    /// @param column the index of the character before which the position lies
    /// @return the corrections, each once
    public List<Fix> fixesAt(final int line, final int column) {
        if (line < 0 || line >= this.area.getParagraphCount()) {
            return List.of();
        }
        return Mark.fixesAt(marksOf(line), column, this.area.getPlainText(line).length());
    }

    /// Returns the corrections offered at the caret, like [#fixesAt(int, int)].
    ///
    /// @return the corrections, each once
    public List<Fix> fixesAtCaret() {
        final var caret = this.area.getCaretPosition();
        return caret == null ? List.of() : fixesAt(caret.index(), caret.offset());
    }

    /// Sets what is done with a correction that the user picks from a menu of the editor.
    ///
    /// @param action receives the correction; it applies it to the text
    public void onFix(final Consumer<Fix> action) {
        this.onFix = action;
    }

    /// Shows a menu of corrections at the caret; without corrections it says that there are none.
    ///
    /// @param fixes the corrections, as [#fixesAtCaret()] returns them
    public void showFixes(final List<Fix> fixes) {
        this.contextMenu.hide();
        if (fixes.isEmpty()) {
            final var none = new MenuItem(Messages.get("quickFix.none"));
            none.setDisable(true);
            this.fixMenu.getItems().setAll(none);
        } else {
            this.fixMenu.getItems().setAll(fixItems(fixes));
        }
        final var anchor = caretOnScreen();
        this.fixMenu.show(this.area, anchor.getX(), anchor.getY());
    }

    /// Returns the menu of corrections at the caret.
    ///
    /// @return the menu; it is hidden unless [#showFixes(List)] opened it
    ContextMenu fixMenu() {
        return this.fixMenu;
    }

    /// Returns the menu of the right mouse button.
    ///
    /// @return the menu
    ContextMenu contextMenu() {
        return this.contextMenu;
    }

    /// Fills the menu of the right mouse button for a position: the corrections there, then undo, redo, cut, copy,
    /// paste and select all. A position outside of the selection moves the caret there first.
    ///
    /// @param position where the mouse was pressed, or the caret for a menu opened by keys
    void fillContextMenu(final TextPos position) {
        final var selection = this.area.getSelection();
        if (selection == null || position.compareTo(selection.getMin()) < 0
                || position.compareTo(selection.getMax()) > 0) {
            this.area.select(position);
        }
        final var items = new ArrayList<MenuItem>();
        final var fixes = marksCurrent() ? fixesAt(position.index(), position.offset()) : List.<Fix>of();
        if (!fixes.isEmpty()) {
            items.addAll(fixItems(fixes));
            items.add(new SeparatorMenuItem());
        }
        this.menuController.enable(this);
        items.addAll(this.editItems);
        this.contextMenu.getItems().setAll(items);
    }

    private void contextMenuRequested(final ContextMenuEvent event) {
        this.fixMenu.hide();
        final var caret = this.area.getCaretPosition();
        final var position = event.isKeyboardTrigger() ? caret
                : this.area.getTextPosition(event.getScreenX(), event.getScreenY());
        fillContextMenu(position == null ? (caret == null ? TextPos.ZERO : caret) : position);
    }

    private List<MenuItem> fixItems(final List<Fix> fixes) {
        return fixes.stream().map(fix -> {
            final var item = new MenuItem(fix.title());
            // the title comes from the language and is shown as it is
            item.setMnemonicParsing(false);
            item.setOnAction(_ -> this.onFix.accept(fix));
            return item;
        }).toList();
    }

    /// Returns where a menu at the caret opens: below the caret, or at the top left of the area if the caret is
    /// not shown.
    private Point2D caretOnScreen() {
        final var caret = this.area.lookup(".caret");
        if (caret != null) {
            final var bounds = caret.getBoundsInLocal();
            final var below = bounds.isEmpty() ? null : caret.localToScreen(bounds.getMinX(), bounds.getMaxY());
            if (below != null) {
                return below;
            }
        }
        final var corner = this.area.localToScreen(0, 0);
        return corner == null ? Point2D.ZERO : corner;
    }

    /// Returns the problems marked in the text; they move with the lines when the text is edited, and the marks
    /// of an edited line are removed until the text is checked again.
    ///
    /// @return the property; the marks are ordered by line
    public ReadOnlyObjectProperty<List<Mark>> marksProperty() {
        return this.marks.getReadOnlyProperty();
    }

    /// Moves the caret to a line and a column and shows them.
    ///
    /// @param line the index of the line
    /// @param column the index of the character in the line
    public void moveTo(final int line, final int column) {
        final var index = Math.clamp(line, 0, this.area.getParagraphCount() - 1);
        this.area.select(TextPos.ofLeading(index, Math.clamp(column, 0, this.area.getPlainText(index).length())));
        this.area.requestFocus();
    }

    /// Applies a change of the text that was found with [TextEdit#of(List, String)] for the text as it is now; the
    /// caret stays in its line. A small change is one edit that can be undone; a large one shows the new model and
    /// starts the undo history anew.
    ///
    /// @param edit the change
    public void apply(final TextEdit edit) {
        final var caret = this.area.getCaretPosition();
        if (edit.model().isPresent()) {
            final var model = edit.model().get();
            this.area.setModel(model);
            this.marks.set(List.of());
            decorate(model);
            this.area.clearUndoRedo();
            markModified();
            newHistory();
            this.editListeners.forEach(Runnable::run);
        } else {
            final var end = TextPos.ofLeading(edit.last(), this.area.getPlainText(edit.last()).length());
            this.area.replaceText(TextPos.ofLeading(edit.first(), 0), end, edit.replacement());
        }
        moveTo(caret == null ? 0 : caret.index(), caret == null ? 0 : caret.offset());
    }

    /// Uses the editing rules of a language: comments, brackets and indentation.
    ///
    /// @param newRules the rules
    public void editingRules(final EditingRules newRules) {
        this.rules = newRules;
        matchBrackets();
    }

    /// Returns the editing rules in use.
    ///
    /// @return the rules
    public EditingRules editingRules() {
        return this.rules;
    }

    /// Changes how many columns a tab takes.
    ///
    /// @param columns the columns, or empty for the default of the editor
    public void tabSize(final OptionalInt columns) {
        this.area.setTabSize(columns.orElse(this.defaultTabSize));
    }

    /// Returns how many columns a tab takes.
    ///
    /// @return the columns
    public int tabSize() {
        return this.area.getTabSize();
    }

    /// Changes the font of the text. It is set as the style of the editor too, so no style sheet takes its place.
    ///
    /// @param family the family, or empty for the default of the editor
    /// @param size the size in points, or empty for the default of the editor
    public void font(final Optional<String> family, final OptionalDouble size) {
        final var font = Font.font(family.orElse(Defaults.FONT.getFamily()), size.orElse(Defaults.FONT.getSize()));
        this.area.setFont(font);
        this.area.setStyle("-fx-font-family: \"" + font.getFamily().replace("\\", "\\\\").replace("\"", "\\\"")
                + "\"; -fx-font-size: " + font.getSize() + "px;");
    }

    /// Lets the editor show the text in the font of another one, also when that one changes.
    ///
    /// @param other the editor whose font is taken
    public void fontOf(final EditorView other) {
        this.area.fontProperty().bind(other.area.fontProperty());
        this.area.styleProperty().bind(other.area.styleProperty());
    }

    /// Returns the font an editor has before it is changed: Consolas at 13 points, or the monospaced font of the
    /// system where Consolas is missing.
    ///
    /// @return the default font
    public static Font defaultFont() {
        return Defaults.FONT;
    }

    /// Returns how many columns a tab takes before it is changed.
    ///
    /// @return the default columns
    public static int defaultTabSize() {
        return Defaults.TAB_SIZE;
    }

    // the defaults, made when they are first needed
    private static final class Defaults {

        private static final String FAMILY = "Consolas";
        private static final double SIZE = 13;
        private static final Font FONT = font();
        private static final int TAB_SIZE = new CodeArea().getTabSize();

        private static Font font() {
            final var font = Font.font(FAMILY, SIZE);
            return font.getFamily().equals(FAMILY) ? font : Font.font("Monospaced", SIZE);
        }
    }

    /// Gives the matches of a search a background. They are found in the background, so a slow pattern does not
    /// stop the user interface; until they are found again after an edit, the ones before stay.
    ///
    /// @param matches the matches in the order of the text, or none to show no matches
    public void showMatches(final List<Match> matches) {
        this.matches = List.copyOf(matches);
        final var model = this.area.getModel();
        model.fireStyleChangeEvent(TextPos.ZERO, model.getDocumentEnd());
    }

    /// Shows how the text differs from a text it is compared with: whole lines get a background colour, and the
    /// characters that differ within them a background of their own.
    ///
    /// @param lines the background colour of each line that differs, by its index
    /// @param characters the characters that differ, in the order of the text
    public void showDifferences(final Map<Integer, Color> lines, final List<Difference> characters) {
        this.differentLines = Map.copyOf(lines);
        this.differences = List.copyOf(characters);
        final var model = this.area.getModel();
        model.fireStyleChangeEvent(TextPos.ZERO, model.getDocumentEnd());
    }

    /// Draws every space as a dot and every tab as a line, or stops it.
    ///
    /// @param shown `true` to draw them
    public void showWhitespace(final boolean shown) {
        this.whitespaceShown.set(shown);
    }

    /// Tells whether spaces and tabs are drawn.
    ///
    /// @return `true` if they are drawn
    public boolean whitespaceShown() {
        return this.whitespaceShown.get();
    }

    /// Lets the editor draw spaces and tabs whenever another one does.
    ///
    /// @param other the editor that is followed
    public void whitespaceOf(final EditorView other) {
        this.whitespaceShown.bind(other.whitespaceShown);
    }

    /// Closes brackets and quotes as they are typed, or stops it; what the language completes, such as an end
    /// tag, is completed only while they are closed.
    ///
    /// @param closing `true` to close them
    public void autoClose(final boolean closing) {
        this.autoClose = closing;
        this.closers = AutoClose.Closers.NONE;
    }

    /// Tells whether brackets and quotes are closed as they are typed.
    ///
    /// @return `true` if they are
    public boolean autoCloses() {
        return this.autoClose;
    }

    /// Lets long lines continue in the next row instead of running beyond the right edge, or stops it. While the
    /// editor is compared with a file, its lines do not wrap, so that they stay next to the lines of the file.
    ///
    /// @param wrapped `true` to wrap long lines
    public void wrap(final boolean wrapped) {
        this.wrapWanted = wrapped;
        this.area.setWrapText(this.wrapWanted && !this.wrapSuspended);
    }

    /// Tells whether long lines wrap, as far as the editor is not compared with a file.
    ///
    /// @return `true` if they wrap
    public boolean wraps() {
        return this.wrapWanted;
    }

    /// Stops wrapping long lines while the editor is compared with a file, or wraps them again as before.
    ///
    /// @param suspended `true` while it is compared
    public void suspendWrap(final boolean suspended) {
        this.wrapSuspended = suspended;
        wrap(this.wrapWanted);
    }

    /// Selects a piece of a line and shows it.
    ///
    /// @param line the index of the line
    /// @param start the column of the first character
    /// @param end the column after the last character
    public void select(final int line, final int start, final int end) {
        this.area.select(TextPos.ofLeading(line, start), TextPos.ofLeading(line, end));
    }

    /// Comments the selected lines out, or in again if they are all commented out; nothing happens for a language
    /// without comments.
    public void toggleComment() {
        final var range = selectedLines();
        if (range == null) {
            return;
        }
        Comments.toggle(lines(range[0], range[1]), this.rules)
                .ifPresent(changed -> replaceLines(range[0], range[1], changed));
    }

    /// Moves the selected lines one level of indentation deeper or back.
    ///
    /// @param back `true` to move them back
    public void indent(final boolean back) {
        final var range = selectedLines();
        if (range != null) {
            replaceLines(range[0], range[1],
                    Indentation.shift(lines(range[0], range[1]), this.rules.indent().unit(), back));
        }
    }

    /// Duplicates the selected lines below them; the selection moves to the copy. Like the other line commands it
    /// does nothing in an editor that is not editable.
    public void duplicateLines() {
        final var range = selectedLines();
        if (range != null && this.area.isEditable()) {
            changeLines(Lines.duplicate(lines(), range[0], range[1]));
        }
    }

    /// Moves the selected lines one line up or down; nothing happens at the start or the end of the text.
    ///
    /// @param up `true` to move them up
    public void moveLines(final boolean up) {
        final var range = selectedLines();
        if (range != null && this.area.isEditable()) {
            Lines.move(lines(), range[0], range[1], up).ifPresent(this::changeLines);
        }
    }

    /// Deletes the selected lines with their line separator; the caret keeps its column in the line that takes
    /// their place.
    public void deleteLines() {
        final var range = selectedLines();
        if (range == null || !this.area.isEditable()) {
            return;
        }
        final var column = this.area.getSelection().getCaret().offset();
        replace(Lines.delete(lines(), range[0], range[1]));
        final var line = Math.min(range[0], this.area.getParagraphCount() - 1);
        this.area.select(TextPos.ofLeading(line, Math.min(column, this.area.getPlainText(line).length())));
    }

    /// Applies a change of whole lines and moves the selection with the lines.
    private void changeLines(final Lines.Change change) {
        final var selection = this.area.getSelection();
        replace(change);
        final var shift = change.shift();
        this.area.select(TextPos.ofLeading(selection.getAnchor().index() + shift, selection.getAnchor().offset()),
                TextPos.ofLeading(selection.getCaret().index() + shift, selection.getCaret().offset()));
    }

    /// Replaces whole lines as one edit.
    private void replace(final Lines.Change change) {
        final var end = TextPos.ofLeading(change.last(), this.area.getPlainText(change.last()).length());
        this.area.replaceText(TextPos.ofLeading(change.first(), 0), end, String.join("\n", change.lines()));
    }

    /// Selects the next marked problem after the selection, or the one before it; after the last one the first
    /// follows, and before the first one the last.
    ///
    /// @param back `true` for the problem before
    public void nextMark(final boolean back) {
        final var selection = this.area.getSelection();
        if (selection == null) {
            return;
        }
        final var start = selection.getMin();
        Mark.next(this.marks.get(), start.index(), start.offset(), selection.isCollapsed(), back).ifPresent(mark -> {
            final var length = this.area.getPlainText(mark.line()).length();
            select(mark.line(), Math.min(mark.start(), length), Math.min(mark.end(), length));
            this.area.requestFocus();
        });
    }

    /// Grows the selection one step along the structure of the text: to the word, the token, the content of the
    /// enclosing brackets, the brackets with it, whole lines and all of the text.
    public void expandSelection() {
        final var selection = this.area.getSelection();
        final var model = this.area.getModel();
        if (selection == null || model == null) {
            return;
        }
        final var current = range(selection.getMin(), selection.getMax());
        if (!current.equals(this.expanded) || this.version != this.expandedAt) {
            this.expansions.clear();
        }
        final var decorator = model instanceof final CodeTextModel code
                && code.getDecorator() instanceof final HighlightDecorator found ? found : null;
        final var counts = decorator == null ? Brackets.Position.ALL : decorator.codeNear();
        Selections.expand(this.area::getPlainText, model.size(), current,
                line -> decorator == null ? List.of() : decorator.tokensNear(line), this.rules.brackets(), counts)
                .ifPresent(larger -> {
                    this.expansions.push(current);
                    selectRange(larger);
                });
    }

    /// Takes back the last step of [#expandSelection], as long as neither the selection nor the text changed
    /// since.
    public void shrinkSelection() {
        final var selection = this.area.getSelection();
        if (selection == null || this.expansions.isEmpty()) {
            return;
        }
        if (!range(selection.getMin(), selection.getMax()).equals(this.expanded)
                || this.version != this.expandedAt) {
            this.expansions.clear();
            return;
        }
        selectRange(this.expansions.pop());
    }

    private static Selections.Range range(final TextPos start, final TextPos end) {
        return new Selections.Range(start.index(), start.offset(), end.index(), end.offset());
    }

    private void selectRange(final Selections.Range range) {
        this.area.select(TextPos.ofLeading(range.startLine(), range.startColumn()),
                TextPos.ofLeading(range.endLine(), range.endColumn()));
        this.expanded = range;
        this.expandedAt = this.version;
    }

    /// Returns the messages of the problems marked at a character, one per line.
    ///
    /// @param line the index of the line
    /// @param column the index of the character
    /// @return the messages, empty if no problem is marked there
    String problemsAt(final int line, final int column) {
        return String.join("\n", marksAt(line, column).stream().map(Mark::message).toList());
    }

    /// Returns the marks at a character.
    private List<Mark> marksAt(final int line, final int column) {
        if (line < 0 || line >= this.area.getParagraphCount()) {
            return List.of();
        }
        return Mark.at(marksOf(line), column, this.area.getPlainText(line).length());
    }

    /// Shows the messages of the problems under the mouse.
    private void hover(final MouseEvent event) {
        // the area takes the position on the screen
        final var position = this.area.getTextPosition(event.getScreenX(), event.getScreenY());
        if (position == null || beyondLine(position, event)) {
            showProblems(List.of());
        } else {
            showProblemsAt(position.index(), position.charIndex());
        }
    }

    /// Shows the messages of the problems marked at a character, as when the mouse rests on it.
    ///
    /// @param line the index of the line
    /// @param column the index of the character
    void showProblemsAt(final int line, final int column) {
        showProblems(marksAt(line, column));
    }

    /// Tells whether the mouse is right of the end of its line: the area gives the end of the line there, as on the
    /// right half of the last character, but as far left as the last character is wide it still gives the end.
    private boolean beyondLine(final TextPos position, final MouseEvent event) {
        final var text = this.area.getPlainText(position.index());
        final var length = text.length();
        if (length == 0 || position.offset() < length) {
            return length == 0;
        }
        final var last = text.charAt(length - 1);
        final var character = new Text(last == '\t' ? "0".repeat(this.area.getTabSize()) : String.valueOf(last));
        character.setFont(this.area.getFont());
        final var left = this.area.getTextPosition(event.getScreenX() - character.getLayoutBounds().getWidth(),
                event.getScreenY());
        return left == null || left.index() != position.index() || left.offset() >= length;
    }

    /// Shows the messages of the problems under the mouse, or hides them.
    ///
    /// @param shown the marks under the mouse, or none to hide the messages
    private void showProblems(final List<Mark> shown) {
        if (shown.equals(this.problemMarks)) {
            return;
        }
        this.problemMarks = List.copyOf(shown);
        if (this.problemTipShown) {
            // installed anew, the tip appears where the mouse rests now
            Tooltip.uninstall(this.area, this.problemTip);
            this.problemTipShown = false;
        }
        if (!shown.isEmpty()) {
            this.problemTip.setText(String.join("\n", shown.stream().map(Mark::message).toList()));
            Tooltip.install(this.area, this.problemTip);
            this.problemTipShown = true;
        }
    }

    /// Returns the marks whose messages are shown.
    ///
    /// @return the marks, none while the messages are hidden
    List<Mark> problemsShown() {
        return this.problemMarks;
    }

    /// Breaks the line at the caret; the new line gets the indentation the language wants.
    public void newLine() {
        final var selection = this.area.getSelection();
        if (selection == null) {
            return;
        }
        final var min = selection.getMin();
        final var max = selection.getMax();
        final var before = this.area.getPlainText(min.index()).substring(0, min.offset());
        final var after = this.area.getPlainText(max.index()).substring(max.offset());
        final var model = this.area.getModel();
        final var literal = model instanceof final CodeTextModel code
                && code.getDecorator() instanceof final HighlightDecorator decorator
                && decorator.literal(min.index(), this.area.getPlainText(min.index()));
        final var line = min.index();
        final var insertion = Indentation.newLine(before, after, () -> textBefore(line, before), this.rules,
                literal);
        final var start = min.offset() - insertion.removed();
        this.area.replaceText(TextPos.ofLeading(min.index(), start), max, insertion.text());
        final var head = insertion.text().substring(0, insertion.caret());
        final var breaks = (int) head.chars().filter(character -> character == '\n').count();
        final var column = breaks == 0 ? start + head.length() : head.length() - head.lastIndexOf('\n') - 1;
        this.area.select(TextPos.ofLeading(min.index() + breaks, column));
    }

    // the text from the start to a place in a line, lines separated by \n
    private String textBefore(final int line, final String before) {
        final var text = new StringBuilder();
        for (var index = 0; index < line; index++) {
            text.append(this.area.getPlainText(index)).append('\n');
        }
        return text.append(before).toString();
    }

    private void keyPressed(final KeyEvent event) {
        if (!this.area.isEditable() || event.isControlDown() || event.isAltDown() || event.isMetaDown()
                || event.isShortcutDown()) {
            return;
        }
        if (event.getCode() == KeyCode.ENTER) {
            newLine();
            event.consume();
        } else if (event.getCode() == KeyCode.BACK_SPACE) {
            if (this.autoClose && deletePair()) {
                event.consume();
            }
        } else if (event.getCode() == KeyCode.TAB) {
            final var selection = this.area.getSelection();
            if (event.isShiftDown() || selection != null && selection.getMin().index() != selection.getMax().index()) {
                indent(event.isShiftDown());
            } else if (selection != null) {
                final var min = selection.getMin();
                final var unit = this.rules.indent().unit();
                this.area.replaceText(min, selection.getMax(), unit);
                this.area.select(TextPos.ofLeading(min.index(), min.offset() + unit.length()));
            }
            event.consume();
        }
    }

    /// Typing completes what the language completes, closes brackets and quotes, types over the partners it
    /// inserted and encloses a selection; a closing bracket typed at the start of a line moves the line one level
    /// back.
    private void keyTyped(final KeyEvent event) {
        final var typed = event.getCharacter();
        final var selection = this.area.getSelection();
        if (!this.area.isEditable() || typed.length() != 1 || selection == null) {
            return;
        }
        final var character = typed.charAt(0);
        if (this.area.hasNonEmptySelection()) {
            final var partner = this.autoClose ? AutoClose.partner(character, this.rules) : Optional.<Character>empty();
            partner.ifPresent(close -> {
                enclose(selection.getMin(), selection.getMax(), typed, String.valueOf(close));
                event.consume();
            });
            return;
        }
        final var caret = selection.getCaret();
        final var line = this.area.getPlainText(caret.index());
        final var before = line.substring(0, caret.offset());
        final var after = line.substring(caret.offset());
        if (this.autoClose && autoClose(caret, before, after, character)) {
            event.consume();
            return;
        }
        Indentation.closing(before, character, this.rules).ifPresent(start -> {
            this.area.replaceText(TextPos.ofLeading(caret.index(), 0), caret, start + typed);
            this.area.select(TextPos.ofLeading(caret.index(), start.length() + 1));
            event.consume();
        });
    }

    /// Completes what the language completes after a typed character, or closes, or types over a bracket or a
    /// quote.
    ///
    /// @return `true` if the character was handled
    private boolean autoClose(final TextPos caret, final String before, final String after, final char typed) {
        final var line = caret.index();
        final var completion = AutoClose.complete(this.area::getPlainText, line, before, after, typed, this.rules);
        if (completion.isPresent()) {
            final var text = completion.get().lineStart() + completion.get().text();
            this.area.replaceText(TextPos.ofLeading(line, 0), caret, text);
            this.area.select(TextPos.ofLeading(line, text.length()));
            this.closers = AutoClose.Closers.NONE;
            return true;
        }
        final var found = AutoClose.typed(before, after, typed, this.rules, inCode(caret),
                this.closers.at(line, after));
        if (found.isEmpty()) {
            return false;
        }
        final var edit = found.get();
        if (edit.remove() != edit.text().length()) {
            this.area.replaceText(caret, TextPos.ofLeading(line, caret.offset() + edit.remove()), edit.text());
        }
        // a partner that is typed over stays as it is, so undo has nothing to take back
        this.area.select(TextPos.ofLeading(line, caret.offset() + edit.caret()));
        this.closers = edit.closersAfter(line, after);
        return true;
    }

    /// Backspace between an opening bracket or a quote and the partner the editor inserted for it deletes both.
    ///
    /// @return `true` if it did
    private boolean deletePair() {
        final var selection = this.area.getSelection();
        if (selection == null || this.area.hasNonEmptySelection()) {
            return false;
        }
        final var caret = selection.getCaret();
        final var line = this.area.getPlainText(caret.index());
        final var after = line.substring(caret.offset());
        final var inserted = this.closers.at(caret.index(), after);
        if (!AutoClose.deletesPair(line.substring(0, caret.offset()), after, this.rules, inserted)) {
            return false;
        }
        this.area.replaceText(TextPos.ofLeading(caret.index(), caret.offset() - 1),
                TextPos.ofLeading(caret.index(), caret.offset() + 1), "");
        this.closers = new AutoClose.Closers(caret.index(), inserted.substring(1), this.closers.rest());
        return true;
    }

    /// Encloses the text between two positions and keeps it selected.
    private void enclose(final TextPos start, final TextPos end, final String open, final String close) {
        final var lines = lines(start.index(), end.index());
        final var last = lines.size() - 1;
        lines.set(last, lines.get(last).substring(0, end.offset()));
        lines.set(0, lines.get(0).substring(start.offset()));
        this.area.replaceText(start, end, open + String.join("\n", lines) + close);
        final var shift = start.index() == end.index() ? open.length() : 0;
        this.area.select(TextPos.ofLeading(start.index(), start.offset() + open.length()),
                TextPos.ofLeading(end.index(), end.offset() + shift));
        this.closers = AutoClose.Closers.NONE;
    }

    /// Tells whether the caret stands in code: not inside a string or a comment.
    private boolean inCode(final TextPos caret) {
        final var model = this.area.getModel();
        if (!(model instanceof final CodeTextModel code
                && code.getDecorator() instanceof final HighlightDecorator decorator)) {
            return true;
        }
        final var line = caret.index();
        return decorator.inCode(line, caret.offset(), this.area.getPlainText(line).length());
    }

    /// Returns the first and the last selected line; a selection that ends at the start of a line leaves it out.
    private int[] selectedLines() {
        final var selection = this.area.getSelection();
        if (selection == null) {
            return null;
        }
        final var first = selection.getMin().index();
        final var end = selection.getMax();
        return new int[] {first, end.index() > first && end.offset() == 0 ? end.index() - 1 : end.index()};
    }

    private List<String> lines(final int first, final int last) {
        final var result = new ArrayList<String>(last - first + 1);
        for (var index = first; index <= last; index++) {
            result.add(this.area.getPlainText(index));
        }
        return result;
    }

    /// Replaces whole lines as one edit and selects them.
    private void replaceLines(final int first, final int last, final List<String> replacement) {
        if (replacement.equals(lines(first, last))) {
            return;
        }
        final var end = TextPos.ofLeading(last, this.area.getPlainText(last).length());
        this.area.replaceText(TextPos.ofLeading(first, 0), end, String.join("\n", replacement));
        final var newLast = first + replacement.size() - 1;
        this.area.select(TextPos.ofLeading(first, 0), TextPos.ofLeading(newLast, replacement.getLast().length()));
    }

    /// Finds the partner of the bracket at the caret and shows both.
    private void matchBrackets() {
        final var caret = this.area.getCaretPosition();
        final var model = (CodeTextModel) this.area.getModel();
        final var found = caret == null || model == null ? Optional.<Brackets.Pair>empty()
                : Brackets.match(model::getPlainText, model.size(), this.rules.brackets(), caret.index(),
                        caret.offset(), code(model));
        if (found.equals(this.brackets)) {
            return;
        }
        final var old = this.brackets;
        this.brackets = found;
        old.ifPresent(this::repaint);
        found.ifPresent(this::repaint);
    }

    private static Brackets.Position code(final CodeTextModel model) {
        return model.getDecorator() instanceof final HighlightDecorator decorator ? decorator.code()
                : Brackets.Position.ALL;
    }

    private void repaint(final Brackets.Pair pair) {
        final var model = this.area.getModel();
        for (final var line : new int[] {pair.line(), pair.partnerLine()}) {
            if (line < model.size()) {
                model.fireStyleChangeEvent(TextPos.ofLeading(line, 0),
                        line + 1 < model.size() ? TextPos.ofLeading(line + 1, 0) : model.getDocumentEnd());
            }
        }
    }

    /// Returns the backgrounds of one line, for the decorator: the matching brackets, the search matches, the
    /// characters that differ from a compared text and, if they are drawn, the spaces and tabs.
    List<Span> spansOf(final int line) {
        final var result = new ArrayList<Span>();
        this.brackets.ifPresent(pair -> {
            if (pair.line() == line) {
                result.add(new Span(pair.column(), pair.column() + 1, "bracket-match"));
            }
            if (pair.partnerLine() == line) {
                result.add(new Span(pair.partnerColumn(), pair.partnerColumn() + 1, "bracket-match"));
            }
        });
        for (var index = firstMatch(line); index < this.matches.size() && this.matches.get(index).line() == line
                && result.size() < MAX_SPANS; index++) {
            final var match = this.matches.get(index);
            result.add(new Span(match.start(), match.end(), "search-match"));
        }
        for (var index = firstDifference(line); index < this.differences.size()
                && this.differences.get(index).line() == line && result.size() < MAX_SPANS; index++) {
            final var difference = this.differences.get(index);
            result.add(new Span(difference.start(), difference.end(), "diff-char"));
        }
        if (this.whitespaceShown.get()) {
            // drawn last, so a dot stays visible on the background of a match; with a limit of their own, so that many
            // matches do not take their place
            final var text = this.area.getPlainText(line);
            final var limit = result.size() + MAX_WHITESPACE;
            for (var column = 0; column < text.length() && result.size() < limit; column++) {
                final var character = text.charAt(column);
                if (character == ' ') {
                    result.add(new Span(column, column + 1, "whitespace-space"));
                } else if (character == '\t') {
                    result.add(new Span(column, column + 1, "whitespace-tab"));
                }
            }
        }
        return result;
    }

    /// Returns the index of the first difference in a line or after it.
    private int firstDifference(final int line) {
        var low = 0;
        var high = this.differences.size();
        while (low < high) {
            final var middle = (low + high) >>> 1;
            if (this.differences.get(middle).line() < line) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /// Returns the index of the first match in a line or after it.
    private int firstMatch(final int line) {
        var low = 0;
        var high = this.matches.size();
        while (low < high) {
            final var middle = (low + high) >>> 1;
            if (this.matches.get(middle).line() < line) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private void decorate(final CodeTextModel model) {
        model.setDecorator(new HighlightDecorator(this.highlighter, model, this::marksOf, this::spansOf,
                line -> this.differentLines.get(line)));
    }

    /// Returns the marks of one line, for the decorator.
    private List<Mark> marksOf(final int line) {
        final var all = this.marks.get();
        if (all.isEmpty()) {
            return List.of();
        }
        return all.stream().filter(mark -> mark.line() == line).toList();
    }

    /// Moves the marks below an edit with their lines and removes the marks of the edited lines.
    private void shiftMarks(final ContentChange change) {
        final var old = this.marks.get();
        if (old.isEmpty()) {
            return;
        }
        final var first = change.getStart().index();
        final var last = change.getEnd().index();
        final var shift = change.getLinesAdded() - (last - first);
        final var moved = new ArrayList<Mark>(old.size());
        for (final var mark : old) {
            if (mark.line() < first) {
                moved.add(mark);
            } else if (mark.line() > last) {
                moved.add(mark.moved(shift));
            }
        }
        if (moved.size() != old.size() || shift != 0) {
            this.marks.set(List.copyOf(moved));
        }
    }

    /// Shows the lines of some marks again.
    private void repaint(final List<Mark> changed) {
        if (changed.isEmpty()) {
            return;
        }
        final var model = (CodeTextModel) this.area.getModel();
        final var size = model.size();
        final var from = Math.min(changed.getFirst().line(), size - 1);
        final var to = changed.getLast().line() + 1;
        model.fireStyleChangeEvent(TextPos.ofLeading(from, 0),
                to < size ? TextPos.ofLeading(to, 0) : model.getDocumentEnd());
    }

    /// Tells whether the text was changed since it was loaded or saved.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty modifiedProperty() {
        return this.modified.getReadOnlyProperty();
    }

    /// Tells whether the text was changed since it was loaded or saved.
    ///
    /// @return `true` if the text was changed
    public boolean isModified() {
        return this.modified.get();
    }
}
