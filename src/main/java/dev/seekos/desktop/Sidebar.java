package dev.seekos.desktop;

import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.nio.file.Path;

import static dev.seekos.desktop.Ui.*;
import static dev.seekos.desktop.SearchView.Scope;

final class Sidebar {
    final VBox view = css(new VBox(), "sidebar");
    private final VBox content = new VBox();
    private final Controller app;

    Sidebar(Controller app) {
        this.app = app;
        var brand = css(row(10, logo(35), grow(label("SeekOS", "wordmark")),
                tool("sidebar", "Hide sidebar", app::toggleSidebar)), "brand");
        var scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        var bottom = css(new VBox(4, nav("Shortcuts", "keyboard", app.dialogs::shortcuts, false),
                nav("Settings", "settings", app.dialogs::settings, false)), "low");
        view.getChildren().addAll(brand, scroll, bottom);
        view.setMinWidth(Region.USE_PREF_SIZE);
        view.setMaxWidth(Region.USE_PREF_SIZE);
        update();
    }

    private Button nav(String text, String icon, Runnable action, boolean selected) {
        var b = button(text, icon, action, "nav");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setMinWidth(0);
        toggle(b, "active", selected);
        return b;
    }

    void update() {
        content.getChildren().clear();
        var menu = new VBox(4);
        String[] names = {"Search", "Starred", "Recent"}, icons = {"search", "star", "history"};
        for (Scope scope : Scope.values()) {
            var b = nav(names[scope.ordinal()], icons[scope.ordinal()], () -> app.choose(scope, null),
                    app.scope == scope && app.folder == null);
            if (scope == Scope.STARRED) {
                Label count = label("" + app.state.stars.size(), "muted");
                count.setMouseTransparent(true);
                StackPane.setAlignment(count, Pos.CENTER_RIGHT);
                StackPane.setMargin(count, new Insets(0, 13, 0, 0));
                menu.getChildren().add(new StackPane(b, count));
            } else menu.getChildren().add(b);
        }
        var add = tool("plus", "Add folder", app.dialogs::add);
        content.getChildren().addAll(menu, css(row(5, grow(label("F O L D E R S", "section")), add), "sectionRow"));
        int index = 0;
        var folders = new VBox(3);
        for (Path path : app.current.folders()) {
            String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
            boolean missing = !app.current.available().contains(path);
            var b = nav(name + (missing ? " · Offline" : ""), "folder", () -> app.choose(Scope.SEARCH, path),
                    path.equals(app.folder));
            css(b, "folderNav f" + index++ % 3);
            tip(b, path.toString() + "\nRight-click for folder actions");
            b.setContextMenu(new ContextMenu(item("Show folder path", () -> app.dialogs.folder(path)),
                    item("Copy folder path", () -> app.copy(path.toString())), item("Refresh folder", () -> app.refresh(path)),
                    item("Remove from index…", () -> app.dialogs.remove(path))));
            folders.getChildren().add(b);
        }
        content.getChildren().add(folders);
        if (!app.state.history.isEmpty()) {
            content.getChildren().add(css(row(0, label("R E C E N T   S E A R C H E S", "section")), "sectionRow"));
            var queries = new VBox(4);
            app.state.history.stream().limit(3).forEach(q -> {
                var b = nav(q, "clock", () -> app.query(q), false);
                b.setGraphic(icon("clock", 15));
                css(b, "queryLink");
                tip(b, q);
                queries.getChildren().add(b);
            });
            content.getChildren().add(queries);
        }
    }
}
