package name.ulbricht.albedo.editor;

/// A piece of a line that gets a background, such as a matching bracket or a search match.
///
/// @param start the column of its first character
/// @param end the column after its last character
/// @param styleClass the style class of the background
record Span(int start, int end, String styleClass) {
}
