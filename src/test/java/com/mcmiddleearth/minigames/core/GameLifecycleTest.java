package com.mcmiddleearth.minigames.core;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.HideAndSeekGame;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.Location;
import org.bukkit.event.HandlerList;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameLifecycleTest extends MiniGamesTest {

    private AbstractGame create(PlayerMock manager, String type, String name) {
        run(manager, "game create " + type + " " + name);
        return plugin.games().byName(name).orElseThrow();
    }

    private long pending() {
        return server.getScheduler().getPendingTasks().stream().filter(t -> t.getOwner() == plugin).count();
    }

    /** True when any handler list of any event still holds a listener that is this game. */
    private boolean listensAnywhere(AbstractGame game) {
        for (HandlerList list : HandlerList.getHandlerLists()) {
            for (RegisteredListener rl : list.getRegisteredListeners()) {
                if (rl.getListener() == game) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean listensToBlockBreak(AbstractGame game) {
        for (RegisteredListener rl : BlockBreakEvent.getHandlerList().getRegisteredListeners()) {
            if (rl.getListener() == game) {
                return true;
            }
        }
        return false;
    }

    @Test
    void endedGameUnregistersItsListeners() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        assertTrue(listensToBlockBreak(game), "the game listens while it runs");

        run(manager, "game end");

        assertFalse(listensAnywhere(game));
        for (RegisteredListener rl : PlayerMoveEvent.getHandlerList().getRegisteredListeners()) {
            assertFalse(rl.getListener() instanceof AbstractGame);
        }
    }

    @Test
    void cleanupTaskDoesNotRunAfterEnd() {
        PlayerMock manager = player("M1");
        long before = pending();
        AbstractGame game = create(manager, "hide", "g1");
        assertEquals(before + 1, pending(), "the game schedules its cleanup task");

        run(manager, "game end");
        assertEquals(before, pending(), "the cleanup task died with the game");

        manager.disconnect();
        server.getScheduler().performTicks(6001);
        assertEquals(0, plugin.games().all().size());
        assertTrue(game.hasEnded());
    }

    @Test
    void endingTwiceDoesNothingTheSecondTime() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        PlayerMock p = player("P1");
        run(p, "game join g1");
        plainMessages(p);

        game.end(manager);
        game.end(manager);

        assertEquals(1, plainMessages(p).stream().filter(m -> m.contains("ended")).count());
    }

    @Test
    void cleanupStillEndsAnAbandonedGame() {
        PlayerMock manager = player("M1");
        create(manager, "hide", "g1");

        manager.disconnect();
        server.getScheduler().performTicks(6001);

        assertTrue(plugin.games().all().isEmpty());
    }

    @Test
    void endingOneGameLeavesTheOtherRunning() {
        PlayerMock m1 = player("M1");
        PlayerMock m2 = player("M2");
        HideAndSeekGame g1 = (HideAndSeekGame) create(m1, "hide", "g1");
        HideAndSeekGame g2 = (HideAndSeekGame) create(m2, "hide", "g2");
        PlayerMock p1 = player("P1");
        PlayerMock p2 = player("P2");
        run(p1, "game join g1");
        run(p2, "game join g2");
        g2.setFlightAllowed(true);
        g2.setStartTimer(30);
        g2.startCountdown();
        assertTrue(g2.isCountingDown());
        long before = pending();

        run(m1, "game end");

        assertTrue(g1.hasEnded());
        assertFalse(g2.hasEnded());
        assertEquals(List.of(g2), plugin.games().all());
        assertSame(g2, plugin.games().gameOf(p2.getUniqueId()).orElseThrow());
        assertTrue(plugin.games().gameOf(m2.getUniqueId()).isPresent());
        assertTrue(listensToBlockBreak(g2));
        assertFalse(listensAnywhere(g1));
        assertEquals(before - 1, pending(), "only g1's cleanup task went");
        assertTrue(g2.isCountingDown());
        assertEquals(30, g2.startTimer());
        assertTrue(g2.isFlightAllowed());
    }

    /** A Hide and Seek game whose taking out of one player fails, as a game's own removal code might. */
    private static final class FailingRemoval extends HideAndSeekGame {
        private final java.util.UUID failsFor;

        FailingRemoval(PlayerMock manager, String name, java.util.UUID failsFor) {
            super(manager, name);
            this.failsFor = failsFor;
        }

        @Override
        public void removePlayer(org.bukkit.OfflinePlayer player) {
            if (player.getUniqueId().equals(failsFor)) {
                throw new IllegalStateException("a game's removal failed");
            }
            super.removePlayer(player);
        }
    }

    /**
     * I2: a removal that throws for one player doesn't stop the end. The others are taken out and put back, and the
     * game leaves the registry, cancels its tasks and drops its listeners, with one WARNING naming the game. The
     * earlier code stopped at the throw and left an ended game registered, which no {@code /game end} could end.
     */
    @Test
    void anEndThatFailsForOnePlayerStillEndsTheGame() {
        PlayerMock manager = player("M1");
        PlayerMock a = player("A");
        PlayerMock b = player("B");
        a.setGameMode(org.bukkit.GameMode.CREATIVE);
        b.setGameMode(org.bukkit.GameMode.CREATIVE);
        long before = pending();
        FailingRemoval game = new FailingRemoval(manager, "g1", a.getUniqueId());
        plugin.games().add(game);
        game.addPlayer(a);   // taken out first, so its failure comes before B's removal
        game.addPlayer(b);
        game.setStartTimer(30);
        game.startCountdown();
        assertEquals(org.bukkit.GameMode.ADVENTURE, b.getGameMode());

        try (com.mcmiddleearth.minigames.testutil.LogCapture log =
                     com.mcmiddleearth.minigames.testutil.LogCapture.of(plugin.getLogger())) {
            game.end(null);

            List<String> warnings = log.messagesAtLeast(java.util.logging.Level.WARNING);
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).contains("A") && warnings.get(0).contains("g1"), warnings.get(0));
        }
        assertTrue(game.hasEnded());
        assertTrue(plugin.games().all().isEmpty(), "the game left the registry");
        assertEquals(before, pending(), "its countdown and its manager check were cancelled");
        assertFalse(listensAnywhere(game));
        assertEquals(org.bukkit.GameMode.CREATIVE, b.getGameMode(), "the other player is put back");
        assertEquals(org.bukkit.GameMode.CREATIVE, a.getGameMode(), "and so is the one whose removal failed");
        assertFalse(plugin.games().isInAnyGame(b.getUniqueId()));
        assertFalse(plugin.games().isInAnyGame(a.getUniqueId()));
    }

    /** I2: an end message that can't be sent doesn't stop the end either: the players are still put back. */
    @Test
    void anEndWhoseMessageFailsStillPutsThePlayersBack() {
        PlayerMock manager = player("M1");
        PlayerMock a = player("A");
        a.setGameMode(org.bukkit.GameMode.CREATIVE);
        HideAndSeekGame game = new HideAndSeekGame(manager, "g1") {
            @Override
            public void sendGameEndMessage(org.bukkit.entity.Player sender) {
                throw new IllegalStateException("the chat failed");
            }
        };
        plugin.games().add(game);
        game.addPlayer(a);

        try (com.mcmiddleearth.minigames.testutil.LogCapture log =
                     com.mcmiddleearth.minigames.testutil.LogCapture.of(plugin.getLogger())) {
            game.end(null);

            List<String> warnings = log.messagesAtLeast(java.util.logging.Level.WARNING);
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).contains("g1"), warnings.get(0));
        }
        assertEquals(org.bukkit.GameMode.CREATIVE, a.getGameMode());
        assertTrue(plugin.games().all().isEmpty());
        assertFalse(listensAnywhere(game));
    }

    @Test
    void serverStopEndsRunningGames() {
        create(player("M1"), "hide", "g1");
        create(player("M2"), "race", "r1");
        assertEquals(2, plugin.games().all().size());

        MockBukkit.getMock().getPluginManager().disablePlugin(plugin);

        assertTrue(plugin.games().all().isEmpty());
    }

    @Test
    void startTimerStopsAtZeroAndCancels() {
        PlayerMock manager = player("M1");
        HideAndSeekGame game = (HideAndSeekGame) create(manager, "hide", "g1");
        PlayerMock p = player("P1");
        run(p, "game join g1");
        run(manager, "game timer 10");
        assertEquals(10, game.startTimer());

        run(manager, "game hide 20");
        assertTrue(game.isCountingDown());
        assertFalse(game.isHiding(), "the game waits for its timer");
        server.getScheduler().performTicks(400);

        assertFalse(game.isCountingDown(), "the countdown cancelled itself at zero");
        assertTrue(game.isHiding());
        assertEquals(10, game.startTimer(), "the configured time is kept for the next start");

        game.stop();
        run(manager, "game hide 20");
        server.getScheduler().performTicks(5);
        assertFalse(game.isHiding(), "a second start waits for the timer again and does not fire at once");
        server.getScheduler().performTicks(300);
        assertTrue(game.isHiding());
    }

    @Test
    void timerAppliesToSendersGameOnly() {
        PlayerMock m1 = player("M1");
        PlayerMock m2 = player("M2");
        AbstractGame g1 = create(m1, "hide", "g1");
        AbstractGame g2 = create(m2, "hide", "g2");

        run(m1, "game timer 25");

        assertEquals(25, g1.startTimer());
        assertEquals(0, g2.startTimer());
    }

    @Test
    void unstuckWorksPerGame() {
        PlayerMock m1 = player("M1");
        PlayerMock m2 = player("M2");
        HideAndSeekGame g1 = (HideAndSeekGame) create(m1, "hide", "g1");
        HideAndSeekGame g2 = (HideAndSeekGame) create(m2, "hide", "g2");
        PlayerMock p1 = player("P1");
        PlayerMock p2 = player("P2");
        run(p1, "game join g1");
        run(p2, "game join g2");
        g1.hiding(20);
        g1.seeking();
        g2.hiding(20);
        g2.seeking();
        plainMessages(p1);
        plainMessages(p2);

        run(p1, "game unstuck");
        run(p2, "game unstuck");
        assertTrue(plainMessages(p1).stream().anyMatch(m -> m.contains("will get teleported back")));
        assertTrue(plainMessages(p2).stream().anyMatch(m -> m.contains("will get teleported back")));

        // p1 walks away. That cancels p1's request, although the other game asked last.
        Location from = p1.getLocation();
        Location to = from.clone().add(3, 0, 0);
        server.getPluginManager().callEvent(new PlayerMoveEvent(p1, from, to));

        assertTrue(plainMessages(p1).stream().anyMatch(m -> m.contains("teleport cancelled")));
        assertTrue(plainMessages(p2).stream().noneMatch(m -> m.contains("teleport cancelled")));
    }

    @Test
    void scoreboardTimerStopsWhenGameEnds() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "race", "r1");
        long idle = pending();
        ((com.mcmiddleearth.minigames.scoreboard.RaceGameScoreboard) game.getBoard()).startRace();
        assertEquals(idle + 1, pending(), "the scoreboard's 20-tick timer is running");

        run(manager, "game end");

        assertEquals(0, pending(), "no task of the ended game is left, before its first run could cancel it");
    }

    @Test
    void unstuckRequestClearedWhenGameEndsMidWait() {
        PlayerMock m1 = player("M1");
        HideAndSeekGame g1 = (HideAndSeekGame) create(m1, "hide", "g1");
        PlayerMock p1 = player("P1");
        run(p1, "game join g1");
        g1.hiding(20);
        g1.seeking();
        run(p1, "game unstuck");
        run(m1, "game end");
        server.getScheduler().performTicks(300);

        PlayerMock m2 = player("M2");
        HideAndSeekGame g2 = (HideAndSeekGame) create(m2, "hide", "g2");
        run(p1, "game join g2");
        g2.hiding(20);
        g2.seeking();
        plainMessages(p1);
        run(p1, "game unstuck");

        List<String> messages = plainMessages(p1);
        assertTrue(messages.stream().anyMatch(m -> m.contains("will get teleported back")), messages.toString());
        assertTrue(messages.stream().noneMatch(m -> m.contains("already waiting")));
    }

    @Test
    void lifecycleRefusesToScheduleOnceItsPluginIsDisabled() {
        Plugin other = MockBukkit.createMockPlugin("Other");
        GameLifecycle lifecycle = new GameLifecycle(other);
        AtomicInteger ran = new AtomicInteger();
        assertNotNull(lifecycle.later(ran::incrementAndGet, 0));

        server.getPluginManager().disablePlugin(other);

        assertNull(lifecycle.later(ran::incrementAndGet, 5));
        assertNull(lifecycle.repeat(ran::incrementAndGet, 1, 1));
    }

    @Test
    void closeCancelsTasksAndIsIdempotent() {
        GameLifecycle lifecycle = new GameLifecycle(plugin);
        AtomicInteger ran = new AtomicInteger();
        long before = pending();
        lifecycle.later(ran::incrementAndGet, 0);
        lifecycle.repeat(ran::incrementAndGet, 2, 2);
        assertEquals(before + 2, pending());

        lifecycle.close();
        lifecycle.close();

        assertEquals(before, pending());
        server.getScheduler().performTicks(10);
        assertEquals(0, ran.get());
        assertNull(lifecycle.later(ran::incrementAndGet, 1), "a closed lifecycle schedules nothing");
    }

    @Test
    void laterClampsDelayAndForgetsFinishedTasks() {
        GameLifecycle lifecycle = new GameLifecycle(plugin);
        AtomicInteger ran = new AtomicInteger();
        lifecycle.later(ran::incrementAndGet, 0);
        assertEquals(1, lifecycle.openTasks());
        server.getScheduler().performTicks(1);
        assertEquals(1, ran.get(), "a delay of 0 runs in the next tick");
        assertEquals(0, lifecycle.openTasks());
    }
}
