package com.mcmiddleearth.minigames.scoreboard;

import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import net.kyori.adventure.text.Component;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The shared player count objective (R32): made through the Criteria overload with a component title, and its entry
 * "players " in blue, as 2.6.3's {@code ChatColor.BLUE + "players "} wrote it.
 */
class GameScoreboardTest extends MiniGamesTest {

    @Test
    void playerCountObjectiveAsBefore() {
        GameScoreboard board = new GameScoreboard("Quiz");
        Objective count = board.getScoreboard().getObjective("PlayerCount");

        assertEquals(Criteria.DUMMY, count.getTrackedCriteria());
        assertEquals(Component.text("Quiz"), count.displayName());
        assertEquals(DisplaySlot.SIDEBAR, count.getDisplaySlot());
        board.incrementPlayer();
        board.incrementPlayer();
        board.decrementPlayer();
        assertTrue(count.getScore("§9players ").isScoreSet());
        assertEquals(1, count.getScore("§9players ").getScore());
    }
}
