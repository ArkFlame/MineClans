package com.arkflame.mineclans.commands.subcommands;

import java.util.Locale;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.services.LanguageService;

public final class FactionsLangCommand {
    private FactionsLangCommand() {
    }

    public static void onCommand(Player player, ModernArguments args) {
        MineClans plugin = MineClans.getInstance();
        LanguageService languages = plugin.getLanguages();
        if (!languages.isEnabled()) {
            FactionsHelpCommand.onCommand(player, 1);
            return;
        }
        String code = args.hasArg(1) ? args.getText(1).toLowerCase(Locale.ROOT) : "";
        boolean changed = args.getArgs().length == 2 && languages.setLanguage(player, code);
        String key = changed ? "factions.lang.changed" : "factions.lang.usage";
        ChatColors.sendMessage(player, plugin.getMessages(player).getText(key,
                "%code%", code, "%codes%", String.join(", ", languages.codes())));
    }
}
