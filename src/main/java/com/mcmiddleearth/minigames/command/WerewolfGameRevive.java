package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.WerewolfGame;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Jubo
 */
public class WerewolfGameRevive extends AbstractGameCommand{

    public WerewolfGameRevive(String... permissionNodes){
        super(1,true,permissionNodes);
        cmdGroup = CmdGroup.WEREWOLF;
        setShortDescription("/game revive playername");
        setUsageDescription("Adds a player again after he had a disconnect.");
    }

    @Override
    protected void execute(CommandSender cs, String... args){
        AbstractGame game = getGame((Player)cs);
        if(game != null && isManager((Player)cs,game) && isCorrectGameType((Player)cs,game, GameType.WEREWOLF)){
            WerewolfGame werewolf = (WerewolfGame) game;
            OfflinePlayer player = Bukkit.getPlayer(args[0]);
            if(player == null){
                sendPlayerNotFoundErrorMessage(cs);
            }else if(player.isOnline()){
                switch(werewolf.Revive((Player)player)){
                    case IN_ANOTHER_GAME -> sendInAnotherGameErrorMessage(cs, player.getName());
                    case MANAGER_OF_ANOTHER_GAME -> sendManagerOfAnotherGameErrorMessage(cs, player.getName());
                    case REVIVED -> { }
                }
            }
        }
    }

    private void sendPlayerNotFoundErrorMessage(CommandSender cs) {
        messages().sendError(cs, "Player not found.");
    }

    /** R46: in the style of 2.6.3's "You are already part of a mini game.", for the manager. */
    private void sendInAnotherGameErrorMessage(CommandSender cs, String player) {
        messages().sendError(cs, player+" is already part of a mini game.");
    }

    /** R46: {@code /game join}'s "You are already the manager of an other game.", for the manager. */
    private void sendManagerOfAnotherGameErrorMessage(CommandSender cs, String player) {
        messages().sendError(cs, player+" is already the manager of an other game.");
    }
}
