# Changelog

Built from `git log` on `main` (HEAD `820f87f`, 2026-12-03). Commit hashes are
short hashes. The history has no release tags for most of it, so entries are
grouped by theme, not by version. Versions named in commit subjects (`1.0.3` to
`1.2.1`) are noted where they appear.

Scope: the initial commit `f6500de` (2024-05-16) is the baseline. Most of the
work below landed in a large refactor and hardening pass in late 2026, so
"previous version" means the initial import unless a line says otherwise.

## 2.0.1

- Fixed: `/f stuck` threw "Must use teleportAsync while in region threading" on Folia; it now teleports asynchronously.
- Fixed: `/f relations` shows clans grouped under Allies, Truces, Enemies, Neutral and pending requests, with names instead of clan ids.
- Fixed: clan homes no longer require owned claims while `claims.yml` is disabled.
- Fixed: events nobody listens to are no longer dispatched through a blocking hop to the primary thread, which delayed `/f sethome` by several seconds on Folia.
- Fixed: `/f home` opens the dashboard with the clan home even when the extra homes storage query fails, and logs the cause.
- Fixed: `/f sethome` fires its cancellable event without blocking the database thread, so the reply no longer waits on the primary thread.
- Fixed: `/f sethome` also updates the `home` entry of the `/f home` dashboard, so the two no longer drift apart.
- Changed: a failing reply in any feature command is logged and answered with the generic error instead of failing silently.
- Changed: the role editor hides the claim and unclaim columns while claims are disabled.

## Unreleased

- Added: daily login streak. `login-streak.yml` (off by default) sets a `timezone`, a `cap` and per-day money and
  console-command rewards. A player who logs in on a new local day extends the streak; a missed day starts it at 1; a
  second login the same day changes nothing. Stored in `player_login_streak` (migration `2026_12_04_player_login_streak_v1`).
  Checked only on join, on the database lane.
- Added: clan achievement rewards and titles. `achievements.yml` tiers may now be maps with `at`, `title` and `reward`
  (money and console commands). Each tier is granted once per clan: `clan_achievements` has a primary key on
  (clan, tier), and the insert-if-absent decides who grants it, so concurrent checks cannot pay twice. Off until
  `rewards.enabled: true`. The title shows in `/f achievements` and `%mineclans_title%`. Migration
  `2026_12_04_clan_achievements_v1`; the clan's rows are removed with the clan.
- Changed: achievement titles load without a prior `/f achievements` view. `%mineclans_title%` starts one non-blocking
  database-lane load on a miss and shows the title on the next request. `/f info` reads the title on the database lane
  and shows it on a new `%achievement_title%` line of the `who` format (messages.yml, lang/en.yml, lang/es.yml). A clan
  with no title gets no blank line. Servers that keep their own copy of messages.yml must add that token to see it.
  Disband drops the cached title.
- Fixed: a title load or grant that was queued when its clan was disbanded no longer writes the old title back. Each
  clan has a generation token that disband bumps; stale loads and grants are ignored.
- Changed: the achievement trailing-run timer uses the server's scheduler provider instead of a private daemon thread.
  Plugin disable cancels pending trailing runs and refuses new ones.
- Changed: achievement rewards are also evaluated after a kick (command or API) and after a `/f claim fill` completes,
  through the same debouncer as the other triggers.
- Added: a startup and reload warning when a server's own messages.yml `features.who.format` lacks `%achievement_title%`.
  The config merge does not touch messages.yml, so such servers never receive the token on their own. The warning is
  logged once per token per server run.
- Docs: README lists `/f compare` and `/f achievements` in the commands table, and the `command-alias` block in the
  `chat.yml` row of the configuration table. `compare.yml`, `achievements.yml` and `login-streak.yml` already had rows.
- Changed: achievement rewards are also evaluated after kills, level-ups, single-chunk claims, joins and leaves. Each
  clan is evaluated at most once per 5 seconds on the database lane, and a change inside that window gets one trailing
  run. A run does nothing when `rewards.enabled` is false or the reached tiers did not change. Each tier is still
  granted once. Kicks and `/f claim fill` do not trigger an evaluation yet; the next join, leave or claim does.
- Added: `/f compare <clan> <clan>` puts two clan summaries side by side (members, online, kills, level, bank, claimed
  chunks, power). The leading side of each row is green, a tie yellow. Read-only, no clan of your own needed. Config
  `compare.yml` (`enabled`, `show-bank`); permission `mineclans.compare`.
- Added: `/f achievements [clan]` lists the tiers a clan has reached on kills, level, claimed chunks and members, and
  the next tier to aim for. Tiers come from `achievements.yml` and are computed from existing numbers, so nothing is
  stored and nothing repeats. Permission `mineclans.achievements`.
- Fixed: when claiming is switched off mid-session the chunk protection listener drops its denial-message cooldowns, so
  none survives a later re-enable. Admin delete and disband now share one tested cleanup order, and both reach the
  lifecycle seam for tombstones and online-player lookups.
- Fixed: claim alert cooldowns are checked, recorded and pruned as one atomic step per clan. A prune could drop a clan's
  slot while another thread was recording an alert, so two alerts could go out for one cooldown.
- Fixed: a staff member who quits while spying on clan chat no longer stays in the spy set.
- Fixed: `/f delete` (admin delete) now clears quest, perk, slow-chat and chat-history state, as the in-game disband does.
- Changed (internal): upgrade payment and refund decisions (balance source, refund route, item removal per stack) are a
  pure `UpgradePlanner` with a unit test. Behaviour is unchanged.
- Fixed: Spanish wording in clan kill milestones (opening `¡`) and trust list paging (`página`). A new catalog test checks
  the format of the chat history, claim alert, kill milestone, slow chat, trust and disband messages.
- Fixed: claim alert cooldowns and the trusted-player name cache no longer grow for every clan or player ever seen.
  Alert cooldowns for clans whose every cooldown has passed are dropped once more than 1024 clans are tracked. The
  name cache holds at most 4096 names. Memory audit table: `docs/PERFORMANCE.md` section 15.
- Changed (internal): listener registration order is a named plan (`listeners/ListenerPlan`) with a unit test that
  pins the order. Enable order and switches are unchanged.
- Changed: `/c` no longer runs destructive subcommands. After `/c`, a first word runs a command only when it is on the
  `command-alias.allow-list` in `chat.yml` (read-only and navigation words by default) and either stands alone or the
  command takes arguments. Every other word, such as `/c leave now`, `/c kick`, `/c disband` or `/c claim`, is clan chat
  text. `command-alias.enabled: false` sends every `/c` line to chat. Tab completion after `/c` offers only the
  allow-listed words. `/f` and the other aliases are unchanged.
- Fixed: `kill-milestones.yml` accepts quoted numbers such as `'10'`, and each invalid entry is logged once as a warning
  instead of being dropped silently.
- Fixed: slow chat no longer keeps a send time for players whose wait has run out for good. Entries older than the
  longest slow-mode window (3600 seconds) are dropped on the next slow-chat send.
- Fixed: a clan can be renamed to another case of its own name (for example `silver` to `Silver`). Only a different
  clan holding the name blocks the rename.
- Added: clan kill milestones (`kill-milestones.yml`, on by default). Online members get a line when the clan's kill
  count reaches each value in `milestones` (10, 25, 50, 100 by default). Each milestone is announced once, on the kill
  that passes it. Nothing new is stored; the count is the one the kill already saves.
- Added: respawn at the clan home (`respawn-home.yml`, off by default). A member who dies respawns at the home set with
  `/f sethome`. A player's own bed or respawn anchor still wins, and a home on another server or in an unloaded world
  falls back to the normal respawn.
- Added: clan chat slow mode (`/f slowchat <seconds|off>`, `slow-chat.yml`). Moderators and above set it from 1 to 3600
  seconds and are never slowed. It applies to clan and alliance chat and is held in memory, so a restart clears it.
- Internal: split `UpgradesService` into `UpgradeRequirementCheck` (tier requirement checks, money formatting, unmet
  labels) and `UpgradeDefinitionParser` (upgrades.yml parsing). The service keeps the same static entry points, so the
  upgrade tests are unchanged. Behaviour is unchanged.
- Internal: moved the periodic-task sync out of `MineClans.syncTasks()` into `TaskRegistration`, behind small seams.
  `TaskRegistrationTest` pins the start, stop and restart order. `enableListenersStage` is not moved yet: it needs a
  running server to pin.
- Tests: `CatalogKeyUsageTest` fails when a literal `getText` key or a key under a literal namespace is missing from
  `lang/en.yml` or `lang/es.yml`. The catalog tests share `CatalogFixtures`. The message-key audit found no key that
  is provably unreferenced, so no catalog key was removed (see `docs/HANDOFF.md`).

- Internal: split `ChunkProtectionListener` (about 900 lines) into `ChunkProtectionAdapters` (production seam wiring),
  `ChunkProtectionTargets` (stateless block, entity and dispenser-facing lookups), `ProtectionMessageThrottle` (denial
  message cooldown) and `ProtectionSettings` (immutable toggle and trust snapshot). Event handlers, their priorities and
  the listener's public name and constructors are unchanged. Behaviour is unchanged; the listener test suite is the
  evidence (`ChunkProtectionListenerTest`, `ProtectionRulesTest`, `VersionSafetyTest` and the other listener tests).

- Changed: every key in the bundled feature YAML files (not `lang/`, `messages.yml` or `plugin.yml`) has a comment above
  it or a trailing comment, and `enabled` is the first key where a file has one. Comments only: parsed values are
  unchanged. Test: `ResourceYamlStyleTest`.
- Removed: unused code found by a zero-reference scan: `PacketParticleUtil.getEnum`, `modernlib/utils/ServerUtils`,
  `modernlib/utils/PotionEffects`, `modernlib/utils/DateUtils`, and the unused `factions.claim.fill-rolled-back` message in `messages.yml`,
  `lang/en.yml` and `lang/es.yml`. Remaining candidates are in `docs/HANDOFF.md` under "Candidates to delete".
- Added: clan chat history (`chat-history.yml`, off by default). The newest clan chat lines are kept in memory per clan
  and shown again, in the member's language, when they join the server. Nothing is written to disk; a disband clears the
  clan's lines. Test: `ClanChatHistoryTest`.
- Fixed: a set-home request reads the BungeeCord `GetServer` reply for its own player. A request with no reply expires
  after 20 s with a null server name instead of being dropped. Test: `PendingServerRepliesTest`.
- Added: `MineClansAPI.refundCreationFeeAsync`, a non-blocking disband fee refund for region callers. Test:
  `CreationFeeRefundHopTest`.
- Fixed: the single-chunk `/f claim` asks WorldGuard once, on the player's region. The database lane reads that answer
  and never asks again (`MineClansAPI.claimChunk` overload). Test: `OverlapMemoTest`.
- Fixed: the upgrade purchase no longer waits on the global economy thread from a region. Balance, withdraw and refund
  are async, and the chain hops back to the buyer (`services/UpgradePurchaseFlow`). The gate is released once on every
  path, and a refund is paid exactly once. Tests: `UpgradePurchaseFlowTest`.
- Fixed: `EventDispatcher.fireCancellableAsync` dispatches a cancellable event without blocking a region thread (the
  blocking form waited up to 5 s on Folia). The upgrade event and bank event use it. Test: `EventDispatcherAsyncTest`.
- Added: `MineClansAPI.withdrawAsync` and `depositAsync`, which run the bank call on the database lane. The sync
  `withdraw` and `deposit` are documented as blocking. Test: `ClanBankOffloadTest`.
- Fixed: the upgrade menu preview no longer blocks the viewer's region on Vault. Each icon shows a "checking" line at
  once; the balance lines land on the viewer's thread only if the same menu is still open and no newer render started
  (`services/PreviewGate`). Tests: `PreviewGateTest`.
- Fixed: the join payout no longer blocks the joining player's region. Refunds are paid one after another through an
  async chain (`services/AsyncStepChain`); the wallet deposit runs on the economy thread and the items and notice go back
  to the region. A failed wallet deposit no longer hands out items without money. Test: `AsyncStepChainTest`.
- Fixed: `/f sethome` runs its API call (and the cancellable `HomeChangeEvent`) on the database lane, not on the player's
  region, and shows the result on the region.
- Reviewed: the 11 blocking `fireCancellable` call sites. None is notification-style: each returns a decision to its
  caller, so none moved to `fireCancellableAsync`. The verdict per site is in PERFORMANCE.md section 13.
- Fixed: the projectile protection guard reads a hit block's material only on the thread that owns its region. A hit in
  another region is decided from the claim data (fails closed for a claimed foreign hit). Test:
  `ProjectileProtectionListenerTest`. See PERFORMANCE.md 12.7.
- Fixed: `/f claim fill` resolves its WorldGuard overlap answers on the player's thread before the database batch, so
  the database lane no longer calls WorldGuard. Chunks not resolved fail closed. Test: `OverlapMemoTest`. See
  PERFORMANCE.md 12.8.
- Fixed: two clan kills landing together could announce the same kill milestone twice. `recordKill` read the clan's kill
  count outside the clan lock. `Faction.addKillReportingBefore` now returns the count it rose from, under the lock.
  Test: `KillAndDeathTallyTest.concurrentClanKillsEachReportADistinctStartingCount`.
- Fixed: a slow-chat message that did not reach the clan still used up the sender's wait. `SlowChatFeature.release`
  gives the slot back when the send fails. Test: `SlowChatFeatureTest.releasedSlotLetsThePlayerSpeakAgain`.
- Fixed: disbanding a clan now clears its slow-chat setting (`SlowChatFeature.forget`), which had stayed in memory.
  Test: `SlowChatFeatureTest.forgetRemovesTheClanSlowMode`.
- Fixed: on SQLite a clan stored with capitals (for example `Alpha`) could not be found by name when it was not cached,
  so joins and the rename and create collision checks missed it. The by-name query now compares `LOWER(name)`. MySQL's
  default collation already matched. Test: `SqliteStorageTest.factionLookupByNameIgnoresCaseOnSqlite`.
- Open: the disband fee refund blocks for a direct API call from a region; the single-chunk claim still re-checks
  WorldGuard on the database lane. See PERFORMANCE.md section 12.

- Added: `EconomyThread.call`, a non-blocking economy hop. Region and entity callers chain continuations instead of
  `await`. Test: `EconomyThreadTest.regionCallerDoesNotBlockWhileGlobalTaskIsPending`.
- Changed: buff purchases, the personal bank percentage menu, the clan creation fee (charge and settlement) and the
  clan event payout no longer block a region thread on the global economy thread. Bank calls from menus run on an async
  thread. `Buff.withdraw` returns a future.
- Fixed: the shutdown faction-chest close called `closeInventory` on a player owned by another region on Folia. It now
  schedules the close on that player's region only.
- Not changed: the upgrade purchase in `UpgradesService` still waits on the global thread during the click (see
  `docs/PERFORMANCE.md` section 11).
- Unverified: no Folia or Paper server was run for these changes. Checks are in `docs/VERIFICATION.md` Folia item 9.

- Fixed: a clan disband looked up the owner's Bukkit offline player on the disband callback before the refund. The owner
  UUID now goes to `CreationFeeService.giveBack`, and the lookup happens inside the server-thread hop. Test:
  `CreationFeeRefundHopTest`.
- Changed: clan event winners are paid in one economy hop instead of one per member (`ClanEvent.rewardWinnerFaction`).
  Commands still run per player. Measured with `EconomyHopCompositionTest`: about 84 percent of hop time was queue wait.
- Fixed: stats, inactive-member sweep and `/f who` built an offline player per member on the database thread. Online
  members are now checked with `Bukkit.getPlayer`, and `/f who` uses the cached clan name first.
- Fixed: Vault economy calls ran on whatever thread made them. Bank deposit, withdraw and refund, the clan creation fee
  (including the disband refund), upgrade payments, buff purchases, clan event rewards and the personal bank balance now
  run on the server thread (the global thread on Folia) through `scheduler/EconomyThread`. A caller already on that
  thread runs the call inline. Tests: `EconomyThreadTest`, `VaultBankEconomyHopTest`.
- Fixed: the members menu asked Bukkit for an offline profile for every member's skull. Online members now own the skull,
  offline members get only their cached name, and anyone else keeps a plain skull. Test: `MembersMenuNameTest`.
- Fixed: `RelationsService.apply` deleted war kills and war rows on the command thread. It now uses `WarService.forget`,
  which runs on the database executor.
- Fixed: war kill and playtime counters could lose an increment when two database threads inserted the same new key.
  Both now use `CounterUpsert`, which runs the update and insert under one lock. Test: `CounterUpsertSqliteTest` (SQLite,
  four writer connections, no lost updates).
- Fixed: a dispenser's projectile was denied into a foreign claim even with `protections.dispensers: false`. The
  projectile rule now follows that switch: off allows every shot. Test: `ProtectionRulesTest`.
- Fixed: the hologram owner line, the Dynmap owner text and the `/f members` menu name read the offline profile of the
  owner or member on the server thread. A profile lookup can block there. They now read the clan player cache. An
  uncached name shows the label, or a UUID prefix in the menu. Tests: `HologramOwnerNameTest`, `MembersMenuNameTest`.
- Fixed: the async login preload waited without a limit. It now waits at most 10 seconds, and a late preload keeps
  running in the background.
- Fixed: plugin menus (`Menu` subclasses, clan chest pages, the claims menu) stayed open after a clan disbanded or after
  `/f reload`. A stale perk, upgrade or buff button could still act on a clan that no longer existed or a feature that was
  switched off. Members' open menus now close on disband, and every open menu closes on reload. Code: `menus/OpenMenus`,
  `menus/MenuLifecycleListener`. Test: `OpenMenusTest`.
- Docs: `docs/PERFORMANCE.md` section 9 is a blocking-call audit of the main, entity and region threads, with a verdict
  per call site. Folia economy calls are still open.
- Fixed: the `/f help` page showed raw keys for `audit`, `cooldown`, `lang`, `mute`, `unmute`, `trust`, `untrust` and
  `trusted`. Their `factions.help.usage` lines now exist in `en.yml`, `es.yml` and `messages.yml`. A test walks the
  subcommand registry and fails when any primary name lacks a usage line in English or Spanish.
- Fixed: tab completion ignores blank tokens the way command execution does (`/f  cl` completes `cl`). The word being
  typed is always the last token, so `/f ` still lists the top-level commands.
- Tests: `MuteJoinRaceTest` and `ClanRulesFeatureTest` reset the static `MuteFeature` state, so a failed test no longer
  leaks into the next. New tests pin that the `trust`, `claim-alerts`, `disband-confirm`, `protection` and `claim-flags`
  switches re-read on `/f reload` with no restart. No behaviour change for those switches.
- Added: projectile protection. A player's projectile cannot switch a button, pressure plate, target or bell in a claim
  the player may not interact with (`projectile-interact` in `protection.yml`, default `true`, 1.11+). Registered only
  after a `getHitBlock` probe. Best effort: the projectile is removed; unverified on a live server.
- Added: dispenser projectiles follow the same switch guard. A dispenser's arrow or other projectile that hits a button,
  pressure plate, target or bell is allowed when the hit block is unclaimed or the dispenser sits in the same clan's
  claim. A dispenser in wilderness or in another clan's claim is denied when the hit block is claimed. Same
  `projectile-interact` switch. Unverified on a live server.
- Added: lectern protection. Taking a book from a lectern in a claim follows the interact grant (`lectern` in
  `protection.yml`, default `true`, 1.14+). Registered only after a `PlayerTakeLecternBookEvent` class probe.
- Changed: feature commands read the clan, rank, switches and settings through `FeatureSeam`, a plugin-free interface.
  Public behaviour is unchanged except for the check order below.
- Changed (user-visible): every feature subcommand checks in one order: the feature switch first, then clan and rank,
  then the subcommand's arguments (`FeatureCommand.gate`). Before, trust, untrust and trusted checked the clan first, and
  tag and welcome checked the switch only inside the service. So with the feature turned off, a player outside a clan
  now sees the `disabled` reply, not `no-clan`. Tag and welcome answer `disabled` before the permission check too. Tests:
  `FeatureValidationTest`.
- Fixed (user-visible): relation keywords (`ally`, `truce`, `enemy`, `neutral`, `accept`, `deny`) match in any case
  inside `RelationTransitions`, so a caller that passes `ALLY` or `Accept` gets the same result as `ally` or `accept`.
  The other keyword arguments (`confirm`, `fill`, `all`, `clear`, `list`, `go`, `allow`, `deny` and page numbers) were
  already case-insensitive or lower-cased before comparison; the audit is in the commit message. Player names resolve
  case-insensitively through the lower-cased cache key, `LOWER(` in the player query and `Bukkit.getPlayerExact`.
- Changed: the trust enemy check is a pure rule (`ClaimTrustRules.enemyEitherWay`, `ClaimTrustRules.trustAnswer`). Both
  the add path and the protection path read it, and tests cover the full add-decision matrix and both enemy directions.
- Changed: `/c` routing is a pure rule (`FactionsCommand.routesToChat`). `/c` with no words takes the same dispatch as
  `/f`, and `/c <subcommand>` never chats. Covered by a routing matrix test.
- Fixed: `/f claim fill` is all-or-nothing on the database side. All chunks are written in one transaction and cached
  only after it commits. A database failure caches nothing and tells the player the fill failed.
- Fixed: `/f untrust <name>` no longer looks up an offline player's UUID on the main thread. Offline names match the
  clan's trusted list on the database thread.
- Fixed: trust is refused when the owner's clan has declared the actor's clan an enemy, even if the actor's clan has
  not declared the owner an enemy back.
- Added: `/f trusted [page]` pages the list, eight names per page. `/f untrust <name>` tab-completes trusted names.
- Changed: claim alerts keep their cooldown in a per-clan, per-kind slot with no string keys. The cooldown is only spent
  when an online member can receive the alert.
- Changed: trust checks on the protection path reuse three precomputed trust states instead of copying an action set
  per event.
- Added: claim trust (`trust.yml`). `/f trust <player>`, `/f untrust <player>` and `/f trusted` let a clan moderator
  grant a clanless, neutral or allied player build, break and interact access inside the clan's claims. Enemies are
  refused at command time and ignored at check time. The list is stored per clan, capped by `max-trusted-per-clan`,
  cleared when the trusted player joins a clan and when the clan is disbanded. Container access is off by default.
- Added: `/f claim fill`, which claims the unclaimed region enclosed around the player in one command. The region must
  fit under `fill-max-chunks` (`claims.yml`, default 25); open ground is refused. Each chunk uses the normal claim
  rules and limit, and the whole fill is refused if any chunk fails validation.
- Added: claim alerts (`claim-alerts.yml`). Online clan members get a chat line when an outsider is stopped from changing blocks in their claim (raid) or an enemy or clanless player walks into a claimed chunk (intrusion). Each kind has its own per-clan cooldown (60 seconds by default, capped at one hour), and `moderators-only` limits alerts to moderators and above. Nothing is stored, and alerts only reach online members. Pure rules in `ClaimAlertRules`, tested in `ClaimAlertRulesTest`.
- Fixed: enabling the plugin with `events.enabled: true` threw "The embedded resource config.yml cannot be found" because `ClanEventManager` called `saveDefaultConfig()` and the jar ships no config.yml. The call is removed and `NoLegacyConfigResourceTest` guards it.

- Fixed: a feature file in the data folder that is not valid YAML no longer aborts enable. The broken file is moved to
  `<feature>.yml.broken-<millis>`, the bundled defaults are written in its place, and a warning names both files. A
  malformed legacy `config.yml` is ignored and left in place.
- Fixed: the buff shop never loaded configured buffs (the loop condition was inverted), and a server with `buffs`
  disabled threw `NullPointerException` during enable. Malformed buff effect strings are skipped with a warning.
- Fixed (1.8 to 1.11): `RED_BED` falls back to `BED`. Home-slots level 1 costs two beds, and its menu icon used to
  disappear on those servers. Upgrade items, quest items and `Materials.get` all use the same fallback.
- Changed: ProtocolLib block restores reuse the cached `ProtocolManager`, and modern servers no longer call the
  deprecated `Block#getData`.

- Fixed: `/f disband` asks for confirmation only from a leader. A clanless player or a lower rank gets the real
  "must be LEADER" reply straight away.
- Fixed (1.8): dispensers no longer throw on every event, because `Block#getBlockData` and `Directional` are 1.13+ and
  are now reached by reflection with a 1.8 fallback. Particle spawning no longer throws `NoClassDefFoundError` on 1.8.
- Changed: a denied armor stand, end crystal, boat or minecart placement resends the placed-at block and the inventory,
  so the item does not show as placed on the client.
- Added (1.13+): `StructureGrowthListener` cancels tree and mushroom growth that crosses from the wilderness, or from
  another clan's claim, into a claim. Growth into unclaimed land or inside the sapling's own claim is unchanged. The
  listener is registered only after a probe for `StructureGrowEvent`, and the switch is `structure-growth` in
  `protection.yml` (default `true`).
- Fixed: a Dynmap build whose API differs from the compiled one (a `LinkageError`) degrades to a warning in setup and
  in the scheduled marker flush, instead of failing `onEnable` or aborting the whole flush. Dynmap's disable event now
  drops its marker handles, and the listener is registered even when Dynmap loads after MineClans.
- Fixed: a ProtocolLib fake beacon restores the remaining cells when one chunk is unloaded (it used to stop there), and
  packet build errors stay inside the hook.
- Fixed (1.8): the action-bar fallback in `Titles` no longer leaks a `LinkageError` when the bungee chat API is missing.

- Added: claim protection gap closures in `ChunkProtectionListener`, all through `ProtectionRules` with the same relation
  and grant policy as the existing rules. Version-safe: every new event class is in the Bukkit API since 1.8, and item
  and mob checks match material and entity names, so a missing constant on an old server cannot break loading.
  - Boarding a boat or minecart in a claim (`VehicleEnterEvent`) is a player action: owner and interact-granted allies
    may board, everyone else is denied with "use vehicles". Gated by the existing `vehicles` switch.
  - Placing armor stands, end crystals, boats, rafts and minecarts by right-clicking a block (no place event fires for
    these). Gated by the new `entity-placement` switch (default `true`).
  - Pulling an armor stand or animal with a fishing rod (`PlayerFishEvent`, `CAUGHT_ENTITY`) counts as damage. Uses the
    existing `animals` and `armor-stands` switches.
  - Turtle eggs are trampled by players and mobs, like farmland. They follow the existing `farmland` switch.
  - Endermen, withers, ender dragons and ravagers cannot take, break or replace blocks in a claim. Gated by the new
    `entity-block-change` switch (default `true`). Sheep and other mobs are not affected, and falling blocks are left to
    physics.
  - Tests: `ChunkProtectionListenerTest` (9 new cases) and `ProtectionRulesTest` (4 new cases).
- Added: two-step `/f disband`. The first run asks the leader to run `/f disband confirm` within `window-seconds` (default
  30, `disband-confirm.yml`, switch `enabled`). The confirmation lives in memory (`DisbandConfirmation`), is used once,
  and the disband itself keeps its async database path. It is a service rather than a `FeatureCommand`, because the
  feature dispatcher routes those by top-level name and `disband` is already a subcommand. Tests:
  `DisbandConfirmationTest`. Catalog key `factions.disband.confirm_required` in en, es and messages.

- Fixed: `StuckFeature.lastUse` kept one entry per player who ever used `/f stuck` and never shrank. A new use now
  drops entries whose cooldown has expired (`StuckFeatureUseTest`, red before `recordUse`). Quit still keeps the entry,
  so a relog cannot skip the cooldown.
- Fixed: `HologramService.show()` recorded a claim-throttle entry for a viewer who had already left, and nothing removed
  it (`HologramViewerLifecycleTest.offlineViewerGetsNoThrottleEntry`, red without the `isOnline` guard).
- Added: `ViewerHolograms` seam so `PlayerMoveListener` quit and world-change handling is testable
  (`PlayerMoveListenerTest`, `HologramViewerLifecycleTest`).
- Added: `ChunkProtectionListenerTest` now covers block place, buckets, vehicles, hangings, armor stands, animals,
  hostile mobs, fluids, dispensers, hoppers, fire, farmland, ender pearls, quit cooldown, reload timing and grants.
  No listener bug was found in this pass.
- Fixed: a piston retract checked the cell beyond the moved block instead of the cell it is pulled into, so a
  wilderness block pulled into the piston's own claim was wrongly blocked
  (`ChunkProtectionListenerTest.retractingWildernessBlockIntoOwnClaimIsAllowed`, red on the old logic).
- Fixed: `PlayerMoveListener.onPlayerMove` returns early on a null from or to location, and the teleport lookups
  are null-safe (a shutdown-time move no longer depends on `MineClans.getInstance()` being set).
- Changed: the "teleport cancelled" notice is sent only when a pending teleport was actually cancelled.
- Changed: `ChunkProtectionListener` and `PlayerMoveListener` take package-private seams (claims, membership, notices,
  scheduler hop, clock, settings; teleports and chunk changes). The public constructors build the same production
  adapters, so runtime wiring is unchanged. Covered by `ChunkProtectionListenerTest` and `PlayerMoveListenerTest`
  (break and interact cancellation, explosion filtering, piston blocking, denial throttle, same-chunk fast path,
  damage cancelling a warmup).
- Docs: `docs/VERIFICATION.md` gains manual checklist items 14 to 18 (`/f stuck`, creation fee charge and refund,
  ally and truce grants and the ender chest switch, power loss on death with Redis) and item 13b (BlueMap after
  the seam change).
- Changed: an ender chest is personal storage, so opening one inside a claim you do not belong to is allowed by default.
  New `protection.yml` switch `ender-chest-in-foreign-claims` (default `true`, off when `protection.yml` is disabled).
  Breaking, placing and entity actions on an ender chest keep the normal claim rules. Before this change the ender chest
  fell through to the plain interact capability, so enemies and neutral clans were denied
  (`ProtectionRulesTest.enderChestOpenIsExemptOnlyWithTheSwitchAndOnlyForInteract`, written before the rule existed).
- Fixed: two clan members killing the same victim at the same moment could both count it. `Faction.addKill` now
  records the victim with the atomic `Set.add` result and is `synchronized` (`KillAndDeathTallyTest`, red before the fix).
- Fixed: a Vault `null` response during a clan withdraw or deposit threw after the clan was already debited, so the
  money could be lost. A null response is now a plain failure that rolls the clan balance back
  (`ClanBankOpsRefundTest`, red before the fix).
- Changed: `ClanBankOps` reads Vault through a `BankEconomy` seam and logs through an injected logger. The default is
  still the live Vault economy and plugin logger, so runtime behaviour is unchanged.
- Added: `protection.yml`, per-action switches that let allies and truce partners build, break, interact or open
  containers in your claims: `ally.*` and `truce.*` with `build`, `break`, `interact` and `container-access`. Every
  switch defaults to `false`, so nothing changes until an owner opts in. Enemies, neutral clans and clanless players
  are never granted anything. Values are validated (`ConfigValidatorTest`), and the grant decisions are pure
  (`ProtectionRulesTest`, 29 cells including every grant combination).
- Fixed: a clan member standing in their own clan's claim was silently denied until the membership cache loaded, with
  a "protection denied" line naming the owner's clan. A denied action on a cold cache now sends one throttled
  "your clan is still loading, try again" notice (`factions.membership_loading`, en and es), and the lookup is warmed
  in the background. The decision is `ProtectionRules.playerVerdict` (`unloadedMembershipDeniesOtherClansInsteadOfGuessing`);
  the old code had no such branch, so the test failed to compile before the helper existed.
- Fixed: a clan deposit of an amount the clan balance cannot absorb (for example `1e-10` on a balance of `1e12`) charged
  the player, then refunded them and returned an error. The amount is now refused with `INVALID_AMOUNT` before any money
  moves (`ClanBankRulesTest`, `FactionBalanceChangeTest`, failing first as a compile error on the new helpers).
- Fixed: when a clan deposit failed and the refund also failed, the player lost the money with no log line. It is now
  logged at severe level with player, amount and clan (`ClanBankRules.failedRefundMessage`).
- Fixed: a death's power loss never reached other servers over redis, so their copy of the player kept the pre-death
  power. The applied (floor-clamped) delta is now published (`ClanCombatOpsDeathTest`, two tests red before the fix).
- Fixed: the clan power total truncated each member's fractional power, so 1.5 + 1.5 showed 2. Members are now summed
  as doubles and truncated once (`FactionClanPowerSumTest`, red before the fix).
- Changed: `ClanCombatOps.addDeath` and `addKill` run through `DeathPorts` and `KillPorts` seams, so the bookkeeping
  is tested with in-memory fakes (`ClanCombatOpsKillTest`). Production behaviour is unchanged apart from the two fixes.
- Fixed: a pending home, warp or claim teleport warmup never ran. `TeleportScheduler` removed the due entry and then
  tried to remove it again before performing, so the second remove always failed and the teleport was dropped. The
  warmup bookkeeping moved into `TeleportWarmups`, which hands out each due entry once (`TeleportWarmupsTest`).
- Fixed: taking damage did not cancel a pending teleport warmup, though moving away did. `PlayerMoveListener` now cancels
  it on any damage to the player and sends the existing "cancelled" message.
- Fixed: a war kill was counted whenever the killer's player record was new, even when the clan kill tally had already
  counted that victim, so members could farm war score on the same enemy. A war kill now needs a new clan kill
  (`ClanCombatRulesTest`).
- Fixed: a death lowered the member's power but not the clan's power total, which kept the pre-death value until some
  other update ran. The clan total is now refreshed (`ClanCombatRules.powerLossRefreshesFaction`).
- Refactor: chunk protection decisions moved out of `ChunkProtectionListener` into `ProtectionRules` (relation x action
  for players; explosion, piston, fluid, fire, hopper and dispenser rules over plain owner values). No decision changed.
  Covered by `ProtectionRulesTest` (18 tests, every relation against every player action).
- Refactor: friendly-fire allow or deny moved into `FriendlyFireRules` (`FriendlyFireRulesTest`), no behaviour change.
- Refactor: the clan bank withdraw and deposit gates (amount, Vault, membership, disband, rank, funds) moved into the
  pure `ClanBankRules` helper, with no behaviour change. Covered by `ClanBankRulesTest` (7 tests).
- Fixed: a clan disband could refund the creation fee twice. The refund is now claimed once: `CreationFeeLedger`
  writes a `refunded` marker before paying, and a second claim pays nothing (`CreationFeeLedgerTest`, failing first).
- Fixed: the creation fee on disband was paid to whichever leader disbanded the clan. It now goes to the clan owner's
  wallet, and the "returned" message is sent only when the owner is the one disbanding.
- Fixed: when a failed clan creation could not pay the fee back, the player lost the money with no log line. The
  failure is now logged at severe level (`CreationFeeLedger.Settlement.RETURN_FAILED`).
- Fixed: `EventObjective.getProgressPercentage` went above 100 when a score passed its target, so the progress bar drew
  more segments than its length, and a zero target gave 0% while the objective counted as complete
  (`EventObjectiveProgressTest`, failing first).
- Fixed: `NumberUtil.formatPower` and `formatScore` used integer division, so 12.7 was shown as "12"
  (`NumberUtilTest`, failing first).
- Tests: `FactionLifecycleCommitDeleteSqliteTest` runs `commitDelete` end to end on SQLite with one seeded clan (seed
  shared through `ClanSeedFixture`): every clan-keyed table is empty, `war_history`, wallet refunds, playtime, marker
  preferences and player rows survive, and the host calls run in order.
- Tests: `WebhookQuoteTest` covers the JSON string quoting used in webhook bodies. `WebhookService.quote` is now
  package-private for that test.
- Fixed: a perk purchase whose database task was refused synchronously (pool shutting down) never released the
  clan's `PurchaseGate`, so that clan could not buy perks until restart. The gate is now released by
  `PerkService.submitPurchase`, and a synchronous refusal reaches the caller's handler as a failed future.
  `PerkServicePurchaseTest` gained three tests (synchronous refusal, refused future, completed purchase releases).
- Fixed: the same leak class in four more guards. `FactionManager.preloadFactionAsync` (by name and by id) released
  its pending name/id only inside the job body, so a job dropped at shutdown kept it forever. `FactionPlayerManager`
  preloads also left their pending entry after a synchronous refusal. `WarService.resolve` marked the settlement as
  handed off before scheduling the server-thread stage, so a refused schedule left the war pair settling until
  restart. `QuestService.flush` lost buffered progress when the write was refused synchronously. Tests:
  `PreloadGuardReleaseTest` (4) and `SettlementGuardReleaseTest` (3).
- Changed: `FactionLifecycleService` takes a package-private `LifecycleHost` seam (tombstones, server-thread
  scheduling, cache and plugin-service purges, audit). The original 7-argument constructor is unchanged and uses
  `SingletonHost`, which reads `MineClans.getInstance()` as before. `FactionLifecycleServiceDisbandTest` (3 tests)
  checks that a committed delete keeps the tombstone, purges run after the commit in order, and a failed transaction
  releases the tombstone and runs no purge.
- Not done: creation-fee charge and refund tests. The charge and refund live in `FactionsCreateCommand`,
  `FactionsDisbandCommand` and `ClanLifecycleOps`, not in `FactionLifecycleService`, so they need a separate seam.
- Fixed: `EventObjective.increaseScore` read the score, added the points and wrote it back, so concurrent scoring
  lost points (8 threads x 50,000 increments kept 135,504 of 400,000). It now uses an atomic `ConcurrentHashMap.merge`.
  `EventObjectiveConcurrencyTest` failed before the fix (both tests) and passes after.
- Changed: `FactionBenefitsManager` takes its claim index and profile lookup through a constructor
  (`FactionBenefitsManager(Supplier<ClaimedChunks>, Function<Player, FactionPlayer>)`). The no-arg and
  `MineClansAPI` constructors are unchanged for existing call sites. Rank-benefit eligibility is a package-private
  method over a `Faction`. `FactionBenefitsManagerTest` (10 tests) covers claim ownership, member/non-member
  blocking in the same and adjacent chunks, and the chunk index.
- Changed: `PerkService` purchase settlement moved into `settlePurchase`, behind a small `PurchaseStore` interface,
  and the in-flight guard became `PurchaseGate`. Behaviour is unchanged. `PerkServicePurchaseTest` (6 tests) covers
  charge order, insufficient funds, no second charge, refund and un-owned perk when either save fails, and the gate
  admitting one of 16 concurrent clicks. These are characterization tests written with the extraction; they pass
  on the extracted code and are not failing-first.
- Fixed: a clan event timer with a long interval or time limit (about 35,791 minutes or more) overflowed the
  `int` minutes-to-milliseconds product and scheduled the next event in the past. Timing math moved to
  `EventTiming`, which widens to `long` first. `EventTimingTest` failed before the fix.
- Fixed: a failed perk load during `/perks` purchase re-entered the purchase, which loaded again, so every
  failed attempt started another database load. A failed load now stops the retry. `PerkRulesTest` failed
  before the fix.
- Tests: characterization tests for event scoring and objectives (`EventObjectiveTest`, `ClanEventScoringTest`)
  and perk expiry, extension, ownership and affordability (`PerkRulesTest`).
- Fixed: `/f relation enemy` and `/f relation neutral` left a standing ally or truce request between the two clans.
  A later `accept` then turned the new enemy into an ally. A direct relation change now clears that request.
  Regression tests in `RelationTransitionsTest` failed before the fix.
- Fixed: an expired buff still in a clan's list reported negative remaining ticks, and the join path applied it
  with that negative duration. `ActiveBuff` now reports zero ticks and join no longer re-applies an expired buff.
  Regression test: `ActiveBuffTest.expiredBuffReportsZeroRemainingTicks`.
- Fixed: `/mineclans reload` restarted the clan-event timer on every reload, even when its timing did not change.
  Tasks now restart only when their toggle or timing changed (`TaskRegistry.restartIfChanged`).
- Changed: `/mineclans reload` runs as ordered stages (`ReloadPlan`, built on `LifecycleSequence`): config
  (required), catalogs, presentation, features, tasks. A failing catalog, presentation or feature step is logged and
  the others still run; before, the first exception skipped everything after it.
- Changed: the claim decision (`ClanClaimOps.canBeClaimed`) is now the pure `claims.ClaimRules.decideClaim`, with
  one test per branch and boundary (`ClaimRulesDecideClaimTest`). Behaviour is unchanged.
- BlueMap claim layer (opt-in, `bluemap.yml`, `enabled: false` by default). It mirrors the Dynmap layer:
  one marker set per world, one colour per clan, debounced updates through the same host call, markers
  removed on disable, and one warning when BlueMap or its API is missing. It uses reflection only, so there is
  no compile dependency. Shared pure helpers live in `hooks/MapMarkers` (marker ids, chunk bounds, colours).
  Never run against a live BlueMap: see `docs/VERIFICATION.md` item 13.
- Fixed: `ClanClaimOps.isSameTeam` threw a NullPointerException for a null player; it now answers false.
- Fixed: `/f create` with a success result but no clan threw a NullPointerException and sent no reply; it now
  sends the error message. Unknown create states also get the error message instead of silence.
- `/f warp set` boundary is now a tested helper (`WarpsFeature.mayStore`): a clan at 16 warps can overwrite
  an existing warp but cannot add a seventeenth.
- `/f relations` message keys and placeholders are a tested helper (`RelationsFeature.messageKey` and
  `placeholders`). The requested-relation notice to the target clan is sent before the sender's reply.
- `/f stuck` teleports a clan member to the nearest safe ground when they are wedged in blocks. It searches
  `radius` blocks around the player (default 8, max 16), never picks lava, water, fire or cactus, and has a
  `cooldown-seconds` timer (default 300). Config: `stuck.yml`, toggle `enabled`.
- `/f kick <player> [reason]` accepts an optional reason (colour codes removed, capped at 120 characters). The
  kicked player sees the reason when online.
- Permission gates: a sender without the node for `delete`, `cooldown`, `god`, `fly` or `upgrades` now gets
  `factions.no-permission` ("You do not have permission to use this command.") instead of the clan-moderator
  notice from `features.no-permission`.
- Tests: `CommandPermissionTest` checks every gated subcommand against `CommandPermissions`, against the
  permission defaults in plugin.yml (staff nodes must default to op, player nodes to true), and checks that a
  sender without the node is denied before the handler runs.

## Upgrade notes

Read this section before upgrading. Each item is a user-visible change to config,
data, permissions, or behaviour. Nothing here was tested on a running server
(see `docs/VERIFICATION.md`).

### New config files (split from one `config.yml`)

The single `config.yml` was split into one file per feature (`5c83e9e`). On first
start, a legacy `config.yml` is migrated once into the feature files. New files
include `database.yml`, `redis.yml`, `holograms.yml`, `glow.yml`, `chat.yml`,
`claims.yml`, `claim-flags.yml`, `border-effects.yml`, `upgrades.yml`, `levels.yml`,
`quests.yml`, `perks.yml`, `webhook.yml`, `sounds.yml`, `menus.yml`, `map.yml`,
`relations.yml`, `roles.yml`, `war.yml`, `bank.yml`, `bank-interest.yml`,
`banklog.yml`, `audit.yml`, `chest.yml`, `homes.yml`, `warps.yml`, `tag.yml`,
`welcome.yml`, `stats.yml`, `playtime.yml`, `seen.yml`, `mute.yml`, `chatspy.yml`,
`inactive.yml`, `invite-expiry.yml`, `rejoin-cooldown.yml`, `creation-fee.yml`,
`description.yml`, `events.yml`, `extras.yml`, `general.yml`, `language.yml`,
`leaderboard.yml`, `autoclaim.yml`, `buffs.yml`, `claiminfo.yml`, `power.yml`,
`lang/en.yml`, `lang/es.yml`.

Config merging on start and on `/f reload` adds new keys and keeps your values and
comments. Check the console line `added N new key(s)` after the first start.
Keys you removed by hand may come back with their defaults; re-check each file.

### Renamed and replaced keys

- `holograms.yml`: the old `distance` (2.5) and `offset` (0.0) keys are replaced by
  `height-offset` (default `1.0`, blocks above eye level), `max-vertical-distance`
  (`6.0`, clamps the height offset) and `max-horizontal-distance` (`12.0`, the
  hologram is pulled toward the chunk centre at this range). If you set the old
  keys, set the new ones instead. Whether the merger removes the old keys was not
  checked; they may stay in your file and be ignored.
- Hologram placement moved to the centre of the player's chunk (`2a883d2`). Claim
  holograms are removed when the claim is released or the clan disbands.
- `show-on-claim-enter` in `holograms.yml`: old default `false`, new default `false`.
  Checked with `git log -p` on `holograms.yml`: the key was introduced as `false` in
  `d7a17b1` and stayed `false` through `2226ae8`, `66c485c` and `2a883d2`. The code
  fallback (`HologramService`, `config.getBoolean("show-on-claim-enter", false)`) agrees.
  No change to the value, so an existing file needs no action.
- `holograms.yml` old-to-new key values, for anyone who edited the old keys:
  `distance` was `2.0` (`d7a17b1`), then `2.5` (`2226ae8`); `offset` was `0.0`.
  New: `height-offset` `1.0`, `max-vertical-distance` `6.0`, `max-horizontal-distance` `12.0`.
  `distance` is not a rename of `max-horizontal-distance` (its meaning changed), and
  `offset` to `height-offset` changes the default from `0.0` to `1.0`, so no value is copied.
- Retired keys are listed in `services/DeprecatedConfigKeys.java`. On startup each
  config file that still has one logs a single warning naming the ignored keys. Nothing
  is deleted or rewritten; set the new keys by hand and remove the old lines yourself.
- Hologram and Dynmap text is per language. Set `lines` in `holograms.yml` to use
  your own text for every language.

### Database

- Migrations run on start. They are idempotent, but a stopped run can leave backup
  or shadow tables (MySQL). Back up before upgrading. Downgrading is not supported
  after a migration has run. See `docs/OPERATIONS.md`.
- Migrations added: players UUID key v2, invites composite key v2, faction `rally`
  column v2, player join history v1, marker preferences v1, `name_lower` lookup
  column and backfill, hot-path indexes (also with configured table prefixes),
  invite `expires_at` column, and the `_features` `setting_key` column widened from
  `VARCHAR(24)` to `VARCHAR(64)` on MySQL (see `DatabaseMigrationRunner`; the commit is not identified here).
- The players `CREATE TABLE` statement had a stray comma (`11a13fa`). Fixed; new
  installs were affected.
- SQLite index names are prefixed (`b2873fa`). Indexes created by older builds
  are not renamed.
- Storage is selectable: SQLite (default) or MySQL (`014e0fb`).

### Redis

- `redis.yml` `enabled` gates all Jedis use. Redis is created only when enabled
  (`820f87f`). Claim broadcasts publish right after the in-memory change, not
  inside the database write. A failed write publishes one undo (`f3a25d2`).

### Startup stage order

`onEnable` runs named stages in this order (`820f87f`):

1. `config` (required)
2. `services-core` (optional)
3. `database` (required)
4. `hooks` (optional): ProtocolLib, Dynmap, WorldGuard are constructed here, after
   the database connects
5. `services`, `tasks`, `listeners`, `commands` (optional)
6. `hooks-placeholders`, `feature-sync`, `hooks-economy`, `self-check` (optional)

A required stage that throws disables the plugin and runs `onDisable`. An optional
stage that throws is logged and startup continues. Soft-dependency classes are not
loaded unless the soft dependency is enabled. PlaceholderAPI, Vault, Dynmap and
the chat listener check `isPluginEnabled`, not plugin presence.

### Commands and chat

- `/c` with text that is not a subcommand is now sent as chat through
  `Player.chat`, so `chat.yml` routing applies (`f3a25d2`). Before, it showed usage.
  `/c` with no arguments still shows help, and known subcommands are unchanged.
- `/c` is a registered alias (`7052a89`, `a4da4af`). The `/f` command and its aliases
  are unchanged.
- Usage strings were corrected (`tpclaim` takes a required number, `/mineclans` is now
  `/f`, `Uso`/`Usage` mixing fixed in `messages.yml` and `es.yml`).

### Dynmap

- Dynmap listener registers only when Dynmap is installed (`0f17fae`).
- Marker sets are removed on plugin disable: `DynmapIntegration.cleanup()` runs in
  `onDisable` (`MineClans.java`, `cleanup()` deletes the marker set and drops queued
  edits). Markers are recreated on startup (`8097666`).
- Marker text is localized (`9f2d5b9`) and shows clan info.

### Permissions

`plugin.yml` now lists the `mineclans.*` permission nodes explicitly. The diff from the
initial commit adds nodes including `mineclans.upgrades`, `mineclans.autoclaim`,
`mineclans.relations`, `mineclans.roles`, `mineclans.map`, `mineclans.chatspy`,
`mineclans.banklog`, `mineclans.war`, `mineclans.tag`, `mineclans.welcome`,
`mineclans.playtime`, `mineclans.stats`, `mineclans.extras`, `mineclans.audit`,
`mineclans.mute`, `mineclans.color`, `mineclans.borders`, `mineclans.admin`,
`mineclans.fly`, `mineclans.god` and `mineclans.vanish`. Check the list in
`plugin.yml` before granting.

Audit (`PermissionDeclarationTest`): every `"mineclans.` literal in `src/main/java`
is declared in `plugin.yml`, except three non-permission strings (Dynmap marker id
`mineclans.claims`, SQLite file `mineclans.db`, system property
`mineclans.force_console_output`). Every declared node is referenced in code, either
directly or through a runtime prefix (`mineclans.power.` and `mineclans.power-multiplier.`).
Changes from the audit:

- `mineclans.admin` now has children `mineclans.admin.audit`, `mineclans.admin.cooldown`
  and `mineclans.admin.delete`. Before, a holder of `mineclans.admin` alone could not
  delete clans or clear cooldowns. Operators are unaffected (they have every node by default).
- New wildcards `mineclans.admin.*` (the three admin children, default `op`) and
  `mineclans.*` (every concrete node, default `op`). `mineclans.*` also grants the
  tiered `mineclans.power.*` and `mineclans.power-multiplier.*` nodes, so grant it only
  when that is intended.
- The README permission table already listed every node; it was checked against
  `plugin.yml` and needed no change.

### Behaviour defaults that changed

- Claim protections: server-wide claim protections and overclaim/death power rules
  were added (`459670d`). Hard claim limit added earlier (`f5b40b5`).
- Disband purges every clan-keyed table and clears caches (`6950b9a`). Clan
  creation can have a fee with disband refund (`ef6c06d`, `creation-fee.yml`).
- Chest saves are ordered per clan and retried on failure (`456a6e7`, `0b2d66f`).
- Upgrade refunds persist, and item costs match by name, lore and model (`0c02b19`).
- Perk purchases refund on save failure (`de93cf8`).
- Clan war payouts are gated (`064c066`).
- Bank interest adds atomically (`84e74b8`).

## Features

- Clan wars: scoreboard, optional bank interest, results with duration and money reward, history (`482b8e2`, `50abc8f`).
- Clan tags and member playtime (`ce20d52`).
- Explicit rank for promote and demote, playtime in stats and info, blacklist match modes (`291005a`).
- Clan home teleport cooldown (`7d06af3`); multi-home dashboard with home-slots upgrade (`abac12f`).
- Clan audit log, rejoin cooldown, clan chat mutes (`f65818c`); `/f cooldown clear` and kick mute clearing (`257e89f`).
- `/f banklog` history and inactive member kick (`4144d0a`).
- `/f stats` clan summary (`17f3f92`).
- Chat channels, role symbols, global clan tag (`587f59e`).
- Chat spy, member last-seen, chunk owner info (`c486a89`).
- Clan welcome title and optional creation fee with disband refund (`ef6c06d`).
- Packet-based claim borders and glow effects (`634d402`); claim particle cost reduced (`47b2130`).
- Claim holograms (DecentHolograms, FancyHolograms, PacketEvents) (`d7a17b1`, `2a883d2`).
- Claim stats hologram, menu polish and sounds (`2226ae8`).
- Upgrades GUI with levels and a paginated faction chest (`6559a03`); clan-bank upgrade payment (`66c485c`).
- Quests, perks, levels and webhook (`c8efe9a` WIP, `7ccfae7` merge); Spanish text in `0196d45`. Webhook blocks mention injection and caps embed length (`903046e`).
- Clan events system with API (`161afb1`, `d3008f2` adds rename, relation, war, home, bank and level-up events).
- Warps, claim flags, descriptions, leaderboard, invite expiry (`de92095`).
- Feature toggles and config validation (`55af9d6`).
- Relations, roles, map, autoclaim and extras (`b800c17`).
- Full Folia support via a runtime scheduler provider (`a2299cd`).
- Cross-server homes and active buffs over Redis (`0692e1a`, `a480974`), with the Redis caveats in the README.
- Initial feature set (2024 import): factions, ranks, chests, bank, Vault, claims, relations, events and API.

## Fixes

- Disbanded clans are no longer rewritten by async writers (`fa70535`); guard writes against disband (`444e8bb`); disband tombstones do not hold locks across slow writes (`e340919`).
- Claim writes are persisted through per-chunk lanes (`064c066`), and claim broadcasts are ordered after memory (`f3a25d2`).
- Quest and XP farming via place-and-break and clanmate or self kills (`cc722ab`).
- Serialized quest progress so concurrent flushes cannot double-reward (`ae28975`); XP retry after failed save (`974dd45`).
- Null guards in clan API and Redis player updates (`ba69083`).
- First-time players get a profile so they can create clans (`f32f558`).
- Online players always get a cached profile (`c24fd0d`).
- Perks load before the menu opens so owned perks are not lost or rebought (`32ba92a`).
- Per-victim kill cooldown (`e086a31`).
- Fixed self-relation and non-finite funds (`9f68b95`).
- Refuse invites to players in another clan; index unloaded clans safely (`cea823c`).
- Hardened `ModernArguments` null and bounds (`d23bec1`).
- Command arguments and blank tokens normalised (`0b22178`).
- Audit entries are recorded only after the action succeeds (`1ca8d36`).
- DB tick-thread warning is limited to the server tick (`4f13621`).
- Fixed `/c` usage display; `/c` alias registered in the command executor (`a4da4af`).
- Fixed `CREATE TABLE players` stray comma (`11a13fa`).
- Fixed `setting_key` too short for UUIDs on MySQL (migration in Upgrade notes).
- Power multipliers and tiers now match their permission nodes. Multipliers were read as
  `2.0` from `power.yml`, so the node built was `mineclans.power-multiplier.2.0`, which
  `plugin.yml` does not declare; holders of `mineclans.power-multiplier.2` never earned it.
  Whole numbers now build `mineclans.power-multiplier.2` (`utils/PermissionNodes`).

## Performance

- Claim border particles cost less (`47b2130`); particle lookups cached and claim chunk keys packed (`d0ceaae`).
- Skip same-block move events and avoid duplicate claim lookup (`a681a14`).
- Bounded caches and async rewards (`336e514`); bounded shutdown drain and per-player and per-faction cache release (`4c9344b`).
- Chunk lookup uses numbers instead of loading chunks (`f1a05a7`).
- Synchronous and blocking DB work moved off the server tick (`433ff05`, `f5556c4`).
- Claim writes and chest saves are batched or ordered (`064c066`, `456a6e7`).
- Async block updates for openables on chunk protection (`5df205d`).
- Hot-path indexes added (migration in Upgrade notes); `name_lower` lookup added (`7fbd1a1`).

Numbers were not measured for this changelog; see `docs/PERFORMANCE.md` and
`VERIFICATION.md` for what is and is not measured.

## Reliability and concurrency

- `TaskRegistry` and `OrderedLanes` serialize clan DB writes (`8324930`).
- Shutdown flushes are staged and hardened (`6280ac3`, `456a6e7`); executor shutdown is bounded (`0b2d66f`).
- Settle wars idempotently; merge playtime preload with flushes; guard mute join races (`b2873fa`).
- Player loading: an empty player is stored until loaded instead of blocking synchronously (`b085b50`, `c6f95d7`).
- Tolerate corrupt chest pages (`0b2d66f`); retry chest saves.
- Shutdown of Redis (`970ba3a`).
- Refund queue write-back failures reach the caller (`2541660`).
- Teleports are always synchronized (`4547976`).
- Startup stages isolate soft-dependency hooks (`820f87f`).

## i18n

- Message catalogs in `lang/en.yml` and `lang/es.yml`; quests, perks and levels in Spanish (`0196d45`).
- Hologram and Dynmap text per language (`66c485c`, `9f2d5b9`).
- Menu titles, protection text and hard-coded join and upgrade messages moved to catalogs (`f7d8553`, `233de63`, `186a36c`).
- Per-player language and colour formats (`3a23f21`).
- Clan MOTD and description keep colours (`612f413`).
- Catalog bracket balance and usage strings tested (`f3a25d2`).

## Tests

- About 740 `@Test` annotations in 108 test classes, counted from source, not from
  a run. See `docs/VERIFICATION.md`.
- New suites: `LifecycleSequenceTest`, `SoftDependencyIsolationTest`,
  `CatalogUsageTest`, `FactionsCommandDispatchTest`, `ClaimedChunksPersistenceTest`,
  `FeatureSyncTest`, `ReadmeConfigTableTest`, `SqlTablePrefixTest`.
- Surefire runs forks in parallel (`2833a13`, `TESTING.md`).

## Docs

- `README.md` rewritten and aligned with code (`5f2d6c8`, `afd5511`, `44a14f3`).
- `docs/ARCHITECTURE.md`, `docs/OPERATIONS.md`, `docs/PERFORMANCE.md`, `TESTING.md`
  added or updated.
- Config comments and message catalogs synced with code (`afd5511`).
- This changelog and `docs/VERIFICATION.md`.

## Build and release

- Versions: `1.0.3` to `1.2.1` appear in commit subjects.
- `pom.xml` declares the server API and soft-dependency libraries (including a `1.20.1-R0.1-SNAPSHOT` dependency).
  Build with `mvn -o clean install`.
