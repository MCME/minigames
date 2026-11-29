package com.mcmiddleearth.minigames.testutil;

import org.bukkit.Location;
import org.bukkit.World;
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
import java.util.ArrayList;
import java.util.List;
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
     * 2.6.3's {@code GeoGuessrSigns.restoreSigns} (a962100, GeoGuessrSigns.java:131-153), kept verbatim but for the
     * world, which 2.6.3 took from the player who ran the command: it reads {@code restoreGeo.yml} entry by entry from
     * key "0" until one is missing, and writes each entry's four {@code §} lines back with the legacy
     * {@code Sign.setLine}. It casts every entry's block to a sign unconditionally, so an entry whose block is no
     * longer a sign throws a ClassCastException and the entries after it are never restored.
     */
    @SuppressWarnings("deprecation")
    public static void restoreGeoSigns(File file, World world) {
        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        for(int i = 0; i <= Integer.MAX_VALUE; i++){
            if(config.contains(String.valueOf(i))){
                double x = config.getConfigurationSection(String.valueOf(i)).getDouble("x");
                double y = config.getConfigurationSection(String.valueOf(i)).getDouble("y");
                double z = config.getConfigurationSection(String.valueOf(i)).getDouble("z");
                List<String> signText = new ArrayList<>();
                for(int l = 0;l < 4;l++){
                    signText.add(config.getConfigurationSection(String.valueOf(i)).getString(String.valueOf(l)));
                }
                Location loc = new Location(world,x,y,z);
                org.bukkit.block.Sign sign = (org.bukkit.block.Sign) loc.getBlock().getState();
                for(int j = 0; j < 4;j++ ){
                    sign.setLine(j,signText.get(j));
                }
                sign.update();
            }else{
                return;
            }
        }
    }
}
