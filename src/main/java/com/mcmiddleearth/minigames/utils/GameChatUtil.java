/*
 * Copyright (C) 2016 MCME
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.mcmiddleearth.minigames.utils;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */

public class GameChatUtil {

    /** Sends an info line to everybody in the game and to its manager, except the sender. */
    public static void sendAllInfoMessage(CommandSender sender, AbstractGame game, Component message) {
        Messages messages = MiniGamesPlugin.getPluginInstance().messages();
        for(Player onlinePlayer : game.getOnlinePlayers()) {
            if(onlinePlayer!=null) {
                if(!((sender instanceof Player) && PlayerUtil.isSame((Player) sender,onlinePlayer))) {
                    messages.sendInfo(onlinePlayer, message);
                }
            }
        }
        Player manager = PlayerUtil.getOnlinePlayer(game.getManager());
        if(manager!=null && !PluginData.isInGame(manager)) {
            if(!((sender instanceof Player) && PlayerUtil.isSame((Player) sender,manager))) {
                messages.sendInfo(manager, message);
            }
        }
    }

    /** As above, for a message that is plain text. */
    public static void sendAllInfoMessage(CommandSender sender, AbstractGame game, String message) {
        sendAllInfoMessage(sender, game, Component.text(message));
    }

    public static void sendChatMessage(CommandSender sender, Player recipient, String message) {
        Component text = Component.text(message, NamedTextColor.WHITE);
        if (!(sender instanceof Player)) {
            recipient.sendMessage(chatLine(Component.text("<Server> ", NamedTextColor.RED), text));
        } else {
            AbstractGame game = PluginData.getGame((Player)sender);
            if(game==null) {
                if(PluginData.isSpectating((Player) sender)) {
                    recipient.sendMessage(chatLine(Component.text("<Spectator " + sender.getName() + "> ",
                                                                   NamedTextColor.YELLOW), text));
                }
                else {
                    recipient.sendMessage(chatLine(Component.text("<Player " + sender.getName() + "> ",
                                                                   NamedTextColor.YELLOW), text));
                }
            }
            else {
                // The game's tag is still a section string: HideAndSeekGame, RaceGame, QuizGame, GeoGuessrGame and
                // ManhuntGame override getGameChatTag and convert in their own tasks.
                recipient.sendMessage(chatLine(
                        LegacyText.fromSection(game.getGameChatTag((Player) sender) + sender.getName() + "> "), text));
            }
        }
    }

    private static Component chatLine(Component tag, Component text) {
        return Component.text().color(NamedTextColor.AQUA).append(tag).append(text).build();
    }

}
