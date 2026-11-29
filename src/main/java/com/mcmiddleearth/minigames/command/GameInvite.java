/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.game.AbstractGame;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameInvite extends AbstractGameCommand{
    
    public GameInvite(String... permissionNodes) {
        super(1, true, permissionNodes);
        setShortDescription(": Invites a player to join a game.");
        setUsageDescription(" <player>: Invites <player> to join the game. This is needed if '/game deny join' was used.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game!=null && isManager((Player) cs, game)) {
            Player player = Bukkit.getPlayer(args[0]);
            if(player != null) {
                game.invite(player);
                sendPlayerInvited(cs, player, game);
            }
            else {
                sendNotFoundMessage(cs);
            }
        }
    }
    
    private void sendPlayerInvited(CommandSender cs, Player player, AbstractGame game) {
        messages().sendInfo(cs, "You invited "+player.getName()+" to your game.");
            messages().sendInfo(player, messages().clickable(Component.text()
                    .append(messages().stressed(cs.getName()))
                    .append(Component.text(" invited you to a "))
                    .append(messages().stressed(game.getType().toString()))
                    .append(Component.text(" game. "))
                    .append(messages().stressed("Click here"))
                    .append(Component.text(" to join or type in chat: /game join "+game.getName())).build(),
                    "/game join "+game.getName()));
    }

    private void sendNotFoundMessage(CommandSender cs) {
        messages().sendError(cs, "Player not found, you need to type in the full name and the player needs to be online.");
    }
}
