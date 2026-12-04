package com.arkflame.mineclans.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.commands.FactionsSubcommands.Subcommand;
import com.arkflame.mineclans.services.LanguageService;
import com.arkflame.mineclans.utils.MelodyUtil;

/** Tab-completion candidates for the words after a {@code /f} subcommand. Reads cached data only. */
final class FactionsTabSuggestions {

    private FactionsTabSuggestions() {
    }

    static List<String> languageCodesStartingWith(LanguageService languages, String typed) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<String> codes = new ArrayList<>();
        for (String code : languages.codes()) {
            if (code.startsWith(prefix)) {
                codes.add(code);
            }
        }
        return codes;
    }

    /** Suggestions for the argument after a subcommand, e.g. pages, online players or melodies. */
    static void addSecondArgumentSuggestions(CommandSender sender, Subcommand command,
            Set<String> suggestions) {
        switch (command.name) {
            case "chat":
                suggestions.addAll(Arrays.asList("f", "a", "t", "public"));
                break;
            case "list":
            case "claims":
            case "help":
            case "audit":
                for (int page = 1; page <= 5; page++) {
                    suggestions.add(String.valueOf(page));
                }
                if ("audit".equals(command.name)) {
                    suggestions.add("disbanded");
                }
                break;
            case "events":
                if (sender.hasPermission("mineclans.events.start")) suggestions.add("start");
                if (sender.hasPermission("mineclans.events.end")) suggestions.add("end");
                break;
            case "unclaim":
                suggestions.add("all");
                break;
            case "melody":
                for (MelodyUtil.Melody melody : MelodyUtil.Melody.values()) {
                    suggestions.add(melody.name().toLowerCase(Locale.ROOT));
                }
                break;
            case "who":
            case "power":
            case "invite":
            case "uninvite":
            case "kick":
            case "promote":
            case "demote":
            case "transfer":
            case "ban":
            case "mute":
            case "unmute":
                if (sender instanceof Player) {
                    Player viewer = (Player) sender;
                    for (Player target : sender.getServer().getOnlinePlayers()) {
                        if (viewer.canSee(target)) suggestions.add(target.getName());
                    }
                }
                break;
            default:
                break;
        }
    }
}
