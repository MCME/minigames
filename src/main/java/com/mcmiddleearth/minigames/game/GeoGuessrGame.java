package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.Permissions;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrAreas;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrBlacklist;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrSigns;
import com.mcmiddleearth.minigames.geoGuessr.WarpNames;
import com.mcmiddleearth.minigames.geoGuessr.WarpPoint;
import com.mcmiddleearth.minigames.geoGuessr.WarpSource;
import com.mcmiddleearth.minigames.input.ChatButtons;
import com.mcmiddleearth.minigames.input.DialogResponse;
import com.mcmiddleearth.minigames.input.DialogTracker;
import com.mcmiddleearth.minigames.input.DialogView;
import com.mcmiddleearth.minigames.input.TextAnswers;
import com.mcmiddleearth.minigames.scoreboard.GeoGuessrGameScoreboard;
import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static com.mcmiddleearth.minigames.data.PluginData.getGame;

/**
 * GeoGuessr: each round teleports the players to a warp, and they guess its name. A guess goes through a dialog
 * (spec §5.2): the round's chat line has a [Guess] button that opens a text box, so a player can look around first.
 * One guess per round; Escape is no guess yet, and [Guess] works until the round ends. A guess is matched with
 * {@link WarpNames#matches} (fix #74), and its result goes only to the player who guessed, with 2.6.3's texts.
 * <p>
 * The round ends when every player has guessed or when its time is up ({@code guessTime}, default 30 s). Its end, a
 * leave, a kick and the end of the game close that player's guess dialog (only ours; a quit just forgets it), and the
 * end of the round or the game stops the round's timer (fix 1.11). Each player's guess in each round is its own
 * object, so nothing from an old round can score in a later one.
 *
 * @author Jubo
 */
public class GeoGuessrGame extends AbstractGame {

    private static final String DIALOG_TITLE = "GeoGuessr";
    private static final String SHOW_FAILED = "The guess couldn't be shown. Click [Guess] in chat to try again.";
    /** R42: the error when a round would overlap another live GeoGuessr round. */
    public static final String AREA_IN_USE = "Another GeoGuessr round is using this area. Wait until it has ended.";
    /** PluginUtils' TitleUtil times, which 2.6.3's titles used. */
    private static final Title.Times TITLE_TIMES
            = Title.Times.times(Ticks.duration(20), Ticks.duration(80), Ticks.duration(20));

    private final int defaultGuessTime = 30;
    private final int defaultRadius = 10;

    private int radius = defaultRadius;
    private int guessTime = defaultGuessTime;

    private boolean started = false;

    private boolean first = false;

    private Location warp;

    private List<WarpPoint> loadedWarps = List.of();

    private List<WarpPoint> picked = new ArrayList<>();

    private boolean loadingWarps = false;

    /** The last warp read, done once its hop back to the main thread is scheduled. Tests wait on it. */
    private CompletableFuture<?> warpRead = CompletableFuture.completedFuture(null);

    private final int defaultRoundNumber = 5;

    private int roundNumber = defaultRoundNumber;

    private int row = roundNumber - 1;

    private int points = 10;
    private int first_points = 12;

    private final String defaultArea = "a";
    private String area = defaultArea;

    /** Every player who still has the round that is out to guess, by UUID (fix 1.14), in the order it was sent. */
    private final Map<UUID, Guess> playersInRound = new LinkedHashMap<>();

    /** The round that is out, or null. A new object per round, so an old timer can never end a later round. */
    private Round round;
    private BukkitTask roundTimer;

    private final World world;

    private GeoGuessrSigns signs;

    private GeoGuessrAreas geoArea;

    /** The plugin this game runs in. Callbacks use it, never the static instance, which is null after a disable. */
    private final MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();

    /** What the game does to the Dynmap map; a test replaces it to see the calls (Dynmap is absent in tests). */
    private MapVisibility map = plugin.mapVisibility();

    void setMapVisibility(MapVisibility map) {
        this.map = map;
    }

    private BossBar bar;

    public GeoGuessrGame(Player manager, String name) {
        super(manager, name, GameType.GEO_GUESSR, new GeoGuessrGameScoreboard());
        setTeleportAllowed(false);
        setFlightAllowed(false);
        setGm2Forced(true);
        setCollision(false);
        setGlow(false);
        sendReminder(manager);
        world = manager.getWorld();
        geoArea = new GeoGuessrAreas(area);
        signs = new GeoGuessrSigns(plugin.geoSignBackup());

        BossBar bar = getBossBar();
        bar.setTitle(barTitle());
        bar.setProgress(1.0);
        bar.setVisible(true);
        this.bar = bar;
    }

    /** One round: the warp to guess, and when its time is up. */
    private static final class Round {
        final String warpName;
        final int seconds;
        final long deadline;

        Round(String warpName, int seconds, long deadline) {
            this.warpName = warpName;
            this.seconds = seconds;
            this.deadline = deadline;
        }
    }

    /** One player's part in one round. It is also the owner of that player's guess dialog. */
    private static final class Guess {
        final UUID player;
        final Round round;

        Guess(UUID player, Round round) {
            this.player = player;
            this.round = round;
        }
    }

    /** "GeoGuessr" in yellow. Bukkit's boss bar takes a § string (R31). */
    private static String barTitle() {
        return LegacyText.toSection(Component.text("GeoGuessr", NamedTextColor.YELLOW));
    }

    public void setArea(String area){
        geoArea.setArea(area);
        this.area = area;
    }

    public void setRoundNumber(int roundNumber){
        board().setRoundCount(roundNumber);
        this.roundNumber = roundNumber;
        this.row = roundNumber - 1;
    }

    /**
     * Restarts with freshly read warps. When none of them is usable nothing changes and false is returned, so the
     * game is never half restarted. A round that is out goes on, and its hidden sign text still comes back at its
     * end (2.6.3 swapped in an empty sign store here, and that text stayed hidden).
     */
    public boolean restartGame(List<WarpPoint> fresh){
        List<WarpPoint> old = loadedWarps;
        loadedWarps = List.copyOf(fresh);
        if(usableWarps(loadedWarps).isEmpty()) {
            loadedWarps = old;
            return false;
        }
        this.row = roundNumber - 1;
        board().restart();
        getXWarps();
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
        warpRead = new WarpSource(plugin).load(warpsFolder(plugin), world.getName()).whenComplete((warps, error) -> {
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

    /** True from {@code /game ready} or a restart until the warps read off the main thread are back on it. */
    boolean isLoadingWarps() {
        return loadingWarps;
    }

    /**
     * The last warp read: complete once the files are read and the hop back to the main thread is scheduled, so a
     * test can wait for it instead of sleeping, then run one tick for the hop.
     */
    CompletableFuture<?> warpRead() {
        return warpRead;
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

    /** The player is hidden on Dynmap for the whole game: the map would give the place away. */
    @Override
    public void addPlayer(Player player){
        super.addPlayer(player);
        board().addPlayer(player.getName());
        map.hide(player);
        bar.addPlayer(player);
    }

    /** Leave and kick: the player's guess is cancelled (fix 1.11; 2.6.3 left it open and it still scored). */
    @Override
    public void removePlayer(OfflinePlayer player) {
        super.removePlayer(player);
        Player online = Bukkit.getPlayer(player.getUniqueId());
        if (online != null) {
            map.show(online);
            bar.removePlayer(online);
        }
        cancelGuessOf(player.getUniqueId(), false);
    }

    /**
     * A player who is offline when they're kicked or the game ends is shown on Dynmap again at their next join (R35 g):
     * showing needs an online player, and Dynmap keeps its hidden list across restarts.
     */
    @Override
    protected void oweToAbsent(UUID player) {
        MapVisibility shownAgain = map;
        plugin.snapshots().oweBeforeRestore(player, shownAgain::show);
    }

    /** A quit cancels the player's guess, as Paper's quit abandoned their conversation in 2.6.3. */
    @Override
    public void playerLeaveServer(PlayerQuitEvent event) {
        super.playerLeaveServer(event);
        cancelGuessOf(event.getPlayer().getUniqueId(), true);
    }

    /** Guidebook welcomes would name the place players must guess. */
    @Override
    public boolean hidesGuidebook(Player player) {
        return true;
    }

    @Override
    public String getGameChatTag(Player player) {
        if(player.getUniqueId().equals(UUID.fromString("b8d1ce5c-2b38-428c-9bb8-c8ee6ad58c4b")))
            return LegacyText.toSection(Component.text("<Game Master ", NamedTextColor.DARK_RED));
        if(PlayerUtil.isSame(getManager(), player)) {
            return LegacyText.toSection(Component.text("<Host ", NamedTextColor.DARK_AQUA));
        }
        else {
            return super.getGameChatTag(player);
        }
    }

    /**
     * Sends the next round: hides the signs near the warp (when the signs switch is on), teleports every online
     * player there, and gives each the round's chat lines with the [Guess] button. Nothing opens by itself, because
     * the player has to look around first (input-and-data.md §6.5). Does nothing while a round is still out, so two
     * quick {@code /game round} can't overlap.
     */
    public void sendRound() {
        if (hasEnded() || round != null) {
            return;
        }
        if (row == -1) {
            Player manager = onlineManager();
            if (manager != null) {
                messages().sendInfo(manager, "There are no more rounds. Please announce the winners, if not already done.");
            }
            return;
        }
        if (this.radius <= 0) {
            this.radius = this.defaultRadius;
        }
        if (nextRoundOverlapsAnotherRound(radius)) {
            // another game's round started here during this one's start delay (R42)
            Player manager = onlineManager();
            if (manager != null) {
                messages().sendError(manager, AREA_IN_USE);
            }
            return;
        }
        setPoints();
        this.started = true;
        this.first = false;
        WarpPoint target = picked.get(row);

        bar.setProgress(1.0);
        board().startRound(guessTime, this.countOnlinePlayer(), bar, this);
        board().addRound();

        warp = new Location(world, target.x(), target.y(), target.z());
        if(getSigns()){
            signs = new GeoGuessrSigns(plugin.geoSignBackup());
            signs.removeSigns(warp,radius);
        }

        Round thisRound = new Round(target.name(), guessTime, Bukkit.getCurrentTick() + guessTime * 20L);
        round = thisRound;
        if (roundTimer != null) {
            roundTimer.cancel();
        }
        roundTimer = lifecycle().later(() -> timeUp(thisRound), guessTime * 20L);

        for (Player player : getOnlinePlayers()) {
            forceTeleport(player, warp.clone());
            Guess guess = new Guess(player.getUniqueId(), thisRound);
            playersInRound.put(player.getUniqueId(), guess);
            giveWarpbook(player);
            Component button = guessButton(guess);
            player.sendMessage(guessLine(button));
            // 2.6.3 said "Type the correct warp in." while its conversation took the next chat line (R41)
            messages().sendInfo(player, "Type the correct warp in the [Guess] box, not in chat.");
            // R41: a guess typed in public chat out of habit is held back, and the player is told where to guess
            plugin.chatGuard().guard(guess.player, guess, messages().errorLine(Component.text()
                    .append(Component.text("Your message wasn't sent: use ")).append(button)
                    .append(Component.text(" to answer.")).build()));
        }
        row--;
    }

    /** The [Guess] button that opens the player's guess dialog. The chat-guard notice reuses it. */
    private Component guessButton(Guess guess) {
        return ChatButtons.button(plugin, "Guess", Duration.ofSeconds(Math.max(1, guess.round.seconds)),
                ChatButtons.UNLIMITED_USES, clicker -> openGuess(clicker, guess));
    }

    /** "[Hint] Click [Guess] to type your answer.", in 2.6.3's hint colour. */
    private Component guessLine(Component button) {
        return Component.text()
                .append(Component.text("[Hint] Click ", NamedTextColor.DARK_GREEN))
                .append(button)
                .append(Component.text(" to type your answer.", NamedTextColor.DARK_GREEN))
                .build();
    }

    private void openGuess(Player clicker, Guess guess) {
        if (!stillGuessing(clicker, guess)) {
            return;
        }
        if (!clicker.hasPermission(Permissions.USER)) {
            messages().sendError(clicker, "You don't have permission to run this command.");
            return;
        }
        showGuess(clicker, guess, null, "");
    }

    private void showGuess(Player p, Guess guess, String error, String initial) {
        UUID id = guess.player;
        plugin.dialogTracker().show(p, guess, view(guess, error, initial), SHOW_FAILED, response -> {
            Player now = Bukkit.getPlayer(id);
            if (now != null) {
                answer(now, guess, response);
            }
        });
    }

    private DialogView view(Guess guess, String error, String initial) {
        int seconds = secondsLeft(guess.round);
        String time = seconds + (seconds == 1 ? " second to answer" : " seconds to answer");
        return new DialogView.Text(DIALOG_TITLE, "Where are you?\n" + time, "The warp's name", initial, error, seconds);
    }

    /** Whole seconds left of the round, rounded up, at least 1. */
    private static int secondsLeft(Round round) {
        long ticks = round.deadline - Bukkit.getCurrentTick();
        return (int) Math.max(1, (ticks + 19) / 20);
    }

    /** True while the player is online, in this game, and this guess is still theirs to make. */
    private boolean stillGuessing(Player p, Guess guess) {
        return plugin.isEnabled() && !hasEnded() && p.isOnline() && isInGame(p.getUniqueId())
                && playersInRound.get(p.getUniqueId()) == guess;
    }

    /**
     * The player's answer from their guess dialog. The typed text is trimmed and its spaces collapsed first, as the
     * chat client did before (Review Focus 3). An empty box brings the dialog back; anything else is the one guess.
     */
    private void answer(Player p, Guess guess, DialogResponse r) {
        if (!stillGuessing(p, guess)) {
            return;
        }
        if (!p.hasPermission(Permissions.USER)) {
            messages().sendError(p, "You don't have permission to run this command.");
            return;
        }
        if (r.cancelled()) {
            return;     // Escape or Cancel is no guess yet: [Guess] opens the dialog again
        }
        String raw = r.values().getOrDefault("answer", "");
        String typed = TextAnswers.normalise(raw);
        if (typed.isEmpty()) {
            showGuess(p, guess, "[Invalid input] You did not type in an answer.", raw);
            return;
        }
        // 2.6.3's local echo, without its space: a chat line only this player sees. A guess goes nowhere else.
        p.sendMessage(Component.text("[Your Answer]" + typed, NamedTextColor.BLUE));
        String warpName = guess.round.warpName;
        if (WarpNames.matches(typed, warpName)) {
            if (!incrementFirstScore(p)) {
                incrementScore(p);
            }
            messages().sendInfo(p, "You answered this round correctly.");
        } else {
            messages().sendInfo(p, "You failed to answer this Round correctly. Correct answer: " + warpName);
        }
        finish(guess);
    }

    /** The round's time is up: everyone still guessing gets 2.6.3's timeout line, and their dialog (if ours) closes. */
    private void timeUp(Round thisRound) {
        if (thisRound != round) {
            return;
        }
        roundTimer = null;
        DialogTracker tracker = plugin.dialogTracker();
        for (Guess guess : new ArrayList<>(playersInRound.values())) {
            if (playersInRound.get(guess.player) != guess) {
                continue;
            }
            Player p = Bukkit.getPlayer(guess.player);
            if (p != null) {
                tracker.closeIfOurs(p, guess);
                messages().sendInfo(p, "Time to answer expired. Correct answer: " + thisRound.warpName);
            }
            finish(guess);
        }
        if (round == thisRound) {
            stopRound();        // nobody was online for this round
        }
    }

    /**
     * The player is done with the round. The last one to finish stops it, as in 2.6.3. A tracker entry left for this
     * guess goes too, or the busy rule would stay on for that player.
     */
    private void finish(Guess guess) {
        if (playersInRound.remove(guess.player, guess)) {
            plugin.chatGuard().release(guess.player, guess);
            DialogTracker tracker = plugin.dialogTracker();
            if (tracker.isOurs(guess.player, guess)) {
                tracker.cleared(guess.player);
            }
            board().playerFinished();
            if (playersInRound.isEmpty()) {
                stopRound();
            }
        }
    }

    /**
     * Leave, kick or quit: 2.6.3's "Round cancelled." for that player, and only our own dialog is closed. A player who
     * quits is not sent a close, only forgotten.
     */
    private void cancelGuessOf(UUID player, boolean quitting) {
        Guess guess = playersInRound.get(player);
        if (guess == null) {
            return;
        }
        Player p = Bukkit.getPlayer(player);
        if (p != null) {
            DialogTracker tracker = plugin.dialogTracker();
            if (quitting) {
                if (tracker.isOurs(player, guess)) {
                    tracker.cleared(player);
                }
            } else {
                tracker.closeIfOurs(p, guess);
            }
            messages().sendInfo(p, "Round cancelled.");
        }
        finish(guess);
    }

    /** The round is over: its timer stops, the sign text comes back, and after the last round the winner is named. */
    private void stopRound() {
        endRound();
        if (row < 0) {
            bar.setTitle(barTitle());
            if (!announceWinner(false)) {
                Player manager = onlineManager();
                if (manager != null) {
                    sendManagerWinnerInfo(manager);
                }
            }
        }
    }

    /**
     * The game ends during a round: everyone still guessing gets "Round cancelled." and their dialog (if ours) closes.
     * Nobody is named winner (2.6.3's open guesses outlived the game, and scored on it).
     */
    private void cancelRound() {
        DialogTracker tracker = plugin.dialogTracker();
        for (Guess guess : new ArrayList<>(playersInRound.values())) {
            Player p = Bukkit.getPlayer(guess.player);
            if (p != null) {
                tracker.closeIfOurs(p, guess);
                messages().sendInfo(p, "Round cancelled.");
            }
            playersInRound.remove(guess.player);
            plugin.chatGuard().release(guess.player, guess);
            board().playerFinished();
        }
        endRound();
    }

    private void endRound() {
        board().stopRound();
        if (roundTimer != null) {
            roundTimer.cancel();
            roundTimer = null;
        }
        round = null;
        bar.setProgress(1.0);
        // Restored whatever the switch says now: a host who switched the signs on mid-round still gets them back.
        signs.replaceSigns();
    }

    /**
     * True when this game's next round, at its next warp with this radius, would overlap a round another GeoGuessr
     * game has out in the same world (R42). Their cubes overlap when they are closer than both radii on every axis; one
     * block more allows for the scan's rounding to whole blocks.
     */
    public boolean nextRoundOverlapsAnotherRound(int radius) {
        if (row < 0 || row >= picked.size()) {
            return false;
        }
        WarpPoint next = picked.get(row);
        for (AbstractGame other : plugin.games().all()) {
            if (other != this && other instanceof GeoGuessrGame geo && geo.round != null && geo.warp != null
                    && geo.warp.getWorld().equals(world)) {
                double reach = Math.abs(radius) + Math.abs(geo.radius) + 1;
                if (Math.abs(next.x() - geo.warp.getX()) <= reach && Math.abs(next.y() - geo.warp.getY()) <= reach
                        && Math.abs(next.z() - geo.warp.getZ()) <= reach) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public Location getWarp(){
        return warp;
    }

    @Override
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
            int score = board().getScore(player.getName());
            if(score > maxScore) {
                maxScore = score;
                winner.clear();
                winner.add(player);
            }else if(score == maxScore){
                winner.add(player);
            }
        }
        if(winner.size()>0 && (allowEqual || winner.size()==1)){
            String winnerNames = winner.get(0).getName();
            for(int i = 1; i<winner.size()-1;i++){
                winnerNames = winnerNames + ", " + winner.get(i).getName();
            }
            if(winner.size()>1) {
                winnerNames = winnerNames + " and "+winner.get(winner.size()-1).getName();
            }
            Title congrats = Title.title(Component.text("Congrats", NamedTextColor.GOLD),
                    Component.text("You won the GeoGuessr game."), TITLE_TIMES);
            Title gameOver = Title.title(Component.text("Game Over", NamedTextColor.BLUE),
                    Component.text(winnerNames+" won the GeoGuessr game."), TITLE_TIMES);
            List<UUID> winners = new ArrayList<>();
            for(Player player: winner){
                getWinHighscore().setGeoWin(player.getUniqueId());
                player.showTitle(congrats);
                winners.add(player.getUniqueId());
            }
            for(Player player : getOnlinePlayers()) {
                if(!winners.contains(player.getUniqueId())) {
                    player.showTitle(gameOver);
                }
            }
            Player manager = onlineManager();
            if(manager!= null&& !PluginData.isInGame(manager)){
                manager.showTitle(gameOver);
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
        messages().sendInfo(manager, "There is no single winner. You can announce multiple winners with /game winner");
    }

    /** 2.6.3's link: clicking it puts {@code /library give Warps} in the chat box (FancyMessage's default). */
    private void giveWarpbook(Player player) {
        player.sendMessage(Component.text().color(Messages.HIGHLIGHT).append(messages().prefix())
                .append(messages().clickable(messages().highlight("Click here to get the Warpbook"), "/library give Warps"))
                .build());
    }

    @Override
    public boolean joinAllowed() {
        return super.joinAllowed() && !started;
    }

    public boolean isStarted(){return this.started;}

    /** True while a round is out: from its start until every player has guessed or its time is up. */
    public boolean isPlayerInRound(){
        return round != null;
    }

    private void incrementScore(Player player){
        board().score(player.getName(),points);
    }

    private boolean incrementFirstScore(Player player){
        if(!first){
            first = true;
            board().firstScore(player.getName(),first_points);
            sendFirst(player);
            return true;
        }
        return false;
    }

    /**
     * As in 2.6.3, the signs hidden for a round come back when the game ends. A round that is out is cancelled first
     * (fix 1.11): its dialogs close and its timer stops, so nothing scores on the ended game.
     */
    @Override
    public void end(Player sender){
        if(hasEnded()) return;
        if(round != null) {
            cancelRound();
        }
        super.end(sender);
        signs.replaceSigns();
    }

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
        messages().sendError(player, "There is no winner.");
    }

    private void sendReminder(Player player) {
        messages().sendInfo(player,"Don´t forget to set the number of rounds [/game setrounds x] . Default is 5.");
        messages().sendInfo(player,"Don´t forget to set the area of warps [/game setarea x] . Default is a = all.");
        messages().sendInfo(player,"Switch signtext on with /game allow signs.");
        messages().sendInfo(player,"Switch equal points on with /game deny points.");
        messages().sendInfo(player,"Do /game ready when you are done or have nothing done.");
    }

    private void sendFirst(Player player){
        messages().sendInfo(player,"You were the first to guess it correctly!");
    }

    private GeoGuessrGameScoreboard board() {
        return (GeoGuessrGameScoreboard) getBoard();
    }

    private Messages messages() {
        return plugin.messages();
    }

    private Player onlineManager() {
        return getManager() == null ? null : Bukkit.getPlayer(getManager().getUniqueId());
    }
}
