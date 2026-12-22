package dev.seekos.desktop;

import javafx.animation.FadeTransition;
import javafx.geometry.Pos;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.*;
import javafx.scene.text.Font;
import javafx.scene.transform.Scale;
import javafx.util.Duration;

import java.io.IOException;
import java.util.*;

final class Ui {
    static final boolean MAC = System.getProperty("os.name").startsWith("Mac");
    static final String KEY = MAC ? "⌘" : "Ctrl";
    private static final Properties PATHS = new Properties();
    static final String CSS = resource("seekos.css");

    static String resource(String name) {
        return Objects.requireNonNull(Ui.class.getResource("/desktop/" + name)).toExternalForm();
    }

    static void load() throws IOException {
        try (var stream = Ui.class.getResourceAsStream("/desktop/icons.properties")) { PATHS.load(stream); }
        for (String file : List.of("inter/Inter_400Regular.ttf", "inter/Inter_700Bold.ttf", "dm-mono/DMMono_400Regular.ttf")) {
            // Font.loadFont(String, ...) can misread percent-encoded local paths.
            try (var input = Ui.class.getResourceAsStream("/desktop/fonts/" + file)) {
                if (input == null || Font.loadFont(input, 14) == null) throw new IOException("Missing local font.");
            }
        }
    }

    static void toggle(Node node, String name, boolean value) {
        if (!value) node.getStyleClass().remove(name);
        else if (!node.getStyleClass().contains(name)) node.getStyleClass().add(name);
    }

    static void show(Node node, boolean value) {
        node.setVisible(value);
        node.setManaged(value);
    }

    static <T extends Node> T css(T node, String styles) {
        if (!styles.isBlank()) node.getStyleClass().addAll(styles.split(" "));
        return node;
    }

    static Label label(String value, String styles) {
        var label = css(new Label(value), styles);
        label.setMinWidth(0);
        return label;
    }

    static <T extends Region> T grow(T region) {
        HBox.setHgrow(region, Priority.ALWAYS);
        region.setMaxWidth(Double.MAX_VALUE);
        return region;
    }

    static Region space() {
        var r = grow(new Region());
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    static HBox row(double gap, Node... children) {
        HBox box = new HBox(gap, children);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    static <T extends Region> T height(T node, double h) {
        node.setMinHeight(h);
        node.setPrefHeight(h);
        node.setMaxHeight(h);
        return node;
    }

    static StackPane icon(String name, double size) {
        var path = css(new SVGPath(), "glyph");
        path.setContent(Objects.requireNonNull(PATHS.getProperty(name), name));
        path.setStrokeLineCap(StrokeLineCap.ROUND);
        path.setStrokeLineJoin(StrokeLineJoin.ROUND);
        var g = new Group(path);
        g.getTransforms().add(new Scale(size / 24, size / 24));
        var pane = new StackPane(new Group(g));
        pane.setMinSize(size, size);
        pane.setMaxSize(size, size);
        pane.setMouseTransparent(true);
        return pane;
    }

    static Group logo(double size) {
        Group mark = new Group();
        for (String d : List.of("M11 3H35L28 12H13L6 20 1 15Z","M6 20L13 12H29L22 21H7Z","M1 33L8 24H22L30 15 35 21 25 33Z")) {
            var path = css(new SVGPath(), "logo");
            path.setContent(d);
            mark.getChildren().add(path);
        }
        mark.getChildren().get(1).setOpacity(.55);
        mark.getTransforms().add(new Scale(size / 36, size / 36));
        return new Group(mark);
    }

    static Button button(String title, String name, Runnable action, String styles) {
        var b = css(new Button(title), styles);
        if (name != null) b.setGraphic(icon(name, 18));
        b.setOnAction(e -> action.run());
        return b;
    }

    static Button tool(String name, String title, Runnable action) {
        var b = button("", name, action, "iconButton");
        b.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tip(b, title);
        return b;
    }

    static void tip(Control c, String title) {
        c.setAccessibleText(title);
        var t = new Tooltip(title);
        t.setShowDelay(Duration.millis(370));
        c.setTooltip(t);
    }

    static StackPane badge(String type, boolean large) {
        var pane = css(new StackPane(icon(type.equals("txt") ? "txtfile" : type, 20)), "badge " + type);
        int n = large ? 41 : 36;
        pane.setMinSize(n, n);
        pane.setMaxSize(n, n);
        return pane;
    }

    static void fade(Node node) {
        FadeTransition ft = new FadeTransition(Duration.millis(120), node);
        ft.setFromValue(.4);
        ft.setToValue(1);
        ft.play();
    }

    static VBox empty(String graphic, String title, String detail) {
        var description = label(detail, "muted");
        description.setWrapText(true);
        description.setMaxWidth(310);
        description.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var box = css(new VBox(12, icon(graphic, 30), label(title, "headingLabel"), description), "empty");
        box.setAlignment(Pos.CENTER);
        return box;
    }

    static MenuItem item(String title, Runnable action) {
        MenuItem m = new MenuItem(title);
        m.setOnAction(e -> action.run());
        return m;
    }
}
