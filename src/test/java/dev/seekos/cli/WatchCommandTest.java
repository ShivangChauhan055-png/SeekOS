package dev.seekos.cli;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class WatchCommandTest {
    @Test void validatesOptionsWithoutLaunchingWatcher() {
        var buffer = new ByteArrayOutputStream();
        var output = new PrintStream(buffer);
        for (String invalid : List.of("watch notes --db index.sqlite --threads 0",
                "watch notes --db index.sqlite --threads 3 --threads 2",
                "watch notes --db index.sqlite --queue-size -1",
                "watch notes --db index.sqlite --debounce-ms invalid",
                "watch notes --db index.sqlite --reconcile-seconds 0",
                "watch notes --db index.sqlite --unknown 10",
                "index notes --db index.sqlite --debounce-ms 1",
                "search term --db index.sqlite --threads 2", "watch notes --db")) {
            assertEquals(2, SeekOsCli.run(invalid.split(" "), output, output), invalid);
        }
        assertEquals(0, SeekOsCli.run(new String[]{"--help"}, output, output));
        assertTrue(buffer.toString().contains("--reconcile-seconds"));
    }
}
