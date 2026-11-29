package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.GeoGuessrGame;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Jubo
 */

public class GeoGameSetRounds extends AbstractGameCommand{

    public GeoGameSetRounds(String... permissionNodes){
        super(1,true,permissionNodes);
        cmdGroup = CmdGroup.GEO_GUESSR;
        setShortDescription("Sets the number of rounds.");
        setUsageDescription("Sets the number of rounds. Default is 5 ");
    }

    @Override
    protected void execute(CommandSender cs, String... args){
        AbstractGame game = getGame((Player)cs);
        if(game != null && isManager((Player)cs, game) && isCorrectGameType((Player)cs,game, GameType.GEO_GUESSR) && !(game.isAnnounced())) {
            GeoGuessrGame geogame = (GeoGuessrGame) game;
            if(!geogame.isStarted()) {
                int rounds;
                try {
                    rounds = Integer.parseInt(args[0]);
                } catch (NumberFormatException e) {
                    sendNotANumberMessage(cs);
                    return;
                }
                if (rounds > 0) {
                    geogame.setRoundNumber(rounds);
                    sendRoundsSet(cs, String.valueOf(rounds));
                } else {
                    sendRoundsMustBePositiveErrorMessage(cs);
                }
            }else{
                sendGameStarted(cs);
            }

        }

    }
    private void sendNotANumberMessage(CommandSender cs) {
        messages().sendError(cs, "Not a number.");
    }
    private void sendGameStarted(CommandSender cs){
        messages().sendError(cs,"The game has already started.");
    }
    private void sendRoundsMustBePositiveErrorMessage(CommandSender cs) {
        messages().sendError(cs, "The number of rounds must be >= 1.");
    }
    private void sendRoundsSet(CommandSender cs, String roundNumber){
        String String_area = "You set the round-number to " + roundNumber + ".";
        messages().sendInfo(cs,String_area);
    }

}