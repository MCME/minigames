package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fix 2.6: /gc goes to the sender's own game, spectators and manager included. */
class GameChatTest extends MiniGamesTest {

    private PlayerMock createGame(String name, String manager) {
        PlayerMock mgr = player(manager);
        run(mgr, "game create hide " + name);
        return mgr;
    }

    @Test
    void gcReachesOwnGamesPlayersSpectatorsAndManager() {
        PlayerMock manager = createGame("g1", "Mgr1");
        PlayerMock player = player("Player1");
        PlayerMock second = player("Player2");
        PlayerMock spectator = player("Spec1");
        run(player, "game join g1");
        run(second, "game join g1");
        run(spectator, "game spectate g1");
        // the manager leaves the player list but still manages the game
        run(manager, "game leave");
        plainMessages(manager);
        plainMessages(player);
        plainMessages(second);
        plainMessages(spectator);

        run(player, "gc hello");

        assertEquals(List.of("<Participant Player1> hello "), plainMessages(second));
        assertEquals(List.of("<Participant Player1> hello "), plainMessages(spectator));
        assertEquals(List.of("<Participant Player1> hello "), plainMessages(manager));
        assertEquals(List.of("<Participant Player1> hello "), plainMessages(player));
    }

    @Test
    void gcFromASpectatorReachesTheGame() {
        PlayerMock manager = createGame("g1", "Mgr1");
        PlayerMock spectator = player("Spec1");
        run(spectator, "game spectate g1");
        plainMessages(manager);

        run(spectator, "gc hi");

        assertEquals(List.of("<Spectator Spec1> hi "), plainMessages(manager));
    }

    @Test
    void gcSkipsTheOtherGame() {
        PlayerMock manager1 = createGame("g1", "Mgr1");
        PlayerMock manager2 = createGame("g2", "Mgr2");
        PlayerMock other = player("Other1");
        run(other, "game join g2");
        plainMessages(manager1);
        plainMessages(manager2);
        plainMessages(other);

        run(manager1, "gc only for g1");

        assertEquals(List.of("<Manager Mgr1> only for g1 "), plainMessages(manager1));
        assertTrue(plainMessages(manager2).isEmpty());
        assertTrue(plainMessages(other).isEmpty());
    }

    @Test
    void gcOutsideAGameSaysNotInGame() {
        createGame("g1", "Mgr1");
        PlayerMock outsider = player("Outsider1");
        plainMessages(outsider);

        run(outsider, "gc hello?");

        assertEquals(List.of("[MiniGames] You are not in a game."), plainMessages(outsider));
    }

    @Test
    void gcFromConsoleReachesEveryGame() {
        PlayerMock manager1 = createGame("g1", "Mgr1");
        PlayerMock manager2 = createGame("g2", "Mgr2");
        PlayerMock outsider = player("Outsider1");
        plainMessages(manager1);
        plainMessages(manager2);
        plainMessages(outsider);

        run(server.getConsoleSender(), "gc maintenance");

        assertEquals(List.of("<Server> maintenance "), plainMessages(manager1));
        assertEquals(List.of("<Server> maintenance "), plainMessages(manager2));
        assertTrue(plainMessages(outsider).isEmpty());
    }

    @Test
    void gcSkipsGameChatOff() {
        PlayerMock manager = createGame("g1", "Mgr1");
        PlayerMock muted = player("Muted1");
        PlayerMock heard = player("Heard1");
        run(muted, "game join g1");
        run(heard, "game join g1");
        run(muted, "gc !off");
        plainMessages(manager);
        plainMessages(muted);
        plainMessages(heard);

        run(manager, "gc hello");

        assertEquals(List.of("<Manager Mgr1> hello "), plainMessages(heard));
        assertTrue(plainMessages(muted).isEmpty());
    }

    /** Task 21: one {@code /gc !on} turns game chat on again. 2.6.3's list held a player once per {@code !off}. */
    @Test
    void oneGcOnUndoesTwoGcOff() {
        PlayerMock manager = createGame("g1", "Mgr1");
        PlayerMock player = player("Player1");
        run(player, "game join g1");
        run(player, "gc !off");
        run(player, "gc !off");
        run(player, "gc !on");
        plainMessages(player);

        run(manager, "gc hello");

        assertEquals(List.of("<Manager Mgr1> hello "), plainMessages(player));
    }

    /**
     * Task 21 (spec §8): game chat off is the plugin instance's state. 2.6.3's static list outlived the instance, so
     * after a reload, and from one test to the next here, the player stayed muted.
     */
    @Test
    void gameChatOffEndsWithThePluginInstance() {
        PlayerMock player = player("Player1");
        run(player, "gc !off");
        UUID id = player.getUniqueId();

        restartOnANewServer();

        assertTrue(PluginData.getGameChat(server.getOfflinePlayer(id)));
    }
}
