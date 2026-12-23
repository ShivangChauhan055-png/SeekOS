package dev.seekos.desktop;

import dev.seekos.storage.WorkspaceIndex.Hit;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.StyleClassedTextArea;

import java.util.*;
import static dev.seekos.desktop.Ui.*;

final class Reader implements AutoCloseable {
    final BorderPane view = css(new BorderPane(), "preview");
    private final Controller app;
    private final Latest load = new Latest("seekos-preview", Platform::runLater);
    private final Button favorite, open, copy, back;
    private Hit current;
    private StyleClassedTextArea area;
    private String content;
    private int page;
    private double zoom = 1;
    private boolean full;
    private int requestedWidth;
    private final Deque<Integer> offsets = new ArrayDeque<>();

    Reader(Controller app) {
        this.app = app;
        view.setMinWidth(335);
        back = tool("back", "Back to results", () -> app.expand(false));
        favorite = tool("star", "Star file", () -> app.star(current));
        copy = tool("copy", "Copy selection or content", this::copy);
        open = button("Open", "open", () -> app.expand(!full), "primary");
        open.setContentDisplay(ContentDisplay.RIGHT);
        view.setOnContextMenuRequested(e -> {
            if (current != null) {
                menu(current).show(view, e.getScreenX(), e.getScreenY());
                e.consume();
            }
        });
        view.widthProperty().addListener((obs,old,width) -> {
            if (!view.isDisabled() && pdf() && width.doubleValue() > 200 && Math.abs(requestedWidth - width.intValue()) > 3) render(160);
        });
        display(null);
    }

    void expanded(boolean value) {
        full = value;
        show(back, value);
        open.setText(value ? "Close" : "Open");
        open.setGraphic(icon(value ? "x" : "open", 16));
    }

    void star() {
        boolean yes = current != null && app.state.stars.contains(current.path());
        toggle(favorite, "gold", yes);
        tip(favorite, yes ? "Remove star" : "Star file");
    }

    private boolean pdf() { return current != null && current.result().type().equals("pdf"); }

    void pending() {
        load.cancel();
        view.setDisable(true);
    }

    void display(Hit hit) {
        view.setDisable(false);
        boolean same = hit != null && hit.equals(current);
        clear();
        current = hit;
        view.setBottom(null);
        if (hit == null) {
            view.setTop(null);
            view.setCenter(empty("eye", "Preview", "Select a file to see its contents."));
            return;
        }
        var title = label(hit.name(), "previewTitle");
        tip(title, hit.path().toString());
        var names = grow(new VBox(6, title, label(hit.parent(), "path")));
        names.setMinWidth(0);
        names.setAlignment(Pos.CENTER_LEFT);
        var graphic = badge(hit.result().type(), true);
        graphic.visibleProperty().bind(view.widthProperty().greaterThan(450));
        graphic.managedProperty().bind(graphic.visibleProperty());
        var header = css(row(12, back, graphic, names, row(4, favorite, copy), open), "previewHeader");
        view.setTop(header);
        star();
        view.setCenter(label("Loading preview…", "muted"));
        if (pdf()) {
            if (!same) { zoom = 1; page = Objects.requireNonNullElse(hit.result().page(), 1); }
            render(40);
        } else {
            offsets.clear();
            var query = app.results.query();
            load.submit(25, () -> {
                var source = app.loader.source(hit);
                return new Part(source, Highlight.style(source, Highlight.offset(source, hit.result().line()), query, hit));
            }, this::text, this::failed);
        }
    }

    private record Part(PreviewLoader.Source source, Highlight.Styled styled) {}

    private void text(Part part) {
        var styled = part.styled();
        var source = part.source();
        content = source.content();
        copy.setDisable(content.isBlank());
        if (area != null) area.dispose();
        boolean code = current.result().type().equals("java");
        int active = Objects.requireNonNullElse(current.result().line(), 0);
        area = code ? new CodeArea() : new StyleClassedTextArea();
        area.setEditable(false);
        area.setWrapText(!code);
        area.setContextMenu(null);
        css(area, code ? "source" : "document");
        area.replaceText(styled.text());
        if (styled.spans() != null) area.setStyleSpans(0, styled.spans());
        if (code) area.setParagraphGraphicFactory(index -> {
            int n = styled.first() + index;
            return label("" + n, n == active ? "gutter currentLine" : "gutter");
        });
        int pos = active - styled.first();
        if (pos >= 0 && pos < area.getParagraphs().size()) area.setParagraphStyle(pos, List.of("matchLine"));
        var scroll = css(new VirtualizedScrollPane<>(area), "textScroll");
        view.setCenter(scroll);
        var meta = meta(code ? "Java" : current.result().type().equals("md") ? "Markdown" : "Text");
        meta.getChildren().addAll(label(source.lines() + (source.lines() == 1 ? " line" : " lines"), "muted"), label("UTF-8", "muted"), space());
        int after = styled.offset() + styled.text().length();
        if (styled.offset() > 0 || after < content.length()) {
            Button prev = tool("left", "Earlier text", () -> section(source,
                    offsets.isEmpty() ? Math.max(0, styled.offset() - 40000) : offsets.pop()));
            Button next = tool("right", "Later text", () -> { offsets.push(styled.offset()); section(source, after); });
            prev.setDisable(styled.offset() == 0);
            next.setDisable(after == content.length());
            meta.getChildren().addAll(prev, next);
        }
        if (active > 0) {
            var jump = button("Line " + active, "search", () -> display(current), "lineJump");
            jump.setGraphic(icon("search", 14));
            tip(jump, "Return to the matching line");
            meta.getChildren().add(jump);
        }
        view.setBottom(meta);
        var shown = area;
        Platform.runLater(() -> {
            if (area == shown && pos >= 0 && pos < shown.getParagraphs().size()) shown.showParagraphAtCenter(pos);
        });
    }

    private void section(PreviewLoader.Source source, int start) {
        var query = app.results.query();
        var hit = current;
        load.submit(0, () -> new Part(source, Highlight.style(source, start, query, hit)), this::text, this::failed);
    }

    private HBox meta(String name) {
        return css(row(12, label(name, "kind " + current.result().type()), css(new Region(), "separatorLine")), "meta");
    }

    private void render(int delay) {
        Hit hit = current;
        int number = page;
        var words = app.results.query().words();
        requestedWidth = (int) view.getWidth();
        double width = Math.max(210, requestedWidth - 57) * zoom;
        int pixels = (int) Math.min(4500, width * Math.max(1.5, app.stage.getOutputScaleX()));
        copy.setDisable(true);
        load.submit(delay, () -> app.loader.page(hit, number, pixels, words), data -> pdf(data, width), this::failed);
    }

    private void pdf(PreviewLoader.Page data, double width) {
        content = data.text();
        copy.setDisable(content.isBlank());
        var image = new WritableImage(data.width(), data.height());
        image.getPixelWriter().setPixels(0, 0, data.width(), data.height(), PixelFormat.getIntArgbInstance(),
                data.pixels(), 0, data.width());
        var pageImage = new ImageView(image);
        pageImage.setFitWidth(width);
        pageImage.setPreserveRatio(true);
        var paper = css(new Pane(pageImage), "paper");
        double factor = width / data.width() * data.scale();
        for (var mark : data.marks()) {
            var r = new Rectangle(mark.x()*factor, mark.y()*factor, mark.width()*factor, mark.height()*factor);
            r.setFill(Color.web("#ffcc57", .57));
            r.setArcWidth(5);
            r.setArcHeight(5);
            r.setBlendMode(javafx.scene.effect.BlendMode.MULTIPLY);
            paper.getChildren().add(r);
        }
        var pages = new VBox(12, paper);
        pages.setFillWidth(false);
        pages.setAlignment(Pos.TOP_CENTER);
        pages.setPadding(new Insets(20, 24, 24, 24));
        var scroll = css(new ScrollPane(pages), "paperScroll");
        scroll.setPannable(true);
        if (zoom <= 1) scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        var body = new BorderPane(scroll);
        String excerpt = current.result().preview();
        if (!excerpt.isBlank() && Objects.equals(current.result().page(), page) && data.marks().isEmpty()) {
            var quote = label("Indexed excerpt   " + excerpt, "excerpt");
            quote.setWrapText(true);
            body.setBottom(quote);
        }
        view.setCenter(body);
        var meta = meta("PDF");
        var prev = tool("left", "Previous page", () -> changePage(-1));
        var next = tool("right", "Next page", () -> changePage(1));
        prev.setDisable(page <= 1);
        next.setDisable(page >= data.total());
        var minus = tool("minus", "Zoom out", () -> zoom(zoom - .25));
        var plus = tool("plus", "Zoom in", () -> zoom(zoom + .25));
        plus.setDisable(zoom >= 3);
        minus.setDisable(zoom <= .5);
        var fit = button(zoom == 1 ? "Fit" : Math.round(zoom * 100) + "%", null, () -> zoom(1), "quiet");
        tip(fit, "Fit to width");
        var total = label(data.total() + (data.total() == 1 ? " page" : " pages"), "muted");
        total.visibleProperty().bind(view.widthProperty().greaterThan(485));
        total.managedProperty().bind(total.visibleProperty());
        var where = label("Page " + page + " of " + data.total(), "muted");
        meta.getChildren().addAll(total, space(), row(1, minus, fit, plus), space(), row(2, prev, where, next));
        view.setBottom(meta);
        if (content.isBlank()) tip(copy, "No selectable text on this page");
        else tip(copy, "Copy page text");
    }

    private void changePage(int delta) {
        if (view.getBottom().isDisabled()) return;
        page += delta;
        view.getBottom().setDisable(true);
        view.setCenter(label("Loading page…", "muted"));
        render(0);
    }

    private void zoom(double value) { zoom = Math.clamp(value, .5, 3); render(50); }

    private void failed(Exception failure) {
        String message = failure.getMessage();
        if (failure instanceof java.nio.file.FileSystemException || message == null ||
                !message.matches("(PDF |Page |Password-|Encrypted |Unsupported PDF |Source |Folder ).*")) {
            message = pdf() ? "Cannot read this PDF. Check access or refresh the index." : "Source missing, unreadable or changed.";
        }
        var box = empty("eye", "Preview unavailable", message);
        var hit = current;
        box.getChildren().add(button(hit.singleFile() ? "Refresh file" : "Refresh folder", "history", () -> app.refresh(hit.root()), "outline"));
        view.setCenter(box);
        view.setBottom(null);
    }

    ContextMenu menu(Hit hit) {
        var menu = new ContextMenu(item("Open reader", () -> app.expand(true)),
                item(app.state.stars.contains(hit.path()) ? "Remove star" : "Star file", () -> app.star(hit)),
                item("Copy file path", () -> app.copy(hit.path().toString())),
                item("Open externally", () -> app.external(hit, false)),
                item(MAC ? "Reveal in Finder" : "Show in folder", () -> app.external(hit, true)),
                item(hit.singleFile() ? "Refresh file" : "Refresh containing folder", () -> app.refresh(hit.root())));
        if (hit.equals(current) && content != null) {
            menu.getItems().add(2, item(pdf() ? "Copy page text" : "Copy complete source", () -> app.copy(content)));
            if (area != null && !area.getSelectedText().isEmpty()) menu.getItems().add(2, item("Copy selected text", this::copy));
        }
        return menu;
    }

    private void copy() {
        app.copy(area != null && !area.getSelectedText().isEmpty() ? area.getSelectedText() : content);
    }

    private void clear() {
        load.cancel();
        copy.setDisable(true);
        tip(copy, "Copy selection or content");
        content = null;
        if (area != null) area.dispose();
        area = null;
    }

    @Override public void close() { clear(); load.close(); }
}
