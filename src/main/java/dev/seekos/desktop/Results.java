package dev.seekos.desktop;

import dev.seekos.search.SearchQuery;
import dev.seekos.storage.WorkspaceIndex.Hit;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import java.util.*;
import java.util.concurrent.*;

import static dev.seekos.desktop.Ui.*;

final class Results implements AutoCloseable {
    static final String[] TYPES = {"All files", "Java", "PDF", "Notes"};
    private static final String[] ICONS = {"grid", "code", "pdf", "txtfile"};
    final VBox header = new VBox();
    final VBox view = css(new VBox(), "results");
    final TextField field = new TextField();
    final ListView<Hit> list = new ListView<>();
    final Button side;
    private final Button theme, filter, syntax, order;
    private final Label count = label("0 results", "count");
    private final Label key = label(KEY + " K", "key");
    private final Button[] tabs = new Button[4];
    private final Label[] totals = new Label[4];
    private final Controller app;
    private final PauseTransition history = new PauseTransition(Duration.millis(950));
    private boolean updating, valid;
    private SearchQuery query = SearchQuery.parse("");
    private final ThreadPoolExecutor snippets = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(64), Thread.ofPlatform().name("seekos-snippet-", 1).daemon().factory(),
            new ThreadPoolExecutor.DiscardOldestPolicy());

    Results(Controller app) {
        this.app = app;
        side = tool("sidebar", "Show sidebar", app::toggleSidebar);
        field.setPromptText("Search files, notes and code");
        field.setAccessibleText("Search files, notes and code");
        field.setMinWidth(30);
        var clear = tool("x", "Clear search", () -> { field.clear(); field.requestFocus(); });
        clear.visibleProperty().bind(field.textProperty().isNotEmpty());
        var input = css(row(12, css(icon("search", 22), "accent"), grow(field), clear, key), "input");
        input.setOnMouseClicked(e -> field.requestFocus());
        field.focusedProperty().addListener((o,a,b) -> toggle(input, "focused", b));
        filter = button("Filters", "sliders", app.dialogs::filters, "outline");
        tip(filter, "Filter sources and file types");
        theme = tool("sun", "Switch theme", app::switchTheme);
        theme.setId("theme");
        header.getChildren().add(css(row(13, side, grow(input), filter, theme), "top"));
        var bar = css(row(24), "tabs");
        for (int i = 0; i < 4; i++) {
            int n = i;
            totals[i] = label("0", "total");
            var graphic = row(8, icon(ICONS[i],16), label(TYPES[i], "tabText"), totals[i]);
            graphic.setMouseTransparent(true);
            tabs[i] = button("", null, () -> { app.tab = n; app.search(0, false); }, "category");
            tabs[i].setGraphic(graphic);
            tabs[i].setAccessibleText(TYPES[i]);
            bar.getChildren().add(tabs[i]);
        }
        syntax = button("Search syntax", "help", app.dialogs::syntax, "quiet");
        tip(syntax, "Search syntax");
        bar.getChildren().addAll(space(), syntax);
        header.getChildren().add(bar);
        order = button("Default", "sort", app.dialogs::sort, "quiet");
        order.setGraphic(icon("sort", 15));
        var sortBox = row(0, order, icon("down", 14));
        sortBox.setOnMouseClicked(e -> { if (!app.dialogs.active()) app.dialogs.sort(); });
        view.getChildren().addAll(css(row(8, grow(count), sortBox), "listHeader"), list);
        view.setMinWidth(295);
        list.setCellFactory(l -> new ResultCell());
        list.setAccessibleText("Search results");
        VBox.setVgrow(list, Priority.ALWAYS);
        list.setPlaceholder(empty("search", "No results", "Try another word or clear the filters."));
        list.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> {
            if (!updating && valid && !app.small) app.reader.display(b);
        });
        field.textProperty().addListener((o,a,b) -> app.search(180, false));
        history.setOnFinished(e -> app.remember());
    }

    void stopHistory() { history.stop(); }
    void pending() {
        valid = false;
        history.stop();
        count.setText("Searching…");
        app.reader.pending();
    }
    boolean valid() { return valid; }
    Hit selected() { return valid ? list.getSelectionModel().getSelectedItem() : null; }
    SearchQuery query() { return query; }
    void focus() { field.requestFocus(); field.selectAll(); }
    void theme() {
        theme.setGraphic(icon(app.state.light ? "moon" : "sun", 20));
        tip(theme, app.state.light ? "Switch to dark theme" : "Switch to light theme");
    }

    void resize() {
        list.setFixedCellSize(app.compact ? 94 : 108);
        show(key, !app.small);
        syntax.setText(app.narrow ? "" : "Search syntax");
        filter.setText(app.small ? "" : "Filters");
        for (var tab : tabs) show(((HBox)tab.getGraphic()).getChildren().getFirst(), !app.small);
    }

    void move(int delta) {
        if (list.getItems().isEmpty() || !valid) return;
        int index = Math.clamp(list.getSelectionModel().getSelectedIndex() + delta, 0, list.getItems().size() - 1);
        list.getSelectionModel().select(index);
        list.scrollTo(index);
    }

    void invalid(String message) {
        updating = true;
        list.getItems().clear();
        updating = false;
        count.setText("Check your query");
        for (var total : totals) total.setText("0");
        list.setPlaceholder(empty("help", "Invalid search", message));
        app.reader.display(null);
        if (app.expanded) app.expand(false);
    }

    void apply(SearchView model, String text, SearchQuery parsed, boolean keep) {
        var old = list.getSelectionModel().getSelectedItem();
        int selected = model.selected(keep ? old : null);
        query = parsed;
        updating = true;
        valid = true;
        var n = model.hits().size();
        count.setText(n + (n == 1 ? " result" : " results") + (app.folder == null ? "" : " in " + app.folder.getFileName()));
        order.setText(switch (app.sort.effective(app.scope, query)) {
            case RELEVANCE -> "Relevance";
            case NAME -> "Name";
            case TYPE -> "File type";
            case DEFAULT -> app.scope == SearchView.Scope.RECENT ? "Recent" : "Default";
        });
        for (int i = 0; i < tabs.length; i++) {
            totals[i].setText("" + model.counts()[i]);
            toggle(tabs[i], "active", app.tab == i);
        }
        toggle(filter, "active", app.tab != 0 || app.folder != null);
        if (n == 0) {
            String title = switch (app.scope) {
                case STARRED -> "No starred files";
                case RECENT -> "No recent files";
                case SEARCH -> app.current.label().startsWith("Indexing") ? "Indexing…" : "No results";
            };
            if (app.folder != null && app.current.singleFiles().contains(app.folder)
                    && text.isBlank() && app.tab == 0 && title.equals("No results")) {
                list.setPlaceholder(empty("help", "File not indexed",
                        "Check the file, permissions and size limits, then refresh."));
            } else list.setPlaceholder(empty("search", title, "Try another search or clear the filters."));
        }
        list.setItems(FXCollections.observableArrayList(model.hits()));
        if (selected >= 0) {
            list.getSelectionModel().select(selected);
            if (!keep || !Objects.equals(old, selected())) list.scrollTo(selected);
        }
        updating = false;
        if (!app.small || app.expanded) app.reader.display(selected());
        if (!keep && n > 0 && !text.isBlank() && !app.state.history.contains(text)) history.playFromStart();
    }

    private final class ResultCell extends ListCell<Hit> {
        private final Label name = label("", "resultTitle"), where = label("", "where"), path = label("", "path");
        private final HBox line = row(0);
        private final VBox data = new VBox(5, row(6, grow(name), where), path, line);
        private final HBox card = css(row(13), "card");
        private Future<?> job;
        private long version;

        ResultCell() {
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            card.setAlignment(Pos.TOP_LEFT);
            data.setMinWidth(0);
            HBox.setHgrow(data, Priority.ALWAYS);
            VBox.setMargin(line, new Insets(5,0,0,0));
            line.setMinWidth(0);
            var clip = new Rectangle();
            clip.widthProperty().bind(line.widthProperty());
            clip.heightProperty().bind(line.heightProperty());
            line.setClip(clip);
            card.prefWidthProperty().bind(widthProperty().subtract(26));
            card.setMinWidth(0);
            setOnMouseClicked(e -> {
                if (getItem() != null && valid && e.getButton() == MouseButton.PRIMARY) {
                    app.remember();
                    if (app.small || e.getClickCount() == 2) app.expand(true);
                }
            });
            setOnContextMenuRequested(e -> {
                if (getItem() != null && valid) {
                    list.getSelectionModel().select(getIndex());
                    app.reader.menu(getItem()).show(this, e.getScreenX(), e.getScreenY());
                    e.consume();
                }
            });
        }

        @Override protected void updateItem(Hit hit, boolean empty) {
            super.updateItem(hit, empty);
            long id = ++version;
            if (job != null) job.cancel(true);
            setGraphic(null);
            setTooltip(null);
            if (empty || hit == null) return;
            var result = hit.result();
            name.setText(hit.name());
            path.setText(hit.parent());
            where.setText(result.page() != null ? "Page " + result.page() : result.line() == null ? "" : "Line " + result.line());
            where.setMinWidth(Region.USE_PREF_SIZE);
            card.getChildren().setAll(badge(result.type(), false), data);
            tip(this, hit.path().toString());
            setGraphic(card);
            line.getChildren().clear();
            if (result.type().equals("pdf")) {
                excerpt(hit, result.preview().isBlank() ? "PDF document" : result.preview());
            } else if (!snippets.isShutdown()) {
                job = snippets.submit(() -> {
                    String text = app.loader.snippet(hit);
                    Platform.runLater(() -> { if (version == id) excerpt(hit, text); });
                });
            }
        }

        private void excerpt(Hit hit, String text) {
            if (hit.result().page() != null && text.startsWith("…")) {
                var anchor = Highlight.WORD.matcher(text);
                while (anchor.find()) {
                    if (query.words().contains(anchor.group().toLowerCase(Locale.ROOT))) {
                        text = text.substring(anchor.start());
                        break;
                    }
                }
            }
            var tokens = Highlight.WORD.matcher(text);
            int pos = 0;
            while (tokens.find()) {
                if (!Highlight.matches(tokens.group(), query, hit, Objects.requireNonNullElse(hit.result().line(), 0))) continue;
                if (pos < tokens.start()) part(text.substring(pos, tokens.start()), false);
                part(tokens.group(), true);
                pos = tokens.end();
            }
            if (pos < text.length()) part(text.substring(pos), false);
        }

        private void part(String value, boolean match) {
            var span = label(value, match ? "snippet marked" : "snippet");
            span.setMinWidth(Region.USE_PREF_SIZE);
            line.getChildren().add(span);
        }
    }

    @Override public void close() { history.stop(); snippets.shutdownNow(); }
}
