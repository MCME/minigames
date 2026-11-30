package com.mcmiddleearth.minigames.text;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

import static org.junit.jupiter.api.Assertions.*;

class AnnouncerTest extends MiniGamesTest {

    /** Records what the Discord side was asked to do; no DiscordSRV class is touched. */
    private static final class FakePoster implements DiscordPoster {
        final List<String> posts = new ArrayList<>();
        boolean resolves = true;

        @Override
        public boolean channelKnown(String key) {
            return true;
        }

        @Override
        public String mention(String tag) {
            return "<@" + tag + ">";
        }

        @Override
        public boolean post(String channelKey, String message) {
            if (resolves) {
                posts.add(channelKey + "|" + message);
            }
            return resolves;
        }
    }

    /** The WARNINGs in the captured log that contain the text. */
    private static long warnings(LogCapture log, String containing) {
        return log.at(Level.WARNING).stream().filter(r -> r.getMessage().contains(containing)).count();
    }

    private void reenable() {
        server.getPluginManager().disablePlugin(plugin);
        server.getPluginManager().enablePlugin(plugin);
    }

    @Test
    void privateHideIsNotAnnounced() {
        PlayerMock manager = player("Mgr1");
        PlayerMock other = player("Other1");
        FakePoster poster = new FakePoster();
        plugin.announcer().setPosterForTests(poster);
        plainMessages(other);

        run(manager, "game create hide h1 private");

        assertTrue(plainMessages(other).isEmpty(), "no local broadcast for a private game");
        assertTrue(poster.posts.isEmpty(), "no Discord post for a private game");
        assertTrue(plugin.games().byName("h1").orElseThrow().isAnnounced(), "still open for joining");
    }

    @Test
    void publicHideIsAnnounced() {
        PlayerMock manager = player("Mgr1");
        PlayerMock other = player("Other1");
        FakePoster poster = new FakePoster();
        plugin.announcer().setPosterForTests(poster);
        plainMessages(other);

        run(manager, "game create hide h1");

        List<String> sent = plainMessages(other);
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).contains("Mgr1 started a new Hide and Seek game."), sent.get(0));
        assertEquals(1, poster.posts.size());
        assertTrue(poster.posts.get(0).startsWith("Global|"), poster.posts.get(0));
    }

    @Test
    void geoGuessrDiscordTextUsesWorld() {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create geo g1");
        AbstractGame game = plugin.games().byName("g1").orElseThrow();

        String text = assertDoesNotThrow(() -> plugin.announcer().discordText(game));

        assertTrue(text.contains("World:"), text);
        assertTrue(text.contains("world"), text);
        assertTrue(text.contains("Host:") && text.contains("Mgr1"), text);
        assertTrue(text.contains("Title:") && text.contains("g1"), text);
        assertTrue(text.contains("Time Start:") && text.contains("/game join g1"), text);
    }

    @Test
    void channelFallsBackToGlobal() throws IOException {
        // No discord: block on disk, as on every prod server today.
        Files.writeString(dataFolder().resolve("config.yml"), "sqlConnection:\n  user: x\n");
        reenable();

        assertEquals("Global", plugin.announcer().channelKey());
    }

    /**
     * m2: a config.yml without a {@code discord:} block, as on every prod server, gives the post the jar's emoji.
     * An explicit fallback in the read skipped the jar's defaults, so the post went out without it.
     */
    @Test
    void postCarriesTheJarsEmojiWhenTheConfigHasNoDiscordBlock() throws IOException {
        Files.writeString(dataFolder().resolve("config.yml"), "sqlConnection:\n  user: x\n");
        plugin.reloadConfig();
        PlayerMock manager = player("Mgr1");
        run(manager, "game create quiz q1");
        AbstractGame game = plugin.games().byName("q1").orElseThrow();

        String text = plugin.announcer().discordText(game);

        assertTrue(text.startsWith(":ringmcme: ***Hey,  there is a new game!!!*** :ringmcme:\n"), text);
    }

    /** m2: an emoji the file sets to empty stays off. */
    @Test
    void anEmptyEmojiInTheConfigLeavesItOff() throws IOException {
        Files.writeString(dataFolder().resolve("config.yml"), "discord:\n  channel: Global\n  emoji: \"\"\n");
        plugin.reloadConfig();
        PlayerMock manager = player("Mgr1");
        run(manager, "game create quiz q1");
        AbstractGame game = plugin.games().byName("q1").orElseThrow();

        String text = plugin.announcer().discordText(game);

        assertTrue(text.startsWith(" ***Hey,  there is a new game!!!*** \n"), text);
    }

    @Test
    void missingDiscordSrvWarnsOnceAtEnable() {
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            reenable();
            assertEquals(1, warnings(log, "DiscordSRV not found"));

            run(player("Mgr1"), "game create hide h1");
            run(player("Mgr2"), "game create hide h2");
            run(player("Mgr3"), "game create hide h3");

            assertEquals(1, warnings(log, "DiscordSRV"), "never once per game");
        }
    }

    @Test
    void unresolvedChannelWarnsOncePerRun() {
        FakePoster poster = new FakePoster();
        poster.resolves = false;
        plugin.announcer().setPosterForTests(poster);

        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            run(player("Mgr1"), "game create hide h1");
            run(player("Mgr2"), "game create hide h2");

            assertEquals(1, warnings(log, "Discord channel"));
            assertEquals(List.of("Discord channel 'Global' not found (is DiscordSRV connected yet?). New-game posts are "
                    + "skipped until it is."), log.messagesAtLeast(Level.WARNING));
        }
    }

    @Test
    void existingConfigIsNotRewritten() throws IOException {
        Path config = dataFolder().resolve("config.yml");
        byte[] custom = "# my own\ndiscord:\n  channel: Events\n  emoji: \"\"\n  tag: \"\"\n"
                .getBytes(StandardCharsets.UTF_8);
        Files.write(config, custom);

        reenable();

        assertArrayEquals(custom, Files.readAllBytes(config));
        assertEquals("Events", plugin.announcer().channelKey());
    }

    @Test
    void missingConfigIsWritten() throws IOException {
        Path config = dataFolder().resolve("config.yml");
        assertTrue(Files.exists(config));
        String text = Files.readString(config);
        assertTrue(text.contains("channel: Global"), text);
        assertTrue(text.contains("warps-folder: plugins/MCME-Warps-Paper/warps"), text);
        assertFalse(text.contains("sqlConnection"), text);
        assertFalse(text.contains("password"), text);
    }

    @Test
    void bungeeBroadcastTextUnchanged() {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create hide h1");
        AbstractGame game = plugin.games().byName("h1").orElseThrow();

        // 2.6.3's string, AbstractGame.java:527-534 at a962100, built from the same MessageUtil colour constants.
        var util = new com.mcmiddleearth.pluginutil.message.MessageUtil();
        String expected = util.STRESSED + manager.getName()
                + util.INFO + " started a new "
                + util.STRESSED + game.getType().toString()
                + util.INFO + " game. "
                + "To play that game, type in chat: "
                + util.STRESSED + "/game join " + game.getName()
                + util.INFO + " (If you are at another world you need to first do "
                + util.STRESSED + "/" + "world" + util.INFO + ")";

        assertEquals(expected, plugin.announcer().bungeeText(game, "world"));
        assertTrue(expected.indexOf('§') >= 0);
    }

    /** The start timer's cross-server line, byte for byte 2.6.3's: MessageUtil's info colour, then the text. */
    @Test
    void countdownBroadcastTextUnchanged() {
        String text = "The game h1 will start in 60 seconds.";
        var util = new com.mcmiddleearth.pluginutil.message.MessageUtil();

        assertEquals(util.INFO + text, AbstractGame.crossServerText(text));
    }
}
