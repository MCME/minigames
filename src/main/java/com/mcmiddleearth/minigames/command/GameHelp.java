/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.text.Messages;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.Component;
import com.mcmiddleearth.pluginutil.NumericUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 *
 * @author Eriol_Eandur
 */
public class GameHelp extends AbstractCommand{
    
    public GameHelp(String... permissionNodes) {
        super(0, true, permissionNodes);
        setShortDescription(": Displays help.");
        setUsageDescription(" quiz|race|hide|general|[subcommand]: Without argument displays short descriptions about all subcommands. With argument quiz, race, hide or general displays only commands belonging to that group. Argument [subcommand] shows detailed help about that subcommand.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        Map <String, AbstractCommand> commands = ((GameCommandExecutor)Bukkit.getPluginCommand("game").getExecutor())
                                                           .getCommands();
        CmdGroup wantedCmdGroup=CmdGroup.ALL;
        if(args.length>0) {
            wantedCmdGroup = CmdGroup.getCmdGroup(args[0]);
        }
        if(args.length<1 || NumericUtil.isInt(args[0])
                         || !wantedCmdGroup.equals(CmdGroup.ALL)){
            int page = 1;
            int pageIndex = (wantedCmdGroup.equals(CmdGroup.ALL)?0:1);
            if(args.length>pageIndex && NumericUtil.isInt(args[pageIndex])) {
                page = NumericUtil.getInt(args[pageIndex]);
            }
            Component header = messages().infoLine(Component.text().append(Component.text("Help for "))
                                                        .append(messages().stressed(wantedCmdGroup.name()))
                                                        .append(Component.text(" commands.")).build());
            Set<String> keys = commands.keySet();
            List<Component> list = new ArrayList<>();
            for(String key : keys) {
                if(wantedCmdGroup.isCommandInGroup(commands.get(key))) {
                    String shortDescription = commands.get(key).getShortDescription();
                    String usageDescription = commands.get(key).getUsageDescription();
                    if(shortDescription==null) {
                        shortDescription = ": Sorry, there is no help about this command.";
                    }
                    if(usageDescription==null){
                        usageDescription = ": Sorry, no help here.";
                    }
                    int separator = shortDescription.indexOf(":");
                    if(separator < 0) {
                        separator = shortDescription.length();
                    }
                    Component command = messages().withHover(messages().suggestable(Component.text()
                                .append(Component.text("/game "+key, NamedTextColor.DARK_AQUA))
                                .append(Component.text(shortDescription.substring(0,separator), NamedTextColor.WHITE)).build(),
                                "/game "+key), hoverFormat("/game "+key+usageDescription));
                    TextComponent.Builder message = Component.text().color(NamedTextColor.WHITE).append(command);
                    if(separator<shortDescription.length()) {
                        message.append(Component.text(shortDescription.substring(separator)));
                    }
                    list.add(message.build());
                }
            }
            if(wantedCmdGroup.equals(CmdGroup.ALL) || wantedCmdGroup.equals(CmdGroup.GENERAL)) {
                Component hover = Component.text().append(Component.text("/gc <message> | !on | !off: \n", Messages.HIGHLIGHT))
                                    .append(Component.text("Send a <message> in game chat,\n"
                                    +"switch !on receiving game chat messages (default) or\n"
                                    +"switch !off receiving game chat messages.", Messages.HIGHLIGHT_STRESSED)).build();
                list.add(Component.text().color(NamedTextColor.WHITE)
                        .append(messages().withHover(messages().suggestable(Component.text("/gc", NamedTextColor.DARK_AQUA), "/gc "), hover))
                        .append(Component.text(": Use game chat messages.", NamedTextColor.WHITE)).build());
            }
            messages().sendList(cs, header, list, "/game help "+wantedCmdGroup.getName(), page);
        }
        else {
            AbstractCommand command = commands.get(args[0]);
            if(command==null) {
                sendNoSuchCommandMessage(cs, args[0]);
            }
            else {
                String description = command.getUsageDescription();
                if(description==null){
                    description = command.getShortDescription();
                }
                if(description!=null){
                    sendHelpStartMessage(cs);
                    int separator = description.indexOf(":");
                    if(separator < 0) {
                        separator = description.length();
                    }
                    cs.sendMessage(Component.text().color(NamedTextColor.WHITE).append(messages().suggestable(Component.text()
                                .append(Component.text("/game "+args[0]+(separator>0?description.substring(0, separator):""), NamedTextColor.DARK_AQUA))
                                .append(Component.text(description.substring(separator), NamedTextColor.WHITE)).build(),
                                "/game "+args[0])).build());
                }
                else {
                    sendNoDescriptionMessage(cs, args[0]);
                }
            }
        }
        sendManualMessage(cs);
    }

    private Component hoverFormat(String hoverMessage) {
        class MyScanner {
            private final Scanner scanner;
            public String currentToken=null;
            public MyScanner(String string) {
                scanner = new Scanner(string);
                scanner.useDelimiter(" ");
                if(scanner.hasNext()) {
                    currentToken = scanner.next();
                }
            }
            public String next() {
                if(scanner.hasNext()) {
                    currentToken = scanner.next();
                } else {
                    currentToken = null;
                }
                return currentToken;
            }
            public boolean hasCurrent() {
                return currentToken != null;
            }
            public boolean hasNext() {
                return scanner.hasNext();
            }
        }
        int LENGTH_OF_LINE = 40;
        int separator = hoverMessage.indexOf(":");
        TextComponent.Builder result = Component.text();
        result.append(Component.text(hoverMessage.substring(0,separator+1)+"\n", Messages.HIGHLIGHT));
        MyScanner scanner = new MyScanner(hoverMessage.substring(separator+1));
        while (scanner.hasCurrent()) {
            String line = scanner.currentToken+" ";
            scanner.next();
            // The length check counted the two characters of the old colour code in front of the line.
            while(scanner.hasCurrent() && line.length()+2+scanner.currentToken.length()<LENGTH_OF_LINE) {
                line = line.concat(scanner.currentToken+" ");
                scanner.next();
            }
            if(scanner.hasCurrent()) {
                line = line.concat("\n");
            }
            result.append(Component.text(line, Messages.HIGHLIGHT_STRESSED));
        }
        return result.build();
    }
    
    private void sendHelpStartMessage(CommandSender cs) {
        messages().sendInfo(cs, "Help for minigames command:");
    }

    private void sendNoSuchCommandMessage(CommandSender cs, String arg) {
        messages().sendIndentedInfo(cs, Component.text().append(Component.text("/game "+arg))
                                         .append(Component.text(": There is no such command.", NamedTextColor.RED)).build());    
    }

    private void sendDescriptionMessage(CommandSender cs, String arg, String description) {
        messages().sendIndentedInfo(cs, Component.text().append(Component.text("/game "+arg))
                                         .append(Component.text(description, NamedTextColor.WHITE)).build());
    }

    private void sendNoDescriptionMessage(CommandSender cs, String arg) {
        messages().sendIndentedInfo(cs, Component.text().append(Component.text("/game "+arg))
                                         .append(Component.text(": There is no help for this command.", NamedTextColor.RED)).build());
    }

   private void sendManualMessage(CommandSender cs) {
        cs.sendMessage(Component.text("http://www.mcmiddleearth.com/resources/minigames-manual.94", NamedTextColor.YELLOW));
    }

    private void sendChatDescriptionMessage(CommandSender cs) {
        messages().sendIndentedInfo(cs, "/gc <message>: Send a game chat message.");
        messages().sendIndentedInfo(cs, "/gc !on: Switch on receiving game chat messages.");
        messages().sendIndentedInfo(cs, "/gc !off: Switch off receiving game chat messages.");
    }
    
 }
