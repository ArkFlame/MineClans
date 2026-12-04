# Verification status

This file says what has been checked, how, and what has not. It is written for the
owner, who needs a trustworthy picture without re-reading the history.

Status as of `main` at `820f87f` (2026-12-03).

## 0. Recent rounds: what each one changed and what is still unverified

Automated tests here are JUnit 4 run by hand with `javac` against the local Maven jars, because Maven was
blocked in the working session. The full suite passed (1,633 tests before the bank prompt round, plus the new
ones listed below). "Unverified" means no human has seen it on a running Paper, 1.8 or Folia server.
The last full run of all 251 test classes passed 1,656 tests (1,638 before round 5, which adds 18).

### Round 1: roles editor (`/f roles`)

- Changed: a leader-only permission grid (`RoleEditorMenu`), pure rules in `RolePermissionRules`, normalised
  permission names in `roles.yml`, plain-click only, click wiring tested through the real `MenuListener`.
- Automated: `RolePermissionRulesTest` and the role editor click tests.
- Unverified: the grid look on a 1.8 client, the label wrapping of long permission names, and a real leader toggling
  cells while a member watches read-only.

### Round 2: menu click hardening

- Changed: `Menu.plainClicksOnly()` opt-in. Upgrades, members, perks, buffs, quests and clan chest arrows act only on
  plain left and right clicks. Members and upgrades menus read the plugin through host seams and close on disband.
- Automated: `UpgradesMenuClickTest`, `MembersMenuClickTest`, `RoleEditorMenuClickTest`.
- Not automated: click tables for the personal bank and quests menus. They read the plugin singleton directly and
  have no host seam yet, so they are covered only by code review and by the live plan.
- Automated (perks): `PerksMenuClickTest` runs the perk shop through the real `MenuListener` with a `PerksMenu.Host`
  fake: plain clicks buy once, shift, double, number-key, middle and drop clicks are cancelled and buy nothing, a
  demoted, stale-clan, non-owner or disbanded viewer is refused, and disband closes the menu via `OpenMenus`. The
  in-flight purchase gate is `PerkService.PurchaseGate`, tested in `PerkServicePurchaseTest`, not in the menu test.
- Automated (buffs): `BuffsMenuClickTest` runs the buff shop through the real `MenuListener` with `BuffsMenu.Host` and
  `BuffItem.Host` fakes: plain clicks charge once and activate only after payment, two quick clicks charge once through
  the real `BankClickGate`, a failed charge activates nothing, a player with no clan is refused before any charge, and
  disband closes the menu. The buff shop has no rank gate by design, so there is no demoted-rank case to test.
- Unverified (both menus): a real shift-click, number-key and drop-click on a live server, and a real double charge
  attempt against Vault.
- Unverified: a real shift-click, number-key and drop-click on each menu on a live server.

### Round 3: personal bank gate

- Changed: the withdraw role is checked on percentage and specific-amount clicks; `BankClickGate` refuses a second
  in-flight move per player. Typed amounts (chat prompt, `/f deposit`, `/f withdraw`) now share one parser,
  `AmountParser`, which refuses NaN, Infinity, `5d`, `1e9`, signs, locale commas and text over 15 characters. The
  chat prompt is one-shot, can be cancelled with the word `cancel`, keeps the prompt open after a refused amount,
  and takes the line before clan routing, so a typed amount never reaches clan chat. The expiry notice fires only for
  the prompt it was scheduled for. (`BankPromptStateTest`, `AmountParserTest`, `ClanBankRulesTest` and
  `ClanBankOpsRefundTest`.)
- Unverified: the chat prompt on a live server; a quit or disband while a prompt is pending (the prompt is not
  cleared on quit; it ends at its 30 second window, which is the only guard); and the bank call still runs on the
  region thread through `FactionsWithdrawCommand` and `FactionsDepositCommand`, as `/f deposit` always has. The API
  javadoc asks for async or database threads only. Moving the chat path onto an async lane is declined this round
  because the messages in those commands are sent directly and would need a region hop.

### Round 4: title cache, reward triggers, login streak, compare and achievements

- Changed: `ClanTitleCache` evicts generation entries once no token is outstanding. Achievement rewards are evaluated
  after kills, level changes, claim fills, kicks and membership changes, on the server scheduler. The daily login
  streak is off by default. `/f compare` and `/f achievements` read pure report classes.
- Automated: `ClanTitleCacheTest`, `AchievementRewardsTest`, `AchievementEvaluationDebouncerTest`,
  `AchievementEvaluationTimerTest`, `FactionLifecycleKickTest`, `ClanCompareRulesTest`, `CompareReportTest`,
  `AchievementReportTest`, `LoginStreakRulesTest` and `PlayerLoginStreakDAOTest`.
- Unverified: titles appearing on a live nametag or chat line after a load on the database lane; the reward messages
  in Spanish on a real client; a login streak across a real midnight in the server timezone; and `/f compare` layout
  on a narrow chat window.

### Round 5: bank off the region thread, prompt cleanup, command fuzz

- Changed: `/f deposit`, `/f withdraw`, the chat amount prompt and the personal bank menu call `depositAsync` and
  `withdrawAsync` and reply by hopping back to the player (`BankMoveFlow`). The menu used to say "success" for every
  result; it now sends the real outcome. Deposit `CANCELLED` and `NO_VAULT` used to be silent and now get a line.
  A pending bank prompt is dropped on quit (`QuitCleanup`) and for every member when a clan is deleted or disbanded
  (`FactionLifecycleService`, shared cleanup table). The personal bank click checks are one pure policy
  (`BankClickPolicy`) read at click time.
- Automated: `BankMoveFlowTest` (controllable future and hop queue, reply once after the hop, not on the completing
  thread, refusals never say success), `QuitCleanupTest` (bank prompt in the order table), the disband cleanup test
  (`disbandDropsEveryMembersPendingBankPrompt`), `BankClickPolicyTest` (every combination in order, a revoked withdraw
  role refused on the next click, in-flight refusal), `FactionsCommandHostileFuzzTest` (below).
- Not covered by a test: the balance after a failed deposit (the economy layer keeps that rule, see
  `ClanBankOpsRefundTest`); perks, buffs and quests menus have no host seam yet, so their cancel-all-click and
  disband-closes behaviour is unverified here; the menu's own `MenuListener` wiring for the bank menu.
- Unverified on a running server: the async reply timing under Folia, and a real Vault balance after a failed move.

### Round 6: menu host seams, bank lockout, logged reflection failures

- Changed: `QuestsMenu`, `PersonalBankMenu` and `DepositWithdrawMenu` take a `Host` seam (live host by default). A
  quests click after leaving or disbanding a clan closes the menu. A bank move that throws before starting, or a failed
  balance read, reports the error line and releases the in-flight slot (it used to stay held until restart). The
  no-faction case closes the bank screens. `BukkitBorderRenderer` narrows its three `catch (Throwable)` blocks and logs
  each distinct failure once through `FailureLatch`. `PacketParticleUtil`, `Titles` and `RanksDAO` log their silent
  catches once; the rank table warns once per unknown rank name.
- Automated: `QuestsMenuClickTest`, `PersonalBankMenuClickTest` (plain, non-plain, in-flight gate, stale role, sync
  failure, disband close), `BukkitBorderRendererLatchTest` (500 failing ticks log once). Shared stand-ins in
  `MenuClickFakes`. Run with javac and JUnitCore against `~/.m2` jars, not Maven.
- Not covered: the `BukkitBorderRenderer.draw` path with a failing `Player` (the fallback reaches `ParticleUtil`, which
  touches packet and Bukkit internals, so the latch is tested directly); `RanksDAO` parsing has no test; the static
  catches run once per JVM and are not driven.
- Declined (left as they are): `DisbandDrain`, `EconomyThread`, `DatabaseExecutor` `catch (Throwable)` blocks pass the
  error to the returned future; `ChestSaveSequencer` passes it to a settle callback that logs it; `LifecycleSequence`
  passes it to an `onFailure` that every caller supplies; `ParticleUtil.resolve` and `SqlParameterBinder` use
  exceptions as expected fallbacks.
- Unverified on a live server: the quests and bank click feel for shift, number-key and drop clicks, and the border
  console output on a 1.8 and a 1.20 server.

### Argument fuzz (round 4)

- `HostileArgumentFuzzTest` runs hostile tokens (empty, 10k characters, unicode, `%s`, `{0}`, `&k`, newline, `null`,
  huge and negative numbers) through `ModernArguments`, `AmountParser` and the routing and completion helpers.
- Round 5 adds `FactionsCommandHostileFuzzTest`: every registered subcommand (`list` and `help` skipped) with 40
  hostile tokens in three positions, through `execute` and `tabComplete`, for console, a player without permission and
  a permitted player. Proxy senders, no singleton reads on the paths it reaches; it asserts no exception and bounded
  output. Commands that read the live clan table are not covered beyond what the proxy reaches.

## 1. What automated tests verify

- Clan achievement rewards and login streak (2026-12-04). javac with `--release 8` main and `--release 11` tests against
  the same ~/.m2 jars as below; JUnit 4.13.2, run through a small script in the session scratchpad. Passing:
  `ClanAchievementDAOTest` (5, SQLite: insert-if-absent, a 32-thread concurrent grant that yields exactly one grant,
  migration re-run), `AchievementRewardsTest` (9), `PlayerLoginStreakDAOTest` (4, SQLite: upsert, persistence across
  reopen, migration re-run), `LoginStreakRulesTest` (11: first login, same-day, next day, gap reset, cap, New York vs UTC
  day boundary, clock going back, zone fallback, money, command placeholders). Five classes, 36 tests, all passing.
  Not verified: the join path on a live server, Vault payouts, console commands, Folia thread hops, and the
  failing-first order (the rules, DAO and tests were written before the wiring, not committed red first). Maven
  was not run, because a hook blocks it here.

- Clan achievements (2026-12-04). Same javac classpath as below. `ClanAchievementRulesTest`: 9 tests, passing (red
  first: the rules class did not exist). The feature class `AchievementsFeature` reads kills, level and claims from the
  live plugin, so it is not unit tested. Not run on a live server.

- Clan compare and cleanup parity (2026-12-04). Maven is blocked by a hook in this environment, so each run used javac
  (`--release 8` main, `--release 11` tests) against ~/.m2 jars: spigot-api 1.20.1, bungeecord-chat 1.20, snakeyaml 2.2,
  Guava 33.8.0 with failureaccess 1.0.3, sqlite-jdbc 3.46.0.0, HikariCP 3.4.5, Jedis 5.2.0 with commons-pool2 2.12.1,
  adventure 4.17.0, VaultAPI 1.7, dynmap-api 3.3, PlaceholderAPI 2.11.5, ProtocolLib 5.3.0, packetevents 2.14.0, and
  JUnit 4.13.2. Full JUnitCore suite over all 219 `*Test` classes: 1442 passing before this change. New tests:
  `ProtectionMessageThrottleTest` (3), `FactionLifecycleServiceDisbandTest` (adds admin-delete vs disband cleanup table),
  `ClanCompareRulesTest` (7). Not run on a live server. Not verified: the ChatSpy quit path (`PlayerQuitListener`
  reads the plugin singleton directly), `/f compare` output in game, and Folia.

- /c routing, kill milestones, slow chat pruning and clan rename case (2026-12-04). javac with spigot-api 1.20.1 and
  snakeyaml 2.2 first, Guava 33.8.0, sqlite-jdbc 3.46.0.0, adventure-api 4.17.0 added at runtime for `MessageType`, and
  every ~/.m2 artifact at its newest version except Paper/Bukkit/Spigot server jars (they clash with spigot-api).
  JUnitCore: `FactionsCommandDispatchTest` (routing and tab completion), `ChatAliasRulesTest`, `KillMilestoneRulesTest`,
  `SlowChatFeatureTest`, `SlowChatRulesTest`, `FactionManagerTest`, `ChatSettingsTest`: 77 tests, all passing.
  `ClanLifecycleOpsRenameTest`: 3 tests, passing. Not run on a live server. Not verified: `ConfigServiceTest` and most
  of `SqliteStorageTest` fail on this classpath with `NoSuchMethodError` in snakeyaml (classpath only, not checked
  against a clean baseline). The rename's database write (`saveFactionToDatabase`) has no new SQLite test.

- Claim fill WorldGuard resolution (2026-12-04, PERFORMANCE 12.8). javac (sqlite-jdbc 3.46.0.0, spigot-api 1.20.1 first,
  Guava 33.8.0 and failureaccess 1.0.3 first at runtime), JUnitCore: `OverlapMemoTest`, `ClaimFillRulesTest`,
  `ProjectileProtectionListenerTest`, 28 tests, all passing. Not run on a live server; WorldGuard was a fake hook.

- Projectile hit region seam (2026-12-04, PERFORMANCE 12.7). javac (same classpath) plus JUnitCore:
  `ProjectileProtectionListenerTest`, 14 tests, all passing (3 new: foreign hits never read material). Not run on Folia.

- Blocking cancellable dispatch review (2026-12-04, PERFORMANCE section 13). No new unit test: the change is a thread hop
  in `FactionsSetHomeCommand`. Compiled with javac (`-sourcepath`, same classpath as above); not run in game. The
  verdicts for the 11 sites come from reading callers, not from a run.

- Upgrade preview and join payout off Vault (2026-12-04, PERFORMANCE section 12.6). Compiled with `javac --release 17`
  (`-sourcepath`, pinned spigot-api 1.20.1, Guava 33.8, sqlite-jdbc 3.54.1) against `~/.m2`; `mvn` blocked. Ran with
  JUnit 4 (`JUnitCore`), 35 tests, all passing: `AsyncStepChainTest` (4), `PreviewGateTest` (4), `UpgradePurchaseFlowTest`
  (10), `UpgradesServiceTest` (the rest). Not run: the menu and the join payout end to end (they need Bukkit and Vault),
  any live or Folia server.

- Purchase chain, bank API and cancellable dispatch (2026-12-04, PERFORMANCE section 12). Compiled with `javac --release 17`
  over all of `src/main/java` against `~/.m2` jars; `mvn` blocked. Ran with JUnit 4 (`JUnitCore`), 76 tests, all passing:
  `UpgradePurchaseFlowTest` (10), `EventDispatcherAsyncTest` (5), `ClanBankOffloadTest` (3), `UpgradesServiceTest`,
  `EconomyThreadTest`, `PerkServicePurchaseTest`, `CreationFeeLedgerTest`, `VaultBankEconomyHopTest`,
  `ClanBankOpsRefundTest`. Not run: the full suite, any live or Folia server, a real Vault provider. Folia claims in
  section 12.4 are from the code, not a Folia run.

- Disband refund, counter race and hop composition (2026-12-04, PERFORMANCE sections 9 and 10). Same javac and JUnit
  setup as above; `mvn` blocked. Passed: `CounterUpsertSqliteTest` (3 with the lock; 2 of 3 fail with the lock removed,
  recorded in the test history), `CreationFeeRefundHopTest` (5), `EconomyHopCompositionTest` (1, prints hops 2000, waiting
  share 83.7 percent), and the 67 tests that touch the changed classes (`FactionsDisbandCommandTest`,
  `FactionsWhoCommandTest`, `InactiveMemberTaskTest`, `ClanEventScoringTest`, `ClanEventsTest`, `CreationFeeLedgerTest`,
  `CreationFeeRulesTest`, `SoftDependencyIsolationTest`, and others). Not run: about 15 test classes that need jars
  missing from the javac classpath, and the Maven gate. Not verified in a live server or on Folia.

- Thread-safety unit (2026-12-04, PERFORMANCE section 9). Ran with javac against `~/.m2` (Maven was blocked by the
  sandbox hook), then JUnit 4 directly. Passed: `EconomyThreadTest` (5), `VaultBankEconomyHopTest` (4),
  `MembersMenuNameTest` (6), `ClanBankOpsRefundTest`, `CounterUpsertSqliteTest` (2, SQLite file, four writer
  connections). Full run: all 190 test classes under `src/test/java` with JUnit 4 on a javac build: **1286 tests, OK**
  (classpath: pinned Spigot 1.20.1, Vault 1.7, snakeyaml 2.2, guava 33.8, gson 2.11, bungeecord-chat 1.8). Not run under
  Maven, and no live Paper or Folia server was started.

- Test inventory: **740** tests in 108 classes under `src/test/java`.
- Test run status: `mvn -o clean install` on 2026-12-03 ran **740 tests with 0 failures, 0 errors, 0 skipped** and ended in BUILD SUCCESS. That run predates the permission and config-registry changes below.
- Bank, protection, combat and teleport rules (branch `worktree-agent-a2fef2563c37b8525`, merged with `main`):
  - Run status: `mvn` was hook-blocked in this session, so everything was compiled with `javac --release 8` and run with
    `JUnitCore` (`~/.m2` jars, `junit` 4.13.2 and `snakeyaml` 2.2 and `guava` 33.8.0 placed first). All main sources and
    the whole test tree compiled, except `FactionsCommandTest`, which needs a different spigot version than the one on
    the flattened classpath. Full run: **950 tests, 28 failures**, all environmental: HikariCP and sqlite-jdbc driver
    initialisation in `SqlIndexesTest`, `SqlTablePrefixTest`, `FactionLifecycleCommitDeleteSqliteTest`,
    `FactionLifecycleServiceDisbandTest` and two `TickThreadGuardTest` cases. Every new or changed test class passed:
    `ClanBankRulesTest`, `FactionBalanceChangeTest`, `ProtectionRulesTest` (18), `TeleportWarmupsTest` (6),
    `ClanCombatRulesTest` (3), `FriendlyFireRulesTest` (5), `FactionBankConcurrencyTest`. Not an authoritative Maven run.
  - Not covered by a unit test: the Bukkit event wiring (`ChunkProtectionListener`, `PlayerMoveListener.onPlayerDamage`,
    `TeleportScheduler` scheduling on the entity thread, `ClanCombatOps.addDeath`/`addKill` with live `FactionPlayer`
    objects), the `ClanBankOps` economy refund path (static `MineClans` lookups), and the teleport performed on the entity
    thread. These were checked by reading the code only.
  - Known, not fixed: a member whose `FactionPlayer` is not in the cache yet is denied building in their own claim until
    the preload finishes (`ChunkProtectionListener.getPlayerFactionId`). The protection policy has no ally, truce or war
    or raid relaxation; every non-clan relation is denied, and `ProtectionRulesTest` pins that as the current policy.
  - Cooldowns are not in `TeleportScheduler`; they live in the home and warp features and were not part of this pass.
- Protection grants, cold-cache notice, kill tally and bank refunds (worktree `agent-a29425e0fb7a884ea`):
  - Run status: `mvn` was hook-blocked again. Everything was compiled with `javac --release 8` and run with
    `JUnitCore` through a scratch script. Full suite: **955 tests, 81 failures**, the same set as the unmodified
    baseline (Bukkit `Material` static init, sqlite and Hikari setup). No new failure. Not an authoritative Maven run.
  - New tests: `ProtectionRulesTest` (29, every grant cell), `ConfigValidatorTest` protection cases,
    `KillAndDeathTallyTest` (6), `ClanBankOpsRefundTest` (5).
  - Failing-first: `KillAndDeathTallyTest.clanKillIsNotCountedTwiceWhenTheVictimIsAlreadyRecorded` failed on the
    old check-then-add code and passes now. `ClanBankOpsRefundTest` covers the refund logging and the null Vault
    response path.
  - Not covered: `FactionPlayer` deaths are only tested through the setter and `addPower` clamp, because
    `FactionPlayerManager.addDeath` and `ClanCombatOps` need a database or a plugin context. The live Vault economy
    and the real logger are not exercised by a server run. The preload fix is covered only as a pure decision.
  - Known and still open: the Bukkit event wiring (`ChunkProtectionListener`) is not run against a live server. Ender
    chests count as interact, not container.
- Permission and config hygiene (this change set, branch `worktree-agent-a6a88c37c6fcbbced`):
  - `PermissionDeclarationTest` (4 tests plus a parser test) scans `src/main/java` for `"mineclans.` literals and parses `plugin.yml` by line. It checks that every literal is declared, every declared node is referenced (or a wildcard whose children are checked), and that `mineclans.*`, `mineclans.admin.*` and `mineclans.admin` grant exactly the nodes they should.
  - `PermissionNodesTest` covers the multiplier bug fix (`2.0` must build `mineclans.power-multiplier.2`).
  - `DeprecatedConfigKeysTest` uses temp YAML files: it reports only retired keys still present, produces one warning message per file, returns nothing for a clean file, and never writes the file.
  - Purchase leak, preload guards, war hand-off, quest flush and disband seam (this change set, worktree
    `agent-af78463e79f8d2805`): `PerkServicePurchaseTest` (9), `PreloadGuardReleaseTest` (4),
    `SettlementGuardReleaseTest` (3), `FactionLifecycleServiceDisbandTest` (3). **19 tests pass (9 + 4 + 3 + 3)** under
    `javac` plus `JUnitCore`, with `paper-api` 1.20.6 and `guava` 32.1.2 first on the classpath (Bukkit API
    classes needed for the `Player.Spigot` and `getMinHeight` symbols). Maven was blocked by a hook, so this is not an
    authoritative run. Caveats: the purchase and preload fixes were verified by reasoning and a passing run, not by
    confirming each new test fails against the pre-fix code (the purchase test was first red only by compile error,
    since `submitPurchase` did not exist). `QuestService.flush`, `WarService.resolve` and `FactionManager` preloads have
    no end-to-end test; only the extracted helpers are covered. Creation-fee refunds are not covered (see CHANGELOG).
  - Run status: **`mvn` was blocked by a hook in this session**, so the tests were compiled with `javac` against jars in `~/.m2` (spigot-api 1.21.11, snakeyaml 2.7, guava 33.8.0, junit 4.13.2) and run with `JUnitCore`. Result: **25 of 25 passed** for `PermissionDeclarationTest`, `DeprecatedConfigKeysTest`, `PermissionNodesTest` and `ConfigMergerTest`. This is not an authoritative Maven run. The full suite and `mvn -o clean install` still need to run on the owner's machine.
  - Main sources changed: `MineClans.java`, `models/FactionPlayer.java`, `services/ConfigService.java` and two new classes. `javac` on those files reported no error in them, but it stopped at missing optional soft-dependency packages (Vault, PacketEvents, Dynmap, Jedis and others), so full compilation was not proven.
- What the unit tests cover (by name and by commit message; read the test code before
  relying on any single item):
  - Startup ordering and failure handling: `LifecycleSequenceTest`,
    `SoftDependencyIsolationTest` (startup classes load with soft-dependency packages
    hidden).
  - SQL and storage: `SqliteStorageTest`, `SqlTablePrefixTest`, `DatabaseExecutorTest`,
    hot-path index tests, `ClaimedChunksPersistenceTest`.
  - Commands and text: `CatalogUsageTest`, `FactionsCommandDispatchTest`, chat
    routing and `plugin.yml` alias parity, `ReadmeConfigTableTest`, catalog bracket
    balance, language and colour tests.
  - Config: config merger tests, `FeatureSyncTest`, validator tests.
  - Holograms: `HologramServiceTest` (placement maths, clamping).
  - Claims, chests, upgrades, refunds, war settlement, bank, clan API and events.
- What the unit tests do **not** cover: a real Bukkit or Folia server, real packets
  reaching a client, real Dynmap, DecentHolograms, FancyHolograms, PacketEvents or
  ProtocolLib rendering, real MySQL or Redis servers, client-side sounds, and the
  look and feel of menus.

### 1a. Concurrency, benefits and perk settlement (branch worktree-agent-ab5577f2538a8021f)

- Run status: `mvn` was blocked by a hook in this session. Tests were compiled with `javac` over all of `src/main/java`
  plus the named test classes, against every jar in `~/.m2` except the stale `MineClans-1.2.1.jar` (guava 33.8.0 and
  junit 4.13.2 first on the classpath), and run with `JUnitCore`. This is not an authoritative Maven run.
- Passed: `EventObjectiveConcurrencyTest` (2, failed on the old code with lost updates), `EventObjectiveTest`,
  `ClanEventScoringTest`, `EventTimingTest`, `FactionBenefitsManagerTest` (10), `PerkServicePurchaseTest` (6),
  `PerkRulesTest`, `DisbandDrainTest`, `DisbandTombstonesTest`, `ClaimReleaseListenerTest`,
  `ClaimedChunksPersistenceTest`. Final combined run of the related suites: 54 tests OK.
- Get-then-put sweep: `rg` over `services`, `managers`, `events` and `quests` found one real race (`EventObjective`).
  Other hits (`QuestService.addProgress`, `ClanLevelService` `factions.put`) are idempotent or already run under
  `synchronized (progress)`; `FactionsListCommand` uses a local map.
- Not covered: `FactionLifecycleService` create and disband. Skipped: `commitDelete` and `forgetMainThreadClanState`
  read `MineClans.getInstance()` (tombstones, `runSync`, tag/welcome/war/claim-flag services), the constructor builds
  `DisbandDrain` from the singleton, and the create fee path is not in this class. Making it testable is a rewrite of
  the service's wiring, so it was not done here. `DisbandDrainTest` and `DisbandTombstonesTest` cover the drain
  and tombstone primitives. `FactionBenefitsManager`
  rank levels, stacking and caps do not exist in this class; it only decides eligibility and tracks chunks.
- Not covered: `PerkService.purchase` itself (the Bukkit player, plugin and database-thread wiring). Its seam is
  `settlePurchase` and `PurchaseGate`.
- Known open item: if `plugin.getDatabaseExecutor().run` throws synchronously (executor rejected), `buying.leave`
  never runs and that clan cannot buy a perk until restart. Not fixed here; needs a failing test with a rejecting executor.

## 2. What has never been verified in a running server

Nothing below has been checked on a running Minecraft server with a real client. The
checklists in section 3 are how to check each one. Until a checklist passes, treat
the feature as unverified.

| # | Item | Why it is unverified |
| --- | --- | --- |
| 1 | Claim border particles (packet-based, `border-effects.yml`) | Unit tests cover the logic, not what a client shows. |
| 2 | Holograms: backends and text | No DecentHolograms, FancyHolograms or PacketEvents run has been seen. |
| 3 | Hologram placement (`height-offset`, `max-vertical-distance`, `max-horizontal-distance`) | Maths is tested; the result in-world is not. |
| 4 | Sounds per Minecraft version | `version-safe sounds` is a fallback path; each version's names have not been heard. |
| 5 | Upgrade menu look and behaviour | Menu code is tested; the layout and click feel are not. |
| 6 | Chest pagination feel | Paging logic is tested; the click response and page order in play are not. |
| 7 | Redis cross-server (clans, homes, buffs, claim broadcasts) | No two-server run with a real Redis. |
| 8 | MySQL migrations, including the `setting_key` VARCHAR widening | SQLite is tested; MySQL migrations run only against a test MySQL, not verified. |
| 9 | Folia region behaviour | `FoliaScheduler` provider is code; no Folia server has run it. |
| 10 | Startup stage order and optional-stage logging | Unit tests check the sequence; the real `onEnable` on a server has not been observed. |
| 11 | PacketEvents features (member glow, hologram backend) | Glow and holograms need the real library and a client. |
| 12 | Dynmap marker cleanup on disable and marker recreation on start | Code calls `cleanup()`; the web map result has not been checked. |
| 13 | BlueMap claim markers (`bluemap.yml`, reflection only) | Never run against BlueMap. The BlueMap API class and method names are written from the BlueMap API docs without a jar to compile or run against; only the marker id, bounds, colour and set-id maths are unit tested. |

## 3. Manual test checklists (about 30 minutes total)

Use a fresh test server (Paper 1.20.1 or the version you run in production) with the
jar from `mvn -o clean install`. Do not test on a production world. Make a backup before
starting.

Prepare once (about 5 minutes):

1. Copy the built jar to `plugins/`. Start the server. Let it finish starting.
2. Open the console. Confirm the startup stage lines appear in order (see item 10).
3. Make two test accounts (or use a second client). Call them `Alpha` and `Beta`.
4. Create a clan with `Alpha` (`/f create TestClan`). Claim one chunk (`/f claim`).

### Item 1: Claim border particles (about 3 minutes)

1. `Alpha` stands on the claimed chunk border. Look at the border from outside.
2. Expected: particles visible along the claim edge, colour matches the clan style.
3. Toggle `/f map` (or the particle option) off, then on. Expected: particles stop, then
   come back.
4. Move `Beta` in and out of the chunk. Expected: no client errors in the log.
5. Record: did particles appear, and at the expected edge? Yes or no, with a
   screenshot.

### Item 2 and 3: Holograms and placement (about 7 minutes)

1. Edit `plugins/MineClans/holograms.yml`: set `enabled: true`, `show-on-claim-enter: true`.
   Run `/f reload`.
2. Stand in the claimed chunk, then leave and re-enter (wait longer than
   `throttle-seconds`, 5 s by default). Expected: a hologram with the clan name,
   members and power appears.
3. Check placement. Stand at ground level in the middle of the chunk. The hologram
   should sit about 1 block above your eyes (`height-offset: 1.0`). Measure with F3 (the
   Y coordinate of your eyes is about Y + 1.62).
4. Walk to a corner of the chunk. The hologram should move to the chunk centre and
   not be more than 12 blocks away (`max-horizontal-distance`).
5. Set `height-offset: 20` and `/f reload`. Expected: the hologram is clamped to
   6 blocks above eye level (`max-vertical-distance`).
6. Try each backend: install DecentHolograms, then FancyHolograms, then only PacketEvents.
   Note which one shows. Expected: the preferred backend is used.
7. Disband the clan. Expected: the hologram disappears.

### Item 4: Sounds per version (about 3 minutes)

1. Open `sounds.yml`. Pick three events (claim enter, clan join, upgrade purchase).
2. Trigger each on the test server. Expected: a sound plays, and the console has no
   `Unknown sound` error.
3. If you run more than one Minecraft version, repeat on each. Record the version and
   which sounds were silent.

### Item 5: Upgrade menu look (about 4 minutes)

1. Open `/f upgrades` (or the upgrades menu command in `menus.yml`).
2. Check: titles are readable, no empty slots that should show an item, lore lines are
   not cut off, colours are right, and the Spanish text (set your client to `es_es`)
   has no raw catalog keys showing (a key path such as `menu.upgrades.title` in place of text).
3. Click an upgrade you can afford. Expected: the charge happens once, the level goes up,
   and the menu refreshes.
4. Click an upgrade you cannot afford. Expected: a clear message, no charge.
5. Record: screenshot of the menu, and any key that showed raw.

### Item 6: Chest pagination (about 3 minutes)

1. Put items in the clan chest until it has more than one page (`/f chest`).
2. Use the next and previous buttons. Expected: each page shows the right items, no
   item is shown twice, and no item is lost.
3. Close the chest and reopen it. Expected: the same page content is shown.
4. Rapid-click next several times. Expected: no duplicated items or errors in the console.

### Item 7: Redis cross-server (about 5 minutes; needs a Redis server)

1. Run a Redis server reachable from both test servers. Set `redis.yml`
   (`enabled: true`, same `host`, `port`, `channel`) on both.
2. Start both. Check the console for the Redis connection line on each.
3. On server A, set a clan home (`/f sethome`). On server B, run `/f home`. Expected:
   B teleports to the home that was set on A (or shows the cross-server message if the
   setting is for the other server).
4. On server A, claim a chunk. Expected: server B shows the claim within a second.
5. Stop Redis. Expected: each server logs one warning and keeps running; no tick lag.
6. Record: which steps passed, with the console lines.

### Item 8: MySQL migrations (about 5 minutes; needs a MySQL server)

Back up the test database first.

1. Start with an old database (or a database created by the previous release).
2. Set `database.yml` to `MYSQL` and fill the `mysql.*` keys. Start the server.
3. Check the console for `Migration` lines. Expected: no `Migration failed`, and the
   backup tables listed in `docs/OPERATIONS.md` appear only where documented.
4. Check the `_features` table: `SHOW COLUMNS FROM <prefix>_features LIKE 'setting_key';`
   Expected: `varchar(64)`.
5. Ban a player-id-keyed entry (or mute by UUID). Expected: the write succeeds (it
   failed with `VARCHAR(24)` before the widening).
6. Stop the server. Keep the database for the next steps.

### Item 9: Folia region behaviour (about 3 minutes; needs a Folia server)

1. Start the plugin on Folia. Check the console for scheduler errors. Expected: none.
2. Make a claim near a region boundary and walk across it. Expected: no thread
   errors (`Accessing ... off thread` or `Region` exceptions).
3. Run `/f home` from two regions at once. Expected: both teleport without error.
4. Buy a paid buff from the buff menu on a player in a different region than the global thread. Expected: the buff
   activates once, the price is taken once, and the click does not stall the region (watch the tick time while the
   Vault call runs). A player with too little money gets the `no_money` message on their own region.
5. Open the personal bank menu and click a deposit and a withdraw percentage. Expected: the balance is read, the clan
   bank moves money, and the success message appears on the player's region without a thread error.
6. Create a clan with the creation fee on (`enabled: true` and a `cost` above 0 in `creation-fee.yml`). Expected: the fee is charged
   before the clan appears, the settlement line (`fee-charged` or `fee-returned`) shows before the outcome title, and
   no `Accessing ... off thread` error appears in the console.
7. Finish a clan event with a positive `deposit` and a winner on a region other than the global thread. Expected: the
   winners are paid once, and the console has no warning from `MineClans could not pay the event reward`.
8. Shut down the server with a player holding a faction chest open in another region. Expected: no thread error, and
   the chest contents are saved. The inventory may stay open until quit; Bukkit closes it then.
9. Run `/f reload` with a clan menu open on each region. Expected: each menu closes on its own region, and no
   `Accessing ... off thread` error appears.
10. Disband a clan with members in several regions. Expected: each member's open clan menu closes on that member's
    region; the owner's refund (if `refund-on-disband` is on) lands once.

Not yet changed for Folia (still blocks a region thread, see `docs/PERFORMANCE.md` section 11): the upgrade purchase in
`UpgradesService` (wallet and bank calls run during the click). Watch the tick time when buying an upgrade with a
wallet on a busy region.

### Item 10: Startup stage order (about 2 minutes)

1. Start the server with a clean `plugins/MineClans` folder.
2. In the console, find the stage lines in this order: `config`, `services-core`,
   `database`, `hooks`, `services`, `tasks`, `listeners`, `commands`,
   `hooks-placeholders`, `feature-sync`, `hooks-economy`, `self-check`.
3. Break the database on purpose (wrong MySQL password). Start again. Expected:
   startup stops at `database` as a required failure, the plugin disables, and
   `onDisable` runs for the stages that started.
4. Restore the database. Remove PlaceholderAPI. Start again. Expected: an optional
   stage is logged and startup finishes, with `self-check` listing the missing piece.

### Item 11: PacketEvents features (about 3 minutes)

1. Install PacketEvents and ProtocolLib as the server allows. Set `glow.yml`
   `enabled: true`.
2. Put two members in the clan. Expected: each member glows to the other.
3. Remove PacketEvents. Restart. Expected: no glow, and a single warning from
   `BorderService`, not one per member.

### Item 12: Dynmap markers (about 2 minutes; needs Dynmap)

1. With Dynmap installed, claim a chunk. Open the Dynmap web map. Expected: the claim
   area and the clan marker are visible with the clan info.
2. Stop the server. Start it again. Expected: the markers return.
3. Stop the server with Dynmap removed. Expected: the marker set is removed when the
   plugin disables (`DynmapIntegration.cleanup()`), and no leftover marker set appears
   when Dynmap is installed again.

### Item 13: BlueMap markers (about 5 minutes; needs BlueMap, opt-in)

Setup: install BlueMap, set `enabled: true` in `bluemap.yml`, restart.

1. Start with BlueMap missing. Expected: one warning "BlueMap integration is off: the BlueMap plugin is not
   installed", and no other BlueMap warning.
2. With BlueMap installed and `enabled: false`: no warning, no marker sets appear in BlueMap.
3. With `enabled: true`, claim a chunk in each of two clans. Open the BlueMap web map after the next
   render. Expected: a flat coloured square over each claimed chunk, and two different colours for two clans.
   Clicking a square shows the clan name.
4. Unclaim a chunk. After the next render it disappears. Claim a row of chunks quickly: they appear together
   (debounce, about 2 seconds).
5. Run `/f reload` and restart BlueMap. Expected: every claim is back, with no duplicate squares.
6. Disable MineClans with BlueMap running. Expected: the `mineclans_claims_<world>` marker sets are gone
   (`BlueMapIntegration.cleanup()`), and the map shows no MineClans areas.
7. Check the server log for "BlueMap marker update failed". Expected: none. One such line is a real bug
   to report, with the BlueMap version and the stack trace.

Record the BlueMap version and whether the reflection names (`BlueMapAPI.onEnable`, `getWorld`, `getMaps`,
`getMarkerSets`, `ShapeMarker`, `MarkerSet`, `Shape.createRect`, `Color`) matched.

### Item 14: /f stuck (about 3 minutes)

Setup: `stuck.yml` has `cooldown-seconds: 300`. Use a second account to wedge you inside blocks (a block over
your head and one at your feet), or stand in a one-block gap.

1. Stand wedged and run `/f stuck`. Expected: you are moved to the nearest safe ground, and the message
   "teleported" shows.
2. Run `/f stuck` again straight away. Expected: the cooldown message with about 300 seconds left, and no move.
3. Wait out the cooldown in open ground and run `/f stuck`. Expected: the "none" message, and you do not move.

### Item 19: Claim alerts (about 4 minutes; two accounts, one clan member online, one outsider)

Setup: `claim-alerts.yml` has `cooldown-seconds: 60` and `moderators-only: false`. The clan owns a claim. The
outsider has no clan or is in an enemy clan.

1. The outsider breaks a block inside the claim. Expected: the outsider is stopped, and the online member sees
   "[Claim alert] ... was stopped from changing blocks in your claim at X, Z" with the right coordinates.
2. The outsider breaks another block at once. Expected: no second raid line for about 60 seconds.
3. The outsider walks from wilderness into the claim. Expected: a "walked into your claim" line for the member,
   after the cooldown has passed since step 1.
4. A same-clan member walks in or out of the claim. Expected: no intrusion line.
5. Set `moderators-only: true` and `/f reload`. Expected: a plain member gets no alert; a moderator does.

### Item 15: Clan creation fee charge and refund (about 5 minutes; needs Vault and an economy plugin)

Setup: `creation-fee.yml` with `enabled: true`, `cost: 1000.0`, `refund-on-disband: true`. Restart.

1. Balance 1500. Run `/f create <name>`. Expected: the clan exists, the balance is 500, and the fee message shows.
2. Balance 500. Run `/f create <other name>`. Expected: no clan is created and the balance stays 500. The
   denial message is shown.
3. With the first clan, run `/f disband`. Expected: the "refunded" message for 1000, and the balance returns to
   1500.
4. Set `refund-on-disband: false`, restart, create and disband a clan. Expected: no refund message, and the
   balance stays down by 1000.
5. Set `enabled: false`, restart, create a clan. Expected: no charge.

### Item 16: Ally and truce grants in protection.yml (about 6 minutes; needs two clans, one an ally)

Setup: in the owner's `protection.yml` set `ally.container-access: true` and `truce.build: false`, leave the other
switches false, restart. Use three accounts: an ally member, a truce member, and an enemy.

1. Ally right-clicks a chest inside your claim. Expected: the chest opens.
2. Ally breaks a block inside your claim. Expected: the break is denied, with the denial message.
3. Ally right-clicks a lever or door in your claim. Expected: denied, because `ally.interact` is false.
4. Truce member places a block inside your claim. Expected: denied, because `truce.build` is false.
5. Enemy opens the same chest. Expected: denied, whatever the grants say.
6. After a denied chest open, the chest must not flash open on the client. Expected: the chest stays shut in the
   denied player's view (the block is re-sent).
7. Set `ally.container-access: false`, restart, and repeat step 1. Expected: denied.

### Item 17: Ender chest switch (about 2 minutes)

Setup: `protection.yml` has `ender-chest-in-foreign-claims: true` (default). An enemy clan member stands in your
claim.

1. The enemy right-clicks an ender chest inside your claim. Expected: the ender chest opens.
2. The enemy breaks the ender chest inside your claim. Expected: denied. Ender chests keep the normal rules for
   breaking and placing.
3. Set the switch to `false`, restart, and repeat step 1. Expected: denied, and the chest stays shut.
4. Record whether `/f reload` applies the switch without a restart. The code re-reads it on reload, so the
   result should match the code. A mismatch is a bug to report.

### Item 18: Power loss on death with Redis (about 8 minutes; needs two servers sharing one Redis)

Setup: `redis.yml` enabled on both servers, both pointing at the same Redis. `power.yml` has
`power-loss-on-death: 1` on both. Find a clan with power 5 or more.

1. Note the clan's total power on server A and on server B (`/f info` on each).
2. Die on server A. Expected: the player's power drops by 1 on A, and within a few seconds the clan total is
   one lower on both A and B.
3. Die again on server B. Expected: one more point off, shown on both servers. No double loss, so the total drops
   by exactly 1 per death.
4. Set `power-loss-on-death: 0`, restart, and die. Expected: no power is lost on either server.
5. Stop Redis, die on A, then start Redis. Expected: A keeps working and shows its own change. Record what B
   shows after Redis returns; a mismatch is a bug to report with both `/f info` outputs.

### Item 13b: BlueMap after the listener seam change

The protection and move listeners were refactored behind seams (no behaviour change intended). Repeat items 3
and 4 of Item 13 after claiming and releasing a chunk in the same session. Expected: the marker updates as before,
and the server log has no error from `ChunkProtectionListener` or `PlayerMoveListener`.

### Item 20: Claim trust (about 6 minutes; two accounts in a clan, one outsider, one enemy)

Setup: `trust.yml` has `enabled: true`, `max-trusted-per-clan: 25`, and the default actions (build, break,
interact). A clan moderator owns a claim. The outsider is clanless, the enemy is in a clan at war with yours.

1. Moderator runs `/f trust <outsider>`. Expected: the "trusted" message. `/f trusted` lists the outsider.
2. Outsider breaks and places a block inside the claim. Expected: both allowed. Right-click a chest. Expected:
   denied, because `container-access` is off.
3. Moderator runs `/f trust <enemy>`. Expected: refused with the enemy message, and the enemy is not in the list.
4. Moderator runs `/f untrust <outsider>` and the outsider breaks a block again. Expected: denied.
5. Trust the outsider again, then have the outsider join a clan. Expected: the trust row is gone, so `/f trusted`
   no longer lists the outsider and the outsider is denied in the old claim.
6. Disband the clan. Expected: `/f trusted` is empty for the old clan after a restart.
7. Right after a restart, have the outsider act inside the claim within a second. Expected: a loading denial
   message the first time, then the normal result. The event thread must never stall.

### Item 21: Claim fill (about 4 minutes; one clan leader, open and walled ground)

Setup: `claims.yml` has `fill-max-chunks: 25`. The clan leader has free claim power.

1. Stand in a 3x3 area walled by claimed chunks of another clan, with the walls closed. Run `/f claim fill`.
   Expected: the 9 chunks are claimed and the "fill-done" message shows the count.
2. Stand on open ground. Run `/f claim fill`. Expected: refused as open ground, nothing claimed.
3. Stand inside a claimed chunk. Expected: refused, because the start chunk is not free.
4. Set `fill-max-chunks: 4` and `/f reload`, then repeat step 1 with a 3x3 pocket. Expected: refused as too large.
5. Check that the claim count rose by exactly the number of chunks reported, and that `/f unclaim` on one filled chunk
   still works.

### Item 22: Projectile and lectern protection (about 5 minutes; one clan member, one outsider; 1.14+ for the lectern)

Setup: a claim containing a stone button, a wooden pressure plate and a lectern with a book. `protection.yml` has
`projectile-interact: true` and `lectern: true`.

1. As the outsider, shoot an arrow at the button, then at the plate. Expect: the button does not press and the arrow
   disappears. If the button still presses on your version, record the version here; that is the known risk.
2. As a clan member, shoot the same button. Expect it presses.
3. As the outsider, take the book from the lectern. Expect: denied, the book stays, and the book screen does not
   stay open. As a member, taking it works.
4. Set `projectile-interact: false` and `/f reload`. Expect the outsider's arrow now presses the button.
5. Dispenser, inside the claim: put a dispenser holding arrows beside the button, facing it, and power it with a lever.
   Expect: the button presses, because the dispenser shares the claim's owner. Record the server version.
6. Dispenser, outside the claim: the same setup just outside the claim border, facing the claimed button. Expect: the
   button does not press and the arrow disappears. Then aim the same dispenser at an unclaimed plate. Expect: it presses.
7. Set `projectile-interact: false` and `/f reload`. Expect the outside dispenser now presses the claimed button.

## 4. How to record a result

For each checklist, write one line in the owner's notes:

`<item number> <date> <server version> <PASS|FAIL|PARTIAL> <screenshot or console line>`

A PASS needs the observed result from the checklist, not only the absence of errors.
Anything that fails goes back into the issue tracker with the screenshot and the
console excerpt.

## Creation fee, commit-delete and gap pass (2026-12-03)

- Not an authoritative Maven run. `mvn` is blocked by a context-mode hook in this session (the hook asks for
  `ctx_execute`, which this pass is told not to use). Ran JUnit 4 with `javac` directly, with jars taken from the
  local Maven repository and the soft-dependency jars added: packetevents, ProtocolLib, PlaceholderAPI, dynmap,
  bungeecord-chat, guava, slf4j, pool2, gson, adventure). The local `~/.m2` `MineClans-1.2.1.jar` was not used.
  The javac log still reports one error in an unrelated file (`PacketEventsBackend`: `Examinable` from a jar not
  on the local path). The test classes compiled and ran. Run `mvn -o -q test` before trusting these.
- Test results from that run: 62 tests in the touched classes pass (`CreationFeeLedgerTest` 14,
  `CreationFeeRulesTest` 8, `FactionLifecycleCommitDeleteSqliteTest` 3, `ClanDataPurgeTest` 2,
  `FactionLifecycleServiceDisbandTest` 3, `EventObjectiveProgressTest` 7, `EventObjectiveTest` (existing),
  `ClanEventScoringTest` (existing), `WebhookQuoteTest` 6, `NumberUtilTest` 5).
- Red first, then fixed: `CreationFeeLedgerTest.refundIsPaidOnlyOnceEvenIfDisbandRunsAgain` failed on the ported
  logic (no marker) and passes after `claimRefund` wrote the `refunded` marker. `EventObjectiveProgressTest`
  failed three times (overflow to 15 bars of 10, 150%, 0% for a zero target) and passes after the clamp.
  `NumberUtilTest.powerKeepsOneDecimal` and `scoreKeepsOneDecimal` failed with "12" for 12.7 and pass after the
  double division.
- Found by review, no red test: the fee went to the disbanding leader instead of the owner (fixed in
  `FactionsDisbandCommand`, decision in `CreationFeeLedger.refundRecipient`); a failed payback was silent (now
  `Settlement.RETURN_FAILED` and a severe log). Stray duplicate Javadoc removed from `FactionsCreateCommand`.
- Fee rules now live in `CreationFeeLedger` (Economy and Store interfaces). `CreationFeeService` supplies the Vault
  and clan-feature adapters, so no test needs a server.
- Still untested: `ChunkProtectionListener`, `MineClansPlaceholder`, `ClanCombatOps`, `ClanBankOps` (withdraw and
  deposit rollback, reads `MineClans.getInstance()` for the tombstone check), `ClanClaimOps`, `ActiveBuff`,
  `TeleportScheduler`, `ClanEvent.finish` (Bukkit broadcasts), `FactionsCreateCommand` and `FactionsDisbandCommand`
  message flow (Bukkit `Player`), `Materials`, `NameUtil`, `FactionLifecycleService` seam is covered only for commit.
  The creation fee path through `FactionsCreateCommand` (charge, create, settle) is not exercised end to end.

## Untested-decision pass: events and perks (2026-12-03)

- Ran with `javac` and JUnit 4 directly, not Maven: the `mvn` command is blocked by a hook in this session, so
  this is not an authoritative Maven run. Compiled with `-proc:none` and a classpath from the local Maven
  repository. Result: 24 tests in 4 classes pass (`EventTimingTest`, `EventObjectiveTest`,
  `ClanEventScoringTest`, `PerkRulesTest`). Run `mvn -o -q test` before trusting these.
- Red-first evidence: `EventTimingTest.largeIntervalDoesNotOverflowIntMath` failed on the old `int` math, and
  `PerkRulesTest.failedLoadMustNotRetriggerPurchase` failed while the retry gate ignored the load result.
- Still untested: `FactionBenefitsManager` (constructor calls `MineClans.getInstance()`),
  `FactionLifecycleService` (creation fee refund and disband sequencing need Bukkit and database fakes), and
  the finish path of `ClanEvent` (reward and title code runs only when an event is active and Bukkit is up).

## Reload, claims and relations pass (2026-12-03)

- Maven was blocked in this session by a hook (context-mode wants build output routed through its own
  tool). So these numbers are from a **javac fallback**, not from `mvn -o`, and are not authoritative:
  - Main tree: `javac` of all `src/main/java` sources against the local `~/.m2` jars (single SNAPSHOT snakeyaml
    2.2, JUnit 4.13.2, hamcrest 1.3, stale `MineClans-*.jar` excluded). Compiles with no errors.
  - Test tree: 851 tests run with JUnit. 850 pass. 1 fails: `UpgradeItemRequirementTest.customModelDataReadsThroughReflectionOnlyWhenTheServerHasIt`
    (reads `CustomModelData` through reflection and gets null). It is not in a file this pass changed, and it is
    probably a difference between the fallback Spigot jar and the one Maven resolves. Unverified.
  - `FactionsCommandTest` was skipped: it needs a different Bukkit `SimpleCommandMap` constructor from the jar
    picked for the fallback classpath.
- New or changed tests: `ClaimRulesDecideClaimTest` (12), `RelationTransitionsTest` (+3), `TaskRegistryTest` (+4),
  `ReloadPlanTest` (5), `ActiveBuffTest` (4). Two relation tests and one buff test failed before their fixes.
- Still untested in the list at `/run/media/linsaftw/SDD/tmp/scratch-mc/untested.txt`: `PerkService`,
  `FactionBenefitsManager`, `ClanEvent`, `FactionLifecycleService`. Only `ActiveBuff` was characterized in this pass.
- The `canBeClaimed` branches named in the request for world blacklist, border/spawn, war/relation rules and the
  WorldGuard answer do **not** exist in `canBeClaimed`. The WorldGuard check is in `claimChunk` (before
  `canBeClaimed`), and the disband tombstone check is there too. Neither is covered by `ClaimRules`.
- Reload stage behaviour is covered by `ReloadPlanTest` (order, required abort, optional isolation, body
  validation). The `MineClans.reload` wiring itself is not unit-tested; it needs a Bukkit server.

## Bank gates and untested-class audit (worktree agent-ace20079343ad4d79)

- Added `ClanBankRules` (pure withdraw/deposit gates extracted from `ClanBankOps`, same order and results) and
  `ClanBankRulesTest` (7 tests). Run: `javac` plus JUnit 4.13.2 directly, **7 of 7 OK**. Maven was hook-blocked in
  this session, so this is not an authoritative `mvn -o test` run. `ClanBankOps` itself still needs Bukkit and Vault to
  compile; it was not compiled here.
- `MineClansPlaceholder` / `placeholders.txt`: already covered by `FactionPlaceholdersTest.everyDocumentedFactionKeyResolves`
  and `everyDocumentedRelationalKeyResolves`, which read `placeholders.txt` and fail on an unhandled key. No change needed.
- Open bug candidates, not fixed and not tested yet:
  - `FactionManager.changeBalance` returns false when `newBalance == currentBalance`. A tiny deposit or withdrawal on a
    large balance (floating-point absorbed) returns ERROR after `ClanBankOps` has already charged or refunded the player.
  - `ClanBankOps.deposit` ignores the return value of the refund `economy.depositPlayer` after a failed clan deposit. If
    the refund fails the player loses the money without a log line.
- Not yet covered: `ChunkProtectionListener` (520 lines, needs a `ProtectionRules` extraction), `ClanCombatOps`,
  `TeleportScheduler`, `PlaytimeTracker`, `AutoClaimFeature`.

## Ender chest and listener wiring pass (worktree-agent-a37b421fa08d0122f)

- Ender chest: `ProtectionRules.enderChestOpenAllowed` exempts only right-click opening of an ender chest, behind the
  `protection.yml` switch `ender-chest-in-foreign-claims` (default `true`). Placing, breaking and entity actions still
  follow the claim rules. Covered by `ProtectionRulesTest` (30 tests pass, run with javac and JUnit 4.13.2 because
  `mvn` was blocked by a hook in this session). Wiring into `ChunkProtectionListener.onPlayerInteract` is compile-checked
  only: javac reports no errors in the two changed files, but the closure has unresolved third-party types, so it is
  not a full build.
- Event-wiring tests for `ChunkProtectionListener` and `PlayerMoveListener` are NOT added. Reason: `MineClans` extends
  `JavaPlugin`, whose constructor throws `IllegalStateException` unless the class is loaded by Bukkit's plugin class
  loader (checked with `javap` against paper-api 1.21.8). Both listeners take a `MineClans` and read `MineClans.getInstance()`
  and `MineClans.runForEntity`, so no Proxy fake can stand in. Covering them needs a seam: a package-private constructor
  taking the claim store, config, faction-player manager and message lookup as interfaces. Until that exists, the cancel
  decisions are only covered through `ProtectionRulesTest` (`playerVerdict`, the explosion, piston and fluid predicates)
  and `MovementGeometryTest` (same-chunk and cancel-radius geometry). Damage-cancels-warmup, explosion list filtering,
  piston blocking and the message cooldown are untested at the event level.
- No new bugs were confirmed in the two listeners during this pass. Read-only observation: `PlayerMoveListener.onPlayerMove`
  dereferences `MineClans.getInstance()` without a null check (`onPlayerDamage` has one); production always sets it.

## Death power, kill seams and doc audit (2026-12-03)

- Automated: `ClanCombatOpsDeathTest` (power floor at -10, clan total refresh, one persist in order, no persist for an
  unloaded player, redis delta = applied loss) and `ClanCombatOpsKillTest` (no clan, same clan, enemy war kill, repeat
  victim). `FactionClanPowerSumTest` covers the fractional clan total. All run with in-memory fakes, no server.
- Not verified on a server: the death power reaching a second server over redis. Needs item 7 with
  `power-loss-on-death` set to a positive value in `power.yml` on both servers, then a death on server A and
  `/f power` (or the placeholder) on server B.
- Not verified on a server: `/f stuck` (`stuck.yml`) and the creation fee refund (`creation-fee.yml`). The checklist
  above has no item for either; add one before a release.

## Claim protection gap closures (2026-12-03)

- Automated: `ChunkProtectionListenerTest` (9 new cases: boarding a vehicle with and without the interact grant, the
  `vehicles` switch, armor stand placement with the `entity-placement` switch, fishing up an armor stand, endermen with
  the `entity-block-change` switch, sheep and falling blocks left alone, turtle eggs by a player and by a mob) and
  `ProtectionRulesTest` (4 new cases: vehicle capability, placed-entity item names, trample targets, block-changing
  mobs). Compiled with javac against the local Maven jars because `mvn` was blocked by a hook. The pom versions of
  spigot-api 1.20.1 and sqlite-jdbc 3.46.0.0 were pinned. `LangParityTest`, `CatalogWordingTest`,
  `FallbackKeysCatalogTest` and `LanguageServiceTest` pass with them. 103 tests, 0 failures.
- Not verified on a server: real boat or armor stand placement, a fishing hook on an armor stand, an enderman in a
  claim, and turtle egg trampling. Each needs a server check in a claimed chunk with a non-member account.
- Not covered on purpose: `StructureGrowEvent` (bonemeal growth has no player before 1.13, so there is no reliable
  owner check); `ProjectileHitEvent` on buttons (no cancellable event for the redstone change);
  `PlayerTakeLecternBookEvent` (1.14 and newer only, rare); falling blocks landing in a claim (physics, and the origin
  cell is not available on 1.8). `PlayerArmorStandManipulateEvent` and `PlayerShearEntityEvent` need no extra code: the
  first extends `PlayerInteractEntityEvent`, and shearing a sheep is a right-click that `onEntityInteract` already checks.

## Disband confirmation (2026-12-03)

- Automated: `DisbandConfirmationTest` (9 cases: prompt first, confirm inside the window, one use per confirmation,
  expiry, confirm without a prompt, deadline inclusive, re-prompt restarts the window, per-player state, clear, pruning
  of expired entries). With `ConfigValidatorTest`, `LangParityTest` and `CatalogWordingTest`: 28 tests, 0 failures,
  run by javac and JUnit against the local Maven jars.
- Not verified on a server: `/f disband` followed by `/f disband confirm` on a real clan, the clan actually disbanding
  after the second run, the creation fee refund still paying out, and a late confirm after 30 seconds re-prompting.
  Also check that a member who is not the leader gets the normal "must be LEADER" reply straight away, with no prompt
  first (the prompt is now skipped for a cached non-leader; see the 2026-12-03 version-safety section below).

## Version safety, disband role check, denied placement (2026-12-03)

- Audit: every `org.bukkit` import in `src/main` was checked against the local spigot-api 1.8.8 and 26.3 jars. All
  classes exist on 1.8 except `org.bukkit.block.data.Directional` (1.13+) and `org.bukkit.Particle` (1.9+). Both are
  now reached only reflectively. `PlayerFishEvent.State.CAUGHT_ENTITY`, `VehicleEnterEvent`, `EntityChangeBlockEvent`,
  `HangingPlaceEvent` and `Player.updateInventory()` were confirmed by `javap` on the 1.8.8 jar.
- Fixed on 1.8: `ChunkProtectionListener.onDispense` called `Block.getBlockData()` and `Directional`, which do not
  exist there, so every dispense threw. It now uses block data by reflection on 1.13+ and `getState().getData()` on 1.8.
- Fixed on 1.8: `ParticleUtil.spawnParticle(Location, ...)` ran `instanceof Particle` on every resolved value, so an
  Effect (the only thing a 1.8 name resolves to) threw `NoClassDefFoundError`. It now uses `isParticle`, which is false
  when the class is missing.
- Fixed: `/f disband` no longer prompts a cached non-leader or a clanless player; they get the real reply at once.
  An uncached player still gets the prompt, because the disband checks the rank before anything is removed.
- Fixed: a denied armor stand, end crystal, boat or minecart placement now resends the placed-at block and the
  inventory (`Player.updateInventory()`, present on 1.8 through 26.3), so the item does not show as gone.
- Automated: `FactionsDisbandCommandTest` (rank gate), `VersionSafetyTest` (no direct 1.9+/1.13+ references in the
  listener sources), `ParticleUtilTest`, and `ChunkProtectionListenerTest` (armor stand denial now asserts one block and
  one inventory refresh). With `DisbandConfirmationTest`: 71 tests, 0 failures, run with `javac` (JDK 8 target) and
  JUnit on JDK 21, because Maven is blocked in this environment.
- Not verified on a server: any of the above on a real 1.8, 1.12 or 26.3 server. The reflection paths are checked by
  reading the code, not by running the old server.

## Soft-dependency audit, 1.8 method sweep, structure growth (2026-12-03)

- Soft-dependency audit (`src/main`). PlaceholderAPI, Vault, ProtocolLib, Dynmap, PacketEvents, the hologram plugins
  and WorldGuard are referenced directly only from their own hook classes and from `MineClans` through `isPluginEnabled`
  guards; BlueMap is reflective only (string constants). No startup class references a soft-dependency type in its
  field, signature or static initializer on the startup path.
- Found and fixed: `DynmapIntegration` caught only `Exception`, so a `LinkageError` from a mismatched Dynmap build
  escaped `onEnable`; the scheduled flush also aborted on the first bad marker. Both now catch `RuntimeException |
  LinkageError`. The listener was registered only when Dynmap was already enabled at startup, so a late-loading Dynmap
  was never picked up; it is now always registered and clears its handles on `PluginDisableEvent`.
- Found and fixed: `ProtocolLibHook.CachedBeacon.restoreAll` returned at the first unloaded chunk, leaving fake blocks
  behind; it now skips that cell and continues. Packet creation sits inside the guard.
- Found and fixed: `Titles.sendActionBar` fallback could throw a `LinkageError` on a server without the bungee chat API.
- Coverage: `SoftDependencyIsolationTest` now hides `de.bluecolored.bluemap.` and loads `BlueMapIntegration`,
  `MapMarkers` and `DynmapMarkerBatch` on the hidden-loader startup path.
- 1.8 sweep, checked against the 1.8.8 spigot-api jar with `javap`: `Player.sendTitle(String,String)` exists (used with
  a fallback in `Titles`), `Player.spigot()` exists, `PlayerInventory.getItemInHand()` exists. `getItemInMainHand`,
  `Entity.getPassengers`, `ItemMeta.setCustomModelData`, `getPersistentDataContainer`, `setGlowing`, `getAttribute`,
  `setCooldown`, `getPlayerProfile` and `Block.getBlockData` are absent from `src/main` or reached only reflectively.
  Not swept: every `Material`, `Sound`, `Enchantment` and `PotionEffectType` constant name (see `modernlib` helpers).
- Protection gap: `StructureGrowEvent` (1.13+). `StructureGrowthListener` cancels or trims growth whose blocks land
  in a claim owned by someone other than the sapling's owner. Registered only after `Class.forName` succeeds. Switch
  `structure-growth` in `protection.yml`, default `true`. Falling blocks are physics-only and were skipped.
- Automated: `StructureGrowthListenerTest` (6 tests through the event type, owner lookup and switch) and
  `VersionSafetyTest` (the only listener allowed to name `StructureGrowEvent` is `StructureGrowthListener.java`).
  Full run with `javac` (JDK 8 target) plus JUnit on JDK 21: 1,138 tests run. The only three "failures" were
  shared fixture classes (`BukkitFakes`, `MicroBench`, `ClanSeedFixture`) that were passed to JUnit as test classes
  by mistake, so they are not real failures.
- Not verified: no server run, no real Dynmap, ProtocolLib or 1.8 server. The Dynmap flush guard and the ProtocolLib
  restore fix have no unit test (they need live plugin objects); they are verified by reading the code only.

## Feature seam, projectile and lectern protection

- Seam: `FeatureCommand` reads the clan, rank, switch and settings through `FeatureSeam`. Production is
  `PluginFeatureSeam`. Tests in `FeatureValidationTest` (13 tests, fake seam, Proxy player) cover the usage key on
  missing trust and untrust arguments, the disabled key, the rank-denied key, the no-clan key, the trusted list gates
  and the stuck cooldown key.
- Check order: trust, untrust and trusted keep clan, then switch, then arguments. The brief asked for switch first.
  Changing that would alter which reply a clanless player gets while the feature is off, so it is left as is.
- Disband confirm: no new test. `FactionsDisbandCommandTest` and `DisbandConfirmationTest` already cover the prompt
  and the window; the usage key does not apply to `/f disband`.
- Projectile: `ProjectileProtectionListener` cancels and removes a player's projectile that hits a button, plate,
  target or bell the player may not interact with. Decision reuses `ChunkProtectionListener.mayInteractWithBlock`.
  Registered only after `ProjectileHitEvent.getHitBlock` is found. `ProjectileProtectionListenerTest` (11 tests).
  Dispenser shooters (`BlockProjectileSource`, in the 1.8 API) are decided by `ProtectionRules.dispenserMayFire`:
  allowed when the hit block is unclaimed or the dispenser shares its owner, denied otherwise. `ProtectionRulesTest`
  pins the rule; the listener tests use a fake dispenser shooter. Manual items 5 to 7 of section 22 check it on a
  server. Not verified: whether the server still powers the switch when the event is cancelled on each version.
- Lectern: `LecternProtectionListener` cancels `PlayerTakeLecternBookEvent` for a denied player. Registered only after
  a class probe. `LecternProtectionListenerTest` (3 tests). Not verified on a 1.14+ server, and the client may still
  show the book until the next block update.
- Switches: `projectile-interact` and `lectern` in `protection.yml`, both default `true`.
- Build: `mvn` was hook-blocked in this session, so the tree was compiled with `javac --release 8` against the
  `~/.m2` jars (spigot-api 1.20.1 first, JUnit 4.13.2). JUnit on JDK 21 ran all 180 test classes: 1,233 tests, OK.
  No live server was run.

## Enable-path audit (config, enum names, ProtocolLib)

- Scope: `onEnable` required and optional stages, `ConfigService` and its migration, every bundled resource name,
  every `Material`/`Sound`/`Particle`/`PotionEffectType` lookup in `src/main/java`, and `ProtocolLibHook`.
- Resource names: every `ConfigService` route has a matching `src/main/resources/<feature>.yml`, and `lang/en.yml` and
  `lang/es.yml` exist. Every `saveResource`/`saveDefault`/`getResource` argument names a bundled file.
- Found and fixed, each with a test written first and seen failing:
  - `BuffManager.loadBuffs` inverted its condition: configured buffs never loaded, and `buffs` disabled threw
    `NullPointerException` at enable. `BuffManagerTest` (3 tests).
  - `ConfigService` threw `InvalidConfigurationException` for any malformed feature file, failing the required config
    stage. It now quarantines the file and uses defaults. `ConfigServiceTest` (8 tests, incl. a 1.2.1-shaped legacy
    fixture and a malformed legacy file).
  - `RED_BED` (1.12+) had no 1.8 to 1.11 fallback: upgrade item requirement dropped, icon AIR.
    `MaterialFallbacksTest` (4 tests).
- Constant-name sweep: 152 candidate names (YAML values, uppercase Java literals, `Material/Sound/Particle/...`
  references) checked against the 1.8.8 and 26.3 spigot-api jars with `javap`. Names missing on one version are all
  either legacy-only (used as secondary entries in alias lists: `SoundUtil` alias groups, `BukkitBorderRenderer`
  pairs, `Materials.get` pairs) or 26-only with a 1.8 alias (`SoundUtil`). The only bundled default with no fallback
  was `RED_BED`, now fixed. Enum lookups go through `matchMaterial`, `getMaterial`, `getByName`, `Sound.valueOf` and
  `Particle.valueOf`, all present on both jars, and all handle null or unknown names without throwing.
- `ProtocolLibHook`: the restore path reuses the cached `ProtocolManager`, and `Block#getData` runs only before the
  BlockData API (`ProtocolLibHookTest`, 2 tests for the guard).
- Harness: Maven is hook-blocked in this session, so tests were compiled with `javac` against the local
  `~/.m2` spigot-api 1.20.1 and its pinned dependencies, then run with JUnit 4.13.2.
- Not verified: no live server on 1.8, 1.12, 1.20 or 26.3. The ProtocolLib restore path and the 26.3 block-state
  restore are verified by reading only. Modern restores still send the material without block state (stairs, slabs)
  because the bundled ProtocolLib 5.0 has no BlockData overload; the code uses one if a newer build provides it.
- Full javac run: 1,108 tests, 28 failures, all in DB or Redis fixtures (`SqlIndexesTest`, `FactionLifecycle*SqliteTest`,
  `TickThreadGuardTest`, `SqlTablePrefixTest`). The cause is the hand-built classpath: an slf4j JUL binding
  breaks HikariCP and sqlite-jdbc static init. Those classes were not changed here. Maven is the authoritative run and was not available.

### Pass notes: Claim fill atomicity, trust review and per-event allocation (javac and JUnit, no live server)

- Build: `javac --release 8 -proc:none` over all of `src/main/java` (373 files) with the ~/.m2 spigot-api 1.20.1
  classpath first. Compiles with notes only.
- Tests run with JUnitCore on the claim and protection subset: `ClaimBatchSqliteTest` (4, includes the injected
  closed-provider failure), `ClaimTrustRulesTest`, `ClaimTrustPagingTest` (new), `ClaimAlertRulesTest` (incl. the
  primitive cooldown check), `ClaimFillRulesTest`, `ClaimedChunksPersistenceTest`, `ClaimReleaseListenerTest`,
  `ProtectionRulesTrustTest` (incl. precomputed trust states), `ProtectionRulesTest`, `ChunkProtectionListenerTest`.
  Result: OK (147 tests).
- Not verified: `mvn test` (hook-blocked); the full suite; the `/f trusted` and `/f untrust` commands in a live
  server; the two-way enemy check against a real `Faction` relation pair (the listener seam is not exercised by a
  test); tab completion in a client; Folia thread behaviour of the alert path. Run these before merging.

## Trust enemy rule and /c routing matrix (2026-12-03)

- Pure rules: `ClaimTrustRules.enemyEitherWay` and `ClaimTrustRules.trustAnswer` now carry the enemy check for
  `/f trust` and the protection listener's trust lookup. `ClaimTrustRulesTest.fullDecisionMatrixMatchesTheWrittenRule`
  walks all 16 combinations of self, member, enemy and already-trusted, across limits 1, 2 and 25 and counts below, at
  and above the limit. `ProtectionRulesTrustTest.enemyInEitherDirectionIgnoresAnExistingGrant` checks that a stored
  grant is ignored for an enemy in either direction.
- `/c` routing: `FactionsCommand.routesToChat` is the single decision. `FactionsCommandDispatchTest` covers the routing
  matrix and checks that `/c` with a registered subcommand word never chats.
- Run method: no Maven (hook-blocked here). Main sources and the trust, dispatch and protection test classes were
  compiled with `javac` against the local `~/.m2` jars and run with JUnitCore. Result: `ClaimTrustRulesTest`,
  `ProtectionRulesTrustTest`, `FactionsCommandDispatchTest`, `ClaimTrustCacheTest` and `ClaimTrustPagingTest` pass
  (51 tests).
- Not run: the whole suite shows 49 failures in SQLite, HikariCP and Bukkit registry initialisation under this
  hand-built classpath. None are in the trust, command or protection classes changed here. They are unverified in the
  real Maven build.
- Not compiled here: `ChunkProtectionListenerTest` and `FactionsCommandTest` do not compile against the local
  spigot-api jar (constructor signature mismatch). This predates this change; the file was not edited.
- Not done: the optional projectile-on-interactables and lectern guards (`projectile-interact`, `lectern`) and tests
  for the subcommand argument-validation paths. Those need a plugin instance or a version-gated listener seam.

## Dispenser switch, blocking-call audit and cached owner names (2026-12-04)

No live server. Maven is blocked by the hook in this worktree, so the suite was compiled with `javac --release 8`
against the local `~/.m2` jars (spigot-api 1.20, snakeyaml 2.7, guava 33.8, sqlite-jdbc 3.54.1.0, JUnit 4.13.2). The
`flamepaper` and stale `MineClans` jars were left off the classpath. The full suite ran with `JUnitCore` over all 184
`*Test` classes.

- Result: `OK (1268 tests)`, with the test classes built from the merged `main` tree plus this change.
- New tests: `ProtectionRulesTest.dispenserProjectileFollowsTheDispensersSwitch`, `MembersMenuNameTest` (3),
  `HologramOwnerNameTest` (2).
- The dispenser fix was not failing-first on a live server. The unit test proves the pure rule. The listener wiring
  (`ChunkProtectionListener.dispenserMayFireAt` reads `protectDispensers`) is by reading the code only.
- Not verified: the Folia rows in `docs/PERFORMANCE.md` section 9, and any Paper skull-profile cost in
  `MembersMenu.applyOwner`.

### Menu click, drag and lifecycle review (2026-12-04)

Reviewed by reading the handlers, not by running a server.

- Item-moving clicks and drags are cancelled for every `modernlib` `Menu` holder (`MenuListener`: all clicks and drags
  where the holder is a `Menu`, which covers upgrades, perks, buffs, quests, members, personal bank and deposit menus).
- Clan chest pages (`InventoryClickListener`): top-inventory clicks of every type are cancelled. Bottom clicks are
  cancelled for shift and double-click, which covers collecting into the page. Drags are cancelled when any raw slot is in
  the top inventory.
- Claims menu (`FactionsClaimsMenuListener`): clicks in the menu and in the player inventory are cancelled, and drags are
  cancelled while the menu is open.
- No item-duplication path was found in these handlers. Inventory move events (hoppers) cannot reach virtual menus.
- Gap found and fixed: menus were not closed on disband or on reload. See `menus/OpenMenus` and
  `menus/MenuLifecycleListener`.
- Tests: `OpenMenusTest` (2) checks that a non-menu holder is never treated as a menu. The positive close path needs a
  server and is not unit-tested. Full suite: `OK (1270 tests)` (javac and JUnitCore, as in the section above).
- Unverified: live close on disband and reload, the Folia hop in `OpenMenus.closeFor`, and each menu's own purchase
  logic (only its click gate was reviewed).

## Folia follow-ups, set-home replies and clan chat history (2026-12-04)

No live server. Compiled with javac (`--release 17`) against the `~/.m2` jars, with `spigot-api` 1.20.1 first on the classpath and `snakeyaml` 2.2 first for the catalog tests. Run with JUnitCore. Maven was hook-blocked in this session.

- Single-chunk `/f claim`: WorldGuard is asked once on the player's region through an `OverlapMemo`. The database lane gets `failClosed()` and never asks WorldGuard. Test: `OverlapMemoTest` (5).
- Disband fee refund for API callers: `MineClansAPI.refundCreationFeeAsync` returns at once from a region and completes on the server thread. The command path is unchanged. Test: `CreationFeeRefundHopTest` (7, two new).
- Dispenser shots: the dispenser handle is used for its coordinates and world only. Test: `ProjectileProtectionListenerTest` (15, one new).
- Set-home `GetServer` replies: callbacks are kept per player and expire after 20 s with a null server name. Test: `PendingServerRepliesTest` (5).
- Clan chat history (`chat-history.yml`, off by default): `ClanChatHistoryTest` (9).

Manual check, to do on a server with chat-history on: send two clan lines, leave and rejoin, and read the header, the lines in your language, and the footer. Turn the switch off and confirm nothing is shown. Disband and confirm the lines are gone. Not run live.

Unverified: every Folia behaviour above (no Folia server), the live Bungee reply path, and the claim path with a real WorldGuard region. The 4 failures in `LangParityTest`, `CatalogWordingTest` and `FallbackKeysCatalogTest` are about `entity-names.allay` missing from `es.yml`, the `messages.yml` versus `en.yml` key set, and `factions.unknown_clan` missing from `messages.yml`. None of them is a `chat-history` key. They were not re-run against the base commit, so whether they predate this change is unverified.

## Kill milestones (2026-12-04)

Automated: `KillMilestoneRulesTest` (8) covers the threshold crossing, the cleanup of the `milestones` list and the cap of 10 values.

### Item 23: Kill milestones (about 3 minutes; one clan with two members online, a third player to kill from another clan)

1. Set `kill-milestones.yml` to `milestones: [2]`, then `/f reload`.
2. Have one member of a clan get two kills on players from another clan, with the first member online and the second member online as well.
3. Expected: both members see `[Clan] <name> has reached 2 kills!` exactly once, on the second kill. A third kill shows nothing new.
4. Set `milestones: []`, reload, and repeat: no line appears.

## Respawn at clan home (2026-12-04)

Automated: `RespawnHomeRulesTest` (7) covers the switch, the bed or anchor exception, a missing home, a home on another server and an unloaded world. The listener itself needs a running server.

### Item 24: Respawn at clan home (about 4 minutes; one clan leader with a home set, two servers or one server with a second world)

1. Set `respawn-home.yml` to `enabled: true`, then `/f reload`. Stand in a claim and run `/f sethome`.
2. Walk ten blocks away from the home, then die (for example `/kill`).
3. Expected: the respawn screen puts you at the home. Repeat with a bed set: the bed respawn wins.
4. Set the home in a world that is then unloaded, or remove the home: the normal world spawn is used.

## Clan chat slow mode (2026-12-04)

Automated: `SlowChatRulesTest` (8) covers the argument parsing, the cooldown arithmetic and the rounding of the wait. The chat hold and the command need a running server.

### Item 25: Clan chat slow mode (about 4 minutes; one clan with a leader, one plain member, two accounts)

1. As the leader, run `/f slowchat 10`. Expected: `Clan chat slow mode is now 10 second(s) between messages.`
2. As the plain member, send two clan messages in a row (`/c one`, then `/c two`). Expected: the second is held back with `Slow mode: wait N second(s)`, and the first reached the clan.
3. As the leader, send two messages in a row: both go through (moderators are not slowed).
4. Run `/f slowchat` as the member: it shows 10 seconds. Run `/f slowchat 0` as the member: the reply is "You must be a clan moderator or leader." and nothing changes. Run `/f slowchat off` as the leader: slow mode clears.

## Feature, command and data audit (2026-12-04, worktree agent-a83691ea20e4b4112)

Scope: the three newest features (kill milestones, respawn home, slow chat), the `/f` and `/c` command paths and tab
completion, the SQL schema migrations and clan names, and the PlaceholderAPI table. Method: javac against the local
`~/.m2` jars (no Maven, no Mockito, no live server). Not run in game.

Full suite, javac, JUnitCore, same classpath for both runs:

- Before (`43766bd`, the merged `main`): 1380 tests, 2 failures. Both are `ReadmeConfigTableTest`, which fails only
  because the export used for the baseline omitted `README.md`. Treat the baseline as not clean.
- After (this branch): 1387 tests, all passing. The 7 new tests are the ones listed below.

Bugs fixed, each with its test (one commit each):

- Concurrent clan kills could announce the same milestone twice (`KillAndDeathTallyTest`). Fixed in `Faction` and
  `ClanCombatOps.recordKill`. The concurrency test is a regression guard: the method it calls did not exist before, so
  the "red" step was a compile failure, not a reproduced duplicate in a run.
- A slow-chat message that did not reach the clan still used the sender's wait (`SlowChatFeatureTest`). Fixed with
  `SlowChatFeature.release`, called from `ChatListener` when the send is not `SUCCESS`. A release restores the
  "never sent" state, so after a failed send the sender may send one message at once, not the earlier send's time.
- Disbanding a clan left its slow-mode entry in memory (`SlowChatFeatureTest`). Fixed with `SlowChatFeature.forget`
  from `FactionManager.disbandFaction`. The per-player `LAST_SENT` map is still not pruned (see open items).
- On SQLite, a clan stored with capitals could not be found by name when uncached (`SqliteStorageTest`). Fixed in
  `FactionDAO` by comparing `LOWER(name)`. Reproduced first: the new test failed (1 failure in 39), then passed (39/39).

Checked and clean (tests or code reading, no defect found):

- Name validation: `FactionNamingUtil.checkName` accepts only `[a-zA-Z0-9]{3,8}`, so legacy `&` codes, hex `&#rrggbb`
  and spaces are rejected. The blacklist check is also applied. Rename runs on the database thread, so the collision
  check reads the database.
- Migrations: `SqliteStorageTest.createTablesIsIdempotent` and the double `runMigrations` test pass. The invite-expiry
  upgrade from a legacy table is covered. `CounterUpsert` runs its update and insert under one lock (`CounterUpsertSqliteTest`).
- Tab completion: `FactionsTabCompleteTableTest` (new) runs every registry key, aliases included, for a player and the
  console, with argument counts 0 to 4 and blank, null, upper-case and colour-coded tokens. No row throws or returns a
  null suggestion. The usage-key catalog test already covered the help text for every primary name.
- Placeholders: every key in `placeholders.txt` resolves (`FactionPlaceholdersTest`). An unknown name returns null and a
  null clan returns the empty string. Every documented `upgrade_*` name maps to an `UpgradeType` constant. A leaderboard
  position with no clan is cached as null, so repeated renders do not query the database.
- Respawn home: a renamed or unloaded home world resolves to null from `LocationData.getLocation`, so the normal respawn
  applies. A home on another server is ignored.

Open items, not changed (need a decision or a design change):

- `/c <word>` sends the subcommand, not chat, when `<word>` is a registered name. `/c leave ...` therefore leaves the
  clan. `FactionsCommandDispatchTest` pins this on purpose ("/c trust is the trust feature"), so it is a design choice
  that is dangerous for chat text. Decide whether to keep it.
- A quoted number in `kill-milestones.yml` (for example `'10'`) is dropped silently, and an all-invalid list turns
  announcements off without a warning. The existing test pins `"x"` as invalid. Quoted numbers are not changed.
- A slow-chat message that fails to send falls through to public chat (existing behaviour, unchanged).
- `SlowChatFeature.LAST_SENT` keeps one entry per player who has spoken in slow mode, for the whole run.
- Renaming a clan to a different case of its own name (`Foo` to `foo`) reports "already exists". Not changed.
- `Faction.kills` is an `int` and wraps after 2^31 kills. Unreachable in practice; `crossed()` then reports nothing.

Unverified: any behaviour on a live server, on Folia, or with a real Bungee round trip. The migration test for a
pre-`name_lower` players table is not written (the column was added before this audit).

## Test gap closure: rename row, mutation checks, migration (2026-12-04)

Compiled with javac (spigot-api 1.20.1, snakeyaml 2.2, Guava 33.8.0, sqlite-jdbc 3.46.0.0, adventure-api 4.17.0,
HikariCP 3.4.5, slf4j-api 2.0.9 added so Hikari loads, bungeecord-chat 1.20, gson 2.10.1, and the other pom
artifacts), JUnitCore. Not run on a live server.

- Rename row write: `FactionRenameSqliteTest`, 3 tests, passing on SQLite. Covers a case-only rename, a refused rename
  to another clan's name in any case, and a rename that persists and resolves by the new name. The test calls the same
  `insertOrUpdateFaction` as `FactionManager.saveFactionToDatabase`, because that wrapper reads the plugin singleton.
  Finding: the lookup `name` column is always lower case; a case-only rename changes `display_name` only.
- Mutation checks (production logic broken on purpose, one change at a time, file restored from git after each):
  - `ChatAliasRules`: ignore `takesArguments` (1 fail), drop case folding of the typed word (1 fail), drop trim and
    lower-case of allow-list entries (1 fail), ignore the enabled switch (1 fail). All killed.
  - `KillMilestoneRules`: ignore quoted numbers (4 fail), accept zero (4 fail), drop the sort (1 fail), drop the cap
    (1 fail), `<=` to `<` at the top of a range (1 fail), `>` to `>=` at the bottom (1 fail). All killed.
  - Not mutated: `FactionsCommand.routesToChat`, which only the `/c` dispatch test covers.
- Upgrade from the first SQLite schema: `OldSchemaUpgradeSqliteTest`, 2 tests, passing. The fixture is the players and
  factions tables as the SQLite commit 014e0fb created them, with two players and one clan. After `createTables()`
  every row is kept, `name_lower` is added and backfilled (`BoB` gives `bob`), its index is created, the migration is
  recorded, and a second run changes nothing. Not covered: the MySQL-only `players` key migration and the
  `invites` composite-key migration, which need a MySQL server.
- Listener registration order: `ListenerPlanTest`, 6 tests, passing. `MineClans.enableListenersStage` now runs the steps
  the plan lists, in that order. The switches (auto-claim, extras, Dynmap present) are read once when the plan is built,
  before the first step. Not run on a server: the order is pinned by the test, not observed at enable time.
- Memory audit (PERFORMANCE section 15): `ClaimAlertRulesTest` (new case) and `ClaimTrustNameCacheTest`, 13 tests in the
  related classes, passing. Not verified: heap growth on a live server.
- Full suite, final tree (javac, scratchpad build.sh and runtests.sh): OK (1424 tests), 0 failures. The earlier
  baseline had 59 failures on an older classpath that lacked slf4j-api; 43 of them were `NoClassDefFoundError` for
  slf4j or HikariCP. The two runs used different classpaths, so the 59 to 0 change is not a like-for-like comparison.

## Achievement titles, reward triggers, seam tests and gap sweep (2026-12-04, worktree agent-a6608f4d950310c14)

Build: `mvn` is blocked by the hook in this session, so every check was compiled with `javac -proc:none` against the
local `~/.m2` jars (Spigot 1.20.1, SQLite 3.46.0.0, Guava 33.8.0, SnakeYAML 2.7, HikariCP 3.4.5, JUnit 4.13.2). The
classpath used every local jar as a fallback, so it is not the pinned dependency graph. Full main tree: compiles
(`javac` over all of `src/main/java`, exit 0 after each unit).

- Unit 1, titles: `ClanTitleCacheTest` (6 tests) failed to compile before `ClanTitleCache` existed, then passed.
  `ClanTitleLoadTest` (3 tests, SQLite) passes. Not verified on a server: the placeholder and `/f info` output.
- Unit 2, rewards: `AchievementEvaluationDebouncerTest` (6 tests) and `AchievementGrantOnceTest` (2 tests, SQLite)
  failed to compile before the classes existed, then passed. Not verified: the hooks fire on a live server (kill, level,
  claim, join, leave). The service itself needs a running plugin and is not unit-tested.
- Unit 3, seams: `ChatSpyDeliveryRuleTest` (5), `FactionsWhoTitleLineTest` (3), `AchievementThresholdsTest` (2) failed
  to compile before the seams were extracted, then passed. `ChatSpyManagerTest`, `AchievementReportTest` still pass.
- Unit 4, gap sweep: no new feature. README already lists clan home warmup, friendly fire, descriptions, bank log, war
  scoreboard, alliance requests and roles. Two gaps remain and were declined this round: a role-permission editor menu
  (no menu exists for `/f roles`; needs a GUI with click tests) and clan name colour in the nametag (needs scoreboard
  teams, which are a Folia and packet risk). Not verified: nothing in this unit changed behaviour.
- Not verified anywhere: the in-game title line, the debounce timer under a real server thread, and the disband race
  where a title load that started before disband can write the title back after `forget`.

## Pending bank prompt, Java 8 compile and menu click coverage (2026-12-04, worktree agent-a8bc22587abdfd226)

- Pending bank prompt. Red: `MemberLeaveStepsTest` failed to compile (no `clearBankPrompt` on the sink);
  `FactionLifecycleKickTest` failed 3 of 11 (kick sequence, kick prompt, self-leave prompt); `BankPromptRulesTest`
  failed to compile. Green: `FactionLifecycleKickTest`, `MemberLeaveStepsTest` and `BankPromptRulesTest`, 15 tests OK.
  The demotion hook in `ClanMemberOps.demote` is covered only through the pure `BankPromptRules`, not by a running demote.
- Java 8 compile. `javac -proc:none --release 8` over all of `src/main/java` with the full local jar set (spigot-api
  1.20.1, snakeyaml 2.2, guava 33.8, sqlite-jdbc 3.46.0.0, HikariCP 3.4.5, jedis 5.2.0 with commons-pool2 2.11.1,
  adventure 4.17.0, packetevents 2.14.0, VaultAPI 1.7, dynmap-api, ProtocolLib 5.3.0, mysql 8.3.0) exits 0. Before the
  fix the test tree did not compile (`Thread.onSpinWait`). After it, all 254 test classes run: 1664 tests OK.
- Lint (`-Xlint:all` over main): 17 `this-escape`, 10 `deprecation`, 1 `lossy-conversions`. Deprecations are
  `Titles` (bungee chat), `PerkService` potion effect, `ExtrasFeature` offline player by name, `ProtocolLibHook` block data,
  `ChunkProtectionListener` event cancel, `FactionsClaimsInventoryMenu` item stack. Declined: the `Faction.getMaxPower`
  lossy sum is benign, because every `FactionPlayer.getMaxPower` value is an integer; the deprecations need a version
  guard per target server, which was not verified on 1.8 to 26.3, so they are left as they are.
- `catch (Throwable)` audit: 10 sites (`DatabaseExecutor` x3, `BukkitBorderRenderer` x3 ignored, `EconomyThread`,
  `LifecycleSequence`, `ChestSaveSequencer`, `DisbandDrain`). Not changed in this round: each one needs its own review of
  what it must keep alive, and the three `BukkitBorderRenderer` sites swallow silently. Unverified.
- Menu click coverage (through the real `MenuListener`, Proxy fakes). Covered by an existing click test:
  `RoleEditorMenu`, `UpgradesMenu`, `MembersMenu`, the clan chest page turn (`ChestPageTurnClickTest`). Not covered yet:
  `PerksMenu`, `BuffsMenu`, `QuestsMenu`, `PersonalBankMenu` and its `DepositWithdrawMenu` (both need a host seam, as
  `RoleEditorMenu.Host` has, because they read `MineClans.getInstance()` in their constructors). Not done in this round:
  the all-click-types table for those five and the in-flight double-charge test. Unverified.
