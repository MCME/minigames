package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.core.HandedOutItems;
import com.mcmiddleearth.minigames.scoreboard.ManhuntGameScoreboard;
import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manhunt (games.md §3.5). {@code /game hunt} starts a round: the hunters are caged near the warp for the hiding time
 * while the others hide inside the radius in white leather, fast and with Jump Boost, then the hunters have the
 * seeking time to come within one block of each hider or right-click them. A hunter's fire charge launches them,
 * with a cooldown.
 * <p>
 * Hunters and hiders are kept by UUID (fix 1.14), so the rules apply to the player who rejoined. What the game changes
 * on a player is put back by their snapshot (fix 1.16) when they leave the game, when it ends, and when the server
 * stops: the game mode, flight, glow and the effects. Every item the game hands out is marked (R22): the leather
 * armour, the skull of a found hider, the carrot and the fire charge, so the snapshot takes them back wherever they
 * are. What the leather replaces on a hider, and what the fire charge replaces in a hunter's slot 2, is held by the
 * game and put back when the player leaves the game or quits the server, so nothing is destroyed (R36). Slot 2 is
 * not declared in {@link #slotsUsed()}: the game writes it only for hunters. As in 2.6.3, the leather, the skull and
 * the effects stay from the round's end until the player leaves. The game leaves names alone, where 2.6.3 reset them
 * to the plain name at the round's end (R44). Titles go out as Adventure titles with TitleUtil's times.
 *
 * @author Jubo
 */
public class ManhuntGame extends AbstractGame implements Listener {

    /** TitleUtil's times, which 2.6.3's titles used. */
    private static final Title.Times TITLE_TIMES = Title.Times.times(Ticks.duration(20), Ticks.duration(80),
                                                                     Ticks.duration(20));

    /** The hotbar slot the hunters' fire charge goes into. */
    private static final int JUMP_SLOT = 2;
    /** How many hunters are picked at random when none were chosen. */
    private static final int RANDOM_HUNTERS = 3;

    private final int seekerCageRadius = 5;
    private final int defaultRadius = 10;
    private final int defaultHideTimeSeconds = 60;
    private final int defaultSeekTimeSeconds = 300;
    private final int revealDistance = 1;
    private final int jumpCooldown = 15;

    private int seekTime = defaultSeekTimeSeconds;
    private int hideTime = defaultHideTimeSeconds;
    private int radius;

    private boolean seeking = false;
    private boolean hiding = false;

    /** Never set, as in 2.6.3, so {@code /game hunt} never refuses a second start. */
    private boolean started = false;

    private final Material jumpItem = Material.FIRE_CHARGE;

    /** The hunters of this or the next round, in the order they were chosen. */
    private final Set<UUID> hunters = new LinkedHashSet<>();
    /** The players who have not been found, in the order they hid. */
    private final Set<UUID> hidden = new LinkedHashSet<>();

    /** Whose jump is ready: a hunter's is, until they use it. */
    private final Map<UUID,Boolean> jumpReady = new HashMap<>();
    private final Map<UUID,BukkitTask> jumpCooldowns = new HashMap<>();

    /** What a hider wore when the leather went on, boots to helmet, null where they wore nothing of their own. */
    private final Map<UUID,ItemStack[]> takenArmour = new HashMap<>();
    /** What a hunter had in slot 2 when the fire charge went there. */
    private final Map<UUID,ItemStack> takenSlot = new HashMap<>();

    private BukkitTask seekTask, stopTask;

    private final BossBar bar;

    /** What the game does to the Dynmap map; a test replaces it to see the calls (Dynmap is absent in tests). */
    private MapVisibility map = MiniGamesPlugin.getPluginInstance().mapVisibility();

    void setMapVisibility(MapVisibility map) {
        this.map = map;
    }

    public ManhuntGame(Player manager, String name){
        super(manager,name,GameType.MANHUNT,new ManhuntGameScoreboard());

        lifecycle().listen(this);

        setTeleportAllowed(false);
        setFlightAllowed(false);
        setGm2Forced(true);
        setCollision(true);
        setGlow(false);

        BossBar bar = getBossBar();
        bar.setTitle(barTitle("", NamedTextColor.GREEN));
        bar.setProgress(1.0);
        bar.setVisible(true);
        this.bar = bar;
    }

    /** The bar's title: "Manhunt" with the phase after it. Bukkit's bar takes a § string (R31). */
    private static String barTitle(String phase, NamedTextColor color) {
        return LegacyText.toSection(Component.text("Manhunt" + phase, color));
    }

    private static Messages messages() {
        return MiniGamesPlugin.getPluginInstance().messages();
    }

    private ManhuntGameScoreboard scoreboard() {
        return (ManhuntGameScoreboard) getBoard();
    }

    private static void showTitle(Player player, Component title, Component subtitle) {
        player.showTitle(Title.title(title, subtitle, TITLE_TIMES));
    }

    /** The game's own team, the same one whatever board the player is on now. */
    private Team noCollisionTeam() {
        return getBoard().getScoreboard().getTeam("noCollision");
    }

    /**
     * Starts a round: hiding first, then the hunt. A round needs a hunter who is online, and a player online to hide
     * (R35 l): 2.6.3 started one with hunters chosen while away, which nobody hunted, or with everybody hunting,
     * which gave the hunters a win for finding nobody. The manager is told why.
     */
    public void hiding(int radius) {
        if(hunters.isEmpty() && !selectRandomHunter(RANDOM_HUNTERS)) {
            return;
        }
        if(onlineHunters().isEmpty()) {
            sendNoOnlineHunter();
            return;
        }
        if(getOnlinePlayers().stream().allMatch(player -> isHunter(player.getUniqueId()))) {
            sendNotPossible();
            return;
        }
        this.radius = radius > 0 ? radius : defaultRadius;
        this.hiding = true;
        this.seeking = false;

        bar.setTitle(barTitle(": Hiding", NamedTextColor.YELLOW));
        bar.setProgress(1.0);

        setCollision(false);

        for(Player player : getOnlinePlayers()) {
            if(!isHunter(player.getUniqueId())) {
                hidePlayer(player);

                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 3));
                // 2.6.3's JUMP, which 1.20.5 renamed JUMP_BOOST
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, Integer.MAX_VALUE, 2));

                dressInLeather(player);
                player.getInventory().addItem(HandedOutItems.mark(new ItemStack(Material.CARROT)));

                sendSeekerList(player);
            }
        }
        List<Player> onlineHunters = onlineHunters();
        for(Player hunter : onlineHunters) {
            giveJumpItem(hunter);
        }

        scoreboard().startHiding(hideTime, bar, this);
        sendStartHideMessage();
        sendRadiusMessage();
        Location loc = getWarp().clone();
        loc.setPitch(80);
        for(Player hunter : onlineHunters) {
            forceTeleport(hunter,loc);
        }
        seekTask = lifecycle().later(this::seeking, hideTime*20L);
    }

    public void seeking() {
        this.hiding = false;
        this.seeking = true;

        bar.setTitle(barTitle(": Hunting", NamedTextColor.YELLOW));
        bar.setProgress(1.0);
        for(Player p : getOnlinePlayers()){
            bar.addPlayer(p);
        }
        scoreboard().startSeeking(seekTime, bar, hunters.size(), this);

        setCollision(true);

        sendStartSeekingMessage();
        stopTask = lifecycle().later(this::stop, seekTime*20L);
    }

    public void stop() {
        if(seekTask!=null) {
            seekTask.cancel();
        }
        if(stopTask!=null) {
            stopTask.cancel();
        }
        for(BukkitTask cooldown : jumpCooldowns.values()) {
            cooldown.cancel();
        }
        jumpCooldowns.clear();
        bar.setTitle(barTitle("", NamedTextColor.YELLOW));
        sendStopSeekingMessage();
        for(Player player : getOnlinePlayers()) {
            if(hidden.contains(player.getUniqueId())) {
                unhidePlayer(player);
            }
            // 2.6.3 reset the display name to the plain name here; names are left alone now (R44)
            player.setGlowing(false);
            forceTeleport(player,getWarp());
        }
        hunters.clear();
        hidden.clear();
        this.seeking = false;
        this.hiding = false;
        scoreboard().stop();
    }

    /**
     * Ends the game. A {@code /game end} keeps 2.6.3's outcome: when the last hunter is taken out, the round stops
     * with whoever is still in the game. A server stop or the manager going offline closes the round without a result,
     * and drops the hunters chosen, so nobody wins (R45).
     */
    @Override
    public void end(Player sender) {
        if(hasEnded()) return;
        if(endReason() != EndReason.COMMAND) {
            closeRound();
        }
        super.end(sender);
    }

    /** Ends the round without a result: no titles, no wins, nobody teleported (R45). */
    private void closeRound() {
        if(seekTask!=null) {
            seekTask.cancel();
        }
        if(stopTask!=null) {
            stopTask.cancel();
        }
        for(BukkitTask cooldown : jumpCooldowns.values()) {
            cooldown.cancel();
        }
        jumpCooldowns.clear();
        for(Player player : getOnlinePlayers()) {
            if(hidden.contains(player.getUniqueId())) {
                unhidePlayer(player);
            }
        }
        hunters.clear();
        hidden.clear();
        this.seeking = false;
        this.hiding = false;
        scoreboard().stop();
    }

    private void hidePlayer(Player player) {
        hidden.add(player.getUniqueId());
        map.hide(player);
        noCollisionTeam().addEntry(player.getName());
    }

    private void unhidePlayer(Player player) {
        hidden.remove(player.getUniqueId());
        noCollisionTeam().removeEntry(player.getName());
        map.show(player);
        player.setGlowing(false);
    }

    private void revealPlayer(Player player) {
        unhidePlayer(player);
        scoreboard().locatePlayer();
        putOnSkull(player);
        if(hidden.isEmpty()) {
            stop();
        }
    }

    /**
     * The white leather armour goes on a hider. What they wear of their own is held, and goes back on when they
     * leave the game. A later round never replaces what is held: a piece of their own put on since moves into the
     * inventory.
     */
    private void dressInLeather(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] worn = inventory.getArmorContents();
        inventory.setArmorContents(new ItemStack[] {whiteLeather(Material.LEATHER_BOOTS),
                whiteLeather(Material.LEATHER_LEGGINGS), whiteLeather(Material.LEATHER_CHESTPLATE),
                whiteLeather(Material.LEATHER_HELMET)});
        ItemStack[] held = takenArmour.computeIfAbsent(player.getUniqueId(), id -> new ItemStack[worn.length]);
        for(int i = 0; i < worn.length; i++) {
            if(isEmpty(worn[i]) || HandedOutItems.isMarked(worn[i])) {
                continue;
            }
            if(held[i] == null) {
                held[i] = worn[i].clone();
            } else {
                store(player, worn[i]);
            }
        }
    }

    private static ItemStack whiteLeather(Material type) {
        ItemStack item = new ItemStack(type);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.WHITE);
        item.setItemMeta(meta);
        return HandedOutItems.mark(item);
    }

    /** The fire charge goes into slot 2. What the hunter had there is held, and goes back there when they leave. */
    private void giveJumpItem(Player hunter) {
        PlayerInventory inventory = hunter.getInventory();
        ItemStack there = inventory.getItem(JUMP_SLOT);
        inventory.setItem(JUMP_SLOT, HandedOutItems.mark(new ItemStack(jumpItem)));
        if(!isEmpty(there) && !HandedOutItems.isMarked(there)
                && takenSlot.putIfAbsent(hunter.getUniqueId(), there.clone()) != null) {
            store(hunter, there);
        }
    }

    /** A found hider wears the skull. A helmet of their own on their head by then moves into the inventory. */
    private static void putOnSkull(Player player) {
        ItemStack worn = player.getInventory().getHelmet();
        player.getInventory().setHelmet(HandedOutItems.mark(new ItemStack(Material.SKELETON_SKULL)));
        if(!isEmpty(worn) && !HandedOutItems.isMarked(worn)) {
            store(player, worn);
        }
    }

    /**
     * Puts back what the game took off the player: their armour, and their slot 2. What they wear or hold there by
     * then of their own moves into the inventory; the game's own items are dropped here, as the snapshot would take
     * them back anyway.
     */
    private void giveBackTaken(Player player) {
        PlayerInventory inventory = player.getInventory();
        List<ItemStack> displaced = new ArrayList<>();
        ItemStack[] armour = takenArmour.remove(player.getUniqueId());
        if(armour != null) {
            ItemStack[] wear = inventory.getArmorContents();
            for(int i = 0; i < armour.length; i++) {
                if(armour[i] == null) {
                    continue;
                }
                if(!isEmpty(wear[i]) && !HandedOutItems.isMarked(wear[i])) {
                    displaced.add(wear[i]);
                }
                wear[i] = armour[i];
            }
            inventory.setArmorContents(wear);
        }
        ItemStack slot = takenSlot.remove(player.getUniqueId());
        if(slot != null) {
            ItemStack there = inventory.getItem(JUMP_SLOT);
            inventory.setItem(JUMP_SLOT, slot);
            if(!isEmpty(there) && !HandedOutItems.isMarked(there)) {
                displaced.add(there);
            }
        }
        for(ItemStack item : displaced) {
            store(player, item);
        }
    }

    /** Into the inventory, or at the player's feet when it is full. */
    private static void store(Player player, ItemStack item) {
        for(ItemStack left : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItem(player.getLocation(), left);
        }
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }

    @Override
    public void addPlayer(Player player) {
        super.addPlayer(player);
        jumpReady.put(player.getUniqueId(), false);
        forceTeleport(player,getWarp());
        bar.addPlayer(player);
    }

    /**
     * Leaves the game. What the game took off the player goes back first, as it was when taken, then the snapshot
     * gives them back their game mode, flight and effects, and takes back the game's items, the leather and the skull
     * among them; it puts back no armour of its own (R51). Only this player is touched: the others keep what they
     * wear. A hider who leaves is no longer hidden, and shows on Dynmap again (R38).
     */
    @Override
    public void removePlayer(OfflinePlayer player) {
        UUID id = player.getUniqueId();
        Player online = Bukkit.getPlayer(id);
        if(online != null && isInGame(id)) {
            giveBackTaken(online);
        }
        takenArmour.remove(id);
        takenSlot.remove(id);
        super.removePlayer(player);
        if(online != null){
            bar.removePlayer(online);
        }
        // a hider who is out of the game is no longer hidden, so the hunters can still find everybody
        if(hidden.remove(id) && online != null) {
            noCollisionTeam().removeEntry(online.getName());
            map.show(online);
        }
        jumpReady.remove(id);
        BukkitTask cooldown = jumpCooldowns.remove(id);
        if(cooldown != null) {
            cooldown.cancel();
        }
        if(hunters.remove(id) && hunters.isEmpty()) {
            stop();
        }
    }

    public void setHunter(OfflinePlayer player) {
        UUID id = player.getUniqueId();
        Player online = Bukkit.getPlayer(id);
        if(hunters.contains(id)){
            if(online != null) {
                sendPlayerAlreadySeeker(online);
            }
        }else{
            hunters.add(id);
            jumpReady.put(id, true);
            if(online != null) {
                sendSeekerAssignedMessage(online);
            }
        }
    }

    /**
     * Picks hunters at random among the online players who aren't hunters yet. At least one of them must be left to
     * hide (R35 l): 2.6.3 counted every online player, hunters included, so a pick could leave nobody. 2.6.3 also
     * picked by an index taken from all players, offline ones included, and could loop for ever when fewer players
     * were left than asked for.
     */
    public boolean selectRandomHunter(Integer number){
        List<Player> candidates = new ArrayList<>();
        for(Player player : getOnlinePlayers()) {
            if(!isHunter(player.getUniqueId())) {
                candidates.add(player);
            }
        }
        if(number >= candidates.size()){
            sendNotPossible();
            return false;
        }
        for(int i = 0; i < number; i++) {
            setHunter(candidates.remove(ThreadLocalRandom.current().nextInt(candidates.size())));
        }
        return true;
    }

    /** True when the player is a hunter of this round, or of the next one. */
    public boolean isHunter(UUID player) {
        return hunters.contains(player);
    }

    /** True when the player has not been found yet. */
    public boolean isHiddenPlayer(UUID player) {
        return hidden.contains(player);
    }

    private List<Player> onlineHunters() {
        List<Player> online = new ArrayList<>();
        for(UUID id : hunters) {
            Player hunter = Bukkit.getPlayer(id);
            if(hunter != null) {
                online.add(hunter);
            }
        }
        return online;
    }

    /**
     * A player of the game quits the server and stays in the game. A hider counts as found, and the round stops when
     * the last hunter goes, as in 2.6.3. What the game holds for the player goes back now, while they are still here:
     * a player who is away when the game ends is never taken out by it, and their snapshot has no record of slot 2.
     */
    @Override
    public void playerLeaveServer(PlayerQuitEvent event) {
        super.playerLeaveServer(event);
        Player player = event.getPlayer();
        if(isHiddenPlayer(player.getUniqueId())) {
            revealPlayer(player);
        }
        if(hunters.remove(player.getUniqueId()) && hunters.isEmpty()) {
            sendSeekerLeavingMessage(player);
            stop();
        }
        // after the skull: the helmet held goes back on over it
        giveBackTaken(player);
    }

    @Override
    public int allowedRadius(Player player) {
        if(seeking) {
            return Math.abs(radius);
        }
        if(hiding && isHunter(player.getUniqueId())) {
            return Math.abs(seekerCageRadius);
        }
        if(hiding) {
            return Math.abs(radius);
        }
        return Math.abs(defaultRadius);
    }

    @Override
    public void playerMove(PlayerMoveEvent event) {
        super.playerMove(event);
        Player mover = event.getPlayer();
        if(!isHunter(mover.getUniqueId())) {
            return;
        }
        if(hiding) {
            if(event.getTo().getPitch()<70) {
                Location to = event.getTo().clone();
                to.setPitch(80);
                event.setCancelled(true);
                mover.teleport(to, TeleportCause_FORCE);
            }
        }
        if(seeking) {
            for(UUID id : new ArrayList<>(hidden)) {
                Player found = Bukkit.getPlayer(id);
                if(found != null && hidden.contains(id) && found.getWorld().equals(event.getTo().getWorld())
                        && event.getTo().distance(found.getLocation())<revealDistance) {
                    sendPlayerFoundMessage(mover,found);
                    setJumpReady(mover.getUniqueId(),true);
                    revealPlayer(found);
                }
            }
        }
    }

    /** A hunter right-clicking a hider finds them, in either phase, as in 2.6.3. */
    @EventHandler
    public void onPlayerEntityInteract(PlayerInteractEntityEvent event){
        Player player = event.getPlayer();
        if(event.getRightClicked() instanceof Player found && isHunter(player.getUniqueId())
                && hidden.contains(found.getUniqueId())){
            sendPlayerFoundMessage(player,found);
            setJumpReady(player.getUniqueId(),true);
            revealPlayer(found);
        }
    }

    /** True while a round has hiders left and the player is one of them or a hunter. */
    private boolean isInRound(Player player) {
        return !hidden.isEmpty() && (hidden.contains(player.getUniqueId()) || isHunter(player.getUniqueId()));
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Action action = event.getAction();
        ItemStack itemInHand = player.getInventory().getItemInMainHand();

        if (isInRound(player)) {
            if (action.equals(Action.RIGHT_CLICK_AIR) || action.equals(Action.RIGHT_CLICK_BLOCK) || action.equals(Action.LEFT_CLICK_AIR) || action.equals(Action.LEFT_CLICK_BLOCK)) {
                if (itemInHand.getType().equals(Material.GHAST_TEAR)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    /** True when the block is inside the cube of the radius around the warp. */
    private boolean inRoundArea(Block block) {
        Location warp = getWarp();
        return warp != null && block.getWorld().equals(warp.getWorld())
                && Math.abs(block.getX() - warp.getBlockX()) <= radius
                && Math.abs(block.getY() - warp.getBlockY()) <= radius
                && Math.abs(block.getZ() - warp.getBlockZ()) <= radius;
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (isInRound(event.getPlayer()) && inRoundArea(event.getBlock())) {
            if (!isInGame(event.getPlayer().getUniqueId())) {
                messages().sendError(event.getPlayer(), "You can't edit terrain where a minigame is active.");
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (isInRound(event.getPlayer()) && inRoundArea(event.getBlock())) {
            if (!isInGame(event.getPlayer().getUniqueId())) {
                messages().sendError(event.getPlayer(), "You can't edit terrain where a minigame is active.");
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onPlayerCommandPreprocessEvent(PlayerCommandPreprocessEvent event) {
        if (isInRound(event.getPlayer())) {
            if (event.getMessage().startsWith("/up") || event.getMessage().startsWith("//up")) {
                event.setCancelled(true);
            }
        }
    }

    /** 2.6.3 cancels every interaction of every player in a Manhunt game, all game long; kept as it was. */
    @Override
    public void itemInteract(PlayerInteractEvent event){
        Player player = event.getPlayer();
        Action action = event.getAction();
        Material material = event.getMaterial();
        event.setCancelled(true);
        if(isJumpReady(player.getUniqueId()) && material == jumpItem
                && (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)){
            player.setVelocity(player.getLocation().getDirection().multiply(1.5).setY(1));
            setCooldown(player.getUniqueId());
        }
    }

    private void setCooldown(UUID player){
        setJumpReady(player,false);
        BukkitTask jumpCooldownTask = lifecycle().later(() -> {
            setJumpReady(player,true);
            jumpCooldowns.remove(player);
            Player online = Bukkit.getPlayer(player);
            if(online != null) {
                sendJumpReadyMessage(online);
            }
        }, jumpCooldown*20L);
        if(jumpCooldownTask != null) {
            jumpCooldowns.put(player,jumpCooldownTask);
        }
    }

    @Override
    public boolean joinAllowed() {
        return isAnnounced() && !(hiding || seeking);
    }

    @Override
    public String getGameChatTag(Player player) {
        if(isHunter(player.getUniqueId())) {
            return LegacyText.toSection(Component.text("<Hunter ", NamedTextColor.GOLD));
        }
        else {
            return super.getGameChatTag(player);
        }
    }

    private void sendSeekerAssignedMessage(Player player){
        messages().sendInfo(player,"You are assigned to be one of the next seeker.");
    }

    private void sendStartHideMessage() {
        for(UUID id : hidden) {
            Player player = Bukkit.getPlayer(id);
            if(player != null) {
                showTitle(player, Component.text(" RUN!!!", NamedTextColor.YELLOW), Component.text(" "));
            }
        }
    }

    private void sendJumpReadyMessage(Player player){
        messages().sendInfo(player,"Your jump is ready again.");
        // 2.6.3's Effect.CLICK1, which paper-api 26.2 deprecates as an alias of DISPENSER_FAIL (level event 1001)
        player.playEffect(player.getLocation(),Effect.DISPENSER_FAIL,0);
    }

    private void sendRadiusMessage(){
        for(Player player : getOnlinePlayers()){
            messages().sendInfo(player, "The radius is "+ radius);
        }
    }

    private void sendStartSeekingMessage() {
        for(Player player : getOnlinePlayers()) {
            if(!isHunter(player.getUniqueId())) {
                showTitle(player, Component.text(" RUN!!!", NamedTextColor.BLUE),
                          Component.text("The hunters are hunting."));
            }else{
                showTitle(player, Component.text(" HUNT!!!", NamedTextColor.YELLOW),
                          Component.text(" Try to find the other players."));
            }
        }
    }

    private void sendStopSeekingMessage() {
        if(hidden.isEmpty()) {
            // R35 (k): the hunters who are here; 2.6.3 threw on one who was away, and recorded nothing for anyone
            for(Player hunter : onlineHunters()){
                showTitle(hunter, Component.text("YOU WON", NamedTextColor.GOLD),
                          Component.text("You found all players."));
                getWinHighscore().setHuntWin(hunter.getUniqueId());
            }
        }
        else {
            for(Player hunter : onlineHunters()) {
                showTitle(hunter, Component.text("GAME OVER", NamedTextColor.BLUE),
                          Component.text("You found not all players."));
            }
        }
        for(Player player : getOnlinePlayers()) {
            if(!isHunter(player.getUniqueId())) {
                if(hidden.isEmpty()) {
                    showTitle(player, Component.text("GAME OVER", NamedTextColor.BLUE),
                              Component.text("All players were hunted down."));
                }
                else if (isHiddenPlayer(player.getUniqueId())) {
                    showTitle(player, Component.text("YOU WON", NamedTextColor.GOLD),
                              Component.text("The Hunters didn´t find you."));
                    getWinHighscore().setManhuntHide(player.getUniqueId());
                }
                else {
                    showTitle(player, Component.text("GAME OVER", NamedTextColor.BLUE),
                              Component.text("You were hunted, but not all players"));
                }
            }
        }
    }

    private void sendSeekerLeavingMessage(Player player) {
        GameChatUtil.sendAllInfoMessage(player, this, "The hunters left.");
    }

    private void sendPlayerFoundMessage(Player hunter,Player found) {
        messages().sendInfo(found, "You were found.");
        found.playEffect(found.getLocation(),Effect.BLAZE_SHOOT,0);
        for(Player other : onlineHunters()){
            messages().sendInfo(other, hunter.getName()+" found "+ found.getName() + ".");
        }
    }

    /** The names of the players, online or not, as 2.6.3 printed its list. */
    private static String names(Set<UUID> players) {
        List<String> names = new ArrayList<>();
        for(UUID id : players) {
            names.add(Bukkit.getOfflinePlayer(id).getName());
        }
        return names.toString();
    }

    public void sendSeekerList(Player player){
        messages().sendInfo(player,"These are the seekers:");
        messages().sendInfo(player,names(hunters));
    }

    public void sendHiddenList(Player player){
        messages().sendInfo(player, "These are the still hidden players:");
        messages().sendInfo(player, names(hidden));
    }

    public void setSeekTime(int seekTime) {
        this.seekTime = seekTime;
    }

    public void setHideTime(int hideTime) {
        this.hideTime = hideTime;
    }

    private void setJumpReady(UUID player, boolean ready){
        jumpReady.replace(player,ready);
    }

    private boolean isJumpReady(UUID player) {
        return jumpReady.getOrDefault(player, false);
    }

    public boolean isSeeking() {
        return seeking;
    }

    public boolean isHiding() {
        return hiding;
    }

    public boolean isStarted(){
        return started;
    }

    private void sendPlayerAlreadySeeker(Player player){
        messages().sendInfo(player,"This player is already a seeker.");
    }

    /** To the manager, as in 2.6.3, when they are online. */
    private void sendNotPossible(){
        sendToManager("There needs to be at least 1 hunted player.");
    }

    /** To the manager, in the words of the line above (R35 l). */
    private void sendNoOnlineHunter(){
        sendToManager("There needs to be at least 1 online hunter.");
    }

    private void sendToManager(String error){
        Player manager = getManager() == null ? null : Bukkit.getPlayer(getManager().getUniqueId());
        if(manager != null) {
            messages().sendError(manager, error);
        }
    }
}
