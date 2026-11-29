/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.listener;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
//import com.mcmiddleearth.minigames.game.CatchGame;
import com.mcmiddleearth.pluginutil.message.FancyMessage;
import com.mcmiddleearth.pluginutil.message.MessageType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;

import java.util.Optional;

/**
 * @author Eriol_Eandur
 */
public class PlayerListener implements Listener{

    private Optional<AbstractGame> gameOf(Player player) {
        return MiniGamesPlugin.getPluginInstance().games().gameOf(player.getUniqueId());
    }
    
    @EventHandler
    public void playerMove(PlayerMoveEvent event) {
        gameOf(event.getPlayer()).ifPresent(game -> game.playerMove(event));
    }

    @EventHandler
    public void playerInteract(PlayerInteractEntityEvent event){
        gameOf(event.getPlayer()).ifPresent(game -> game.playerInteract(event));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        gameOf((Player)event.getWhoClicked()).ifPresent(game -> game.onClick(event));
    }


    @EventHandler
    public void itemInteract(PlayerInteractEvent event){
        gameOf(event.getPlayer()).ifPresent(game -> game.itemInteract(event));
    }


    @EventHandler
    public void projectileLaunch(org.bukkit.event.entity.ProjectileLaunchEvent event) {
        if(event.getEntity().getShooter() instanceof Player shooter) {
            gameOf(shooter).ifPresent(game -> game.projectileLaunch(event));
        }
    }

    @EventHandler
    public void playerQuit(PlayerQuitEvent event) {
        gameOf(event.getPlayer()).ifPresent(game -> game.playerLeaveServer(event));
    }
    
    @EventHandler
    public void playerJoin(PlayerJoinEvent event) {
        Optional<AbstractGame> game = gameOf(event.getPlayer());
        if(game.isPresent()) {
            game.get().playerJoinServer(event);
        }
        else if(PluginData.gameRunning()) {
            new FancyMessage(MessageType.INFO,PluginData.getMessageUtil())
                .addClickable("There is a game going on. For more information "
                                +PluginData.getMessageUtil().STRESSED+"click here"+PluginData.getMessageUtil().INFO+" or type /game check.",
                        "/game check")
                .send(event.getPlayer());
        }
    }
    
    @EventHandler
    public void playerTeleport(PlayerTeleportEvent event) {
        gameOf(event.getPlayer()).ifPresent(game -> game.playerTeleport(event));
    }
    
    @EventHandler
    public void playerToggleFlight(PlayerToggleFlightEvent event) {
        gameOf(event.getPlayer()).ifPresent(game -> game.playerToggleFlight(event));
    }
    
    @EventHandler
    public void playerChangeGameMode(PlayerGameModeChangeEvent event) {
        gameOf(event.getPlayer()).ifPresent(game -> game.playerChangeGameMode(event));
    }
}
