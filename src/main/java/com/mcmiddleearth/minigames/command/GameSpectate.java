/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameSpectate extends AbstractGameCommand{
    
    public GameSpectate(String... permissionNodes) {
        super(1, true, permissionNodes);
        setShortDescription(": Spectate at a game.");
        setUsageDescription(" <gamename>: Displays the game's scoreboard to a player spectating the game. Use optional argument '!off' to stop spectating.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        if(args[0].equalsIgnoreCase("!off")) {
            PluginData.stopSpectating((Player)cs);
            return;
        }
        if(!isAlreadyInGame((Player)cs) && !isAlreadyManager((Player) cs)) {
            AbstractGame game = PluginData.getGame(args[0]);
            if(game == null) {
                sendNoSuchGameErrorMessage(cs);
            }
            else {
                if(game.isBanned((Player) cs)) {
                    sendPlayerBannedMessage(cs);
                }
                else {
                    if(game.isSpectateAllowed()) {
                        game.addSpectator((Player) cs);
                        PluginData.setGameChat((Player) cs,true);
                        sendPlayerSpectatesMessage(cs, game);
                    }
                    else {
                        sendSpectateNotAllowedMessage(cs);
                    }
                }
            }
        }
    }
    
    public void sendPlayerSpectatesMessage(CommandSender cs, AbstractGame game) {
        messages().sendInfo(cs, Component.text().append(Component.text("You now spectate at the "))
                                   .append(messages().stressed(game.getType().toString()))
                                   .append(Component.text(" game '"+ game.getName()
                                   +"'. Please use the game chat whith "))
                                   .append(messages().stressed("/gc <message>")).build());
        GameChatUtil.sendAllInfoMessage(cs, game, Component.text().append(messages().stressed(cs.getName()))
                                                          .append(Component.text(" now spectates at the game.")).build());
    }

    public void sendNoSuchGameErrorMessage(CommandSender cs) {
        messages().sendError(cs, "No minigame with that name.");
    }

    private void sendPlayerBannedMessage(CommandSender cs) {
        messages().sendError(cs, "You are banned from this minigame.");
    }

    private void sendSpectateNotAllowedMessage(CommandSender cs) {
        messages().sendError(cs, "It is not allowed to spectate at this game.");
    }

 }
