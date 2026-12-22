package dev.seekos.desktop;

import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.Locale;

import static dev.seekos.desktop.Ui.*;

/** A live, read-only session snapshot with two independent maintenance actions. */
final class Dashboard extends VBox {
    private final Controller app;
    private final Label watcher = label("", "perfState");
    private final Label files = value(), folders = value(), duration = value();
    private final Label batch = label("", "muted"), samples = label("", "muted");
    private final Label latest = value(), median = value(), tail = value();
    private final Label rate = label("", "perfState"), counters = label("", "secondary");
    private final Label capacity = label("", "muted"), feedback = label("", "muted");
    private final Region bar = css(new Region(), "perfFill");
    private final StackPane track = css(new StackPane(bar), "perfTrack");

    Dashboard(Controller app, Runnable back) {
        super(13);
        this.app = app;
        var clear = button("Clear cache", null, () -> {
            app.performance.clear();
            feedback.setText("Cache cleared. Counters kept.");
            update();
        }, "outline");
        tip(clear, "Release cached matches and keep session statistics");
        var reset = button("Reset metrics", null, () -> {
            app.performance.reset();
            feedback.setText("Metrics reset. Cached matches kept.");
            update();
        }, "outline");
        tip(reset, "Reset timings, last batch and counters. Leave cached matches available.");
        var settings = button("Settings", "back", back, "quiet");
        StackPane.setAlignment(bar, Pos.CENTER_LEFT);
        batch.setWrapText(true);
        batch.setMaxWidth(420);
        feedback.setText("Session only · No query text in metrics");
        getChildren().addAll(
                heading("Local index", watcher),
                strip("Indexed files", files, "Folders", folders, "Last batch", duration), batch,
                divider(), heading("Query latency", samples),
                strip("Latest", latest, "Median · p50", median, "p95", tail),
                label("Worker time in ms · Excludes debounce and preview", "muted"),
                divider(), heading("Result cache", rate), track, counters, capacity,
                divider(), row(9, settings, space(), clear, reset), feedback);
    }

    private Label value() { return label("", "perfValue"); }
    private HBox heading(String title, Label right) {
        return row(8, label(title, "perfHeading"), space(), right);
    }
    private Region divider() { return css(new Region(), "perfDivider"); }

    private VBox column(String title, Label value) {
        var box = grow(new VBox(5, label(title, "muted"), value));
        box.setPrefWidth(1);
        box.setMinWidth(0);
        return box;
    }

    private HBox strip(String a, Label x, String b, Label y, String c, Label z) {
        return css(row(12, column(a, x), column(b, y), column(c, z)), "perfStrip");
    }

    private static String millis(long nanos) {
        if (nanos > 0 && nanos < 10_000) return "<0.01";
        return String.format(Locale.ROOT, "%.2f", nanos / 1e6);
    }

    private static String count(long n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    void update() {
        var model = app.performance.snapshot(app.current);
        var time = model.latency();
        var memory = model.cache();
        watcher.setText(model.watcher());
        files.setText("" + model.library().files());
        folders.setText("" + model.folders());
        var last = model.library().batch();
        if (last == null) {
            duration.setText("—");
            batch.setText("No recorded batch yet");
        } else {
            var r = last.counts();
            duration.setText(last.millis() == 0 ? "<1 ms" : last.millis() + " ms");
            batch.setText(r.added() + " new · " + r.changed() + " changed · " + r.unchanged()
                    + " unchanged · " + r.deleted() + " deleted · " + r.skipped() + " skipped");
        }
        boolean empty = time.count() == 0;
        samples.setText(empty ? "No searches yet" : "Last " + time.count() + (time.count() == 1 ? " sample" : " samples"));
        latest.setText(empty ? "—" : millis(time.latest()));
        median.setText(empty ? "—" : millis(time.p50()));
        tail.setText(empty ? "—" : millis(time.p95()));
        String percent = String.format(Locale.ROOT, "%.1f%% hit rate", 100 * memory.hitRate());
        rate.setText(!app.state.recordHistory ? "Off · History disabled" :
                memory.hits() + memory.misses() == 0 ? "No lookups yet" : percent);
        bar.maxWidthProperty().bind(track.widthProperty().multiply(memory.hitRate()));
        bar.setVisible(memory.hits() > 0 && app.state.recordHistory);
        counters.setText(count(memory.hits(), "hit", "hits") + "    ·    "
                + count(memory.misses(), "miss", "misses") + "    ·    "
                + count(memory.evictions(), "eviction", "evictions") + "    ·    " + memory.oversized() + " oversized");
        capacity.setText(memory.entries() + " / " + memory.capacity() + " entries     ·     "
                + memory.retained() + " / " + memory.budget() + " retained matches");
    }
}
