/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.core.GameLifecycle;
import com.mcmiddleearth.minigames.core.Switch;
import com.mcmiddleearth.minigames.core.Switches;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.data.HighscoreStore;
import com.mcmiddleearth.minigames.scoreboard.GameScoreboard;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.logging.Logger;

/**
 *
 * @author Eriol_Eandur
 */
public abstract class AbstractGame {
    
    protected final static TeleportCause TeleportCause_WARP = TeleportCause.NETHER_PORTAL;
   
    protected final static TeleportCause TeleportCause_FORCE = TeleportCause.END_PORTAL;
    
    private final String name;
    
    private boolean announced = false;
    
    private OfflinePlayer manager;

    private static final String SWITCH_INV_NAME = "Switchables";

    private final GameType type;

    private final BossBar bar;
    
    private final List<UUID> players = new ArrayList<>();
    private final List<UUID> bannedPlayers = new ArrayList<>();
    private final List<UUID> spectators = new ArrayList<>();
    private final List<UUID> invitedPlayers = new ArrayList<>();
    private final List<UUID> leaveMessaged = new ArrayList<>();
    
    private Location warp = null;

    private boolean gm3Allowed = false;
    private boolean gm2Forced = false;
    
    private final GameScoreboard board;
    private final Team team;

    private final Switches switches;
    private final List<Switch> allToggle = Arrays.asList(Switch.FLIGHT,Switch.TELEPORT,Switch.PRIVATE,Switch.WARP,
                                                         Switch.SPECTATE,Switch.GLOW,Switch.COLLISION);

    private boolean managerOnlineLastTime = true; //for cleanup task


    /** Owns this game's listeners and tasks. Closed when the game ends. */
    private final GameLifecycle lifecycle = new GameLifecycle(MiniGamesPlugin.getPluginInstance());
    private boolean ended = false;

    /**
     * Why a game ends (R45). Only a manager's {@code /game end} decides a round that is still on and records its wins;
     * the other two close the game without a result, as 2.6.3 recorded nothing then.
     */
    public enum EndReason {
        /** A manager's {@code /game end}. */
        COMMAND,
        /** The manager was offline at two checks in a row. */
        MANAGER_OFFLINE,
        /** The server stops. */
        SERVER_STOP
    }

    private EndReason endReason = EndReason.COMMAND;

    /** Seconds the manager asked to wait before a start command takes effect. 0 starts at once. */
    private int startTimer = 0;
    private BukkitTask countdown;

    public AbstractGame(Player manager, String name, GameType type, GameScoreboard board) {
        this.name = name;
        this.manager = manager;
        this.board = board;
        this.type = type;
        this.switches = Switches.defaultsFor(type);
        this.team = board.getScoreboard().registerNewTeam("noCollision");
        team.setOption(Team.Option.COLLISION_RULE, switches.get(Switch.COLLISION)
                                                   ? Team.OptionStatus.ALWAYS : Team.OptionStatus.NEVER);
        this.bar = Bukkit.createBossBar("Game", BarColor.WHITE, BarStyle.SOLID);
        team.setCanSeeFriendlyInvisibles(true);
        if(manager!=null) {
            if(type != GameType.GEO_GUESSR) {
                warp = manager.getLocation();
            }
            if(type == GameType.HIDE_AND_SEEK || type == GameType.WEREWOLF){
                team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
            }
            manager.setScoreboard(getBoard().getScoreboard());
            lifecycle.repeat(() -> {
                if(!getManager().isOnline()) {
                    if(!managerOnlineLastTime) {
                        end(null, EndReason.MANAGER_OFFLINE);
                    }
                    else {
                        managerOnlineLastTime = false;
                    }
                }
                else {
                    managerOnlineLastTime = true;
                }
            }, 3000, 3000);
        }
    }
    
    protected final GameLifecycle lifecycle() {
        return lifecycle;
    }

    /** Runs the task later and cancels it when this game ends. Returns null if nothing could be scheduled. */
    public BukkitTask runLater(Runnable runnable, long delayTicks) {
        return lifecycle.later(runnable, delayTicks);
    }

    /** Repeats the task until it is cancelled or this game ends. Returns null if nothing could be scheduled. */
    public BukkitTask runRepeating(Runnable runnable, long delayTicks, long periodTicks) {
        return lifecycle.repeat(runnable, delayTicks, periodTicks);
    }

    public boolean hasEnded() {
        return ended;
    }

    /** Ends the game for the reason given; {@link #end(Player)} alone is a manager's {@code /game end}. */
    public final void end(Player sender, EndReason reason) {
        if(ended) return;
        endReason = reason;
        end(sender);
    }

    /** Why the game is ending: {@code COMMAND} unless {@link #end(Player, EndReason)} gave another reason. */
    protected final EndReason endReason() {
        return endReason;
    }

    /**
     * Ends the game, as a manager's {@code /game end} unless {@link #end(Player, EndReason)} gave another reason.
     * Subclasses that add work check {@link #hasEnded()} first, so a second call does nothing.
     *
     * <p>One failure never leaves a half-ended game (I2): each player is taken out on their own, so a removal that
     * throws is logged and the others are still taken out and put back, and the game always leaves the registry and
     * stops its listeners and timers.
     */
    public void end(Player sender) {
        if(ended) return;
        ended = true;
        try {
            try {
                sendGameEndMessage(sender);
            } catch(RuntimeException e) {
                MiniGamesPlugin.getPluginInstance().getLogger().log(java.util.logging.Level.WARNING,
                        "Could not announce the end of the game " + getName() + "; it ends all the same.", e);
            }
            for(Player player: getOnlinePlayers()) {
                try {
                    removePlayer(player);
                } catch(RuntimeException e) {
                    warnEndFailed(player.getName(), e);
                    putBackAfterFailedRemoval(player);
                }
            }
            // players who are offline now: their snapshot, and what the game still holds for them, wait for their
            // next join
            for(UUID player: new ArrayList<>(players)) {
                try {
                    oweToAbsent(player);
                    MiniGamesPlugin.getPluginInstance().snapshots().restoreOrOwe(player);
                } catch(RuntimeException e) {
                    warnEndFailed(String.valueOf(Bukkit.getOfflinePlayer(player).getName()), e);
                }
            }
        } finally {
            PluginData.removeGame(this);
            lifecycle.close();
            board.cancelTimers();
        }
    }

    /**
     * A player whose removal failed at the end is out of the game all the same, so its rules no longer hold them, and
     * gets their snapshot back.
     */
    private void putBackAfterFailedRemoval(Player player) {
        players.remove(player.getUniqueId());
        try {
            MiniGamesPlugin.getPluginInstance().snapshots().restoreOrOwe(player.getUniqueId());
        } catch(RuntimeException e) {
            warnEndFailed(player.getName(), e);
        }
    }

    private void warnEndFailed(String player, RuntimeException e) {
        MiniGamesPlugin.getPluginInstance().getLogger().log(java.util.logging.Level.WARNING,
                "Could not take " + player + " out of the game " + getName() + " cleanly; the game ends all the same.",
                e);
    }

    public int startTimer() {
        return startTimer;
    }

    /** Sets the start timer. A negative time counts as no timer. */
    public void setStartTimer(int seconds) {
        this.startTimer = Math.max(0, seconds);
    }

    public boolean isCountingDown() {
        return countdown != null && !countdown.isCancelled();
    }

    /**
     * Announces the start timer's countdown (60, 30 and 10 seconds left) and stops at zero. Does nothing when the
     * timer is 0. A command waits for the same time with {@link #runLater}.
     */
    public void startCountdown() {
        if(startTimer == 0) return;
        Plugin connectPlugin = Bukkit.getPluginManager().getPlugin("MCME-Connect");
        Player player = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if(countdown != null) countdown.cancel();
        final int[] remaining = {startTimer};
        countdown = lifecycle.repeat(() -> {
            if(remaining[0] == 60 || remaining[0] == 30 || remaining[0] == 10) {
                String text = "The game " + getName() + " will start in " + remaining[0] + " seconds.";
                if (player != null && connectPlugin != null && connectPlugin.isEnabled()) {
                    ByteArrayDataOutput out = ByteStreams.newDataOutput();
                    out.writeUTF("Message");
                    out.writeUTF("ALL");
                    String message = crossServerText(text);
                    out.writeUTF(message);
                    player.sendPluginMessage(MiniGamesPlugin.getPluginInstance(), "BungeeCord", out.toByteArray());
                    Logger.getGlobal().info("Bungee Broadcast sent! " + message);
                } else {
                    MiniGamesPlugin.getPluginInstance().messages().broadcast(Component.text(text));
                }
            }
            remaining[0]--;
            if(remaining[0] <= 0 && countdown != null) {
                countdown.cancel();
            }
        }, 1, 20);
    }
    
    /**
     * A countdown line as the BungeeCord broadcast carries it: 2.6.3's info colour (aqua) as a {@code §} code,
     * through {@link LegacyText} (R31).
     */
    public static String crossServerText(String text) {
        return LegacyText.toSection(Component.text(text, Messages.INFO));
    }

    public int countOnlinePlayer() {
        return getOnlinePlayers().size();
    }
    
    public void setManager(OfflinePlayer manager) {
        if(manager != null && PlayerUtil.getOnlinePlayer(manager)!=null) {
            Player oldManager = PlayerUtil.getOnlinePlayer(manager);
            if(!PluginData.isInGame(oldManager)) {
                oldManager.setScoreboard(Bukkit.getServer().getScoreboardManager().getMainScoreboard());
            }
        }
        this.manager = manager;
    }
    
    public OfflinePlayer getPlayer(String name) {
        Player onlinePlayer = Bukkit.getPlayer(name);
        if(onlinePlayer!=null && players.contains(onlinePlayer.getUniqueId())) {
            return onlinePlayer;
        }
        for(UUID player : players) {
            if(Bukkit.getOfflinePlayer(player).getName().equalsIgnoreCase(name)) {
                return Bukkit.getOfflinePlayer(player);
            }
        }
        return null;
    }
    
    public OfflinePlayer getBannedPlayer(String name) {
        for(UUID player : bannedPlayers) {
            if(Bukkit.getOfflinePlayer(player).getName().equalsIgnoreCase(name)) {
                return Bukkit.getOfflinePlayer(player);
            }
        }
        return null;
    }
    
    public List<Player> getOnlinePlayers() {
        List<Player> online = new ArrayList<>();
        for(UUID player : players) {
            Player onlinePlayer = Bukkit.getPlayer(player);
            if(onlinePlayer!=null) {
                online.add(onlinePlayer);
            }
        }
        return online;
    }
    
    /**
     * The inventory slots this game fills with its own items, which a snapshot records and gives back when the
     * player leaves. Games with hotbar items override it. Armour is not recorded at join: a game records a piece
     * when it takes it ({@link com.mcmiddleearth.minigames.core.SnapshotStore#tookArmour}), or holds and gives it
     * back itself (R51).
     */
    protected Set<Integer> slotsUsed() {
        return Set.of();
    }

    public void addPlayer(Player player) {
        MiniGamesPlugin.getPluginInstance().snapshots().take(player, slotsUsed());
        if(!isFlightAllowed()) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
        if(gm2Forced) {
            player.setGameMode(GameMode.ADVENTURE);
        }
        if(!gm3Allowed && player.getGameMode().equals(GameMode.SPECTATOR)) {
            player.setGameMode(GameMode.SURVIVAL);
        }
        players.add(player.getUniqueId());
        getBoard().incrementPlayer();
        player.setScoreboard(board.getScoreboard());
        team.addEntry(player.getName());
    }
    
    public void addSpectator(Player player) {
        spectators.add(player.getUniqueId());
        player.setScoreboard(getBoard().getScoreboard());
    }
    
    public void removeSpectator(Player player) {
        if(spectators.remove(player.getUniqueId())) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }
    
    public boolean isSpectating(Player player) {
        return player != null && spectators.contains(player.getUniqueId());
    }

    /** The spectators who are online now. */
    public List<Player> getOnlineSpectators() {
        List<Player> online = new ArrayList<>();
        for(UUID spectator : spectators) {
            Player onlineSpectator = Bukkit.getPlayer(spectator);
            if(onlineSpectator!=null) {
                online.add(onlineSpectator);
            }
        }
        return online;
    }
    
    public void removePlayer(OfflinePlayer player) {
        if(players.remove(player.getUniqueId())) {
            getBoard().decrementPlayer();
            Player onlinePlayer = PlayerUtil.getOnlinePlayer(player);
            if(onlinePlayer!=null) {
                if(!PlayerUtil.isSame(onlinePlayer,manager)) {
                    onlinePlayer.setScoreboard(Bukkit.getServer().getScoreboardManager().getMainScoreboard());
                }
            } else {
                oweToAbsent(player.getUniqueId());
            }
            // the player is out of the game, so its game mode and flight rules no longer apply
            MiniGamesPlugin.getPluginInstance().snapshots().restoreOrOwe(player.getUniqueId());
        }
    }

    /**
     * The game lets go of a player who is offline: a kick, or the game's end. What it still holds or changed for them
     * that only an online player can be given back is owed with their snapshot, through
     * {@link com.mcmiddleearth.minigames.core.SnapshotStore#oweBeforeRestore}, for their next join (R35 f, g). Called
     * just before their snapshot is owed. Nothing by default.
     */
    protected void oweToAbsent(UUID player) {
    }
    
    public boolean isBanned(OfflinePlayer player) {
        return bannedPlayers.contains(player.getUniqueId());
    }
    
    public boolean isInGame(OfflinePlayer player) {
        return players.contains(player.getUniqueId());
    }

    public boolean isInGame(UUID player) {
        return players.contains(player);
    }

    public boolean isSpectating(UUID player) {
        return spectators.contains(player);
    }

    public void setBanned(OfflinePlayer player) {
        bannedPlayers.add(player.getUniqueId());
    }
        
    public void setUnbanned(OfflinePlayer player) {
        bannedPlayers.remove(player.getUniqueId());
    }
        
    public void playerJoinServer(PlayerJoinEvent event) {
        event.getPlayer().setScoreboard(board.getScoreboard());
        getBoard().incrementPlayer();
        if(!isFlightAllowed()) {
            event.getPlayer().setFlying(false);
            event.getPlayer().setAllowFlight(false);
        }
    }
    
    public void playerLeaveServer(PlayerQuitEvent event) {
        event.getPlayer().setScoreboard(Bukkit.getServer().getScoreboardManager().getMainScoreboard());
        getBoard().decrementPlayer();
    }
    
    public int allowedRadius(Player player) {
        return Integer.MAX_VALUE;
    }
    
    public void playerMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if(!to.getWorld().equals(getWarp().getWorld())) {
            event.getPlayer().teleport(getWarp(), TeleportCause_FORCE);
            MiniGamesPlugin.getPluginInstance().messages().sendError(event.getPlayer(),"You can't go to another world while in this game.");
            return;
        }
        Location from = event.getFrom();
        if(to.distance(getWarp())>allowedRadius(event.getPlayer())) {
            //event.setCancelled(true);
            if(!leaveMessaged.contains(event.getPlayer().getUniqueId())) {
                sendLeaveNotAllowed(event.getPlayer());
                final UUID uuid = event.getPlayer().getUniqueId();
                leaveMessaged.add(uuid);
                lifecycle.later(() -> leaveMessaged.remove(uuid), 200);
            }
            Vector vel = to.toVector().subtract(event.getFrom().toVector());
            Vector radial = event.getPlayer().getLocation().toVector().subtract(getWarp().toVector());
            Vector tangential = new Vector(radial.getZ(),radial.getY(), -radial.getX());
            tangential = tangential.multiply(1/tangential.length());
            double dot = tangential.dot(vel);
            tangential = tangential.multiply(tangential.dot(vel));
            Location newTo = new Location(from.getWorld(), 
                                          from.getX()+tangential.getX(),
                                          from.getY()+tangential.getY(),
                                          from.getZ()+tangential.getZ(),
                                          to.getYaw(), to.getPitch());
            Vector radialOld = radial.clone();
            Vector radialNorm = radial.multiply(1/radial.length()).clone();
            if(newTo.distance(getWarp())>allowedRadius(event.getPlayer())) {
                radial = radial.multiply(allowedRadius(event.getPlayer()));
                radial = radial.subtract(radialNorm.multiply(0.01));
                radial = radial.subtract(radialOld);
                newTo = newTo.add(radial);
            }
            final Player play = event.getPlayer();
            if(!newTo.getBlock().isEmpty()) {
                newTo.setY(newTo.getBlockY()+1);
            }
            final Location loc = newTo.clone();
            radialNorm = radialNorm.multiply(-0.4);
            //radialNorm.setY(0);
            if(!loc.clone().add(radialNorm.clone().multiply(3)).getBlock().isEmpty()) {
                radialNorm.setY(0);
            }
            if(!loc.clone().add(radialNorm.clone().multiply(3)).getBlock().isEmpty()) {
                radialNorm = new Vector(0,0,0);
            }
            final Vector push = radialNorm;
            lifecycle.later(() -> {
                play.teleport(loc, TeleportCause_FORCE);
                play.setVelocity(push);
            }, 1);
        }
    }



    public void playerTeleport(PlayerTeleportEvent event) {
        if((!isTeleportAllowed() && !event.getCause().equals(TeleportCause_FORCE))
                             && !event.getCause().equals(PlayerTeleportEvent.TeleportCause.UNKNOWN)) {
            event.setCancelled(true);
            sendTeleportNotAllowed(event.getPlayer());
        }
    }
    
    public void playerToggleFlight(PlayerToggleFlightEvent event) {
        if(!isFlightAllowed()) {
            event.getPlayer().setFlying(false);
            event.getPlayer().setAllowFlight(false);
            event.setCancelled(true);
            sendFlightNotAllowed(event.getPlayer());
        }
    }
    
    public void playerChangeGameMode(PlayerGameModeChangeEvent event) {
        if(gm2Forced) {
            event.setCancelled(true);
            return;
        }
        if(!gm3Allowed && event.getNewGameMode().equals(GameMode.SPECTATOR)) {
            event.setCancelled(true);
            sendGm3NotAllowed(event.getPlayer());
        }
    }

    public Switches switches() {
        return switches;
    }

    /** The Switchables inventory. The game owns it, so clicks are matched by holder and not by title. */
    private static final class SwitchablesHolder implements InventoryHolder {
        private final AbstractGame game;
        private final Map<Integer,Switch> slots = new HashMap<>();
        private Inventory inventory;

        private SwitchablesHolder(AbstractGame game) {
            this.game = game;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public void setGlow(boolean allowed){
        switches.set(Switch.GLOW,allowed);
        for(Player player: getOnlinePlayers()){
            player.setGlowing(allowed);
        }
    }

    /**
     * The order 2.6.3's HashMap iterated its keys in, which was the slot order of the GUI. A method, not a static
     * list (R7).
     */
    private static List<Switch> guiOrder() {
        return List.of(Switch.FLIGHT,Switch.COLLISION,Switch.SIGNS,Switch.PRIVATE,Switch.TELEPORT,Switch.THROWABLE,
                Switch.SAVE,Switch.INVISIBLE,Switch.SPECTATE,Switch.GLOW,Switch.WARP,Switch.POINTS);
    }

    public void openGUI_Switchables(Player player){
        int size = (Switch.values().length / 9) * 9 + 18;
        SwitchablesHolder holder = new SwitchablesHolder(this);
        Inventory inv = Bukkit.createInventory(holder,size,SWITCH_INV_NAME);
        holder.inventory = inv;
        int i = 0;
        for(Switch sw : guiOrder()){
            if((sw == Switch.THROWABLE && GameType.WEREWOLF == type)
                    || (sw == Switch.POINTS && GameType.GEO_GUESSR == type)
                    || (sw == Switch.SIGNS && GameType.GEO_GUESSR == type)
                    || (sw == Switch.INVISIBLE && GameType.RACE == type)
                    || (sw == Switch.SAVE && GameType.RACE == type)
                    || allToggle.contains(sw) ){
                ItemStack switchItem = new ItemStack(Material.BOOK);
                if(switches.get(sw)){
                    switchItem.setType(Material.WRITTEN_BOOK);
                }
                ItemMeta meta = switchItem.getItemMeta();
                // a plain component, no decoration set: drawn as 2.6.3's setDisplayName(String) name was (M9)
                meta.displayName(Component.text(sw.key()));
                switchItem.setItemMeta(meta);
                holder.slots.put(i,sw);
                inv.setItem(i++,switchItem);
            }
        }
        ItemStack close = new ItemStack(Material.SLIME_BALL);
        ItemMeta meta = close.getItemMeta();
        meta.displayName(Component.text("Close"));
        close.setItemMeta(meta);
        inv.setItem(size-5,close);

        player.openInventory(inv);
    }

    /**
     * The game whose Switchables screen is the top of the view, if any. Clicks and drags reach the screen through it,
     * whoever looks at it: a manager who left the player list still manages, and a screen left open after its game
     * ended stays inert.
     */
    public static Optional<AbstractGame> switchablesShownIn(InventoryView view) {
        Inventory top = view.getTopInventory();
        return top != null && top.getHolder() instanceof SwitchablesHolder holder
                ? Optional.of(holder.game) : Optional.empty();
    }

    /**
     * A click while this game's Switchables screen is open. Every such click is cancelled, so no item moves into the
     * screen or out of it, the player's own included, as on Werewolf's role screens (R35 q); only a book of the
     * screen toggles its switch, only while the game runs, and only for the game's current manager: a former manager
     * whose screen is still open after {@code /game manager} changes nothing (M8).
     */
    public void onClick(InventoryClickEvent event){
        if(!(event.getInventory().getHolder() instanceof SwitchablesHolder holder) || holder.game != this) return;
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        ItemStack current = event.getCurrentItem();
        ClickType click = event.getClick();
        if(current == null || hasEnded() || !PlayerUtil.isSame(getManager(), player)) return;
        Switch sw = event.getClickedInventory() == event.getInventory() ? holder.slots.get(event.getSlot()) : null;
        if(click == ClickType.LEFT && sw != null && current.getType() == Material.BOOK){
            applySwitch(sw,true);
            current.setType(Material.WRITTEN_BOOK);
        }else if(click == ClickType.LEFT && sw != null && current.getType() == Material.WRITTEN_BOOK){
            applySwitch(sw,false);
            current.setType(Material.BOOK);
        }else if(click == ClickType.LEFT && current.getType() == Material.SLIME_BALL){
            player.closeInventory();
            sendSwitchesChangedMessage(player);
        }
    }

    /** No drag puts anything into this game's Switchables screen, where a manager's own item would be lost (R35 q). */
    public void onDrag(InventoryDragEvent event) {
        if(event.getView().getTopInventory().getHolder() instanceof SwitchablesHolder holder && holder.game == this) {
            event.setCancelled(true);
        }
    }

    /** Sets a switch through its setter, so the GUI has the same effects as the commands. */
    private void applySwitch(Switch sw, boolean value){
        switch(sw){
            case FLIGHT -> setFlightAllowed(value);
            case TELEPORT -> setTeleportAllowed(value);
            case PRIVATE -> setPrivat(value);
            case WARP -> setWarpAllowed(value);
            case SPECTATE -> setSpectateAllowed(value);
            case SAVE -> setTPSave(value);
            case COLLISION -> setCollision(value);
            case INVISIBLE -> setInvisible(value);
            case SIGNS -> setSigns(value);
            case GLOW -> setGlow(value);
            case THROWABLE -> setThrowable(value);
            case POINTS -> setPoints(value);
        }
    }

    public void playerInteract(PlayerInteractEntityEvent event){
        event.setCancelled(true);
    }

    public void itemInteract(PlayerInteractEvent event) {}

    public void playerDamaged(EntityDamageByEntityEvent event) {
        event.setCancelled(true);
    }
    
    public void forceTeleport(Player player, Location loc) {
        player.teleport(loc, TeleportCause_FORCE);
    }
    
    public void warp(Player player, Location loc) {
        player.teleport(loc, TeleportCause_WARP);
    }

    public boolean joinAllowed() {
        return announced;
    }
    
    public void announceGame() {
        announced = true;
        MiniGamesPlugin.getPluginInstance().announcer().announce(this);
    }
    
    public boolean isInvited(OfflinePlayer player) {
        return invitedPlayers.contains(player.getUniqueId());
    }
    
    public void invite(OfflinePlayer player) {
        invitedPlayers.add(player.getUniqueId());
    }
    
    public void setFlightAllowed(boolean allowed) {
        if(switches.get(Switch.FLIGHT) && !allowed)  {
            for(Player player : getOnlinePlayers()) {
                player.setFlying(false);
                player.setAllowFlight(false);
            }
        }
        switches.set(Switch.FLIGHT,allowed);
    }

    public void setCollision(boolean allowed) {
        // Collision is by default on ALWAYS; the team follows this game's value
        team.setOption(Team.Option.COLLISION_RULE, allowed ? Team.OptionStatus.ALWAYS : Team.OptionStatus.NEVER);
        switches.set(Switch.COLLISION,allowed);
    }

    public void setSpectateAllowed(boolean allowed) {
        if(switches.get(Switch.SPECTATE) && !allowed)  {
            List<UUID> copyOfSpectators = new ArrayList<>();
            copyOfSpectators.addAll(spectators);
            for(UUID uuid : copyOfSpectators) {
                Player player = Bukkit.getPlayer(uuid);
                if(player!=null) {
                    removeSpectator(player);
                    sendNoMoreSpectatingMessage(player);
                }
            }
        }
        switches.set(Switch.SPECTATE,allowed);
    }

    public String getGameChatTag(Player player) {
        if(player.getUniqueId().equals(UUID.fromString("b8d1ce5c-2b38-428c-9bb8-c8ee6ad58c4b")))
            return LegacyText.toSection(Component.text("<Game Master ", NamedTextColor.DARK_RED));
        if(PluginData.isManager(player)) {
            return LegacyText.toSection(Component.text("<Manager ", NamedTextColor.DARK_AQUA));
        }
        else {
            return LegacyText.toSection(Component.text("<Participant ", NamedTextColor.BLUE));
        }
    }
    
    public void sendGameEndMessage(Player sender) {
        GameChatUtil.sendAllInfoMessage(sender, this, "The game "+ getName()+" ended.");
    }

    private void sendSwitchesChangedMessage(Player sender){
        MiniGamesPlugin.getPluginInstance().messages().sendInfo(sender,"The game config was changed.");
    }

    private void sendLeaveNotAllowed(Player player) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(player, "You are not allowed to leave game area.");
    }

    private void sendTeleportNotAllowed(Player player) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(player, "You are not allowed to teleport in this game.");
    }

    private void sendFlightNotAllowed(Player player) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(player, "You are not allowed to fly in this game.");
    }

    private void sendGm3NotAllowed(Player player) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(player, "You are not allowed to switch to spectator mode in this game.");
    }

    private void sendNoMoreSpectatingMessage(Player player) {
        Messages messages = MiniGamesPlugin.getPluginInstance().messages();
        messages.sendInfo(player, Component.text().append(Component.text("Spectating in game '"))
                                           .append(messages.stressed(getName()))
                                           .append(Component.text("' is no longer allowed.")).build());
    }

    public String getName() {
        return name;
    }

    public boolean isAnnounced() {
        return announced;
    }

    /** True when Guidebook welcomes must not reach this player while they are in this game. */
    public boolean hidesGuidebook(Player player) {
        return false;
    }

    public OfflinePlayer getManager() {
        return manager;
    }

    public GameType getType() {
        return type;
    }

    public List<UUID> getPlayers() {
        return players;
    }

    public Location getWarp() {
        return warp;
    }

    public void setWarp(Location loc){this.warp = loc;}

    public boolean isWarpAllowed() {
        return switches.get(Switch.WARP);
    }

    public void setWarpAllowed(boolean warpAllowed) {
        switches.set(Switch.WARP,warpAllowed);
    }

    public boolean isSpectateAllowed() {
        return switches.get(Switch.SPECTATE);
    }

    public boolean isPrivat() {
        return switches.get(Switch.PRIVATE);
    }

    public void setPrivat(boolean privat) {
        switches.set(Switch.PRIVATE,privat);
    }

    public void setThrowable(boolean bool){
        switches.set(Switch.THROWABLE,bool);
    }

    public boolean getThrowable(){ return switches.get(Switch.THROWABLE); }

    public void setTPSave(boolean bool) { switches.set(Switch.SAVE,bool); }

    public boolean getTPSave(){ return switches.get(Switch.SAVE); }

    public void setInvisible(boolean bool){ switches.set(Switch.INVISIBLE,bool); }

    public boolean getInvisible(){ return switches.get(Switch.INVISIBLE); }

    public void setPoints(boolean bool){ switches.set(Switch.POINTS,bool); }

    public boolean getPoints(){ return switches.get(Switch.POINTS); }

    public void setSigns(boolean bool){ switches.set(Switch.SIGNS,bool); }

    public boolean getSigns(){ return switches.get(Switch.SIGNS); }

    public boolean isFlightAllowed() {
        return switches.get(Switch.FLIGHT);
    }

    public boolean isTeleportAllowed() {
        return switches.get(Switch.TELEPORT);
    }

    public void setTeleportAllowed(boolean teleportAllowed) {
        switches.set(Switch.TELEPORT,teleportAllowed);
    }

    public boolean isGm3Allowed() {
        return gm3Allowed;
    }

    public void setGm3Allowed(boolean gm3Allowed) {
        this.gm3Allowed = gm3Allowed;
    }

    public boolean isGm2Forced() {
        return gm2Forced;
    }

    public void setGm2Forced(boolean gm2Forced) {
        this.gm2Forced = gm2Forced;
    }

    public HighscoreStore getWinHighscore(){
        return MiniGamesPlugin.getPluginInstance().highscores();
    }

    public GameScoreboard getBoard() {
        return board;
    }

    public BossBar getBossBar(){return bar;}
}
