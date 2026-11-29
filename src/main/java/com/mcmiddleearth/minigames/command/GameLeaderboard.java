package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.HighscoreStore;
import com.mcmiddleearth.pluginutil.StringUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 *
 * @author Jubo
 */

public class GameLeaderboard extends AbstractGameCommand{

    public GameLeaderboard(String... permissionNodes) {
        super(1, true, permissionNodes);
        setShortDescription("Leaderboard of game");
        setUsageDescription("/game leaderboard game count. Default count is 10");
    }

    @Override
    protected void execute(CommandSender cs, String... args) {
        String game = args[0];
        int count = 10;
        if(args.length > 1){
            count = StringUtil.parseInt(args[1]);
        }
        HighscoreStore gameHighscore = MiniGamesPlugin.getPluginInstance().highscores();
        if(gameHighscore.gameExists(game)){
            Map<String, Object> leaderboard = gameHighscore.getLeaderboard(game,count);
            sendLeaderboard((Player)cs,leaderboard,game);
        }else{
            sendGameNotFound(cs);
        }

    }
    private void sendLeaderboard(Player player, Map<String, Object> wins, String game){
        if(game.equalsIgnoreCase("seek")){
            messages().sendInfo(player, "The leaderboard for seeking:");
        }else if(game.equalsIgnoreCase("hide")){
            messages().sendInfo(player, "The leaderboard for hiding:");
        }else {
            messages().sendInfo(player, "The leaderboard for the game " + game + ":");
        }
        Map.Entry<String,Object> top;
        int place = 1;
        int j = wins.size();
        for(int i = 1;i <= j; i++) {
            top = null;
            for (Map.Entry<String, Object> entry : wins.entrySet()) {
                if (top == null || (Integer) entry.getValue() > (Integer) top.getValue()) {
                    top = entry;
                }
            }
            sendSorted(player,String.valueOf(top),place++);
            wins.remove(top.getKey());
        }
    }

    private void sendSorted(Player player, String person, int place){
        player.sendMessage(Component.text(String.valueOf(place)+". "+person, NamedTextColor.AQUA));
    }

    private void sendGameNotFound(CommandSender cs) {
        messages().sendError(cs, "Game not found.");
    }
}