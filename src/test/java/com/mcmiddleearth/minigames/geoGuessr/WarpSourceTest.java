package com.mcmiddleearth.minigames.geoGuessr;

import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Task 17: the warp files MCME-Warps writes, read for GeoGuessr. */
class WarpSourceTest extends MiniGamesTest {

    private static final Path FIXTURES = Path.of("src", "test", "resources", "fixtures", "warps");

    @TempDir
    Path temp;

    private List<WarpPoint> load(Path folder, String world) throws Exception {
        return new WarpSource(plugin).load(folder, world).get(10, TimeUnit.SECONDS);
    }

    private List<String> names(List<WarpPoint> warps) {
        return warps.stream().map(WarpPoint::name).sorted().toList();
    }

    @Test
    void readsPublicWarpsOfWorld() throws Exception {
        List<WarpPoint> warps = load(FIXTURES, "world");
        assertEquals(List.of("Amon Dîn", "Crossroads", "Helm's Deep"), names(warps));
        WarpPoint amon = warps.stream().filter(w -> w.name().startsWith("Amon")).findFirst().orElseThrow();
        assertEquals(100.5, amon.x());
        assertEquals(70.0, amon.y());
        assertEquals(200.5, amon.z());
    }

    @Test
    void skipsPrivate() throws Exception {
        assertTrue(names(load(FIXTURES, "world")).stream().noneMatch(n -> n.equals("Secret Hideout")));
    }

    @Test
    void skipsOtherWorlds() throws Exception {
        assertEquals(List.of("Moria Gate"), names(load(FIXTURES, "moria")));
    }

    @Test
    void followsSymlinks() throws Exception {
        Path link = temp.resolve("warps");
        try {
            Files.createSymbolicLink(link, FIXTURES.toAbsolutePath());
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            assumeTrue(false, "cannot create a symlink here: " + e);
        }
        assertEquals(3, load(link, "world").size());
    }

    @Test
    void badFileSkippedWithOneWarn() throws Exception {
        Path folder = temp.resolve("bad");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("a-broken.yml"), "name: [unclosed\n  type: : :");
        Files.writeString(folder.resolve("b-broken.yml"), "just text");
        Files.writeString(folder.resolve("c-nolocation.yml"), "name: X\ntype: PUBLIC\n");
        Files.copy(FIXTURES.resolve("survival").resolve("crossroads.yml"), folder.resolve("ok.yml"));
        List<LogRecord> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warnings.add(record);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        plugin.getLogger().addHandler(handler);
        try {
            assertEquals(List.of("Crossroads"), names(load(folder, "world")));
        } finally {
            plugin.getLogger().removeHandler(handler);
        }
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).getMessage().contains("a-broken.yml"), warnings.get(0).getMessage());
    }

    @Test
    void missingFolderGivesEmpty() throws Exception {
        assertEquals(List.of(), load(temp.resolve("nope"), "world"));
    }
}
