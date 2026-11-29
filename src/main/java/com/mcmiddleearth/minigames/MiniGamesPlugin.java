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
import com.mcmiddleearth.minigames.listener.PlayerListener;
import com.mcmiddleearth.minigames.tabCompleter.TabComplete;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.pluginutil.EntityUtil;
import com.mcmiddleearth.minigames.game.AbstractGame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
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
    private final SnapshotStore snapshots = new SnapshotStore();
    private final Messages messages = new Messages();
    private HighscoreStore highscores;

    static String discordChannel;
    static String discordEmoji;
    static String discordTag;
    static boolean discordEnabled;

    @Override
    public void onEnable() {
        pluginInstance = this;
        EntityUtil.init(this);
        PluginData.getMessageUtil().setPluginName("MiniGames");
        PluginData.createDataFolders();
        highscores = new HighscoreStore(PluginData.getHighscoreDir().toPath(), getLogger());
        PluginData.load();
        discordEnabled = getConfig().contains("discord");
        discordChannel = getConfig().getString("discord.channel", null);
        discordEmoji = getConfig().getString("discord.emoji", "");
        discordTag = getConfig().getString("discord.tag", "");
        getServer().getPluginManager().registerEvents(new PlayerListener(), this);
        // R28: leftover race markers are restored once every plugin has loaded its worlds (Multiverse worlds
        // aren't there yet during onEnable). A .res naming a world that is still missing then is set aside.
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onServerLoad(ServerLoadEvent event) {
                PluginData.cleanup();
            }
        }, this);
        GameCommandExecutor gameCommands = new GameCommandExecutor();
        gameCommands.registerListeners(this);
        getCommand("game").setExecutor(gameCommands);
        getCommand("game").setTabCompleter(new TabComplete());
        getCommand("gc").setExecutor(new GCCommandExecutor());
        PluginData.createConversationFactories();
        this.getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getLogger().info("Enabled!");
    }

    @Override
    public void onDisable() {
        endAllGamesForShutdown();
        pluginInstance = null;
    }

    /**
     * Ends every running game at once. Runs from onDisable, where Paper has already cleared isEnabled and
     * scheduling throws: nothing here may schedule a task. Each game's lifecycle cancels its own tasks.
     */
    public void endAllGamesForShutdown() {
        for (AbstractGame game : new ArrayList<>(games.all())) {
            try {
                game.end(null);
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

    /** The player snapshots of fix 1.16. */
    public SnapshotStore snapshots() {
        return snapshots;
    }

    /** The one shared copy of the high scores and race times (fix 1.4). */
    public HighscoreStore highscores() {
        return highscores;
    }

    /** Every message to a player is built here. */
    public Messages messages() {
        return messages;
    }

    public static MiniGamesPlugin getPluginInstance() {
        return pluginInstance;
    }

    public static String getDiscordChannel() {
        return discordChannel;
    }

    public static String getDiscordEmoji() {
        return discordEmoji;
    }

    public static String getDiscordTag() {
        return discordTag;
    }

    public static boolean isDiscordEnabled() {
        return discordEnabled;
    }

}
