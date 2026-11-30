/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.core.HandedOutItems;
import com.mcmiddleearth.minigames.data.HighscoreStore;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.raceCheckpoint.Checkpoint;
import com.mcmiddleearth.minigames.raceCheckpoint.CheckpointManager;
import com.mcmiddleearth.minigames.scoreboard.RaceGameScoreboard;
import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import net.kyori.adventure.util.Ticks;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A race (games.md §3.3). The manager sets a start, checkpoints and a finish, each of which places a marker in the
 * world, or loads them from a race file. {@code /game start} cages the racers on the start and counts down from 10;
 * from GO the race clock counts seconds, checkpoints count only in order, and the first finisher wins.
 * <p>
 * Racers are kept by UUID (fix 1.14). Everything a race changes on a player is put back by the player's snapshot
 * (fix 1.16): the elytra moved off the chest is recorded with it when taken and comes back with it, the invisibility
 * comes back with the effects, and the compass and the plain elytra the race hands out are marked and taken back. The
 * helmet taken at the start is held by the race and given back at the finish or when the racer leaves, as it was
 * when taken; the snapshot puts back no other armour (R51). Titles go out as Adventure titles with TitleUtil's times.
 *
 * @author Eriol_Eandur
 */
public class RaceGame extends AbstractGame {
    
    private static final UUID GAME_MASTER = UUID.fromString("b8d1ce5c-2b38-428c-9bb8-c8ee6ad58c4b");
    /** R37: refused raceset and loadrace. */
    public static final String AREA_IN_USE = "Another race is using this area. Wait until it has ended.";
    /** TitleUtil's times, which 2.6.3's titles used unless they named their own. */
    private static final Title.Times TITLE_TIMES = times(20, 80, 20);

    private final CheckpointManager checkpointManager = new CheckpointManager(getName());

    /** The plugin this game runs in. */
    private final MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();

    private boolean started = false;
    private boolean steady = false;
    private int finished = 0;
    private boolean autoShow = true;
    private int timer = 10;
    
    private BukkitTask goTask;
    
    /** True from {@code /game start} until its steady begins: the start timer is still counting down. */
    private boolean startPending = false;

    private List<Location> cageLocations = new ArrayList<>();
    
    private final Map<UUID,Integer> nextCheckpoints = new HashMap<>();

    /** Helmets taken at the start while the invisible switch is on, given back at the finish. */
    private final Map<UUID,ItemStack> takenHelmets = new HashMap<>();

    /** Where /game tpcp takes each racer: the last checkpoint they reached, or the warp. */
    private final Map<UUID,Location> savePoints = new HashMap<>();

    /** The racers who still have their one /game tpcp. */
    private final Set<UUID> savesLeft = new HashSet<>();

    private String raceName = "temporaryRace";

    /** The race in racetime.yml whose times this game keeps: the race name when /game ready ran. */
    private String timesRace;
    
    public RaceGame(Player manager, String name) {
        super(manager, name, GameType.RACE, new RaceGameScoreboard());
        setFlightAllowed(false);
        setTeleportAllowed(false);
        setGm2Forced(true);
        setCollision(false);
        setGlow(false);
        board().init(this);
    }

    /** Called by /game ready: adds the race to racetime.yml if it is new, and shows its record on the start board. */
    public void setHighscore(){
        timesRace = raceName;
        store().addRace(timesRace, getManager().getUniqueId());
        HighscoreStore.RaceRecord record = store().raceRecord(timesRace);
        OfflinePlayer holder = Bukkit.getOfflinePlayer(UUID.fromString(record.holder()));
        board().addHighscore(holder.getName(), record.seconds());
    }

    public void resetHighscore(Player player){
        store().resetRace(timesRace, player.getUniqueId());
        sendReset(player);
    }

    public void getStats(Player player){
        int pb = store().racePersonalBest(timesRace, player.getUniqueId());
        sendPB(player,pb);
        Map<String,Object> top5 = store().raceTopFive(timesRace);
        sendTop5(player,String.valueOf(top5));
    }

    @Override
    public void playerMove(PlayerMoveEvent event) {
        if(started) {
            Player player = event.getPlayer();
            UUID id = player.getUniqueId();
            if(checkpointManager.getFinish().isCheckLocation(player.getLocation())
                    && getNextCheckpoint(id)==checkpointManager.getCheckpoints().size()+1) {
                incrementCheckpoint(id);
                player.playEffect(checkpointManager.getFinish().getLocation(),Effect.DISPENSER_DISPENSE,0);
                if(autoShow) {
                    board().showFinish();
                }
                board().finish(player.getName());
                finished ++;
                player.showTitle(Title.title(Component.text("FINISH", NamedTextColor.GOLD),
                                             Component.text("You are placed "+getPlace()+"."), TITLE_TIMES));
                int currentTime = board().getTime(player.getName());
                if(finished==1) {
                    HighscoreStore.RaceRecord record = store().raceRecord(timesRace);
                    getWinHighscore().setRaceWin(id);
                    Component winner = Component.text(player.getName(), NamedTextColor.BLUE);
                    if(record.seconds() > currentTime){
                        showTitleToAll(player, winner, Component.text("broke the record of the race and won."),
                                       TITLE_TIMES);
                        newRecord(player);
                        store().setRaceRecord(timesRace, id, currentTime);
                    }else{
                        showTitleToAll(player, winner, Component.text("won the race."), TITLE_TIMES);
                    }
                }
                if(getInvisible()) {
                    player.removePotionEffect(PotionEffectType.INVISIBILITY);
                    ItemStack helmet = takenHelmets.remove(id);
                    if(helmet != null) {
                        putHelmetBack(player, helmet);
                    }
                }
                int pb = store().racePersonalBest(timesRace, id);
                if(currentTime < pb){
                    store().setRacePersonalBest(timesRace, id, currentTime);
                    sendNewPB(player,currentTime);
                }
            }
            for(Checkpoint check:checkpointManager.getCheckpoints()) {
                int checkId = checkpointManager.getId(check);
                if(check.isCheckLocation(player.getLocation())
                        && checkId == getNextCheckpoint(id)) {
                    savePoints.replace(id, player.getLocation());
                    incrementCheckpoint(id);
                    messages().sendInfo(player,"You reached checkpoint "+checkId+".");
                    player.playEffect(check.getLocation(),Effect.DISPENSER_DISPENSE,0);
                    if(autoShow) {
                        board().showCheckpoint(checkId);
                    }
                    board().chechpointReached(player.getName(), checkId);

                    //Check what happens when last checkpoint is reached
                    LinkedList<Checkpoint> length_check = checkpointManager.getCheckpoints();
                    if(length_check.size() > checkId) {
                        Checkpoint check_compass = checkpointManager.getCheckpoint(checkId + 1);
                        player.setCompassTarget(check_compass.getLocation());
                    } else {
                        Checkpoint finish = checkpointManager.getFinish();
                        player.setCompassTarget(finish.getLocation());
                    }
                }
            }
        }else{   //That people don´t run away before the start
            super.playerMove(event);
        }
    }

    @Override
    public int allowedRadius(Player player){
        return 10;
    }

    private String getPlace() {
        if((finished % 10)==1) {
            return finished+"st";
        }
        if((finished % 10)==2) {
            return finished+"nd";
        }
        if((finished % 10)==3) {
            return finished+"rd";
        }
        return finished+"th";
    }

    /**
     * Joins the race. The snapshot is taken first (in {@code super.addPlayer}), so it holds the player as they came.
     * A worn elytra is taken off the chest and recorded with the snapshot, which gives it back (R51), and a plain one
     * is put into the inventory; a compass is added. The plain elytra and the compass are marked as handed out.
     */
    @Override
    public void addPlayer(Player player) {
        super.addPlayer(player);
        UUID id = player.getUniqueId();
        if(timesRace != null) {
            store().racePersonalBest(timesRace, id);   // writes MAX_VALUE for a new racer, as 2.6.3 did
        }
        forceTeleport(player,getWarp());
        board().addPlayer(player.getName());
        if(savesLeft.add(id)) {   //That it doesnt bug when a Player joins, leaves and joins again
            savePoints.put(id,getWarp());
        }

        ItemStack chestplate = player.getInventory().getChestplate();
        if(chestplate != null && chestplate.getType() == Material.ELYTRA) {
            plugin.snapshots().tookArmour(id, EquipmentSlot.CHEST, chestplate);
            player.getInventory().setChestplate(null);
            player.getInventory().addItem(HandedOutItems.mark(new ItemStack(Material.ELYTRA)));
            sendElytraRemoved(player);
        }
        player.getInventory().addItem(HandedOutItems.mark(new ItemStack(Material.COMPASS,1)));
    }

    /**
     * Leaves the race. A helmet taken at the start goes back on first, as it was when taken (R36, R51), and whatever
     * the racer wears by then moves into the inventory, so it is never lost. Then the snapshot gives the player back
     * the elytra taken at join, their effects and compass target, and takes back the items the race handed out. It
     * puts back no other armour, so a piece the racer stored elsewhere during the race is not doubled. A racer who
     * leaves during the countdown also stops seeing the cage.
     */
    @Override
    public void removePlayer(OfflinePlayer player) {
        boolean racer = isInGame(player);
        UUID id = player.getUniqueId();
        Player online = Bukkit.getPlayer(id);
        if(racer && online != null) {
            ItemStack helmet = takenHelmets.remove(id);
            if(helmet != null) {
                putHelmetBack(online, helmet);
            }
        }
        super.removePlayer(player);   // a racer who is offline: see oweToAbsent
        takenHelmets.remove(id);
        savesLeft.remove(id);
        savePoints.remove(id);
        if(racer && steady && online != null) {
            showCage(online, false);
        }
    }

    /**
     * A racer who is offline when they are kicked or the race ends: the helmet taken at the start is owed with their
     * snapshot, and goes back on the head when they next join, just before the snapshot is restored, as it would
     * have on leaving; what they wear by then moves into the inventory (R35 f). The earlier code dropped it with the
     * game.
     */
    @Override
    protected void oweToAbsent(UUID player) {
        ItemStack helmet = takenHelmets.remove(player);
        if(helmet != null) {
            plugin.snapshots().oweBeforeRestore(player, rejoined -> putHelmetBack(rejoined, helmet));
        }
    }

    /**
     * Puts the helmet taken at the start back on the head, at the finish and on leaving. Whatever the racer wears by
     * then (their own: the race marks no helmet) moves into the inventory, so nothing is deleted.
     */
    private static void putHelmetBack(Player player, ItemStack helmet) {
        ItemStack worn = player.getInventory().getHelmet();
        player.getInventory().setHelmet(helmet);
        if(worn != null && !worn.getType().isAir()) {
            store(player, worn);
        }
    }

    /** Into the inventory, or at the player's feet when it is full. */
    private static void store(Player player, ItemStack item) {
        for(ItemStack left : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItem(player.getLocation(), left);
        }
    }

    @Override
    public void end(Player player) {
        if(hasEnded()) return;
        checkpointManager.deleteCheckpoints();
        if(steady) {
            cagePlayer(false);
            steady = false;
        }
        super.end(player);
    }
    
    @Override
    public boolean joinAllowed() {
        return super.joinAllowed() && !started;
    }
    
    @Override
    public void playerTeleport(PlayerTeleportEvent event) {
        super.playerTeleport(event);
        if(started && event.getCause().equals(TeleportCause_WARP)) {
            event.setCancelled(true);
        }
    }
    
    /**
     * {@code /game start}: the start timer's countdown, then {@link #steady()} when it ends. Until then the start is
     * pending, and a second {@code /game start} is refused (R52).
     */
    public void start() {
        startCountdown();
        startPending = runLater(() -> {
            startPending = false;
            steady();
        }, 20L * startTimer() + 1) != null;
    }

    /** True from {@code /game start} until its steady begins. */
    public boolean isStartPending() {
        return startPending;
    }

    /**
     * Cages the racers on the start and counts down from 10 to GO. A GO countdown that is still running from an
     * earlier steady is cancelled first, and the countdown cancels its own task at GO (I1): one cancelled through the
     * field, which a second steady overwrote, left the first one firing GO every second for the rest of the game.
     */
    public void steady() {
        steady = true;
        started = true;
        if(getInvisible()) {
            for (Player player : getOnlinePlayers()) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 15));
                ItemStack helmet = player.getInventory().getHelmet();
                // Paper returns an empty item for no helmet, where 1.18 returned null
                if(helmet != null && !helmet.getType().isAir()) {
                    player.getInventory().setHelmet(null);
                    if(takenHelmets.putIfAbsent(player.getUniqueId(),helmet) != null) {
                        // a second start (after /game stop) never replaces the helmet held from the first
                        store(player, helmet);
                    }
                    sendHelmetRemoved(player);
                }
            }
        }
        resetNextCheckpoints();
        cageLocations = getCageLocations(checkpointManager.getStart());
        cagePlayer(true);
        showTitleToAll(null, Component.text("start in", NamedTextColor.RED), Component.empty(), times(20,300,0));
        timer = 11;
        if(goTask != null) {
            goTask.cancel();
        }
        AtomicReference<BukkitTask> self = new AtomicReference<>();
        goTask = lifecycle().repeat(() -> {
            if(timer>1) {
                timer--;
                showSubtitleToAll(Component.text(timer+""), times(0,300,0));
            }
            else {
                self.get().cancel();
                showTitleToAll(null, Component.text("GO", NamedTextColor.GREEN), Component.empty(), times(0,30,60));
                go();
            }
        }, 20, 20);
        self.set(goTask);
    }
    
    public void go() {
        steady = false;
        cagePlayer(false);
        board().startRace();
    }
    
    public void stop() {
        if(goTask!= null) {
            goTask.cancel();
        }
        if(steady) cagePlayer(false);
        started = false;
        steady = false;
        finished = 0;
        board().stopRace();
    }

    public void TpToStart(Player player){
        if (!started) {
            Checkpoint start = checkpointManager.getStart();
            Location teleportLoc = start.getLocation();
            forceTeleport(player,teleportLoc);
            setWarp(teleportLoc);
        }
    }

    public void tp_Save(Player player) {
        if (getTPSave()) {
            UUID id = player.getUniqueId();
            if (savesLeft.contains(id)) {
                if (savePoints.containsKey(id)) {
                    forceTeleport(player, savePoints.get(id));
                    savesLeft.remove(id);
                }
            } else {
                sendNoSaveLeft(player);
            }
        } else {
            sendNotAllowed(player);
        }
    }

    private void cagePlayer(boolean cage) {
        Checkpoint start = checkpointManager.getStart();
        List<Location> checkList = start.getCheckLocList();
        if(!cageLocations.isEmpty()) {
            ListIterator<Location> listIterator = checkList.listIterator();
            for(Player player: getOnlinePlayers()) {
                if(cage) {
                    Location teleportLoc = listIterator.next();
                    teleportLoc.setX(teleportLoc.getBlockX()+0.5);
                    teleportLoc.setY(teleportLoc.getBlockY()+0.5);
                    teleportLoc.setZ(teleportLoc.getBlockZ()+0.5);
                    teleportLoc.setYaw(start.getLocation().getYaw());
                    forceTeleport(player,teleportLoc);
                }
                showCage(player, cage);
                if(!listIterator.hasNext()) {
                    listIterator=checkList.listIterator();
                }
                listIterator.next();
                if(!listIterator.hasNext()) {
                    listIterator=checkList.listIterator();
                }


                if(checkpointManager.getCheckpoints().size() < 1){
                    Checkpoint finish = checkpointManager.getFinish();
                    player.setCompassTarget(finish.getLocation());
                }else{
                    Checkpoint first = checkpointManager.getCheckpoint(1);
                    player.setCompassTarget(first.getLocation());
                }


            }
        }
    }

    /** Sends the cage to the player's client (barrier where passable, else bedrock), or the real blocks again. */
    private void showCage(Player player, boolean cage) {
        for(Location loc: cageLocations) {
            BlockData blockData;
            if(cage) {
                if(loc.getBlock().isPassable()) {
                    blockData=Material.BARRIER.createBlockData();
                }
                else {
                    blockData=Material.BEDROCK.createBlockData();
                }
            }
            else {
                blockData=loc.getBlock().getBlockData();
            }
            player.sendBlockChange(loc, blockData);
        }
    }

    private List<Location> getCageLocations(Checkpoint check) {
        List<Location> blockLocations = new ArrayList<>();
        List<Location> checkLocs = check.getCheckLocList();
        for(Location loc : checkLocs) {
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 0,-1, 0).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 0, 2, 0).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative(-1, 0, 0).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 1, 0, 0).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 0, 0,-1).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 0, 0, 1).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative(-1, 1, 0).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 1, 1, 0).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 0, 1,-1).getLocation());
            check.addIfNotInMarker(blockLocations, loc.getBlock().getRelative( 0, 1, 1).getLocation());
        }
        return blockLocations;
    }
    
    public void showStart() {
        autoShow = false;
        board().showStart();
    }
    public void showFinish() {
        autoShow = false;
        board().showFinish();
    }
    public void showCheckpoint(int checkId) {
        autoShow = false;
        board().showCheckpoint(checkId);
    }
    
    public void showAuto() {
        autoShow = true;
    }
    
    private void resetNextCheckpoints() {
        nextCheckpoints.clear();
        for(UUID player: getPlayers()) {
            nextCheckpoints.put(player, 1);
        }
    }
    
    private int getNextCheckpoint(UUID player) {
        return nextCheckpoints.computeIfAbsent(player, p -> 1);
    }
    
    private void incrementCheckpoint(UUID player) {
        nextCheckpoints.merge(player, 2, (next, ignored) -> next + 1);
    }
    
    public boolean playerRacing() {
        for(Player player: getOnlinePlayers()) {
            if(getNextCheckpoint(player.getUniqueId())<checkpointManager.getCheckpoints().size()+2) {
                return true;
            }
        }
        return false;
    }
    
    @Override
    public String getGameChatTag(Player player) {
        if(player.getUniqueId().equals(GAME_MASTER))
            return LegacyText.toSection(Component.text("<Game Master ", NamedTextColor.DARK_RED));
        if(PluginData.isManager(player)) {
            return LegacyText.toSection(Component.text("<Manager ", NamedTextColor.DARK_AQUA));
        }
        else {
            return LegacyText.toSection(Component.text("<Racer: ", NamedTextColor.BLUE));
        }
    }
    
    /**
     * True when the location is within {@link CheckpointManager#FAR_DISTANCE} of a checkpoint of another live race
     * game in the same world (R37). A marker placed there would capture that race's marker in its restore data, and
     * whichever game ended last would write it back for good.
     */
    public boolean nearAnotherRace(Location loc) {
        for(AbstractGame game : plugin.games().all()) {
            if(game != this && game instanceof RaceGame other && !other.hasEnded()
                    && CheckpointManager.nearAny(loc, other.getCheckpointManager().locations())) {
                return true;
            }
        }
        return false;
    }

    public boolean hasStart() {
        return checkpointManager.getStart()!=null;
    }
    public boolean hasFinish() {
        return checkpointManager.getFinish()!=null;
    }

    public CheckpointManager getCheckpointManager() {
        return checkpointManager;
    }

    public boolean isStarted() {
        return started;
    }

    public boolean isSteady() {
        return steady;
    }

    private static Title.Times times(int fadeIn, int stay, int fadeOut) {
        return Title.Times.times(Ticks.duration(fadeIn), Ticks.duration(stay), Ticks.duration(fadeOut));
    }

    /** A title to every racer online but one ({@code except}, which may be null), as TitleUtil's showTitleAll. */
    private void showTitleToAll(Player except, Component title, Component subtitle, Title.Times times) {
        Title shown = Title.title(title, subtitle, times);
        for(Player player : getOnlinePlayers()) {
            if(except == null || !player.getUniqueId().equals(except.getUniqueId())) {
                player.showTitle(shown);
            }
        }
    }

    /** The times and a new subtitle, but no title: the title on screen stays, as 2.6.3's countdown did. */
    private void showSubtitleToAll(Component subtitle, Title.Times times) {
        for(Player player : getOnlinePlayers()) {
            player.sendTitlePart(TitlePart.TIMES, times);
            player.sendTitlePart(TitlePart.SUBTITLE, subtitle);
        }
    }

    private RaceGameScoreboard board() {
        return (RaceGameScoreboard) getBoard();
    }

    private HighscoreStore store() {
        return plugin.highscores();
    }

    private Messages messages() {
        return plugin.messages();
    }

    private void sendNoSaveLeft(Player player) {
        messages().sendError(player, "You don´t have a save left.");
    }

    private void sendHelmetRemoved(Player player) {
        messages().sendInfo(player, "You will get your helmet back after the race.");
    }

    private void sendElytraRemoved(Player player) {
        messages().sendInfo(player, "The elytra was put into your inventory.");
    }

    private void sendNotAllowed(Player player) {
        messages().sendError(player, "This is not allowed.");
    }

    private void sendNewPB(Player player, Integer PB){
        player.playEffect(player.getLocation(),Effect.FIREWORK_SHOOT,2);
        messages().sendInfo(player, "You got a new personal best with "+PB);
    }

    private void sendPB(Player player, Integer PB){
        messages().sendInfo(player, "Your personal best for this race is "+PB);
    }

    private void sendTop5(Player player, String top5){
        messages().sendInfo(player, "These are the Top 5 "+top5);
    }

    private void newRecord(Player player){
        messages().sendInfo(player,"You broke the record of the race.");
    }

    private void sendReset(Player player){
        messages().sendInfo(player,"Record of the race was reset.");
    }

    public void setRaceName(String name){
        this.raceName = name;
    }

    public String getRaceName(){
        return this.raceName;
    }
}
