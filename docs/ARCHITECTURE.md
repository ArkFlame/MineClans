# MineClans architecture

This page is for developers who change MineClans. It explains how the code is
laid out, which thread does what, how configuration reaches the code, how a
feature command is wired, how the database is migrated, and which API events other
plugins can listen to. Server operators should read [OPERATIONS.md](OPERATIONS.md)
instead.

MineClans targets Java 8 source, Spigot/Paper API 1.20.1 at compile time, and runs
on Bukkit-style servers and on Folia (`folia-supported: true` in `plugin.yml`).

## Package map

All code lives under `src/main/java/com/arkflame/mineclans/`.

| Package | Role |
| --- | --- |
| `MineClans.java` | The plugin class. Its thread helpers are delegates to `MineClansScheduling` (package-private: async, sync, entity, location, teleport and Folia checks), so the public static signatures stay. Wires every service, registers listeners and commands, owns `onDisable` ordering, the thread helpers (`runForEntity`, `runForLocation`, `runDatabaseThenForEntity`, `isServerTickThread`) and the `SqlTableNames` table-name holder. |
| `api/` | Public API for other plugins: `ClanBankOps`, `ClanClaimOps`, `ClanCombatOps`, `ClanMemberOps` and friends, plus `api/events/` (Bukkit events, see below) and `api/results/`. Methods here may be called from the database executor. |
| `commands/` | `FactionsCommand` is the single `/mineclans` command. `FactionsSubcommands` holds the subcommand table and its static registration block. `FactionsFeatureRegistry` lists the self-parsing features in dispatch and help order. `FactionsHelpUsages` builds the help pages and `FactionsTabSuggestions` builds the second-argument and language completions. `FactionsCommand` keeps dispatch, the `/c` alias rules and the tab-complete entry point. `commands/subcommands/` holds one class per subcommand (`FactionsClaimCommand`, `FactionsBankCommand`, ...). |
| `features/` | Feature commands. Each class extends `FeatureCommand` and owns one `/f <name>` command plus its feature file. Examples: `HomesFeature`, `RelationsFeature`, `WarsFeature`, `AuditLogFeature`, `MuteFeature`. |
| `services/` | Business rules without Bukkit I/O where possible: `ConfigService`, `ConfigMerger`, `ConfigValidator`, `LanguageService`, `UpgradesService`, `RelationsService`, `WarService`, `RolesService`, `TagService`, `QuestService`, `PerkService`, `ClanLevelService` and others. |
| `providers/` | Storage. `DatabaseProvider` (HikariCP pool, JDBC helpers), `DatabaseExecutor` (the worker pool), `DatabaseMigrationRunner`, `DatabaseSettings` and `DatabaseType`. `providers/daos/sql/` holds one DAO per table. `providers/dialect/` holds the SQLite and MySQL SQL differences. `providers/redis/` holds the cross-server layer. |
| `managers/` | In-memory caches and live state: `FactionManager`, `FactionPlayerManager`, `ChatSpyManager`. Cache misses are handled per the threading rules below. |
| `models/` | `Faction`, `FactionPlayer` and related value types. |
| `listeners/` | Bukkit listeners: join/quit, chat, kills, teleports, claim protection, inventory clicks, friendly fire, quests, clan events. `ChunkProtectionListener` keeps every claim-protection `@EventHandler` (priority and `ignoreCancelled` unchanged); its package-private `ChunkProtectionPhysics` holds the ownership decisions for pistons, fluids, fire, explosions, dispensers, hoppers and mob block changes. |
| `tasks/` | Repeating work: playtime tracking, perk and buff expiry, inactive-member cleanup, bank interest, claim particles, teleport warmups. |
| `scheduler/` | `SchedulerProvider` and its two implementations, `BukkitSchedulerProvider` and `FoliaSchedulerProvider`. `SchedulerProviderFactory` picks one at startup. |
| `events/` | Clan competitions (`ClanEvent`, `ClanEventScheduler`, `ClanEventManager`, `EventConfig`). These are not Bukkit events. |
| `claims/` | Chunk-claim rules and the world-chunk map. |
| `effects/` | Client-visible extras: `BorderService` (claim borders), `GlowService` (PacketEvents glow). |
| `holograms/` | Claim hologram service with DecentHolograms, FancyHolograms and PacketEvents backends. |
| `hooks/` | Third-party integrations: PlaceholderAPI expansions (`FactionsPlaceholder` and `MineClansPlaceholder`), Dynmap, BlueMap (opt-in, reflection only, shares `MapMarkers` with Dynmap), WorldGuard reflection helpers, and `ProtocolLibHook` (sends fake blocks through ProtocolLib). |
| `menus/`, `menu/` | Inventory GUIs (upgrades, bank, buffs, claims, chest pages). |
| `buff/`, `chat/`, `enums/`, `utils/`, `modernlib/` | Buff model, chat channels and formatting, enums such as `Rank` and `RelationType`, small helpers, and `modernlib`, the command argument parsing and small Bukkit helpers that the commands use. |

Shared tests live in `src/test/java/com/arkflame/mineclans/`, mirroring the package
layout. `TESTING.md` lists the commands.

## Threading model

MineClans has three kinds of thread and one rule for crossing them.

1. **Server thread.** On Paper or Spigot this is the primary tick thread. On Folia
   there is no single one: each region has its own thread, plus a global region.
   Bukkit API calls (inventories, entities, world access, events) must run on the
   owning thread.
2. **Database executor.** `DatabaseExecutor` is a fixed pool of two non-daemon
   threads named `MineClans-Database-*`. All SQL runs here or on the calling thread
   during shutdown. `supply(Callable)` returns a `CompletableFuture`. `run`, `runInline`
   and `runOrInlineWhenRefused` cover the other cases, and `awaitIdle(timeout)` lets
   shutdown wait for accepted writes.
3. **Redis threads.** One publisher (`MineClans-RedisPublisher`, queue of 1024) and
   one subscriber (`MineClans-RedisSubscriber`) when Redis is enabled.

The rule: **SQL never runs on the server thread, and Bukkit state is never touched
from the database executor.** The helpers in `MineClans` enforce it:

| Helper | Use it for |
| --- | --- |
| `MineClans.runForEntity(entity, task)` | Work that touches a player or entity. Runs inline if the current thread already owns the entity's region, otherwise hands the task to that region (Folia) or the primary thread (Bukkit). |
| `MineClans.runForEntityLater(entity, task, delay)` | The same, delayed by ticks. |
| `MineClans.runForLocation(location, task)` | Work that touches blocks or a location. |
| `MineClans.runDatabaseThenForEntity(entity, callable, callback)` | The usual pattern: run SQL on the executor, then deliver the result on the entity's thread. Offline players are skipped. |
| `MineClans.teleport(entity, location)` | Teleports through the scheduler, returning a future. |
| `MineClans.runSync(task)` | Work with no entity, on the global or primary thread. |

`SchedulerProvider` hides the difference between Bukkit and Folia. Its methods
include `runTask`, `runTaskAsync`, `runTaskTimer`, `runTaskForEntity`,
`runTaskForLocation`, `runTaskForRegion`, `teleportAsync`, `callSync` and
`cancelTasks`. Feature code should use the `MineClans` helpers rather than the
provider directly.

### Tick-thread guards

Some code can be reached from both the server thread and other threads, so it asks
`MineClans.isServerTickThread()` (true only when the plugin is fully enabled and the
current thread is the primary tick thread) before blocking.

- **Cache misses do not block.** `FactionPlayerManager.getOrLoad` returns `null` and
  schedules `preloadPlayerAsync` when called on the tick thread. `FactionManager` is
  built with the same check. Placeholders follow the same idea: they return empty and
  start a load, so `%factions_homes_count%` and similar values are blank on the
  first request.
- **Cached reads on the tick thread.** `FactionPlayer.getFaction()` returns `null`
  without clearing the stored faction id when the faction is not in cache on the
  tick thread.
- **SQL on the tick thread is reported.** `DatabaseProvider.executeUpdateQuery` and
  `executeSelectQuery` log a severe warning and count the event
  (`getMainThreadWarningCount()`) when called on the tick thread. The query still
  runs, so the warning is a signal to fix the caller, not a guard that stops the
  write.
- **Tests can override the check.** `MineClans.setServerTickThreadOverrideForTest`
  lets unit tests pretend to be on the tick thread. `managers/TickThreadGuardTest`
  is the test class for these guards.

### Folia

`SchedulerProviderFactory` creates `FoliaSchedulerProvider` when Folia is detected,
and `BukkitSchedulerProvider` otherwise. Code that needs "the thread that owns this
player" must use `runForEntity`, because on Folia a player's region can differ from
the global thread.

### Startup order

`MineClans.onEnable` runs twelve named stages through `utils/LifecycleSequence`. The
order is part of the contract, and each stage is a contiguous block of the old
`onEnable` body:

1. `config` (required): scheduler, `ConfigService`, hot config, messages.
2. `services-core` (optional): holograms, sounds, borders, glow, languages.
3. `database` (required): server id, SQL table prefix, `DatabaseExecutor`, and the
   `DatabaseProvider` connection with its migrations.
4. `hooks` (optional): ProtocolLib, Dynmap, BlueMap and WorldGuard integrations. These are
   created after the database connects, so a database abort never touches hook classes.
5. `services` (optional): faction, claim, role, tag, welcome, playtime, Redis, API and
   economy-feature services.
6. `tasks` (optional): the claim warm-up load on the database executor, benefits, bank
   interest and war tasks.
7. `listeners` (optional): event listeners. Dynmap's listener registers only when Dynmap
   is enabled.
8. `commands` (optional): claim menu listener and `/f`.
9. `hooks-placeholders` (optional): PlaceholderAPI expansions, only when PlaceholderAPI
   is enabled.
10. `feature-sync` (optional): feature-gated listeners and tasks.
11. `hooks-economy` (optional): Vault economy, only when Vault is enabled.
12. `self-check` (optional): warns about missing core components and about failed
    optional stages, then sets `fullyEnabled`.

Failure rules:

- A **required** stage that throws is logged, the later stages are skipped, and
  `onEnable` calls `disablePlugin(this)`. That runs `onDisable`, which stops whatever
  the earlier stages started. Every shutdown stage is null-safe for a stage that never
  ran.
- An **optional** stage that throws is logged with its name, startup continues, and the
  self-check lists it. Features from that stage stay off until restart.

`LifecycleSequenceTest` covers the order, optional continuation, required abort and
teardown of started resources. `ShutdownSequence` is a thin wrapper over the same class
with every stage optional.

### Soft dependencies

PlaceholderAPI, Vault, Dynmap, WorldGuard, PacketEvents, DecentHolograms, FancyHolograms,
ProtocolLib and Redis (Jedis) are optional. The rules are:

- Check `PluginManager.isPluginEnabled(name)` before any code that touches that plugin's
  classes. A plugin that is present but disabled counts as missing.
- Code that names a soft-dependency type lives in its own class, and that class is
  created or loaded only after the check. Examples: `hooks/*`,
  `effects/PacketBorderRenderer`, `holograms/*Backend` (reflection), and
  `providers/redis/RedisJedis`, which `RedisProvider` creates only when `redis.enabled`.
- A missing or incompatible hook logs one warning and disables only that integration.
  A hook that is absent in the normal case (for example Vault) is logged at info.
- `SoftDependencyIsolationTest` loads the startup-path classes through a classloader that
  hides each soft-dependency package, and fails on any `NoClassDefFoundError` in the init
  chain.

### Shutdown order

`MineClans.onDisable` runs in a fixed order, and the order is part of the contract:

1. Stop new chest and upgrade edits (`closeOpenFactionChests`), then stop the
   border, glow, placeholder and menu listeners.
2. Cancel the repeating tasks and flush playtime.
3. Cancel scheduler tasks, then `flushDurableState()`, which waits on the executor
   for queued writes (`SHUTDOWN_STAGE_MILLIS` is 10 seconds per stage).
4. Close languages, stop Redis receiving, shut down holograms and ProtocolLib.
5. Shut down the database executor, then Redis, then the database pool.

## Config and catalog system

Configuration has three layers. Keep them separate when you add a setting.

### Feature files: `ConfigService`

`services/ConfigService.java` owns one YAML file per feature in the plugin data
folder. Its static block calls `route(...)` for each feature name, which sets the
file (`<name>.yml`) and any legacy paths that older single-file `config.yml`
installs used. On construction and on `/f reload` it:

1. Copies the bundled file if the server file does not exist (`ensureFile`).
2. Merges keys the bundled file has but the server file lacks (`mergeMissingDefaults`,
   via `ConfigMerger`, see below).
3. Loads the file and validates it against the bundled defaults (`ConfigValidator`).
   Bad values are reported as `MineClans config:` warnings and replaced in memory
   with the default. The file on disk is not rewritten for that.
4. Keeps the parsed `YamlConfiguration` in `configs`. Callers read values with
   `get(feature, path)`, `getBoolean(feature, path, fallback)` or `isEnabled(feature)`.

`isEnabled(feature)` reads the top-level `enabled:` key and defaults to `true` when
the key is missing. Each feature checks its own switch: `FeatureCommand.enabled()`
for `/f` feature commands, `RolesService`, `WarService`, `PlaytimeTracker`,
`InactiveMemberTask` and `BankInterestTask` for their own work, and
`MineClans.java` for the perk, buff, power and claim-particle tasks. The top-level
dispatcher in `MineClans` answers a disabled `/f` subcommand with the
`features.disabled` message before it runs.

`RESTART_REQUIRED` lists the keys that are read only at startup (database and Redis
connection settings). `reload()` reports them when they change and does not apply them.

A legacy `config.yml` is migrated once. The values are copied into the feature files,
and the old file is renamed to `config.yml.bak`. A `.bak` file that already exists
stops the migration from running again.

### Merging new keys: `ConfigMerger`

`services/ConfigMerger.java` is a text-level merge. It works on the file's lines
rather than re-serialising YAML, so comments and the owner's values stay intact.
`merge(userText, defaultsText, opaquePaths)` returns a `Result` with the new text,
the keys it `added`, the keys it `skipped` (their parent is written inline, such as
`limits: {}`, so the merger will not edit it) and an `error` if it could not merge.
Paths in `opaquePaths` are never added. `buffs.yml` `custom-buffs` and `events.yml`
`custom-events` are opaque (`ConfigService.OPAQUE_PATHS`). `ConfigMergerTest` covers
the cases.

Add a new setting by adding it to the bundled YAML with a comment. The next start
adds it to every server file. Do not rename keys without a migration in
`ConfigService`, because the merger never removes old keys.

### Messages and languages: `LanguageService`

Text comes from three places that must stay key-identical:

- `messages.yml`: the legacy English catalog and the fallback key set.
- `lang/en.yml` and `lang/es.yml`: the bundled catalogs. `LanguageServiceTest`
  checks that they have the same keys as `messages.yml`.
- `language.yml`: the language choice, the default code and locale auto-detection.

`LanguageService` loads the catalogs on start and on reload. Per-player choices
come from `setLanguage(player, code)`. `messages(sender)`
returns the catalog for a sender, and `codes()` lists the codes that `/f lang`
accepts. Feature messages live under the `features.` prefix, so a feature's
`send(player, "key")` looks up `features.key`.

## Feature command pattern

Every `/f <name>` feature is a `FeatureCommand` subclass in `features/`.

```java
public final class WarpsFeature extends FeatureCommand {
    public WarpsFeature(MineClans plugin) {
        super(plugin, "warp", "warps");   // command name, feature file name
    }

    @Override
    public void execute(Player player, String[] args) { ... }

    @Override
    public List<String> complete(Player player, String[] args) { ... }
}
```

The base class provides:

- `enabled()`: reads `ConfigService.isEnabled(feature)`. `FactionsCommand` skips
  disabled features in help and tab completion, and the top-level dispatcher answers
  a disabled subcommand with `features.disabled`.
- `faction(player, edit)` and `member(player)`: the caller's clan. `edit = true`
  requires moderator rank and sends `no-clan` or `no-permission` otherwise.
- `send(player, key, replacements...)`: a message from the `features.` catalog.
- `query(player, callable, reply)`: runs SQL on the executor and delivers the reply
  on the player's thread. Use it for every database read in a feature.
- `dao()`: the `FactionDAO` from `DatabaseProvider`.

Do not run SQL in `execute` directly. Use `query`, or
`MineClans.runDatabaseThenForEntity`, so the tick-thread rule holds.

### Add a feature: step by step

1. **Pick a name and a file.** The command is `/f <name>`. The switch lives in
   `src/main/resources/<file>.yml`, usually named after the feature.
2. **Write the bundled YAML.** Start with a comment and a top-level switch:

   ```yaml
   # One sentence on what the feature does and what turning it off hides.
   enabled: true
   # Settings, each with a comment above it.
   max-items: 10
   ```

3. **Route the file.** In `services/ConfigService.java`, add `route("<file>");` to
   the static block. Add legacy path pairs only when an older single-file config
   used different keys.
4. **Write the class.** Create `features/<Name>Feature.java` extending
   `FeatureCommand`. Pass the command name and the file name to `super`. Put pure
   logic (parsing, limits, state machines) in a `services/` class so it can be
   unit tested without Bukkit.
5. **Register it.** Add `new <Name>Feature(plugin)` to the list in
   `FactionsCommand.featureCommands()`. Tab completion and help pick it up from there.
   If the feature needs a subcommand that is not a feature object, register it with
   `addPlayer` or `add` in the static block of `FactionsCommand`, and add the
   feature name to the `switch` in `addPlayer` so the gate applies.
6. **Add messages.** Add the `features.<key>` strings to `messages.yml`, `lang/en.yml`
   and `lang/es.yml` in the same change. `LanguageServiceTest` fails when they drift.
7. **Add permissions if needed.** Declare each node in `plugin.yml` with a default
   and a description, and check it with `player.hasPermission`. Keep the README
   permissions table in step.
8. **Add placeholders if needed.** Add the case to `hooks/MineClansPlaceholder`
   and list it in `placeholders.txt` and the README placeholder table. If the value
   comes from SQL, load it through `cachedCount` or a preload so the placeholder
   never blocks.
9. **Add storage if needed.** See the database section below.
10. **Document it.** Add a row to the README features table, a row to the commands
    table, and a row to the configuration files table with the `enabled:` value
    that matches the file. `ReadmeConfigTableTest` fails if the table does not list
    the file or names a different switch value.
11. **Test it.** Put pure logic under `src/test/java` with a JUnit 4 test. Run
    `mvn -o -q test` (see TESTING.md).

## Database and migrations

### Backends

`DatabaseType` has two values: `SQLITE` and `MYSQL`, set in `database.yml`.
`DatabaseSettings` builds the JDBC URL (`jdbc:sqlite:` with the file under the
plugin folder, or `jdbc:mysql://host:port/database`, or the `url` override). The
pool is HikariCP, and MySQL sizes it with `database.mysql.pool-size`.

### Table names

`MineClans.SqlTableNames` holds every table name. The names are built from
`database.table-prefix` (default `mineclans`) as `<prefix>_<name>`, for example
`mineclans_factions`, `mineclans_players` and `mineclans_schema_migrations`. The
prefix must match `[A-Za-z][A-Za-z0-9_]{0,31}`, otherwise `SqlTableNames.fromPrefix` rejects it. Never write a
table name as a string literal in a DAO. Use the getter (`getFactions()`,
`getWarHistory()`, and so on) so the prefix applies everywhere.

### Dialects

`providers/dialect/SqlDialect` is the small interface that absorbs the differences:
the upsert clause (`upsertClause`), the timestamp type, inline indexes and separate
index statements. `SqliteDialect` and `MySqlDialect` implement it. DAOs build their
SQL through the dialect helpers, so new SQL should use them rather than a hard-coded
`ON DUPLICATE KEY` or `ON CONFLICT` clause.
Use `CREATE TABLE IF NOT EXISTS` and standard types that both backends accept.

### Migrations

`providers/DatabaseMigrationRunner.runMigrations()` runs on every start. Each step is
identified by a string id, and the applied ids are stored in
`<prefix>_schema_migrations` through `SchemaMigrationDAO`:

- Schema-upgrade steps bring tables from older layouts up to date. The MySQL
  `players` key step (`2026_06_14_players_uuid_key_v2`) copies the table into a shadow
  table, compares row counts, then renames the old table to
  `<table>__mc_backup_20260614`. It refuses to run if a shadow or backup table
  already exists, and it logs that manual intervention is needed. The invite, rally,
  join-history and marker-preference steps follow the same idea for their tables.
- Feature steps (`2026_12_03_faction_upgrades_v1`, `..._faction_features_v1`,
  `..._faction_quests_v1`, `..._faction_perks_v1`, `..._faction_progress_v1`,
  `..._faction_upgrade_refunds_v1`, `..._member_playtime_v1`, `..._war_results_v1`)
  create one table each through a DAO's `createTable()`, then mark the id applied.

To add a table, do the following:

1. Add a name getter to `SqlTableNames` (constructor and getter).
2. Write a DAO in `providers/daos/sql/`, with `createTable()` using `IF NOT EXISTS`
   and the dialect helpers.
3. Add a step to `runMigrations()` with a new id that embeds today's date and a
   version, such as `2027_01_15_clan_notes_v1`. Guard it with `isMigrationApplied`
   and mark it applied after the create.
4. Never edit an applied step. Add a new one.

## Events API

Other plugins listen to the Bukkit events in `api/events/`. `EventDispatcher.fire`
dispatches each event on the primary thread even when the API call came from the
database executor. Informational events are dispatched without blocking. Cancellable
events block for up to five seconds so the caller can read the cancellation flag.

| Event | Fired when | Cancellable |
| --- | --- | --- |
| `FactionCreateEvent` | A clan is created. | yes |
| `FactionRenameEvent` | A clan name changes. | yes |
| `FactionDisbandEvent` | A clan is disbanded. | yes |
| `MemberJoinEvent` | A player joins a clan. | yes |
| `MemberLeaveEvent` | A player leaves or is removed from a clan. | no |
| `ClaimEvent` | A chunk is about to be claimed. Cancelling aborts the claim. | yes |
| `RelationChangeEvent` | A relation between two clans changes. | yes |
| `HomeChangeEvent` | A clan home is set or deleted. | yes |
| `BankTransactionEvent` | A deposit or withdrawal changes a clan bank. | yes |
| `UpgradeEvent` | An upgrade level is bought. | yes |
| `QuestCompleteEvent` | A clan completes a quest. | no |
| `ClanLevelUpEvent` | A clan reaches a new level. | no |
| `WarDeclaredEvent` | A war starts. | no |
| `WarEndedEvent` | A war ends by agreement, kill limit or time. | no |

Ask `EventDispatcher.fireCancellable(event)` for the result when the caller needs
it. Do not call `Bukkit.getPluginManager().callEvent` from a DAO or service: the
helper keeps the thread rule.

## Where to look next

- [OPERATIONS.md](OPERATIONS.md): upgrades, backups, MySQL and SQLite, Redis, troubleshooting.
- [PERFORMANCE.md](PERFORMANCE.md): measured hot paths.
- [TESTING.md](../TESTING.md): how to run the unit tests.
