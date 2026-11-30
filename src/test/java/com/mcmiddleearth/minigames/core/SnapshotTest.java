package com.mcmiddleearth.minigames.core;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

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

    /**
     * What a game does to a player: other mode, no flight, an extra effect, no glow, and armour: it takes the
     * player's own pieces, recording each with the snapshot as a game does (R51), and puts its own marked pieces on
     * two of the slots.
     */
    private void scramble(PlayerMock p) {
        scramble(p, (slot, item) -> plugin.snapshots().tookArmour(p.getUniqueId(), slot, item));
    }

    /** As {@link #scramble(PlayerMock)}, recording the armour taken with {@code took}. */
    private static void scramble(PlayerMock p, BiConsumer<EquipmentSlot, ItemStack> took) {
        p.setGameMode(GameMode.ADVENTURE);
        p.setFlying(false);
        p.setAllowFlight(false);
        PlayerInventory inventory = p.getInventory();
        took.accept(EquipmentSlot.HEAD, inventory.getHelmet());
        inventory.setHelmet(HandedOutItems.mark(new ItemStack(Material.SKELETON_SKULL)));
        took.accept(EquipmentSlot.CHEST, inventory.getChestplate());
        inventory.setChestplate(null);
        took.accept(EquipmentSlot.LEGS, inventory.getLeggings());
        inventory.setLeggings(HandedOutItems.mark(new ItemStack(Material.LEATHER_LEGGINGS)));
        took.accept(EquipmentSlot.FEET, inventory.getBoots());
        inventory.setBoots(null);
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

    private static String plain(Component component) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(component);
    }

    /**
     * R39 and R44: the restore leaves the names alone. A nickname or rank prefix another plugin sets during a game
     * stays. No game changes names in 3.0, so the snapshot doesn't record them at all.
     */
    @Test
    void endLeavesDisplayNameAndTabListNameAlone() {
        AbstractGame game = create(player("M1"), "hide", "g1");
        PlayerMock p = player("P1");
        p.displayName(Component.text("Nick"));
        p.playerListName(Component.text("ListNick"));

        game.addPlayer(p);
        p.displayName(Component.text("set by another plugin"));
        p.playerListName(Component.text("a new prefix"));
        game.end(null);

        assertEquals("set by another plugin", plain(p.displayName()));
        assertEquals("a new prefix", plain(p.playerListName()));
    }

    @Test
    void aNicknameSetDuringAQuizSurvivesTheEnd() {
        PlayerMock m = player("M1");
        AbstractGame game = create(m, "quiz", "q1");
        PlayerMock p = player("P1");
        p.displayName(Component.text("Nick"));
        game.addPlayer(p);

        p.displayName(Component.text("Lord Nick"));
        p.playerListName(Component.text("[Lord] Nick"));
        run(m, "game end");

        assertTrue(game.hasEnded());
        assertEquals("Lord Nick", plain(p.displayName()));
        assertEquals("[Lord] Nick", plain(p.playerListName()));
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

    /**
     * R35 (f, g), M5: work a game owes with the snapshot runs at the rejoin, before the restore, once, in the order
     * it was owed. A failing item is logged and skipped: the items after it still run, the player is restored, and
     * the join goes on, so the "game going on" notice still comes. The earlier code stopped at the failing item and
     * threw into the join.
     */
    @Test
    void workOwedWithTheSnapshotRunsOnceBeforeTheRestoreAndNeverBlocksIt() {
        AbstractGame game = create(player("M1"), "hide", "g1");
        create(player("M2"), "hide", "g2");   // still running when P1 comes back
        PlayerMock p = player("P1");
        dress(p);
        game.addPlayer(p);
        scramble(p);
        p.disconnect();
        game.end(null);
        List<String> done = new java.util.ArrayList<>();
        plugin.snapshots().oweBeforeRestore(p.getUniqueId(), back -> {
            throw new IllegalStateException("a game's work failed");
        });
        plugin.snapshots().oweBeforeRestore(p.getUniqueId(), back -> done.add("before: " + back.getGameMode()));

        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            server.addPlayer(p);

            List<java.util.logging.LogRecord> warnings = log.at(java.util.logging.Level.WARNING);
            assertEquals(1, warnings.size(), log.messagesAtLeast(java.util.logging.Level.INFO).toString());
            assertTrue(warnings.get(0).getMessage().contains("P1"), warnings.get(0).getMessage());
            assertTrue(warnings.get(0).getThrown() instanceof IllegalStateException);
        }

        assertEquals(List.of("before: ADVENTURE"), done, "the item after the failing one still ran, before the restore");
        assertDressed(p);
        assertTrue(plainMessages(p).stream().anyMatch(m -> m.contains("There is a game going on.")),
                "the rest of the join still ran");
        server.getPluginManager().callEvent(new PlayerJoinEvent(p, Component.empty()));
        assertEquals(1, done.size(), "once");
    }

    /** M5: work owed while no snapshot is held is dropped, and the drop is logged. */
    @Test
    void workOwedWithoutASnapshotIsDroppedWithAWarning() {
        PlayerMock p = player("P1");
        List<String> done = new java.util.ArrayList<>();

        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            plugin.snapshots().oweBeforeRestore(p.getUniqueId(), back -> done.add("ran"));

            List<String> warnings = log.messagesAtLeast(java.util.logging.Level.WARNING);
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).contains(p.getUniqueId().toString()), warnings.get(0));
        }
        plugin.snapshots().take(p, Set.of());
        plugin.snapshots().restoreOrOwe(p.getUniqueId());
        assertTrue(done.isEmpty(), "dropped for good: a later snapshot doesn't run it");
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
        plugin.snapshots().tookArmour(b.getUniqueId(), EquipmentSlot.HEAD, b.getInventory().getHelmet());
        b.getInventory().setHelmet(HandedOutItems.mark(new ItemStack(Material.SKELETON_SKULL)));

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
        int before = nextTaskId();
        plugin.endAllGamesForShutdown();
        assertEquals(before + 1, nextTaskId(), "nothing is scheduled");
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

    // R36: a restore never destroys a player's item

    private static ItemStack named(Material type, String name) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name));
        item.setItemMeta(meta);
        return item;
    }

    private static int count(PlayerMock p, Material type) {
        int n = 0;
        for (ItemStack item : p.getInventory().getContents()) {
            if (item != null && item.getType() == type) {
                n += item.getAmount();
            }
        }
        return n;
    }

    /** The game takes the helmet off the player, as Race takes the elytra, and records it with the snapshot. */
    private void takeHelmet(PlayerMock p) {
        plugin.snapshots().tookArmour(p.getUniqueId(), EquipmentSlot.HEAD, p.getInventory().getHelmet());
        p.getInventory().setHelmet(null);
    }

    @Test
    void restoreNeverDestroysAWornItem() {
        PlayerMock p = player("P1");
        p.getInventory().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
        p.getInventory().setItem(5, new ItemStack(Material.APPLE, 3));
        plugin.snapshots().take(p, Set.of(5));
        takeHelmet(p);
        ItemStack cap = named(Material.GOLDEN_HELMET, "Cap");
        p.getInventory().setHelmet(cap);
        p.getInventory().setItem(5, new ItemStack(Material.BREAD, 2));

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        assertEquals(Material.DIAMOND_HELMET, p.getInventory().getHelmet().getType());
        assertEquals(new ItemStack(Material.APPLE, 3), p.getInventory().getItem(5));
        assertEquals(1, count(p, Material.GOLDEN_HELMET), "the helmet worn at the end moved into the inventory");
        assertTrue(p.getInventory().containsAtLeast(cap, 1));
        assertEquals(2, count(p, Material.BREAD), "the bread in the game's slot moved too");
        assertEquals(1, count(p, Material.DIAMOND_HELMET));
    }

    /** A piece the game took that the player wears again at the end (given back to them) stays, and isn't doubled. */
    @Test
    void identicalWornItemIsNotDuplicated() {
        PlayerMock p = player("P1");
        p.getInventory().setHelmet(named(Material.DIAMOND_HELMET, "Crown"));
        p.getInventory().setLeggings(new ItemStack(Material.IRON_LEGGINGS));
        p.getInventory().setItem(5, new ItemStack(Material.APPLE, 3));
        plugin.snapshots().take(p, Set.of(5));
        takeHelmet(p);
        p.getInventory().setHelmet(named(Material.DIAMOND_HELMET, "Crown"));

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        assertEquals(1, count(p, Material.DIAMOND_HELMET));
        assertEquals(1, count(p, Material.IRON_LEGGINGS));
        assertEquals(3, count(p, Material.APPLE));
        assertEquals(named(Material.DIAMOND_HELMET, "Crown"), p.getInventory().getHelmet());
    }

    @Test
    void wornDownArmourIsNeitherDuplicatedNorRepaired() {
        PlayerMock p = player("P1");
        p.getInventory().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
        plugin.snapshots().take(p, Set.of());
        ItemStack worn = p.getInventory().getHelmet();
        takeHelmet(p);
        Damageable damage = (Damageable) worn.getItemMeta();
        damage.setDamage(40);
        worn.setItemMeta(damage);
        p.getInventory().setHelmet(worn);

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        assertEquals(1, count(p, Material.DIAMOND_HELMET), "a helmet that took damage is the same helmet");
        assertEquals(40, ((Damageable) p.getInventory().getHelmet().getItemMeta()).getDamage(),
                "the wear stays: the snapshot's copy does not repair it");
    }

    @Test
    void displacedItemDropsAtFeetWhenInventoryFull() {
        PlayerMock p = player("P1");
        for (int slot = 0; slot < 36; slot++) {
            p.getInventory().setItem(slot, new ItemStack(Material.STONE, 64));
        }
        p.getInventory().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
        plugin.snapshots().take(p, Set.of());
        takeHelmet(p);
        ItemStack cap = named(Material.GOLDEN_HELMET, "Cap");
        p.getInventory().setHelmet(cap);

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        assertEquals(Material.DIAMOND_HELMET, p.getInventory().getHelmet().getType());
        assertEquals(36 * 64, count(p, Material.STONE));
        List<ItemStack> dropped = p.getWorld().getEntities().stream()
                .filter(e -> e instanceof Item).map(e -> ((Item) e).getItemStack()).toList();
        assertEquals(List.of(cap), dropped);
        Item item = (Item) p.getWorld().getEntities().stream().filter(e -> e instanceof Item).findFirst().orElseThrow();
        assertTrue(item.getLocation().distance(p.getLocation()) < 1, "dropped at the player's feet");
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

    /** A player whose compass can't be set, as Paper may refuse a target in a world that is going away. */
    private static final class StuckCompass extends PlayerMock {
        boolean stuck = false;

        StuckCompass(org.mockbukkit.mockbukkit.ServerMock server, String name) {
            super(server, name, java.util.UUID.randomUUID());
        }

        @Override
        public void setCompassTarget(org.bukkit.Location location) {
            if (stuck) {
                throw new IllegalArgumentException("World unloaded");
            }
            super.setCompassTarget(location);
        }
    }

    /**
     * R35 (e): a race points the compass into its own world; when that world is no longer loaded at the restore (a
     * Multiverse unload), the compass points at the spawn of the world the player is in, its default, and the rest is
     * restored all the same.
     */
    @Test
    void aCompassTargetInAWorldNoLongerLoadedPointsAtTheSpawn() {
        PlayerMock p = player("P1");
        org.mockbukkit.mockbukkit.world.WorldMock race = server.addSimpleWorld("raceworld");
        p.setCompassTarget(new org.bukkit.Location(race, 100, 64, 100));
        dress(p);
        PlayerSnapshot snapshot = PlayerSnapshot.take(p, Set.of());
        scramble(p, snapshot::took);
        p.setCompassTarget(p.getWorld().getSpawnLocation().add(5, 0, 5));
        server.removeWorld(race);

        snapshot.restore(p);

        assertDressed(p);
        assertEquals(p.getWorld().getSpawnLocation(), p.getCompassTarget());
    }

    /**
     * R35 (e): the compass is set last, so a restore that fails there has already put back everything else. 2.6.3
     * had no restore; the 3.0 one set the compass before the game mode and the flight.
     */
    @Test
    void aCompassThatCannotBeSetLeavesNothingElseHalfRestored() {
        StuckCompass p = new StuckCompass(server, "P1");
        server.addPlayer(p);
        p.setLocation(server.getWorld("world").getSpawnLocation());
        dress(p);
        PlayerSnapshot snapshot = PlayerSnapshot.take(p, Set.of());
        scramble(p, snapshot::took);
        p.stuck = true;

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> snapshot.restore(p));

        assertDressed(p);
    }

    // R51: a restore puts back only the armour the game took

    /**
     * R51 (m8): Quiz, Hide and Seek and GeoGuessr take no armour, so their restore puts none back. A player who moves
     * the armour they joined in into a chest during the game doesn't get a second set at the end. The earlier
     * snapshot put the armour from join time back, once more each game.
     */
    @Test
    void aGameThatTakesNoArmourPutsNoneBack() {
        for (String type : List.of("quiz", "hide", "geo")) {
            AbstractGame game = create(player("M" + type), type, "g" + type);
            PlayerMock p = player("P" + type);
            dress(p);
            game.addPlayer(p);
            PlayerInventory inventory = p.getInventory();
            inventory.setArmorContents(new ItemStack[4]);   // into a chest
            inventory.setLeggings(new ItemStack(Material.CHAINMAIL_LEGGINGS));   // and other leggings on

            game.end(null);

            for (Material own : List.of(Material.DIAMOND_HELMET, Material.ELYTRA, Material.IRON_LEGGINGS,
                    Material.GOLDEN_BOOTS)) {
                assertEquals(0, count(p, own), type + ": no second " + own);
            }
            assertEquals(Material.CHAINMAIL_LEGGINGS, inventory.getLeggings().getType(), type + ": left as worn");
            assertEquals(GameMode.CREATIVE, p.getGameMode(), type + ": the rest is put back");
        }
    }

    /** R51: a piece the game took comes back once, as it was when taken, not as the player joined. */
    @Test
    void armourComesBackAsTakenNotAsAtJoin() {
        PlayerMock p = player("P1");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        plugin.snapshots().take(p, Set.of());
        p.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));   // the Lid went into a chest
        takeHelmet(p);
        plugin.snapshots().tookArmour(p.getUniqueId(), EquipmentSlot.HEAD, named(Material.LEATHER_HELMET, "Later"));

        plugin.snapshots().restoreOrOwe(p.getUniqueId());

        assertEquals(named(Material.GOLDEN_HELMET, "Cap"), p.getInventory().getHelmet(), "the first piece taken");
        assertEquals(1, count(p, Material.GOLDEN_HELMET));
        assertEquals(0, count(p, Material.IRON_HELMET), "the Lid stays in the chest");
        assertEquals(0, count(p, Material.LEATHER_HELMET));
    }
}
