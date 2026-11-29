package com.mcmiddleearth.minigames.text;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;

/**
 * The single class that calls DiscordSRV. {@link Announcer} creates it only when the DiscordSRV plugin is present
 * and enabled, so on a server without DiscordSRV (or under MockBukkit) this class is never loaded.
 */
final class DiscordSrvPoster implements DiscordPoster {

    @Override
    public boolean channelKnown(String key) {
        return DiscordSRV.getPlugin().getChannels().keySet().stream().anyMatch(name -> name.equalsIgnoreCase(key));
    }

    @Override
    public String mention(String tag) {
        return github.scarsz.discordsrv.util.DiscordUtil.convertMentionsFromNames("@" + tag,
                DiscordSRV.getPlugin().getMainGuild());
    }

    @Override
    public boolean post(String channelKey, String message) {
        TextChannel channel = DiscordSRV.getPlugin().getDestinationTextChannelForGameChannelName(channelKey);
        if (channel == null) {
            return false;
        }
        github.scarsz.discordsrv.util.DiscordUtil.sendMessage(channel, message, 0, false);
        return true;
    }
}
