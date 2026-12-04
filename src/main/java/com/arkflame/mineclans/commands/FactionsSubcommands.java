package com.arkflame.mineclans.commands;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.commands.subcommands.*;
import com.arkflame.mineclans.features.*;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

/**
 * The {@code /f} subcommand table: every name and alias that {@link FactionsCommand} dispatches directly, with its
 * usage, permission and the config feature that switches it on or off. Features that parse their own arguments are
 * listed separately by {@link FactionsFeatureRegistry}.
 */
final class FactionsSubcommands {

    /** Name or alias to subcommand. Insertion order is the order help and tab completion read them in. */
    static final Map<String, Subcommand> COMMANDS = new LinkedHashMap<>();

    static {
        add("help", "[page]", (s, a) -> FactionsHelpCommand.onCommand(s, a.getNumber(1)), null, null);
        addPlayer("create", "<name>", FactionsCreateCommand::onCommand);
        addPlayer("join", "<faction>", FactionsJoinCommand::onCommand, "accept");
        addPlayer("leave", "", FactionsLeaveCommand::onCommand);
        addPlayer("home", "", (p, a) -> FactionsHomeCommand.onCommand(p));
        addPlayer("sethome", "", (p, a) -> FactionsSetHomeCommand.onCommand(p));
        addPlayer("claim", "[fill]", FactionsClaimCommand::onCommand);
        addPlayer("trust", "<player>", (p, a) -> MineClans.getInstance().getClaimTrust().trust(p, a.getText(0)));
        addPlayer("untrust", "<player>", (p, a) -> MineClans.getInstance().getClaimTrust().untrust(p, a.getText(0)));
        addPlayer("trusted", "[page]", (p, a) -> MineClans.getInstance().getClaimTrust().list(p, a.getText(0)));
        addPlayer("unclaim", "[all]", FactionsUnclaimCommand::onCommand);
        addPlayer("claims", "[page]", FactionsClaimsCommand::onCommand);
        addPlayer("tpclaim", "<number>", FactionsTPClaimCommand::onCommand, "claimtp");
        addPlayer("map", "", FactionsMapCommand::onCommand);
        addPlayer("mapmode", "", FactionsMapModeCommand::onCommand, "claimparticles");
        addPlayer("focus", "<faction>", FactionsFocusCommand::onCommand);
        addPlayer("bank", "", FactionsBankCommand::onCommand);
        addPlayer("deposit", "<amount>", FactionsDepositCommand::onCommand, "d");
        addPlayer("withdraw", "<amount>", FactionsWithdrawCommand::onCommand, "w");
        addPlayer("who", "[player|faction]", (p, a) ->
                FactionsWhoCommand.onCommand(p, a, "info".equalsIgnoreCase(a.getText(0))), "show", "info");
        addPlayer("members", "[faction]", FactionsMembersCommand::onCommand);
        addPlayer("power", "[player]", FactionsPowerCommand::onCommand);
        addPlayer("invite", "<player>", FactionsInviteCommand::onCommand);
        addPlayer("uninvite", "<player>", FactionsUninviteCommand::onCommand, "deinvite");
        addPlayer("invites", "", FactionsInvitesCommand::onCommand);
        addPlayer("kick", "<player> [reason]", FactionsKickCommand::onCommand);
        addPlayer("announcement", "[message]", FactionsAnnouncementCommand::onCommand);
        addPlayer("promote", "<player> [rank]", FactionsPromoteCommand::onCommand);
        addPlayer("demote", "<player> [rank]", FactionsDemoteCommand::onCommand);
        addPlayer("open", "", FactionsOpenCommand::onCommand);
        // "tag" is the short clan tag feature (/f tag), so it is no longer a rename alias.
        addPlayer("rename", "<new name>", FactionsRenameCommand::onCommand);
        addPlayer("discord", "[invite]", FactionsDiscordCommand::onCommand);
        addPlayer("disband", "[confirm]", FactionsDisbandCommand::onCommand);
        addPlayer("displayname", "<name>", FactionsDisplaynameCommand::onCommand);
        addPlayer("chat", "[f|a|t|public]", (p, a) -> FactionsChatCommand.onCommand(p, a.getText(0)), "c");
        addPlayer("tl", "", FactionsTellLocationCommand::onCommand, "telllocation");
        addPlayer("friendlyfire", "", FactionsFriendlyFireCommand::onCommand, "ff");
        addPlayer("chest", "", (p, a) -> FactionsChestCommand.onCommand(p));
        add("upgrades", "", (s, a) -> FactionsUpgradesCommand.onCommand((Player) s), CommandPermissions.gateFor("upgrades"), "upgrades");
        addPlayer("enemy", "<faction>", (p, a) -> RelationsFeature.handle(p, "enemy", a.getText(1)));
        addPlayer("neutral", "<faction>", (p, a) -> RelationsFeature.handle(p, "neutral", a.getText(1)));
        addPlayer("ally", "<faction>", (p, a) -> RelationsFeature.handle(p, "ally", a.getText(1)));
        addPlayer("truce", "<faction>", (p, a) -> RelationsFeature.handle(p, "truce", a.getText(1)));
        addPlayer("relationaccept", "<faction>", (p, a) -> RelationsFeature.handle(p, "accept", a.getText(1)), "acceptrelation");
        addPlayer("relationdeny", "<faction>", (p, a) -> RelationsFeature.handle(p, "deny", a.getText(1)), "denyrelation");
        addPlayer("melody", "<melody>", FactionsMelodyCommand::onCommand);
        addPlayer("buff", "", FactionsBuffCommand::onCommand);
        addPlayer("events", "[start|end|bases]", FactionsEventCommand::onCommand, "event");
        addPlayer("list", "[page]", FactionsListCommand::onCommand);
        addPlayer("transfer", "<player>", FactionsTransferCommand::onCommand);
        add("god", "", (s, a) -> FactionsGodCommand.onCommand((Player) s, a), CommandPermissions.gateFor("god"), null);
        add("fly", "", (s, a) -> FactionsFlyCommand.onCommand((Player) s, a), CommandPermissions.gateFor("fly"), null);
        addPlayer("rally", "", FactionsRallyCommand::onCommand);
        addPlayer("nearby", "[radius]", FactionsNearbyCommand::onCommand);
        addPlayer("near", "[radius]", FactionsNearbyCommand::onCommand);
        addPlayer("autoclaim", "", (p, a) -> AutoClaimFeature.toggle(p, false));
        addPlayer("autounclaim", "", (p, a) -> AutoClaimFeature.toggle(p, true));
        addPlayer("delhome", "", (p, a) -> ExtrasFeature.handle(p, "delhome", new String[0]));
        addPlayer("motd", "[text]", (p, a) -> ExtrasFeature.handle(p, "motd", a.getArgs(1)));
        addPlayer("ban", "<player>", (p, a) -> ExtrasFeature.handle(p, "ban", a.getArgs(1)));
        addPlayer("unban", "<player>", (p, a) -> ExtrasFeature.handle(p, "unban", a.getArgs(1)));
        addPlayer("bans", "[page]", (p, a) -> ExtrasFeature.handle(p, "bans", a.getArgs(1)));
        addPlayer("request", "<clan>", (p, a) -> JoinRequestFeature.handle(p, "request", a.getArgs(1)));
        addPlayer("requests", "", (p, a) -> JoinRequestFeature.handle(p, "requests", a.getArgs(1)));
        addPlayer("accept", "<player>", (p, a) -> JoinRequestFeature.handle(p, "accept", a.getArgs(1)));
        addPlayer("deny", "<player>", (p, a) -> JoinRequestFeature.handle(p, "deny", a.getArgs(1)));
        addPlayer("audit", "[page] | disbanded [page]", (p, a) -> AuditLogFeature.handle(p, a.getArgs(1)));
        addPlayer("mute", "<player> <minutes>", (p, a) -> MuteFeature.handle(p, "mute", a.getArgs(1)));
        addPlayer("unmute", "<player>", (p, a) -> MuteFeature.handle(p, "unmute", a.getArgs(1)));
        add("cooldown", "clear <player>", (s, a) -> RejoinCooldownFeature.handleCooldown(s, a.getArgs(1)),
                CommandPermissions.gateFor("cooldown"), "rejoin-cooldown");
        add("delete", "<faction>", (s, a) -> FactionsDeleteCommand.onCommand((Player) s, a),
                CommandPermissions.gateFor("delete"), null);
        addPlayer("lang", "<code>", FactionsLangCommand::onCommand);
    }

    private FactionsSubcommands() {
    }

    static void addPlayer(String name, String arguments, BiConsumer<Player, ModernArguments> run, String... aliases) {
        String feature;
        switch (name) {
            case "chat":
            case "tl": feature = "chat"; break;
            case "deposit":
            case "withdraw":
            case "bank": feature = "bank"; break;
            case "buff": feature = "buffs"; break;
            // events.yml enabled: false hides /f events from help and tab and refuses it with the disabled message.
            case "events": feature = "events"; break;
            case "chest":
            case "power": feature = name; break;
            case "delhome":
            case "motd":
            case "ban":
            case "unban":
            case "bans": feature = "extras"; break;
            case "request":
            case "requests":
            case "accept":
            case "deny": feature = "requests"; break;
            case "audit": feature = "audit"; break;
            case "mute":
            case "unmute": feature = "mute"; break;
            case "ally":
            case "enemy":
            case "truce":
            case "neutral":
            case "relationaccept":
            case "relationdeny": feature = "relations"; break;
            case "autoclaim":
            case "autounclaim": feature = "autoclaim"; break;
            case "trust":
            case "untrust":
            case "trusted": feature = "trust"; break;
            case "rename": feature = "rename"; break;
            // Claim commands follow claims.yml: with claiming off they are hidden from help and tab, and say disabled.
            case "claim":
            case "unclaim":
            case "claims":
            case "tpclaim":
            case "map":
            case "mapmode": feature = "claims"; break;
            default: feature = null;
        }
        add(name, arguments, (sender, args) -> run.accept((Player) sender, args), null, feature, aliases);
    }

    static void add(String name, String arguments, BiConsumer<CommandSender, ModernArguments> run,
            String permission, String feature, String... aliases) {
        Subcommand command = new Subcommand(name, arguments, run, permission, feature);
        COMMANDS.put(name, command);
        for (String alias : aliases) {
            COMMANDS.put(alias, command);
        }
    }

    static final class Subcommand {
        final String name;
        final String arguments;
        final BiConsumer<CommandSender, ModernArguments> run;
        final String permission;
        final String feature;

        private Subcommand(String name, String arguments, BiConsumer<CommandSender, ModernArguments> run,
                String permission, String feature) {
            this.name = name;
            this.arguments = arguments;
            this.run = run;
            this.permission = permission;
            this.feature = feature;
        }

        boolean isEnabled() {
            MineClans plugin = MineClans.getInstance();
            if ("upgrades".equals(feature)) {
                return plugin != null && plugin.getUpgradesService() != null && plugin.getUpgradesService().isEnabled();
            }
            return feature == null || plugin == null || plugin.getConfigService().isEnabled(feature);
        }

        boolean isVisible(CommandSender sender) {
            return (name.equals("help") || sender instanceof Player)
                    && (permission == null || sender.hasPermission(permission)) && isEnabled();
        }
    }
}
