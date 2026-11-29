/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameLeave extends AbstractGameCommand{
    
    public GameLeave(String... permissionNodes) {
        super(0, true, permissionNodes);
        setShortDescription(": Leaves a minigame.");
        setUsageDescription(": The player issuing the command leaves the game he is participating.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null) {
            if(game.isInGame((Player) cs)) {
                game.removePlayer((Player) cs);
                sendPlayerLeaveMessage(cs, game);
            }
            else {
                sendManagerCantLeaveErrorMessage(cs);
            }
        }
    }
    
    public void sendPlayerLeaveMessage(CommandSender cs, AbstractGame game) {
        messages().sendInfo(cs, "You left the minigame "+game.getName()+".");
        GameChatUtil.sendAllInfoMessage(cs, game, cs.getName() +" left this game.");
    }

    private void sendManagerCantLeaveErrorMessage(CommandSender cs) {
        messages().sendError(cs, Component.text().append(Component.text("You are not part of a game. You can end a game you manage with: "))
                .append(messages().suggestable(messages().errorStressed("/game end"), "/game end")).build());
    }

 }
