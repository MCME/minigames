/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.pluginutil.NumericUtil;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class QuizGameShowCategories extends AbstractGameCommand{
    
    public QuizGameShowCategories(String... permissionNodes) {
        super(0, true, permissionNodes);
        cmdGroup = CmdGroup.LORE_QUIZ;
        setShortDescription(": Shows all available question categories.");
        setUsageDescription(": Shows all available question categories.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        List<Component> categories = new ArrayList<>();
        for(String line: PluginData.getQuestionCategories()) {
            categories.add(Component.text().color(NamedTextColor.WHITE)
                                        .append(messages().stressed(String.valueOf(line.charAt(0))))
                                        .append(Component.text(line.substring(1))).build());
        }
        Component header = messages().infoLine(Component.text("Available categories for quiz questions. ", NamedTextColor.DARK_GREEN));
        int page = 1;
        if(args.length>0 && NumericUtil.isInt(args[0])) {
            page=NumericUtil.getInt(args[0]);
        }
        messages().sendList(cs, header, categories, "/game showcategories", page);
    }
}
