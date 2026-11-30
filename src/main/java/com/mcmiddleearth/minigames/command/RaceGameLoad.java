/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.FileNames;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.RaceGame;
import java.io.File;
import java.util.Optional;
import java.io.FileNotFoundException;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.json.simple.parser.ParseException;

/**
 *
 * @author Eriol_Eandur
 */
public class RaceGameLoad extends AbstractGameCommand{
    
    public RaceGameLoad(String... permissionNodes) {
        super(0, true, permissionNodes);
        cmdGroup = CmdGroup.RACE;
        setShortDescription(": Loads a race from data file.");
        setUsageDescription(" <filename>: Loads race locations and markers from the file <filename>.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game) 
                        && isCorrectGameType((Player) cs, game, GameType.RACE)) {
            if(args.length==0) {
                dispatch(cs, "files", "race");
                return;
            }
            RaceGame raceGame = (RaceGame) game;
            Optional<File> resolved = FileNames.resolve(PluginData.getRaceDir(), args[0], "json");
            if(resolved.isEmpty()) {
                sendInvalidFileNameMessage(cs);
                return;
            }
            File file = resolved.get();
            try {
                if(!raceGame.getCheckpointManager().loadRace(file, raceGame::nearAnotherRace)) {
                    messages().sendError(cs, RaceGame.AREA_IN_USE);
                    return;
                }
                raceGame.setRaceName(args[0]);
                sendRaceLoadedMessage(cs);
            } catch (FileNotFoundException ex) {
                sendFileNotFoundMessage(cs);
            } catch (ParseException ex) {
                sendInvalidFileMessage(cs);
            }
        }
    }

    private void sendRaceLoadedMessage(CommandSender cs) {
        messages().sendInfo(cs, "Race loaded from file.");
    }

    private void sendFileNotFoundMessage(CommandSender cs) {
        messages().sendError(cs, "File not found.");
    }

    private void sendInvalidFileMessage(CommandSender cs) {
        messages().sendError(cs, "The file contains invalid data.");
    }

}
