# Albedo

A small IDE for text files, built with Java 27 and JavaFX 27 – written to learn how an IDE works inside: documents and
encodings, a workspace tree, incremental syntax highlighting, formatting, and language support that comes from
separate modules.

Repository: <https://github.com/future2r/albedo>

## Status

All 17 milestones are done. Albedo creates, opens, edits, saves and closes text files (Ctrl+N, Ctrl+O, Ctrl+S,
Ctrl+Shift+S, Ctrl+W); a window without documents shows the first shortcuts. Each open file is a tab that marks
unsaved changes and asks before they are lost; undoing back to the saved text removes the mark. Leaving Albedo closes
the documents only once every question is answered, so Cancel keeps all of them open. Save As onto a file
that is open in another tab closes that tab, after asking if it has unsaved changes. The encoding of a file comes from its byte
order mark (UTF-8, UTF-16 and UTF-32), otherwise from a declaration the language finds in the file, otherwise it is
UTF-8 if the bytes are valid UTF-8, otherwise the one of `.editorconfig`, the fallback of the language or the encoding
of the system, in this order. The status
bar shows the caret position, the line ending, the encoding and the language; their menus convert the line
endings, switch the byte order mark, reopen the file in any encoding of the JDK or save it in any the JDK can write, and choose
the language.
A file saved in UTF-16 or UTF-32 gets a byte order mark, since nothing else would tell its encoding when it is read
again; the menu can take it away.
Characters an encoding cannot hold are listed before saving.

A folder opened with Ctrl+Shift+O is shown as a tree on the left until File > Close Folder; its folders are listed when they are expanded, and a double click
opens a file. The tree selects the file of the current tab and follows changes on the disk. A file that someone else
changed is read again; if it has unsaved changes, a bar above the editor asks first. The folder, the open files and
the window are restored on the next start. The bar at the left edge of the window shows the folder or the search on
the side; a click on the one that is shown hides the side, and the next click brings it back as wide as it was. View >
Side Bar does the same from the keyboard, View > Folder (Ctrl+Shift+E) shows the tree, and opening a folder shows it
too; a hidden side stays hidden after a restart.

The bar offers to compare the document with the file (Compare), and File > Compare with File on Disk does the same for
any document with a file and unsaved changes. The file then stands on the left, where it cannot be edited, the document
on the right, where editing goes on, and between them an overview shows each block in which they differ, joined across
both sides. Changed, added and removed lines get a colour, and within a changed line the characters that differ get a
background of their own. The bar counts the blocks and moves between them (Previous and Next, F7 and Shift+F7; a click
on a block in the overview selects it too); Take Over puts the lines of the file in place of the selected block, as
one edit that can be undone. Typing compares again when it pauses, a new change on the disk refreshes the left side,
and scrolling one side scrolls the other to the corresponding line. Reloading, keeping the changes or saving ends the
comparison. The texts are compared in the background with an own implementation of the algorithm of Eugene W. Myers
(line by line, then character by character within the lines of a changed block); a part so different that it would
take too long becomes one block.

The context menu of the tree creates files and folders, renames (F2) and deletes (Delete) them and shows them in the
file manager of the system. A deleted file goes to the trash; without a trash Albedo says that it deletes for good.
Open documents follow a renamed file or folder, and a new name finds the language again; a deleted file closes its
document unless it has unsaved changes. A file that is being saved is neither renamed nor deleted.

File > Recent Files and File > Recent Folders list the last ten files that were opened or saved under a new name and
the last ten folders that were opened, the most recent first; the files and folders of the last session that are
opened again at the start do not count. Without a document the welcome page shows the first five of each as links.
The lists follow what is renamed or deleted in the tree. Whether an entry still exists is checked in the background
when a list is shown; one that is gone is crossed out and stays until a click removes it or it exists again, and Clear
List empties a list. The lists are kept in the settings.

Quick Open (File > Go to File…, Ctrl+P) finds a file by its name in a box over the editors. Without a query it lists
the open documents and the files used last; a query finds the files of the opened folder, the open documents and the
files used last that contain its characters in their order, such as `edtabs` for `EditorTabs.java`. Matches in the
name rank above matches in the folder, and word starts and characters next to each other rank higher; open
documents and files used last come first among equal matches. A query with `/` looks in the whole path. `name:12` or
`name:12:5` opens the file at that line. The arrow keys and Page Up and Page Down select, Enter opens, and Esc, a
click elsewhere or Ctrl+P again closes the box. The files of the folder are indexed in the background when it is
opened and again whenever Quick Open is shown, and follow changes on the disk and in the tree; hidden files and the
files the search excludes are left out, symbolic links are not followed, and at most 100 000 files are indexed.

The editor finds and replaces text in a bar below it (Ctrl+F, Ctrl+H, F3 and Shift+F3), with switches for case, whole
words and regular expressions (`$1` in the replacement); it searches in the background, counts the matches and
gives each one a background, also found in the background, again after every edit. Replace All is one edit that can
be undone, unless it changes more than a million characters. Ctrl+G or a click on the position
in the status bar shows Quick Open with `:` and the line of the caret selected, which goes to a line (`:12`) or a
line and column (`:12:5`) of the selected document. The rules of the language add more: the bracket at the caret and its partner are
shown, Ctrl+/ comments the selected lines out and in again, Enter continues a list item or a quote where the language says so, keeps the indentation and goes one level deeper
after an opening bracket or a start tag, Tab and Shift+Tab move the selected lines, and a closing bracket typed on
an empty line moves it back. The Edit menu offers Undo, Redo, Cut, Copy and Paste only when the selected document can
do it, and works on whole lines too: Ctrl+D duplicates the selected lines below
them, Alt+Up and Alt+Down move them past the line next to them, and Ctrl+Shift+K deletes them; each is one edit that
can be undone. The selection stays on the lines that move, and goes to the copy of those that are duplicated.
Shift+Alt+Right grows the selection step by step: to the word,
to the string or other token, to the content of the enclosing brackets, to the brackets with it and on outward, to
whole lines and to all of the text; Shift+Alt+Left takes the steps back.

Edit > Find in Files (Ctrl+Shift+F) searches every file of the opened folder, in the background on the side where the
tree is; the folder button of the bar on the left goes back to the folder. It takes the same switches as the find
bar and globs of files to include and to exclude (`target` and `node_modules` unless the user says otherwise), skips
hidden files and folders, files that are not text and files over 10 MB, and reads each file with the encoding it would
be opened with.
An open document is searched as it is in its editor, unsaved changes included (marked with ●). The matches arrive
grouped by file while the search runs, with their lines and the matches highlighted; Enter or a double click opens
the file at a match, and F4 and Shift+F4 go to the next and the previous match from anywhere. A changed switch
searches again; the switches and globs are kept in the settings.

View > Structure (Ctrl+Shift+L), the third button of the bar on the left, shows the structure of the selected
document on the side, also without an opened folder: the keys and elements of JSON, the elements of XML with
the value of their attribute `id`, `name` or `key`, the elements of HTML with their `id` and classes, the keys of
Properties with the start of their values, the keys and items of YAML, the sections and keys of INI and EditorConfig
files, the headings of Markdown, the columns of CSV and TSV, and the warnings and errors of a log with their time. It
is found again in the background whenever typing pauses; an error does not empty it, the structure up to the error
stays and a line below says that symbols are missing, as it does when an object or element has more than 1000 symbols
or the document more than 20 000. The symbol at the caret is selected as the caret moves, a click or Enter goes to a
symbol, and a field above filters the symbols by name and keeps the symbols around them. Edit > Go to Symbol… (Ctrl+R)
shows Quick Open with `@`, which finds the symbols of the selected document by the characters of their names, as
Quick Open finds files, and lists them with their path in the notation of the language, such as
`$.servers[2].name` or `/project/build/plugins/plugin[2]`, and their line.

Typing an opening bracket or a quote inserts its partner after the caret, where code goes on: not in a string or a
comment, and not right before a word. Typing the partner then steps over it, Backspace between it and its opening
deletes both, and a bracket or quote typed on a selection encloses it. A language can complete more: XML and HTML complete
`</` to the end tag of the open element, and an end tag on a line of its own gets the indentation of its start tag.
Settings > Editor switches all of this off.

The View menu switches how every editor shows its text: Word Wrap (Alt+Z) lets long lines continue in the next row,
Show Whitespace draws a dot for every space and a line for every tab, and Ctrl++ and Ctrl+- (also on the number pad
and with Ctrl and the mouse wheel) zoom from 50 to 300 % of the font of the settings, Ctrl+0 back to 100 %. The
switches are kept for the next start and are also on the page Appearance of the settings; a document compared
with its file does not wrap, so that its lines stay next to those of the file.

Albedo follows the `.editorconfig` files of a file: those in its folder and above, up to one with `root = true`, the
nearer and the later sections winning. `indent_style` and `indent_size` decide what Tab, Enter and Shift+Tab insert
and how Format indents, before the unit of the language; `tab_width` is the width of a tab; both count from 1 to
32 columns, like the settings. `charset` and
`end_of_line` never change an existing file: the encoding is taken only for bytes that are not valid UTF-8, after a
byte order mark and a declaration in the file, and the line ending only for a file with a single line; a new
document takes both from the files of the opened folder. Before saving, `trim_trailing_whitespace` and
`insert_final_newline` clean up the text as one edit that can be undone; Save As follows the files of the new name.
The files are read when a document is opened or gets another name, not again when they change. The status bar shows
the indentation (in italics when it comes from `.editorconfig`); its menu chooses spaces or tabs for the document,
lists the properties that apply and opens their files.

File > Settings… (Ctrl+,) holds what the user chooses for every editor. The page Editor sets the font and its size,
the width of a tab, the indentation (as the language does, tabs, or a number of spaces) and the line ending of new
files (like the system, LF, CRLF or CR) and whether brackets and quotes are closed; Appearance sets the theme, the
wrapping of long lines and the drawing of whitespace; Languages lists every language whose formatter has
options and sets them. Apply and OK take effect at once in every open document, Cancel keeps what was applied, and
the values are kept for the next start. The indentation of a document comes from the choice in the status bar,
otherwise from `.editorconfig`, otherwise from the settings, otherwise from its language; the width of a tab and the
line ending of a new document likewise come from `.editorconfig` before the settings. An indentation chosen in the
settings is also what Format uses. The font list offers only fonts whose characters have one width, found in the
background. Code > Format Options… opens the settings on the page of the language of the current document.

Files are read and written in the background, on virtual threads, in pieces of one megabyte; the editor receives
the text of a large file ready to show, so the window never stops responding. Work that takes longer than a moment
appears on the left of the status bar with its progress; a click on it opens a menu that cancels it. File access on
the JavaFX thread fails, so every test that touches the user interface also proves that the thread is never blocked.

Language modules are plugins (see "Plugins" below). The language of a document comes from the user's choice, otherwise
from the file name, otherwise from its first characters, otherwise it is plain text. The first characters decide only
if they make one language likely or certain, and no other language as much; a text that could just possibly be a
language stays plain text. A new file
follows what is typed until the user picks a language in the status bar, where a guess from the content is shown in
italics; Save As with another name decides again, and the user's choices are restored with the session. A language
that brings a highlighter colours its text line by line: the state at each line start is kept, and after a change
only the lines up to the first one that starts as before are highlighted again, at most 2000 at once. A line far below
the highlighted ones is shown plain until the lines above it are highlighted in pieces, so the window keeps
responding. A new file takes the encoding of its language. The colours belong to generic token
types, so every language looks alike in both themes; View > Theme or the settings choose the light or the dark one,
or follow the system, also when it changes. Controls, menus and dialogs are flat, without the gradients of Modena;
messages carry their own icons in the colours of errors, warnings and questions. The user interface speaks English
and German, after the language of the system.

A language may also check a text, lay it out, escape characters and bring commands. Its validator runs in the
background when typing pauses; problems get a wavy line, red for errors and yellow for warnings, and the status bar
counts them and lists them in its menu. The mouse resting on a wavy line shows its message, and F8 and Shift+F8 select
the next and the previous problem, from the last one back to the first. A problem may bring quick fixes: Code > Quick
Fix… (Ctrl+.) lists those at the caret, or of its line, and the context menu of the editor lists those where the mouse
is, above cut, copy and paste; a fix changes the text as one edit that can be undone. When the text changed since the
last check, Ctrl+. checks it first. The Code menu formats the document (Shift+Alt+F) with the options the user chose for its
language (Format Options…) and lists the commands of the language; both replace only the lines that change, as one
edit that can be undone; a change of more than a million characters starts the undo history anew. A command sees the
caret and the selection and may put a text on the clipboard instead; when it cannot work on the text, it says why and
the caret goes to the error. When an encoding
cannot hold some characters, the language can write them as escapes instead of substitutes.

A validator may also compare a text with the other files in its folder. For an open file it takes the text in the
editor, changes that are not saved yet included, otherwise the file on the disk; the files are read in the background
and kept until they change. A document that was compared this way is checked again when another file in its folder is
edited, saved, closed, renamed or changes on the disk.

Properties files are the first language: keys, separators, values, escapes, comments and continued lines are
coloured; malformed Unicode escapes are errors and duplicate keys warnings. Formatting writes every entry as
`key = value`, removes whitespace at the start of lines, indents continued lines evenly and can align the separators
of a block; what a program reads never changes, which a test checks with `java.util.Properties`. Commands convert
non-ASCII characters to Unicode escapes and back, and sort the keys without regard to case, either in each block or in the whole file, where
the comments right above a property move with it and the comments that start the file stay there; the sort is
stable, so of a key that appears twice the last one still counts. The files of a resource bundle in one folder, such
as `messages.properties` and `messages_de_CH.properties`, are compared with each other if they share a key or one of
them has none yet: a key that another file of the bundle lacks is a warning where it stands, and the keys of another
file that this one lacks are named in one warning for each file at its first line. Quick fixes escape the backslash
of a malformed escape, remove either entry of a duplicate key and add the keys another file has with its values.
New files are UTF-8, files that
are not valid UTF-8 are read as ISO-8859-1.

JSON files (`.json`) and JSON with comments (`.jsonc`) are two languages of one module. Keys, strings, escapes,
numbers, literals, punctuation and comments are coloured; malformed strings, numbers and unknown words are errors, and
so is the first error of the structure, such as a missing comma, which ends the check. Comments and a comma before a
closing bracket are errors in JSON; in JSON with comments the comma is only a warning. A key that an object has twice
is a warning. Quick fixes remove a comma before a closing bracket, insert a missing comma, remove either entry of a
duplicate key (the comments of other entries stay) or a comment in JSON, write `True` or `NULL` as `true` and
`null`, write a control character in a string as an escape and add a missing closing quote. Formatting writes one entry or element per line with the chosen indentation, or everything compact on
one line; comments and blank lines between entries stay. A text with an error is not formatted: the caret goes to the
error. Characters an encoding cannot hold are written as Unicode escapes inside strings. A file without a known
extension that starts with an object or an array is recognized as JSON. Typing closes brackets and quotes.
Commands sort the entries of every object alphabetically by their keys, without regard to case, or only of the
object at the caret, without changing what a program reads: the entries move between the places of the entries before,
so indentation, line breaks and commas stay; a blank line ends a group that is sorted on its own, and the comments
before an entry and a comment that ends its line move with it. Copy JSON Path puts the path of the entry or element at the caret on the clipboard, such as
`$.servers[2].name` or `$['two words']`. Sorting needs a text without errors, the path only one without errors before
the caret.

XML files (`.xml`, `.xsd`, `.xsl`, `.xslt`, `.svg`, `.pom`) take their encoding from the XML declaration when they have
no byte order mark. Tags, names, attributes, values, references, comments, CDATA sections, processing instructions
and the document type are coloured. The JDK's parser checks that a text is well-formed and marks the first error;
nothing is loaded from outside, neither an external document type nor external entities. Quick fixes correct an end
tag of another element, either by its name or by closing the elements in between, remove an end tag without an open
element, add the end tags of the elements still open at the end, and write a stray `&` as `&amp;` and a `<` that
starts no tag as `&lt;`. When the root element names
its schemas with `xsi:noNamespaceSchemaLocation` or `xsi:schemaLocation` and they lie in the folder of the file, a
well-formed text is also checked against them, with the schemas they include or import from that folder; the errors
are marked at the names of their tags, and the text is checked again when a schema changes, in an editor or on the
disk. Schemas elsewhere, such as on the web, are left out without a word; a schema in the folder that is missing or
wrong is a warning at its location. Formatting puts every tag, comment and instruction on a line of its own, indented
by its depth; an element with text in it, or with `xml:space="preserve"`, keeps its content as it is, and references
and the document type stay as written. Compact, the items follow each other without the line breaks and indentation
between them and tags keep only the spaces they need; spaces within a line inside an element, which may separate
words, comments and the content of such elements stay. Characters
an encoding cannot hold become character references such as `&#x20AC;` in text and attribute values. Saving in another
encoding names it in the XML declaration, so the file is read back in the same encoding. A file that starts
with an XML declaration is XML; one that starts with a tag, a comment or a document type is likely XML, unless it is
HTML, also after comments. Typing closes the quotes of attribute values, and `</` is completed to the end tag of the open element.

INI files (`.ini`, `.cfg`) and EditorConfig files (`.editorconfig`) are two languages of one module, since they share
their syntax: sections in brackets, entries `key = value` and comments that start with `;` or `#`; a comment after a
value is part of the value. INI files also take `key: value`, and as Python's `configparser` reads them, such as
`setup.cfg` and `tox.ini`, a value goes on in the lines indented deeper than its entry, with comments between them; a
blank line ends it. EditorConfig files take only `=` and no such lines. Section names, keys, separators, values,
numbers, `true` and `false` and comments are coloured. A line that is neither a section, an entry, a comment nor goes
on with a value is an error, and so is a section without its `]`, with text after it or without a name; a key that a
section has twice is a warning, in INI files also a section that appears twice. Quick fixes comment such a line out,
add the `]`, remove the text after it and remove either entry of a duplicate key with the lines of its value. An
EditorConfig file is also checked against the specification: only `root` counts before the first section and only
there, known properties such as `indent_style`, `indent_size` or `charset` must have one of their values (a width of more than 32 columns,
which Albedo does not follow, is a warning), a key one or
two letters away from a known property of a section is probably misspelt, and a `[` or `{` of a glob that is not closed matches
itself; quick fixes remove the entry, put in one of the values or the known property, and in EditorConfig replace a `:`
by `=`. Ctrl+/ writes `;` in INI files and `#` in EditorConfig files, and typing `[` closes the bracket. The structure
shows the sections with their keys, and the keys before the first section on their own; a section without a name is
shown as `[]`. Formatting removes the whitespace around every line and writes each entry as `key = value`
(`key: value` with a colon), optionally aligned within a block; lines in which a value goes on keep their indentation,
and an INI entry with both `=` and `:`, such as `C:\Tools=1`, stays as written, since Windows separates at the `=` and
Python at the first of them. Section names, keys and values never change. A command sorts the keys without regard to
case in each block of entries and comments; an entry moves with the lines of its value and the comments right above
it, the comments that start a section or the text stay at its start, and the sort is stable; an INI entry indented
deeper than the one now above it takes the indentation of that one, or it would go on with its value. A text that
starts with a section with a plain name followed by an entry is likely INI, a section alone only possible, since a JSON array on one
line looks alike; one that starts with `root = true`, or with a glob section whose first entry is a known property, is
likely EditorConfig. INI files that are not valid UTF-8 are read in the encoding of the system; EditorConfig files are
UTF-8.

Log files (`.log`) are read by rules that fit the usual layouts of Logback, Log4j, Spring Boot, `java.util.logging`,
syslog, nginx and Python's `logging`. An entry starts with a line that begins with a time stamp or a level, such as
`[INFO]` or `SEVERE:`, and takes the lines below it, such as a stack trace; the two lines of `java.util.logging` are
one entry. The time stamp is coloured as a number, the level by how serious it is (errors, warnings, information,
details for debugging), threads in brackets, process numbers and loggers each in their own colour and quoted texts
of the message as strings; where the rules cannot tell the end of the prefix, only the time stamp and the level are
coloured. In a stack trace the frames are comments and the classes of the exceptions errors. The structure view
lists the warnings and errors with their time, and Go to Symbol finds them. Commands keep only the warnings and
errors, each with its stack trace, and copy the entry at the caret, or every entry the selection touches. A file
without a known extension whose first line starts an entry with a level is possibly a log, and likely one if
another entry with a level follows.

YAML files (`.yaml`, `.yml`) are read by an own lexer and parser that know what such files hold in practice: block
mappings and sequences by their indentation, flow collections in brackets, scalars without quotes, in single and in
double quotes and on several lines, block scalars with `|` and `>`, anchors, aliases and tags, explicit keys with `?`,
directives and several documents in one file. Keys, strings, numbers, `true`, `false` and `null` as YAML 1.2 resolves
them, escapes, indicators, brackets, anchors and aliases, tags, directives, the markers `---` and `...` and comments
are coloured; the content of a block scalar and the further lines of a scalar without quotes are strings. Errors are
tabs in the indentation, a line whose indentation matches no level, a line without `:` in a mapping, a mapping or a
sequence on the line of a key (`a: b: c`), a key that a mapping has twice (also written otherwise, such as `true` and
`True` or `0x10` and `16`), a string without its closing quote, an unknown escape, a value that starts with a reserved
character such as `@`, a bracket that is not closed or closes nothing, an alias of an unknown anchor, text after the
header of a block scalar and a directive without `---`; an anchor defined twice and an unknown directive are warnings.
Quick fixes replace the tabs, indent a line like the one above, add the `:` or a space after it, put a value in quotes,
remove either entry of a duplicate key, add the closing quote or bracket, escape the backslash and insert the `---`.
Ctrl+/ writes `#`, typing closes brackets and, where a value starts, quotes, and a new line goes one level deeper than
the key after a key without a value, also after `- name:`, one level deeper after a `-`, a block header or an opening
bracket, keeps the indentation of the content of a block scalar, and goes below `name` after `- name: x`. The structure
shows the keys with a preview of their values and the items of sequences by their index, each document on its own if
there are several. Formatting indents every level by the same number of spaces (two by default, or as `.editorconfig`
prescribes, in spaces, since YAML forbids tabs), optionally with sequences at the column of their key, puts one space
after `:` and `-` and lets comments take the indentation of the line after them; quoted scalars, flow collections and
the content of block scalars keep their layout, and the result is checked to mean the same. Commands sort the keys of
every block mapping or of the one at the caret, moving each entry with its value and the comments above it and keeping
an alias below its anchor and above an anchor that takes the same name again, and copy the path at the caret, such as
`.jobs.build.steps[2].run` or `.jobs.build."runs-on"`. A mapping in braces, or one that starts on the line of a `-`,
keeps its order; with the caret in it, the command for one mapping says so and sorts nothing. A text that starts with
`%YAML` is YAML, one that starts with `---` likely, unless a second `---` ends it and other text than YAML follows, as
after the front matter of Markdown; JSON, which is YAML too, stays JSON.

Markdown files (`.md`, `.markdown`, `.mdown`, `.mkd`, `.mkdn`) follow CommonMark with the tables, task lists,
strikethrough and bare links of GitHub. Headings, emphasis, strong emphasis, code spans and blocks, links and their
targets, images, quotes, list markers, task boxes, tables, link reference definitions, HTML, comments and front matter
are coloured; the colours of headings, emphasis, code and links are generic token types of their own. A heading
underlined on the next line keeps the colour of a paragraph, and emphasis does not run over a line break. The
structure view shows the headings as a tree. Warnings, with quick fixes, mark a link to a link label without definition
(a definition is added at the end), a link label defined twice (either definition goes), a code block that is never
closed (it is closed at the end), a heading more than one level below the one before (it moves up), a row of a table
with another number of cells than the header (cells are added or removed), a link to an anchor that no heading
has (it links to the closest one) and a link to a file of the same folder that does not exist; an address in the
text, such as `<name@example.org>`, is no file. Formatting removes
whitespace at the end of lines but keeps a hard line break, joins blank lines, puts blank lines around headings,
fences and breaks outside of lists, writes headings with a single space after their `#` and numbers ordered lists
on, where the lines of an item move along with a number that gets wider; options write every bullet as `-` (a list
that another bullet separates stays separate), write underlined headings with `#` and align the columns of tables, where cells beyond the header stay at the end of their row. Code,
HTML (`<pre>`, `<script>`, `<style>` and `<textarea>` up to their end tag) and front matter stay as they are. Commands
insert or update a table of contents between `<!-- toc -->` and `<!-- /toc -->`, align the table at the caret, copy the
link to the heading at or above the caret and tick the tasks of the selected lines. Enter after a list item starts
the next one, with the next number or an empty task box, and after a quote line continues the quote; Enter on an
empty item moves a nested item one level out and ends the list at the top. Typing closes brackets. A file whose
first line is a heading that starts with `#`, or that starts with front matter, is only possibly Markdown; with more
markup after the heading or after the end of the front matter, it is likely.

CSV files (`.csv`) and TSV files (`.tsv`, `.tab`) are two languages of one module; the first row is the header. A
CSV file separates its fields by a comma, a semicolon or a vertical bar, whichever its first line has most of outside
of quotes, so the files of spreadsheets that write semicolons work as well; TSV by a tab. In both a field may be in
double quotes, which hold delimiters, line breaks and doubled quotes, and blanks around a quoted field are padding.
Every column has a colour of its own, six colours in turn, and the names in the header are bold; delimiters are
punctuation, a doubled quote is an escape, and a quote out of place is an error. A quote without its partner, text
after a closing quote and a quote in a field without quotes are errors; a row with another number of fields than the
header, a blank line between the rows of a table with more than one column and a column name that an earlier column
has are warnings. Quick fixes add the closing quote at the end of its line, move the text into the quotes, quote the
field, add the missing fields, remove empty fields too many and remove the blank line. Formatting writes every field
in quotes only if it needs them, or every one if chosen, and can remove the spaces around values; in the header of a
CSV file a value with a comma, a semicolon or a vertical bar keeps its quotes, so the first line keeps its delimiter.
A text with an open quote is not formatted. The structure view lists the columns of the header, so Go to Symbol finds
a column by its name. Commands sort the rows by the column of the caret (as numbers if all values are numbers, in a
table not separated by commas also with a decimal comma such as `1.234,5`, otherwise as texts without regard to case;
the header stays on top and rows with the same value keep their order), delete that column (values of a CSV file get
quotes where the first line would otherwise tell another delimiter; neither works with an open quote), copy its values
or the whole table as a table of Markdown to the clipboard; for CSV, Align Columns pads the fields with spaces so the
delimiters of a column stand below each other, counting a tab up to the next multiple of eight and East Asian
characters and emoji as two columns, and Remove Alignment takes the spaces away again; spaces in a field without
quotes belong to its value. A file without a known extension whose first lines have the same number of one delimiter
is only possibly a table, and never one if they all start with a vertical bar like a table of Markdown. Typing a quote after the
delimiter, outside of quotes, closes it. In TSV, Tab always inserts a tab, whatever indentation the settings or an
EditorConfig file prescribe, and the menu of the status bar offers no other.

HTML files (`.html`, `.htm`) are read as a browser reads them, by an own tokenizer and a lenient tree builder, without
`java.xml`. Tags, names, attributes, quoted and unquoted values, character references, comments and the document type
are coloured; the content of a script or a style stays plain up to its end tag, in a title or a text area only
references are coloured. The tree knows void elements such as `<br>`, elements that may leave out their end tag such
as `<p>`, `<li>` or `<td>` and what ends them, and SVG and MathML, where `/>` closes an element, except in the HTML that a `foreignObject` and similar elements hold. Errors are a tag, a
comment or the document type without its end, an end tag that closes no open element and an end tag of a void
element; warnings are an element that needs an end tag but has none, `/>` on an HTML element, an attribute that a tag
has twice, a named reference that HTML does not know (checked against the 2125 names of the standard), an `id` used
twice, and a document with an `html` element but without `<!DOCTYPE html>`. Quick fixes rename or remove an end tag,
insert the missing end tags before an end tag or at the end, write `<div/>` as `<div></div>`, remove the second
attribute, write `&` as `&amp;` and insert the document type. The structure shows the elements as the browser nests
them, headings with their text and other elements with their `id` and classes, such as `div#main.wide`; Go to Symbol
writes the path as CSS does, such as `html > body > div#main`. Formatting gives every block, such as a `div`, a list
or a table, that holds only other blocks lines of its own for its start tag, its content one level deeper and its end
tag; a paragraph or any element with text or inline elements in it, `pre`, `textarea`, `script`, `style`, SVG and
MathML stay as written, except that an end tag on a line of its own moves to the indentation of its start tag; a
text with a mistake in its structure is not formatted, but `/>` on an HTML element does not stop it. Characters an
encoding cannot hold become character references such as `&#x20AC;` in text and attribute values, not in scripts and
styles. The encoding
comes from `<meta charset>` or `http-equiv="Content-Type"` in the first 1024 bytes; a file that is not valid UTF-8
and declares none is read as windows-1252, as browsers do. Saving in another encoding names it in that `meta`
element, or adds `<meta charset>` at the start of the head if none ends within the first 1024 bytes. Typing closes
the quotes of attribute values, Enter goes one level deeper after a start tag that is not void, and `</` is completed
to the end tag of the open element. A file
that starts with `<!DOCTYPE html>`, also after comments, is HTML; one that starts with `<html>`, also after comments,
is likely HTML.

## Design

Albedo knows only plain text by itself. Every file format is a language module that implements
`name.ulbricht.albedo.spi.Language`; Properties, JSON, XML, INI, Log, Markdown, CSV, TSV, HTML and YAML are the first
ones.
Everything that concerns one format lives in its module only, and the build checks that. A highlighter gives every
token a `TokenType`, which the themes colour the same way in every language; the types `COLUMN_1` to `COLUMN_6` and
`HEADER_1` to `HEADER_6` colour the columns of a table and the names in its header. A formatter receives the
indentation that `.editorconfig`, the user or the settings prescribe in `FormatSettings.indent()` and prefers it to an
option of its own; a language whose unit is part of the content, such as the tab of TSV, makes it `IndentRule.fixed`,
and then nothing replaces it. The editor indents a new line by the `IndentRule` of the language, one level deeper
after a line that opens a block, unless the language finds the indentation itself from the text up to the caret
(`IndentRule.withNext`). A validator that
overrides `Validator.validate(String, ValidationContext)` learns the name of its file and may list and read the other
files in the same folder, but nothing outside it. A `Diagnostic` may carry `Fix`es, each a title and replacements in
exactly the text that was checked; the application applies one only while the text is unchanged. An outliner finds the symbols of a document as a tree that
knows only names, kinds and ranges; core turns them into lines and paths for the structure view and Go to Symbol, and
the language writes a path in its own notation. The rules of editing may hold a `Continuer`, which Enter asks first: it
begins the next line with a marker, such as the bullet of a list item, or replaces the line up to the caret.

The user interface is made of views in FXML. Each view has a class that loads `<View>.fxml` from next to it, a
controller that binds the controls and runs their actions, and, where it has state or logic, a view model with
properties that tests use without a window. Only what is made from data is built in code: the commands of a
language, the rows of the format options, the languages in the about dialog, the menus of the status bar, the tabs
and the tree; plain questions and messages are alerts.

## Plugins

Albedo loads its languages at start from the folder `plugins` next to its launcher (`Albedo.exe` on Windows), or from
the folder the system property `albedo.plugins` names; Properties, JSON, XML, INI, Log, Markdown, CSV, HTML and YAML come as plugins too. A plugin is a modular JAR, an exploded module or a folder of modules that belong
together, which provides `name.ulbricht.albedo.spi.Language` as a service; it needs no rebuild of Albedo, only a
restart. Each plugin gets a module layer of its own, so a broken one harms no other. A plugin may use the SPI and
the modules the application loads itself, among them `java.xml`; it cannot use another plugin or bring a module of
the JDK. A plugin is not loaded if it is not a module (a JAR without `module-info.class` is none), if a module it needs is missing, if it brings no language, if
a language has an identifier other than lower case letters, digits and hyphens or an extension that is not in lower
case, or if another plugin has a module of the same name or a language of the same identifier; then both are left
out. A language that fails while the user works (detecting a language, colouring or checking a text) counts as giving no result
there, and the error goes to the standard error stream.

Help > Plugins… lists every plugin in a table with its version, its languages and its state: loaded, not loaded or
disabled. A search field finds plugins by file name, module, language or extension, and a filter shows one state
only. The details of the selected plugin give its path and modules, the reason why it was not loaded, and for each
language its identifier, extensions, file names and encoding with what it brings: highlighting, checks, structure, formatting,
escapes, commands, comments and brackets; Copy Details puts them into the clipboard, Open Plugin Folder shows the
folder. The check box of a plugin disables it without deleting it: from the next start on it is not loaded, none
of its code runs, and it no longer counts when modules or languages come twice; the dialog says that a restart is
needed. Albedo remembers the file names of the plugins that are disabled. The status bar says how many plugins
were not loaded, and a click on it opens the dialog with these plugins. Help > About shows the versions and how many
languages come from how many plugins.

## Requirements

- JDK 27, with `JAVA_HOME` pointing to it: Maven runs on it.
- An entry for this JDK in `~/.m2/toolchains.xml`: compiling, testing, running and packaging use it.

  ```xml
  <toolchains>
      <toolchain>
          <type>jdk</type>
          <provides>
              <version>27</version>
          </provides>
          <configuration>
              <jdkHome>/path/to/jdk-27</jdkHome>
          </configuration>
      </toolchain>
  </toolchains>
  ```

Maven itself is provided by the Maven Wrapper.

## Build and run

| Command | Result |
|---|---|
| `./mvnw verify` | Compiles every module (warnings are errors), checks the code style with Checkstyle, runs the tests and the end-to-end tests, checks the Javadoc for completeness |
| `./mvnw verify -pl albedo-e2e -am -Dtest=NoUnitTest -Dsurefire.failIfNoSpecifiedTests=false` | Runs only the end-to-end tests |
| `./mvnw -pl albedo-dist -am package -DskipTests exec:exec` | Starts Albedo with the language plugins of `albedo-dist/target/plugins` |
| `./mvnw -Ppackage package` | Runtime image (`albedo-dist/target/image`), application in `albedo-dist/target/dist` and its ZIP: on Windows the folder `Albedo` with `Albedo.exe`, on Linux `Albedo/bin`, on macOS `Albedo.app/Contents/MacOS`, each with the launcher and the folder `plugins` |

On Windows use `mvnw.cmd` instead of `./mvnw`.

Render the user interface as PNG, in the light and in the dark theme, without opening a window:
`./mvnw test -pl albedo-app -am -Dtest=ScreenshotTest -Dsurefire.failIfNoSpecifiedTests=false -Dshots=<directory>`.

The end-to-end tests in `albedo-e2e` start the whole application with the language plugins of
`albedo-dist/target/plugins` and operate it with mouse and keyboard, by the robot of JavaFX. They run on the headless
platform of JavaFX, so no window opens, and keep the preferences in memory. The headless platform has no file dialogs
and no shortcuts that are characters, such as Ctrl++; the tests do without them.

## Releases

Pushing a tag `vX.Y.Z` (numbers only, as jpackage requires) starts the workflow `.github/workflows/release.yml`: it
sets the version `X.Y.Z`, builds and tests the application with `-Ppackage` on Windows (x64) and Linux (x64), and
publishes a GitHub release with the two ZIPs `albedo-X.Y.Z-win.zip` and `albedo-X.Y.Z-linux.zip`. The ZIPs contain
the application folder with its own Java runtime; nothing needs to be installed. They are not signed.

```
git tag v1.0.0
git push origin v1.0.0
```

## Icons

All icons are generated by `tools/IconGenerator.java`: run `java tools/IconGenerator.java` from the project root
with JDK 27. The generated files are committed; never edit them by hand.

## License

[MIT](LICENSE)
