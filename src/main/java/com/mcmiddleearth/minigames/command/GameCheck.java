/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameCheck extends AbstractCommand{
    
    public GameCheck(String... permissionNodes) {
        super(0, true, permissionNodes);
        setShortDescription(": Lists all current minigames.");
        setUsageDescription(": Lists all current minigames.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        if(!PluginData.gameRunning()) {
            messages().sendInfo(cs, "There are no minigames running. Check again later.");
        } else {
            messages().sendInfo(cs, "Running minigames (click to join):");
            for(AbstractGame game : PluginData.getGames()) {
                if(game.isAnnounced()) {
                    Component entry = messages().clickable(Component.text()
                            .append(Component.text(game.getName() + ": ", NamedTextColor.DARK_AQUA))
                            .append(messages().stressed(String.valueOf(game.getType())))
                            .append(Component.text(" with "))
                            .append(messages().stressed(game.getManager().getName())).build(),
                            "/game join "+game.getName());
                    Component count;
                    if(game.isPrivat()) {
                        count = Component.text(" (Private)");
                    } else {
                        count = Component.text(" ("+ game.getPlayers().size()
                                              + (game.getPlayers().size()==1?" player)":" players)"));
                    }
                    messages().sendPlainInfo(cs, Component.text().append(entry).append(count).build());
                }
            }
        }
    }
    
}
