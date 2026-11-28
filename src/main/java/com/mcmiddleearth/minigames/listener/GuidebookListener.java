package com.mcmiddleearth.minigames.listener;

import com.mcmiddleearth.guidebook.events.GuidebookSendEvent;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/**
 * Hides Guidebook welcomes from players in a game that asks for it. The only class that touches Guidebook, and only
 * registered when Guidebook is installed.
 */
public class GuidebookListener implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onGuidebookSend(GuidebookSendEvent event) {
        AbstractGame game = PluginData.getGame(event.getPlayer());
        if (game != null && game.hidesGuidebook(event.getPlayer())) {
            event.setCancelled(true);
        }
    }
}
