/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames;

import com.mcmiddleearth.minigames.bungee.Channel;
import com.mcmiddleearth.minigames.command.GCCommandExecutor;
import com.mcmiddleearth.minigames.command.GameCommandExecutor;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.listener.GuidebookListener;
import com.mcmiddleearth.minigames.listener.PlayerListener;
import com.mcmiddleearth.minigames.tabCompleter.TabComplete;
import com.mcmiddleearth.pluginutil.EntityUtil;
import org.bukkit.plugin.java.JavaPlugin;

/**
 *
 * @author Eriol_Eandur
 */
public class MiniGamesPlugin extends JavaPlugin{
 
    private static MiniGamesPlugin pluginInstance;

    @Override
    public void onEnable() {
        pluginInstance = this;
        EntityUtil.init(this);
        PluginData.getMessageUtil().setPluginName("MiniGames");
        PluginData.cleanup();
        PluginData.load();
        getServer().getPluginManager().registerEvents(new PlayerListener(), this);
        // Guidebook is a soft dependency: touching its event class without it installed would fail to load
        if (getServer().getPluginManager().isPluginEnabled("Guidebook")) {
            getServer().getPluginManager().registerEvents(new GuidebookListener(), this);
        }
        getCommand("game").setExecutor(new GameCommandExecutor());
        getCommand("game").setTabCompleter(new TabComplete());
        getCommand("gc").setExecutor(new GCCommandExecutor());
        PluginData.createConversationFactories();
        this.getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getLogger().info("Enabled!");
    }

    public static MiniGamesPlugin getPluginInstance() {
        return pluginInstance;
    }
}
