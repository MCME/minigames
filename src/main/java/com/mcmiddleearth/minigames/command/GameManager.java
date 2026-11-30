/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Optional;

/**
 *
 * @author Eriol_Eandur
 */
public class GameManager extends AbstractGameCommand{
    
    public GameManager(String... permissionNodes) {
        super(1, true, permissionNodes);
        setShortDescription(": Makes another player manager of a game.");
        setUsageDescription(" <player>: Makes <player> new manager of the game. <player> must have game manager permission.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game)) {
            Player newManager = Bukkit.getServer().getPlayer(args[0]); 
            if(newManager == null) {
                sendPlayerNotFoundMessage(cs);
            }
            else {
                // R52: a player is in at most one game, as for /game join and /game revive (fix 2.1)
                if(playsInAnotherGame(newManager, game)) {
                    sendInAnotherGameErrorMessage(cs, newManager.getName());
                    return;
                }
                if(managesAnotherGame(newManager, game)) {
                    sendManagerOfAnotherGameErrorMessage(cs, newManager.getName());
                    return;
                }
                if(isAlreadyManager(newManager)) {
                    return;
                }
                if(!hasPermissions(newManager)) {
                    sendNoPermissionMessage(cs);
                }
                else {
                    game.setManager(newManager);
                    sendNewManagerMessage(cs, newManager,game.getName(), game);
                }
            }
        }
    }

    private static boolean playsInAnotherGame(Player player, AbstractGame game) {
        Optional<AbstractGame> theirs = MiniGamesPlugin.getPluginInstance().games().gameOf(player.getUniqueId());
        return theirs.isPresent() && theirs.get() != game;
    }

    private static boolean managesAnotherGame(Player player, AbstractGame game) {
        for(AbstractGame other : MiniGamesPlugin.getPluginInstance().games().all()) {
            if(other != game && PlayerUtil.isSame(other.getManager(), player)) {
                return true;
            }
        }
        return false;
    }

    private void sendPlayerNotFoundMessage(CommandSender cs) {
        messages().sendError(cs, "Player not found.");
    }

    /** R52: {@code /game revive}'s text, in the style of 2.6.3's "You are already part of a mini game.". */
    private void sendInAnotherGameErrorMessage(CommandSender cs, String player) {
        messages().sendError(cs, player+" is already part of a mini game.");
    }

    /** R52: {@code /game join}'s "You are already the manager of an other game.", for the manager. */
    private void sendManagerOfAnotherGameErrorMessage(CommandSender cs, String player) {
        messages().sendError(cs, player+" is already the manager of an other game.");
    }

    private void sendNoPermissionMessage(CommandSender cs) {
        messages().sendError(cs, "Player has no permission to manage a game (default: Guides only)");
    }

    private void sendNewManagerMessage(CommandSender cs, Player newManager, String name, AbstractGame game) {
        messages().sendInfo(cs,"You tranfered the management of the game "+name+" to "+newManager.getName()+".");
        messages().sendInfo(newManager, "You are now manager of the minigame "+name+".");
        GameChatUtil.sendAllInfoMessage(newManager, game, newManager.getName() +" is now managing this game.");
    }
    
 }
