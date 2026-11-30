/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.game.*;
import com.mcmiddleearth.minigames.data.FileNames;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.utils.GameChatUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 *
 * @author Eriol_Eandur
 */
public class GameCreate extends AbstractGameCommand{
    
    public GameCreate(String... permissionNodes) {
        super(2, true, permissionNodes);
        setShortDescription(": Creates a new mini game.");
        setUsageDescription(" quiz|race|hide|geo <gamename>: Creates a lore quiz or a race or a hide and seek or a geoguessr game with name <gamename>. The location of the player issuing the command becomes the warp of the game.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        if(!isAlreadyInGame((Player)cs) && !isAlreadyManager((Player) cs)) {
            if(FileNames.resolve(PluginData.getRaceDir(), args[1], "res").isEmpty()) {
                // Game names become file names (race restore data) and are typed in commands.
                messages().sendError(cs, "Invalid game name.");
                return;
            }
            if(PluginData.getGame(args[1]) != null) {
                sendGameExistsMessage(cs);
                return;
            }
            AbstractGame game;
            GameType type = GameType.getGameType(args[0]);
            //Golf, PvP and Catch were removed in 3.0
            if(args[0].equalsIgnoreCase("golf") || args[0].equalsIgnoreCase("pvp") || args[0].equalsIgnoreCase("catch")){
                sendCurrentlyDeactivaed(cs,args[0]);
                return;
            }
            if(type==null) {
                sendInvalidGameTypeErrorMessage(cs);
                return;
            }
            UUID uuid = ((Player) cs).getUniqueId();
            switch(type) {
                case HIDE_AND_SEEK:
                    PluginData.stopSpectating((Player)cs);
                    game = new HideAndSeekGame((Player) cs, args[1]);
                    announceUnlessPrivate(game, args);
                    game.addPlayer((Player) cs);
                    PluginData.setGameChat((Player) cs,true);
                    sendPlayerJoinMessage(cs, game);
                    break;
                case RACE:
                    PluginData.stopSpectating((Player)cs);
                    game = new RaceGame((Player) cs, args[1]);
                    sendRaceGameCreateMessage(cs);
                    break;
                case LORE_QUIZ:
                    //messages().sendInfo(cs, "Please use /newgame. This quiz is deactived.");
                    //return;

                    PluginData.stopSpectating((Player)cs);
                    game = new QuizGame((Player) cs, args[1]);
                    sendQuizGameCreateMessage(cs);
                    break;
                case GEO_GUESSR:
                    PluginData.stopSpectating((Player)cs);
                    game = new GeoGuessrGame((Player) cs, args[1]);
                    sendGeoGuessrGameCreateMessage(cs);
                    break;
                case WEREWOLF:
                    PluginData.stopSpectating((Player)cs);
                    game = new WerewolfGame((Player)cs,args[1]);
                    announceUnlessPrivate(game, args);
                    //sendWerewolfGameCreateMessage(cs);
                    game.addPlayer((Player)cs);
                    PluginData.setGameChat((Player)cs,true);
                    sendPlayerJoinMessage(cs,game);
                    break;
                case MANHUNT:
                    PluginData.stopSpectating((Player)cs);
                    game = new ManhuntGame((Player)cs,args[1]);
                    announceUnlessPrivate(game, args);
                    game.addPlayer((Player)cs);
                    PluginData.setGameChat((Player)cs,true);
                    sendPlayerJoinMessage(cs,game);
                    break;
                default:
                    sendInvalidGameTypeErrorMessage(cs);
                    return;
            }
            if(args.length>2 && args[2].equalsIgnoreCase("private")) {
                game.setPrivat(true);
            }
            PluginData.addGame(game);
        }
    }

    /**
     * Hide and Seek, Manhunt and Werewolf announce themselves right away. 2.6.3 did that in the constructor, before
     * "private" was applied, so private games were announced anyway (fix 2.8): private comes first now.
     */
    private void announceUnlessPrivate(AbstractGame game, String[] args) {
        if(args.length>2 && args[2].equalsIgnoreCase("private")) {
            game.setPrivat(true);
        }
        game.announceGame();
    }

    public void sendPlayerJoinMessage(CommandSender cs, AbstractGame game) {
        messages().sendInfo(cs, Component.text().append(Component.text("You joined the minigame "+ game.getName()
                +". For conversations please use the game chat with "))
                .append(messages().stressed("/gc <message>")).build());
        GameChatUtil.sendAllInfoMessage(cs, game, cs.getName()+" joined the game.");
    }

    public void sendQuizGameCreateMessage(CommandSender cs) {
        messages().sendInfo(cs, "You created a new Lore Quiz game.");
    }

    private void sendInvalidGameTypeErrorMessage(CommandSender cs) {
         messages().sendError(cs, "You specified an invalid game type.");
    }
    
    private void sendGameExistsMessage(CommandSender cs) {
         messages().sendError(cs, "A game with that name already exists.");
    }

    private void sendRaceGameCreateMessage(CommandSender cs) {
        messages().sendInfo(cs, "You created a new Race game.");
    }

    private void sendGeoGuessrGameCreateMessage(CommandSender cs) {
        messages().sendInfo(cs, "You created a new GeoGuessr game.");
    }

    private void sendCurrentlyDeactivaed(CommandSender cs, String name){
        messages().sendError(cs,name+" is currently deactivated.");
    }
 }
