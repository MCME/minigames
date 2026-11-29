package com.mcmiddleearth.minigames.core;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fix 1.16: a player's state before a game comes back after it. */
class SnapshotTest extends MiniGamesTest {

    /** A quiz game that declares hotbar slots 5 and 6, as a game task will for the slots its game fills. */
    private static final class SlotQuiz extends QuizGame {
        SlotQuiz(PlayerMock manager, String name) {
            super(manager, name);
        }

        @Override
        protected Set<Integer> slotsUsed() {
            return Set.of(5, 6);
        }
    }

    private AbstractGame create(PlayerMock manager, String type, String name) {
        run(manager, "game create " + type + " " + name);
        return plugin.games().byName(name).orElseThrow();
    }

    /** Gives the player a distinctive state that a game could change. */
    private void dress(PlayerMock p) {
        p.setGameMode(GameMode.CREATIVE);
        p.setAllowFlight(true);
        p.setFlying(true);
        p.getInventory().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
        p.getInventory().setChestplate(new ItemStack(Material.ELYTRA));
        p.getInventory().setLeggings(new ItemStack(Material.IRON_LEGGINGS));
        p.getInventory().setBoots(new ItemStack(Material.GOLDEN_BOOTS));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 1200, 1));
        p.setGlowing(true);
    }

    /** What a game does to a player: other mode, no flight, other armour, extra effect, no glow. */
    private void scramble(PlayerMock p) {
        p.setGameMode(GameMode.ADVENTURE);
        p.setFlying(false);
        p.setAllowFlight(false);
        p.getInventory().setHelmet(new ItemStack(Material.SKELETON_SKULL));
        p.getInventory().setChestplate(null);
        p.getInventory().setLeggings(new ItemStack(Material.LEATHER_LEGGINGS));
        p.getInventory().setBoots(null);
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 600, 0));
        p.setGlowing(false);
    }

    private void assertDressed(PlayerMock p) {
        assertEquals(GameMode.CREATIVE, p.getGameMode());
        assertTrue(p.getAllowFlight());
        assertTrue(p.isFlying());
        assertEquals(Material.DIAMOND_HELMET, p.getInventory().getHelmet().getType());
        assertEquals(Material.ELYTRA, p.getInventory().getChestplate().getType());
        assertEquals(Material.IRON_LEGGINGS, p.getInventory().getLeggings().getType());
        assertEquals(Material.GOLDEN_BOOTS, p.getInventory().getBoots().getType());
        assertNotNull(p.getPotionEffect(PotionEffectType.SPEED));
        assertEquals(1, p.getPotionEffect(PotionEffectType.SPEED).getAmplifier());
        assertNull(p.getPotionEffect(PotionEffectType.BLINDNESS));
        assertEquals(1, p.getActivePotionEffects().size());
        assertTrue(p.isGlowing());
    }

    @Test
    void endRestoresGameModeFlightArmourEffectsAndGlow() {
        AbstractGame game = create(player("M1"), "hide", "g1");
        PlayerMock p = player("P1");
        dress(p);

        game.addPlayer(p);
        scramble(p);
        game.end(null);

        assertDressed(p);
    }

    @Test
    void leaveRestoresUsedHotbarSlots() {
        PlayerMock m = player("M1");
        SlotQuiz game = new SlotQuiz(m, "q1");
        plugin.games().add(game);
        PlayerMock p = player("P1");
        p.getInventory().setItem(5, new ItemStack(Material.APPLE, 3));
        p.getInventory().setItem(7, new ItemStack(Material.BREAD, 2));

        game.addPlayer(p);
        p.getInventory().setItem(5, new ItemStack(Material.WRITTEN_BOOK));
        p.getInventory().setItem(6, new ItemStack(Material.BOOK));
        p.getInventory().setItem(7, new ItemStack(Material.STONE));
        game.removePlayer(p);

        assertEquals(Material.APPLE, p.getInventory().getItem(5).getType());
        assertEquals(3, p.getInventory().getItem(5).getAmount());
        assertNull(p.getInventory().getItem(6), "an empty slot is empty again");
        assertEquals(Material.STONE, p.getInventory().getItem(7).getType(),
                "a slot the game did not declare is left alone");
        game.end(null);
    }

    @Test
    void itemsAreClonedOnTakeAndOnRestore() {
        PlayerMock p = player("P1");
        ItemStack apple = new ItemStack(Material.APPLE, 3);
        p.getInventory().setItem(5, apple);
        plugin.snapshots().take(p, Set.of(5));
        apple.setAmount(9);
        p.getInventory().setItem(5, null);

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        ItemStack back = p.getInventory().getItem(5);
        assertEquals(3, back.getAmount(), "the snapshot kept its own copy");
        assertNotSame(apple, back);
    }

    @Test
    void offlineAtEndRestoredOnNextJoin() {
        AbstractGame game = create(player("M1"), "hide", "g1");
        PlayerMock p = player("P1");
        dress(p);
        game.addPlayer(p);
        scramble(p);

        p.disconnect();
        game.end(null);
        assertEquals(GameMode.ADVENTURE, p.getGameMode(), "nobody to restore while the player is away");

        server.addPlayer(p);

        assertDressed(p);
    }

    @Test
    void ownedSnapshotRestoredOnceOnRejoin() {
        AbstractGame game = create(player("M1"), "hide", "g1");
        PlayerMock a = player("A");
        PlayerMock b = player("B");
        dress(a);
        b.setGameMode(GameMode.SURVIVAL);
        b.getInventory().setHelmet(new ItemStack(Material.GOLDEN_HELMET));
        game.addPlayer(a);
        game.addPlayer(b);
        scramble(a);
        b.getInventory().setHelmet(new ItemStack(Material.SKELETON_SKULL));

        a.disconnect();
        game.end(null);
        assertEquals(Material.GOLDEN_HELMET, b.getInventory().getHelmet().getType(), "B was online and is restored");

        server.addPlayer(a);
        assertDressed(a);
        assertEquals(Material.GOLDEN_HELMET, b.getInventory().getHelmet().getType(),
                "never another player's state");

        // a second join changes nothing
        a.setGameMode(GameMode.SURVIVAL);
        a.getInventory().setHelmet(new ItemStack(Material.STONE));
        server.getPluginManager().callEvent(new PlayerJoinEvent(a, Component.empty()));
        assertEquals(GameMode.SURVIVAL, a.getGameMode());
        assertEquals(Material.STONE, a.getInventory().getHelmet().getType());
    }

    @Test
    void serverStopRestoresOnlinePlayers() {
        AbstractGame game = create(player("M1"), "hide", "g1");
        PlayerMock p = player("P1");
        dress(p);
        game.addPlayer(p);
        scramble(p);

        plugin.endAllGamesForShutdown();
        assertDressed(p);

        // a snapshot no game holds any more is also put back when the server stops
        PlayerMock q = player("Q1");
        dress(q);
        plugin.snapshots().take(q, Set.of());
        scramble(q);
        plugin.endAllGamesForShutdown();
        assertDressed(q);
    }

    @Test
    void serverStopSchedulesNothingForSnapshots() {
        PlayerMock q = player("Q1");
        plugin.snapshots().take(q, Set.of());
        long before = server.getScheduler().getPendingTasks().stream().filter(t -> t.getOwner() == plugin).count();
        plugin.endAllGamesForShutdown();
        long after = server.getScheduler().getPendingTasks().stream().filter(t -> t.getOwner() == plugin).count();
        assertTrue(after <= before);
    }

    @Test
    void spectatorModePlayerGetsSpectatorBack() {
        AbstractGame game = create(player("M1"), "quiz", "q1");
        game.setGm3Allowed(false);
        PlayerMock p = player("P1");
        p.setGameMode(GameMode.SPECTATOR);

        game.addPlayer(p);
        assertEquals(GameMode.SURVIVAL, p.getGameMode(), "2.6.3 switches a spectator to survival");
        game.removePlayer(p);

        assertEquals(GameMode.SPECTATOR, p.getGameMode());
    }

    @Test
    void snapshotTakenOncePerGame() {
        AbstractGame game = create(player("M1"), "quiz", "q1");
        PlayerMock p = player("P1");
        dress(p);

        game.addPlayer(p);
        scramble(p);
        game.removePlayer(p);
        assertDressed(p);

        // after leaving, a new join takes a fresh snapshot of the new state
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().setHelmet(new ItemStack(Material.IRON_HELMET));
        game.addPlayer(p);
        scramble(p);
        game.removePlayer(p);
        assertEquals(GameMode.SURVIVAL, p.getGameMode());
        assertEquals(Material.IRON_HELMET, p.getInventory().getHelmet().getType());
    }

    @Test
    void secondTakeInTheSameGameKeepsTheFirstSnapshot() {
        PlayerMock p = player("P1");
        dress(p);
        plugin.snapshots().take(p, Set.of());
        scramble(p);
        plugin.snapshots().take(p, Set.of());

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        assertDressed(p);
    }

    @Test
    void markedItemsRemovedOnRestore() {
        PlayerMock p = player("P1");
        p.getInventory().setItem(0, new ItemStack(Material.APPLE));
        plugin.snapshots().take(p, Set.of());

        p.getInventory().addItem(HandedOutItems.mark(new ItemStack(Material.COMPASS)));
        p.getInventory().setHelmet(HandedOutItems.mark(new ItemStack(Material.SKELETON_SKULL)));
        p.getInventory().setItemInOffHand(HandedOutItems.mark(new ItemStack(Material.CARROT)));
        p.getInventory().addItem(new ItemStack(Material.DIAMOND));
        assertTrue(HandedOutItems.isMarked(p.getInventory().getItem(1)));

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        for (ItemStack item : p.getInventory().getContents()) {
            assertTrue(item == null || !HandedOutItems.isMarked(item), "no marked item is left: " + item);
        }
        assertNull(p.getInventory().getHelmet());
        assertEquals(Material.APPLE, p.getInventory().getItem(0).getType());
        assertTrue(p.getInventory().contains(Material.DIAMOND), "an item the player picked up stays");
        assertFalse(p.getInventory().contains(Material.COMPASS));
    }

    @Test
    void leaveRestoresEvenInAGameThatForcesTheGameMode() {
        AbstractGame game = create(player("M1"), "hide", "g1");
        PlayerMock p = player("P1");
        p.setGameMode(GameMode.CREATIVE);
        game.addPlayer(p);
        assertEquals(GameMode.ADVENTURE, p.getGameMode());
        game.removePlayer(p);
        assertEquals(GameMode.CREATIVE, p.getGameMode(), "the game's listener no longer sees the player");
    }
}
