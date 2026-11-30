package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.WerewolfGame;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Jubo
 */
public class WerewolfGameEliminate extends AbstractGameCommand{

    public WerewolfGameEliminate(String... permissionNodes){
        super(1,true,permissionNodes);
        cmdGroup = CmdGroup.WEREWOLF;
        setShortDescription("Elimintas a player");
        setUsageDescription("/game eliminate playername");
    }

    @Override
    protected void execute(CommandSender cs, String... args){
        AbstractGame game = getGame((Player)cs);
        if(game != null && isManager((Player)cs,game) && isCorrectGameType((Player)cs,game, GameType.WEREWOLF)){
            WerewolfGame werewolf = (WerewolfGame) game;
            OfflinePlayer player = game.getPlayer(args[0]);
            if(player == null){
                sendPlayerNotFoundErrorMessage(cs);
            }else if(!(player instanceof Player) || !player.isOnline()){
                sendPlayerOfflineErrorMessage(cs);
            }else{
                werewolf.eliminate((Player)player);
            }
        }
    }

    private void sendPlayerOfflineErrorMessage(CommandSender cs) {
        messages().sendError(cs, "That player is not online.");
    }

    private void sendPlayerNotFoundErrorMessage(CommandSender cs) {
        messages().sendError(cs, "Player not found.");
    }
}
