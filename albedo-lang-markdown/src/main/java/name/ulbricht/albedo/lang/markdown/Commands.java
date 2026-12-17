package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.Document.Entry;
import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.LanguageCommand;

/// The commands of Markdown: a table of contents, aligning the table at the caret, copying the link to the heading
/// at the caret and ticking tasks.
final class Commands {

    /// The comment that starts a table of contents.
    static final String TOC_START = "<!-- toc -->";

    /// The comment that ends a table of contents.
    static final String TOC_END = "<!-- /toc -->";

    private static final Pattern TASK = Pattern.compile(
            "(?s)([ \\t]*(?:>[ \\t]?)*+[ \\t]*(?:[-+*]|\\d{1,9}[.)])[ \\t]+)"
            + "(?:\\[([ xX])\\]([ \\t]+|\\z))?(.*)");

    private static final Pattern SPECIAL = Pattern.compile("[\\\\`*_~\\[\\]<>&]");

    private Commands() {
    }

    /// Returns the commands, in the order of the menu.
    ///
    /// @return the commands
    static List<LanguageCommand> all() {
        return List.of(
                new LanguageCommand("toc", Texts.get("command.toc"), Commands::toc),
                new LanguageCommand("align-table", Texts.get("command.alignTable"), Commands::alignTable),
                new LanguageCommand("copy-anchor", Texts.get("command.copyAnchor"), Commands::copyAnchor),
                new LanguageCommand("toggle-task", Texts.get("command.toggleTask"), Commands::toggleTask));
    }

    /// Writes the table of contents between `<!-- toc -->` and `<!-- /toc -->`, or puts such a block at the line of
    /// the caret, but never before the end of the front matter. A start without an end is replaced by the whole block.
    /// Only comments of their own line count as these markers, not text in code blocks; headings inside the block
    /// itself do not count.
    static CommandResult toc(final CommandContext context) throws FormatException {
        final var text = context.text();
        final var document = Document.parse(text);
        final var start = marker(document, TOC_START, 0);
        final var end = start < 0 ? -1 : marker(document, TOC_END, start);
        final var headings = document.headings();
        final var anchors = Slugs.anchors(headings);
        final var lines = new ArrayList<String>();
        // the levels of the headings around the current one, the innermost first
        final var around = new ArrayDeque<Integer>();
        for (var index = 0; index < headings.size(); index++) {
            final var heading = headings.get(index);
            final var inside = start >= 0 && end >= 0 && heading.offset() > start && heading.offset() < end;
            if (!inside) {
                while (!around.isEmpty() && around.peek() >= heading.level()) {
                    around.pop();
                }
                lines.add("  ".repeat(around.size()) + "- " + link(Inlines.plain(heading.title()), anchors.get(index)));
                around.push(heading.level());
            }
        }
        if (lines.isEmpty()) {
            throw new FormatException(Texts.get("error.noHeadings"), context.caret());
        }
        final var block = TOC_START + "\n" + String.join("\n", lines) + "\n" + TOC_END;
        if (start >= 0) {
            final var after = end >= 0 ? end + TOC_END.length() : start + TOC_START.length();
            return new CommandResult.Replace(text.substring(0, start) + block + text.substring(after));
        }
        final var lineStart = text.lastIndexOf('\n', context.caret() - 1) + 1;
        final var front = document.lines().stream().filter(entry -> entry.line().kind() == Kind.FRONT_MATTER)
                .mapToInt(entry -> entry.end() + 1).max().orElse(-1);
        if (lineStart <= front) {
            // headings follow the front matter, so there is a line after it
            final var rest = text.substring(front);
            return new CommandResult.Replace(text.substring(0, front) + "\n" + block + "\n"
                    + (rest.startsWith("\n") ? "" : "\n") + rest);
        }
        final var rest = text.substring(lineStart);
        return new CommandResult.Replace(text.substring(0, lineStart) + block + "\n" + (rest.isEmpty() ? "" : "\n")
                + rest);
    }

    /// Returns a link to an anchor that shows a text as it is, with its special characters escaped if it would look
    /// different otherwise.
    private static String link(final String text, final String anchor) {
        final var link = "[" + text + "](#" + anchor + ")";
        return Inlines.plain(link).equals(text) ? link
                : "[" + SPECIAL.matcher(text).replaceAll("\\\\$0") + "](#" + anchor + ")";
    }

    /// Aligns the columns of the table at the caret.
    static CommandResult alignTable(final CommandContext context) throws FormatException {
        final var document = Document.parse(context.text());
        final var lines = document.lines();
        final var caret = lineAt(lines, context.caret());
        var delimiter = -1;
        for (var index = Math.max(0, caret - 1); index <= caret + 1 && index < lines.size(); index++) {
            if (lines.get(index).line().kind() == Kind.TABLE_DELIMITER) {
                delimiter = index;
            }
        }
        if (delimiter < 0 && lines.get(caret).line().kind() == Kind.TABLE_ROW) {
            delimiter = caret;
            while (lines.get(delimiter).line().kind() != Kind.TABLE_DELIMITER) {
                delimiter--;
            }
        }
        if (delimiter < 1) {
            throw new FormatException(Texts.get("error.noTable"), context.caret());
        }
        var last = delimiter;
        while (last + 1 < lines.size() && lines.get(last + 1).line().kind() == Kind.TABLE_ROW) {
            last++;
        }
        final var header = lines.get(delimiter - 1);
        final var dashes = lines.get(delimiter).text();
        // the header may stand further right, as text of a paragraph
        final var indent = dashes.substring(0, LineScanner.indentation(dashes));
        final var rows = new ArrayList<String>();
        for (var index = delimiter - 1; index <= last; index++) {
            rows.add(lines.get(index).text().strip());
        }
        final var aligned = new StringBuilder();
        for (final var row : Tables.align(rows)) {
            aligned.append(aligned.isEmpty() ? "" : "\n").append(indent).append(row);
        }
        final var text = context.text();
        return new CommandResult.Replace(text.substring(0, header.offset()) + aligned
                + text.substring(lines.get(last).end()));
    }

    /// Copies the link to the heading at or above the caret, such as `#getting-started`.
    static CommandResult copyAnchor(final CommandContext context) throws FormatException {
        final var document = Document.parse(context.text());
        final var caret = lineAt(document.lines(), context.caret());
        final var headings = document.headings();
        final var anchors = Slugs.anchors(headings);
        for (var index = headings.size() - 1; index >= 0; index--) {
            if (headings.get(index).first() <= caret) {
                return new CommandResult.Copy("#" + anchors.get(index));
            }
        }
        throw new FormatException(Texts.get("error.noHeading"), context.caret());
    }

    /// Ticks the tasks of the selected lines or the line of the caret, or unticks them if all are ticked; list
    /// items without a box get one.
    static CommandResult toggleTask(final CommandContext context) throws FormatException {
        final var text = context.text();
        final var from = text.lastIndexOf('\n', context.selectionStart() - 1) + 1;
        final var lineEnd = text.indexOf('\n', Math.max(from, context.selectionEnd()
                - (context.selectionEnd() > context.selectionStart() && context.selectionEnd() > 0
                        && text.charAt(context.selectionEnd() - 1) == '\n' ? 1 : 0)));
        final var to = lineEnd < 0 ? text.length() : lineEnd;
        final var lines = text.substring(from, to).split("\n", -1);
        var items = 0;
        var ticked = 0;
        var boxes = 0;
        for (final var line : lines) {
            final var matcher = TASK.matcher(line);
            if (matcher.matches()) {
                items++;
                if (matcher.group(2) != null) {
                    boxes++;
                    ticked += matcher.group(2).isBlank() ? 0 : 1;
                }
            }
        }
        if (items == 0) {
            throw new FormatException(Texts.get("error.noItem"), context.caret());
        }
        final var tick = boxes == 0 || ticked < boxes;
        final var result = new ArrayList<String>();
        for (final var line : lines) {
            final var matcher = TASK.matcher(line);
            if (!matcher.matches()) {
                result.add(line);
            } else if (matcher.group(2) == null) {
                result.add(matcher.group(1) + "[ ] " + matcher.group(4));
            } else {
                result.add(matcher.group(1) + (tick ? "[x]" : "[ ]") + matcher.group(3) + matcher.group(4));
            }
        }
        return new CommandResult.Replace(text.substring(0, from) + String.join("\n", result) + text.substring(to));
    }

    /// Returns the offset of a comment that stands alone on its line, at or after an offset, or -1 if there is none.
    private static int marker(final Document document, final String comment, final int from) {
        for (final var entry : document.lines()) {
            if (entry.offset() >= from && entry.line().kind() == Kind.COMMENT
                    && entry.text().strip().equals(comment)) {
                return entry.offset() + entry.text().indexOf(comment);
            }
        }
        return -1;
    }

    /// Returns the index of the line that holds an offset.
    private static int lineAt(final List<Entry> lines, final int offset) {
        var index = 0;
        while (index + 1 < lines.size() && lines.get(index + 1).offset() <= offset) {
            index++;
        }
        return index;
    }
}
