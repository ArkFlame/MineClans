package com.arkflame.mineclans.commands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.bukkit.command.CommandSender;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.commands.subcommands.*;
import com.arkflame.mineclans.features.*;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.commands.ModernCommand;
import com.arkflame.mineclans.services.LanguageService;
import com.arkflame.mineclans.services.UpgradesService;

public class FactionsCommand extends ModernCommand {
    private final List<FeatureCommand> features;

    public FactionsCommand() {
        super("mineclans", "f", "c", "clans", "clan", "guilds", "guild", "factions");
        MineClans plugin = MineClans.getInstance();
        features = Arrays.asList(new WarpsFeature(plugin), new DescriptionFeature(plugin), plugin.getClaimFlags(),
                new LeaderboardFeature(plugin), new InviteExpiryFeature(plugin));
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        LanguageService languages = MineClans.getInstance().getLanguages();
        if (sender instanceof Player && languages != null && languages.isEnabled()) {
            if (args.length == 2 && "lang".equalsIgnoreCase(args[0])) {
                String prefix = args[1].toLowerCase(Locale.ROOT);
                return languages.codes().stream().filter(code -> code.startsWith(prefix)).collect(Collectors.toList());
            }
        }
        List<String> suggestions = new ArrayList<>(super.tabComplete(sender, alias, args));
        if (sender instanceof Player && args.length > 0) {
            String input = args[args.length - 1].toLowerCase(Locale.ROOT);
            for (FeatureCommand feature : features) {
                if (!feature.enabled()) {
                    continue;
                }
                if (args.length == 1 && feature.name.startsWith(input) && !suggestions.contains(feature.name)) {
                    suggestions.add(feature.name);
                } else if (args.length > 1 && feature.name.equalsIgnoreCase(args[0])) {
                    suggestions.clear();
                    for (String option : feature.complete((Player) sender, Arrays.copyOfRange(args, 1, args.length))) {
                        if (option.startsWith(input)) {
                            suggestions.add(option);
                        }
                    }
                    return suggestions;
                }
            }
        }
        if (args.length == 1 && sender instanceof Player && sender.hasPermission(UpgradesService.PERMISSION)
                && MineClans.getInstance().getUpgradesService().isEnabled()
                && "upgrades".startsWith(args[0].toLowerCase(Locale.ROOT)) && !suggestions.contains("upgrades")) {
            suggestions.add("upgrades");
        }
        if (args.length == 1 && sender.hasPermission("mineclans.admin")
                && "reload".startsWith(args[0].toLowerCase(Locale.ROOT)) && !suggestions.contains("reload")) {
            suggestions.add("reload");
        }
        if (args.length == 1 && sender instanceof Player && languages != null && languages.isEnabled()
                && "lang".startsWith(args[0].toLowerCase(Locale.ROOT)) && !suggestions.contains("lang")) {
            suggestions.add("lang");
        }
        return suggestions;
    }

    @Override
    public void onCommand(CommandSender sender, ModernArguments args) {
        String basePath = "factions.";

        if (!args.hasArg(0)) {
            FactionsHelpCommand.onCommand(sender, 1);
            return;
        }

        if (!(sender instanceof Player)) {
            ChatColors.sendMessage(sender, MineClans.getInstance().getMessages(sender).getText(basePath + "no-console"));
            return;
        }

        Player player = (Player) sender;
        MineClans.runForEntity(player, () -> {
            String subcommand = args.getText(0);
            for (FeatureCommand feature : features) {
                if (feature.name.equalsIgnoreCase(subcommand)) {
                    if (feature.enabled()) {
                        feature.execute(player, args.getArgs(1));
                    } else {
                        feature.disabled(player);
                    }
                    return;
                }
            }
            switch (subcommand.toLowerCase()) {
                case "lang":
                    FactionsLangCommand.onCommand(player, args);
                    break;
                case "power":
                    FactionsPowerCommand.onCommand(player, args);
                    break;
                case "map":
                    FactionsMapCommand.onCommand(player, args);
                    break;
                case "tpclaim":
                case "claimtp":
                    FactionsTPClaimCommand.onCommand(player, args);
                    break;
                case "claim":
                    FactionsClaimCommand.onCommand(player, args);
                    break;
                case "unclaim":
                    FactionsUnclaimCommand.onCommand(player, args);
                    break;
                case "claims":
                    FactionsClaimsCommand.onCommand(player, args);
                    break;
                case "create":
                    FactionsCreateCommand.onCommand(player, args);
                    break;
                case "disband":
                    FactionsDisbandCommand.onCommand(player, args);
                    break;
                case "who":
                case "show":
                case "info":
                    FactionsWhoCommand.onCommand(player, args, "info".equalsIgnoreCase(subcommand));
                    break;
                case "invite":
                    FactionsInviteCommand.onCommand(player, args);
                    break;
                case "open":
                    FactionsOpenCommand.onCommand(player, args);
                    break;
                case "accept":
                case "join":
                    FactionsJoinCommand.onCommand(player, args);
                    break;
                case "leave":
                    FactionsLeaveCommand.onCommand(player, args);
                    break;
                case "transfer":
                    FactionsTransferCommand.onCommand(player, args);
                    break;
                case "rename":
                case "tag":
                    FactionsRenameCommand.onCommand(player, args);
                    break;
                case "displayname":
                    FactionsDisplaynameCommand.onCommand(player, args);
                    break;
                case "list":
                    FactionsListCommand.onCommand(player, args);
                    break;
                case "chat":
                case "c":
                    FactionsChatCommand.onCommand(player);
                    break;
                case "tl":
                case "telllocation":
                    FactionsTellLocationCommand.onCommand(player, args);
                    break;
                case "ff":
                case "friendlyfire":
                    FactionsFriendlyFireCommand.onCommand(player, args);
                    break;
                case "home":
                    FactionsHomeCommand.onCommand(player);
                    break;
                case "sethome":
                    FactionsSetHomeCommand.onCommand(player);
                    break;
                case "chest":
                    FactionsChestCommand.onCommand(player);
                    break;
                case "upgrades":
                    FactionsUpgradesCommand.onCommand(player);
                    break;
                case "enemy":
                case "neutral":
                case "ally":
                    FactionsRelationSetCommand.onCommand(player, args);
                    break;
                case "promote":
                    FactionsPromoteCommand.onCommand(player, args);
                    break;
                case "demote":
                    FactionsDemoteCommand.onCommand(player, args);
                    break;
                case "kick":
                    FactionsKickCommand.onCommand(player, args);
                    break;
                case "focus":
                    FactionsFocusCommand.onCommand(player, args);
                    break;
                case "deposit":
                case "d":
                    FactionsDepositCommand.onCommand(player, args);
                    break;
                case "withdraw":
                case "w":
                    FactionsWithdrawCommand.onCommand(player, args);
                    break;
                case "events":
                case "event":
                    FactionsEventCommand.onCommand(player, args);
                    break;
                case "melody":
                    FactionsMelodyCommand.onCommand(player, args);
                    break;
                case "uninvite":
                case "deinvite":
                    FactionsUninviteCommand.onCommand(player, args);
                    break;
                case "buff":
                    FactionsBuffCommand.onCommand(player, args);
                    break;
                case "help":
                    FactionsHelpCommand.onCommand(sender, args.getNumber(1));
                    break;
                case "discord":
                    FactionsDiscordCommand.onCommand(player, args);
                    break;
                case "announcement":
                    FactionsAnnouncementCommand.onCommand(player, args);
                    break;
                case "invites":
                    FactionsInvitesCommand.onCommand(player, args);
                    break;
                case "bank":
                    FactionsBankCommand.onCommand(player, args);
                    break;
                case "god":
                    FactionsGodCommand.onCommand(player, args);
                    break;
                case "fly":
                    FactionsFlyCommand.onCommand(player, args);
                    break;
                case "rally":
                    FactionsRallyCommand.onCommand(player, args);
                    break;
                case "nearby":
                    FactionsNearbyCommand.onCommand(player, args);
                    break;
                case "delete":
                    FactionsDeleteCommand.onCommand(player, args);
                    break;
                default:
                    FactionsHelpCommand.onCommand(sender, 1);
                    break;
            }
        });
    }
}
