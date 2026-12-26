package name.ulbricht.albedo.log;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.log.LogEntry;
import name.ulbricht.albedo.core.log.LogEntry.Level;

/// The view model of the log: its entries, the newest first, and whether an error came since the user looked at it
/// last.
public final class LogViewModel {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Log log;
    private final ObservableList<LogEntry> entries = FXCollections.observableArrayList();
    private final ObservableList<LogEntry> readOnly = FXCollections.unmodifiableObservableList(this.entries);
    private final ReadOnlyBooleanWrapper unseen = new ReadOnlyBooleanWrapper(this, "unseen");
    // entries may come on any thread, many at once
    private final AtomicBoolean updating = new AtomicBoolean();
    private final BooleanProperty shown = new SimpleBooleanProperty(this, "shown");

    /// Creates the view model; the entries that are in the log already count as seen.
    ///
    /// @param log the log
    public LogViewModel(final Log log) {
        this.log = log;
        this.shown.subscribe(visible -> {
            if (visible) {
                this.unseen.set(false);
            }
        });
        log.onChange(() -> {
            if (this.updating.compareAndSet(false, true)) {
                Platform.runLater(this::update);
            }
        });
        // after the listener, so no entry is missed in between
        this.entries.setAll(log.entries().reversed());
    }

    private void update() {
        this.updating.set(false);
        final var now = this.log.entries().reversed();
        // the entries before are the newest ones that were known; what stands above them is new
        final var last = this.entries.isEmpty() ? null : this.entries.getFirst();
        final var added = now.stream().takeWhile(entry -> entry != last).toList();
        if (added.size() == now.size()) {
            this.entries.setAll(now);
        } else {
            // the rows that stay keep their selection
            this.entries.addAll(0, added);
            this.entries.remove(now.size(), this.entries.size());
        }
        if (!this.shown.get() && added.stream().anyMatch(entry -> entry.level() == Level.ERROR)) {
            this.unseen.set(true);
        } else if (now.isEmpty()) {
            this.unseen.set(false);
        }
    }

    /// Returns the entries, the newest first.
    ///
    /// @return the entries; they cannot be changed here
    public ObservableList<LogEntry> entries() {
        return this.readOnly;
    }

    /// Tells whether an error came since the log was shown last.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty unseenProperty() {
        return this.unseen.getReadOnlyProperty();
    }

    /// Whether the log is shown; what comes while it is shown counts as seen.
    ///
    /// @return the property
    public BooleanProperty shownProperty() {
        return this.shown;
    }

    /// Removes every entry from the log.
    public void clear() {
        this.log.clear();
    }

    /// Returns the time of an entry.
    ///
    /// @param entry the entry
    /// @return the time of the day
    static String time(final LogEntry entry) {
        return TIME.format(entry.time().atZone(ZoneId.systemDefault()));
    }

    /// Returns the level of an entry as the user sees it.
    ///
    /// @param entry the entry
    /// @return the text
    static String level(final LogEntry entry) {
        return Messages.get(switch (entry.level()) {
            case ERROR -> "log.error";
            case WARNING -> "log.warning";
            case INFO -> "log.info";
        });
    }

    /// Returns all of an entry that does not fit into its row.
    ///
    /// @param entry the entry
    /// @return its source, its message and its details
    static String details(final LogEntry entry) {
        return entry.source() + "\n" + entry.message() + (entry.details().isEmpty() ? "" : "\n\n" + entry.details());
    }

    /// Returns entries as a text for the clipboard, such as for a report to the author of a plugin.
    ///
    /// @param entries the entries, the newest first
    /// @return the text, the oldest first
    static String text(final List<LogEntry> entries) {
        return entries.reversed().stream().map(entry -> DATE_TIME.format(entry.time().atZone(ZoneId.systemDefault()))
                + " " + entry.level() + " " + entry.source() + " - " + entry.message() + "\n" + entry.details())
                .collect(Collectors.joining());
    }
}
