package com.mcmiddleearth.minigames;

import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginEnableTest extends MiniGamesTest {

    @Test
    void enablesOnPaper262() {
        assertTrue(plugin.isEnabled());
    }

    @Test
    void createGolfIsDeactivated() {
        assertDeactivated("golf");
    }

    @Test
    void createPvpIsDeactivated() {
        assertDeactivated("pvp");
    }

    @Test
    void createCatchIsDeactivated() {
        assertDeactivated("catch");
    }

    @Test
    void createJumpIsInvalid() {
        PlayerMock op = player("Op");
        run(op, "game create jump j1");
        List<String> messages = plainMessages(op);
        assertFalse(messages.isEmpty());
        assertEquals("[MiniGames] You specified an invalid game type.", messages.get(messages.size() - 1));
    }

    @Test
    void noWorldGuardOnTheClasspath() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.sk89q.worldguard.WorldGuard"));
    }

    private void assertDeactivated(String type) {
        PlayerMock op = player("Op");
        run(op, "game create " + type + " g1");
        List<String> messages = plainMessages(op);
        assertFalse(messages.isEmpty());
        assertEquals("[MiniGames] " + type + " is currently deactivated.", messages.get(messages.size() - 1));
    }
}
