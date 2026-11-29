package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Task 17: `/game ready` for GeoGuessr reads MCME-Warps' files and picks only usable warps (fix 1.17). */
class GeoGuessrReadyTest extends MiniGamesTest {

    @TempDir
    Path warps;

    private PlayerMock host;
    private GeoGuessrGame game;

    @BeforeEach
    void host() {
        host = player("Host");
        plugin.getConfig().set("geoguessr.warps-folder", warps.toAbsolutePath().toString());
    }

    /** The game reads areas.yml when it is created, so tests write the file first. */
    private void createGame() {
        run(host, "game create geo g1");
        game = (GeoGuessrGame) PluginData.getGame("g1");
        assertNotNull(game);
        plainMessages(host);
    }

    private void areas(String yaml) throws IOException {
        Files.createDirectories(PluginData.getGeoGuessrDir().toPath());
        Files.writeString(PluginData.getGeoGuessrDir().toPath().resolve("areas.yml"), yaml);
    }

    private void areasAll() throws IOException {
        areas("a:\n  name: all\n  x1: 0\n  z1: 0\n  x2: 0\n  z2: 0\n");
    }

    private void blacklist(String... names) throws IOException {
        StringBuilder yaml = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            yaml.append(i).append(": \"").append(names[i]).append("\"\n");
        }
        Files.writeString(PluginData.getGeoGuessrDir().toPath().resolve("blacklist.yml"), yaml.toString());
    }

    private void warp(String file, String name, String type, double x, double z) throws IOException {
        Files.writeString(warps.resolve(file + ".yml"), "name: \"" + name + "\"\ntype: " + type
                + "\nlocation:\n  world: world\n  x: " + x + "\n  y: 70.0\n  z: " + z
                + "\n  yaw: 0.0\n  pitch: 0.0\ncreatorId: 11111111-1111-1111-1111-111111111111\n"
                + "creatorName: B\nserver: survival\n");
    }

    private void warps(int count) throws IOException {
        for (int i = 1; i <= count; i++) {
            warp("w" + i, "Place " + i, "PUBLIC", i * 100, i * 100);
        }
    }

    /**
     * Waits for the async read to finish and its hop to the main thread to be scheduled, then runs the tick that does
     * the hop (R35 j: a wait on the result, where 50 ticks with a sleep each hoped the read was done by then).
     */
    private void settle() throws Exception {
        try {
            game.warpRead().get(10, TimeUnit.SECONDS);
        } catch (ExecutionException readFailed) {
            // the game logs it in the hop, and the test looks at what the game did
        }
        server.getScheduler().performOneTick();
        assertFalse(game.isLoadingWarps(), "the read is back on the main thread");
    }

    private List<String> ready() throws Exception {
        run(host, "game ready");
        settle();
        return plainMessages(host);
    }

    @Test
    void fewerWarpsThanRoundsCapsRounds() throws Exception {
        areasAll();
        createGame();
        warps(3);
        ready();
        assertTrue(game.isAnnounced());
        assertEquals(3, game.getRoundNumber());
        assertEquals(3, new HashSet<>(game.pickedWarpNames()).size());
    }

    @Test
    void enoughWarpsKeepsRequestedRounds() throws Exception {
        areasAll();
        createGame();
        warps(8);
        ready();
        assertTrue(game.isAnnounced());
        assertEquals(5, game.getRoundNumber());
        assertEquals(5, new HashSet<>(game.pickedWarpNames()).size());
    }

    @Test
    void noWarpsSaysSoAndStaysNotReady() throws Exception {
        areasAll();
        createGame();
        List<String> messages = ready();
        assertTrue(messages.stream().anyMatch(m -> m.contains("No public warps were found for this world.")), messages.toString());
        assertFalse(game.isAnnounced());
        // a missing folder says the same
        plugin.getConfig().set("geoguessr.warps-folder", warps.resolve("missing").toAbsolutePath().toString());
        messages = ready();
        assertTrue(messages.stream().anyMatch(m -> m.contains("No public warps were found for this world.")), messages.toString());
        assertFalse(game.isAnnounced());
        // and it can be tried again once warps exist
        plugin.getConfig().set("geoguessr.warps-folder", warps.toAbsolutePath().toString());
        warps(2);
        ready();
        assertTrue(game.isAnnounced());
        assertEquals(2, game.getRoundNumber());
    }

    @Test
    void blacklistedWarpsAreNotUsable() throws Exception {
        areasAll();
        createGame();
        warps(4);
        blacklist("Place 2");
        ready();
        assertTrue(game.isAnnounced());
        assertEquals(3, game.getRoundNumber());
        assertFalse(game.pickedWarpNames().contains("Place 2"));
    }

    @Test
    void blacklistMatchesNormalisedNames() throws Exception {
        areasAll();
        createGame();
        warp("a", "Helm's Deep", "PUBLIC", 1, 1);
        warp("b", "Amon D\u00een", "PUBLIC", 2, 2);
        warp("c", "Crossroads", "PUBLIC", 3, 3);
        blacklist("helm\u2019s  DEEP", "amon din");
        ready();
        assertEquals(List.of("Crossroads"), game.pickedWarpNames());
        assertEquals(1, game.getRoundNumber());
    }

    @Test
    void everyWarpBlacklistedSaysSoAndStaysNotReady() throws Exception {
        areasAll();
        createGame();
        warps(2);
        blacklist("Place 1", "Place 2");
        List<String> messages = ready();
        assertFalse(game.isAnnounced());
        assertTrue(messages.stream().anyMatch(m -> m.contains("No usable warps")), messages.toString());
    }

    @Test
    void areaFiltersWithStrictBounds() throws Exception {
        areas("a:\n  name: all\n  x1: 0\n  z1: 0\n  x2: 0\n  z2: 0\nb:\n  name: north\n  x1: 0\n  z1: 0\n  x2: 250\n  z2: 250\n");
        createGame();
        warps(5); // (100,100) and (200,200) are inside, the rest outside
        warp("edge", "Edge", "PUBLIC", 250, 100); // on the bound: not inside
        run(host, "game setarea b");
        plainMessages(host);
        ready();
        assertTrue(game.isAnnounced());
        assertEquals(2, game.getRoundNumber());
        assertFalse(game.pickedWarpNames().contains("Edge"));
    }

    @Test
    void gameEndedWhileLoadingDoesNothing() throws Exception {
        areasAll();
        createGame();
        warps(3);
        run(host, "game ready");
        run(host, "game end");
        settle();
        assertFalse(game.isAnnounced());
    }

    @Test
    void secondReadyWhileLoadingIsIgnored() throws Exception {
        areasAll();
        createGame();
        warps(3);
        run(host, "game ready");
        run(host, "game ready");
        settle();
        assertTrue(game.isAnnounced());
        assertEquals(3, game.pickedWarpNames().size());
    }

    @Test
    void restartReReadsTheWarpFiles() throws Exception {
        areasAll();
        createGame();
        warps(3);
        ready();
        assertEquals(3, game.pickedWarpNames().size());
        Files.delete(warps.resolve("w1.yml"));
        Files.delete(warps.resolve("w2.yml"));
        Files.delete(warps.resolve("w3.yml"));
        warp("w4", "Place 4", "PUBLIC", 400, 400);
        warp("w5", "Place 5", "PUBLIC", 500, 500);
        run(host, "game restart");
        settle();
        assertEquals(2, game.getRoundNumber());
        assertEquals(new HashSet<>(List.of("Place 4", "Place 5")), new HashSet<>(game.pickedWarpNames()));
    }

    @Test
    void restartWithNoUsableWarpsChangesNothing() throws Exception {
        areasAll();
        createGame();
        warps(3);
        ready();
        List<String> before = game.pickedWarpNames();
        for (int i = 1; i <= 3; i++) {
            Files.delete(warps.resolve("w" + i + ".yml"));
        }
        plainMessages(host);
        run(host, "game restart");
        settle();
        List<String> messages = plainMessages(host);
        assertTrue(messages.stream().anyMatch(m -> m.contains("No public warps were found")), messages.toString());
        assertFalse(messages.stream().anyMatch(m -> m.contains("You restarted the game")), messages.toString());
        assertEquals(before, game.pickedWarpNames());
        assertEquals(3, game.getRoundNumber());
    }
}
