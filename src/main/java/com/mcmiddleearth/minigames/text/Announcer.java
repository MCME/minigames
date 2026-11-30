package com.mcmiddleearth.minigames.text;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GeoGuessrGame;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.logging.Logger;

/**
 * Announces a new game: the chat broadcast (cross-server through MCME-Connect when it runs, otherwise a clickable
 * line on this server) and the Discord "new game" post. A private game is never announced (fix 2.8).
 *
 * <p>Discord goes through {@link DiscordPoster}; the DiscordSRV implementation exists only while the DiscordSRV
 * plugin is enabled (fix 1.6).
 */
public final class Announcer {

    private final MiniGamesPlugin plugin;
    private DiscordPoster poster;
    private boolean channelWarned;

    public Announcer(MiniGamesPlugin plugin) {
        this.plugin = plugin;
    }

    /** Called from onEnable: finds DiscordSRV and checks the configured channel, with one warning at most each. */
    public void start() {
        poster = null;
        channelWarned = false;
        Plugin discordSrv = plugin.getServer().getPluginManager().getPlugin("DiscordSRV");
        if (discordSrv == null || !discordSrv.isEnabled()) {
            plugin.getLogger().warning("DiscordSRV not found, the Discord new-game post is off.");
            return;
        }
        try {
            DiscordPoster found = new DiscordSrvPoster();
            String key = channelKey();
            if (key != null && !key.isEmpty() && !found.channelKnown(key)) {
                plugin.getLogger().warning("DiscordSRV has no channel named '" + key
                        + "' (config.yml discord.channel). The Discord new-game post will not arrive.");
            }
            poster = found;
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("Could not use DiscordSRV, the Discord new-game post is off: " + e);
        }
    }

    /** The DiscordSRV game channel name. The jar's default config supplies Global when no file says otherwise. */
    public String channelKey() {
        return plugin.getConfig().getString("discord.channel");
    }

    /** Tests swap in a fake Discord side, because DiscordSRV's classes can't load under MockBukkit. */
    void setPosterForTests(DiscordPoster fake) {
        this.poster = fake;
    }

    /** Sends the chat broadcast and the Discord post for a public game. Does nothing for a private one. */
    public void announce(AbstractGame game) {
        if (game.isPrivat()) {
            return;
        }
        Plugin connectPlugin = Bukkit.getPluginManager().getPlugin("MCME-Connect");
        Player player = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (player != null && connectPlugin != null && connectPlugin.isEnabled()) {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Message");
            out.writeUTF("ALL");
            String message = bungeeText(game, player.getWorld().getName());
            out.writeUTF(message);
            player.sendPluginMessage(plugin, "BungeeCord", out.toByteArray());
            Logger.getGlobal().info("Bungee Broadcast sent! " + message);
        } else {
            Messages messages = plugin.messages();
            messages.broadcast(messages.clickable(Component.text()
                    .append(messages.stressed(game.getManager().getName()))
                    .append(Component.text(" started a new "))
                    .append(messages.stressed(game.getType().toString()))
                    .append(Component.text(" game. To play that game, "))
                    .append(messages.stressed("click here "))
                    .append(Component.text("or type in chat: /game join " + game.getName())).build(),
                    "/game join " + game.getName()));
        }
        postToDiscord(game);
    }

    /**
     * The cross-server line, byte for byte what 2.6.3 sent: the {@code §} colour codes of PluginUtils' MessageUtil
     * (stressed green, info aqua), now made by {@link LegacyText} (R31), and the world of the player who carries the
     * plugin message.
     */
    String bungeeText(AbstractGame game, String playerWorld) {
        return LegacyText.toSection(Component.text()
                .append(Component.text(game.getManager().getName(), Messages.STRESSED))
                .append(Component.text(" started a new ", Messages.INFO))
                .append(Component.text(game.getType().toString(), Messages.STRESSED))
                .append(Component.text(" game. To play that game, type in chat: ", Messages.INFO))
                .append(Component.text("/game join " + game.getName(), Messages.STRESSED))
                .append(Component.text(" (If you are at another world you need to first do ", Messages.INFO))
                .append(Component.text("/" + playerWorld, Messages.STRESSED))
                .append(Component.text(")", Messages.INFO))
                .build());
    }

    /**
     * The Discord message, worded as in 2.6.3. The emoji and the tag come from config.yml, or from the jar's defaults
     * when the file has no {@code discord:} block (m2): an explicit fallback in the read would skip those defaults.
     */
    public String discordText(AbstractGame game) {
        String emoji = configured("discord.emoji");
        emoji = emoji.isEmpty() ? "" : ":" + emoji + ":";
        String configuredTag = configured("discord.tag");
        String tag;
        if (configuredTag.isEmpty()) {
            tag = "Hey, ";
        } else {
            tag = poster != null ? poster.mention(configuredTag) : "@" + configuredTag;
        }
        return emoji + " ***" + tag + " there is a new game!!!*** " + emoji
                + "\n        __**Host:**__          " + game.getManager().getName()
                + "\n        __**Title:**__            " + game.getName()
                + "\n        __**World:**__            " + worldName(game)
                + "\n        __**Time Start:**__ " + londonTime()
                + "\nTo join the game type in minecraft chat: ```css\n/game join " + game.getName() + "```";
    }

    /** The value in config.yml, else the jar's default, else empty. */
    private String configured(String path) {
        String value = plugin.getConfig().getString(path);
        return value == null ? "" : value;
    }

    /** The game's world. GeoGuessr has none as its warp before round 1, so it keeps its own world. */
    private String worldName(AbstractGame game) {
        World world = game instanceof GeoGuessrGame geo ? geo.getWorld() : null;
        if (world == null) {
            Location warp = game.getWarp();
            world = warp == null ? null : warp.getWorld();
        }
        if (world == null) {
            Player manager = Bukkit.getPlayer(game.getManager().getUniqueId());
            world = manager == null ? null : manager.getWorld();
        }
        return world == null ? "unknown" : world.getName();
    }

    private void postToDiscord(AbstractGame game) {
        String key = channelKey();
        if (poster == null || key == null || key.isEmpty()) {
            return;
        }
        boolean sent;
        try {
            sent = poster.post(key, discordText(game));
        } catch (RuntimeException | LinkageError e) {
            warnChannelOnce("Discord post failed: " + e);
            return;
        }
        if (!sent) {
            warnChannelOnce("Discord channel '" + key + "' not found (is DiscordSRV connected yet?). "
                    + "New-game posts are skipped until it is.");
        }
    }

    private void warnChannelOnce(String text) {
        if (!channelWarned) {
            channelWarned = true;
            plugin.getLogger().warning(text);
        }
    }

    private static String londonTime() {
        Calendar calendar = new GregorianCalendar();
        TimeZone zone = calendar.getTimeZone();
        zone.setID("Europe/London");
        zone.setRawOffset(0);
        calendar.setTimeZone(zone);
        SimpleDateFormat format = (SimpleDateFormat) DateFormat.getTimeInstance(DateFormat.SHORT, Locale.UK);
        format.setCalendar(calendar);
        format.applyPattern("HH:mm z");
        return format.format(calendar.getTime());
    }
}
