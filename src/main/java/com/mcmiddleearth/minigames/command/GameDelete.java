/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.data.FileNames;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.raceCheckpoint.Checkpoint;
import java.io.File;
import java.util.Optional;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameDelete extends AbstractCommand {

    public GameDelete(String... permissionNodes) {
        super(2, true, permissionNodes);
        setShortDescription(": Deletes saved minigame files.");
        setUsageDescription(" quiz|race|marker <filename>: Deletes a quiz, race or marker data file with name <filename>.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        Optional<File> resolved;
        if (args[0].equalsIgnoreCase("quiz")) {
            resolved = FileNames.resolve(PluginData.getQuestionDir(), args[1], "json");
        } else if(args[0].equalsIgnoreCase("race")) {
            resolved = FileNames.resolve(PluginData.getRaceDir(), args[1], "json");
        } else if(args[0].equalsIgnoreCase("marker")) {
            resolved = FileNames.resolve(Checkpoint.getMarkerDir(), args[1], Checkpoint.getMarkerExt());
        } else {
            sendInvalidDataTypeMessage(cs);
            return;
        }
        if(resolved.isEmpty()) {
            sendInvalidFileNameMessage(cs);
            return;
        }
        File file = resolved.get();

        if(file.exists()) {
            confirm((Player) cs, "Are you sure to delete " + file.getName() + "? There is no undo.",
                    () -> deleteFile((Player) cs, file),
                    () -> messages().sendInfo(cs, "You cancelled deletion."));
        } else {
            sendFileNotFoundMessage(cs);
        }
    }

    private void deleteFile(Player player, File file) {
        if(file.delete()) {
            messages().sendInfo(player, "File deleted.");
        }
        else {
            messages().sendError(player, "There was an error deleting the file.");
        }
    }

    private void sendInvalidDataTypeMessage(CommandSender cs) {
        messages().sendError(cs, "Invalid data type. Try /game delete quiz|race|marker");
    }
    
    private void sendFileNotFoundMessage(CommandSender cs) {
        messages().sendError(cs, "File not found.");
    }
    
}
