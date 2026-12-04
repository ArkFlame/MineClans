package com.arkflame.mineclans;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import com.arkflame.mineclans.utils.LifecycleSequence;
import com.arkflame.mineclans.utils.PermissionNodes;
import com.arkflame.mineclans.utils.ShutdownSequence;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.buff.BuffManager;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.commands.CommandLabelRegistry;
import com.arkflame.mineclans.commands.CommandLabelRules;
import com.arkflame.mineclans.commands.FactionsCommand;
import com.arkflame.mineclans.utils.BrandPlaceholders;
import com.arkflame.mineclans.events.ClanEventManager;
import com.arkflame.mineclans.events.ClanEventScheduler;
import com.arkflame.mineclans.effects.BorderService;
import com.arkflame.mineclans.effects.GlowService;
import com.arkflame.mineclans.hooks.BlueMapIntegration;
import com.arkflame.mineclans.hooks.DynmapIntegration;
import com.arkflame.mineclans.hooks.FactionsPlaceholder;
import com.arkflame.mineclans.hooks.MineClansPlaceholder;
import com.arkflame.mineclans.hooks.ProtocolLibHook;
import com.arkflame.mineclans.hooks.WorldGuardReflectionUtil;
import com.arkflame.mineclans.chat.ChatSettings;
import com.arkflame.mineclans.listeners.ChatListener;
import com.arkflame.mineclans.listeners.ChunkProtectionListener;
import com.arkflame.mineclans.listeners.ClanEventListener;
import com.arkflame.mineclans.listeners.FactionBenefitsListener;
import com.arkflame.mineclans.listeners.FactionFriendlyFireListener;
import com.arkflame.mineclans.listeners.FactionsClaimsMenuListener;
import com.arkflame.mineclans.listeners.InventoryClickListener;
import com.arkflame.mineclans.listeners.PlayerJoinListener;
import com.arkflame.mineclans.listeners.PlayerKillListener;
import com.arkflame.mineclans.listeners.PlayerMoveListener;
import com.arkflame.mineclans.listeners.PlayerQuitListener;
import com.arkflame.mineclans.listeners.PlayerTeleportListener;
import com.arkflame.mineclans.listeners.LecternProtectionListener;
import com.arkflame.mineclans.listeners.ProjectileProtectionListener;
import com.arkflame.mineclans.listeners.StructureGrowthListener;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.managers.FactionBenefitsManager;
import com.arkflame.mineclans.services.FactionLifecycleService;
import com.arkflame.mineclans.services.ConfigService;
import com.arkflame.mineclans.services.MessageTokenHints;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.services.LanguageService;
import com.arkflame.mineclans.services.WarService;
import com.arkflame.mineclans.services.RelationsService;
import com.arkflame.mineclans.services.RolesService;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.managers.LeaderboardManager;
import com.arkflame.mineclans.managers.ScoreManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.menus.listeners.MenuListener;
import com.arkflame.mineclans.providers.DatabaseException;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.services.UpgradesService;
import com.arkflame.mineclans.menus.FactionChestPage;
import com.arkflame.mineclans.menus.UpgradesMenu;
import com.arkflame.mineclans.utils.InventoryUtil;
import com.arkflame.mineclans.providers.redis.RedisProvider;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.scheduler.SchedulerProvider;
import com.arkflame.mineclans.scheduler.SchedulerProviderFactory;
import com.arkflame.mineclans.scheduler.TaskRegistry;
import com.arkflame.mineclans.holograms.HologramService;
import com.arkflame.mineclans.utils.SoundUtil;
import com.arkflame.mineclans.services.ClanLevelService;
import com.arkflame.mineclans.services.PerkService;
import com.arkflame.mineclans.services.QuestService;
import com.arkflame.mineclans.services.WebhookService;
import com.arkflame.mineclans.listeners.QuestListener;
import com.arkflame.mineclans.listeners.WebhookListener;
import com.arkflame.mineclans.tasks.BankInterestTask;
import com.arkflame.mineclans.tasks.FactionBenefitsTask;
import com.arkflame.mineclans.tasks.TeleportScheduler;
import com.arkflame.mineclans.utils.BungeeUtil;

import net.milkbowl.vault.economy.Economy;

public class MineClans extends JavaPlugin {
    private static MineClans instance;
    private ConfigService configService;
    private Runnable unregisterPlaceholders;
    private double[] powerMultipliers;
    private String[] powerMultiplierPermissions;
    private static volatile boolean fullyEnabled = false;
    /** Optional startup stages that threw; reported by the self-check stage. */
    private final List<String> startupStageFailures = new ArrayList<>();
    private volatile boolean disabling = false;
    private static String serverId;

    public static final String DEFAULT_SQL_TABLE_PREFIX = "mineclans";
    private static volatile SqlTableNames sqlTableNames = SqlTableNames.fromPrefix(DEFAULT_SQL_TABLE_PREFIX);

    public static final class SqlTableNames {
        private final String factions;
        private final String players;
        private final String invited;
        private final String members;
        private final String ranks;
        private final String relations;
        private final String relationRequests;
        private final String score;
        private final String chunks;
        private final String chests;
        private final String schemaMigrations;
        private final String playerJoins;
        private final String markerPreferences;
        private final String questProgress;
        private final String perks;
        private final String progress;
        private final String bankLog;
        private final String upgradeRefunds;
        private final String warKills;
        private final String playtime;
        private final String claimTrust;
        private final String wars;
        private final String warHistory;
        private final String clanAchievements;
        private final String playerLoginStreak;
        private final String clanTaskStats;
        private final String clanTaskLog;
        private final String prefix;

        private SqlTableNames(String prefix) {
            this.prefix = prefix;
            this.factions = prefix + "_factions";
            this.players = prefix + "_players";
            this.invited = prefix + "_invited";
            this.members = prefix + "_members";
            this.ranks = prefix + "_ranks";
            this.relations = prefix + "_relations";
            this.relationRequests = prefix + "_relation_requests";
            this.score = prefix + "_score";
            this.chunks = prefix + "_chunks";
            this.chests = prefix + "_chests";
            this.schemaMigrations = prefix + "_schema_migrations";
            this.playerJoins = prefix + "_player_joins";
            this.markerPreferences = prefix + "_marker_preferences";
            this.questProgress = prefix + "_quest_progress";
            this.perks = prefix + "_perks";
            this.progress = prefix + "_progress";
            this.bankLog = prefix + "_bank_log";
            this.upgradeRefunds = prefix + "_upgrade_refunds";
            this.warKills = prefix + "_war_kills";
            this.playtime = prefix + "_playtime";
            this.claimTrust = prefix + "_claim_trust";
            this.wars = prefix + "_wars";
            this.warHistory = prefix + "_war_history";
            this.clanAchievements = prefix + "_clan_achievements";
            this.playerLoginStreak = prefix + "_player_login_streak";
            this.clanTaskStats = prefix + "_clan_task_stats";
            this.clanTaskLog = prefix + "_clan_task_log";
        }

        public static SqlTableNames fromPrefix(String prefix) {
            if (prefix == null || !prefix.matches("[A-Za-z][A-Za-z0-9_]{0,31}")) {
                throw new IllegalArgumentException("Invalid table prefix: " + prefix);
            }
            return new SqlTableNames(prefix);
        }

        public String getFactions() { return factions; }
        public String getPlayers() { return players; }
        public String getInvited() { return invited; }
        public String getMembers() { return members; }
        public String getRanks() { return ranks; }
        public String getRelations() { return relations; }
        public String getRelationRequests() { return relationRequests; }
        public String getScore() { return score; }
        public String getChunks() { return chunks; }
        public String getChests() { return chests; }
        public String getSchemaMigrations() { return schemaMigrations; }
        public String getPlayerJoins() { return playerJoins; }
        public String getMarkerPreferences() { return markerPreferences; }
        public String getQuestProgress() { return questProgress; }
        public String getPerks() { return perks; }
        public String getProgress() { return progress; }
        public String getBankLog() { return bankLog; }
        public String getUpgradeRefunds() { return upgradeRefunds; }
        public String getWarKills() { return warKills; }
        public String getPlaytime() { return playtime; }
        public String getClaimTrust() { return claimTrust; }
        public String getWars() { return wars; }
        public String getWarHistory() { return warHistory; }
        public String getClanAchievements() { return clanAchievements; }
        public String getPlayerLoginStreak() { return playerLoginStreak; }

        public String getClanTaskStats() { return clanTaskStats; }

        public String getClanTaskLog() { return clanTaskLog; }

        /** The configured table prefix. Index names carry it, because SQLite index names are global per file. */
        public String getPrefix() { return prefix; }
    }

    public static SqlTableNames getSqlTableNames() {
        return sqlTableNames;
    }

    static void configureSqlTableNames(String prefix) {
        sqlTableNames = SqlTableNames.fromPrefix(prefix);
    }

    public static void setInstance(MineClans instance) {
        MineClans.instance = instance;
    }

    public static MineClans getInstance() {
        return MineClans.instance;
    }

    public static String getServerId() {
        return MineClans.serverId;
    }

    public static SchedulerProvider scheduler() {
        MineClans plugin = instance;
        return plugin == null ? null : plugin.schedulerProvider;
    }

    public SchedulerProvider getSchedulerProvider() {
        return schedulerProvider;
    }

    public static void runAsync(Runnable runnable) {
        SchedulerProvider provider = scheduler();
        if (provider != null) {
            provider.runTaskAsync(runnable);
        }
    }

    public static void runAsync(Runnable runnable, long delay) {
        SchedulerProvider provider = scheduler();
        if (provider != null) {
            provider.runTaskLaterAsync(runnable, delay);
        }
    }

    /** Clan war results: kill limit, duration timer and the mutual end. Null before enable. */
    public com.arkflame.mineclans.services.WarService getWarService() {
        return warService;
    }

    /**
     * Deletes bank history older than banklog.keep-days, on the database executor. Runs once at start and
     * then on a six-hour timer, so a server that stays up for weeks still honours the retention setting.
     */
    private void schedulePruneBankLog() {
        Runnable prune = () -> {
            int keepDays = configService.getInt("banklog", "keep-days", 30);
            if (keepDays <= 0) {
                return;
            }
            long cutoff = System.currentTimeMillis() - keepDays * 86_400_000L;
            databaseExecutor.run(() -> databaseProvider.getBankLogDAO().prune(cutoff)).exceptionally(error -> {
                getLogger().log(java.util.logging.Level.WARNING, "MineClans could not prune bank log", error);
                return null;
            });
        };
        prune.run();
        SchedulerProvider provider = scheduler();
        if (provider != null) {
            tasks.start(BANK_LOG_PRUNE_TASK, () -> provider.runTaskTimerAsync(prune, BANK_LOG_PRUNE_TICKS, BANK_LOG_PRUNE_TICKS));
        }
    }

    /** Removes expired rejoin cooldown rows every ten minutes, off the server thread and off the join path. */
    /** Radar refresh timer. Each pass hops to each player's region; the interval is re-read on reload. */
    private void scheduleRadar() {
        SchedulerProvider provider = scheduler();
        if (provider == null) {
            return;
        }
        long interval = Math.max(1, getConfigService().getInt("radar", "update-interval-ticks", 10));
        tasks.start(RADAR_TASK, () -> provider.runTaskTimerAsync(
                () -> com.arkflame.mineclans.radar.RadarService.getInstance().tick(this), interval, interval));
    }

    private void schedulePruneRejoinCooldowns() {
        SchedulerProvider provider = scheduler();
        if (provider == null) {
            return;
        }
        tasks.start(REJOIN_PRUNE_TASK, () -> provider.runTaskTimerAsync(() -> {
            if (!com.arkflame.mineclans.features.RejoinCooldownFeature.enabled()) {
                return;
            }
            databaseExecutor.run(() -> com.arkflame.mineclans.features.RejoinCooldownFeature
                    .pruneExpired(System.currentTimeMillis())).exceptionally(error -> {
                        getLogger().log(java.util.logging.Level.WARNING, "MineClans could not prune rejoin cooldowns",
                                error);
                        return null;
                    });
        }, REJOIN_PRUNE_TICKS, REJOIN_PRUNE_TICKS));
    }

    public static void runSync(Runnable runnable) {
        SchedulerProvider provider = scheduler();
        if (provider != null) {
            provider.runTask(runnable);
        }
    }

    /**
     * Runs a task inline when the current thread already owns the entity's
     * region, otherwise dispatches it to the owning region.
     */
    public static void runForEntity(Entity entity, Runnable task) {
        if (task == null) {
            return;
        }
        if (entity == null) {
            runSync(task);
            return;
        }
        SchedulerProvider provider = scheduler();
        if (provider == null) {
            return;
        }
        if (provider.isFolia() ? provider.isOwnedByCurrentRegion(entity) : provider.isPrimaryThread()) {
            task.run();
        } else {
            provider.runTaskForEntity(entity, task);
        }
    }

    public static void runForEntityLater(Entity entity, Runnable task, long delay) {
        if (task == null) {
            return;
        }
        if (entity == null) {
            runSync(task);
            return;
        }
        SchedulerProvider provider = scheduler();
        if (provider != null) {
            provider.runTaskForEntity(entity, task, null, delay);
        }
    }

    public static void runForLocation(Location location, Runnable task) {
        if (task == null) {
            return;
        }
        if (location == null) {
            runSync(task);
            return;
        }
        SchedulerProvider provider = scheduler();
        if (provider != null) {
            provider.runTaskForLocation(location, task);
        }
    }

    public static CompletableFuture<Boolean> teleport(Entity entity, Location location) {
        SchedulerProvider provider = scheduler();
        if (provider == null || entity == null || location == null) {
            return CompletableFuture.completedFuture(false);
        }
        return provider.teleportAsync(entity, location);
    }

    /**
     * Runs database work on the dedicated database executor, then delivers the
     * result back on the entity's owning thread (region on Folia).
     */
    public static <T> void runDatabaseThenForEntity(Entity entity, Callable<T> work, Consumer<T> callback) {
        MineClans plugin = instance;
        if (plugin == null || plugin.databaseExecutor == null) {
            return;
        }
        plugin.databaseExecutor.supply(work).whenComplete((value, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Database task failed", error);
                return;
            }
            if (entity instanceof Player && !((Player) entity).isOnline()) {
                return;
            }
            runForEntity(entity, () -> callback.accept(value));
        });
    }

    public static boolean isFolia() {
        SchedulerProvider provider = scheduler();
        return provider != null && provider.isFolia();
    }

    private static volatile java.util.function.BooleanSupplier serverTickThreadOverride;

    public static void setServerTickThreadOverrideForTest(java.util.function.BooleanSupplier override) {
        serverTickThreadOverride = override;
    }

    public static boolean isServerTickThread() {
        java.util.function.BooleanSupplier override = serverTickThreadOverride;
        if (override != null) {
            return override.getAsBoolean();
        }
        MineClans plugin = instance;
        return plugin != null && fullyEnabled && isPrimaryThread();
    }
    public static boolean isPrimaryThread() {
        MineClans plugin = instance;
        if (plugin == null) {
            return Thread.currentThread().getName().equals("main");
        }
        SchedulerProvider provider = plugin.schedulerProvider;
        if (provider != null) {
            return provider.isPrimaryThread();
        }
        return plugin.getServer().isPrimaryThread();
    }

    private ConfigWrapper config;
    private ConfigWrapper messages;
    /** Keeps the one-per-token messages.yml hints for this server run. */
    private final MessageTokenHints messageTokenHints = new MessageTokenHints();
    private LanguageService languages;

    private DatabaseExecutor databaseExecutor;
    private UpgradesService upgradesService;

    public UpgradesService getUpgradesService() {
        return upgradesService;
    }

    private ClanLevelService clanLevelService;
    private QuestService questService;
    private com.arkflame.mineclans.services.TaskService taskService;
    private PerkService perkService;
    private WebhookService webhookService;
    /** Named, cancellable plugin tasks; see {@link TaskRegistry}. Start is idempotent, stop is a no-op when absent. */
    private final TaskRegistry tasks = new TaskRegistry();
    private static final String BANK_LOG_PRUNE_TASK = "bank-log-prune";
    private static final String REJOIN_PRUNE_TASK = "rejoin-prune";
    private static final String RADAR_TASK = "radar";
    static final String PERK_TASK = "perks";
    static final String CLAN_EVENT_TASK = "clan-events";
    static final String INACTIVE_TASK = "inactive";
    static final String BUFF_EXPIRE_TASK = "buffs";
    static final String PARTICLE_TASK = "particles";
    static final String POWER_TASK = "power";
    private QuestListener questListener;
    private WebhookListener webhookListener;

    public ClanLevelService getClanLevelService() {
        return clanLevelService;
    }

    private final com.arkflame.mineclans.services.DisbandTombstones disbandTombstones =
            new com.arkflame.mineclans.services.DisbandTombstones();

    /** Clans being disbanded; asynchronous writers check it before they write. */
    public com.arkflame.mineclans.services.DisbandTombstones getDisbandTombstones() {
        return disbandTombstones;
    }

    public QuestService getQuestService() {
        return questService;
    }

    /** Unified clan task counter (quests and events). Null until the plugin enables. */
    public com.arkflame.mineclans.services.TaskService getTaskService() {
        return taskService;
    }

    public PerkService getPerkService() {
        return perkService;
    }

    public WebhookService getWebhookService() {
        return webhookService;
    }
    private DatabaseProvider databaseProvider = null;

    private FactionManager factionManager;
    private FactionPlayerManager factionPlayerManager;

    private MineClansAPI api;

    private FactionsCommand factionsCommand;
    private com.arkflame.mineclans.features.ClaimFlagsFeature claimFlags;

    public com.arkflame.mineclans.features.ClaimFlagsFeature getClaimFlags() {
        return claimFlags;
    }

    private com.arkflame.mineclans.features.ClaimAlertFeature claimAlerts;
    private com.arkflame.mineclans.features.ClaimTrustFeature claimTrust;

    /** Per-player claim trust from {@code /f trust}; the listener reads its in-memory cache. */
    private com.arkflame.mineclans.features.AchievementRewardService achievementRewards;

    /** Shared by /f achievements, the title placeholder and the join check, so every reader sees one title cache. */
    private com.arkflame.mineclans.features.LoginStreakService loginStreak;

    public synchronized com.arkflame.mineclans.features.LoginStreakService getLoginStreak() {
        if (loginStreak == null) {
            loginStreak = new com.arkflame.mineclans.features.LoginStreakService(this);
        }
        return loginStreak;
    }

    public synchronized com.arkflame.mineclans.features.AchievementRewardService getAchievementRewards() {
        if (achievementRewards == null) {
            achievementRewards = new com.arkflame.mineclans.features.AchievementRewardService(this);
        }
        return achievementRewards;
    }

    public com.arkflame.mineclans.features.ClaimTrustFeature getClaimTrust() {
        return claimTrust;
    }

    public com.arkflame.mineclans.features.ClaimAlertFeature getClaimAlerts() {
        return claimAlerts;
    }

    private RelationsService relationsService;
    private RolesService rolesService;
    private com.arkflame.mineclans.services.TagService tagService;
    private com.arkflame.mineclans.services.CreationFeeService creationFeeService;
    private com.arkflame.mineclans.services.WelcomeService welcomeService;
    private final com.arkflame.mineclans.chat.ClanChatHistory clanChatHistory =
            new com.arkflame.mineclans.chat.ClanChatHistory();
    private com.arkflame.mineclans.tasks.PlaytimeTracker playtimeTracker;
    private com.arkflame.mineclans.features.AutoClaimFeature autoClaim;
    private com.arkflame.mineclans.features.ExtrasFeature extras;

    public RelationsService getRelationsService() {
        return relationsService;
    }

    public RolesService getRolesService() {
        return rolesService;
    }

    public com.arkflame.mineclans.services.CreationFeeService getCreationFeeService() {
        return creationFeeService;
    }

    public com.arkflame.mineclans.services.WelcomeService getWelcomeService() {
        return welcomeService;
    }

    /** In-memory clan chat history (chat-history.yml). Lives as long as the plugin is loaded. */
    public com.arkflame.mineclans.chat.ClanChatHistory getClanChatHistory() {
        return clanChatHistory;
    }

    public com.arkflame.mineclans.services.TagService getTagService() {
        return tagService;
    }

    public com.arkflame.mineclans.tasks.PlaytimeTracker getPlaytimeTracker() {
        return playtimeTracker;
    }

    public com.arkflame.mineclans.features.AutoClaimFeature getAutoClaim() {
        return autoClaim;
    }

    private Economy economy;

    private ClanEventManager clanEventManager;
    private ClanEventScheduler clanEventScheduler;

    private LeaderboardManager leaderboardManager;

    private ScoreManager scoreManager;

    private BuffManager buffManager;

    private RedisProvider redisProvider = null;

    private BungeeUtil bungeeUtil;

    private TeleportScheduler teleportScheduler;

    private ClaimedChunks claimedChunks;
    private FactionsClaimsMenuListener claimsMenuListener;

    private DynmapIntegration dynmapIntegration;
    private BlueMapIntegration blueMapIntegration;
    private WorldGuardReflectionUtil worldGuardReflectionUil;

    private FactionBenefitsManager benefitsManager;
    private FactionBenefitsTask benefitsTask;
    private BankInterestTask bankInterestTask;
    private com.arkflame.mineclans.services.WarService warService;

    private FactionLifecycleService factionLifecycleService;

    private ProtocolLibHook protocolLibHook;

    private SchedulerProvider schedulerProvider;
    private HologramService holograms;
    private SoundUtil sounds;
    private static final long BANK_LOG_PRUNE_TICKS = 6L * 60L * 60L * 20L;
    private static final long REJOIN_PRUNE_TICKS = 10L * 60L * 20L;
    private ChatListener chatListener;
    private volatile ChatSettings chatSettings = ChatSettings.defaults();
    private ClanEventListener clanEventListener;
    private boolean claimFlagsListenerRegistered;
    private boolean upgradesListenerRegistered;
    private ChunkProtectionListener chunkProtectionListener;
    private boolean claimsListenerRegistered;
    private BorderService borders;
    private GlowService glow;

    public HologramService getHolograms() {
        return holograms;
    }

    public BorderService getBorders() {
        return borders;
    }

    public GlowService getGlow() {
        return glow;
    }

    public SoundUtil getSounds() {
        return sounds;
    }

    public ConfigWrapper getCfg() {
        return config;
    }

    @Override
    public FileConfiguration getConfig() {
        return configService == null ? super.getConfig() : configService.compatibilityView();
    }

    public ConfigWrapper getMessages() {
        return getMessages(null);
    }

    public ConfigWrapper getMessages(CommandSender recipient) {
        return languages == null ? messages : languages.messages(recipient);
    }

    public LanguageService getLanguages() {
        return languages;
    }

    public DatabaseProvider getDatabaseProvider() {
        return databaseProvider;
    }

    @Deprecated
    public DatabaseProvider getMySQLProvider() {
        return databaseProvider;
    }

    public FactionManager getFactionManager() {
        return factionManager;
    }

    public FactionPlayerManager getFactionPlayerManager() {
        return factionPlayerManager;
    }

    public MineClansAPI getAPI() {
        return api;
    }

    public DatabaseExecutor getDatabaseExecutor() {
        return databaseExecutor;
    }

    /** True from the first line of onDisable. Chest saves written after this point run inline. */
    public boolean isDisabling() {
        return disabling;
    }

    private boolean setupEconomy() {
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }

        economy = rsp.getProvider();
        return economy != null;
    }

    public boolean isVaultHooked() {
        return economy != null;
    }

    public Economy getVaultEconomy() {
        return economy;
    }

    public ClanEventManager getClanEventManager() {
        return clanEventManager;
    }

    public ClanEventScheduler getClanEventScheduler() {
        return clanEventScheduler;
    }

    public LeaderboardManager getLeaderboardManager() {
        return leaderboardManager;
    }

    public ScoreManager getScoreManager() {
        return scoreManager;
    }

    public BuffManager getBuffManager() {
        return buffManager;
    }

    public RedisProvider getRedisProvider() {
        return redisProvider;
    }

    public BungeeUtil getBungeeUtil() {
        return bungeeUtil;
    }

    public TeleportScheduler getTeleportScheduler() {
        return teleportScheduler;
    }

    public ClaimedChunks getClaimedChunks() {
        return claimedChunks;
    }

    public DynmapIntegration getDynmapIntegration() {
        return dynmapIntegration;
    }

    /** Null until the hooks stage runs; stays inert unless {@code bluemap.yml} enables it. */
    public BlueMapIntegration getBlueMapIntegration() {
        return blueMapIntegration;
    }

    public WorldGuardReflectionUtil getWorldGuardIntegration() {
        return worldGuardReflectionUil;
    }
    public FactionsClaimsMenuListener getClaimsMenuListener() {
        return claimsMenuListener;
    }

    public ProtocolLibHook getProtocolLibHook() {
        return protocolLibHook;
    }

    /**
     * Startup runs as ordered, named stages (see docs/ARCHITECTURE.md, "Startup order"). A required stage that
     * throws aborts enable and disables the plugin, which runs onDisable and the shutdown stages that apply to
     * whatever was started. An optional stage that throws is logged and startup continues without it.
     */
    @Override
    public void onEnable() {
        LifecycleSequence.Outcome outcome = new LifecycleSequence()
                .required("config", this::enableConfigStage)
                .optional("services-core", this::enableCoreServicesStage)
                .required("database", this::enableDatabaseStage)
                .optional("hooks", this::enableHooksStage)
                .optional("services", this::enableServicesStage)
                .optional("tasks", this::enableTasksStage)
                .optional("listeners", this::enableListenersStage)
                .optional("commands", this::enableCommandsStage)
                .optional("hooks-placeholders", this::enablePlaceholderHook)
                .optional("feature-sync", this::syncFeatureRuntime)
                .optional("hooks-economy", this::enableEconomyHook)
                .optional("self-check", this::enableSelfCheckStage)
                .run(this::onStartupStageFailed);
        if (outcome.aborted()) {
            // Re-enters onDisable, which stops whatever the earlier stages started.
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    /** Loads configuration and messages. Required: nothing else can start without it. */
    private void enableConfigStage() {
        this.schedulerProvider = new SchedulerProviderFactory(this, getServer()).create();
        setInstance(this);
        ChatColors.configureServerVersion();

        try {
            configService = new ConfigService(this);
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException("Could not load or migrate MineClans configuration", e);
        }
        configService.logStartupSummary();
        applyBranding();
        config = new ConfigWrapper(this, getConfig());
        cacheHotConfig();
        messages = new ConfigWrapper(this, "messages.yml").saveDefault().load();
        try (java.io.InputStream defaults = getResource("messages.yml")) {
            if (defaults != null) {
                ((YamlConfiguration) messages.getConfig()).setDefaults(YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(defaults, java.nio.charset.StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "Could not close bundled messages", e);
        }
        logMessageTokenHints();
    }

    /** Logs once per token when this server's own messages.yml lacks a token that newer builds expect. */
    private void logMessageTokenHints() {
        if (messages == null) {
            return;
        }
        org.bukkit.configuration.ConfigurationSection current = messages.getConfig();
        for (String hint : messageTokenHints.newHints(path -> current.isSet(path) ? current.getString(path) : null)) {
            getLogger().warning(hint);
        }
    }

    /** Cosmetic and display services that do not need the database. */
    private void enableCoreServicesStage() {
        holograms = new HologramService(this, schedulerProvider);
        sounds = new SoundUtil(this);
        borders = new BorderService(this);
        glow = new GlowService(this);
        borders.start();
        glow.start();
        languages = new LanguageService(this, messages);
    }

    /**
     * Table names, executor and the database connection with its migrations. Required: without it the plugin
     * has no storage.
     */
    private void enableDatabaseStage() {
        Logger logger = getLogger();
        serverId = config.getString("serverId");

        String tablePrefix = config.getString("database.table-prefix",
                config.getString("mysql.table-prefix", DEFAULT_SQL_TABLE_PREFIX));
        configureSqlTableNames(tablePrefix);
        logger.info("Using table prefix: " + tablePrefix);

        databaseExecutor = new DatabaseExecutor();

        DatabaseSettings settings = null;
        try {
            settings = DatabaseSettings.fromConfig(config, getDataFolder());
            databaseProvider = new DatabaseProvider(settings, databaseExecutor, logger);
            logger.info("Storage: " + settings.getDescription());
        } catch (DatabaseException e) {
            logger.severe("=============== DATABASE CONNECTION ERROR ================");
            logger.severe("MineClans could not connect to its "
                    + (settings != null ? settings.getType() : "database") + " database.");
            logger.severe(e.getMessage());
            if (settings != null) {
                logger.severe("Storage: " + settings.getDescription());
            }
            logger.severe("Check database.yml.");
            logger.severe("=============== DATABASE CONNECTION ERROR ================");
            throw new StartupAbort("database connection failed");
        }

        if (databaseProvider == null || !databaseProvider.isConnected()) {
            throw new StartupAbort("database is not connected");
        }
    }

    /**
     * Soft-dependency integrations that are created without touching their plugin classes. Each one checks its
     * own plugin state before it uses any hook class.
     */
    private void enableHooksStage() {
        protocolLibHook = new ProtocolLibHook(this);
        dynmapIntegration = new DynmapIntegration(this);
        blueMapIntegration = new BlueMapIntegration(this);
        worldGuardReflectionUil = new WorldGuardReflectionUtil();
    }

    /** Domain services and their stores, built on the database executor. */
    private void enableServicesStage() {
        factionManager = new FactionManager(databaseExecutor);
        factionPlayerManager = new FactionPlayerManager(databaseExecutor);
        claimFlags = new com.arkflame.mineclans.features.ClaimFlagsFeature(this);
        claimAlerts = new com.arkflame.mineclans.features.ClaimAlertFeature(this);
        claimTrust = new com.arkflame.mineclans.features.ClaimTrustFeature(this);
        relationsService = new RelationsService(this);
        rolesService = new RolesService(this);
        autoClaim = new com.arkflame.mineclans.features.AutoClaimFeature(this);
        extras = new com.arkflame.mineclans.features.ExtrasFeature(this);
        if (rolesService.enabled()) {
            rolesService.load();
        }
        tagService = new com.arkflame.mineclans.services.TagService(this);
        tagService.load();
        creationFeeService = new com.arkflame.mineclans.services.CreationFeeService(this);
        welcomeService = new com.arkflame.mineclans.services.WelcomeService(this);
        welcomeService.load();
        playtimeTracker = new com.arkflame.mineclans.tasks.PlaytimeTracker(this);
        redisProvider = new RedisProvider(factionManager, factionPlayerManager, config, getLogger());

        api = new MineClansAPI(factionManager, factionPlayerManager, databaseProvider, redisProvider);
        upgradesService = new UpgradesService(this);
        clanLevelService = new ClanLevelService(this);
        questService = new QuestService(this);
        taskService = new com.arkflame.mineclans.services.TaskService(this);
        perkService = new PerkService(this);
        // Bank history older than banklog.keep-days is pruned at start and then every six hours; 0 keeps everything.
        schedulePruneBankLog();
        schedulePruneRejoinCooldowns();
        scheduleRadar();
        webhookService = new WebhookService(this);

        clanEventManager = new ClanEventManager(this);
        clanEventScheduler = new ClanEventScheduler(config.getInt("events.interval"),
                config.getInt("events.time-limit"));
        leaderboardManager = new LeaderboardManager(databaseExecutor, databaseProvider.getScoreDAO());
        scoreManager = new ScoreManager(databaseProvider.getScoreDAO(), leaderboardManager);
        boolean buffsEnabled = configService.isEnabled("buffs");
        buffManager = new BuffManager(buffsEnabled ? config : new ConfigWrapper(this, new YamlConfiguration()));
        bungeeUtil = new BungeeUtil(this);
        teleportScheduler = new TeleportScheduler();
        // The load is deferred so the initial SELECT never runs on the main thread.
        claimedChunks = new ClaimedChunks(databaseProvider.getClaimedChunksDAO(), false);
        if (holograms != null) {
            claimedChunks.addReleaseListener(holograms);
        }
        factionLifecycleService = new FactionLifecycleService(databaseExecutor, databaseProvider, factionManager,
                factionPlayerManager, redisProvider, claimedChunks, leaderboardManager);
    }

    /** Recurring and startup tasks. The claim load runs off the main thread. */
    private void enableTasksStage() {
        // Load every claim, then warm the faction cache for each claim owner so
        // tick-thread claim lookups stay in memory, then refresh dynmap markers.
        databaseExecutor.run(() -> {
            claimedChunks.loadAllClaimedChunks();
            for (UUID id : claimedChunks.getClaimedFactionIds()) {
                factionManager.getFaction(id);
            }
        }).whenComplete((ignored, error) -> runSync(() -> claimedChunks.refreshDynmap()));
        if (blueMapIntegration != null) {
            blueMapIntegration.start();
        }

        benefitsManager = new FactionBenefitsManager();
        benefitsTask = new FactionBenefitsTask();
        benefitsTask.register();

        bankInterestTask = new BankInterestTask(this);
        bankInterestTask.register();

        warService = new WarService(this);
        warService.register();
    }

    /**
     * Tree and mushroom growth guard. StructureGrowEvent exists only on 1.13+; the probe runs first so 1.8 to 1.12
     * never resolve the event type. The listener itself reads protection.yml {@code structure-growth} per event.
     */
    private void enableStructureGrowthGuard(PluginManager pluginManager) {
        try {
            Class.forName("org.bukkit.event.world.StructureGrowEvent", false, getClass().getClassLoader());
        } catch (ClassNotFoundException | LinkageError notModern) {
            return;
        }
        pluginManager.registerEvents(new StructureGrowthListener(this::claimOwnerOf, this::structureGrowthEnabled),
                this);
    }

    private boolean structureGrowthEnabled() {
        return configService != null && configService.isEnabled("protection")
                && configService.getBoolean("protection", "structure-growth", true);
    }

    /**
     * Projectiles switching buttons, plates, targets and bells in foreign claims. ProjectileHitEvent exists on every
     * supported version, but getHitBlock is 1.11+, so the method is probed before the listener is created.
     */
    private void enableProjectileProtectionGuard(PluginManager pluginManager) {
        try {
            org.bukkit.event.entity.ProjectileHitEvent.class.getMethod("getHitBlock");
        } catch (NoSuchMethodException | LinkageError notModern) {
            return;
        }
        pluginManager.registerEvents(new ProjectileProtectionListener(this::projectileProtectionEnabled,
                chunkProtectionListener::mayInteractWithBlock, chunkProtectionListener::dispenserMayFireAt,
                block -> {
                    SchedulerProvider provider = getSchedulerProvider();
                    return provider == null || provider.isOwnedByCurrentRegion(block.getLocation());
                }), this);
    }

    private boolean projectileProtectionEnabled() {
        return configService != null && configService.isEnabled("protection")
                && configService.getBoolean("protection", "projectile-interact", true);
    }

    /** Taking a book from a lectern. PlayerTakeLecternBookEvent is 1.14+, so its class is probed first. */
    private void enableLecternProtectionGuard(PluginManager pluginManager) {
        try {
            Class.forName("org.bukkit.event.player.PlayerTakeLecternBookEvent", false, getClass().getClassLoader());
        } catch (ClassNotFoundException | LinkageError notModern) {
            return;
        }
        pluginManager.registerEvents(new LecternProtectionListener(this::lecternProtectionEnabled,
                chunkProtectionListener::mayInteractWithBlock), this);
    }

    private boolean lecternProtectionEnabled() {
        return configService != null && configService.isEnabled("protection")
                && configService.getBoolean("protection", "lectern", true);
    }

    /** Owning clan of the cell holding a block, or null when the cell is unclaimed. Cache only. */
    private UUID claimOwnerOf(org.bukkit.block.Block block) {
        ClaimedChunks chunks = claimedChunks;
        ChunkCoordinate chunk = chunks == null ? null : chunks.getChunkAt(block);
        return chunk == null ? null : chunk.getFactionId();
    }

    /** Event listeners. Dynmap's listener is registered only once Dynmap is enabled. */
    private void enableListenersStage() {
        PluginManager pluginManager = getServer().getPluginManager();
        chunkProtectionListener = new ChunkProtectionListener(this);
        // Each step is named in ListenerPlan, which fixes the order and the switches read at enable time.
        java.util.Map<String, Runnable> steps = new java.util.HashMap<>();
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.STRUCTURE_GROWTH_GUARD,
                () -> enableStructureGrowthGuard(pluginManager));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.PROJECTILE_PROTECTION_GUARD,
                () -> enableProjectileProtectionGuard(pluginManager));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.LECTERN_PROTECTION_GUARD,
                () -> enableLecternProtectionGuard(pluginManager));
        // Always registered: respawn-home.yml is read on every death, so a reload can switch it on or off.
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.RESPAWN_HOME,
                () -> pluginManager.registerEvents(new com.arkflame.mineclans.features.RespawnHomeFeature(this), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.AUTO_CLAIM,
                () -> pluginManager.registerEvents(autoClaim, this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.HOMES_CLICK_TRACKER, () -> pluginManager
                .registerEvents(new com.arkflame.mineclans.features.HomesFeature.ClickTracker(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.EXTRAS, () -> pluginManager.registerEvents(extras, this));
        // Registered unconditionally: the listener checks its own toggle on join, so a reload can enable it.
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.MUTE,
                () -> pluginManager.registerEvents(new com.arkflame.mineclans.features.MuteFeature(this), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.AUDIT_EVENTS,
                () -> pluginManager.registerEvents(new com.arkflame.mineclans.features.AuditEventListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.FRIENDLY_FIRE,
                () -> pluginManager.registerEvents(new FactionFriendlyFireListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.INVENTORY_CLICK,
                () -> pluginManager.registerEvents(new InventoryClickListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.PLAYER_JOIN,
                () -> pluginManager.registerEvents(new PlayerJoinListener(factionPlayerManager), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.PLAYER_KILL,
                () -> pluginManager.registerEvents(new PlayerKillListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.PLAYER_MOVE,
                () -> pluginManager.registerEvents(new PlayerMoveListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.PLAYER_QUIT,
                () -> pluginManager.registerEvents(new PlayerQuitListener(factionPlayerManager), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.PLAYTIME_TRACKER, () -> {
            pluginManager.registerEvents(playtimeTracker, this);
            playtimeTracker.register();
        });
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.PLAYER_TELEPORT,
                () -> pluginManager.registerEvents(new PlayerTeleportListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.MENU,
                () -> pluginManager.registerEvents(new MenuListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.MENU_LIFECYCLE,
                () -> pluginManager.registerEvents(new com.arkflame.mineclans.menus.MenuLifecycleListener(), this));
        // Always registered: Dynmap may load after MineClans, and its PluginEnableEvent / PluginDisableEvent
        // are how the integration picks the marker API up or lets go of it. Other plugins' events are no-ops.
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.DYNMAP,
                () -> pluginManager.registerEvents(dynmapIntegration, this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.FACTION_BENEFITS,
                () -> pluginManager.registerEvents(new FactionBenefitsListener(), this));
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.QUEST, () -> {
            questListener = new QuestListener();
            pluginManager.registerEvents(questListener, this);
        });
        steps.put(com.arkflame.mineclans.listeners.ListenerPlan.WEBHOOK, () -> {
            webhookListener = new WebhookListener();
            pluginManager.registerEvents(webhookListener, this);
        });
        for (String step : com.arkflame.mineclans.listeners.ListenerPlan.plan(
                autoClaim.enabled(), extras.enabled(), dynmapIntegration != null)) {
            steps.get(step).run();
        }
    }

    /** Claim menu listener and the /f command tree. */
    private void enableCommandsStage() {
        claimsMenuListener = new FactionsClaimsMenuListener(this);

        factionsCommand = new FactionsCommand() {
            @Override
            public void onCommand(CommandSender sender, ModernArguments args) {
                if (args.hasArg(0) && "reload".equalsIgnoreCase(args.getText(0))) {
                    if (!sender.hasPermission("mineclans.admin")) {
                        sender.sendMessage(getMessages(sender).getText("features.reload.no-permission"));
                        return;
                    }
                    MineClans.this.reload(sender);
                    return;
                }
                String feature = args.hasArg(0) ? commandFeature(args.getText(0)) : null;
                if (feature != null && !configService.isEnabled(feature)) {
                    sender.sendMessage(getMessages(sender).getText("features.disabled"));
                    return;
                }
                super.onCommand(sender, args);
            }
        };
        factionsCommand.register(this);
        applyCommandLabels();
    }

    /** branding.yml: the product name and plural behind %brand% and %brand_plural%. */
    private void applyBranding() {
        if (!configService.getBoolean("branding", "enabled", true)) {
            BrandPlaceholders.setBrand(BrandPlaceholders.LEGACY_NAME, BrandPlaceholders.LEGACY_PLURAL);
            return;
        }
        Object name = configService.get("branding", "name");
        Object plural = configService.get("branding", "plural-name");
        BrandPlaceholders.setBrand(name == null ? null : String.valueOf(name),
                plural == null ? null : String.valueOf(plural));
    }

    /**
     * commands.yml: unregisters the labels listed under disable-labels (and any label missing from labels) and sets the
     * label that help and usage text show. Declared labels come from plugin.yml, so Bukkit already routes them.
     */
    private void applyCommandLabels() {
        if (!configService.getBoolean("commands", "enabled", true)) {
            return;
        }
        List<String> declared = new ArrayList<>();
        declared.add(CommandLabelRules.COMMAND_NAME);
        Map<String, Map<String, Object>> commands = getDescription().getCommands();
        Map<String, Object> commandEntry = commands == null ? null : commands.get(CommandLabelRules.COMMAND_NAME);
        Object aliases = commandEntry == null ? null : commandEntry.get("aliases");
        if (aliases instanceof Collection) {
            for (Object alias : (Collection<?>) aliases) {
                declared.add(String.valueOf(alias));
            }
        } else if (aliases != null) {
            declared.add(String.valueOf(aliases));
        }
        CommandLabelRules.Resolution resolution = CommandLabelRules.resolve(declared,
                configService.get("commands", "labels"), configService.get("commands", "disable-labels"));
        for (String warning : resolution.warnings()) {
            getLogger().warning(warning);
        }
        int removed = CommandLabelRegistry.remove(this, resolution.remove());
        BrandPlaceholders.setLabel(resolution.primary());
        if (!resolution.remove().isEmpty()) {
            getLogger().info("commands.yml: unregistered " + resolution.remove() + " (" + removed
                    + " command map entries); usage text shows /" + resolution.primary());
        }
    }

    /** PlaceholderAPI expansions. Touched only when PlaceholderAPI is enabled. */
    private void enablePlaceholderHook() {
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            runSync(() -> {
                FactionsPlaceholder factionsPlaceholder = new FactionsPlaceholder(this);
                MineClansPlaceholder mineClansPlaceholder = new MineClansPlaceholder(this);
                boolean factionsRegistered = factionsPlaceholder.register();
                boolean mineClansRegistered = mineClansPlaceholder.register();
                unregisterPlaceholders = () -> {
                    if (factionsRegistered) {
                        factionsPlaceholder.unregister();
                    }
                    if (mineClansRegistered) {
                        mineClansPlaceholder.unregister();
                    }
                    mineClansPlaceholder.clear();
                };
            });
        }
    }

    /** Vault economy. Touched only when Vault is enabled; a failed setup keeps the fallback economy. */
    private void enableEconomyHook() {
        if (getServer().getPluginManager().isPluginEnabled("Vault")) {
            if (!setupEconomy()) {
                getLogger().severe("Vault economy setup failed, using fallback.");
            }
        } else {
            getLogger().info("Vault not found, using fallback economy.");
        }
    }

    /**
     * Last stage. Reports which optional stages failed and which core components are missing, then marks the
     * plugin as fully enabled. Reaching this stage means no required stage aborted.
     */
    private void enableSelfCheckStage() {
        List<String> missing = new ArrayList<>();
        if (databaseProvider == null) {
            missing.add("database");
        }
        if (factionManager == null) {
            missing.add("factions");
        }
        if (claimedChunks == null) {
            missing.add("claims");
        }
        if (factionsCommand == null) {
            missing.add("commands");
        }
        if (!missing.isEmpty()) {
            getLogger().warning("MineClans enabled without: " + String.join(", ", missing));
        }
        if (!startupStageFailures.isEmpty()) {
            getLogger().warning("MineClans enabled with failed optional stage(s): "
                    + String.join(", ", startupStageFailures) + ". Those features are off until restart.");
        }
        fullyEnabled = true;
    }

    /** Logs a stage failure. Required failures abort; optional failures are recorded for the self-check. */
    private void onStartupStageFailed(String stage, LifecycleSequence.Criticality criticality, Throwable error) {
        Logger logger = getLogger();
        if (criticality == LifecycleSequence.Criticality.REQUIRED) {
            if (error instanceof StartupAbort) {
                logger.severe("MineClans startup stopped at stage '" + stage + "': " + error.getMessage());
            } else {
                logger.log(Level.SEVERE, "MineClans startup stage '" + stage + "' failed; disabling plugin", error);
            }
            return;
        }
        startupStageFailures.add(stage);
        logger.log(Level.SEVERE, "MineClans startup stage '" + stage + "' failed; continuing without it", error);
    }

    /** Thrown by a required startup stage that has already logged the reason. */
    private static final class StartupAbort extends RuntimeException {
        private static final long serialVersionUID = 1L;

        StartupAbort(String message) {
            super(message, null, false, false);
        }
    }

    /**
     * Reloads every configuration source, re-caches hot values and reconciles
     * feature-gated listeners and tasks. Commands are never re-registered and
     * unchanged listeners are left in place, so reloading repeatedly is safe.
     */
    public void reload(CommandSender sender) {
        java.util.Map<String, Runnable> bodies = new java.util.LinkedHashMap<>();
        bodies.put(com.arkflame.mineclans.utils.ReloadPlan.CONFIG, this::reloadConfigStage);
        bodies.put(com.arkflame.mineclans.utils.ReloadPlan.CATALOGS, this::reloadCatalogsStage);
        bodies.put(com.arkflame.mineclans.utils.ReloadPlan.PRESENTATION, this::reloadPresentationStage);
        bodies.put(com.arkflame.mineclans.utils.ReloadPlan.FEATURES, this::reloadFeaturesStage);
        bodies.put(com.arkflame.mineclans.utils.ReloadPlan.TASKS, this::syncTasks);
        LifecycleSequence.Outcome outcome = com.arkflame.mineclans.utils.ReloadPlan.build(bodies).run(
                (stage, criticality, error) -> getLogger().log(Level.SEVERE,
                        "MineClans reload stage '" + stage + "' failed (" + criticality + ")", error));
        // A reload can switch a feature off, so every open plugin menu is closed; players reopen it on the new state.
        com.arkflame.mineclans.menus.OpenMenus.closeAllForReload(new ArrayList<>(getServer().getOnlinePlayers()));
        if (outcome.aborted()) {
            if (sender != null) {
                sender.sendMessage(messages.getText("features.reload.failed"));
            }
            return;
        }
        List<String> restart = configService.restartRequired();
        if (!restart.isEmpty()) {
            getLogger().warning("MineClans config: these keys changed and need a restart to apply: "
                    + String.join(", ", restart));
        }
        if (sender != null) {
            int issues = configService.getIssues().size();
            String warnings = issues == 0 ? ""
                    : messages.getText("features.reload.warnings", "%count%", Integer.toString(issues));
            sender.sendMessage(messages.getText("features.reload.success", "%warnings%", warnings));
            if (!restart.isEmpty()) {
                sender.sendMessage(messages.getText("features.reload.restart", "%keys%", String.join(", ", restart)));
            }
        }
    }

    /** CONFIG stage: re-reads configuration and messages and re-caches hot values. Required. */
    private void reloadConfigStage() {
        configService.reload();
        config = new ConfigWrapper(this, getConfig());
        cacheHotConfig();
        messages = new ConfigWrapper(this, "messages.yml").saveDefault().load();
        try (java.io.InputStream defaults = getResource("messages.yml")) {
            if (defaults != null) {
                ((YamlConfiguration) messages.getConfig()).setDefaults(YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(defaults, java.nio.charset.StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "Could not close bundled messages", e);
        }
        logMessageTokenHints();
        serverId = config.getString("serverId");
    }

    /**
     * CATALOGS stage. Each catalog is isolated: one that throws is logged and the others still reload, so a broken
     * quest file cannot leave the perks or webhooks on stale data.
     */
    private void reloadCatalogsStage() {
        LifecycleSequence catalogs = new LifecycleSequence();
        if (languages != null) {
            catalogs.optional("languages", () -> {
                languages.setLegacy(messages);
                languages.reload();
            });
        }
        if (upgradesService != null) {
            catalogs.optional("upgrades", upgradesService::reload);
        }
        if (clanLevelService != null) {
            catalogs.optional("clan-levels", clanLevelService::reload);
        }
        if (questService != null) {
            catalogs.optional("quests", questService::reload);
        }
        if (perkService != null) {
            catalogs.optional("perks", perkService::reload);
        }
        if (webhookService != null) {
            catalogs.optional("webhooks", webhookService::reload);
        }
        runIsolated(catalogs);
    }

    /** PRESENTATION stage: holograms, sounds, buffs, clan events and event timings, each isolated. */
    private void reloadPresentationStage() {
        LifecycleSequence presentation = new LifecycleSequence();
        if (holograms != null) {
            presentation.optional("holograms", holograms::reload);
        }
        if (sounds != null) {
            presentation.optional("sounds", sounds::reload);
        }
        if (buffManager != null) {
            presentation.optional("buffs", () -> buffManager.reload(configService.isEnabled("buffs")
                    ? config : new ConfigWrapper(this, new YamlConfiguration())));
        }
        if (clanEventManager != null) {
            presentation.optional("clan-events", clanEventManager::reload);
        }
        if (clanEventScheduler != null) {
            presentation.optional("event-timings", () -> clanEventScheduler.reload(
                    config.getInt("events.interval", 25), config.getInt("events.time-limit", 5)));
        }
        runIsolated(presentation);
    }

    /** FEATURES stage: feature-gated listeners and chat settings. Commands are never re-registered. */
    private void reloadFeaturesStage() {
        LifecycleSequence features = new LifecycleSequence();
        if (chunkProtectionListener != null) {
            features.optional("chunk-protection", chunkProtectionListener::reloadSettings);
        }
        features.optional("listeners", this::syncFeatureListeners);
        features.optional("radar", this::restartRadarTimer);
        runIsolated(features);
    }

    /** Re-reads radar.yml and restarts its timer, so a changed update-interval-ticks applies without a restart. */
    private void restartRadarTimer() {
        com.arkflame.mineclans.radar.RadarService.getInstance().reload(this);
        tasks.stop(RADAR_TASK);
        scheduleRadar();
    }

    /** Runs a nested sequence whose stages are all optional; failures are logged and the others still run. */
    private void runIsolated(LifecycleSequence sequence) {
        sequence.run((stage, criticality, error) -> getLogger().log(Level.SEVERE,
                "MineClans reload step '" + stage + "' failed", error));
    }

    private void cacheHotConfig() {
        // general.yml name-blacklist.match: contains (default), word or exact.
        com.arkflame.mineclans.utils.FactionNamingUtil.configure(
                String.valueOf(configService.get("general", "name-blacklist.match")));
        List<Double> multipliers = new ArrayList<>(config.getDoubleList("power_multipliers"));
        multipliers.sort(Collections.reverseOrder());
        powerMultipliers = new double[multipliers.size()];
        powerMultiplierPermissions = new String[multipliers.size()];
        for (int i = 0; i < multipliers.size(); i++) {
            powerMultipliers[i] = multipliers.get(i);
            powerMultiplierPermissions[i] = PermissionNodes.powerMultiplier(powerMultipliers[i]);
        }
    }

    /** Adds or removes listeners and tasks whose feature toggles may have changed. */
    /** Startup "feature-sync" stage: listeners first, then the tasks they depend on. */
    private synchronized void syncFeatureRuntime() {
        syncFeatureListeners();
        syncTasks();
    }

    /** Registers or unregisters feature-gated listeners and reloads chat settings. Safe to repeat. */
    private synchronized void syncFeatureListeners() {
        PluginManager pluginManager = getServer().getPluginManager();
        chatSettings = ChatSettings.load(configService, languages == null ? null : languages.defaultCode());
        syncChatListener(pluginManager);
        syncClaimFlagsListener(pluginManager);
        syncClaimProtectionListener(pluginManager);
        syncClanEventListener(pluginManager);
        syncUpgradesListener(pluginManager);
    }

    private void syncChatListener(PluginManager pluginManager) {
        boolean chatEnabled = configService.isEnabled("chat");
        boolean bankEnabled = configService.isEnabled("bank");
        boolean hasListener = chatListener != null;
        FeatureSync.Action action = FeatureSync.chat(hasListener,
                hasListener && chatListener.chatEnabled(), hasListener && chatListener.bankEnabled(),
                chatEnabled, bankEnabled);
        if (action == FeatureSync.Action.UNREGISTER || action == FeatureSync.Action.REBUILD) {
            HandlerList.unregisterAll(chatListener);
            chatListener = null;
        }
        if (action == FeatureSync.Action.REGISTER || action == FeatureSync.Action.REBUILD) {
            chatListener = new ChatListener(chatEnabled, bankEnabled);
            pluginManager.registerEvents(chatListener, this);
        }
    }

    private void syncClaimFlagsListener(PluginManager pluginManager) {
        boolean enabled = claimFlags != null && claimFlags.enabled();
        switch (FeatureSync.decide(enabled, claimFlagsListenerRegistered)) {
            case REGISTER:
                claimFlags.load();
                pluginManager.registerEvents(claimFlags, this);
                claimFlagsListenerRegistered = true;
                break;
            case UNREGISTER:
                HandlerList.unregisterAll(claimFlags);
                claimFlagsListenerRegistered = false;
                break;
            default:
                break;
        }
    }

    /** Claim protection only matters while claiming is enabled. */
    private void syncClaimProtectionListener(PluginManager pluginManager) {
        boolean wanted = configService.isEnabled("claims") && chunkProtectionListener != null;
        switch (FeatureSync.decide(wanted, claimsListenerRegistered)) {
            case REGISTER:
                pluginManager.registerEvents(chunkProtectionListener, this);
                claimsListenerRegistered = true;
                break;
            case UNREGISTER:
                HandlerList.unregisterAll(chunkProtectionListener);
                chunkProtectionListener.forgetAllThrottles();
                claimsListenerRegistered = false;
                break;
            default:
                break;
        }
    }

    private void syncClanEventListener(PluginManager pluginManager) {
        switch (FeatureSync.decide(configService.isEnabled("events"), clanEventListener != null)) {
            case REGISTER:
                clanEventListener = new ClanEventListener();
                pluginManager.registerEvents(clanEventListener, this);
                break;
            case UNREGISTER:
                HandlerList.unregisterAll(clanEventListener);
                clanEventListener = null;
                break;
            default:
                break;
        }
    }

    private void syncUpgradesListener(PluginManager pluginManager) {
        boolean upgradesEnabled = configService.isEnabled("upgrades")
                && (upgradesService == null || upgradesService.isEnabled());
        switch (FeatureSync.decide(upgradesEnabled && upgradesService != null, upgradesListenerRegistered)) {
            case REGISTER:
                pluginManager.registerEvents(upgradesService, this);
                upgradesListenerRegistered = true;
                break;
            case UNREGISTER:
                HandlerList.unregisterAll(upgradesService);
                upgradesListenerRegistered = false;
                break;
            default:
                break;
        }
    }

    /**
     * Starts or stops the periodic tasks whose feature toggles changed. Reload calls this on every run, so each task
     * is restarted only when its toggle or timing changed; an unchanged task keeps its timer.
     */
    private void syncTasks() {
        TaskRegistration.sync(TaskRegistration.sinkFor(tasks), TaskRegistration.settingsFor(configService, config),
                TaskRegistration.clanEventsFor(clanEventScheduler));
    }

    /** Snapshot of chat.yml, rebuilt whenever feature runtime is synced (enable and reload). */
    public ChatSettings getChatSettings() {
        return chatSettings;
    }

    public ConfigService getConfigService() {
        return configService;
    }

    private static String commandFeature(String command) {
        switch (command.toLowerCase(Locale.ROOT)) {
            case "c":
            case "chat":
            case "tl":
            case "telllocation":
                return "chat";
            case "chest":
                return "chest";
            case "power":
                return "power";
            case "buff":
                return "buffs";
            case "quests":
                return "quests";
            case "perks":
                return "perks";
            case "level":
                return "levels";
            case "bank":
            case "deposit":
            case "d":
            case "withdraw":
            case "w":
                return "bank";
            case "claim":
            case "unclaim":
            case "claims":
            case "tpclaim":
            case "claimtp":
                return "claims";
            default:
                return null;
        }
    }

    /**
     * Shutdown in fixed stages, in this order: close edits, stop tasks, flush durable state, detach
     * integrations, drain the database executor, then close the pools. A stage that throws is logged and the
     * remaining stages still run.
     */
    @Override
    public void onDisable() {
        fullyEnabled = false;
        disabling = true;
        HandlerList.unregisterAll(this);
        new ShutdownSequence()
                .stage("close-edits", this::closeOpenFactionChests)
                .stage("stop-tasks", this::stopTasksForShutdown)
                .stage("flush", this::flushDurableState)
                .stage("detach-integrations", this::detachIntegrationsForShutdown)
                .stage("drain-executor", this::drainDatabaseExecutorForShutdown)
                .stage("close-pool", this::closePoolsForShutdown)
                .run((stage, error) -> getLogger().log(Level.SEVERE,
                        "MineClans shutdown stage '" + stage + "' failed", error));
    }

    private void stopTasksForShutdown() {
        if (borders != null) {
            borders.shutdown();
        }
        if (glow != null) {
            glow.shutdown();
        }
        if (unregisterPlaceholders != null) {
            unregisterPlaceholders.run();
            unregisterPlaceholders = null;
        }
        if (claimsMenuListener != null) {
            claimsMenuListener.clear();
        }
        tasks.stop(BUFF_EXPIRE_TASK);
        tasks.stop(PARTICLE_TASK);
        tasks.stop(POWER_TASK);
        if (achievementRewards != null) {
            achievementRewards.shutdown();
        }
        if (benefitsManager != null) {
            benefitsManager.clear();
        }
        if (teleportScheduler != null) {
            teleportScheduler.stop();
        }
        if (clanEventScheduler != null) {
            clanEventScheduler.cancel();
        }
        if (benefitsTask != null) {
            benefitsTask.cancel();
        }
        if (warService != null) {
            warService.cancel();
        }
        if (bankInterestTask != null) {
            bankInterestTask.cancel();
        }
        tasks.stop(BANK_LOG_PRUNE_TASK);
        tasks.stop(REJOIN_PRUNE_TASK);
        tasks.stop(RADAR_TASK);
        if (playtimeTracker != null) {
            // Cancel the timer first, then write every open session so no playtime is lost on stop.
            playtimeTracker.cancel();
            playtimeTracker.flushAll();
        }
        tasks.stop(PERK_TASK);
        tasks.stop(INACTIVE_TASK);
        if (webhookService != null) {
            webhookService.shutdown();
        }

        SchedulerProvider provider = schedulerProvider;
        if (provider != null) {
            provider.cancelTasks();
        }
    }

    private void detachIntegrationsForShutdown() {
        if (languages != null) {
            languages.close();
        }

        if (redisProvider != null) {
            redisProvider.stopReceiving();
        }

        if (holograms != null) {
            holograms.shutdown();
        }

        if (dynmapIntegration != null) {
            // Removes the claim marker set so a disabled plugin leaves no stale markers on the map.
            dynmapIntegration.cleanup();
        }
        if (blueMapIntegration != null) {
            // Same as Dynmap: a disabled plugin leaves no MineClans marker sets behind in BlueMap.
            blueMapIntegration.cleanup();
        }

        if (protocolLibHook != null) {
            protocolLibHook.cleanup();
        }
    }

    private void drainDatabaseExecutorForShutdown() {
        if (databaseExecutor != null) {
            // Drain queued writes within database.shutdown-wait-seconds, then the pool is closed below.
            int dropped = databaseExecutor.shutdown(shutdownWaitMillis());
            if (dropped > 0) {
                getLogger().severe("MineClans shutdown: " + dropped + " database task(s) did not finish within "
                        + (shutdownWaitMillis() / 1000L) + " s and were dropped.");
            }
        }
    }

    private void closePoolsForShutdown() {
        if (redisProvider != null) {
            redisProvider.shutdown();
        }

        if (databaseProvider != null) {
            databaseProvider.close();
        }

        if (bungeeUtil != null) {
            bungeeUtil.shutdown();
        }

        if (buffManager != null) {
            buffManager.getActiveBuffs().clear();
        }
    }

    /**
     * Bound for each shutdown wait on queued database work (database.shutdown-wait-seconds, default 10).
     * Falls back to the default when the config is missing or not yet loaded.
     */
    private long shutdownWaitMillis() {
        long seconds = configService == null ? 10L
                : configService.getLong("database", "shutdown-wait-seconds", 10L);
        return Math.max(0L, seconds) * 1000L;
    }

    /**
     * Closes faction chests and upgrade menus for online players so no edit starts during shutdown. An edit that
     * was already accepted is still written by the database stage. On Folia a player may only be touched from the
     * region that owns it: owned players are closed directly, others are only closed through their entity scheduler.
     * A scheduled close may never run once the server is stopping; Bukkit closes those inventories on quit anyway.
     * A failed attempt is logged and never stops the rest of the shutdown.
     */
    private void closeOpenFactionChests() {
        SchedulerProvider provider = schedulerProvider;
        for (Player player : new ArrayList<>(getServer().getOnlinePlayers())) {
            try {
                if (provider == null || !provider.isFolia() || provider.isOwnedByCurrentRegion(player)) {
                    closeChestMenu(player);
                } else {
                    // Folia: closeInventory must run on the player's region, so an unowned player is only scheduled.
                    // Quit and server stop close inventories on their own if this scheduled task never runs.
                    provider.runTaskForEntity(player, () -> closeChestMenu(player), null, 1);
                }
            } catch (RuntimeException error) {
                getLogger().log(Level.WARNING, "MineClans could not close the chest of " + player.getName(), error);
            }
        }
    }

    private static void closeChestMenu(Player player) {
        if (!player.isOnline()) return;
        Inventory inventory = InventoryUtil.getTopInventory(player);
        if (inventory == null) return;
        InventoryHolder holder = inventory.getHolder();
        if (holder instanceof FactionChestPage || holder instanceof UpgradesMenu) player.closeInventory();
    }

    /**
     * Writes everything still buffered, in stages. Each stage waits for the database queue to drain before the
     * next one starts, so an earlier write (a chest save in flight) is never overtaken by a later one.
     * Runs before the executor is shut down.
     */
    private void flushDurableState() {
        DatabaseExecutor executor = databaseExecutor;
        if (executor == null) return;
        awaitStage(executor, "chest saves");

        if (questService != null) {
            try {
                questService.flush();
            } catch (RuntimeException error) {
                getLogger().log(Level.WARNING, "MineClans could not flush quest progress", error);
            }
        }
        if (clanLevelService != null) {
            ClanLevelService levels = clanLevelService;
            executor.runOrInline(() -> {
                try {
                    levels.flushNow();
                } catch (RuntimeException error) {
                    getLogger().log(Level.WARNING, "MineClans could not flush clan experience", error);
                }
            });
        }
        awaitStage(executor, "quest and clan progress");

        if (factionPlayerManager != null) {
            for (Player player : getServer().getOnlinePlayers()) {
                try {
                    factionPlayerManager.save(player.getUniqueId());
                } catch (RuntimeException error) {
                    getLogger().log(Level.WARNING, "MineClans could not save " + player.getName(), error);
                }
            }
        }
        awaitStage(executor, "player profiles");

        if (upgradesService != null) {
            UpgradesService upgrades = upgradesService;
            executor.runOrInline(() -> {
                int stillInMemory = upgrades.flushRefunds();
                if (stillInMemory > 0) {
                    getLogger().severe(stillInMemory + " upgrade refund(s) could not be written and will be lost on restart");
                }
            });
        }
        awaitStage(executor, "upgrade refunds");
    }

    private void awaitStage(DatabaseExecutor executor, String stage) {
        long waitMillis = shutdownWaitMillis();
        if (!executor.awaitIdle(waitMillis)) {
            getLogger().warning("MineClans shutdown: " + stage + " still running after " + waitMillis + " ms");
        }
    }

    public FactionBenefitsManager getFactionBenefitsManager() {
        return benefitsManager;
    }

    public FactionBenefitsTask getFactionBenefitsTask() {
        return benefitsTask;
    }

    public FactionLifecycleService getFactionLifecycleService() {
        return factionLifecycleService;
    }

    public double getPowerMultiplier(Player player) {
        for (int i = 0; i < powerMultipliers.length; i++) {
            if (player.hasPermission(powerMultiplierPermissions[i])) {
                return powerMultipliers[i];
            }
        }
        return 1.0;
    }
}
