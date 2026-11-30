package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.core.Switch;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

    private PlayerInteractEvent rightClickWithSnowball(PlayerMock p) {
        ItemStack snow = new ItemStack(Material.SNOWBALL, 4);
        p.getInventory().setItemInMainHand(snow);
        PlayerInteractEvent event = new PlayerInteractEvent(p, Action.RIGHT_CLICK_AIR, snow, null, BlockFace.SELF);
        server.getPluginManager().callEvent(event);
        return event;
    }

    @Test
    void werewolfThrowableOffBlocksSnowball() {
        PlayerMock manager = player("M1");
        WerewolfGame game = (WerewolfGame) create(manager, "werewolf", "w1");
        game.switches().set(Switch.THROWABLE, false);
        assertFalse(game.getThrowable());
        plainMessages(manager);

        PlayerInteractEvent event = rightClickWithSnowball(manager);

        // a click on air has no block, so isCancelled() is always true; the item use is what the handler denies
        assertEquals(org.bukkit.event.Event.Result.DENY, event.useItemInHand());
        // R46 (b) with R36: the throw is blocked, the player's own snowballs stay; 2.6.3 deleted every one of them
        assertTrue(manager.getInventory().containsAtLeast(new ItemStack(Material.SNOWBALL), 4),
                "all four snowballs are kept");
        assertEquals("[MiniGames] You can´t do this right now.", plainMessages(manager).getLast());
    }

    /** R46 (b): eggs and firework rockets too, wherever in the inventory they are. */
    @Test
    void werewolfThrowableOffKeepsEggsAndRockets() {
        PlayerMock manager = player("M1");
        WerewolfGame game = (WerewolfGame) create(manager, "werewolf", "w1");
        game.switches().set(Switch.THROWABLE, false);
        for (Material type : java.util.List.of(Material.EGG, Material.FIREWORK_ROCKET)) {
            manager.getInventory().setItem(20, new ItemStack(type, 3));
            ItemStack held = new ItemStack(type, 2);
            manager.getInventory().setItemInMainHand(held);
            PlayerInteractEvent event = new PlayerInteractEvent(manager, Action.RIGHT_CLICK_AIR, held, null,
                    BlockFace.SELF);
            server.getPluginManager().callEvent(event);

            assertEquals(org.bukkit.event.Event.Result.DENY, event.useItemInHand(), type.name());
            assertTrue(manager.getInventory().containsAtLeast(new ItemStack(type), 5), type + ": all five are kept");
        }
    }

    @Test
    void werewolfThrowableOnAllowsSnowball() {
        PlayerMock manager = player("M1");
        WerewolfGame game = (WerewolfGame) create(manager, "werewolf", "w1");
        assertTrue(game.getThrowable());

        PlayerInteractEvent event = rightClickWithSnowball(manager);

        assertNotEquals(org.bukkit.event.Event.Result.DENY, event.useItemInHand());
        assertTrue(manager.getInventory().contains(Material.SNOWBALL));
    }

    @Test
    void guiShowsTheSwitchesInTheOrderOf263() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        game.openGUI_Switchables(manager);
        Inventory top = manager.getOpenInventory().getTopInventory();
        java.util.List<String> names = new java.util.ArrayList<>();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack item = top.getItem(slot);
            if (item != null) {
                names.add(item.getItemMeta().getDisplayName());
            }
        }
        assertEquals(java.util.List.of("flight", "collision", "privat", "teleport", "spectate", "glow", "warp"), names);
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

    private InventoryDragEvent dragDiamondsInto(PlayerMock manager) {
        InventoryDragEvent drag = new InventoryDragEvent(manager.getOpenInventory(), null,
                new ItemStack(Material.DIAMOND, 2), false,
                java.util.Map.of(9, new ItemStack(Material.DIAMOND), 10, new ItemStack(Material.DIAMOND)));
        server.getPluginManager().callEvent(drag);
        return drag;
    }

    /**
     * R35 (q): a drag puts nothing into the Switchables screen, so a manager's own item can't land in it and vanish
     * with it, as Werewolf's role screens refuse one. Also for a manager who left the player list: the screen is
     * recognised by its holder, whoever looks at it.
     */
    @Test
    void noDragIntoTheSwitchablesScreen() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        game.openGUI_Switchables(manager);
        assertTrue(dragDiamondsInto(manager).isCancelled(), "a playing manager");

        manager.closeInventory();
        run(manager, "game leave");
        assertFalse(game.isInGame(manager), "the manager still manages, but no longer plays");
        game.openGUI_Switchables(manager);
        assertTrue(dragDiamondsInto(manager).isCancelled(), "a manager who doesn't play");
    }

    /** R35 (q): every click while the screen is open is cancelled, an empty slot's included. */
    @Test
    void aClickOnAnEmptySlotPutsNothingIn() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        game.openGUI_Switchables(manager);
        manager.setItemOnCursor(new ItemStack(Material.DIAMOND));
        InventoryView view = manager.getOpenInventory();
        int empty = view.getTopInventory().getSize() - 1;
        assertTrue(view.getTopInventory().getItem(empty) == null, "the last slot is empty");

        InventoryClickEvent click = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, empty,
                ClickType.LEFT, InventoryAction.PLACE_ALL);
        server.getPluginManager().callEvent(click);

        assertTrue(click.isCancelled());
    }

    /** A manager who doesn't play uses the screen as a playing one does: it is the game's, not the player's. */
    @Test
    void aManagerWhoDoesNotPlayCanSwitch() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        run(manager, "game leave");
        assertFalse(game.isFlightAllowed());

        InventoryClickEvent own = click(manager, game, "flight");

        assertTrue(own.isCancelled());
        assertTrue(game.isFlightAllowed());
    }

    /**
     * M8 (m4): after {@code /game manager <other>}, the former manager's screen is still open but changes nothing:
     * no switch, no book, and its Close does nothing either. The new manager switches as before.
     */
    @Test
    void aFormerManagersScreenChangesNothing() {
        PlayerMock manager = player("M1");
        PlayerMock next = player("M2");
        AbstractGame game = create(manager, "hide", "g1");
        game.openGUI_Switchables(manager);
        InventoryView view = manager.getOpenInventory();
        run(manager, "game manager M2");
        assertEquals(next.getUniqueId(), game.getManager().getUniqueId());
        plainMessages(manager);

        InventoryClickEvent flight = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 0,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(flight);
        int closeSlot = view.getTopInventory().getSize() - 5;
        assertEquals(Material.SLIME_BALL, view.getTopInventory().getItem(closeSlot).getType());
        InventoryClickEvent close = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, closeSlot,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(close);

        assertTrue(flight.isCancelled() && close.isCancelled(), "nothing moves in or out of the screen");
        assertFalse(game.isFlightAllowed());
        assertEquals(Material.BOOK, view.getTopInventory().getItem(0).getType(), "the book is not turned");
        assertTrue(plainMessages(manager).isEmpty(), "no 'The game config was changed.'");
        assertTrue(AbstractGame.switchablesShownIn(manager.getOpenInventory()).isPresent(), "not closed either");

        assertTrue(click(next, game, "flight").isCancelled());
        assertTrue(game.isFlightAllowed(), "the new manager switches");
    }

    /**
     * M9 (m9): the books and the Close button carry plain Adventure names, the same component 2.6.3's
     * {@code setDisplayName(String)} made: no colour and no decoration set, so the client draws them alike.
     */
    @Test
    void switchablesNamesLookAsIn263() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        game.openGUI_Switchables(manager);
        Inventory top = manager.getOpenInventory().getTopInventory();
        java.util.List<String> keys = java.util.List.of("flight", "collision", "privat", "teleport", "spectate",
                "glow", "warp");
        for (int slot = 0; slot < keys.size(); slot++) {
            assertEquals(net.kyori.adventure.text.Component.text(keys.get(slot)),
                    top.getItem(slot).getItemMeta().displayName(), keys.get(slot));
            assertEquals(legacyNamed(keys.get(slot)), top.getItem(slot).getItemMeta().displayName());
        }
        ItemStack close = top.getItem(top.getSize() - 5);
        assertEquals(net.kyori.adventure.text.Component.text("Close"), close.getItemMeta().displayName());
        assertEquals(legacyNamed("Close"), close.getItemMeta().displayName());
    }

    /** The name component an item gets from 2.6.3's deprecated {@code setDisplayName(String)}. */
    @SuppressWarnings("deprecation")
    private static net.kyori.adventure.text.Component legacyNamed(String name) {
        ItemStack item = new ItemStack(Material.BOOK);
        var meta = item.getItemMeta();
        meta.setDisplayName(name);
        return meta.displayName();
    }

    /** A screen left open after its game ended stays inert: nothing moves, and no switch changes any more. */
    @Test
    void aScreenOfAnEndedGameDoesNothing() {
        PlayerMock manager = player("M1");
        AbstractGame game = create(manager, "hide", "g1");
        game.openGUI_Switchables(manager);
        InventoryView view = manager.getOpenInventory();
        game.end(null);

        InventoryClickEvent flight = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 0,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(flight);

        assertTrue(flight.isCancelled(), "the book stays in the screen");
        assertFalse(game.isFlightAllowed());
        assertTrue(dragDiamondsInto(manager).isCancelled());
    }
}
