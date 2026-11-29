package com.mcmiddleearth.minigames.data;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The high scores of the server, in one place (fix 1.4). 2.6.3 gave every game its own copy of
 * {@code highscore.yml} and saved the whole file on every win, so a win saved by an older game erased the wins
 * recorded since. Here one {@link YamlConfiguration} per file lives in memory, is updated in place, and is
 * saved through {@link AtomicFiles} after each change. The files keep their 2.6.3 sections and keys:
 * <pre>
 * highscore.yml  hide: {seek: {uuid: n}, hide: {uuid: n}}, geo/race/quiz: {uuid: n},
 *                manhunt: {hunt: {uuid: n}, manhunthide: {uuid: n}}
 * racetime.yml   &lt;race&gt;: {PB: {uuid: seconds}, Best: {UUID: uuid, Time: seconds}}
 * </pre>
 * Every race reads and writes its times through the race methods here, so the races share this one copy too.
 */
public class HighscoreStore {

    private static final String SEEK = "hide.seek";
    private static final String HIDE = "hide.hide";
    private static final String GEO = "geo";
    private static final String RACE = "race";
    private static final String QUIZ = "quiz";
    private static final String HUNT = "manhunt.hunt";
    private static final String MANHUNT_HIDE = "manhunt.manhunthide";

    private final Path winsFile;
    private final Path raceTimesFile;
    private final Logger log;
    private final FileConfiguration wins;
    private final FileConfiguration raceTimes;
    /** Files that failed to load: they are never written during this run, so the unreadable data survives. */
    private final Set<Path> unreadable = new HashSet<>();

    /** Loads {@code highscore.yml} and {@code racetime.yml} from {@code dir}, adding the sections that are missing. */
    public HighscoreStore(Path dir, Logger log) {
        this.log = log;
        this.winsFile = dir.resolve("highscore.yml");
        this.raceTimesFile = dir.resolve("racetime.yml");
        this.wins = load(winsFile);
        this.raceTimes = load(raceTimesFile);
        boolean changed = false;
        List<String> games = Arrays.asList("hide", "geo", "race", "quiz", "manhunt");
        for (String game : games) {
            if (!wins.contains(game)) {
                wins.createSection(game);
                if (game.equalsIgnoreCase("manhunt")) {
                    wins.getConfigurationSection(game).createSection("hunt");
                    wins.getConfigurationSection(game).createSection("manhunthide");
                }
                changed = true;
            }
        }
        for (String path : new String[] {SEEK, HIDE, HUNT, MANHUNT_HIDE}) {
            if (!wins.isConfigurationSection(path)) {
                wins.createSection(path);
                changed = true;
            }
        }
        if (changed || !Files.exists(winsFile)) {
            saveWins();
        }
    }

    public synchronized boolean gameExists(String game) {
        if (!game.equalsIgnoreCase("manhunt") && (wins.contains(game) || game.equalsIgnoreCase("seek")
                || game.equalsIgnoreCase("manhunthide"))
                || game.equalsIgnoreCase("hunt")) {
            return true;
        }
        return false;
    }

    public synchronized Map<String, Integer> getWins(UUID uuid) {
        Map<String, Integer> result = new HashMap<>();
        boolean save = false;
        for (String section : new String[] {SEEK, HIDE, GEO, RACE, QUIZ, HUNT, MANHUNT_HIDE}) {
            if (!section(section).contains(String.valueOf(uuid))) {
                section(section).set(String.valueOf(uuid), 0);
                save = true;
            }
        }
        if (save) {
            saveWins();
        }
        result.put("Seeker wins", count(SEEK, uuid));
        result.put("Hide wins", count(HIDE, uuid));
        result.put("GeoGuessr wins", count(GEO, uuid));
        result.put("Race wins", count(RACE, uuid));
        result.put("Quiz wins", count(QUIZ, uuid));
        result.put("Hunt wins", count(HUNT, uuid));
        result.put("Manhunt: Hide wins", count(MANHUNT_HIDE, uuid));
        return result;
    }

    public void setHideWin(UUID uuid) {
        addWin(HIDE, uuid);
    }

    public void setSeekWin(UUID uuid) {
        addWin(SEEK, uuid);
    }

    public void setRaceWin(UUID uuid) {
        addWin(RACE, uuid);
    }

    public void setGeoWin(UUID uuid) {
        addWin(GEO, uuid);
    }

    public void setQuizWin(UUID uuid) {
        addWin(QUIZ, uuid);
    }

    public void setManhuntHide(UUID uuid) {
        addWin(MANHUNT_HIDE, uuid);
    }

    public void setHuntWin(UUID uuid) {
        addWin(HUNT, uuid);
    }

    public synchronized Map<String, Object> getLeaderboard(String game, Integer count) {
        Map<String, Object> all;
        Map<String, Object> leaderboard = new HashMap<>();
        Map.Entry<String, Object> top;

        if (game.equalsIgnoreCase("hide") || game.equalsIgnoreCase("seek")) {
            all = wins.getConfigurationSection("hide").getConfigurationSection(game).getValues(false);
        } else if (game.equalsIgnoreCase("hunt") || game.equalsIgnoreCase("manhunthide")) {
            all = wins.getConfigurationSection("manhunt").getConfigurationSection(game).getValues(false);
        } else {
            all = wins.getConfigurationSection(game).getValues(false);
        }

        if (all.size() < count) {
            count = all.size();
        }

        for (int i = 1; i <= count; i++) {
            top = null;
            for (Map.Entry<String, Object> entry : all.entrySet()) {
                if (top == null || (Integer) entry.getValue() > (Integer) top.getValue()) {
                    top = entry;
                }
            }
            OfflinePlayer op = Bukkit.getOfflinePlayer(UUID.fromString(top.getKey()));
            leaderboard.put(String.valueOf(op.getName()), top.getValue());
            all.remove(top.getKey());
        }
        return leaderboard;
    }

    /** A race's record: the holder's UUID as written in {@code Best.UUID}, and {@code Best.Time} in seconds. */
    public record RaceRecord(String holder, int seconds) {
    }

    /**
     * Adds the race's section when it is missing, as 2.6.3 did at {@code /game ready}: no personal bests yet, and
     * the manager holding an empty record of {@code Integer.MAX_VALUE - 1} seconds, so any finish beats it.
     */
    public synchronized void addRace(String race, UUID manager) {
        if (raceTimes.contains(race)) {
            return;
        }
        ConfigurationSection section = raceTimes.createSection(race);
        section.createSection("PB");
        ConfigurationSection best = section.createSection("Best");
        best.set("UUID", String.valueOf(manager));
        best.set("Time", Integer.MAX_VALUE - 1);
        saveRaceTimes();
    }

    /** The player's personal best in seconds. One who has none gets {@code Integer.MAX_VALUE} written, as in 2.6.3. */
    public synchronized int racePersonalBest(String race, UUID player) {
        ConfigurationSection pbs = personalBests(race);
        String key = String.valueOf(player);
        if (pbs.contains(key)) {
            return pbs.getInt(key);
        }
        pbs.set(key, Integer.MAX_VALUE);
        saveRaceTimes();
        return Integer.MAX_VALUE;
    }

    public synchronized void setRacePersonalBest(String race, UUID player, int seconds) {
        personalBests(race).set(String.valueOf(player), seconds);
        saveRaceTimes();
    }

    public synchronized RaceRecord raceRecord(String race) {
        ConfigurationSection best = best(race);
        return new RaceRecord(best.getString("UUID"), best.getInt("Time"));
    }

    public synchronized void setRaceRecord(String race, UUID holder, int seconds) {
        ConfigurationSection best = best(race);
        best.set("UUID", String.valueOf(holder));
        best.set("Time", seconds);
        saveRaceTimes();
    }

    /** {@code /game resetscores}: the resetter holds a record of {@code MAX_VALUE}, and every personal best is reset. */
    public synchronized void resetRace(String race, UUID resetter) {
        ConfigurationSection best = best(race);
        best.set("UUID", String.valueOf(resetter));
        best.set("Time", Integer.MAX_VALUE);
        ConfigurationSection pbs = personalBests(race);
        for (String key : pbs.getKeys(false)) {
            pbs.set(key, Integer.MAX_VALUE);
        }
        saveRaceTimes();
    }

    /**
     * The five best personal bests, player name to seconds, picked as 2.6.3 picked them (unfinished racers count
     * with {@code MAX_VALUE}). It is a HashMap as in 2.6.3, because {@code /game racestats} prints its toString.
     */
    public synchronized Map<String, Object> raceTopFive(String race) {
        Map<String, Object> all = personalBests(race).getValues(false);
        Map<String, Object> top5 = new HashMap<>();
        int count = Math.min(5, all.size());
        for (int i = 1; i <= count; i++) {
            Map.Entry<String, Object> top = null;
            for (Map.Entry<String, Object> entry : all.entrySet()) {
                if (top == null || (Integer) entry.getValue() < (Integer) top.getValue()) {
                    top = entry;
                }
            }
            OfflinePlayer op = Bukkit.getOfflinePlayer(UUID.fromString(top.getKey()));
            top5.put(String.valueOf(op.getName()), top.getValue());
            all.remove(top.getKey());
        }
        return top5;
    }

    private ConfigurationSection personalBests(String race) {
        return raceTimes.getConfigurationSection(race).getConfigurationSection("PB");
    }

    private ConfigurationSection best(String race) {
        return raceTimes.getConfigurationSection(race).getConfigurationSection("Best");
    }

    private void saveRaceTimes() {
        save(raceTimes, raceTimesFile);
    }

    private synchronized void addWin(String path, UUID uuid) {
        ConfigurationSection section = section(path);
        String key = String.valueOf(uuid);
        if (!section.contains(key)) {
            section.set(key, 0);
        }
        section.set(key, section.getInt(key) + 1);
        saveWins();
    }

    private ConfigurationSection section(String path) {
        return wins.getConfigurationSection(path);
    }

    private int count(String path, UUID uuid) {
        return (Integer) section(path).get(String.valueOf(uuid));
    }

    private void saveWins() {
        save(wins, winsFile);
    }

    private FileConfiguration load(Path file) {
        YamlConfiguration config = new YamlConfiguration();
        if (Files.exists(file)) {
            try {
                config.load(file.toFile());
            } catch (IOException | InvalidConfigurationException | RuntimeException e) {
                log.log(Level.SEVERE, file.getFileName() + " could not be read, so it will not be changed while the "
                        + "server runs. Fix or move the file and restart. " + e);
                unreadable.add(file);
                return new YamlConfiguration();
            }
        }
        return config;
    }

    private void save(FileConfiguration config, Path file) {
        if (unreadable.contains(file)) {
            return;
        }
        try {
            AtomicFiles.writeString(file, config.saveToString());
        } catch (IOException e) {
            log.log(Level.SEVERE, "Could not save " + file.getFileName(), e);
        }
    }
}
