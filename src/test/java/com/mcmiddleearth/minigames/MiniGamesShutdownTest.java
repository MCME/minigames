package com.mcmiddleearth.minigames;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shutdown path, called directly so MockBukkit's own plugin cleanup cannot hide a task. */
class MiniGamesShutdownTest extends MiniGamesTest {

    private long pending() {
        return server.getScheduler().getPendingTasks().stream().filter(t -> t.getOwner() == plugin).count();
    }

    @Test
    void onDisableSchedulesNothing() {
        PlayerMock m1 = player("M1");
        PlayerMock m2 = player("M2");
        run(m1, "game create hide g1");
        run(m2, "game create race r1");
        PlayerMock p = player("P1");
        run(p, "game join g1");
        AbstractGame g1 = plugin.games().byName("g1").orElseThrow();
        g1.setStartTimer(30);
        g1.startCountdown();
        long before = pending();

        plugin.endAllGamesForShutdown();

        assertTrue(pending() <= before, "pending tasks went from " + before + " to " + pending());
        assertEquals(0, pending(), "every game task died with its game");
        assertTrue(plugin.games().all().isEmpty());
    }
}
