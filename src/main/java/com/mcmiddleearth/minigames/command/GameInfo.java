/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameInfo extends AbstractGameCommand{
    
    public GameInfo(String... permissionNodes) {
        super(0, true, permissionNodes);
        setShortDescription(": Displays informations about a game.");
        setUsageDescription(": Displays the manager and the number of players participating a game.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game;
        Component messageHead = Component.empty();
        if(args.length==0) {
            game = getGame((Player) cs);
            if(game == null) {
                return;
            }
            messageHead=Component.text("You are in a ");
        } else {
            game = PluginData.getGame(args[0]);
            if(game!=null) {
                messageHead=Component.text().append(messages().stressed(game.getName()))
                                           .append(Component.text(" is a ")).build();
            }
        }
        if(game == null) {
            sendGameNotFoundMessage(cs);
        } else {
            messages().sendInfo(cs, Component.text().append(messageHead)
                                            .append(messages().stressed(String.valueOf(game.getType())))
                                            .append(Component.text(" game.")).build());
            messages().sendPlainInfo(cs, Component.text().append(Component.text("Game manager is "))
                                                    .append(messages().stressed(game.getManager().getName()))
                                                    .append(Component.text(".")).build());
            if(game.getPlayers().size()<=0) {
                messages().sendPlainInfo(cs, "No players within the game.");
            }
            else {
                messages().sendPlainInfo(cs, "Players in the game are:");
                Component playerNames = Component.empty();
                boolean first = true;
                for(UUID player : game.getPlayers()) {
                    if(!first) {
                        playerNames = playerNames.append(Component.text(", "));
                    }
                    first = false;
                    playerNames = playerNames.append(messages().stressed(String.valueOf(Bukkit.getOfflinePlayer(player).getName())));
                }
                messages().sendPlainInfo(cs, playerNames);
            }
        }
    }

    private void sendGameNotFoundMessage(CommandSender cs) {
        messages().sendError(cs, "No game found by that name.");
    }
    
 }
