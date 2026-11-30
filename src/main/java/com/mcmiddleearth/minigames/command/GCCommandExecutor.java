/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.Permissions;
import com.mcmiddleearth.minigames.core.GameRegistry;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import com.mcmiddleearth.pluginutil.StringUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * /gc: a game chat message goes to the players, the spectators and the manager of the sender's game.
 *
 * @author Eriol_Eandur
 */
public class GCCommandExecutor implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender cs, Command cmnd, String label, String[] args) {
        // the command's own name, not the label: /minigames:gc arrives with that label
        String name = cmnd != null ? cmnd.getName() : label;
        if(!"gc".equalsIgnoreCase(name)) {
            return false;
        }
        if(!cs.hasPermission(Permissions.USER)) {
            sendNoPermsErrorMessage(cs);
            return true;
        }
        if(args == null || args.length == 0) {
            sendNoMessageErrorMessage(cs);
            return true;
        }
        if(args[0].equals("!off")) {
            if(!(cs instanceof Player)) {
                sendNoPlayerMessage(cs);
            }
            else {
                PluginData.setGameChat((Player) cs, false);
                sendGameChatOffMessage(cs);
            }
            return true;
        }
        if(args[0].equals("!on")) {
            if(!(cs instanceof Player)) {
                sendNoPlayerMessage(cs);
            }
            else {
                PluginData.setGameChat((Player) cs,true);
                sendGameChatOnMessage(cs);
            }
            return true;
        }
        Set<Player> recipients = new LinkedHashSet<>();
        GameRegistry games = MiniGamesPlugin.getPluginInstance().games();
        if(cs instanceof Player) {
            Optional<AbstractGame> game = gameOfSender((Player) cs, games);
            if(game.isEmpty()) {
                sendNotInGameMessage(cs);
                return true;
            }
            PluginData.setGameChat((Player) cs,true);
            addMembers(recipients, game.get());
        }
        else {
            for(AbstractGame game : games.all()) {
                addMembers(recipients, game);
            }
        }
        String text = StringUtil.concat(args);
        for(Player recipient : recipients) {
            if(PluginData.getGameChat(recipient)) {
                GameChatUtil.sendChatMessage(cs, recipient, text);
            }
        }
        return true;
    }

    /** The game the sender plays in, spectates or manages. */
    private Optional<AbstractGame> gameOfSender(Player sender, GameRegistry games) {
        UUID id = sender.getUniqueId();
        Optional<AbstractGame> game = games.gameOf(id);
        if(game.isEmpty()) {
            game = games.gameSpectatedBy(id);
        }
        if(game.isEmpty()) {
            game = games.all().stream().filter(g -> PlayerUtil.isSame(g.getManager(), sender)).findFirst();
        }
        return game;
    }

    private void addMembers(Set<Player> recipients, AbstractGame game) {
        recipients.addAll(game.getOnlinePlayers());
        recipients.addAll(game.getOnlineSpectators());
        if(game.getManager() != null) {
            Player manager = PlayerUtil.getOnlinePlayer(game.getManager());
            if(manager != null) {
                recipients.add(manager);
            }
        }
    }

    private void sendNoPermsErrorMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(cs, "You don't have permission to run this command.");
    }

    private void sendNoMessageErrorMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(cs, "You can send a game chat message with /gc <message>. "
                                         +"You can switch on/off game chat with /gc !on|!off");
    }

    private void sendNotInGameMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(cs, "You are not in a game.");
    }

    private void sendNoPlayerMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(cs, "You need to be a player to issue this command.");
    }

    private void sendGameChatOffMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendInfo(cs,"You switched game chat messages OFF.");
    }

    private void sendGameChatOnMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendInfo(cs,"You switched game chat messages ON.");
    }
}
