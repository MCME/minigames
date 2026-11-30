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

    /**
     * m7 (R52): {@code /game manager} never hands a game to a player of another game, which would put them in two
     * games at once, with {@code /game revive}'s text for the manager. The game keeps its manager.
     */
    @Test
    void managerHandoverRefusesAPlayerOfAnotherGame() {
        PlayerMock m1 = player("M1");
        AbstractGame g1 = create(m1, "g1");
        create(player("M2"), "g2");
        PlayerMock p = player("P");
        run(p, "game join g2");
        plainMessages(m1);
        plainMessages(p);

        run(m1, "game manager P");

        assertEquals(List.of("[MiniGames] P is already part of a mini game."), plainMessages(m1));
        assertTrue(plainMessages(p).isEmpty());
        assertEquals(m1.getUniqueId(), g1.getManager().getUniqueId());
    }

    /** m7 (R52): nor to the manager of another game, who isn't playing there, with {@code /game join}'s text. */
    @Test
    void managerHandoverRefusesTheManagerOfAnotherGame() {
        PlayerMock m1 = player("M1");
        AbstractGame g1 = create(m1, "g1");
        PlayerMock host = player("Host");
        run(host, "game create quiz q1");
        assertFalse(plugin.games().isInAnyGame(host.getUniqueId()), "a quiz host doesn't play");
        plainMessages(m1);
        plainMessages(host);

        run(m1, "game manager Host");

        assertEquals(List.of("[MiniGames] Host is already the manager of an other game."), plainMessages(m1));
        assertTrue(plainMessages(host).isEmpty());
        assertEquals(m1.getUniqueId(), g1.getManager().getUniqueId());
    }

    /** A player of the same game, or of none, can still take it over. */
    @Test
    void managerHandoverToAPlayerOfTheSameGame() {
        PlayerMock m1 = player("M1");
        AbstractGame g1 = create(m1, "g1");
        PlayerMock p = player("P");
        run(p, "game join g1");
        plainMessages(m1);

        run(m1, "game manager P");

        assertTrue(plainMessages(m1).contains("[MiniGames] You tranfered the management of the game g1 to P."));
        assertEquals(p.getUniqueId(), g1.getManager().getUniqueId());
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
