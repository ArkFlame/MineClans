package com.arkflame.mineclans.commands.subcommands;

import java.util.ArrayList;
import java.util.Map;

import org.bukkit.command.CommandSender;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.commands.FactionsCommand;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.Paginator;

public class FactionsHelpCommand {
    private static final String BASE_PATH = "factions.help.";

    public static void onCommand(CommandSender sender, int page) {
        Paginator<Map.Entry<String, String>> commands =
                new Paginator<>(new ArrayList<>(FactionsCommand.helpUsages(sender).entrySet()), 5);
        int maxPages = Math.max(1, commands.getTotalPages());
        int currentPage = Math.max(1, Math.min(page, maxPages));
        ConfigWrapper messages = MineClans.getInstance().getMessages(sender);
        StringBuilder message = new StringBuilder(formatPage(messages.getText(BASE_PATH + "header"), currentPage, maxPages));
        String line = messages.getText(BASE_PATH + "line");
        for (Map.Entry<String, String> command : commands.getPage(currentPage)) {
            message.append('\n').append(line.replace("{command}", command.getValue())
                    .replace("{description}", messages.getText(BASE_PATH + "usage." + command.getKey())));
        }
        String footer = messages.getText(BASE_PATH + "footer");
        if (!footer.isEmpty()) {
            message.append('\n').append(formatPage(footer, currentPage, maxPages));
        }
        sender.sendMessage(message.toString().trim());
    }

    private static String formatPage(String text, int page, int maxPages) {
        return text.replace("{page}", String.valueOf(page)).replace("{maxPages}", String.valueOf(maxPages));
    }
}
