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
import com.mcmiddleearth.minigames.highscores.gameWinHighscore;
import com.mcmiddleearth.minigames.scoreboard.GameScoreboard;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import com.mcmiddleearth.minigames.utils.DiscordUtil;
import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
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
    /** The order 2.6.3's HashMap iterated its keys in, which was the slot order of the GUI. */
    private static final List<Switch> GUI_ORDER = List.of(Switch.FLIGHT,Switch.COLLISION,Switch.SIGNS,Switch.PRIVATE,
            Switch.TELEPORT,Switch.THROWABLE,Switch.SAVE,Switch.INVISIBLE,Switch.SPECTATE,Switch.GLOW,Switch.WARP,
            Switch.POINTS);
    private final List<Switch> allToggle = Arrays.asList(Switch.FLIGHT,Switch.TELEPORT,Switch.PRIVATE,Switch.WARP,
                                                         Switch.SPECTATE,Switch.GLOW,Switch.COLLISION);

    private boolean managerOnlineLastTime = true; //for cleanup task

    private gameWinHighscore winHighscore;

    /** Owns this game's listeners and tasks. Closed when the game ends. */
    private final GameLifecycle lifecycle = new GameLifecycle(MiniGamesPlugin.getPluginInstance());
    private boolean ended = false;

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
            gameWinHighscore winHighscore = new gameWinHighscore();
            this.winHighscore = winHighscore;
            manager.setScoreboard(getBoard().getScoreboard());
            lifecycle.repeat(() -> {
                if(!getManager().isOnline()) {
                    if(!managerOnlineLastTime) {
                        end(null);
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

    public boolean hasEnded() {
        return ended;
    }

    /** Ends the game. Subclasses that add work check {@link #hasEnded()} first, so a second call does nothing. */
    public void end(Player sender) {
        if(ended) return;
        ended = true;
        sendGameEndMessage(sender);
        for(Player player: getOnlinePlayers()) {
            removePlayer(player);
        }
        // players who are offline now: their snapshot waits for their next join
        for(UUID player: new ArrayList<>(players)) {
            MiniGamesPlugin.getPluginInstance().snapshots().restoreOrOwe(player);
        }
        PluginData.removeGame(this);
        lifecycle.close();
        board.cancelTimers();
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
                    String message = PluginData.getMessageUtil().INFO + text;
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
     * player leaves. Armour is always recorded. Games with hotbar items override it.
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
            }
            // the player is out of the game, so its game mode and flight rules no longer apply
            MiniGamesPlugin.getPluginInstance().snapshots().restoreOrOwe(player.getUniqueId());
        }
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

    public void openGUI_Switchables(Player player){
        int size = (Switch.values().length / 9) * 9 + 18;
        SwitchablesHolder holder = new SwitchablesHolder(this);
        Inventory inv = Bukkit.createInventory(holder,size,SWITCH_INV_NAME);
        holder.inventory = inv;
        int i = 0;
        for(Switch sw : GUI_ORDER){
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
                meta.setDisplayName(sw.key());
                switchItem.setItemMeta(meta);
                holder.slots.put(i,sw);
                inv.setItem(i++,switchItem);
            }
        }
        ItemStack close = new ItemStack(Material.SLIME_BALL);
        ItemMeta meta = close.getItemMeta();
        meta.setDisplayName("Close");
        close.setItemMeta(meta);
        inv.setItem(size-5,close);

        player.openInventory(inv);
    }

    public void onClick(InventoryClickEvent event){
        if(!(event.getInventory().getHolder() instanceof SwitchablesHolder holder) || holder.game != this) return;
        Player player = (Player) event.getWhoClicked();
        ItemStack current = event.getCurrentItem();
        ClickType click = event.getClick();
        if(current == null) return;
        event.setCancelled(true);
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
        if(!isPrivat()) {
            sendAnnounceGameMessage();
        }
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
    
    protected void sendAnnounceGameMessage() {
        Plugin connectPlugin = Bukkit.getPluginManager().getPlugin("MCME-Connect");
        Player player = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if(player !=null && connectPlugin != null && connectPlugin.isEnabled()) {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Message");
            out.writeUTF("ALL");
            String message = PluginData.getMessageUtil().STRESSED+manager.getName()
                    + PluginData.getMessageUtil().INFO+" started a new "
                    + PluginData.getMessageUtil().STRESSED+getType().toString()
                    + PluginData.getMessageUtil().INFO+" game. "
                    + "To play that game, type in chat: "
                    + PluginData.getMessageUtil().STRESSED+"/game join "+getName()
                    +  PluginData.getMessageUtil().INFO+" (If you are at another world you need to first do "
                    +  PluginData.getMessageUtil().STRESSED+"/"+player.getWorld().getName()+ PluginData.getMessageUtil().INFO+")";
            out.writeUTF(message);
            player.sendPluginMessage(MiniGamesPlugin.getPluginInstance(), "BungeeCord", out.toByteArray());
            Logger.getGlobal().info("Bungee Broadcast sent! "+message);
        } else {
            Messages messages = MiniGamesPlugin.getPluginInstance().messages();
            messages.broadcast(messages.clickable(Component.text()
                    .append(messages.stressed(manager.getName()))
                    .append(Component.text(" started a new "))
                    .append(messages.stressed(getType().toString()))
                    .append(Component.text(" game. To play that game, "))
                    .append(messages.stressed("click here "))
                    .append(Component.text("or type in chat: /game join " + getName())).build(), "/game join " + getName()));
        }
        DiscordUtil.sendGameStart(this);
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

    public gameWinHighscore getWinHighscore(){
        return winHighscore;
    }

    public GameScoreboard getBoard() {
        return board;
    }

    public BossBar getBossBar(){return bar;}
}
