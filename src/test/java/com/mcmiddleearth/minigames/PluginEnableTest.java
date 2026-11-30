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

    /** Task 21: Bukkit shows a command's usage when its executor fails; 2.6.3's said "TBA". */
    @Test
    void gameCommandHasRealUsageText() {
        String usage = plugin.getCommand("game").getUsage();
        assertFalse(usage.contains("TBA"), usage);
        assertTrue(usage.startsWith("/<command> <subcommand>"), usage);
        assertTrue(usage.contains("/<command> help <subcommand>"), usage);
        assertTrue(usage.contains("/<command> create <quiz|race|hide|geo|manhunt|werewolf> <name>"), usage);
        assertTrue(plugin.getCommand("gc").getUsage().startsWith("/gc <message>"));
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

    /**
     * R50: MiniGames loads after the plugins it can use, so it is disabled before them. At a server stop it puts the
     * players back before MysqlInventoryBridge saves their inventories, and while Dynmap still runs.
     */
    @Test
    void softdependNamesTheOptionalPluginsAndTheLoadOrder() throws Exception {
        try (var yml = PluginEnableTest.class.getResourceAsStream("/plugin.yml")) {
            var description = new org.bukkit.plugin.PluginDescriptionFile(yml);
            assertEquals(List.of("Guidebook", "DiscordSRV", "MCME-Connect", "MCME-Warps-Paper", "Multiverse-Core",
                    "MysqlInventoryBridge", "dynmap"), description.getSoftDepend());
            assertEquals(List.of("PluginUtils"), description.getDepend());
        }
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
