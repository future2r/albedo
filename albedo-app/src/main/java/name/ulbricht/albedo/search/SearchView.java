package name.ulbricht.albedo.search;

import javafx.application.Platform;
import javafx.scene.Node;

import name.ulbricht.albedo.Views;

/// The search in the files of the opened folder, shown on the left side of the window instead of the folder. The
/// layout is `SearchView.fxml`, the state and the search the [SearchViewModel].
public final class SearchView {

    private final SearchViewModel model;
    private final SearchController controller;
    private final Node root;

    private SearchView(final SearchViewModel model) {
        this.model = model;
        this.controller = new SearchController(model);
        this.root = Views.load(SearchView.class, this.controller);
    }

    /// Loads the view of a search.
    ///
    /// @param model the view model
    /// @return the view
    public static SearchView load(final SearchViewModel model) {
        return new SearchView(model);
    }

    /// Returns the view.
    ///
    /// @return the node of the view
    public Node node() {
        return this.root;
    }

    /// Shows the search, takes a selection within one line as the text to look for and gives its field the focus.
    public void open() {
        this.model.open();
        Platform.runLater(this.controller::focus);
    }
}
