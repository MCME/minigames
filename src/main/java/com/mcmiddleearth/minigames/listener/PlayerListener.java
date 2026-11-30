/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.listener;

import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
//import com.mcmiddleearth.minigames.game.CatchGame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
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

    /** The Switchables screen goes by its holder, not by the clicker's game: a manager may not be a player (R35 q). */
    @EventHandler
    public void onClick(InventoryClickEvent event) {
        AbstractGame.switchablesShownIn(event.getView()).ifPresent(game -> game.onClick(event));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        AbstractGame.switchablesShownIn(event.getView()).ifPresent(game -> game.onDrag(event));
    }


    @EventHandler
    public void itemInteract(PlayerInteractEvent event){
        gameOf(event.getPlayer()).ifPresent(game -> game.itemInteract(event));
    }


    @EventHandler
    public void playerQuit(PlayerQuitEvent event) {
        gameOf(event.getPlayer()).ifPresent(game -> game.playerLeaveServer(event));
    }
    
    @EventHandler
    public void playerJoin(PlayerJoinEvent event) {
        MiniGamesPlugin.getPluginInstance().snapshots().onJoin(event.getPlayer());
        Optional<AbstractGame> game = gameOf(event.getPlayer());
        if(game.isPresent()) {
            game.get().playerJoinServer(event);
        }
        else if(PluginData.gameRunning()) {
            MiniGamesPlugin.getPluginInstance().messages().sendInfo(event.getPlayer(),
                    MiniGamesPlugin.getPluginInstance().messages().clickable(Component.text()
                        .append(Component.text("There is a game going on. For more information "))
                        .append(MiniGamesPlugin.getPluginInstance().messages().stressed("click here"))
                        .append(Component.text(" or type /game check.")).build(), "/game check"));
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
