package name.ulbricht.albedo.quickopen;

import javafx.scene.Node;

import name.ulbricht.albedo.Views;

/// Quick Open: a box over the editors that finds a file of the opened folder by its name, or a line or a symbol of the
/// selected document. The layout is `QuickOpenView.fxml`, the state and the search the [QuickOpenViewModel].
public final class QuickOpenView {

    private final QuickOpenViewModel model;
    private final QuickOpenController controller;
    private final Node root;

    private QuickOpenView(final QuickOpenViewModel model) {
        this.model = model;
        this.controller = new QuickOpenController(model);
        this.root = Views.load(QuickOpenView.class, this.controller);
    }

    /// Loads the view of Quick Open.
    ///
    /// @param model the view model
    /// @return the view
    public static QuickOpenView load(final QuickOpenViewModel model) {
        return new QuickOpenView(model);
    }

    /// Returns the view, a layer as large as the editors, shown only while Quick Open is.
    ///
    /// @return the node of the view
    public Node node() {
        return this.root;
    }

    /// Shows Quick Open with a text already typed and gives its field the focus.
    ///
    /// @param text the text, such as `:` to go to a line
    public void open(final String text) {
        this.model.open(text);
        this.controller.focusLater(text.length());
    }

    /// Shows Quick Open to go to a line of the selected document, with the line of the caret already typed and
    /// selected, so that typing replaces it.
    ///
    /// @param line the line of the caret, from 1
    public void openLine(final int line) {
        final var text = ":" + line;
        this.model.open(text);
        this.controller.focusLater(1);
    }

    /// Shows Quick Open with `@`, to go to a part of the structure of the selected document.
    public void openSymbols() {
        open(QuickOpenViewModel.SYMBOL);
    }

    /// Shows Quick Open, or hides it if it is shown.
    public void toggle() {
        if (this.model.shownProperty().get()) {
            this.model.close();
        } else {
            open("");
        }
    }
}
