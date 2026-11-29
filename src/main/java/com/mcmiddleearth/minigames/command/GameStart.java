/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.*;
import com.mcmiddleearth.pluginutil.NumericUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/**
 *
 * @author Eriol_Eandur
 */
public class GameStart extends AbstractGameCommand{
    
    public GameStart(String... permissionNodes) {
        super(0, true, permissionNodes);
        setShortDescription(": Starts a race.");
        setUsageDescription(": Cages the players at the start line.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game)) {
            if(!game.isAnnounced()) {
                sendNotAnnouncedErrorMessage(cs);
                return;
            }

            if(game.getType()==null) {
                sendInvalidGameTypeErrorMessage(cs);
                return;
            }
            switch(game.getType()) {
                case RACE:
                    RaceGame raceGame = (RaceGame) game;

                    if (!raceGame.hasStart() || !raceGame.hasFinish()) {
                        sendNoRaceStartFinishMessage(cs);
                        return;
                    }

                    if (raceGame.isStarted()) {
                        sendAlreadySteadyMessage(cs);
                        return;
                    }

                    if (raceGame.getPlayers().size() < 2) {
                        sendRaceNotEnoughPlayerMessage(cs);
                        return;
                    }
                    PluginData.startTimerRunnable((Player)cs);
                    BukkitRunnable waitTask;
                    waitTask = new BukkitRunnable() {
                        @Override
                        public void run() {
                            raceGame.steady();
                        }
                    };
                    waitTask.runTaskLater(MiniGamesPlugin.getPluginInstance(), 20L *(PluginData.getTimer())+1);
                    break;
                case WEREWOLF:
                    WerewolfGame werewolf = (WerewolfGame) game;
                    werewolf.start();
                    break;
                default:
                    sendInvalidGameTypeErrorMessage(cs);
            }
        }
    }

    private void sendRaceNotEnoughPlayerMessage(CommandSender cs) {
        PluginData.getMessageUtil().sendErrorMessage(cs, "You need at least two players for a race.");
    }

    private void sendAlreadySteadyMessage(CommandSender cs) {
        PluginData.getMessageUtil().sendErrorMessage(cs, "You already started the race.");
    }

    private void sendNoRaceStartFinishMessage(CommandSender cs) {
        PluginData.getMessageUtil().sendErrorMessage(cs, "A race needs a start and finish.");
    }

    private void sendInvalidGameTypeErrorMessage(CommandSender cs) {
        PluginData.getMessageUtil().sendErrorMessage(cs, "You specified an invalid game type.");
    }
}
