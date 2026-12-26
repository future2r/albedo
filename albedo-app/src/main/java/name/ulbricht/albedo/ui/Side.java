package name.ulbricht.albedo.ui;

/// What the left side of the main window shows; the bar on the left has a button for each.
enum Side {

    /// The tree of the opened folder, or the offer to open one.
    FOLDER,

    /// The search in the files of the opened folder.
    SEARCH,

    /// The structure of the selected document.
    STRUCTURE,

    /// The problems of the open documents.
    PROBLEMS
}
