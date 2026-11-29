/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.Permissions;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 *
 * @author Eriol_Eandur
 */
public class GameCommandExecutor implements CommandExecutor {

    private final Map <String, AbstractCommand> commands = new LinkedHashMap <>();
    
    public GameCommandExecutor() {
        addCommandHandler("acceptquestions", new QuizGameQuestionsAccept(Permissions.STAFF));
        addCommandHandler("allow", new GameAllow(Permissions.MANAGER));
        addCommandHandler("ban", new GameBan(Permissions.MANAGER));
        addCommandHandler("blacklist",new GeoGameBlacklist(Permissions.MANAGER));
        addCommandHandler("check", new GameCheck(Permissions.USER));
        addCommandHandler("clear", new QuizGameClear(Permissions.MANAGER));
        addCommandHandler("config",new WerewolfGameConfiguration(Permissions.MANAGER));
        addCommandHandler("create", new GameCreate(Permissions.MANAGER));
        addCommandHandler("delete", new GameDelete(Permissions.STAFF));
        addCommandHandler("deny", new GameDeny(Permissions.MANAGER));
        addCommandHandler("eliminate",new WerewolfGameEliminate(Permissions.MANAGER));
        addCommandHandler("end", new GameEnd(Permissions.MANAGER));
        addCommandHandler("files", new GameFiles(Permissions.MANAGER));
        addCommandHandler("help", new GameHelp(Permissions.USER));
        addCommandHandler("hiddenlist", new GameHiddenList(Permissions.USER));
        addCommandHandler("hide", new HaSGameHide(Permissions.MANAGER));
        addCommandHandler("hunt",new ManhuntHunt(Permissions.MANAGER));
        addCommandHandler("hunter",new ManhuntGameHunter(Permissions.MANAGER));
        addCommandHandler("hunterlist",new ManhuntGameHunterList(Permissions.USER));
        addCommandHandler("info", new GameInfo(Permissions.USER));
        addCommandHandler("invite", new GameInvite(Permissions.MANAGER));
        addCommandHandler("join", new GameJoin(Permissions.USER));
        addCommandHandler("kick", new GameKick(Permissions.MANAGER));
        addCommandHandler("leaderboard",new GameLeaderboard(Permissions.USER));
        addCommandHandler("leave", new GameLeave(Permissions.USER));
        addCommandHandler("list",new WerewolfGameList(Permissions.USER));
        addCommandHandler("loadquestions", new QuizGameQuestionsLoad(Permissions.MANAGER));
        addCommandHandler("loadquiz", new QuizGameLoad(Permissions.MANAGER));
        addCommandHandler("loadrace", new RaceGameLoad(Permissions.MANAGER));
        addCommandHandler("manager", new GameManager(Permissions.MANAGER));
        addCommandHandler("marker", new RaceGameMarker(Permissions.MANAGER));
        addCommandHandler("pardon",new WerewolfGamePardon(Permissions.MANAGER));
        addCommandHandler("question", new QuizGameQuestion(Permissions.USER));
        addCommandHandler("raceset", new RaceGameSet(Permissions.MANAGER));
        addCommandHandler("racestats",new RaceGameStats(Permissions.USER));
        addCommandHandler("radius",new HaSGameRadius(Permissions.MANAGER));
        addCommandHandler("random", new QuizGameRandom(Permissions.MANAGER));
        addCommandHandler("ready", new GameReady(Permissions.MANAGER));
        addCommandHandler("remove", new RaceGameRemove(Permissions.MANAGER));
        addCommandHandler("resetscores",new RaceGameDeleteHighscore(Permissions.STAFF));
        addCommandHandler("restart", new GameRestart(Permissions.MANAGER));
        addCommandHandler("restoresigns",new GeoGameRestore(Permissions.STAFF));
        addCommandHandler("reviewquestions", new QuizGameQuestionsReview(Permissions.STAFF));
        addCommandHandler("revive",new WerewolfGameRevive(Permissions.MANAGER));
        addCommandHandler("roleinfo",new WereWolfGameRoleInfo(Permissions.USER));
        addCommandHandler("round", new GeoGameRound(Permissions.MANAGER));
        addCommandHandler("savemarker", new RaceGameSaveMarker(Permissions.MANAGER));
        addCommandHandler("savequiz", new QuizGameSave(Permissions.MANAGER));
        addCommandHandler("saverace", new RaceGameSave(Permissions.MANAGER));
        addCommandHandler("seeker", new HaSGameSeeker(Permissions.MANAGER));
        addCommandHandler("send", new QuizGameSend(Permissions.MANAGER));
        addCommandHandler("setarea", new GeoGameSetArea(Permissions.MANAGER));
        addCommandHandler("setrounds", new GeoGameSetRounds(Permissions.MANAGER));
        addCommandHandler("show", new RaceGameShow(Permissions.MANAGER));
        addCommandHandler("showcategories", new QuizGameShowCategories(Permissions.USER));
        addCommandHandler("spectate", new GameSpectate(Permissions.USER));
        addCommandHandler("start", new GameStart(Permissions.MANAGER));
        addCommandHandler("stat", new QuizGameStatus(Permissions.MANAGER));
        addCommandHandler("stats",new GameStats(Permissions.USER));
        addCommandHandler("stop", new RaceGameStop(Permissions.MANAGER));
        addCommandHandler("submitquestion", new QuizGameQuestionsSubmit(Permissions.USER));
        addCommandHandler("switchables",new GameSwitchables(Permissions.MANAGER));
        addCommandHandler("timer",new GameTimer(Permissions.MANAGER));
        addCommandHandler("tpcp",new RaceGameTPCheckpoint(Permissions.USER));
        addCommandHandler("tphere",new HaSGameTPHere(Permissions.MANAGER));
        addCommandHandler("tpstart", new RaceGameStartTP(Permissions.MANAGER));
        addCommandHandler("unban", new GameUnban(Permissions.MANAGER));
        addCommandHandler("unstuck", new HaSGameUnstuck(Permissions.USER));
        addCommandHandler("vote",new WerewolfGameVote(Permissions.USER));
        addCommandHandler("warp", new GameWarp(Permissions.USER));
        addCommandHandler("winner", new GameWinner(Permissions.MANAGER));
    }
    
    @Override
    public boolean onCommand(CommandSender cs, Command cmnd, String string, String[] strings) {
        // the command's own name, not the label: /minigames:game arrives with that label
        String name = cmnd != null ? cmnd.getName() : string;
        if(!"game".equalsIgnoreCase(name)) {
            return false;
        }
        if(strings == null || strings.length == 0) {
            sendNoSubcommandErrorMessage(cs);
            return true;
        }
        run(cs, strings[0], Arrays.copyOfRange(strings, 1, strings.length));
        return true;
    }

    /** Runs one subcommand with the arguments after its name. */
    public void run(CommandSender cs, String subcommand, String... args) {
        AbstractCommand command = commands.get(subcommand.toLowerCase());
        if(command == null) {
            sendSubcommandNotFoundErrorMessage(cs);
        } else {
            command.handle(cs, args);
        }
    }
    
    private void sendNoSubcommandErrorMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(cs, "You're missing subcommand name for this command.");
    }
    
    private void sendSubcommandNotFoundErrorMessage(CommandSender cs) {
        MiniGamesPlugin.getPluginInstance().messages().sendError(cs, "Subcommand not found.");
    }
    
    private void addCommandHandler(String name, AbstractCommand handler) {
        handler.attachTo(this);
        commands.put(name, handler);
    }

    /** Registers the commands that listen for events. Done by the plugin, so that building the table needs no server. */
    public void registerListeners(Plugin plugin) {
        for(AbstractCommand command : commands.values()) {
            if(command instanceof Listener) {
                plugin.getServer().getPluginManager().registerEvents((Listener) command, plugin);
            }
        }
    }

    public Set<String> subcommandNames() {
        return Collections.unmodifiableSet(commands.keySet());
    }

    public Map<String, AbstractCommand> getCommands() {
        return Collections.unmodifiableMap(commands);
    }
}
