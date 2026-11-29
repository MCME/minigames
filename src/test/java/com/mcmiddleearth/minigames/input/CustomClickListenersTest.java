package com.mcmiddleearth.minigames.input;

import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.util.List;
import java.util.logging.Level;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R33: typed dialog answers travel in Paper's PlayerCustomClickEvent, so once the server has loaded, MiniGames names
 * every other plugin that listens to it, in one WARNING.
 */
class CustomClickListenersTest extends MiniGamesTest {

    /** A listener that would see every typed answer. */
    public static final class Eavesdropper implements Listener {
        @EventHandler
        public void onCustomClick(PlayerCustomClickEvent event) {
        }
    }

    private void listen(Plugin owner) {
        server.getPluginManager().registerEvents(new Eavesdropper(), owner);
    }

    private List<String> warningsAtServerLoad() {
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            server.getPluginManager().callEvent(new ServerLoadEvent(ServerLoadEvent.LoadType.STARTUP));
            return log.at(Level.WARNING).stream().map(r -> r.getMessage()).toList();
        }
    }

    @Test
    void namesEveryOtherListenerInOneWarning() {
        listen(MockBukkit.createMockPlugin("ChatLogger"));
        Plugin analytics = MockBukkit.createMockPlugin("Analytics");
        listen(analytics);
        listen(analytics);   // registered twice, named once

        List<String> warnings = warningsAtServerLoad();

        assertEquals(1, warnings.size(), warnings.toString());
        assertEquals("What players type into MiniGames dialogs (quiz answers, GeoGuessr guesses, question forms) "
                + "reaches every plugin that listens to Paper's PlayerCustomClickEvent. These plugins listen to it: "
                + "Analytics, ChatLogger.", warnings.get(0));
    }

    @Test
    void miniGamesOwnListenerIsNotNamed() {
        listen(plugin);

        assertTrue(warningsAtServerLoad().isEmpty());
    }

    @Test
    void noOtherListenerNoWarning() {
        MockBukkit.createMockPlugin("Quiet");

        assertTrue(warningsAtServerLoad().isEmpty());
    }
}
