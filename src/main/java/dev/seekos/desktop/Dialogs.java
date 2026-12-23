package dev.seekos.desktop;

import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import java.nio.file.Path;
import java.util.List;

import static dev.seekos.desktop.Ui.*;

final class Dialogs {
    private final Controller app;
    private final VBox body = new VBox(6);
    private final StackPane glass = css(new StackPane(), "glass");
    private Label status, watch;
    private Dashboard dashboard;
    private Node previous;
    private int type;
    private Path selected;
    Dialogs(Controller app) { this.app = app; }
    boolean active() { return app.root.getChildren().contains(glass); }

    void close() {
        dashboard = null;
        status = null;
        app.root.getChildren().remove(glass);
        app.root.getChildren().getFirst().setDisable(false);
        if (previous != null) previous.requestFocus();
    }

    private void open(String title) {
        status = null;
        dashboard = null;
        body.getChildren().clear();
        var scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(1);
        scroll.prefViewportHeightProperty().bind(body.heightProperty());
        scroll.setMinHeight(60);
        var exit = tool("x", "Close dialog", this::close);
        var dialog = css(new VBox(14, row(12, grow(label(title, "dialogTitle")), exit), scroll), "dialog");
        int width = title.equals("Performance") ? 508 : 456;
        dialog.setMaxWidth(width);
        dialog.setPrefWidth(width);
        dialog.maxHeightProperty().bind(javafx.beans.binding.Bindings.min(
                app.root.heightProperty().subtract(54), body.heightProperty().add(96)));
        dialog.setMinHeight(Region.USE_COMPUTED_SIZE);
        glass.setOnMouseClicked(e -> { if (e.getTarget() == glass) close(); });
        glass.getChildren().setAll(dialog);
        if (!active()) {
            previous = app.stage.getScene().getFocusOwner();
            app.root.getChildren().getFirst().setDisable(true);
            app.root.getChildren().add(glass);
            fade(dialog);
        }
        Platform.runLater(() -> { if (active()) exit.requestFocus(); });
    }

    private void section(String text) { body.getChildren().add(label(text, "sectionTitle")); }

    private void info(String text) {
        var description = label(text, "description");
        description.setWrapText(true);
        description.setMaxWidth(387);
        description.setMinHeight(Region.USE_PREF_SIZE);
        body.getChildren().add(description);
    }

    private Button option(String text, String value, boolean picked, Runnable action) {
        var button = button("", null, action, "option");
        button.setMaxWidth(Double.MAX_VALUE);
        var right = label(value, "muted");
        right.setMinWidth(Region.USE_PREF_SIZE);
        var row = row(8, grow(label(text, "optionText")), right);
        row.prefWidthProperty().bind(button.widthProperty().subtract(28));
        row.setMouseTransparent(true);
        button.setGraphic(row);
        button.setAccessibleText(text + " " + value);
        toggle(button, "active", picked);
        body.getChildren().add(button);
        return button;
    }

    private void action(String text, Runnable task) {
        Button b = button(text, null, task, "primary dialogAction");
        b.setMaxWidth(Double.MAX_VALUE);
        body.getChildren().add(b);
    }

    void settings() {
        open("Settings");
        section("Appearance");
        var dark = button("Dark", "moon", () -> { if (app.state.light) app.switchTheme(); settings(); }, "option");
        var light = button("Light", "sun", () -> { if (!app.state.light) app.switchTheme(); settings(); }, "option");
        toggle(dark, "active", !app.state.light);
        toggle(light, "active", app.state.light);
        body.getChildren().add(row(8, grow(dark), grow(light)));
        section("Indexing");
        option("Performance", "View", false, this::performance);
        status = label("", "muted");
        status.setWrapText(true);
        status.setMaxWidth(388);
        body.getChildren().add(status);
        option("Manage sources", "" + app.current.sources().size(), false, this::folders);
        var b = option("Live monitoring", "", false, app::toggleWatch);
        watch = (Label)((HBox)b.getGraphic()).getChildren().getLast();
        b.setDisable(app.current.sources().isEmpty());
        status();
        option("Refresh all sources", "Refresh", false, () -> { close(); app.refresh(null); })
                .setDisable(app.current.sources().isEmpty());
        section("Privacy");
        option("Save search history", app.state.recordHistory ? "On" : "Off", false, () -> {
            app.state.recordHistory = !app.state.recordHistory;
            app.performance.allowHistory(app.state.recordHistory);
            app.persist(); settings();
        });
        option("Clear recent searches", "Clear", false, () -> {
            app.performance.clear();
            app.state.history.clear(); app.results.stopHistory(); app.sidebar.update(); app.persist(); app.toast("Search history cleared");
        });
        option("Clear recently opened files", "Clear", false, () -> {
            app.state.recent.clear(); app.persist(); app.search(0, true); app.toast("Recent files cleared");
        });
        option("Local database", "View path", false, () -> {
            open("Local database");
            var location = app.home.resolve("index.sqlite").toString();
            info(location);
            info("The local index and preferences are unencrypted. Keep them private.");
            action("Copy database path", () -> app.copy(location));
            option("Back to settings", "", false, this::settings);
        });
        section("General");
        option("Keyboard shortcuts", "View", false, this::shortcuts);
        option("About SeekOS", DesktopLauncher.VERSION, false, () -> {
            open("About SeekOS");
            info("SeekOS " + DesktopLauncher.VERSION + "  ·  Java 21");
            info("Local search for code, PDFs and notes. Your documents stay on this computer.");
            info("Built with JavaFX, RichTextFX, SQLite, JavaParser and PDFBox. Inter and DM Mono are bundled under the SIL Open Font License.");
            action("Back to settings", this::settings);
        });
    }

    private void performance() {
        open("Performance");
        dashboard = new Dashboard(app, this::settings);
        body.getChildren().add(dashboard);
        status();
    }

    void status() {
        if (dashboard != null) dashboard.update();
        if (status != null) {
            status.setText(app.current.label() + (app.current.detail().isBlank() ? "" : "  ·  " + app.current.detail()));
            watch.setText(app.current.paused() ? "Off" : "On");
        }
    }

    void navigation() {
        open("SeekOS");
        for (var scope : SearchView.Scope.values()) {
            option(List.of("Search", "Starred", "Recent").get(scope.ordinal()), "", app.scope == scope,
                    () -> { close(); app.choose(scope, null); });
        }
        section("Sources");
        for (Path root : app.current.sources()) option(root.getFileName().toString(), "", root.equals(app.folder),
                () -> { close(); app.choose(SearchView.Scope.SEARCH, root); });
        option("Add folder", "+", false, this::add);
        option("Add files", "+", false, this::addFiles);
        for (String q : app.state.history.stream().limit(3).toList()) {
            option(q, "Recent", false, () -> { close(); app.query(q); });
        }
        option("Shortcuts", "", false, this::shortcuts);
        option("Settings", "", false, this::settings);
    }

    void addSource() {
        open("Add to SeekOS");
        option("Add folder", "Include subfolders", false, this::add);
        option("Add files", "PDF, Java, TXT, MD", false, this::addFiles);
    }

    void addFiles() {
        var chooser = new FileChooser();
        chooser.setTitle("Add files to SeekOS");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Supported files", "*.pdf", "*.PDF", "*.java", "*.JAVA",
                        "*.txt", "*.TXT", "*.md", "*.MD"),
                new FileChooser.ExtensionFilter("PDF documents", "*.pdf", "*.PDF"),
                new FileChooser.ExtensionFilter("All files", "*"));
        var chosen = chooser.showOpenMultipleDialog(app.stage);
        if (chosen == null || chosen.isEmpty()) return;
        confirmFiles(chosen.stream().map(java.io.File::toPath).toList());
    }

    void confirmFiles(List<Path> paths) {
        open(paths.size() == 1 ? "Index this file?" : "Index " + paths.size() + " files?");
        info("Only selected files are indexed. SeekOS watches their paths for changes and stores unencrypted text locally.");
        if (paths.stream().anyMatch(p -> p.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".pdf"))) {
            var limits = dev.seekos.extract.PdfLimits.configured();
            info("For PDF search, choose an unlocked document with selectable text (up to "
                    + limits.maxMiB() + " MiB and " + limits.maxPages() + " pages).");
        }
        for (Path path : paths) info(path.toString());
        action("Add files", () -> { close(); app.addFiles(paths); });
    }

    void add() {
        var chooser = new DirectoryChooser();
        chooser.setTitle("Add a folder to SeekOS");
        var chosen = chooser.showDialog(app.stage);
        if (chosen == null) return;
        open("Index this folder?");
        info(chosen.toString());
        info("SeekOS will index supported files and subfolders locally. The index contains unencrypted text.");
        action("Add folder", () -> { close(); app.add(chosen.toPath()); });
    }

    private void folders() {
        open("Manage sources");
        for (Path path : app.current.sources()) {
            var b = option(path.toString(), app.current.available().contains(path) ? "Manage" : "Offline", false, () -> folder(path));
            tip(b, path.toString());
        }
        action("Add folder", this::add);
        action("Add files", this::addFiles);
        option("Back to settings", "", false, this::settings);
    }

    void folder(Path path) {
        boolean single = app.current.singleFiles().contains(path);
        open(single ? "File details" : "Folder details");
        info(path.toString());
        option(single ? "Search this file" : "Search this folder", "", false, () -> { close(); app.choose(SearchView.Scope.SEARCH, path); });
        option("Copy path", "", false, () -> app.copy(path.toString()));
        option(single ? "Refresh file" : "Refresh folder", "", false, () -> { close(); app.refresh(path); });
        option("Remove from index…", "", false, () -> remove(path));
    }

    void remove(Path path) {
        open("Remove from SeekOS?");
        info(path.toString());
        info("This removes the selected source from the index, stars and recent files. Originals stay on disk.");
        option("Cancel", "", false, this::close);
        action("Remove from index", () -> { close(); app.remove(path); });
    }

    void filters() { type = app.tab; selected = app.folder; filterOptions(); }

    private void filterOptions() {
        open("Filters");
        section("Source");
        option("All sources", "", selected == null, () -> { selected = null; filterOptions(); });
        for (Path root : app.current.sources()) {
            var b = option(root.getFileName().toString(), "", root.equals(selected), () -> { selected = root; filterOptions(); });
            tip(b, root.toString());
        }
        section("File type");
        for (int i = 0; i < 4; i++) {
            int n = i;
            option(Results.TYPES[i], i == 3 ? "TXT and Markdown" : "", type == n, () -> { type = n; filterOptions(); });
        }
        option("Reset filters", "", false, () -> { type = 0; selected = null; filterOptions(); });
        action("Show results", () -> {
            close();
            app.tab = type;
            app.folder = selected;
            app.sidebar.update();
            app.search(0, false);
        });
    }

    void syntax() {
        open("Search syntax");
        info("Combine filters with spaces. Java names are case-sensitive. All words must occur on the same PDF page.");
        String[][] examples = {{"binary search","All words"}, {"type:java","File type"}, {"deadlock type:pdf","PDF page"},
                {"uses:HashMap","Type usage"}, {"calls:getOrDefault","Method call"}, {"method:binarySearch","Declaration"},
                {"class:Student","Class"}, {"imports:java.util.HashMap","Import"}, {"new:HashMap","Creation"},
                {"constructor:Student","Constructor"}, {"variable:scores","Variable"}, {"record:Point","Record"},
                {"enum:Mode","Enum"}, {"interface:Job","Interface"}, {"uses:HashMap calls:getOrDefault","Both"}};
        for (var example : examples) option(example[0], example[1], false, () -> { close(); app.query(example[0]); });
        info("File types include java, pdf, txt and md. Type values and ordinary words ignore case.");
    }

    void sort() {
        open("Sort results");
        for (var choice : SearchView.Sort.values()) {
            if (choice == SearchView.Sort.RELEVANCE &&
                    (app.scope != SearchView.Scope.SEARCH || app.results.query().words().isEmpty())) continue;
            var current = app.sort.effective(app.scope, app.results.query());
            option(choice.label, "", current == choice, () -> {
                app.sort = choice; close(); app.search(0, true);
            });
        }
    }

    void shortcuts() {
        open("Keyboard shortcuts");
        String[][] rows = {{"Focus search", KEY + " K"}, {"Toggle sidebar", KEY + " B"}, {"Switch theme", KEY + " Shift L"},
                {"Navigate results", "↑  ↓"}, {"Open reader", "Enter"}, {"Back or close", "Esc"}, {"Copy selected text", KEY + " C"}};
        for (var r : rows) body.getChildren().add(css(row(8, grow(label(r[0], "secondary")), label(r[1], "key")), "shortcutRow"));
        action("Done", this::close);
    }
}
