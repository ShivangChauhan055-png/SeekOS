package dev.seekos.desktop;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.*;
import java.nio.file.*;
import java.nio.channels.*;
import java.util.List;

public final class SeekApplication extends Application {
    static volatile boolean windowVerified;
    private final Path home = LocalState.home();
    private LocalState preferences;
    private Controller controller;
    private FileChannel lock;
    private String error;

    @Override public void init() {
        try {
            Files.createDirectories(home);
            lock = FileChannel.open(home.resolve("desktop.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            if (lock.tryLock() == null) { error = "This SeekOS library is already open."; return; }
            preferences = LocalState.load(home);
        } catch (Exception e) { error = "Cannot open local settings. Check the SeekOS data directory."; }
    }

    @Override public void start(Stage stage) throws Exception {
        if (error != null) {
            new Alert(Alert.AlertType.ERROR, error).showAndWait();
            Platform.exit();
            return;
        }
        Ui.load();
        stage.setTitle("SeekOS");
        stage.getIcons().add(new Image(Ui.resource("SeekOS.png")));
        controller = new Controller(stage, home, preferences);
        var p = preferences;
        List<Screen> screens = Double.isFinite(p.x) && Double.isFinite(p.y)
                ? Screen.getScreensForRectangle(p.x, p.y, 50, 50) : List.of();
        Rectangle2D area = (screens.isEmpty() ? Screen.getPrimary() : screens.getFirst()).getVisualBounds();
        double w = Math.clamp(Double.isFinite(p.width) ? p.width : 1440, 540, Math.max(540, area.getWidth() - 12));
        double h = Math.clamp(Double.isFinite(p.height) ? p.height : 900, 460, Math.max(460, area.getHeight() - 48));
        stage.setMinWidth(530);
        stage.setMinHeight(450);
        var scene = new Scene(controller.root, w, h);
        scene.getStylesheets().add(Ui.CSS);
        stage.setScene(scene);
        if (!screens.isEmpty()) {
            stage.setX(Math.clamp(p.x, area.getMinX(), Math.max(area.getMinX(), area.getMaxX() - w - 12)));
            stage.setY(Math.clamp(p.y, area.getMinY(), Math.max(area.getMinY(), area.getMaxY() - h - 42)));
        }
        controller.bind(scene);
        stage.show();
        if (p.maximized) stage.setMaximized(true);
        controller.begin();
        if (getParameters().getRaw().equals(List.of("--smoke-window"))) {
            var poll = new javafx.animation.Timeline();
            poll.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.millis(250), event -> {
                if (controller.ready() && stage.isShowing() && !stage.getIcons().isEmpty()) {
                    stage.getScene().getRoot().applyCss();
                    windowVerified = !stage.getIcons().getFirst().isError();
                    poll.stop();
                    stage.close();
                }
            }));
            poll.setCycleCount(80);
            poll.setOnFinished(event -> stage.close());
            poll.play();
        }
    }

    @Override public void stop() {
        if (controller != null) controller.close(this::release);
        else release();
    }

    private void release() {
        try { if (lock != null) lock.close(); }
        catch (java.io.IOException e) { System.err.println("Could not release the desktop lock."); }
    }

    public static void main(String[] args) { launch(args); }
}
