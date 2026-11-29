/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.core.GameRegistry;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.raceCheckpoint.Checkpoint;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.json.simple.parser.ParseException;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The plugin's data folders and the lookups the commands share. The state is per plugin instance (spec §8): each
 * enabled instance owns one {@code PluginData}, and the static methods reach it through that instance. 2.6.3 kept
 * these lists in static fields.
 *
 * @author Eriol_Eandur
 */
public class PluginData {

    /** The players who turned game chat off with {@code /gc !off}, by UUID. */
    private final Set<UUID> noGameChat = new HashSet<>();

    /** The lines of questionCategories.dat after its header line, as {@link #load()} read them. */
    private final List<String> questionCategories = new ArrayList<>();

    /** werewolfConfig.yml, as {@link #load()} read it. */
    private FileConfiguration werewolfBooksConfig = new YamlConfiguration();

    /**
     * True when submitted.json could not be loaded and could not be moved aside either: no submission may rewrite it
     * while the server runs (R35 c), as {@link HighscoreStore} keeps an unreadable high score file.
     */
    private boolean submissionsReadOnly = false;

    /** How a file that could not be loaded is moved aside. A test replaces it to make the move fail. */
    interface MoveAside {
        void move(java.nio.file.Path from, java.nio.file.Path to) throws IOException;
    }

    private MoveAside moveAside = (from, to) -> java.nio.file.Files.move(from, to);

    void setMoveAsideForTests(MoveAside moveAside) {
        this.moveAside = moveAside;
    }

    /** The data of the plugin instance that is enabled now. */
    private static PluginData current() {
        return MiniGamesPlugin.getPluginInstance().data();
    }

    /** Creates the data folders and files on first run. Called from onEnable. */
    public static void createDataFolders() {
        if(!dataFolder().exists()) {
            dataFolder().mkdirs();
        }

        if(!getQuestionDir().exists()) {
            getQuestionDir().mkdirs();
        }

        if(!getRaceDir().exists()) {
            getRaceDir().mkdirs();
        }

        if(!getGeoGuessrDir().exists()){
            getGeoGuessrDir().mkdirs();
        }

        if(!getWerewolfDir().exists()){
            getWerewolfDir().mkdirs();
            File werewolfConfig = new File(getWerewolfDir(),"werewolfConfig.yml");
            try {
                werewolfConfig.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        if(!getGeoGuessrRestoreDir().exists()){
            getGeoGuessrRestoreDir().mkdirs();
            File restore = new File(getGeoGuessrRestoreDir(),"restoreGeo.yml");
            try {
                restore.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        if(!getGeoGuessrBlacklist().exists()){
            try {
                getGeoGuessrBlacklist().createNewFile();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        if(!getHighscoreDir().exists()){
            getHighscoreDir().mkdirs();
            File highscore = new File(getHighscoreDir(),"highscore.yml");
            try {
                highscore.createNewFile();
                FileConfiguration config = YamlConfiguration.loadConfiguration(highscore);
                config.createSection("hide");
                config.getConfigurationSection("hide").createSection("seek");
                config.getConfigurationSection("hide").createSection("hide");
                config.save(highscore);
            } catch (IOException e) {
                e.printStackTrace();
            }
            File racetime = new File(getHighscoreDir(),"racetime.yml");
            try {
                racetime.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }
   
    public static AbstractGame getGame(Player player) {
        for(AbstractGame game : games().all()) {
            if(PlayerUtil.isSame(game.getManager(),player)) {
                return game;
            }
            if(game.getPlayers().contains(player.getUniqueId())) {
                return game;
            }
        }
        return null;
    }
    
    public static AbstractGame getGame(String name) {
        return games().byName(name).orElse(null);
    }
    
    public static boolean gameRunning() {
        for(AbstractGame game : games().all()) {
            if(game.isAnnounced()) {
                return true;
            }
        }
        return false;
    }
    
    public static void addGame(AbstractGame game) {
        games().add(game);
    }
    
    public static void removeGame(AbstractGame game) {
        games().remove(game);
    }

    private static GameRegistry games() {
        return MiniGamesPlugin.getPluginInstance().games();
    }
    
    public static boolean isInGame(Player player) {
        return games().isInAnyGame(player.getUniqueId());
    }
    
    public static boolean isManager(Player player) {
        for(AbstractGame game : games().all()) {
            if(PlayerUtil.isSame(game.getManager(),player)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Turns the player's game chat on or off. By UUID, so a second {@code /gc !off} doesn't need a second
     * {@code /gc !on}, as it did in 2.6.3's list.
     */
    public static void setGameChat(Player player, boolean b) {
        if(!b) {
            current().noGameChat.add(player.getUniqueId());
        }
        else {
            current().noGameChat.remove(player.getUniqueId());
        }
    }

    public static boolean getGameChat(OfflinePlayer player) {
        return !current().noGameChat.contains(player.getUniqueId());
    }
    
    public static void stopSpectating(Player player) {
        games().gameSpectatedBy(player.getUniqueId()).ifPresent(game -> {
            GameChatUtil.sendAllInfoMessage(player, game, player.getName()+" stopped spectating.");
            MiniGamesPlugin.getPluginInstance().messages().sendInfo(player, "You stopped spectating.");
            game.removeSpectator(player);
        });
    }
    
    public static boolean isSpectating(Player player) {
        return games().gameSpectatedBy(player.getUniqueId()).isPresent();
    }
    
    public static void cleanup() {
        Checkpoint.cleanup();
    }
    
    public static void load() {
        List<String> questionCategories = current().questionCategories;
        try {
            try (Scanner reader = new Scanner(getQuestionCategoriesFile(), StandardCharsets.UTF_8.name())) {
                questionCategories.clear();
                if(reader.hasNext()) {
                    reader.nextLine();
                }
                while(reader.hasNext()){
                    questionCategories.add(reader.nextLine());
                }
            }
        } catch (FileNotFoundException ex) {
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE, null, ex);
        }
        loadSubmittedQuestions(MiniGamesPlugin.getPluginInstance().submissions());
        current().werewolfBooksConfig = YamlConfiguration.loadConfiguration(
                new File(PluginData.getWerewolfDir(),"werewolfConfig.yml"));
    }
    
    /**
     * Loads submitted.json (the union of all its documents) into the plugin's submit quiz. The next submission
     * rewrites the whole file from memory, so a file that did not load completely is first set aside as
     * {@code submitted.json.unreadable-<time>}, and is never overwritten. When it can't be moved aside either, it
     * stays where it is and submissions are refused until the server restarts (R35 c).
     */
    static void loadSubmittedQuestions(QuizGame submissions) {
        current().submissionsReadOnly = false;
        File file = getSubmittedQuestionsFile();
        Logger log = MiniGamesPlugin.getPluginInstance().getLogger();
        if(!file.exists()) {
            log.info("No submitted questions found.");
            return;
        }
        try {
            if(submissions.loadSubmissionFile(file)) {
                setAside(file, "ends in a cut-off document (the complete ones were loaded)", log);
            }
        } catch (IOException | ParseException | RuntimeException ex) {
            setAside(file, "could not be loaded: "+ex, log);
        }
    }

    private static void setAside(File file, String why, Logger log) {
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss").format(new java.util.Date());
        java.nio.file.Path target = file.toPath().resolveSibling(file.getName()+".unreadable-"+stamp);
        try {
            for(int i = 1; java.nio.file.Files.exists(target); i++) {
                target = file.toPath().resolveSibling(file.getName()+".unreadable-"+stamp+"-"+i);
            }
            current().moveAside.move(file.toPath(), target);
            log.warning(file.getName()+" "+why+". Moved to "+target.getFileName()+".");
        } catch (IOException | RuntimeException e) {
            current().submissionsReadOnly = true;
            log.severe(file.getName()+" "+why+", and could not be moved aside: "+e+". It will not be changed while "
                    +"the server runs, so new submissions are refused. Fix or move the file and restart.");
        }
    }

    /** True when submitted.json must not be written during this run: see {@link #loadSubmittedQuestions}. */
    public static boolean submissionsReadOnly() {
        return current().submissionsReadOnly;
    }

    /**
     * True when every character is the first letter of a line of questionCategories.dat (case-sensitive), as in
     * 2.6.3. An empty line in the file is skipped; in 2.6.3 it threw inside the conversation.
     */
    public static boolean areValidCategories(String categories) {
        for(Character letter: categories.toCharArray()) {
            boolean found = false;
            for(String search: current().questionCategories) {
                if(!search.isEmpty() && search.charAt(0)==letter) {
                    found = true;
                    break;
                }
            }
            if(!found) {
                return false;
            }
        }
        return true;
    }

    public static FileConfiguration getWerewolfBooks() {return current().werewolfBooksConfig;}

    public static List<AbstractGame> getGames() {
        return games().all();
    }

    public static File getQuestionDir() {
        return new File(dataFolder(), "QuizQuestions");
    }

    public static File getWerewolfDir(){
        return new File(dataFolder(), "Werewolf");
    }

    public static File getQuestionDataTable() {
        return new File(getQuestionDir(), "questionTable.dat");
    }

    public static File getSubmittedQuestionsFile() {
        return new File(getQuestionDir(), "submitted.json");
    }

    public static File getQuestionCategoriesFile() {
        return new File(getQuestionDir(), "questionCategories.dat");
    }

    /** The category lines of questionCategories.dat, read-only. */
    public static List<String> getQuestionCategories() {
        return Collections.unmodifiableList(current().questionCategories);
    }

    public static File getRaceDir() {
        return new File(dataFolder(), "Races");
    }

    public static File getGeoGuessrDir(){return new File(dataFolder(), "GeoGuessr");}

    public static File getGeoGuessrRestoreDir(){return new File(dataFolder(), "GeoGuessrRestore");}

    public static File getHighscoreDir(){
        return new File(dataFolder(), "Highscore");
    }

    private static File getGeoGuessrBlacklist() {
        return new File(getGeoGuessrDir(), "blacklist.yml");
    }

    /** All data paths resolve from the current plugin instance, never from a cached File. */
    private static File dataFolder() {
        return MiniGamesPlugin.getPluginInstance().getDataFolder();
    }

}
