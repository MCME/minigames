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
import java.io.IOException;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class RaceGameSave extends AbstractGameCommand {

    public RaceGameSave(String... permissionNodes) {
        super(2, true, permissionNodes);
        cmdGroup = CmdGroup.RACE;
        setShortDescription(": Saves a race to file.");
        setUsageDescription(" <filename> <description>: Saves the race locations with the assigned marker names and a <description> to file <filename>.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game) 
                        && isCorrectGameType((Player) cs, game, GameType.RACE)) {
            RaceGame raceGame = (RaceGame) game;
            Optional<File> resolved = FileNames.resolve(PluginData.getRaceDir(), args[0], "json");
            if(resolved.isEmpty()) {
                sendInvalidFileNameMessage(cs);
                return;
            }
            File file = resolved.get();
            String description = args[1];
            raceGame.setRaceName(args[0]);
            for(int i = 2; i < args.length;i++) {
                description = description + " "+ args[i];
            }
            String finalDescription = description;
            if(file.exists()) {
                confirm((Player) cs, "A race file with that name already exists. Overwrite it?",
                        () -> save((Player) cs, raceGame, file, finalDescription),
                        () -> sendAbordMessage((Player) cs));
            }
            else {
                save((Player) cs, raceGame, file, finalDescription);
            }
        }
    }
    
    private void save(Player player, RaceGame raceGame, File file, String description) {
        if (!MiniGamesPlugin.getPluginInstance().games().all().contains(raceGame)) {
            messages().sendError(player, "That game has ended. Nothing was saved.");
            return;
        }
        try {
            raceGame.getCheckpointManager().saveRace(file, description);
            sendRaceSavedMessage(player);
        } catch (IOException ex) {
            sendIOErrorMessage(player, ex.getMessage());
        }
    }
    
    private void sendIOErrorMessage(Player player, String msg) {
        messages().sendError(player, "There was an error: "+msg+" Nothing was saved.");
    }

    private void sendRaceSavedMessage(Player player) {
        messages().sendInfo(player, "Race was saved to disk.");
    }

    private void sendAbordMessage(Player player) {
        messages().sendInfo(player, "Saving race cancelled.");
    }

}
