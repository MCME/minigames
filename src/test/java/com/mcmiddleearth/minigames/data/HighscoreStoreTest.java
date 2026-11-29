package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HighscoreStoreTest extends MiniGamesTest {

    @TempDir
    Path dir;

    private static final UUID FIXTURE_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Path FIXTURES = Path.of("src", "test", "resources", "fixtures");

    private static Set<String> keys(YamlConfiguration yaml) {
        return new TreeSet<>(yaml.getKeys(true));
    }

    @Test
    void twoGamesWinsAreBothKept() {
        PlayerMock hideManager = player("HideMgr");
        PlayerMock geoManager = player("GeoMgr");
        run(hideManager, "game create hide h1");
        run(geoManager, "game create geo g1");
        AbstractGame hide = plugin.games().byName("h1").orElseThrow();
        AbstractGame geo = plugin.games().byName("g1").orElseThrow();
        UUID seeker = UUID.randomUUID();
        UUID guesser = UUID.randomUUID();

        // 2.6.3: each game kept its own copy, so the next save erased the other game's win.
        hide.getWinHighscore().setSeekWin(seeker);
        geo.getWinHighscore().setGeoWin(guesser);
        hide.getWinHighscore().setSeekWin(seeker);

        File file = new File(PluginData.getHighscoreDir(), "highscore.yml");
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
        assertEquals(2, LegacyReaders.wins(saved, "hide.seek", seeker));
        assertEquals(1, LegacyReaders.wins(saved, "geo", guesser));
    }

    @Test
    void everyGameSharesTheOneStore() {
        run(player("A1"), "game create hide h1");
        run(player("B1"), "game create geo g1");
        AbstractGame hide = plugin.games().byName("h1").orElseThrow();
        AbstractGame geo = plugin.games().byName("g1").orElseThrow();
        assertSame(hide.getWinHighscore(), geo.getWinHighscore());
        assertSame(plugin.highscores(), geo.getWinHighscore());
    }

    @Test
    void highscoreKeysUnchanged() throws Exception {
        Path file = dir.resolve("highscore.yml");
        Files.copy(FIXTURES.resolve("highscore.yml"), file);
        YamlConfiguration fixture = YamlConfiguration.loadConfiguration(file.toFile());
        HighscoreStore store = new HighscoreStore(dir, Logger.getLogger("HighscoreStoreTest"));

        store.setSeekWin(FIXTURE_PLAYER);
        store.setHideWin(FIXTURE_PLAYER);
        store.setGeoWin(FIXTURE_PLAYER);
        store.setRaceWin(FIXTURE_PLAYER);
        store.setQuizWin(FIXTURE_PLAYER);
        store.setHuntWin(FIXTURE_PLAYER);
        store.setManhuntHide(FIXTURE_PLAYER);

        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file.toFile());
        assertEquals(keys(fixture), keys(saved));
        assertEquals(4, LegacyReaders.wins(saved, "hide.seek", FIXTURE_PLAYER));
        assertEquals(3, LegacyReaders.wins(saved, "hide.hide", FIXTURE_PLAYER));
        assertEquals(6, LegacyReaders.wins(saved, "geo", FIXTURE_PLAYER));
        assertEquals(2, LegacyReaders.wins(saved, "race", FIXTURE_PLAYER));
        assertEquals(5, LegacyReaders.wins(saved, "quiz", FIXTURE_PLAYER));
        assertEquals(7, LegacyReaders.wins(saved, "manhunt.hunt", FIXTURE_PLAYER));
        assertEquals(8, LegacyReaders.wins(saved, "manhunt.manhunthide", FIXTURE_PLAYER));
    }

    @Test
    void newStoreWritesEverySectionOfTheLayout() {
        HighscoreStore store = new HighscoreStore(dir, Logger.getLogger("HighscoreStoreTest"));
        UUID uuid = UUID.randomUUID();

        Map<String, Integer> wins = store.getWins(uuid);

        YamlConfiguration saved = YamlConfiguration.loadConfiguration(dir.resolve("highscore.yml").toFile());
        for (String section : new String[] {"hide.seek", "hide.hide", "geo", "race", "quiz", "manhunt.hunt",
                "manhunt.manhunthide"}) {
            assertEquals(Set.of(uuid.toString()), saved.getConfigurationSection(section).getKeys(false), section);
        }
        assertEquals(Set.of("Seeker wins", "Hide wins", "GeoGuessr wins", "Race wins", "Quiz wins", "Hunt wins",
                "Manhunt: Hide wins"), wins.keySet());
    }

    @Test
    void gameExistsKeepsItsRules() {
        HighscoreStore store = new HighscoreStore(dir, Logger.getLogger("HighscoreStoreTest"));
        for (String game : new String[] {"hide", "seek", "geo", "race", "quiz", "hunt", "manhunthide"}) {
            assertTrue(store.gameExists(game), game);
        }
        assertFalse(store.gameExists("nothing"));
    }

    @Test
    void leaderboardIsSortedByWins() {
        HighscoreStore store = new HighscoreStore(dir, Logger.getLogger("HighscoreStoreTest"));
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        store.setQuizWin(a);
        store.setQuizWin(b);
        store.setQuizWin(b);

        Map<String, Object> top = store.getLeaderboard("quiz", 1);

        assertEquals(1, top.size());
        assertEquals(2, top.values().iterator().next());
    }

    @Test
    void unreadableHighscoreFileIsNeverOverwritten() throws Exception {
        byte[] broken = "hide: [unclosed seek: {: : bad: ] ] }}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(dir.resolve("highscore.yml"), broken);
        Files.write(dir.resolve("racetime.yml"), broken);
        Logger log = Logger.getLogger("HighscoreStoreTest.unreadable");
        HighscoreStore store;
        try (LogCapture capture = LogCapture.of(log)) {
            store = new HighscoreStore(dir, log);
            // one SEVERE per file, asserted here and kept out of the test output (R35 d)
            List<String> severe = capture.messagesAtLeast(java.util.logging.Level.SEVERE);
            assertEquals(2, severe.size(), severe.toString());
            assertTrue(severe.get(0).startsWith("highscore.yml could not be read, so it will not be changed while the "
                    + "server runs. Fix or move the file and restart."), severe.get(0));
            assertTrue(severe.get(1).startsWith("racetime.yml could not be read"), severe.get(1));
        }

        store.setSeekWin(UUID.randomUUID());
        store.getWins(UUID.randomUUID());
        UUID racer = UUID.randomUUID();
        store.addRace("race", racer);
        store.setRacePersonalBest("race", racer, 1);

        org.junit.jupiter.api.Assertions.assertArrayEquals(broken, Files.readAllBytes(dir.resolve("highscore.yml")));
        org.junit.jupiter.api.Assertions.assertArrayEquals(broken, Files.readAllBytes(dir.resolve("racetime.yml")));
    }
}
