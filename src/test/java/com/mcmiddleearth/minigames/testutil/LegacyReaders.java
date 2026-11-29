package com.mcmiddleearth.minigames.testutil;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Sign;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;
import java.util.UUID;

/**
 * The readers of MiniGames 2.6.3, kept as they were, so a test can show that what 3.0 writes still reads the way
 * 2.6.3 reads it (the rollback path of spec section 6). Used by RollbackFormatTest, and by Task 22's checks.
 */
public final class LegacyReaders {

    private LegacyReaders() {
    }

    /**
     * 2.6.3's quiz and race reader: the lines are joined without separators and parsed by json-simple as exactly
     * one document. Trailing data (a second document) throws a ParseException.
     */
    public static JSONObject wholeFileDocument(Path file) throws IOException, ParseException {
        StringBuilder input = new StringBuilder();
        try (Scanner reader = new Scanner(file.toFile(), StandardCharsets.UTF_8)) {
            while (reader.hasNext()) {
                input.append(reader.nextLine());
            }
        }
        return (JSONObject) new JSONParser().parse(input.toString());
    }

    /** The number of questions in a quiz file as 2.6.3 loads it. */
    public static int quizQuestionCount(Path file) throws IOException, ParseException {
        return ((JSONArray) wholeFileDocument(file).get("questions")).size();
    }

    /**
     * 2.6.3's {@code JSONUtil.getLocation}: x, y, z, pitch and yaw are cast to Double, so an integer literal throws a
     * ClassCastException. Returns {x, y, z, pitch, yaw}.
     */
    public static double[] raceLocation(JSONObject checkpoint) {
        JSONObject loc = (JSONObject) checkpoint.get("location");
        return new double[] {(Double) loc.get("x"), (Double) loc.get("y"), (Double) loc.get("z"),
                (Double) loc.get("pitch"), (Double) loc.get("yaw")};
    }

    /** Every location of a race document (start, finish, checkpoints), read the 2.6.3 way. */
    public static int readAllRaceLocations(JSONObject race) {
        int count = 0;
        raceLocation((JSONObject) race.get("start"));
        count++;
        raceLocation((JSONObject) race.get("finish"));
        count++;
        for (Object check : (JSONArray) race.get("checkpoints")) {
            raceLocation((JSONObject) check);
            count++;
        }
        return count;
    }

    public static YamlConfiguration yaml(File file) {
        return YamlConfiguration.loadConfiguration(file);
    }

    /** highscore.yml: the sections of games.md 4.6; {@code path} is e.g. "hide.seek", "geo" or "manhunt.hunt". */
    public static int wins(YamlConfiguration highscore, String path, UUID uuid) {
        return highscore.getConfigurationSection(path).getInt(String.valueOf(uuid));
    }

    /** racetime.yml: {@code <race>.PB.<uuid>}. */
    public static int racePersonalBest(YamlConfiguration raceTimes, String race, UUID uuid) {
        return raceTimes.getConfigurationSection(race).getConfigurationSection("PB").getInt(String.valueOf(uuid));
    }

    /** racetime.yml: {@code <race>.Best.UUID}. */
    public static String raceBestHolder(YamlConfiguration raceTimes, String race) {
        return (String) raceTimes.getConfigurationSection(race).getConfigurationSection("Best").get("UUID");
    }

    /** racetime.yml: {@code <race>.Best.Time}. */
    public static int raceBestTime(YamlConfiguration raceTimes, String race) {
        return (Integer) raceTimes.getConfigurationSection(race).getConfigurationSection("Best").get("Time");
    }

    /**
     * 2.6.3's {@code GeoGuessrSigns.restoreSigns}: reads {@code restoreGeo.yml} entry by entry from key "0" until one
     * is missing, and writes each entry's four {@code §} lines back with the legacy {@code Sign.setLine}, in the
     * given world (the file holds none). Returns how many entries were not a sign any more.
     */
    @SuppressWarnings("deprecation")
    public static int restoreGeoSigns(File file, World world) {
        int skipped = 0;
        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        for (int i = 0; config.contains(String.valueOf(i)); i++) {
            ConfigurationSection entry = config.getConfigurationSection(String.valueOf(i));
            Location loc = new Location(world, entry.getDouble("x"), entry.getDouble("y"), entry.getDouble("z"));
            if (!(loc.getBlock().getState() instanceof Sign sign)) {
                skipped++;
                continue;
            }
            for (int line = 0; line < 4; line++) {
                sign.setLine(line, entry.getString(String.valueOf(line)));
            }
            sign.update();
        }
        return skipped;
    }
}
