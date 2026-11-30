/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GeoGuessrGame;
import com.mcmiddleearth.minigames.game.QuizGame;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameRestart extends AbstractGameCommand{
    
    public GameRestart(String... permissionNodes) {
        super(0, true, permissionNodes);
        cmdGroup = CmdGroup.LORE_QUIZ;
        setShortDescription(": Restarts a game.");
        setUsageDescription(": Restarts a game which is resetting all scores and marking all questions as not answered.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player)cs);
        if(game != null && isManager((Player)cs,game)){
            if(game instanceof GeoGuessrGame){
                GeoGuessrGame geogame = (GeoGuessrGame) game;
                boolean started = geogame.readWarps((Player)cs, warps -> {
                    if(warps.isEmpty()) {
                        messages().sendError(cs, "No public warps were found for this world.");
                    } else if(!geogame.restartGame(warps)) {
                        messages().sendError(cs, "No usable warps are left in this area (check the area and the blacklist).");
                    } else {
                        sendResetGameMessage(cs);
                    }
                });
                if(!started) {
                    messages().sendError(cs, "The warps are still being read. Please wait a moment.");
                }
                return;
            }else if(game instanceof QuizGame){
                QuizGame quizgame = (QuizGame) game;
                quizgame.resetQuestions();
            }
            sendResetGameMessage(cs);
        }
    }

    private void sendResetGameMessage(CommandSender cs) {
        messages().sendInfo(cs, "You restarted the game.");
    }
    
}
