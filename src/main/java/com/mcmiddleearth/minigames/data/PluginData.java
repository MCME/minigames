/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.conversation.confirmation.ConfirmationFactory;
import com.mcmiddleearth.minigames.core.GameRegistry;
import com.mcmiddleearth.minigames.conversation.quiz.CreateQuestionConversationFactory;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.raceCheckpoint.Checkpoint;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import com.mcmiddleearth.pluginutil.message.MessageUtil;
import org.bukkit.Bukkit;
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
import java.util.List;
import java.util.Scanner;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 *
 * @author Eriol_Eandur
 */
public class PluginData {
    
    private final static MessageUtil messageUtil = new MessageUtil();
    private static CreateQuestionConversationFactory createQuestionFactory;
    private static ConfirmationFactory confirmationFactory;
    
    private static final List<OfflinePlayer> noGameChat = new ArrayList<>();
    
    static final QuizGame questionSubmitGame = new QuizGame(null, "submitQuestions");
    private static final List<String> questionCategories = new ArrayList<>();


    private static FileConfiguration werewolfBooksConfig;
    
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
   
    public static void createConversationFactories() {
        createQuestionFactory = new CreateQuestionConversationFactory(MiniGamesPlugin.getPluginInstance());
        confirmationFactory = new ConfirmationFactory(MiniGamesPlugin.getPluginInstance());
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

    public static void setGameChat(Player player, boolean b) {
        if(!b) {
            noGameChat.add(player);
        }
        else {
            noGameChat.remove(player);
        }
    }

    public static boolean getGameChat(OfflinePlayer player) {
        for(OfflinePlayer search: noGameChat) {
            if(PlayerUtil.isSame(search,player)) {
                return false;
            }
        }
       return true;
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
        loadSubmittedQuestions();
        werewolfBooksConfig = YamlConfiguration.loadConfiguration(new File(PluginData.getWerewolfDir(),"werewolfConfig.yml"));
    }
    
    /**
     * Loads submitted.json (the union of all its documents). The next submission rewrites the whole file from
     * memory, so a file that did not load completely is first set aside as {@code submitted.json.unreadable-<time>},
     * and is never overwritten.
     */
    static void loadSubmittedQuestions() {
        File file = getSubmittedQuestionsFile();
        Logger log = MiniGamesPlugin.getPluginInstance().getLogger();
        if(!file.exists()) {
            log.info("No submitted questions found.");
            return;
        }
        try {
            if(questionSubmitGame.loadSubmissionFile(file)) {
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
            java.nio.file.Files.move(file.toPath(), target);
            log.warning(file.getName()+" "+why+". Moved to "+target.getFileName()+".");
        } catch (IOException e) {
            log.severe(file.getName()+" "+why+", and could not be moved aside: "+e);
        }
    }

    public static boolean areValidCategories(String categories) {
        for(Character letter: categories.toCharArray()) {
            boolean found = false;
            for(String search: questionCategories) {
                if(search.charAt(0)==letter) {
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

    public static FileConfiguration getWerewolfBooks() {return werewolfBooksConfig;}

    /**
     * The PluginUtils message helper. Only the game subclasses, the conversations, the scoreboards and the BungeeCord
     * strings in AbstractGame still use it; they convert in their own tasks, and then this goes.
     */
    public static MessageUtil getMessageUtil() {
        return messageUtil;
    }

    public static CreateQuestionConversationFactory getCreateQuestionFactory() {
        return createQuestionFactory;
    }

    public static ConfirmationFactory getConfirmationFactory() {
        return confirmationFactory;
    }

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

    public static QuizGame getQuestionSubmitGame() {
        return questionSubmitGame;
    }

    public static File getQuestionCategoriesFile() {
        return new File(getQuestionDir(), "questionCategories.dat");
    }

    public static List<String> getQuestionCategories() {
        return questionCategories;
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
