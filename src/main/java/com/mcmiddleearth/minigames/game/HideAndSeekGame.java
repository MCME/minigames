/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.scoreboard.HideAndSeekGameScoreboard;
import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Bukkit;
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
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hide and Seek (games.md §3.1). {@code /game hide} starts a round: one seeker is caged near the warp for the hiding
 * time while the others hide inside the radius, then the seeker has the seeking time to come within one block of
 * each hider.
 * <p>
 * The seeker and the hiders are kept by UUID (fix 1.14), so the rules apply to the player who rejoined, and a seeker
 * who was offline when they were chosen can seek. The game hands out no items, so its snapshots hold no hotbar
 * slots. What it changes on a player is put back by the snapshot (fix 1.16): the game mode, flight, the seeker's
 * speed and the silence of the hiders. The game leaves names alone, where 2.6.3 wiped nicknames at the end of a round
 * (R39). A {@code /game end} decides a running round before anybody is taken out, and a round whose last hiders left
 * the game gives the seeker no win (R43). Titles go out as Adventure titles with TitleUtil's times.
 *
 * @author Eriol_Eandur
 */
public class HideAndSeekGame extends AbstractGame implements Listener {

    /** TitleUtil's times, which 2.6.3's titles used. */
    private static final Title.Times TITLE_TIMES = Title.Times.times(Ticks.duration(20), Ticks.duration(80),
                                                                     Ticks.duration(20));

    private final int seekerCageRadius = 5;
    private final int defaultRadius = 10;
    private final int defaultSeekTimeSeconds = 300;
    private final int defaultHideTimeSeconds = 60;
    private final int revealDistance = 1;

    private int seekTime = defaultSeekTimeSeconds;
    private int hideTime = defaultHideTimeSeconds;
    private int radius;

    private boolean seeking = false;
    private boolean hiding = false;

    /** The seeker of this or the next round, or null. */
    private UUID seeker;
    /** The players who have not been found, in the order they hid. */
    private final Set<UUID> hidden = new LinkedHashSet<>();
    /** True when the last hiders of this round left the game or were kicked, so not all were found (R43). */
    private boolean hidersLeft = false;

    private BukkitTask seekTask, stopTask;

    private final BossBar bar;

    /** What the game does to the Dynmap map; a test replaces it to see the calls (Dynmap is absent in tests). */
    private MapVisibility map = MiniGamesPlugin.getPluginInstance().mapVisibility();

    void setMapVisibility(MapVisibility map) {
        this.map = map;
    }

    public HideAndSeekGame(Player manager, String name) {
        super(manager, name, GameType.HIDE_AND_SEEK, new HideAndSeekGameScoreboard());

        lifecycle().listen(this);

        setTeleportAllowed(false);
        setFlightAllowed(false);
        setGm2Forced(true);
        setCollision(true);
        setGlow(false);

        BossBar bar = getBossBar();
        bar.setTitle(barTitle(""));
        bar.setProgress(1.0);
        bar.setVisible(true);
        this.bar = bar;
    }

    /** The bar's title: "Hide and Seek" in yellow, with the phase after it. Bukkit's bar takes a § string (R31). */
    private static String barTitle(String phase) {
        return LegacyText.toSection(Component.text("Hide and Seek" + phase, NamedTextColor.YELLOW));
    }

    private static Messages messages() {
        return MiniGamesPlugin.getPluginInstance().messages();
    }

    private HideAndSeekGameScoreboard scoreboard() {
        return (HideAndSeekGameScoreboard) getBoard();
    }

    private static void showTitle(Player player, Component title, Component subtitle) {
        player.showTitle(Title.title(title, subtitle, TITLE_TIMES));
    }

    /** The game's team of players who don't see each other's name tags; the same one whatever board the player is on. */
    private Team noCollisionTeam() {
        return getBoard().getScoreboard().getTeam("noCollision");
    }

    public void hiding(int radius) {
        List<Player> online = getOnlinePlayers();
        if(seeker == null || Bukkit.getPlayer(seeker) == null) {
            if(online.isEmpty()) {
                return;
            }
            seeker = online.get(ThreadLocalRandom.current().nextInt(online.size())).getUniqueId();
        }
        if(radius>0) {
            this.radius = radius;
        }
        else {
            this.radius = defaultRadius;
        }
        this.hiding = true;
        this.seeking = false;
        this.hidersLeft = false;

        bar.setTitle(barTitle(": Hiding"));
        bar.setProgress(1.0);

        Player seekerPlayer = Bukkit.getPlayer(seeker);
        final PotionEffect effect = new PotionEffect(PotionEffectType.SPEED,
                                                    (hideTime+seekTime)*20, 3, false, true);
        seekerPlayer.addPotionEffect(effect);
        for(Player player : online) {
            if(!player.getUniqueId().equals(seeker)) {
                hidePlayer(player);
            }
        }
        scoreboard().startHiding(seekerPlayer.getName(), hideTime, bar, this);
        sendStartHideMessage(seekerPlayer);
        sendRadiusMessage();
        Location loc = getWarp().clone();
        loc.setPitch(80);
        forceTeleport(seekerPlayer,loc);
        seekTask = lifecycle().later(this::seeking, hideTime*20L);
    }

    public void seeking() {
        this.hiding = false;
        this.seeking = true;

        bar.setTitle(barTitle(": Seeking"));
        bar.setProgress(1.0);
        for(Player p : getOnlinePlayers()){
            bar.addPlayer(p);
        }
        for(UUID id : hidden) {
            Player player = Bukkit.getPlayer(id);
            if(player != null) {
                player.setSilent(true);
            }
        }
        scoreboard().startSeeking(seekTime, bar, this);

        sendStartSeekingMessage();
        stopTask = lifecycle().later(this::stop, seekTime*20L);
    }

    /**
     * Ends the round. Its titles go out and its wins are recorded only when a round is on (P61): a seeker chosen in
     * advance who leaves, is kicked or quits, or a {@code /game end} before any round, ended no round, where 2.6.3
     * gave that seeker a win for finding everybody.
     */
    public void stop() {
        if(seekTask!=null) {
            seekTask.cancel();
        }
        if(stopTask!=null) {
            stopTask.cancel();
        }
        bar.setTitle(barTitle(""));
        if(seeker != null && (hiding || seeking)) {
            sendStopSeekingMessage();
        }
        for(Player player : getOnlinePlayers()) {
            if(hidden.contains(player.getUniqueId())) {
                unhidePlayer(player);
            }
            // 2.6.3 reset the display name to the plain name here; names are left alone now (R39)
            forceTeleport(player,getWarp());
            //bar.removePlayer(player);
        }
        this.seeking = false;
        this.hiding = false;
        this.hidersLeft = false;
        Player onlineSeeker = seeker == null ? null : Bukkit.getPlayer(seeker);
        // A seeker who already left the game was given their own effects back by their snapshot: the speed they
        // have now is theirs.
        if(onlineSeeker!=null && isInGame(onlineSeeker)) {
            onlineSeeker.removePotionEffect(PotionEffectType.SPEED);
        }
        seeker = null;
        scoreboard().stop();
    }

    /**
     * Ends the game. On a {@code /game end}, a round still on is decided first, before anybody is taken out (R43): the
     * removals would otherwise empty the hidden list and give the seeker, taken out last, a win for finding nobody.
     * The hiders still hidden win, as at a timeout; 2.6.3's hidden list kept the hiders taken out, so the seeker never
     * won here. A server stop or the manager going offline closes the round without a result, and drops a seeker
     * chosen for the next round, so nobody wins (R45).
     */
    @Override
    public void end(Player sender) {
        if(hasEnded()) return;
        if(endReason() != EndReason.COMMAND) {
            closeRound();
        } else if(hiding || seeking) {
            stop();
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
        for(Player player : getOnlinePlayers()) {
            if(hidden.contains(player.getUniqueId())) {
                unhidePlayer(player);
            }
        }
        hidden.clear();
        this.seeking = false;
        this.hiding = false;
        this.hidersLeft = false;
        seeker = null;
        scoreboard().stop();
    }

    private void hidePlayer(Player player) {
        hidden.add(player.getUniqueId());
        map.hide(player);
        Team team = noCollisionTeam();
        team.addEntry(player.getName());
    }

    private void unhidePlayer(Player player) {
        hidden.remove(player.getUniqueId());
        Team team = noCollisionTeam();
        team.removeEntry(player.getName());
        map.show(player);
        player.setSilent(false);
    }

    private void revealPlayer(Player player) {
        unhidePlayer(player);
        scoreboard().locatePlayer();
        if(hidden.isEmpty()) {
            stop();
        }
    }

    @Override
    public void addPlayer(Player player) {
        super.addPlayer(player);
        forceTeleport(player,getWarp());
        bar.addPlayer(player);
    }

    @Override
    public void removePlayer(OfflinePlayer player) {
        super.removePlayer(player);
        Player online = Bukkit.getPlayer(player.getUniqueId());
        if(online != null){
            bar.removePlayer(online);
        }
        // a hider who is out of the game is no longer hidden, so the seeker can still win the round
        if(hidden.contains(player.getUniqueId())) {
            hidden.remove(player.getUniqueId());
            if(online != null) {
                noCollisionTeam().removeEntry(online.getName());
                map.show(online);
            }
            // the last ones hidden left rather than being found: the seeker can't win this round any more (R43)
            if(hidden.isEmpty() && (hiding || seeking)) {
                hidersLeft = true;
            }
        }
        if(player.getUniqueId().equals(seeker)) {
            stop();
        }
    }

    public void setSeeker(OfflinePlayer player) {
        seeker = player.getUniqueId();
        scoreboard().setSeeker(player.getName());
    }

    private boolean isHidden(Player player) {
        return hidden.contains(player.getUniqueId());
    }

    /** True when the player is the seeker of this round, or of the next one. */
    public boolean isSeeker(UUID player) {
        return player.equals(seeker);
    }

    /** True when the player has not been found yet. */
    public boolean isHiddenPlayer(UUID player) {
        return hidden.contains(player);
    }

    @Override
    public void playerLeaveServer(PlayerQuitEvent event) {
        super.playerLeaveServer(event);
        Player player = event.getPlayer();
        if(isHidden(player)) {
            revealPlayer(player);
        }
        if(isSeeker(player.getUniqueId())) {
            sendSeekerLeavingMessage(player);
            stop();
        }
    }

    @Override
    public int allowedRadius(Player player) {
        if(seeking) {
            return Math.abs(radius);
        }
        if(hiding && seeker != null && isSeeker(player.getUniqueId())) {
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
        if(!isSeeker(mover.getUniqueId())) {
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
                    sendPlayerFoundMessage(mover, found);
                    revealPlayer(found);
                }
            }
        }
    }

    /** True when the player is the seeker or has not been found. */
    private boolean isInRound(Player player) {
        return !hidden.isEmpty() && seeker != null
                && (hidden.contains(player.getUniqueId()) || seeker.equals(player.getUniqueId()));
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

    @Override
    public boolean joinAllowed() {
        return isAnnounced() && !(hiding || seeking);
    }

    @Override
    public String getGameChatTag(Player player) {
        if(isSeeker(player.getUniqueId())) {
            return LegacyText.toSection(Component.text("<Seeker ", NamedTextColor.GOLD));
        }
        else {
            return super.getGameChatTag(player);
        }
    }

    public boolean teleportToManager(Player manager, OfflinePlayer player) {
        Player online = Bukkit.getPlayer(player.getUniqueId());
        if (online != null) {
            if (isInGame(online.getUniqueId())) {
                forceTeleport(online, manager.getLocation());
                return true;
            } else {
                sendPlayerNotInGame(manager);
                return false;
            }
        } else {
            sendPlayerNotOnline(manager);
            return false;
        }
    }

    public void teleportToWarp(Player player) {
        player.teleport(getWarp(), TeleportCause_FORCE);
    }

    private void sendStartHideMessage(Player seekerPlayer) {
        showTitle(seekerPlayer, Component.text(" FREEZE!!!", NamedTextColor.BLUE),
                  Component.text(" Wait for other players to hide."));
        for(Player player : getOnlinePlayers()) {
            if(!player.getUniqueId().equals(seeker)) {
                showTitle(player, Component.text(" HIDE!!!", NamedTextColor.YELLOW), Component.text(" "));
            }
        }
    }

    public void sendRadiusMessage(){
        for(Player player : getOnlinePlayers()){
            messages().sendInfo(player, "The radius is "+ radius);
        }
    }

    private void sendStartSeekingMessage() {
        Player seekerPlayer = seeker == null ? null : Bukkit.getPlayer(seeker);
        if(seekerPlayer != null) {
            showTitle(seekerPlayer, Component.text(" SEEK!!!", NamedTextColor.YELLOW),
                      Component.text(" Try to find the other players."));
        }
        for(Player player : getOnlinePlayers()) {
            if(!player.getUniqueId().equals(seeker)) {
                showTitle(player, Component.text(" FREEZE!!!", NamedTextColor.BLUE),
                          Component.text(seekerName() + " is seeking you."));
            }
        }
    }

    /** The seeker's name, whether they are online or not. */
    private String seekerName() {
        OfflinePlayer player = Bukkit.getOfflinePlayer(seeker);
        return player.getName() == null ? "" : player.getName();
    }

    private void sendStopSeekingMessage() {
        Player seekerPlayer = Bukkit.getPlayer(seeker);
        String seekerName = seekerName();
        // nobody hidden is left; but when the last ones left the game, the seeker did not find them (R43)
        boolean foundAll = hidden.isEmpty() && !hidersLeft;
        if(foundAll) {
            if(seekerPlayer != null) {
                showTitle(seekerPlayer, Component.text("YOU WON", NamedTextColor.GOLD),
                          Component.text("You found all players."));
            }
            getWinHighscore().setSeekWin(seeker);
        }
        else if(seekerPlayer != null) {
            showTitle(seekerPlayer, Component.text("GAME OVER", NamedTextColor.BLUE),
                      Component.text("You found not all players."));
        }
        for(Player player : getOnlinePlayers()) {
            if(!player.getUniqueId().equals(seeker)) {
                if(foundAll) {
                    showTitle(player, Component.text("GAME OVER", NamedTextColor.BLUE),
                              Component.text(seekerName+" found all players."));
                }
                else if (isHidden(player)) {
                    showTitle(player, Component.text("YOU WON", NamedTextColor.GOLD),
                              Component.text(seekerName+" found you not."));
                    getWinHighscore().setHideWin(player.getUniqueId());
                }
                else {
                    showTitle(player, Component.text("GAME OVER", NamedTextColor.BLUE),
                              Component.text(seekerName+" found you but not all players."));
                }
            }
        }
    }

    private void sendSeekerLeavingMessage(Player player) {
        GameChatUtil.sendAllInfoMessage(player, this, "The seeker left.");
    }

    private void sendPlayerFoundMessage(Player seekerPlayer, Player found) {
        messages().sendInfo(found, seekerPlayer.getName() +" found you.");
        messages().sendInfo(seekerPlayer, "You found "+ found.getName() + ".");
        found.playEffect(found.getLocation(),Effect.BLAZE_SHOOT,0);
        seekerPlayer.playEffect(seekerPlayer.getLocation(),Effect.DISPENSER_DISPENSE,0);
    }

    public void sendHiddenList(Player player){
        List<String> names = new ArrayList<>();
        for(UUID id : hidden){
            OfflinePlayer hiddenPlayer = Bukkit.getOfflinePlayer(id);
            names.add(hiddenPlayer.getName());
        }
        messages().sendInfo(player, "These are the still hidden players:");
        messages().sendInfo(player, names.toString());
    }

    public void setSeekTime(int seekTime) {
        this.seekTime = seekTime;
    }

    public void setRadius(int radius){ this.radius = radius; }

    public void setHideTime(int hideTime) {
        this.hideTime = hideTime;
    }

    public boolean isSeeking() {
        return seeking;
    }

    public boolean isHiding() {
        return hiding;
    }

    /** The seeker of this round, or of the next one, or null. */
    public OfflinePlayer getSeeker() {
        return seeker == null ? null : Bukkit.getOfflinePlayer(seeker);
    }

    private void sendPlayerNotInGame(Player player) {
        messages().sendInfo(player, "You can´t teleport this player, he is not part of your game.");
    }

    private void sendPlayerNotOnline(Player player) {
        messages().sendInfo(player, "You can´t teleport this player, he is not online.");
    }
}
