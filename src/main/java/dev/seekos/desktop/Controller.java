package dev.seekos.desktop;

import dev.seekos.storage.WorkspaceIndex.Hit;
import dev.seekos.search.SearchQuery;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

import static dev.seekos.desktop.Ui.*;
import static dev.seekos.desktop.SearchView.*;

final class Controller {
    final Stage stage;
    final Path home;
    final LocalState state;
    final StackPane root = css(new StackPane(), "workspace");
    private final BorderPane frame = new BorderPane();
    private final BorderPane center = new BorderPane();
    private final SplitPane split = new SplitPane();
    private final Button status = button("Ready", null, this::toggleWatch, "status");
    private final Label notice = css(new Label(), "notice");
    private final PauseTransition dismiss = new PauseTransition(Duration.seconds(3));
    private final HBox hints;
    final FileAccess access = new FileAccess();
    final PreviewLoader loader = new PreviewLoader(access);
    private final Latest searches = new Latest("seekos-query", Platform::runLater);
    private final Latest cleanup = new Latest("seekos-identities", Platform::runLater);
    private final Latest saves = new Latest("seekos-preferences", Platform::runLater);
    private final Latest actions = new Latest("seekos-files", Platform::runLater);
    private final ScheduledExecutorService control = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("seekos-control").factory());
    private final Monitor monitor;
    final Sidebar sidebar;
    final Results results;
    final Reader reader;
    final Dialogs dialogs;
    final Performance performance;
    Monitor.Status current = new Monitor.Status(List.of(), Set.of(), List.of(), "Ready", "", false, false);
    Scope scope = Scope.SEARCH;
    Sort sort = Sort.RELEVANCE;
    Path folder;
    int tab;
    boolean narrow, small, compact, expanded;
    private boolean closed, ready;
    boolean ready() { return ready; }
    private double ratio;
    private final StackPane welcome = new StackPane();

    Controller(Stage stage, Path home, LocalState state) {
        this.stage = stage;
        this.home = home;
        this.state = state;
        ratio = Double.isFinite(state.split) ? Math.clamp(state.split, .24, .65) : .38;
        monitor = new Monitor(home.resolve("index.sqlite"), s -> Platform.runLater(() -> status(s)));
        performance = new Performance(monitor);
        monitor.index.cache().setEnabled(state.recordHistory);
        dialogs = new Dialogs(this);
        reader = new Reader(this);
        results = new Results(this);
        sidebar = new Sidebar(this);
        center.setTop(results.header);
        frame.setCenter(center);
        hints = row(7, label("↑", "key"), label("↓", "key"), label("Navigate", "muted"),
                label("↵", "key"), label("Open", "muted"), label("Esc", "key"), label("Back", "muted"));
        frame.setBottom(css(row(18, status, space(), hints, row(7, icon("lock", 14), label("Local only", "secondary"))), "footer"));
        root.getChildren().addAll(frame, notice);
        StackPane.setAlignment(notice, Pos.BOTTOM_CENTER);
        StackPane.setMargin(notice, new Insets(0, 0, 58, 0));
        notice.setMouseTransparent(true);
        show(notice, false);
        dismiss.setOnFinished(e -> show(notice, false));
        theme();
        split.setOnMouseReleased(e -> {
            if (!split.getDividers().isEmpty()) {
                ratio = split.getDividerPositions()[0];
                state.split = ratio;
                persist();
            }
        });
    }

    void bind(Scene scene) {
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (dialogs.active()) {
                if (e.getCode() == KeyCode.ESCAPE) { dialogs.close(); e.consume(); }
                return;
            }
            if (e.isShortcutDown() && !e.isAltDown()) {
                if (e.getCode() == KeyCode.K) { if (expanded) expand(false); results.focus(); }
                else if (e.getCode() == KeyCode.B) toggleSidebar();
                else if (e.getCode() == KeyCode.L && e.isShiftDown()) switchTheme();
                else return;
            } else if (e.getCode() == KeyCode.ESCAPE) {
                if (expanded) expand(false);
                else if (!results.field.getText().isEmpty()) results.field.clear();
                else choose(Scope.SEARCH, null);
            } else if (!expanded && !e.isShiftDown() && !e.isAltDown() && !e.isShortcutDown()
                    && (scene.getFocusOwner() == results.field || scene.getFocusOwner() == results.list
                    || !(scene.getFocusOwner() instanceof ButtonBase))) {
                if (e.getCode() == KeyCode.UP || e.getCode() == KeyCode.DOWN) results.move(e.getCode() == KeyCode.UP ? -1 : 1);
                else if (e.getCode() == KeyCode.ENTER) expand(true);
                else return;
            } else return;
            e.consume();
        });
        scene.widthProperty().addListener((o, a, b) -> resize(scene));
        scene.heightProperty().addListener((o, a, b) -> resize(scene));
        resize(scene);
        layout();
    }

    private void resize(Scene scene) {
        double w = scene.getWidth();
        boolean change = narrow != (w < 1030) || small != (w < 800);
        narrow = w < 1030;
        small = w < 800;
        compact = scene.getHeight() < 830;
        toggle(root, "compact", compact);
        toggle(root, "narrow", narrow);
        toggle(root, "small", small);
        show(hints, !small);
        sidebar.view.setPrefWidth(Math.clamp(Math.round(w * .172), 205, 266));
        results.resize();
        if (change) {
            layout();
            if (!small && !expanded && results.valid()) reader.display(results.selected());
        }
    }

    void begin() {
        run(() -> {
            monitor.start(state.paused);
            control.scheduleWithFixedDelay(() -> {
                try { monitor.check(); }
                catch (IOException e) { Platform.runLater(() -> toast("Monitoring unavailable. Try refreshing.")); }
            }, 2, 2, TimeUnit.SECONDS);
        });
        results.focus();
    }

    private void layout() {
        boolean side = !expanded && !state.collapsed && !narrow;
        frame.setLeft(side ? sidebar.view : null);
        show(results.side, !side);
        center.setTop(expanded ? null : results.header);
        center.setCenter(null);
        split.getItems().clear();
        if (!ready || current.sources().isEmpty()) {
            var intro = new VBox(17, logo(57), label(ready ? "Welcome to SeekOS" : "Opening SeekOS…", "welcomeTitle"));
            intro.setAlignment(Pos.CENTER);
            if (ready) {
                var add = button("Add folder", "plus", dialogs::add, "primary");
                var demo = button("Try demo", "play", this::demo, "outline");
                var files = button("Add files", "txtfile", dialogs::addFiles, "outline");
                var buttons = row(12, add, files, demo);
                buttons.setAlignment(Pos.CENTER);
                var desc = label("Choose files or a folder to search Java, PDFs and notes.", "secondary");
                desc.setWrapText(true);
                intro.getChildren().addAll(desc, buttons, label("Your files and index stay on this device.", "muted"));
            }
            welcome.getChildren().setAll(intro);
            center.setCenter(welcome);
        } else if (expanded) center.setCenter(reader.view);
        else if (small) center.setCenter(results.view);
        else {
            split.getItems().setAll(results.view, reader.view);
            split.setDividerPositions(ratio);
            center.setCenter(split);
        }
        reader.expanded(expanded);
    }

    void toggleSidebar() {
        if (expanded) expand(false);
        if (narrow) { dialogs.navigation(); return; }
        state.collapsed = !state.collapsed;
        layout();
        persist();
    }

    void expand(boolean value) {
        Hit selected = results.selected();
        if (value && selected == null) return;
        expanded = value;
        if (value) {
            state.opened(selected.path());
            remember();
            persist();
            if (small) reader.display(selected);
        }
        layout();
        fade(value ? reader.view : results.view);
        if (!value) results.list.requestFocus();
    }

    void theme() {
        toggle(root, "light", state.light);
        results.theme();
    }

    void switchTheme() { state.light = !state.light; theme(); persist(); }

    private void status(Monitor.Status next) {
        if (closed) return;
        boolean changed = !ready || !current.sources().equals(next.sources());
        ready = true;
        for (Path old : current.sources()) if (!next.sources().contains(old)) state.forget(old);
        current = next;
        access.authorize(next.sources());
        if (folder != null && !next.sources().contains(folder)) folder = null;
        if (next.paused() != state.paused) { state.paused = next.paused(); persist(); }
        status.setText(next.label());
        var dot = css(new Region(), next.paused() || next.label().contains("failed") ? "dot off" : "dot");
        var statusRow = row(10, dot, label(next.label(), "muted"));
        if (!next.sources().isEmpty()) statusRow.getChildren().add(icon(next.paused() ? "play" : "pause", 13));
        status.setGraphic(statusRow);
        status.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tip(status, (next.paused() ? "Resume monitoring" : "Pause monitoring") + "\n" + next.detail());
        status.setDisable(next.sources().isEmpty());
        dialogs.status();
        if (changed) {
            if (next.sources().isEmpty()) expanded = false;
            layout();
            persist();
        }
        if (changed || next.committed()) {
            sidebar.update();
            reconcileSavedFiles();
            search(0, true);
        }
    }

    private void reconcileSavedFiles() {
        var paths = new HashSet<>(state.stars);
        paths.addAll(state.recent);
        cleanup.cancel();
        if (paths.isEmpty()) return;
        cleanup.submit(100, () -> monitor.index.missing(paths), missing -> {
            if (missing.isEmpty()) return;
            state.stars.removeAll(missing);
            state.recent.removeAll(missing);
            reader.star();
            sidebar.update();
            persist();
        }, failure -> toast("Could not verify saved files. Refresh to retry."));
    }

    void toggleWatch() {
        boolean pause = !current.paused();
        run(() -> monitor.pause(pause));
    }
    void refresh(Path path) { run(() -> monitor.refresh(path)); }
    void add(Path path) { run(() -> monitor.add(List.of(path))); }
    void addFiles(List<Path> paths) {
        run(() -> {
            var added = monitor.addFiles(paths);
            Platform.runLater(() -> {
                if (closed) return;
                choose(Scope.SEARCH, added.size() == 1 ? added.getFirst() : null);
                results.field.clear();
                results.focus();
                if (added.size() < paths.size()) toast("Skipped files already in your library.");
            });
        });
    }
    void remove(Path path) { run(() -> monitor.remove(path)); }
    void demo() {
        if (!current.sources().isEmpty()) return;
        if (welcome.isDisabled()) return;
        welcome.setDisable(true);
        run(() -> {
            try { monitor.add(Demo.install(home)); }
            finally { Platform.runLater(() -> welcome.setDisable(false)); }
            Platform.runLater(() -> query("binary search"));
        });
    }

    private interface Operation { void run() throws IOException; }
    private void run(Operation action) {
        control.execute(() -> {
            try { action.run(); }
            catch (Exception e) {
                Platform.runLater(() -> {
                    String reason = e instanceof IOException && !(e instanceof java.nio.file.FileSystemException)
                            ? e.getMessage() : "Check the selected path and permissions.";
                    if (!ready) {
                        welcome.getChildren().setAll(empty("folder", "Cannot open the index", reason));
                        status.setText("Index unavailable");
                    }
                    toast(reason);
                });
            }
        });
    }

    void choose(Scope section, Path target) {
        scope = section;
        folder = target;
        tab = 0;
        sort = Sort.RELEVANCE;
        if (expanded) expand(false);
        sidebar.update();
        search(0, false);
    }

    void query(String value) {
        scope = Scope.SEARCH;
        folder = null;
        tab = 0;
        sort = Sort.RELEVANCE;
        sidebar.update();
        if (results.field.getText().equals(value)) search(0, false);
        else results.field.setText(value);
        results.field.positionCaret(value.length());
        results.field.requestFocus();
    }

    private record Reply(SearchQuery query, SearchView model, long nanos, long revision) {}

    void search(int delay, boolean keep) {
        if (!ready || closed) return;
        String text = results.field.getText().strip();
        var section = scope;
        var target = folder;
        var selectedTab = tab;
        var order = sort;
        var favorites = Set.copyOf(state.stars);
        var recent = List.copyOf(state.recent);
        if (!keep && expanded) expand(false);
        results.pending();
        searches.submit(delay, () -> {
            long start = System.nanoTime();
            long revision = monitor.index.cache().indexRevision();
            var query = SearchView.validate(text);
            var data = monitor.index.search(query, true);
            var model = SearchView.filter(data, section, target, selectedTab, order, favorites, recent, query);
            return new Reply(query, model, System.nanoTime() - start, revision);
        }, reply -> {
            if (closed) return;
            if (reply.revision() != monitor.index.cache().indexRevision()) {
                search(0, keep);
                return;
            }
            if (!text.isBlank()) performance.record(reply.nanos());
            results.apply(reply.model(), text, reply.query(), keep);
            dialogs.status();
            if (expanded && reply.model().hits().isEmpty()) expand(false);

        }, e -> results.invalid(e instanceof IllegalArgumentException ? e.getMessage() : "Cannot read the index. Try refreshing."));
    }

    void remember() {
        if (results.selected() != null && results.valid()) {
            state.searched(results.field.getText());
            sidebar.update();
            persist();
        }
    }

    void star(Hit hit) {
        if (!state.stars.remove(hit.path())) state.stars.add(hit.path());
        sidebar.update();
        reader.star();
        persist();
        if (scope == Scope.STARRED) search(0, true);
    }

    void external(Hit hit, boolean reveal) {
        actions.submit(0, () -> { access.open(hit, reveal); return hit; }, result -> {
            if (!reveal) { state.opened(hit.path()); remember(); persist(); }
        }, e -> toast("Cannot open this source. Check the file and desktop association."));
    }

    void copy(String text) {
        if (text == null || text.isBlank()) { toast("No text available to copy."); return; }
        var content = new ClipboardContent();
        content.putString(text);
        try { toast(Clipboard.getSystemClipboard().setContent(content) ? "Copied" : "Clipboard unavailable."); }
        catch (RuntimeException e) { toast("Clipboard unavailable."); }
    }

    void toast(String value) {
        notice.setText(value);
        show(notice, true);
        dismiss.playFromStart();
    }

    void persist() {
        if (closed) return;
        var data = state.snapshot();
        saves.submit(150, () -> { LocalState.save(home, data); return true; }, ok -> {}, e -> toast("Could not save preferences."));
    }

    void close(Runnable release) {
        closed = true;
        state.maximized = stage.isMaximized();
        if (!stage.isMaximized() && !stage.isIconified()) {
            state.x = stage.getX(); state.y = stage.getY();
            state.width = stage.getScene().getWidth(); state.height = stage.getScene().getHeight();
        }
        dismiss.stop();
        cleanup.close();
        searches.close();
        actions.close();
        saves.close();
        reader.close();
        results.close();
        var settings = state.snapshot();
        control.shutdownNow();
        Thread.ofPlatform().name("seekos-shutdown").start(() -> {
            try {
                control.awaitTermination(6, TimeUnit.SECONDS);
                saves.await();
            }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            try {
                monitor.close();
                LocalState.save(home, settings);
            }
            catch (IOException e) { System.err.println("Could not save desktop settings."); }
            finally { release.run(); }
        });
    }
}
