package com.arkflame.mineclans.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.commands.subcommands.*;
import com.arkflame.mineclans.features.*;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernCommand;
import com.arkflame.mineclans.services.LanguageService;
import com.arkflame.mineclans.services.RankAssignmentRules;
import com.arkflame.mineclans.services.UpgradesService;
import com.arkflame.mineclans.utils.BrandPlaceholders;
import com.arkflame.mineclans.utils.MelodyUtil;

public class FactionsCommand extends ModernCommand {
    private static final Map<String, Subcommand> COMMANDS = new LinkedHashMap<>();
    private final List<FeatureCommand> features;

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

    public FactionsCommand() {
        super("mineclans", "f", "c", "clans", "clan", "guilds", "guild", "factions", "radar");
        this.features = featureCommands();
    }

    private static List<FeatureCommand> featureCommands() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return Collections.emptyList();
        }
        List<FeatureCommand> commands = new ArrayList<>();
        for (FeatureCommand feature : Arrays.asList(new WarpsFeature(plugin), new com.arkflame.mineclans.features.HomesFeature(plugin), new DescriptionFeature(plugin),
                plugin.getClaimFlags(), new LeaderboardFeature(plugin), new InviteExpiryFeature(plugin),
                new com.arkflame.mineclans.features.BordersFeature(plugin),
                new RelationsFeature(plugin), new RolesFeature(plugin), plugin.getAutoClaim(),
                new QuestsFeature(plugin), new PerksFeature(plugin), new LevelFeature(plugin),
                new ChatSpyFeature(plugin), new SeenFeature(plugin), new CompareFeature(plugin),
                new AchievementsFeature(plugin), new ClaimInfoFeature(plugin),
                new BankLogFeature(plugin), new StatsFeature(plugin), new WarsFeature(plugin),
                new TagFeature(plugin), new WelcomeFeature(plugin), new PlaytimeFeature(plugin),
                new StuckFeature(plugin), new com.arkflame.mineclans.features.SlowChatFeature(plugin),
                new com.arkflame.mineclans.features.RadarFeature(plugin),
                new com.arkflame.mineclans.features.TasksFeature(plugin))) {
            if (feature != null) {
                commands.add(feature);
            }
        }
        return commands;
    }

    private static void addPlayer(String name, String arguments, BiConsumer<Player, ModernArguments> run, String... aliases) {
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

    private static void add(String name, String arguments, BiConsumer<CommandSender, ModernArguments> run,
            String permission, String feature, String... aliases) {
        Subcommand command = new Subcommand(name, arguments, run, permission, feature);
        COMMANDS.put(name, command);
        for (String alias : aliases) {
            COMMANDS.put(alias, command);
        }
    }

    /** Localised message text, or the raw key when no plugin instance exists (unit tests). */
    private static String text(CommandSender sender, String key) {
        MineClans plugin = MineClans.getInstance();
        return plugin == null ? key : plugin.getMessages(sender).getText(key);
    }

    public static Map<String, String> helpUsages(CommandSender sender) {
        Map<String, String> usages = new LinkedHashMap<>();
        // The first label left after commands.yml, so /clans is shown when /f is disabled.
        String label = "/" + BrandPlaceholders.label() + " ";
        COMMANDS.forEach((name, command) -> {
            if (name.equals(command.name) && command.isVisible(sender)) {
                usages.put(name, label + name + (command.arguments.isEmpty() ? "" : " " + command.arguments));
            }
        });
        for (FeatureCommand feature : featureCommands()) {
            if (feature.enabled() && !usages.containsKey(feature.name)) {
                usages.put(feature.name, label + feature.name);
            }
        }
        return usages;
    }

    private static List<String> languageCodesStartingWith(LanguageService languages, String typed) {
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
    private static void addSecondArgumentSuggestions(CommandSender sender, Subcommand command,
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

    /**
     * Same blank-token rule as execute() for the words already typed, so "/f  cl" completes as ["cl"].
     * The last token is the word being completed and is kept even when empty ("/f " gives [""]).
     */
    static String[] completionTokens(String[] rawArgs) {
        if (rawArgs == null || rawArgs.length == 0) {
            return new String[] {""};
        }
        String[] earlier = dropBlankTokens(Arrays.copyOf(rawArgs, rawArgs.length - 1));
        String[] out = Arrays.copyOf(earlier, earlier.length + 1);
        out[earlier.length] = rawArgs[rawArgs.length - 1] == null ? "" : rawArgs[rawArgs.length - 1];
        return out;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] rawArgs) {
        String[] args = completionTokens(rawArgs);
        if (isChatAlias(alias)) {
            return chatAliasCompletions(sender, rawArgs, args);
        }
        if (isRadarAlias(alias)) {
            // /radar takes no arguments: it toggles the radar, so it offers nothing rather than every subcommand.
            return new ArrayList<>();
        }
        LanguageService languages = MineClans.getInstance() == null ? null : MineClans.getInstance().getLanguages();
        if (sender instanceof Player && languages != null && languages.isEnabled()
                && args.length == 2 && "lang".equalsIgnoreCase(args[0])) {
            return languageCodesStartingWith(languages, args[1]);
        }
        Set<String> suggestions = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (args.length == 1) {
            COMMANDS.forEach((name, command) -> {
                if (command.isVisible(sender)) suggestions.add(name);
            });
            if (sender instanceof Player) {
                for (FeatureCommand feature : features) {
                    if (feature.enabled()) suggestions.add(feature.name);
                }
            }
        } else {
            String first = args[0].toLowerCase(Locale.ROOT);
            Subcommand command = COMMANDS.get(first);
            if (args.length == 2 && command != null && command.isVisible(sender)) {
                addSecondArgumentSuggestions(sender, command, suggestions);
            }
            if (args.length == 3 && sender instanceof Player && command != null
                    && ("promote".equals(command.name) || "demote".equals(command.name))) {
                // Only ranks strictly below the sender's own are offered, never LEADER.
                FactionPlayer self = MineClans.getInstance() == null ? null
                        : MineClans.getInstance().getAPI().getFactionPlayer(((Player) sender).getUniqueId());
                if (self != null) {
                    for (Rank rank : RankAssignmentRules.assignable(self.getRank())) {
                        suggestions.add(rank.name().toLowerCase(Locale.ROOT));
                    }
                }
            }
            if (sender instanceof Player) {
                // Everything after the feature name is passed on, so feature
                // arguments at any depth (e.g. /f roles set <rank>) complete.
                String[] rest = Arrays.copyOfRange(args, 1, args.length);
                for (FeatureCommand feature : features) {
                    if (feature.name.equalsIgnoreCase(first) && feature.enabled()) {
                        suggestions.addAll(feature.complete((Player) sender, rest));
                    }
                }
                // /f untrust <name> completes from the trusted list; the feature name is "trust", so route it here.
                // /f accept and /f deny complete requester names from the cached pending list, never the database.
                // /f unban completes banned names from the cached ban list, never the database.
                if (first.equalsIgnoreCase("unban") && args.length == 2) {
                    suggestions.addAll(ExtrasFeature.completeUnban((Player) sender));
                }
                if ((first.equalsIgnoreCase("accept") || first.equalsIgnoreCase("deny")) && args.length == 2) {
                    suggestions.addAll(JoinRequestFeature.completePending((Player) sender, args[1]));
                }
                if (first.equalsIgnoreCase("untrust") && args.length == 2) {
                    MineClans trustPlugin = MineClans.getInstance();
                    if (trustPlugin != null && trustPlugin.getClaimTrust() != null) {
                        suggestions.addAll(trustPlugin.getClaimTrust().completeUntrust((Player) sender));
                    }
                }
            }
            MineClans plugin = MineClans.getInstance();
            if (args.length == 2 && plugin != null && command != null
                    && (command.arguments.equals("<faction>") || command.name.equals("who")
                            || command.name.equals("members"))) {
                suggestions.addAll(plugin.getFactionManager().getCachedNames());
            }
        }
        MineClans upgradesPlugin = MineClans.getInstance();
        if (args.length == 1 && sender instanceof Player && sender.hasPermission(UpgradesService.PERMISSION)
                && upgradesPlugin != null && upgradesPlugin.getUpgradesService() != null
                && upgradesPlugin.getUpgradesService().isEnabled()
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
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        suggestions.removeIf(name -> !name.toLowerCase(Locale.ROOT).startsWith(prefix));
        return new ArrayList<>(suggestions);
    }

    /** True when the command was typed as the short {@code /c} alias (case-insensitive). */
    static boolean isChatAlias(String label) {
        return "c".equalsIgnoreCase(label);
    }

    /**
     * Whether a typed line goes to clan chat instead of the subcommand dispatcher. Only {@code /c} with a first word
     * that does not dispatch chats. {@code /c} with no words, and {@code /f} in every form, take the same dispatch path
     * as {@code /f} does. {@code dispatched} is {@link #dispatchesChatAlias} for the first word.
     */
    static boolean routesToChat(String label, boolean hasFirstArg, boolean dispatched) {
        return isChatAlias(label) && hasFirstArg && !dispatched;
    }

    /** A first token that names a subcommand, alias or feature. */
    boolean isKnownSubcommand(String name) {
        if ("help".equals(name) || COMMANDS.containsKey(name)) {
            return true;
        }
        for (FeatureCommand feature : features) {
            if (feature.name.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code /c <name>} runs the subcommand rather than chat. Reads the {@code command-alias} block of chat.yml;
     * without a running plugin (tests) the defaults apply.
     */
    boolean dispatchesChatAlias(String name, String rest) {
        MineClans plugin = MineClans.getInstance();
        boolean enabled = true;
        ChatAliasRules.Mode mode = ChatAliasRules.Mode.SMART;
        Object allowed = null;
        Object blocked = null;
        if (plugin != null && plugin.getConfigService() != null) {
            enabled = plugin.getConfigService().getBoolean("chat", "command-alias.enabled", true);
            mode = ChatAliasRules.Mode.parse(plugin.getConfigService().get("chat", "command-alias.mode"));
            allowed = plugin.getConfigService().get("chat", "command-alias.allow-list");
            blocked = plugin.getConfigService().get("chat", "command-alias.block-list");
        }
        return ChatAliasRules.dispatches(enabled, mode, ChatAliasRules.allowList(allowed),
                ChatAliasRules.blockList(blocked), name, isRunnableSubcommand(name), rest, takesArguments(name));
    }

    /**
     * A word that names a subcommand or feature that is switched on. A disabled one (claims off, say) is chat after
     * {@code /c}, not a "feature disabled" notice.
     */
    boolean isRunnableSubcommand(String name) {
        if (!isKnownSubcommand(name)) {
            return false;
        }
        Subcommand command = COMMANDS.get(name);
        if (command != null) {
            return command.isEnabled();
        }
        for (FeatureCommand feature : features) {
            if (feature.name.equalsIgnoreCase(name)) {
                return feature.enabled();
            }
        }
        return true;
    }

    /**
     * Tab completion after {@code /c}. The first word offers every word that would run in the current mode (smart: each
     * visible subcommand, alias and feature; allow-list: the list), so it never suggests a word that would chat. Once
     * the first word dispatches, later words complete the way {@code /f} does.
     */
    private List<String> chatAliasCompletions(CommandSender sender, String[] rawArgs, String[] args) {
        if (args.length >= 2) {
            String rest = args[1].isEmpty() ? null : args[1];
            if (!dispatchesChatAlias(args[0].toLowerCase(Locale.ROOT), rest)) {
                return new ArrayList<>();
            }
            return tabComplete(sender, "f", rawArgs);
        }
        String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        Set<String> names = new TreeSet<>();
        names.add("help");
        names.addAll(COMMANDS.keySet());
        for (FeatureCommand feature : features) {
            names.add(feature.name.toLowerCase(Locale.ROOT));
        }
        List<String> offered = new ArrayList<>();
        for (String word : names) {
            if (!word.startsWith(prefix) || !dispatchesChatAlias(word, null)) {
                continue;
            }
            Subcommand command = COMMANDS.get(word);
            boolean visible = command == null ? sender instanceof Player : command.isVisible(sender);
            if (visible) {
                offered.add(word);
            }
        }
        return offered;
    }

    /** Whether a subcommand takes arguments. Features parse their own arguments, so they count as taking them. */
    private static boolean takesArguments(String name) {
        Subcommand command = COMMANDS.get(name);
        return command == null || !command.arguments.isEmpty();
    }

    /** True when the command was typed as the {@code /radar} alias (case-insensitive). */
    static boolean isRadarAlias(String label) {
        return "radar".equalsIgnoreCase(label);
    }

    /** {@code /radar} is {@code /f radar}: same permission, same enabled check, same toggle. */
    private void onRadarAlias(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(text(sender, "factions.no-console"));
            return;
        }
        Player player = (Player) sender;
        for (FeatureCommand feature : features) {
            if (feature.name.equalsIgnoreCase("radar")) {
                if (feature.enabled()) {
                    feature.execute(player, new String[0]);
                } else {
                    feature.disabled(player);
                }
                return;
            }
        }
    }

    @Override
    public void onCommand(CommandSender sender, ModernArguments args) {
        if (isRadarAlias(args.getLabel())) {
            onRadarAlias(sender);
            return;
        }
        String name = args.hasArg(0) ? args.getText(0).toLowerCase(Locale.ROOT) : "help";
        String rest = args.hasArg(1) ? args.getText(1) : null;
        boolean chat = routesToChat(args.getLabel(), args.hasArg(0), dispatchesChatAlias(name, rest));
        if (!chat && "help".equals(name)) {
            FactionsHelpCommand.onCommand(sender, args.getNumber(1));
            return;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage(text(sender, "factions.no-console"));
            return;
        }
        Player player = (Player) sender;
        if (chat) {
            // "/c hello world" is clan chat: the whole line is sent as if typed, so chat.yml routing applies.
            // "/c chat create" is the escape: only the words after "chat" are sent, so "create" is said in chat.
            MineClans plugin = MineClans.getInstance();
            if (plugin != null && !plugin.getConfigService().isEnabled("chat")) {
                sender.sendMessage(text(sender, "features.disabled"));
                return;
            }
            String[] said = ChatAliasRules.isChatEscape(name, rest) ? args.getArgs(1) : args.getArgs();
            player.chat(String.join(" ", said));
            return;
        }
        for (FeatureCommand feature : features) {
            if (feature.name.equalsIgnoreCase(name)) {
                if (feature.enabled()) {
                    feature.execute(player, args.getArgs(1));
                } else {
                    if (!COMMANDS.containsKey(name)) {
                        feature.disabled(player);
                        return;
                    }
                }
                if (feature.enabled()) {
                    return;
                }
                break;
            }
        }
        Subcommand command = COMMANDS.get(name);
        if (command == null) {
            FactionsHelpCommand.onCommand(sender, 1);
        } else if (command.permission != null && !sender.hasPermission(command.permission)) {
            // Generic notice: features.no-permission says "clan moderator", which is wrong for staff-only nodes.
            sender.sendMessage(text(sender, "factions.no-permission"));
        } else if (!command.isEnabled()) {
            sender.sendMessage(text(sender, "features.disabled"));
        } else {
            MineClans.runForEntity(player, () -> command.run.accept(player, args));
        }
    }

    private static final class Subcommand {
        private final String name;
        private final String arguments;
        private final BiConsumer<CommandSender, ModernArguments> run;
        private final String permission;
        private final String feature;

        private Subcommand(String name, String arguments, BiConsumer<CommandSender, ModernArguments> run,
                String permission, String feature) {
            this.name = name;
            this.arguments = arguments;
            this.run = run;
            this.permission = permission;
            this.feature = feature;
        }

        private boolean isEnabled() {
            MineClans plugin = MineClans.getInstance();
            if ("upgrades".equals(feature)) {
                return plugin != null && plugin.getUpgradesService() != null && plugin.getUpgradesService().isEnabled();
            }
            return feature == null || plugin == null || plugin.getConfigService().isEnabled(feature);
        }

        private boolean isVisible(CommandSender sender) {
            return (name.equals("help") || sender instanceof Player)
                    && (permission == null || sender.hasPermission(permission)) && isEnabled();
        }
    }
}
