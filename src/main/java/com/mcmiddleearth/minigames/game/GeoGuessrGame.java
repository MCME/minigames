package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.conversation.geoguessr.GeoGuessrConversation;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrAreas;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrBlacklist;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrSigns;
import com.mcmiddleearth.minigames.geoGuessr.WarpNames;
import com.mcmiddleearth.minigames.geoGuessr.WarpPoint;
import com.mcmiddleearth.minigames.geoGuessr.WarpSource;
import com.mcmiddleearth.minigames.scoreboard.GeoGuessrGameScoreboard;
import com.mcmiddleearth.pluginutil.DynmapUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import com.mcmiddleearth.pluginutil.TitleUtil;
import com.mcmiddleearth.pluginutil.message.FancyMessage;
import com.mcmiddleearth.pluginutil.message.MessageType;
import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.conversations.Conversation;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

import org.bukkit.event.player.PlayerMoveEvent;

import static com.mcmiddleearth.minigames.data.PluginData.getGame;

/**
 *
 * @author Jubo
 */

public class GeoGuessrGame extends AbstractGame implements Listener {

    private final int defaultGuessTime = 30;
    private final int defaultRadius = 10;

    private int radius = defaultRadius;
    private int guessTime = defaultGuessTime;

    private boolean started = false;

    //private boolean signHide = true;

    private boolean first = false;

    //private boolean points_bool = true;

    public final List<Player> hiddenPlayer = new ArrayList<>();
    private final List<UUID> leaveMessaged = new ArrayList<>();

    private Location warp;

    private List<WarpPoint> loadedWarps = List.of();

    private List<WarpPoint> picked = new ArrayList<>();

    private boolean loadingWarps = false;

    private final int defaultRoundNumber = 5;

    private int roundNumber = defaultRoundNumber;

    private int row = roundNumber - 1;

    private int points = 10;
    private int first_points = 12;

    private final String defaultArea = "a";
    private String area = defaultArea;

    private final Map<Player,Conversation> playersInRound = new HashMap<>();

    private final World world;

    private GeoGuessrSigns signs;

    private GeoGuessrAreas geoArea;

    private BossBar bar;

    public GeoGuessrGame(Player manager, String name) {
        super(manager, name, GameType.GEO_GUESSR, new GeoGuessrGameScoreboard());
        lifecycle().listen(this);
        setTeleportAllowed(false);
        setFlightAllowed(false);
        setGm2Forced(true);
        setCollision(false);
        setGlow(false);
        sendReminder(manager);
        world = manager.getWorld();
        geoArea = new GeoGuessrAreas(area);
        GeoGuessrSigns signs = new GeoGuessrSigns();
        this.signs = signs;

        BossBar bar = getBossBar();
        bar.setTitle(ChatColor.YELLOW+"GeoGuessr");
        bar.setProgress(1.0);
        bar.setVisible(true);
        this.bar = bar;
    }

    public void setArea(String area){
        geoArea.setArea(area);
        this.area = area;
    }

    public void setRoundNumber(int roundNumber){
        ((GeoGuessrGameScoreboard)getBoard()).setRoundCount(roundNumber);
        this.roundNumber = roundNumber;
        this.row = roundNumber - 1;
    }

    /**
     * Restarts with freshly read warps. When none of them is usable nothing changes and false is returned, so the
     * game is never half restarted.
     */
    public boolean restartGame(List<WarpPoint> fresh){
        List<WarpPoint> old = loadedWarps;
        loadedWarps = List.copyOf(fresh);
        if(usableWarps(loadedWarps).isEmpty()) {
            loadedWarps = old;
            return false;
        }
        this.row = roundNumber - 1;
        ((GeoGuessrGameScoreboard)getBoard()).restart();
        getXWarps();
        this.signs = new GeoGuessrSigns();
        return true;
    }

    /** Folder from config.yml, resolved against the server's folder (the parent of the plugins folder). */
    private Path warpsFolder(MiniGamesPlugin plugin) {
        String configured = plugin.getConfig().getString("geoguessr.warps-folder", "plugins/MCME-Warps-Paper/warps");
        Path path = Path.of(configured);
        if(path.isAbsolute()) {
            return path;
        }
        return plugin.getDataFolder().getAbsoluteFile().toPath().getParent().getParent().resolve(path);
    }

    /**
     * Reads the warp files off the main thread, then runs {@code then} on the main thread (never from inside a
     * main-thread task). Returns false when a read is already under way. {@code then} is skipped when the plugin is
     * disabled, the game has ended or the manager is gone; a read error arrives as an empty list after a log line.
     */
    public boolean readWarps(Player manager, Consumer<List<WarpPoint>> then) {
        if(loadingWarps) {
            return false;
        }
        MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();
        loadingWarps = true;
        new WarpSource(plugin).load(warpsFolder(plugin), world.getName()).whenComplete((warps, error) -> {
            try {
                if(!plugin.isEnabled()) {
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    loadingWarps = false;
                    if(!plugin.isEnabled() || hasEnded() || !manager.isOnline()) {
                        return;
                    }
                    if(error != null) {
                        plugin.getLogger().warning("GeoGuessr could not read the warps: " + error);
                    }
                    then.accept(error != null ? List.<WarpPoint>of() : warps);
                });
            } catch (RuntimeException e) {
                // the plugin was disabled between the check and the scheduling: nothing is left to do
            }
        });
        return true;
    }

    /** The world the game was created in. Unlike getWarp(), it is set from the start. */
    public World getWorld() {
        return world;
    }

    /** Fix 1.17: a game never plays more rounds than it has usable warps. */
    public static int usableRounds(int requested, int usable) {
        return Math.min(requested, usable);
    }

    public int getRoundNumber() {
        return roundNumber;
    }

    /** The names of the warps picked for this game's rounds, in the order they were drawn. */
    public List<String> pickedWarpNames() {
        return picked.stream().map(WarpPoint::name).toList();
    }

    /** The public warps of this game's world, as read at /game ready. A restart picks again from these. */
    public void setLoadedWarps(List<WarpPoint> loaded) {
        this.loadedWarps = List.copyOf(loaded);
    }

    public int loadedWarpCount() {
        return loadedWarps.size();
    }

    /**
     * The warps this game can use: inside the chosen area (strict bounds, area "all" has none) and not on the
     * blacklist. A blacklist entry excludes every warp whose normalised name equals the entry's normalised form.
     */
    public List<WarpPoint> usableWarps(List<WarpPoint> loaded) {
        String areaName = geoArea.getName();
        boolean everywhere = areaName == null || areaName.strip().equalsIgnoreCase("all");
        Set<String> blocked = new HashSet<>();
        for (Object entry : new GeoGuessrBlacklist().show().values()) {
            if (entry != null) {
                blocked.add(WarpNames.normalise(entry.toString()));
            }
        }
        List<WarpPoint> usable = new ArrayList<>();
        for (WarpPoint warp : loaded) {
            if (blocked.contains(WarpNames.normalise(warp.name()))) {
                continue;
            }
            if (!everywhere && !(warp.x() > geoArea.x1() && warp.x() < geoArea.x2()
                    && warp.z() > geoArea.z1() && warp.z() < geoArea.z2())) {
                continue;
            }
            usable.add(warp);
        }
        return usable;
    }

    /**
     * Picks the warps for the rounds, from the loaded ones, without replacement. 2.6.3's "fewer than 5 in an area
     * sets the rounds to that number" stays; on top of it the rounds are capped to the usable count (fix 1.17), so
     * the pick cannot loop. Returns false, and changes nothing, when no warp is usable.
     */
    public boolean getXWarps() {
        List<WarpPoint> usable = usableWarps(loadedWarps);
        if (usable.isEmpty()) {
            return false;
        }
        String areaName = geoArea.getName();
        boolean everywhere = areaName == null || areaName.strip().equalsIgnoreCase("all");
        if (!everywhere && usable.size() < 5) {
            setRoundNumber(usable.size());
        }
        setRoundNumber(usableRounds(roundNumber, usable.size()));
        List<WarpPoint> pool = new ArrayList<>(usable);
        Collections.shuffle(pool, new Random());
        this.picked = new ArrayList<>(pool.subList(0, roundNumber));
        return true;
    }

    @Override
    public void addPlayer(Player player){
        super.addPlayer(player);
        ((GeoGuessrGameScoreboard)getBoard()).addPlayer(player.getName());
        hidePlayer(player);
        bar.addPlayer(player);
    }

    @Override
    public void removePlayer(OfflinePlayer player) {
        super.removePlayer(player);
        if (player.isOnline()) {
            Player player_on = player.getPlayer();
            unhidePlayer(player_on);
            bar.removePlayer(player_on);
        }
    }

    /** Guidebook welcomes would name the place players must guess. */
    @Override
    public boolean hidesGuidebook(Player player) {
        return true;
    }

    @Override
    public String getGameChatTag(Player player) {
        if(player.getUniqueId().equals(UUID.fromString("b8d1ce5c-2b38-428c-9bb8-c8ee6ad58c4b")))
            return ChatColor.DARK_RED + "<Game Master ";
        if(PlayerUtil.isSame(getManager(), player)) {
            return ChatColor.DARK_AQUA + "<Host ";
        }
        else {
            return super.getGameChatTag(player);
        }
    }

    public void sendRound() {
        if (row == -1) {
            Player manager = Bukkit.getPlayer(getManager().getUniqueId());
            PluginData.getMessageUtil().sendInfoMessage(manager, "There are no more rounds. Please announce the winners, if not already done.");
        } else {
            setPoints();
            this.started = true;
            this.first = false;
            if (this.radius <= 0) {
                this.radius = this.defaultRadius;
            }
            WarpPoint target = picked.get(row);
            double x = target.x();
            double y = target.y();
            double z = target.z();

            bar.setProgress(1.0);
            (((GeoGuessrGameScoreboard) getBoard())).startRound(guessTime, this.countOnlinePlayer(),bar);

            GeoGuessrConversation geoGuessrConversation = new GeoGuessrConversation(MiniGamesPlugin.getPluginInstance(), guessTime);
            ((GeoGuessrGameScoreboard) getBoard()).addRound();

            warp = new Location(world, x, y, z);
            if(getSigns()){
                signs = new GeoGuessrSigns();
                signs.removeSigns(warp,radius);
            }

            for (Player player : getOnlinePlayers()) {
                teleportPlayer(player, x, y, z);
                if (player.isConversing()) {
                    PluginData.getMessageUtil().sendErrorMessage(player, "Can't send the next Location to you as you are already in another conversation.");
                } else {
                    giveWarpbook(player);
                    Conversation newConvo = geoGuessrConversation.start(player, this, target.name());
                    playersInRound.put(player, newConvo);
                    PluginData.getMessageUtil().sendInfoMessage(player, "Type the correct warp in.");
                }
            }
            row--;
        }
    }

    private void teleportPlayer(Player player, double x, double y, double z){
        Location location = new Location(player.getPlayer().getWorld(), x, y, z);
        forceTeleport(player,location);
    }

    public void hidePlayer(Player player){
        hiddenPlayer.add(player);
        DynmapUtil.hide(player);
    }

    public void unhidePlayer(Player player){
        hiddenPlayer.remove(player);
        DynmapUtil.show(player);
    }

    @Override
    public Location getWarp(){
        return warp;
    }

    public void playerMove(PlayerMoveEvent event) {
        if(started){
            super.playerMove(event);
        }
    }

    @Override
    public int allowedRadius(Player player) {
        return Math.abs(radius);
    }

    public boolean announceWinner(boolean allowEqual){
        int maxScore = 0;
        List<Player> winner = new ArrayList<>();

        for(Player player: getOnlinePlayers()){
            int score =  ((GeoGuessrGameScoreboard)getBoard()).getScore(player.getName());
            if(score > maxScore) {
                maxScore = score;
                winner.clear();
                winner.add(player);
            }else if(score == maxScore){
                winner.add(player);
            }
        }
        if(winner.size()>0 && (allowEqual || winner.size()==1)){
            for(Player player: winner){
                getWinHighscore().setGeoWin(player.getUniqueId());
                TitleUtil.showTitle(player,ChatColor.GOLD+"Congrats","You won the GeoGuessr game.");
                String winnerNames = winner.get(0).getName();
                for(int i = 1; i<winner.size()-1;i++){
                    winnerNames = winnerNames + ", " + winner.get(i).getName();
                }
                if(winner.size()>1) {
                    winnerNames = winnerNames + " and "+winner.get(winner.size()-1).getName();
                }
                TitleUtil.showTitleAll(getOnlinePlayers(),winner,ChatColor.BLUE+"Game Over",winnerNames+" won the GeoGuessr game.");
                Player manager = Bukkit.getPlayer(getManager().getUniqueId());
                if(manager!= null&& !PluginData.isInGame(manager)){
                    TitleUtil.showTitle(manager, ChatColor.BLUE+"Game Over", winnerNames+" won the GeoGuessr game.");
                }
            }
            return true;
        }
        return false;
    }

    public void setGuessTime(int guessTime) {
        this.guessTime = guessTime;
    }

    public void setGuessRadius(int radius){
        this.radius = radius;
    }

    private void sendManagerWinnerInfo(Player manager) {
        PluginData.getMessageUtil().sendInfoMessage(manager, "There is no single winner. You can announce multiple winners with /game winner");
    }

    private void giveWarpbook(Player player) {
        FancyMessage message = new FancyMessage(MessageType.HIGHLIGHT, PluginData.getMessageUtil())
                        .addClickable("Click here to get the Warpbook", "/library give Warps");
        message.send(player);
    }

    @Override
    public boolean joinAllowed() {
        return super.joinAllowed() && !started;
    }

    public boolean isStarted(){return this.started;}

    public void removePlayerFromRound(Player player){
        Player found = null;
        for(Player search: playersInRound.keySet()){
            if(search.getUniqueId()==player.getUniqueId()){
                found = search;
                break;
            }
        }
        if(found!=null){
            playersInRound.remove(found);
            ((GeoGuessrGameScoreboard)getBoard()).playerFinished();
        }
    }

    public boolean isPlayerInRound(){
        return !playersInRound.isEmpty();
    }

    public void stopRound() {
        ((GeoGuessrGameScoreboard) getBoard()).stopRound();
        removeAllPlayersFromRound();
        bar.setProgress(1.0);
        if(getSigns()){
            signs.replaceSigns();
        }
        if (row < 0) {
            bar.setTitle(ChatColor.YELLOW+"GeoGuessr");
            if (!announceWinner(false)) {
                Player manager = Bukkit.getPlayer(getManager().getUniqueId());
                if (manager != null) {
                    sendManagerWinnerInfo(manager);
                }
            }
        }
    }

    public void removeAllPlayersFromRound(){
        List<Conversation> foundConvos = new ArrayList<>();
        for(Player player: playersInRound.keySet()){
            Conversation convo = playersInRound.get(player);
            if(convo != null && convo.getState().equals(Conversation.ConversationState.STARTED)){
                foundConvos.add(convo);
            }
        }
        for(Conversation convo:foundConvos){
            convo.abandon();
        }
        playersInRound.clear();
    }

    public void incrementScore(Player player){
        ((GeoGuessrGameScoreboard)getBoard()).score(player.getName(),points);
    }

    public boolean incrementFirstScore(Player player){
        if(!first){
            first = true;
            ((GeoGuessrGameScoreboard)getBoard()).firstScore(player.getName(),first_points);
            sendFirst(player);
            return true;
        }
        return false;
    }

    @Override
    public void end(Player sender){
        if(hasEnded()) return;
        super.end(sender);
        if(getSigns()){
            signs.replaceSigns();
        }
        for(Player player : getOnlinePlayers()){
            bar.removePlayer(player);
        }
    }

    /*
    public void setSigns(boolean bool){
        if(!started){
            this.signHide = bool;
        }
    }
     */


    public void setPoints(){
        if(!started){
            if(!getPoints()){
                this.points = 1;
                this.first_points = 1;
            }else{
                this.points = 10;
                this.first_points = 12;
            }
        }
    }

    public void GeoGameWinner(Player player){
        AbstractGame game = getGame(player);
        GeoGuessrGame geogame = (GeoGuessrGame) game;
        if(!geogame.announceWinner(true)){
            sendNoWinnerMessage(player);
        }
    }

    private void sendNoWinnerMessage(Player player) {
        PluginData.getMessageUtil().sendErrorMessage(player, "There is no winner.");
    }

    private void sendReminder(Player player) {
        PluginData.getMessageUtil().sendInfoMessage(player,"Don´t forget to set the number of rounds [/game setrounds x] . Default is 5.");
        PluginData.getMessageUtil().sendInfoMessage(player,"Don´t forget to set the area of warps [/game setarea x] . Default is a = all.");
        PluginData.getMessageUtil().sendInfoMessage(player,"Switch signtext on with /game allow signs.");
        PluginData.getMessageUtil().sendInfoMessage(player,"Switch equal points on with /game deny points.");
        PluginData.getMessageUtil().sendInfoMessage(player,"Do /game ready when you are done or have nothing done.");
    }

    private void sendFirst(Player player){
        PluginData.getMessageUtil().sendInfoMessage(player,"You were the first to guess it correctly!");
    }
}
