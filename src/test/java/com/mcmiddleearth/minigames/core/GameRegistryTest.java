package com.mcmiddleearth.minigames.core;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameRegistryTest extends MiniGamesTest {

    private AbstractGame create(PlayerMock manager, String name) {
        run(manager, "game create hide " + name);
        return plugin.games().byName(name).orElseThrow();
    }

    @Test
    void playerOfSecondGameIsFound() {
        AbstractGame g1 = create(player("M1"), "g1");
        AbstractGame g2 = create(player("M2"), "g2");
        PlayerMock p = player("P");
        run(p, "game join g2");

        assertEquals(List.of(g1, g2), plugin.games().all());
        assertEquals(g2, plugin.games().gameOf(p.getUniqueId()).orElseThrow());
        assertTrue(plugin.games().isInAnyGame(p.getUniqueId()));
    }

    @Test
    void playerCanBeInOnlyOneGame() {
        AbstractGame g1 = create(player("M1"), "g1");
        create(player("M2"), "g2");
        PlayerMock p = player("P");
        run(p, "game join g1");
        plainMessages(p);

        run(p, "game join g2");

        List<String> messages = plainMessages(p);
        assertEquals("[MiniGames] You are already part of a mini game.", messages.get(messages.size() - 1));
        assertEquals(g1, plugin.games().gameOf(p.getUniqueId()).orElseThrow());
    }

    @Test
    void playerOfSecondGameCannotJoinTheFirst() {
        create(player("M1"), "g1");
        AbstractGame g2 = create(player("M2"), "g2");
        PlayerMock p = player("P");
        run(p, "game join g2");
        plainMessages(p);

        run(p, "game join g1");

        List<String> messages = plainMessages(p);
        assertEquals("[MiniGames] You are already part of a mini game.", messages.get(messages.size() - 1));
        assertEquals(g2, plugin.games().gameOf(p.getUniqueId()).orElseThrow());
    }

    @Test
    void flightBlockAppliesInSecondGame() {
        create(player("M1"), "g1");
        create(player("M2"), "g2");
        PlayerMock p = player("P");
        run(p, "game join g2");
        p.setAllowFlight(true);
        p.setFlying(true);

        PlayerToggleFlightEvent event = new PlayerToggleFlightEvent(p, true);
        server.getPluginManager().callEvent(event);

        assertFalse(p.isFlying());
        assertFalse(p.getAllowFlight());
        assertTrue(event.isCancelled());
    }

    @Test
    void gameSpectatedByFindsSecondGamesSpectator() {
        create(player("M1"), "g1");
        AbstractGame g2 = create(player("M2"), "g2");
        PlayerMock s = player("S");
        g2.addSpectator(s);

        assertEquals(g2, plugin.games().gameSpectatedBy(s.getUniqueId()).orElseThrow());
        assertTrue(plugin.games().gameOf(s.getUniqueId()).isEmpty());
        assertFalse(plugin.games().isInAnyGame(s.getUniqueId()));

        plugin.games().remove(g2);
        assertTrue(plugin.games().gameSpectatedBy(s.getUniqueId()).isEmpty());
    }

    @Test
    void spectatorCanStillCreateAGame() {
        AbstractGame g1 = create(player("M1"), "g1");
        PlayerMock s = player("S");
        g1.addSpectator(s);

        run(s, "game create hide g3");

        AbstractGame g3 = plugin.games().byName("g3").orElseThrow();
        assertEquals(g3, plugin.games().gameOf(s.getUniqueId()).orElseThrow());
        assertTrue(plugin.games().gameSpectatedBy(s.getUniqueId()).isEmpty());
    }

    @Test
    void flightRuleDoesNotApplyToSpectators() {
        AbstractGame g1 = create(player("M1"), "g1");
        PlayerMock s = player("S");
        g1.addSpectator(s);
        s.setAllowFlight(true);
        s.setFlying(true);

        PlayerToggleFlightEvent event = new PlayerToggleFlightEvent(s, true);
        server.getPluginManager().callEvent(event);

        assertFalse(event.isCancelled());
        assertTrue(s.isFlying());
    }
}
