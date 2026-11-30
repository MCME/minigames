package com.mcmiddleearth.minigames.text;

/**
 * What {@link Announcer} needs from Discord. The only implementation, {@code DiscordSrvPoster}, is the one place
 * that touches {@code github.scarsz.discordsrv} classes. It is created only after the DiscordSRV plugin was found
 * enabled, so a server without DiscordSRV never loads those types. No DiscordSRV type appears in this interface.
 */
interface DiscordPoster {

    /** True if DiscordSRV's channel map has this game channel name (compared ignoring case, as DiscordSRV does). */
    boolean channelKnown(String key);

    /** Turns the configured tag (a role or user name) into a Discord mention. */
    String mention(String tag);

    /** Sends the message to the channel DiscordSRV maps to this key. False if that channel can't be resolved now. */
    boolean post(String channelKey, String message);
}
