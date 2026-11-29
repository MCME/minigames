package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.HideAndSeekGame;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Planetology
 */
public class HaSGameUnstuck extends AbstractGameCommand implements Listener {

    private List<String> moved = new ArrayList<>();
    private List<String> request = new ArrayList<>();
    /** The game each pending request was made in: a request of a game that ended or of another game is stale. */
    private final java.util.Map<String, AbstractGame> requestGame = new java.util.HashMap<>();

    public HaSGameUnstuck(String... permissionNodes) {
        super(0, true, permissionNodes);

        Bukkit.getServer().getPluginManager().registerEvents(this, MiniGamesPlugin.getPluginInstance());
        cmdGroup = CmdGroup.HIDE_AND_SEEK;

        setShortDescription("Teleports you back to the game warp.");
        setUsageDescription("Teleports you back to the game warp after not moving for 10sec as a hider and 5sec as a seeker.");
    }

    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isCorrectGameType((Player) cs, game, GameType.HIDE_AND_SEEK)) {
            HideAndSeekGame hasGame = (HideAndSeekGame) game;
            Player player = (Player) cs;

            if (((HideAndSeekGame) game).isSeeking()) {
                AbstractGame requested = requestGame.get(player.getName());
                if (requested != null && (requested != game || requested.hasEnded())) {
                    request.remove(player.getName());
                    requestGame.remove(player.getName());
                }
                if (!request.contains(player.getName())) {
                    moved.remove(player.getName());

                    if (hasGame.getHiddenPlayers().contains(player)) {
                        PluginData.getMessageUtil().sendInfoMessage(player, "You will get teleported back to the game warp in 10 seconds, don't move.");
                        request.add(player.getName());
                        requestGame.put(player.getName(), game);

                        game.runLater(() -> {
                            if (!moved.contains(player.getName())) {
                                ((HideAndSeekGame) game).teleportToWarp(player);
                                request.remove(player.getName());
                            }
                        }, 20 * 10);
                    }

                    if (hasGame.getSeeker().equals(player)) {
                        PluginData.getMessageUtil().sendInfoMessage(player, "You will get teleported back to the game warp in 5 seconds, don't move.");
                        request.add(player.getName());
                        requestGame.put(player.getName(), game);

                        game.runLater(() -> {
                            if (!moved.contains(player.getName())) {
                                ((HideAndSeekGame) game).teleportToWarp(player);
                                request.remove(player.getName());
                            }
                        }, 20 * 5);
                    }
                } else {
                    PluginData.getMessageUtil().sendErrorMessage(player, "You are already waiting to get teleported.");
                }
            } else {
                PluginData.getMessageUtil().sendErrorMessage(player, "Seeking has not started yet.");
            }
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        // the player's own game: a request made in another Hide and Seek game must not hide this move
        HideAndSeekGame hasGame = MiniGamesPlugin.getPluginInstance().games().gameOf(player.getUniqueId())
                .filter(HideAndSeekGame.class::isInstance).map(HideAndSeekGame.class::cast).orElse(null);

        if (hasGame != null && hasGame.isSeeking()) {
            if (hasGame.getHiddenPlayers().contains(player) || hasGame.getSeeker().equals(player)) {
                if (!moved.contains(player.getName()) && request.contains(player.getName())) {
                    Location from = event.getFrom();
                    Location to = event.getTo();

                    if (from.getBlockX() != to.getBlockX() || from.getBlockY() != to.getBlockY() || from.getBlockZ() != to.getBlockZ()) {
                        moved.add(player.getName());
                        PluginData.getMessageUtil().sendErrorMessage(player, "Don't move when waiting to get teleported to the game warp, teleport cancelled.");
                        request.remove(player.getName());
                    }
                }
            }
        }
    }
}
