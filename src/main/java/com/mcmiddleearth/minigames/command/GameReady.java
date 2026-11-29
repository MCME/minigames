/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.geoGuessr.WarpPoint;
import com.mcmiddleearth.minigames.geoGuessr.WarpSource;
import org.bukkit.Bukkit;
import java.nio.file.Path;
import java.util.List;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GeoGuessrGame;
import com.mcmiddleearth.minigames.game.RaceGame;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class GameReady extends AbstractGameCommand{
    
    public GameReady(String... permissionNodes) {
        super(0, true, permissionNodes);
        setShortDescription(": Announces a game.");
        setUsageDescription(": Announces a game which is sending a message to all online players.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game)) {
            if(game.isAnnounced()) {
                sendAlreadyAnnouncedErrorMessage(cs);
            }
            else {
                if(game instanceof RaceGame) {
                    RaceGame raceGame = (RaceGame) game; 
                    if(!raceGame.hasStart() || !raceGame.hasFinish()) {
                        sendRaceNoStartFinishMessage(cs);
                        return;
                    }
                    raceGame.setHighscore();
                }

                if(game instanceof GeoGuessrGame){
                    readyGeoGuessr((Player) cs, (GeoGuessrGame) game);
                    return;
                }
                finishReady((Player) cs, game);
            }
        }
    }

    /**
     * GeoGuessr reads MCME-Warps' files first (fix #74). The read runs off the main thread; the rest of /game ready
     * runs on the main thread afterwards, and re-checks that the game is still there and not yet announced.
     */
    private void readyGeoGuessr(Player manager, GeoGuessrGame game) {
        if(game.isLoadingWarps()) {
            messages().sendError(manager, "The warps are still being read. Please wait a moment.");
            return;
        }
        MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();
        game.setLoadingWarps(true);
        WarpSource source = new WarpSource(plugin);
        source.load(warpsFolder(plugin), game.getWorld().getName()).whenComplete((warps, error) -> {
            try {
                if(!plugin.isEnabled()) {
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> continueReady(manager, game, warps, error));
            } catch (RuntimeException e) {
                // the plugin was disabled between the check and the scheduling: nothing is left to do
            }
        });
    }

    private void continueReady(Player manager, GeoGuessrGame game, List<WarpPoint> warps, Throwable error) {
        game.setLoadingWarps(false);
        MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();
        if(!plugin.isEnabled() || game.hasEnded() || game.isAnnounced() || !manager.isOnline()) {
            return;
        }
        if(error != null) {
            plugin.getLogger().warning("GeoGuessr could not read the warps: " + error);
            messages().sendError(manager, "The warps could not be read. Please tell a staff member.");
            return;
        }
        if(warps.isEmpty()) {
            messages().sendError(manager, "No public warps were found for this world.");
            return;
        }
        game.setLoadedWarps(warps);
        if(!game.getXWarps()) {
            messages().sendError(manager, "No usable warps are left in this area (check the area and the blacklist).");
            return;
        }
        finishReady(manager, game);
    }

    /** Folder from config.yml, resolved against the server's folder (the parent of the plugins folder). */
    private Path warpsFolder(MiniGamesPlugin plugin) {
        String configured = plugin.getConfig().getString("geoguessr.warps-folder", "plugins/MCME-Warps-Paper/warps");
        Path path = Path.of(configured);
        if(path.isAbsolute()) {
            return path;
        }
        Path serverRoot = plugin.getDataFolder().getAbsoluteFile().toPath().getParent().getParent();
        return serverRoot.resolve(path);
    }

    private void finishReady(Player cs, AbstractGame game) {
        game.announceGame();
        game.addPlayer(cs);
        PluginData.setGameChat(cs,true);
        sendPlayerJoinMessage(cs, game);
    }

    public void sendPlayerJoinMessage(CommandSender cs, AbstractGame game) {
        messages().sendInfo(cs, Component.text().append(Component.text("You joined the minigame "+ game.getName()
                +". For conversations please use the game chat with "))
                .append(messages().stressed("/gc <message>")).build());
        GameChatUtil.sendAllInfoMessage(cs, game, cs.getName()+" joined the game.");
    }

    private void sendRaceNoStartFinishMessage(CommandSender cs) {
        messages().sendError(cs, "You need to set a start and finish before announcing a race game. Also please remember that you can't add checkpoints after announcing a race.");
    }
}
