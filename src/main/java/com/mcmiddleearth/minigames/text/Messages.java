package com.mcmiddleearth.minigames.text;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.List;

/**
 * Every message MiniGames sends to a player. The wording is 2.6.3's, and the colours are the ones PluginUtils 2.0.6's
 * {@code MessageUtil} used: info aqua, error red, stressed green, stressed error dark red, highlight gold, stressed
 * highlight yellow. Plain text is never parsed: a {@code §} or {@code <} in a name or a typed answer stays literal.
 */
public final class Messages {

    public static final NamedTextColor INFO = NamedTextColor.AQUA;
    public static final NamedTextColor ERROR = NamedTextColor.RED;
    public static final NamedTextColor ERROR_STRESSED = NamedTextColor.DARK_RED;
    public static final NamedTextColor STRESSED = NamedTextColor.GREEN;
    public static final NamedTextColor HIGHLIGHT = NamedTextColor.GOLD;
    public static final NamedTextColor HIGHLIGHT_STRESSED = NamedTextColor.YELLOW;

    private static final String PREFIX = "[MiniGames] ";

    /** The width of the prefix, for the lines that are indented under a prefixed one ("[MiniGames]" plus two). */
    private static final String INDENT = " ".repeat("MiniGames".length() + 2);

    /** "[MiniGames] ", without a colour of its own: it takes the colour of the line it starts. */
    public Component prefix() {
        return Component.text(PREFIX);
    }

    /** The prefix as spaces, to line up under a prefixed line. */
    public Component indent() {
        return Component.text(INDENT);
    }

    /** A prefixed info line (aqua). */
    public Component info(String text) {
        return infoLine(Component.text(text));
    }

    /** A prefixed error line (red). */
    public Component error(String text) {
        return errorLine(Component.text(text));
    }

    /** The text in the stressed colour (green), no prefix. It is meant to sit inside an info line. */
    public Component stressed(String text) {
        return Component.text(text, STRESSED);
    }

    /** The text in the stressed error colour (dark red), no prefix. It is meant to sit inside an error line. */
    public Component errorStressed(String text) {
        return Component.text(text, ERROR_STRESSED);
    }

    /** The text in the highlight colour (gold), no prefix. */
    public Component highlight(String text) {
        return Component.text(text, HIGHLIGHT);
    }

    /** The text in the stressed highlight colour (yellow), no prefix. */
    public Component highlightStressed(String text) {
        return Component.text(text, HIGHLIGHT_STRESSED);
    }

    public Component infoLine(Component body) {
        return Component.text().color(INFO).append(prefix()).append(body).build();
    }

    public Component errorLine(Component body) {
        return Component.text().color(ERROR).append(prefix()).append(body).build();
    }

    /** An info line under a prefixed one: spaces instead of the prefix. */
    public Component indentedInfoLine(Component body) {
        return Component.text().color(INFO).append(indent()).append(body).build();
    }

    /** An info line with no prefix. */
    public Component plainInfoLine(Component body) {
        return Component.text().color(INFO).append(body).build();
    }

    public void sendInfo(Audience to, Component body) {
        to.sendMessage(infoLine(body));
    }

    public void sendInfo(Audience to, String text) {
        to.sendMessage(info(text));
    }

    public void sendError(Audience to, Component body) {
        to.sendMessage(errorLine(body));
    }

    public void sendError(Audience to, String text) {
        to.sendMessage(error(text));
    }

    public void sendIndentedInfo(Audience to, Component body) {
        to.sendMessage(indentedInfoLine(body));
    }

    public void sendIndentedInfo(Audience to, String text) {
        sendIndentedInfo(to, Component.text(text));
    }

    public void sendPlainInfo(Audience to, Component body) {
        to.sendMessage(plainInfoLine(body));
    }

    public void sendPlainInfo(Audience to, String text) {
        sendPlainInfo(to, Component.text(text));
    }

    /** A prefixed info line to everybody on the server. */
    public void broadcast(Component body) {
        Bukkit.getServer().broadcast(infoLine(body));
    }

    /** Clicking the text puts the command in the chat box, as 2.6.3's clickable lines did (FancyMessage default). */
    public Component clickable(Component text, String command) {
        return text.clickEvent(ClickEvent.suggestCommand(command));
    }

    /** Clicking the text runs the command at once. 2.6.3 did this only for the folder entries of a file list. */
    public Component runnable(Component text, String command) {
        return text.clickEvent(ClickEvent.runCommand(command));
    }

    /** The text with a hover tooltip. */
    public Component withHover(Component text, Component hover) {
        return text.hoverEvent(HoverEvent.showText(hover));
    }

    /** Entries per page of a list. */
    public static final int PAGE_LENGTH = 10;

    /**
     * Sends a header, one page of the lines, and, when there is more than one page, a pager line:
     * {@code [< Prev] Page 2/3 [Next >]}. The buttons run {@code command + " " + page}. A page out of range is
     * moved into range, as PluginUtils' list did.
     */
    public void sendList(Audience to, Component header, List<Component> lines, String command, int page) {
        int maxPage = Math.max(1, (int) Math.ceil(lines.size() / (float) PAGE_LENGTH));
        page = Math.max(1, Math.min(page, maxPage));
        to.sendMessage(header);
        for (int i = (page - 1) * PAGE_LENGTH; i < lines.size() && i < page * PAGE_LENGTH; i++) {
            to.sendMessage(lines.get(i));
        }
        if (maxPage > 1) {
            to.sendMessage(pager(command, page, maxPage));
        }
    }

    private Component pager(String command, int page, int maxPage) {
        List<Component> parts = new ArrayList<>();
        if (page > 1) {
            parts.add(pageButton("[\u2039 Prev]", command, page - 1));
        }
        parts.add(Component.text("Page " + page + "/" + maxPage, NamedTextColor.GRAY));
        if (page < maxPage) {
            parts.add(pageButton("[Next \u203a]", command, page + 1));
        }
        return Component.join(JoinConfiguration.spaces(), parts);
    }

    private Component pageButton(String label, String command, int page) {
        return Component.text(label, INFO)
                .clickEvent(ClickEvent.runCommand(command + " " + page))
                .hoverEvent(HoverEvent.showText(Component.text("Page " + page)));
    }

    /** A plain text component. */
    public TextComponent text(String text) {
        return Component.text(text);
    }
}
