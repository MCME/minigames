/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames;

import com.mcmiddleearth.minigames.command.GCCommandExecutor;
import com.mcmiddleearth.minigames.core.GameRegistry;
import com.mcmiddleearth.minigames.core.SnapshotStore;
import com.mcmiddleearth.minigames.command.GameCommandExecutor;
import com.mcmiddleearth.minigames.data.HighscoreStore;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrSignBackup;
import com.mcmiddleearth.minigames.input.ChatGuard;
import com.mcmiddleearth.minigames.input.Confirmations;
import com.mcmiddleearth.minigames.input.CustomClickListeners;
import com.mcmiddleearth.minigames.input.DialogPort;
import com.mcmiddleearth.minigames.input.DialogTracker;
import com.mcmiddleearth.minigames.input.Forms;
import com.mcmiddleearth.minigames.input.PaperDialogPort;
import com.mcmiddleearth.minigames.game.MapVisibility;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.quizQuestion.QuestionForms;
import com.mcmiddleearth.minigames.listener.GuidebookListener;
import com.mcmiddleearth.minigames.listener.PlayerListener;
import com.mcmiddleearth.minigames.tabCompleter.TabComplete;
import com.mcmiddleearth.minigames.text.Announcer;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.pluginutil.EntityUtil;
import com.mcmiddleearth.minigames.game.AbstractGame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.logging.Level;

/**
 *
 * @author Eriol_Eandur
 */
public class MiniGamesPlugin extends JavaPlugin{
 
    private static MiniGamesPlugin pluginInstance;

    private final GameRegistry games = new GameRegistry();
    private final PluginData data = new PluginData();
    private final SnapshotStore snapshots = new SnapshotStore(this::getLogger);
    private final Messages messages = new Messages();
    private final Announcer announcer = new Announcer(this);
    private HighscoreStore highscores;
    private DialogPort dialogs = new PaperDialogPort(this);
    private MapVisibility mapVisibility = MapVisibility.DYNMAP;
    private final DialogTracker dialogTracker = new DialogTracker(this::dialogs, messages, this::getLogger);
    private final ChatGuard chatGuard = new ChatGuard();
    private final GeoGuessrSignBackup geoSignBackup = new GeoGuessrSignBackup();
    private final Confirmations confirmations = new Confirmations(this);
    private final Forms forms = new Forms(this);
    private final QuestionForms questionForms = new QuestionForms(this);
    private QuizGame submissions;

    @Override
    public void onEnable() {
        pluginInstance = this;
        EntityUtil.init(this);
        PluginData.createDataFolders();
        highscores = new HighscoreStore(PluginData.getHighscoreDir().toPath(), getLogger());
        // R21: made here, from this enabled instance, and filled from submitted.json by PluginData.load. 2.6.3 made it
        // once at class load, so a reload loaded the file into the same quiz a second time.
        submissions = new QuizGame(null, "submitQuestions");
        PluginData.load();
        saveDefaultConfig();   // writes the jar's config.yml only when the file is missing; never overwrites
        announcer.start();
        getServer().getPluginManager().registerEvents(new PlayerListener(), this);
        // R28: leftover race markers are restored once every plugin has loaded its worlds (Multiverse worlds
        // aren't there yet during onEnable). A .res naming a world that is still missing then is set aside.
        // R33: by then every plugin has registered its listeners, so the other readers of typed answers are known.
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onServerLoad(ServerLoadEvent event) {
                PluginData.cleanup();
                CustomClickListeners.warnAboutOthers(MiniGamesPlugin.this, getLogger());
            }
        }, this);
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onQuit(PlayerQuitEvent event) {
                dialogTracker.cleared(event.getPlayer().getUniqueId());
                chatGuard.clear(event.getPlayer().getUniqueId());
            }
        }, this);
        // R41: an open question's or guess's chat line never reaches public chat
        getServer().getPluginManager().registerEvents(chatGuard, this);
        GameCommandExecutor gameCommands = new GameCommandExecutor();
        gameCommands.registerListeners(this);
        getCommand("game").setExecutor(gameCommands);
        getCommand("game").setTabCompleter(new TabComplete());
        getCommand("gc").setExecutor(new GCCommandExecutor());
        registerGuidebookListener();
        this.getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getLogger().info("Enabled!");
    }

    /**
     * Guidebook welcomes are hidden in GeoGuessr through Guidebook's send event. Guidebook 1.2.0 has no such event
     * (it first appears in 2.0.1), so the listener is registered only when Guidebook is enabled and the event class
     * exists. This class never names the event type, so a missing class can't break enabling.
     */
    private void registerGuidebookListener() {
        if (getServer().getPluginManager().isPluginEnabled("Guidebook") && guidebookEventAvailable(getClassLoader())) {
            getServer().getPluginManager().registerEvents(new GuidebookListener(), this);
        } else {
            getLogger().info("Guidebook is missing or older than 2.0.1, so its welcomes aren't hidden in GeoGuessr.");
        }
    }

    /** True when Guidebook's send event can be loaded: it exists from Guidebook 2.0.1 on. */
    public static boolean guidebookEventAvailable(ClassLoader loader) {
        try {
            Class.forName("com.mcmiddleearth.guidebook.events.GuidebookSendEvent", false, loader);
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    @Override
    public void onDisable() {
        endAllGamesForShutdown();
        pluginInstance = null;
    }

    /**
     * Ends every running game at once. Runs from onDisable, where Paper has already cleared isEnabled and
     * scheduling throws: nothing here may schedule a task. Each game's lifecycle cancels its own tasks. A round that
     * is still on ends without a result (R45).
     */
    public void endAllGamesForShutdown() {
        for (AbstractGame game : new ArrayList<>(games.all())) {
            try {
                game.end(null, AbstractGame.EndReason.SERVER_STOP);
            } catch (RuntimeException e) {
                getLogger().log(Level.SEVERE, "Could not end game " + game.getName() + " cleanly.", e);
                games.remove(game);
            }
        }
        snapshots.restoreAllOnline();
    }

    /** The registry of all games on this server. */
    public GameRegistry games() {
        return games;
    }

    /** The game chat switches, the question categories and the Werewolf roles of this instance. */
    public PluginData data() {
        return data;
    }

    /** The player snapshots of fix 1.16. */
    public SnapshotStore snapshots() {
        return snapshots;
    }

    /** The one shared copy of the high scores and race times (fix 1.4). */
    public HighscoreStore highscores() {
        return highscores;
    }

    /** The chat broadcast and Discord post for a new game. */
    public Announcer announcer() {
        return announcer;
    }

    /** Every message to a player is built here. */
    public Messages messages() {
        return messages;
    }

    /** The dialog port: Paper's dialogs in production. */
    public DialogPort dialogs() {
        return dialogs;
    }

    /** Tests swap in a fake port, because MockBukkit can't build dialogs. */
    public void setDialogPortForTests(DialogPort port) {
        this.dialogs = port;
    }

    /** What a game made from now on does to the Dynmap map: Dynmap through PluginUtils on a server. */
    public MapVisibility mapVisibility() {
        return mapVisibility;
    }

    /** Tests swap in their own, because Dynmap is absent there. */
    public void setMapVisibilityForTests(MapVisibility mapVisibility) {
        this.mapVisibility = mapVisibility;
    }

    /** What MiniGames last showed each player, so it only ever closes its own dialog. */
    public DialogTracker dialogTracker() {
        return dialogTracker;
    }

    /** Holds back the public chat of players who have a quiz question or a GeoGuessr guess open (R41). */
    public ChatGuard chatGuard() {
        return chatGuard;
    }

    /** restoreGeo.yml: the hidden sign text of every live GeoGuessr round (R42). */
    public GeoGuessrSignBackup geoSignBackup() {
        return geoSignBackup;
    }

    /** Yes/no questions (fix 1.12). */
    public Confirmations confirmations() {
        return confirmations;
    }

    /** Forms with several fields, a Save and a Cancel button (spec §5.2). */
    public Forms forms() {
        return forms;
    }

    /** The question forms: create, submit and edit a quiz question. */
    public QuestionForms questionForms() {
        return questionForms;
    }

    /**
     * The hidden quiz that holds the questions players submitted since the last review: what submitted.json holds. It
     * is in no game list. Made anew at every enable (R21).
     */
    public QuizGame submissions() {
        return submissions;
    }

    public static MiniGamesPlugin getPluginInstance() {
        return pluginInstance;
    }

}
