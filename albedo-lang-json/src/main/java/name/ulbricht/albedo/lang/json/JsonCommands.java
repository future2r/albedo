package name.ulbricht.albedo.lang.json;

import java.util.List;

import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.LanguageCommand;

/// The commands of both JSON languages: sorting the names of objects and copying the path at the caret.
final class JsonCommands {

    private JsonCommands() {
    }

    /// Returns the commands.
    ///
    /// @param comments whether comments are allowed
    /// @return the commands, in the order of the menu
    static List<LanguageCommand> of(final boolean comments) {
        return List.of(
                new LanguageCommand("sort-keys", Texts.get("command.sortKeys"),
                        context -> new CommandResult.Replace(KeySorter.sortAll(context.text(), comments))),
                new LanguageCommand("sort-keys-here", Texts.get("command.sortKeysHere"),
                        context -> new CommandResult.Replace(
                                KeySorter.sortAt(context.text(), comments, context.caret()))),
                new LanguageCommand("copy-path", Texts.get("command.copyPath"),
                        context -> new CommandResult.Copy(JsonPath.at(context.text(), comments, context.caret()))));
    }
}
