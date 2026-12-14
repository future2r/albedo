package name.ulbricht.albedo.editor;

/// Characters of a line that differ from the text it is compared with; [EditorView#showDifferences] gives them a
/// background.
///
/// @param line the index of the line
/// @param start the column of the first character
/// @param end the column after the last character
public record Difference(int line, int start, int end) {
}
