package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrSigns;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Jubo
 */

public class GeoGameRestore extends AbstractGameCommand{

    public GeoGameRestore(String... permissionNodes){
        super(0,true,permissionNodes);
        cmdGroup = CmdGroup.GEO_GUESSR;
        setShortDescription("Restores signs");
        setUsageDescription("Restores signs if the server crashes and the game cant do it itself. Stores in a yml file.");
    }

    @Override
    protected void execute(CommandSender cs,String... args){
        GeoGuessrSigns signs = new GeoGuessrSigns();
        int skipped = signs.restoreSigns((Player)cs);
        if(skipped > 0) {
            messages().sendError(cs, skipped + (skipped == 1 ? " sign" : " signs")
                                     + " could not be restored, the block is no longer a sign.");
        } else {
            sendRestored(cs);
        }
    }

    private void sendRestored(CommandSender cs){
        messages().sendInfo(cs,"The signs were restored.");
    }
}
