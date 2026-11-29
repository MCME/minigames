package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.core.Switch;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.Material;
import org.bukkit.entity.Snowball;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SwitchBehaviourTest extends MiniGamesTest {

    private AbstractGame create(PlayerMock manager, String type, String name) {
        run(manager, "game create " + type + " " + name);
        return plugin.games().byName(name).orElseThrow();
    }

    /** Opens the GUI as the manager and clicks the item named like the switch (or "Close"). */
    private InventoryClickEvent click(PlayerMock manager, AbstractGame game, String itemName) {
        game.openGUI_Switchables(manager);
        InventoryView view = manager.getOpenInventory();
        Inventory top = view.getTopInventory();
        for (int slot = 0; slot < top.getSize(); slot++) {
            ItemStack item = top.getItem(slot);
            if (item != null && item.hasItemMeta() && itemName.equals(item.getItemMeta().getDisplayName())) {
                InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot,
                        ClickType.LEFT, InventoryAction.PICKUP_ALL);
                server.getPluginManager().callEvent(event);
                return event;
            }
        }
        throw new AssertionError("no item named " + itemName);
    }

    @Test
    void creatingQuizLeavesRunningHideAndSeekFlightOff() {
        AbstractGame has = create(player("M1"), "hide", "g1");
        assertFalse(has.isFlightAllowed());

        create(player("M2"), "quiz", "q1");

        assertFalse(has.isFlightAllowed());
        assertFalse(has.isTeleportAllowed());
    }

    @Test
    void privateDoesNotCarryOverToNextGame() {
        PlayerMock m1 = player("M1");
        run(m1, "game create hide g1 private");
        AbstractGame g1 = plugin.games().byName("g1").orElseThrow();
        assertTrue(g1.isPrivat());

        AbstractGame g2 = create(player("M2"), "hide", "g2");

        assertFalse(g2.isPrivat());
        assertTrue(g1.isPrivat());
    }

    @Test
    void guiSpectateKeepsItsOwnValue() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        assertTrue(game.isSpectateAllowed());
        assertFalse(game.isTeleportAllowed());

        click(manager, game, "teleport");   // teleport on
        click(manager, game, "teleport");   // and off again
        click(manager, game, "flight");
        click(manager, game, "Close");

        assertTrue(game.isSpectateAllowed());
        assertFalse(game.isTeleportAllowed());
    }

    @Test
    void guiTeleportOnDoesNotTouchSpectate() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        game.setSpectateAllowed(false);

        click(manager, game, "teleport");

        assertTrue(game.isTeleportAllowed());
        assertFalse(game.isSpectateAllowed());
    }

    @Test
    void guiFlightOffGroundsFlyingPlayers() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        PlayerMock p = player("P");
        run(p, "game join g1");
        game.setFlightAllowed(true);
        p.setAllowFlight(true);
        p.setFlying(true);

        click(manager, game, "flight");   // on -> off

        assertFalse(game.isFlightAllowed());
        assertFalse(p.isFlying());
        assertFalse(p.getAllowFlight());
    }

    @Test
    void secondRaceTeamHasCollisionOff() {
        AbstractGame r1 = create(player("M1"), "race", "r1");
        AbstractGame r2 = create(player("M2"), "race", "r2");

        assertEquals(Team.OptionStatus.NEVER, teamOf(r1).getOption(Team.Option.COLLISION_RULE));
        assertEquals(Team.OptionStatus.NEVER, teamOf(r2).getOption(Team.Option.COLLISION_RULE));
    }

    @Test
    void collisionSetterChangesTheTeamWheneverTheGameValueChanges() {
        AbstractGame has = create(player("M1"), "hide", "g1");
        assertEquals(Team.OptionStatus.ALWAYS, teamOf(has).getOption(Team.Option.COLLISION_RULE));

        has.setCollision(false);
        assertEquals(Team.OptionStatus.NEVER, teamOf(has).getOption(Team.Option.COLLISION_RULE));

        has.setCollision(true);
        assertEquals(Team.OptionStatus.ALWAYS, teamOf(has).getOption(Team.Option.COLLISION_RULE));
    }

    private Team teamOf(AbstractGame game) {
        return game.getBoard().getScoreboard().getTeam("noCollision");
    }

    @Test
    void werewolfThrowableOffCancelsSnowballLaunch() {
        PlayerMock manager = player("M1");
        WerewolfGame game = (WerewolfGame) create(manager, "werewolf", "w1");
        game.switches().set(Switch.THROWABLE, false);
        assertFalse(game.getThrowable());

        Snowball snowball = (Snowball) manager.getWorld().spawnEntity(manager.getLocation(),
                org.bukkit.entity.EntityType.SNOWBALL);
        snowball.setShooter(manager);
        ProjectileLaunchEvent event = new ProjectileLaunchEvent(snowball);
        server.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled());
    }

    @Test
    void werewolfThrowableOnAllowsSnowballLaunch() {
        PlayerMock manager = player("M1");
        WerewolfGame game = (WerewolfGame) create(manager, "werewolf", "w1");
        assertTrue(game.getThrowable());

        Snowball snowball = (Snowball) manager.getWorld().spawnEntity(manager.getLocation(),
                org.bukkit.entity.EntityType.SNOWBALL);
        snowball.setShooter(manager);
        ProjectileLaunchEvent event = new ProjectileLaunchEvent(snowball);
        server.getPluginManager().callEvent(event);

        assertFalse(event.isCancelled());
    }

    @Test
    void switchablesInventoryRecognisedByHolder() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");

        // a chest that merely carries the same title is not the game's GUI
        Inventory foreign = org.bukkit.Bukkit.createInventory(null, 27, "Switchables");
        ItemStack book = new ItemStack(Material.BOOK);
        var meta = book.getItemMeta();
        meta.setDisplayName("flight");
        book.setItemMeta(meta);
        foreign.setItem(0, book);
        manager.openInventory(foreign);
        InventoryClickEvent foreignClick = new InventoryClickEvent(manager.getOpenInventory(),
                InventoryType.SlotType.CONTAINER, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(foreignClick);

        assertFalse(foreignClick.isCancelled());
        assertFalse(game.isFlightAllowed());

        // the real one is recognised even if the title string is a different object
        InventoryClickEvent own = click(manager, game, "flight");
        assertTrue(own.isCancelled());
        assertTrue(game.isFlightAllowed());
    }
}
