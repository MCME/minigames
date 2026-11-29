/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import org.json.simple.parser.ParseException;
import org.json.simple.parser.JSONParser;
import org.json.simple.JSONObject;
import org.bukkit.configuration.file.YamlConfiguration;
import java.util.Scanner;
import java.util.List;
import java.util.Arrays;
import java.util.ArrayList;
import java.io.FileNotFoundException;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.raceCheckpoint.Checkpoint;
import com.mcmiddleearth.pluginutil.FileUtil;
import com.mcmiddleearth.pluginutil.NumericUtil;
import java.io.File;
import java.io.FileFilter;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameFiles extends AbstractCommand{
    
    public GameFiles(String... permissionNodes) {
        super(1, true, permissionNodes);
        setShortDescription(": Lists all saved game data files.");
        setUsageDescription(" quiz|race|marker: Lists all quiz, race or marker data files. For quiz and race data files a description of the saved data will be shown.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        String command = null;
        int page = 1;
        if(args.length>1 && NumericUtil.isInt(args[1])) {
            page = NumericUtil.getInt(args[1]);
        }
        File directory;
        FileFilter filter;
        String listCommand = "/game files "+ args[0];
        Component header;
        if(args[0].equalsIgnoreCase("quiz")) {
            directory = PluginData.getQuestionDir();
            filter = FileUtil.getFileExtFilter("json");
            command = "/game loadquiz";
            header = savedFilesHeader("quiz");
        }
        else if(args[0].equalsIgnoreCase("race")) {
            directory = PluginData.getRaceDir();
            filter = FileUtil.getFileExtFilter("json");
            command = "/game loadrace";
            header = savedFilesHeader("race");
        }
        else if(args[0].equalsIgnoreCase("marker")) {
            directory = Checkpoint.getMarkerDir();
            filter =FileUtil.getFileExtFilter(Checkpoint.getMarkerExt());
            command = "/game marker";
            header = savedFilesHeader("race marker");
        }
        else {
            sendInvalidDataTypeMessage(cs);
            return;
        }
        sendFileList((Player) cs, header, directory, filter, listCommand, command, page);
    }

    /** "[MiniGames] Saved quiz files. ", with the trailing space 2.6.3's list header had. */
    private Component savedFilesHeader(String kind) {
        return messages().infoLine(Component.text().append(Component.text("Saved "))
                .append(messages().stressed(kind)).append(Component.text(" files. ")).build());
    }

    /**
     * The paged list of data files: first the sub folders as {@code <name>} (a click runs the list command with the
     * folder name), then the files without extension in dark aqua and their description in white (a click puts the
     * load command in the chat box).
     */
    private void sendFileList(Player player, Component header, File base, FileFilter filter,
                              String listCommand, String fileCommand, int page) {
        if(!base.exists()) {
            messages().sendError(player, "Base Directory not found.");
            return;
        }
        List<Component> lines = new ArrayList<>();
        File[] directories = base.listFiles(FileUtil.getDirFilter());
        if(directories != null) {
            for(File directory : directories) {
                lines.add(Component.text().color(NamedTextColor.AQUA)
                        .append(messages().clickable(Component.text("<"+directory.getName()+">", NamedTextColor.BLUE),
                                                     listCommand+" "+directory.getName())).build());
            }
        }
        File[] files = base.listFiles(filter);
        if(files != null) {
            Arrays.sort(files);
            for(File file : files) {
                String fileName = file.getName();
                String name = fileName.substring(0, fileName.lastIndexOf('.'));
                lines.add(Component.text().color(NamedTextColor.WHITE)
                        .append(messages().suggestable(Component.text(name, NamedTextColor.DARK_AQUA), fileCommand+" "+name))
                        .append(Component.text(getDescription(file), NamedTextColor.WHITE)).build());
            }
        }
        messages().sendList(player, header, lines, listCommand, page);
    }

    /** The "description" of a json or yml data file, or an empty text. */
    private String getDescription(File file) {
        String description = "";
        if(file.getName().endsWith("json")) {
            try (Scanner reader = new Scanner(file)) {
                StringBuilder input = new StringBuilder();
                while(reader.hasNext()) {
                    input.append(reader.nextLine());
                }
                description = (String) ((JSONObject) new JSONParser().parse(input.toString())).get("description");
            } catch (FileNotFoundException | ParseException | ClassCastException ex) {
                description = "";
            }
        }
        else if(file.getName().endsWith("yml")) {
            description = YamlConfiguration.loadConfiguration(file).getString("description", "");
        }
        return description == null ? "" : description;
    }

    private void sendInvalidDataTypeMessage(CommandSender cs) {
        messages().sendError(cs, "Invalid file type. Try /game files quiz|race|marker");
    }
}
