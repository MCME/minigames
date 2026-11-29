/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.text.Messages;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 *
 * @author Eriol_Eandur, Ivanpl
 */
public abstract class AbstractCommand {
    
    private final String[] permissionNodes;
    
    private final int minArgs;
    
    private boolean playerOnly = true;
    
    private String usageDescription, shortDescription;
    
    protected CmdGroup cmdGroup = CmdGroup.GENERAL;

    /** The /game executor this command is registered in; set once by it, never per call. */
    private GameCommandExecutor owner;
    
    public AbstractCommand(int minArgs, boolean playerOnly, String... permissionNodes) {
        this.minArgs = minArgs;
        this.playerOnly = playerOnly;
        this.permissionNodes = permissionNodes;
    }
    
    public void handle(CommandSender cs, String... args) {
        Player p = null;
        if(cs instanceof Player) {
            p = (Player) cs;
        }
        
        if(p == null && playerOnly) {
            sendPlayerOnlyErrorMessage(cs);
            return;
        }
        
        if(p != null && !hasPermissions(p)) {
            sendNoPermsErrorMessage(p);
            return;
        }
        
        if(args.length < minArgs) {
            sendMissingArgumentErrorMessage(cs);
            return;
        }
        
        execute(cs, args);
    }
    
    protected abstract void execute(CommandSender cs, String... args);

    void attachTo(GameCommandExecutor executor) {
        this.owner = executor;
    }

    /** Runs another /game subcommand for the same sender: its permission, player-only and argument checks apply. */
    protected void dispatch(CommandSender cs, String subcommand, String... args) {
        owner.run(cs, subcommand, args);
    }

    /** The /game subcommands, for help. */
    protected Map<String, AbstractCommand> siblingCommands() {
        return owner.getCommands();
    }
    
    /**
     * Asks the player a yes/no question in a dialog (fix 1.12). The state of the action sits in the two closures. A
     * yes is acted on only if the player still has this command's permissions when they click.
     */
    protected void confirm(Player p, String question, Runnable onYes, Runnable onNo) {
        MiniGamesPlugin.getPluginInstance().confirmations().ask(p, question,
                permissionNodes == null ? new String[0] : permissionNodes, onYes, onNo);
    }

    protected Messages messages() {
        return MiniGamesPlugin.getPluginInstance().messages();
    }
    
    private void sendPlayerOnlyErrorMessage(CommandSender cs) {
        messages().sendError(cs, "You have to be logged in to run this command.");
    }
    
    protected void sendNoPermsErrorMessage(CommandSender cs) {
        messages().sendError(cs, "You don't have permission to run this command.");
    }
    
    /** Fix 1.20: the answer to a file name that is empty or leaves the folder. Nothing is created, read or deleted. */
    protected void sendInvalidFileNameMessage(CommandSender cs) {
        messages().sendError(cs, "Invalid file name.");
    }

    private void sendMissingArgumentErrorMessage(CommandSender cs) {
        messages().sendError(cs, "You're missing arguments for this command.");
    }
    
    protected boolean hasPermissions(Player p) {
        if(permissionNodes != null) {
            for(String permission : permissionNodes) {
                if (!p.hasPermission(permission)) {
                    return false;
                }
            }
        }
        return true;
    }

    public int getMinArgs() {
        return minArgs;
    }

    public String getUsageDescription() {
        return usageDescription;
    }

    public void setUsageDescription(String usageDescription) {
        this.usageDescription = usageDescription;
    }

    public String getShortDescription() {
        return shortDescription;
    }

    public void setShortDescription(String shortDescription) {
        this.shortDescription = shortDescription;
    }

    public CmdGroup getCmdGroup() {
        return cmdGroup;
    }
}
