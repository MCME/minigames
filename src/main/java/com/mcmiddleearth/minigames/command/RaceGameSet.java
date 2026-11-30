/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.RaceGame;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class RaceGameSet extends AbstractGameCommand{
    
    public RaceGameSet(String... permissionNodes) {
        super(1, true, permissionNodes);
        cmdGroup = CmdGroup.RACE;
        setShortDescription(": Defines a race game location.");
        setUsageDescription(" start|finish|checkpoint [checkpointID] [-i]: With argument 'start' or 'finish' defines the start or finish of the game. With argument 'checkpoint' defines a race checkpoint which racing players have to visit in proper order. Without further arguments after 'checkpoint' a new checkpoint is added after the last existing checkpoint. With argument 'checkpointID' the checkpoint with that ID is moved to your location. With optional argument '-i' a new checkpoint is inserted in front of the checkpoint with ID 'checkpointID'.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game)
                        && isCorrectGameType((Player) cs, game, GameType.RACE)) {
            if(game.isAnnounced()) {
                sendAlreadyAnnouncedErrorMessage(cs);
                return;
            }
            RaceGame raceGame = (RaceGame) game;
            Location loc = ((Player) cs).getLocation();
            if(args[0].equalsIgnoreCase("start")) {
                if(areaInUse(cs, raceGame, loc)) {
                    return;
                }
                if(raceGame.getCheckpointManager().setStartLocation(loc)) {
                    sendStartSetMessage(cs);
                    return;
                }
            } else if(args[0].equalsIgnoreCase("finish")) {
                if(areaInUse(cs, raceGame, loc)) {
                    return;
                }
                if(raceGame.getCheckpointManager().setFinishLocation(loc)) {
                    sendFinishSetMessage(cs);
                    return;
                }
            } else if(args[0].equalsIgnoreCase("checkpoint")) {
                if(args.length<2) {
                    if(areaInUse(cs, raceGame, loc)) {
                        return;
                    }
                    if(raceGame.getCheckpointManager().addCheckpointLocation(loc)) {
                        sendCheckpointAddedMessage(cs);
                        return;
                    }
                }
                else {
                    try {
                        int id = Integer.parseInt(args[1]);
                        if(raceGame.getCheckpointManager().isIdValid(id)) {
                            if(areaInUse(cs, raceGame, loc)) {
                                return;
                            }
                            if(args.length>2 && args[2].equals("-i")) {
                                raceGame.getCheckpointManager().insertCheckpointLocation(loc, id);
                                sendCheckpointAddedMessage(cs);
                            }
                            else {
                                raceGame.getCheckpointManager().setCheckpointLocation(loc, id);
                                sendCheckpointMovedMessage(cs);
                            }
                            return;
                        }
                        sendIdNotValidMessage(cs);
                        return;
                    }
                    catch(NumberFormatException e) {
                        sendNotANumberMessage(cs);
                        return;
                    }
                }
            } else {
                sendInvalidArgumentMessage(cs);
                return;
            }
            sendInvalidLocationMessage(cs);
        }
    }

    /** R37: true, after the error, when another live race holds the area; then nothing is placed or changed. */
    private boolean areaInUse(CommandSender cs, RaceGame raceGame, Location loc) {
        if(raceGame.nearAnotherRace(loc)) {
            messages().sendError(cs, RaceGame.AREA_IN_USE);
            return true;
        }
        return false;
    }

    private void sendStartSetMessage(CommandSender cs) {
        messages().sendInfo(cs, "Start location saved.");
    }

    private void sendFinishSetMessage(CommandSender cs) {
        messages().sendInfo(cs, "Finish location saved.");
    }

    private void sendCheckpointAddedMessage(CommandSender cs) {
        messages().sendInfo(cs, "Checkpoint saved.");
    }

    private void sendIdNotValidMessage(CommandSender cs) {
        messages().sendError(cs, "You did not specify a valid Checkpoint ID.");
    }

    private void sendNotANumberMessage(CommandSender cs) {
        messages().sendError(cs, "Not a number.");
    }

    private void sendInvalidArgumentMessage(CommandSender cs) {
        messages().sendError(cs, "Invalid Argument. Usage: /game set start|finish|checkpoint.");
    }

    private void sendInvalidLocationMessage(CommandSender cs) {
        messages().sendError(cs, "Your location is too close to another Checkpoint.");
    }

    private void sendCheckpointMovedMessage(CommandSender cs) {
        messages().sendInfo(cs, "Checkpoint moved to your location.");
    }
    
}
