package com.mcmiddleearth.minigames.geoGuessr;

import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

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

    /** A symbolic link, or the test is skipped where this system can't make one (Windows without developer mode). */
    private static void link(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            assumeTrue(false, "cannot create a symlink here: " + e);
        }
    }

    @Test
    void followsSymlinks() throws Exception {
        Path link = temp.resolve("warps");
        link(link, FIXTURES.toAbsolutePath());
        try {
            assertEquals(3, load(link, "world").size());
        } finally {
            // removed here, so JUnit's clean-up doesn't warn about a link that leads out of the temp folder
            Files.delete(link);
        }
    }

    /**
     * R35 (h): one folder the walk can't enter (here a link back up the tree, a loop) is skipped, and the rest is
     * read. Files.walk threw on it and the whole read came back empty.
     */
    @Test
    void aFolderThatCannotBeReadIsSkippedAndTheRestRead() throws Exception {
        Path folder = temp.resolve("loop");
        Files.createDirectories(folder.resolve("survival"));
        Files.copy(FIXTURES.resolve("survival").resolve("crossroads.yml"), folder.resolve("survival").resolve("a.yml"));
        Files.copy(FIXTURES.resolve("survival").resolve("helms-deep.yml"), folder.resolve("z.yml"));
        link(folder.resolve("survival").resolve("back"), folder.toAbsolutePath());
        List<String> warnings;
        List<WarpPoint> warps;
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            warps = load(folder, "world");
            warnings = log.messagesAtLeast(Level.WARNING);
        }

        assertEquals(List.of("Crossroads", "Helm's Deep"), names(warps));
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).startsWith("GeoGuessr skipped 1 warp file(s) or folder(s) it could not read; "
                + "the first was back: could not be read (java.nio.file.FileSystemLoopException"), warnings.get(0));
    }

    @Test
    void badFileSkippedWithOneWarn() throws Exception {
        Path folder = temp.resolve("bad");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("a-broken.yml"), "name: [unclosed\n  type: : :");
        Files.writeString(folder.resolve("b-broken.yml"), "just text");
        Files.writeString(folder.resolve("c-nolocation.yml"), "name: X\ntype: PUBLIC\n");
        Files.copy(FIXTURES.resolve("survival").resolve("crossroads.yml"), folder.resolve("ok.yml"));
        List<String> warnings;
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            assertEquals(List.of("Crossroads"), names(load(folder, "world")));
            warnings = log.messagesAtLeast(Level.WARNING);
        }
        assertEquals(1, warnings.size(), warnings.toString());
        // R35 (i): the first failure's cause, not only its name
        assertEquals("GeoGuessr skipped 3 warp file(s) or folder(s) it could not read; the first was a-broken.yml: "
                + "not valid YAML (while parsing a flow sequence).", warnings.get(0));
    }

    /** R35 (i): a file that is YAML but no warp says so. */
    @Test
    void theWarnNamesAMissingKeyAsTheCause() throws Exception {
        Path folder = temp.resolve("bad");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("a-nolocation.yml"), String.join("\n", "name: X", "type: PUBLIC", ""));
        Files.writeString(folder.resolve("b-broken.yml"), "just text");
        List<String> warnings;
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            assertEquals(List.of(), load(folder, "world"));
            warnings = log.messagesAtLeast(Level.WARNING);
        }
        assertEquals(List.of("GeoGuessr skipped 2 warp file(s) or folder(s) it could not read; the first was "
                + "a-nolocation.yml: it has no name, type or location (world, x, y and z)."), warnings);
    }

    @Test
    void missingFolderGivesEmpty() throws Exception {
        assertEquals(List.of(), load(temp.resolve("nope"), "world"));
    }
}
