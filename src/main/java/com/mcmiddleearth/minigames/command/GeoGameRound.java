package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.GeoGuessrGame;
import com.mcmiddleearth.pluginutil.StringUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Jubo
 */

public class GeoGameRound extends AbstractGameCommand{

    public GeoGameRound(String... permissionNodes){
        super(1,true,permissionNodes);
        cmdGroup = CmdGroup.GEO_GUESSR;
        setShortDescription(": TPs to next warp.");
        setUsageDescription("/game send (radius) (time) . Teleports all game participants to the next Warp. If only one parameter is given it sets the time to 30 seconds.");
    }

    @Override
    protected void execute(CommandSender cs, String... args){
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game) && isCorrectGameType((Player) cs,game, GameType.GEO_GUESSR)){
            GeoGuessrGame geogame = (GeoGuessrGame) game;
            if(geogame.isPlayerInRound()){
                sendPlayerinRound(cs);
                return;
            }
            if(game.countOnlinePlayer() < 2){   // needs to be switched to 2 after testing
                sendNotEnoughPlayerErrorMessage(cs);
            }
            else{
                int radius = StringUtil.parseInt(args[0]);
                int time = 0;
                if(radius >= 5) {
                    if(geogame.nextRoundOverlapsAnotherRound(radius)) {
                        sendAreaInUse(cs);
                        return;
                    }
                    if(!geogame.isStarted()){
                       time = geogame.startTimer();
                        geogame.startCountdown();
                    }
                    geogame.setGuessRadius(radius);
                    if(args.length>1){
                        int guessTime = StringUtil.parseInt(args[1]);
                        geogame.setGuessTime(guessTime);
                    }
                    geogame.runLater(geogame::sendRound, (20L*time)+1);
                }else {
                    sendRadiusToSmall(cs);
                }
            }
        }
    }
    /** R42: two rounds in one place would hide the same signs twice and send both games' players there. */
    private void sendAreaInUse(CommandSender cs){
        messages().sendError(cs, GeoGuessrGame.AREA_IN_USE);
    }
    private void sendRadiusToSmall(CommandSender cs){
        messages().sendError(cs, "The radius can´t be smaller than 5.");
    }
    private void sendNotEnoughPlayerErrorMessage(CommandSender cs) {
        messages().sendError(cs, "Not enough players in game. Minimum is two.");
    }
    private void sendPlayerinRound(CommandSender cs) {
        messages().sendError(cs, "Wait until all players finished this round.");
    }
}
