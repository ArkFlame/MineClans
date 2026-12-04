# Handoff

For whoever picks up MineClans cold. Read this page first, then `docs/VERIFICATION.md` section 2 (what has never run
on a server) and section 3 (the manual checklists). Nothing here has been seen on a live server with a client.
For the single hour-long run that covers the newest features (menus, bank, chest, kick path, achievements, claims),
use [`docs/LIVE-TEST-PLAN.md`](LIVE-TEST-PLAN.md).

## What exists

- Clans (`/f create|join|leave|who|list|members|invite|kick|promote|demote|transfer|rename|disband`), with the short
  alias `/c` (clan chat when given words, otherwise the same dispatch as `/f`). Aliases: `f c clans clan guilds guild factions`.
- Claims: `claim`, `claim fill` (one transaction, all-or-nothing), `unclaim [all]`, `claims`, `map`, `mapmode`,
  `tpclaim`, border particles, claim flags, trust (`trust`, `untrust`, `trusted`), claim alerts, autoclaim.
- Protection: `protection.yml` ally and truce grants, ender chest switch, structure growth, projectile interact,
  lectern, plus `claim-flags.yml` protections (explosions, vehicles, entity placement and block change, and more).
- Relations (ally, truce, enemy, neutral), roles, ranks and power, power loss on death (Redis publishes the change).
- Bank, bank interest, bank log, buffs, perks, quests, levels, clan events, melodies, leaderboard, stats, playtime.
  Perk purchases go through `PerkService.PurchaseGate` (one in-flight buy per clan) and `settlePurchase` (charge, save,
  refund on a failed save).
- Homes, warps, `stuck`, description, tag, welcome, MOTD, bans, mute, rejoin cooldown, audit log, disband confirmation.
- Newer feature set (each behind its own `enabled:` switch unless noted):
  - Clan compare (`/f compare <clan> <clan>`, `compare.yml`) and clan achievements (`/f achievements`, `achievements.yml`).
    Achievement rewards stay off until `rewards.enabled: true`. Titles are memory-only per clan (`ClanTitleCache`) and
    loaded on the database lane.
  - Daily login streak (`login-streak.yml`, off by default). Checked on join only.
  - Command shortcut rules for `/c` (`chat.yml` `command-alias`): only the allow-listed words run a subcommand.
    `ChatAliasRules` holds the pure rules; `FactionsCommand` routes through them. `/f` and the other labels are unchanged.
  - Role editor (`role-editor.yml`): the leader grid that `/f roles` opens. It uses the `mineclans.roles` permission.
  - Clan chat history (`chat-history.yml`, off by default): in memory only, replayed to a member on join.
  - Kill milestones (`kill-milestones.yml`): announced once per threshold, on the kill that passes it.
  - Respawn at clan home (`respawn-home.yml`, off by default).
  - Clan chat slow mode (`/f slowchat`, `slow-chat.yml`): in memory only, moderators and above are never slowed.
  - Menu lifecycle: a disband or `/f reload` closes open plugin menus through `OpenMenus` and `MenuLifecycleListener`.
- Optional integrations, each behind a switch and a soft-dependency check: Vault (creation fee), Dynmap, BlueMap
  (opt-in, never run), PacketEvents (glow, holograms), ProtocolLib, Redis, MySQL and SQLite storage.
- Reload: `/f reload` (needs `mineclans.admin`) runs `ReloadPlan`: config, catalogs, presentation, features, tasks.
  Optional stages are isolated, so one failure does not stop the rest.

## Config files

| File | What it controls | Reload |
| --- | --- | --- |
| `general.yml` | Server id, name blacklist, clan-wide defaults, home warmup, score weights | live |
| `database.yml` | SQLite or MySQL, table prefix, pool size | restart |
| `redis.yml` | Cross-server channel and auth | restart |
| `claims.yml`, `claim-flags.yml` | Claim rules, particles, protection switches | live |
| `claim-alerts.yml` | Raid and intrusion alerts, cooldown, moderators-only | live |
| `claiminfo.yml`, `autoclaim.yml`, `border-effects.yml`, `map.yml` | `/f claiminfo`, auto-claim, claim borders, ASCII map | live |
| `protection.yml` | Ally and truce grants; structure-growth, projectile-interact, lectern, ender chest | live |
| `trust.yml` | Claim trust on or off, max per clan, actions granted | live |
| `chatspy.yml` | Staff read-only copy of clan and alliance chat | live |
| `chat.yml` | Clan and alliance chat switching, `clan-tag` format, `command-alias` (`/c` allow-list) | live |
| `chat-history.yml` | Clan chat history in memory: on/off, `size`, `replay` on join (off by default) | live |
| `slow-chat.yml` | Clan chat slow mode (`/f slowchat`), held in memory | live |
| `kill-milestones.yml` | Kill-count announcements, `milestones` list (at most 10 read) | live |
| `respawn-home.yml` | Respawn at the clan home (off by default) | live |
| `achievements.yml` | Achievement tiers per track, `rewards.enabled` (off until set) | live |
| `compare.yml` | `/f compare` settings, `show-bank` | live |
| `login-streak.yml` | Daily login streak, `timezone`, `cap`, per-day rewards (off by default) | live |
| `role-editor.yml` | Leader-only `/f roles` grid: allow or deny per role, with its icons | live |
| `roles.yml` | Per-role clan permissions and leader overrides | live |
| `power.yml` | `power-loss-on-death` (0 disables), multipliers | live |
| `stuck.yml`, `creation-fee.yml`, `welcome.yml` | `/f stuck`, clan creation fee and refund, welcome text | live |
| `bluemap.yml` | BlueMap markers, `enabled: false` by default | live |
| `audit.yml`, `banklog.yml`, `bank.yml`, `bank-interest.yml` | Audit log, bank history and retention, bank and personal menus, interest (off) | live |
| `buffs.yml`, `perks.yml`, `quests.yml`, `levels.yml`, `upgrades.yml`, `events.yml` | Buffs, perks, quests, levels, upgrade tracks, clan events | live |
| `homes.yml`, `warps.yml`, `chest.yml` | Clan homes dashboard, named warps, shared chest | live |
| `war.yml`, `relations.yml`, `leaderboard.yml`, `stats.yml`, `seen.yml`, `playtime.yml` | War scoreboard and results, relations, `/f top`, `/f stats`, `/f seen`, member playtime | live |
| `tag.yml`, `description.yml`, `extras.yml`, `mute.yml`, `rejoin-cooldown.yml`, `inactive.yml`, `invite-expiry.yml`, `disband-confirm.yml` | Clan tag, description, MOTD and bans, chat mutes, rejoin cooldown, inactive removal, invite expiry, two-step disband | live |
| `holograms.yml`, `glow.yml`, `sounds.yml`, `menus.yml` | Claim holograms, member glow, sound cues, each menu switch | live |
| `webhook.yml` | Discord-compatible webhook (off by default) | live |
| `messages.yml`, `lang/en.yml`, `lang/es.yml`, `language.yml` | Player text and language choice; both catalogs must share one key set | live |
| `plugin.yml` | Plugin descriptor: command aliases and permission declarations | build time |

Restart-only keys are listed in `ConfigService.RESTART_REQUIRED`. A reload that changes one of them prints it in the
reply and logs a warning; the old value stays until restart. Every other switch above is read on use.

## First things to live-test, in priority order

1. Startup stage order on `onEnable` (VERIFICATION item 10). Everything else depends on it.
2. `/f reload` after editing `protection.yml`, `trust.yml` and `claim-flags.yml`. Confirm the change applies with no
   restart and that a restart-only key is named in the reply.
3. Claim trust (item 20): trust, untrust, trusted, and an enemy owner refusing the trust.
4. Claim fill (item 21) on open ground and on walled ground, then unclaim all.
5. Ally and truce grants (item 16), then the ender chest switch (item 17).
6. Projectile interact and lectern (`protection.yml`). These have no checklist item yet: fire arrows at a lever and a
   button in an enemy claim, and take a book from a lectern as an outsider.
7. `/f stuck` (item 14) and claim alerts (item 19).
8. Power loss on death with Redis on two servers (item 18, needs Redis).
9. Creation fee charge and refund (item 15, needs Vault).
10. The visual items 1 to 6 (border particles, holograms, sounds, upgrade menu, chest pages).
11. The newer features are in `LIVE-TEST-PLAN.md`: `/c` allow-list routing and kill milestones (P3.2), slow chat
    (P3.4), chat history (P3.5), respawn at clan home (P3.6), menus closing on disband and reload (P3.7), login streak
    and achievements (P1.7), compare (P3.3) and the role grid (P3.1).

## Rename name-copy audit and MOTD (latest pass)

Every copy of a clan name was traced. `ClanRenameRefresh` (services) runs the hooks after a rename; `ClanRenameRefreshTest`
checks each hook is called with fakes, and that one failing hook does not stop the others.

Refreshed on rename: Dynmap and BlueMap markers (the description line and, since the disband/throttle pass, the Dynmap
label through `DynmapIntegration.syncMarkerLabel`; BlueMap rebuilds its shape each flush), live claim holograms (`HologramService.refreshClan`, rebuilt on each viewer's thread),
leaderboard pages (`LeaderboardFeature.invalidateCache`, the cache is now static). The faction name index, the database
row, the Redis name and the audit row were already handled by the rename path.

Checked and needing no refresh: chat format and placeholders (read the name on every use), relations, invites and join
requests (keyed by clan id or player name), bank and audit logs (history keeps the old name by design), the achievement
title cache (holds no name), the clan tag (separate from the name), welcome titles (stored text), scoreboards, tab list and
nametags (the plugin writes none).

Declined: open inventory titles. Bukkit cannot change the title of an open inventory, so menus show the old name until
they are opened again. Closing them would interrupt players for a cosmetic copy.

Unverified: the marker label, the hologram rebuild and the leaderboard refresh were checked by reading code, not on a
live Dynmap, BlueMap or Folia server. See LIVE-TEST-PLAN P3.10.

Found and fixed in passing: the in-memory ban-name cache of a disbanded clan was never cleared (`ExtrasFeature.forgetClan`
is now called from the lifecycle forget path).

Unverified for MOTD: join display timing on Folia (runForEntityLater). The per-player throttle is now `MotdJoinThrottle`
(unit-tested with a fake clock across quit and rejoin); the live rejoin is still unchecked.
`/f disband` relies on the lifecycle forget path; confirm the feature rows of a disbanded clan are removed with the clan.

## Disband purge, throttle and static-map audit (resolved)

Resolved in this pass, each with a test that failed first:
- Dynmap marker label kept its creation-time name after `/f rename`. `DynmapMarkerLabelTest` (proxy fake).
- MOTD join throttle map: records inside the window survived quit forever. `MotdJoinThrottleTest` (fake clock): join
  sweeps expired records, quit drops expired ones, hard cap `MAX_TRACKED`.
- `JoinRequestFeature` per-clan request-name cache and alert cooldown survived a disband. `JoinRequestClanForgetTest`.
- `ClanDataPurgeTest.everyTableWithAClanColumnIsProbedOrAllowListed`: any SQLite table with a `faction_id` or `clan_id`
  column must be probed or allow-listed. It found `clan_achievements` was purged but never tested; now seeded and probed.

Checked, no leak: every SQLite table in `ClanDataPurge` (purge runs in one transaction); chest pages, relation requests,
join history, quests, perks, upgrades, progress, bank log, war rows; kept on purpose: war history, playtime, marker
preferences, player links, wallet refunds. Feature rows (motd, bans, homes, warps, roles, join requests, kill milestones)
live in `factions_features` and go with `removeFaction`. Static and instance maps checked by grep: `DisbandTombstones`
(TTL prune), `DisbandConfirmation` (prune past threshold), `FactionPlayerManager.online` (quit), `HomesFeature`,
`SlowChatFeature`, `MuteFeature`, `KillMilestoneFeature`, `LanguageService` (quit), `FactionBenefitsManager` (chunk
removal on move/quit), `PerkService`, `QuestService`, `RolesService`, `ClanLevelService`, `LeaderboardManager` (forget
path). Bounded by config or class names: `ParticleUtil`, `PacketParticleUtil`, `Titles`, `SoundUtil`, `RanksDAO`
`UNKNOWN_RANKS`, `KillMilestoneFeature.WARNED`, `AchievementRewards.WARNED`.

Declined: member leave/kick deleting `claim_trust` rows. Trust is refused for members (`targetIsMember`), so a leaving
member has no grant to remove; the join path already calls `forgetPlayer`. Leave and kick do not change that.

Unverified: pending join requests a player left behind when they join another clan (the request rows are keyed by clan
and name). The accept path was not read in this pass.
Unverified: the Dynmap label on a live server, the MOTD rejoin on a live server.

## Known limitations

From VERIFICATION section 2, none of these has run on a server:

- Claim border particles: the packet logic is tested, the client view is not.
- Holograms with DecentHolograms, FancyHolograms or PacketEvents: no backend has run; placement maths is tested only.
- Sounds: the version-safe fallback names have not been heard on each Minecraft version.
- Upgrade menu and chest pagination: layout and click feel are untested.
- Redis cross-server (clans, homes, buffs, claim broadcasts, power): no two-server run.
- MySQL migrations, including the `setting_key` VARCHAR widening: only SQLite is exercised by tests.
- Folia region behaviour: the `FoliaScheduler` code has never run on Folia.
- Startup stage order: unit tests check the sequence; the real `onEnable` has not been observed.
- PacketEvents glow and holograms: need the real library and a client.
- Dynmap marker cleanup on disable and recreation on start: the web map result is unchecked.
- BlueMap markers: written from the BlueMap API docs without a jar; never run against BlueMap.

Other open items:

- Death and kill tests exercise the seams (`DeathPorts`, `KillPorts`), not the real listeners.
- The `addDeath` path logs only an `ERROR` result; a production warning log is still missing.
- Projectile and lectern protection: unit-tested rules only. The projectile listener is registered only after a
  `getHitBlock` probe (1.11+) and the lectern listener only when its event class exists (1.14+). Check on an old server
  that nothing breaks and the log says why.
- Perk purchases: the in-flight gate and charge order are tested with fakes (`PerkServicePurchaseTest`, including two
  concurrent buys that charge once). A double click through the real `PerkService` is not tested: `PerksMenu.Host`
  does not reach it, and `PerkService` needs a running plugin to construct.
- Menu close paths (`OpenMenus`, `MenuLifecycleListener`) are tested through a host seam. The real `Menu` and clan chest
  holders need a server to construct, so the fake holders stand in for them.
- Slow chat, chat history, kill milestones and respawn-home: state is memory only (slow chat, chat history) or read
  per event (kill milestones, respawn-home). None has run with a real player. Slow chat's send map is pruned once a
  minute; a stale entry never gives a wait, so this does not change behaviour.
- Achievement titles: the placeholder returns empty on the first request for a clan and the title after the database
  lane loads it. A title shown on the scoreboard can lag by one refresh.
- `MineClansPlaceholder.title()` allocates a small lambda per call (see PERFORMANCE.md section 16). Not fixed.

## How it was verified here

- Maven is hook-blocked in the agent sandbox, so `mvn -o test` has not been run. Run it once where it is allowed.
- The javac route that works: compile `src/main/java` and `src/test/java` with `-source 8 -target 8` against the `~/.m2`
  jars: spigot-api 1.20.1, bungeecord-chat, HikariCP 3.4.5, sqlite-jdbc 3.46.0.0, mysql-connector-j 8.3.0, jedis 5.2.0,
  ProtocolLib 5.3.0, packetevents 2.14.0, VaultAPI 1.7, placeholderapi 2.11.5, guava 33.8.0-jre, snakeyaml 2.2,
  junit 4.13.2 and hamcrest-core 1.3. Put guava and snakeyaml 2.x first. Do not use the stale `MineClans-1.2.1.jar`.
- Result on 2026-12-04: 1729 JUnit 4 tests pass in that run (javac, `-proc:none`). The earlier 45 failures came from old
  guava and snakeyaml jars on the classpath, not from the code. The `PERF16` micro-benchmarks print their numbers into
  the test output (PERFORMANCE.md section 16).
- Tests run without a Minecraft server. Bukkit types are real API jars, but no world, player or client exists.

## Proposed seams in MineClans.java (not split)

`onEnable` is already a 22-line sequence of `enable*Stage` calls, so the stage methods are the seams. The largest
bodies, measured on 2026-12-04, are the candidates for a later pass, and none of them was split because no
characterization test pins their order yet:

- `syncTasks()`: done. The body moved to `TaskRegistration.sync`, with `Sink`, `Settings` and `ClanEvents` seams, and
  `TaskRegistrationTest` pins the start, stop and restart order per toggle combination.
- `enableListenersStage()` (about 40 lines): the listener registration order matters for priorities. Seam: keep the
  order, move each conditional `registerEvents` block into its own helper, as the `enableStructureGrowthGuard`
  family already does.
- `onDisable()` (about 15 lines) delegates to `stopTasksForShutdown`, `detachIntegrationsForShutdown`,
  `drainDatabaseExecutorForShutdown`, `closePoolsForShutdown`, `closeOpenFactionChests` and `flushDurableState`. That
  order is already a seam; a `ShutdownSequenceTest` exists for it.

Before splitting any of these, add a test that records the call order (the `LifecycleSequence` and `ReloadPlan` tests
are the pattern to copy).

## Candidates to delete

Dead-code scan on 2026-12-04 (zero-reference checks over `src/main`, `src/test` and the bundled YAML). Removed in that
pass: `PacketParticleUtil.getEnum`, `modernlib/utils/ServerUtils.java`, `modernlib/utils/PotionEffects.java`,
`modernlib/utils/DateUtils.java`, and the
`factions.claim.fill-rolled-back` key (messages.yml, lang/en.yml, lang/es.yml). Nothing else met the zero-reference bar.

- Message keys: a literal-only search reports about 640 `lang/en.yml` leaves as unused, but most are built at runtime
  (`BASE_PATH + "icon." + type.key()` in `menus/UpgradesMenu.java:150`, `"line-" + status(...)` in
  `features/WarsFeature.java`, `"objective_types." + name()` in `commands/subcommands/FactionsEventCommand.java:68`,
  `path + ".lore"` in `menus/PersonalBankMenu.java:190`). Removing a key needs a runtime key-usage audit first.
- Message key audit (2026-12-04, `CatalogKeyUsageTest`): every literal `getText("...")` key exists in `lang/en.yml` and
  `lang/es.yml`, and every key under a namespace the code names literally is present in both. The runtime-built prefixes
  found in `src/main/java` are: `features.` (`PluginFeatureSeam`, `"features." + key`), `features.perks.`,
  `features.war.`, `features.stats.`, `features.banklog.`, `factions.event.` (via `basePath`), `factions.<command>.`
  (one per subcommand, e.g. `factions.leave.`), `factions.claims.menu.`, `factions.buffs.activated_other.`,
  `holograms.upgrade-names.`, `homes.menu.` (via `PATH`), `menus.upgrades.label.`, `menus.upgrades.icon.`,
  `menus.upgrades.next_effect.`, `menus.members.`, `usage.`. Keys under any of these are not reported as unused.
  Outside every dynamic prefix, a full-path and leaf-name search finds no unreferenced key in `messages.yml`,
  `lang/en.yml` or `lang/es.yml`. The only near misses are the seven `factions.event.objective_types.*` names, which
  are built from `FactionsEventCommand`'s `basePath`, so none was removed.
- Config keys: no key in the bundled feature YAML is proven unread. `protections.armor-stands` is read as
  `settings.flag("armor-stands")` in `listeners/ChunkProtectionListener.java:149`.
- Classes: a word search for every top-level class name found `ServerUtils`, `PotionEffects` and `DateUtils` with no
  reference outside their own file (all three removed). The `FactionsXCommand` classes are referenced once from
  `commands/FactionsCommand.java`, so they are live.
- Private methods: 571 names were checked. Only `getEnum` had zero references. Names with one call site are live. The
  check does not separate same-named overloads or methods in other classes.

## Clan nametag and tab colour: declined (not safely feasible without a live server)

Task: an opt-in `nametag.yml` (default `enabled: false`) that prefixes the clan tag through Bukkit scoreboard teams per
viewer. It was evaluated and not built.

What the project has: PacketEvents soft-hook code (`holograms/PacketEventsBackend`, `effects/PacketGlowRenderer`,
`effects/PacketBorderRenderer`). There is no Bukkit scoreboard, team or tab integration anywhere in `src/main/java`.
So the feature would be new, not an extension.

Why it was not built:
- Per-viewer teams need a separate `Scoreboard` for each viewer, applied with `viewer.setScoreboard`. That replaces the
  viewer's board. Any scoreboard or tab plugin already owns that board, and this plugin cannot see a plugin that sets
  its board later. The "no other owner" rule can only check the main board, so it cannot be enforced safely.
- 1.8 caps a team prefix at 16 characters. Clan tags would need clamping there, which changes what the tag says.
- Folia: `setScoreboard` and team membership changes must run on the viewer's entity scheduler. The current code has
  no such path, and the existing scheduler provider is not per-entity for this.
- Verifying it means seeing nametags in a running game. This work had no live server, and the rules here do not
  allow a feature to be marked done on compilation alone.

Nothing was added: no `nametag.yml`, no config row (`ReadmeConfigTableTest` would require one), no code.

Next step if this is revisited: a scoped spike on a Folia-capable test server, with the owner check based on
`Bukkit.getScoreboardManager()` plus a list of known scoreboard plugins from `plugin.yml`'s soft-depends, and a
written 1.8 clamp rule. Keep it opt-in.

## Review history

Each fix below was made with a test that failed first, unless the item says otherwise. Only the items under "Open" are unresolved.

### Resolved in the 2.0.0 pass

- A chest page that saves on a retry from the parked queue now publishes the Redis chest refresh, as a first save does. Before, other servers kept the older chest until their next read. `ClanChestOps.retryParkedPages`, test `ParkedChestPagesTest.heldEntryKeepsTheFactionSoASuccessfulRetryCanPublishItToOtherServers`.
- The severe log for a parked chest page names the clan id, the clan name and the page number.
- A join request left at a clan is dropped, not turned into an invite, when the requester has joined another clan since asking. `JoinRequestRules.inviteOnAccept`, test `JoinRequestRulesTest`.
- `FactionBenefitsManager` chunk index: a prune of an emptied chunk could race an add to the same chunk and drop the player from the index. Index mutations now hold the manager lock, and a location with no world clears the player's entry. Test `FactionBenefitsManagerTest.concurrentMovesKeepTheChunkIndexConsistent` is a stress guard; it can pass without the lock, so it is not proof of the race.
- `QuestsMenu` has one constructor that takes a viewer. `QuestsFeature` passes the player, so the title uses the viewer's language instead of the default. The null-viewer overload is gone.
- `MembersMenu.handleClick` removed. It had no caller: page clicks go through the click listener.
- Thirteen leaf classes marked `final` to clear `this-escape` lint with no behaviour change. Classes that are subclassed (`Menu`, `MenuItem`, `ModernCommand`, `ConfigWrapper`) or subclassed by tests (`DatabaseProvider`, `ClaimedChunks`) stay open.

### Resolved earlier

- Chest saves: a failed save is held in memory and retried through the sequencer (`ParkedChestPages`). The retry delay runs on a timer thread, not on the database lane (`ChestSaveSequencer`, commit 9382017).
- Bank deposits and withdrawals: a throw after the charge refunds the player or keeps the clan debit, and the call is classified as clean refusal or uncertain (commits 393734a and acd3a05).
- Dynmap and BlueMap: a missing scheduler no longer throws or runs flushes on the wrong thread. `DynmapIntegration.scheduleFlush`, `BlueMapIntegration.enqueue`.
- `DatabaseMigrationRunner`: MySQL players and invites key migrations build a shadow table, check row counts and swap with one atomic rename. A failing migration logs at severe with its id and stops the later ones for that start.
- `DatabaseProvider.withTransaction` rolls back on any `RuntimeException`, not only on `SQLException`.
- `ClanEvent.finish` is a compare-and-set (`claimEnd`), so two region threads cannot pay the winner twice. `ClanEventScheduler.tick(now)` reads each field once; `ClanEventManager` publishes an immutable table.
- `FactionMessageSub.onMessage` tolerates a message with no sender separator or a truncated packet, so one bad message no longer ends the Redis subscription.
- `PendingServerReplies.ask` adds to its queue inside `compute`, so a reply that arrives at the same moment is not lost.
- `AchievementRewardService.settle` remembers a reached tier only after the grant write succeeds (`5598e3c`).
- Achievement and login-streak money that is NaN, infinite, negative or huge pays 0 with a one-time warning (`8766e7a`). Reward commands replace `%clan%` with a sanitised name (`AchievementRewards.command`).
- `LoginStreakService.claim` is guarded by a striped per-player lock (`244da59`).
- `ClanAchievementDAO.grantIfAbsent` treats only MySQL error 1062 as "already granted" (`5038c11`).
- `ClaimTrustFeature.trust` re-checks membership inside the database write (`2c47040`).
- Economy calls check whether the player is online on the player's thread, not the economy thread (`e7acc12`).
- A held Vault refund that throws is logged at severe, and the player is refunded when the clan store throws after the charge.

### Resolved in this pass (after 2.0.0)

- Held chest pages are persisted in `chest_parked` (migration `2026_12_04_chest_parked_v1`, dialect upsert on SQLite and MySQL). They reload on the first chest activity after a restart and are retried then. A row is deleted when its save settles, when the clan is disbanded, or never while a newer held copy still needs it. `ParkedChestRestartSqliteTest` restarts a real SQLite file four ways. The retry itself is covered by `ParkedChestPagesTest`. Commit 12dcbe0.
- Dynmap and BlueMap: a claim whose new owner is not in the faction cache removes the old marker. It used to keep the previous owner's marker. `MapMarkers.claimAction`, test `MapMarkersTest`. Commit 697db03.
- `RedisJedis` reconnects back off from 1 second to 30 seconds, a connection that was up resets the schedule, and each outage logs once (`nextReconnectDelay`, test `RedisReconnectBackoffTest`). Publish failures log once per outage. Commit a03a2b0.
- Deprecation: `PlayerInteractEvent.isCancelled` is read through `Cancellable` in `ChunkProtectionListener` (two calls, no behaviour change). Commit e6ffbb6. The other deprecation warnings are in the table below.

### Checked in this pass, no defect fixed

- `RedisJedis` creates the pool once and keeps it, so a reconnect does not leak a pool. `close()` runs after `stop()` and the publisher drain, so publishes finish before the pool closes.
- v2 migrations other than players and invites: `pending()` records an id only after its body succeeds, and every body is `CREATE TABLE IF NOT EXISTS`, an index created only when missing, or an `ALTER` guarded by a column check. Every indexed column is `CHAR(36)`, a `VARCHAR` of 64 or less, or `BIGINT`, so each index is far under the 3072-byte limit at utf8mb4. No new name is a reserved word on MySQL.
- `MapMarkers` disband, unclaim and rename: disband and unclaim go through `removeFromMemory`, which calls `dynmapRemoved` on every chunk. Rename goes through `ClanRenameRefresh.claimMarkers`, so marker labels follow the new name.

### Open

- Redis: a publish that runs before the subscriber thread creates the pool is dropped without a log. The window is the startup gap only. Creating the pool in the constructor would close it.
- BlueMap: `enqueue` drains the pending batch when there is no scheduler and the caller is off the server thread. Queued marker edits, including removals, are dropped and a removed claim can stay on the map until the next refresh. Fixing it needs a re-arm design, so it is not changed here.
- Claim markers for an uncached owner are removed (see the resolved list), so the claim is missing from the map until the next refresh. A refresh runs on enable and on load, not when the owner's faction later loads.
- Dynmap and BlueMap `start()` runs once, so a config reload cannot enable a map layer that was off at startup.
- `MapMarkers.blueMapSetId` maps distinct world names such as `a.b` and `a_b` to one set, and a null world collides with a world named `unknown`.
- `DatabaseMigrationRunner.tableExists` passes the table name as a `LIKE` pattern, so `_` matches any character. With the configured prefixes this has not caused a false match, but it is not escaped.
- `migrateHotPathIndexes` marks itself applied even when `ensureIndex` skipped a missing table. All of those tables are created earlier in `createTables`, so this is not reachable in the normal start order.
- `EconomyThread.await` rethrows a failed hop's cause, and the bank code turns a throw into a refusal at the adapter. A non-Vault economy adapter that throws on a clean refusal would be reported as uncertain. Not tested against a second economy adapter.
- `BankMoveFlow` and `ClanBankOps.deposit` are reviewed only on the refund path.
- Lint: `javac -Xlint:deprecation` on `src/main` reported 35 warnings before this pass and reports 33 now. The 2 `PlayerInteractEvent.isCancelled` warnings were fixed. The 33 left are below. Every one is either a legacy Bukkit or Bungee call that has no replacement on every supported server version, or a replacement that changes behaviour.

| Where (src/main/.../) | Deprecated call | Why it stays | Minimum version for the replacement |
| --- | --- | --- | --- |
| `utils/Titles.java` (lines 9-11, 125, 127, 211, 220; 19 warnings) | Bungee `ChatMessageType`, `TextComponent`, `ComponentSerializer`, `fromLegacyText`, `toString(BaseComponent)` | The packet fallback for servers without the Spigot title API builds Bungee components. Adventure is not on Spigot before 1.16. | Adventure: Paper 1.16.5 or Spigot with Adventure. Spigot 1.8 has no other component type. |
| `services/PerkService.java:385` | `LivingEntity.addPotionEffect(PotionEffect, boolean)` | The `force` flag replaces a stronger effect. The one-argument form drops that behaviour. | Same method, one-argument form, Bukkit 1.8 (behaviour change, not made). |
| `features/ExtrasFeature.java:149,176`, `features/RejoinCooldownFeature.java:127`, `features/MuteFeature.java:288`, `commands/subcommands/FactionsPowerCommand.java:44` | `Bukkit.getOfflinePlayer(String)` | These take only a name. `getOfflinePlayer(UUID)` needs an id the call sites do not have, and the name lookup can read the server cache or the network. | `getOfflinePlayer(UUID)`, Bukkit 1.8. Needs a name-to-id source first. |
| `hooks/ProtocolLibHook.java:194` | `Block.getData()` (legacy data byte) | Used for the legacy block data the packet code compares. | `Block.getBlockData()`, Bukkit 1.13 (the flattening). |
| `menu/FactionsClaimsInventoryMenu.java:143` | `new ItemStack(Material, int, short)` | The short is a legacy durability. | `new ItemStack(Material, int)` plus `Damageable`, Bukkit 1.13. |
| `modernlib/menus/items/MenuItem.java:31,51` | `ItemStack.setDurability(short)`, `getDurability()` | Durability is legacy on Bukkit before 1.13, and this class supports those servers. | `Damageable.setDamage` and `getDamage`, Bukkit 1.13. |
| `listeners/ChunkProtectionTargets.java:92` | `org.bukkit.material.MaterialData` | Legacy block-data type used in the target table. | `BlockData`, Bukkit 1.13. |
| `listeners/PlayerKillListener.java:27` | `World.getGameRuleValue(String)` | Name lookup of a game rule. | `getGameRuleValue(GameRule)`, Bukkit 1.13. |
| `utils/particle/ParticleUtil.java:71`, `modernlib/utils/Effects.java:41` | `Player.playEffect(Location, Effect, int)` | This is the fallback for servers without the particle API. `ParticleUtil.getParticleOrEffect` already chooses between them. | `Player.spawnParticle`, Bukkit 1.9, for the particle cases only. |

Commit e6ffbb6 fixed the `ChunkProtectionListener` pair. The minimum versions are taken from the Bukkit and Spigot API history, not checked against each jar, so confirm one before a replacement is written.
- Lint, declined: 6 `this-escape` warnings remain on classes that are subclassed (see above).

### Checked, no defect found

- `ClanEventManager.loadConfiguration`: `Collectors.toMap` cannot throw here. The mapper never returns null and the keys are unique.
- `ClanAchievementDAO`: duplicate handling is limited to MySQL 1062.
- `MineClans.onDisable` stage order: chests close first, then tasks stop, flush, detach, drain the executor and close pools. Chest saves during shutdown run inline.
- Per-player static maps in `HomesFeature`, `SlowChatFeature`, `MuteFeature` and `KillMilestoneFeature` each have a removal path (quit, prune or expiry).
- `MineClansPlaceholder.onPlaceholderRequest0`: null player guarded, exceptions caught, unloaded data resolves to empty.
- `ClanEvent.isActive` is an `AtomicBoolean`, `objectives` is a `ConcurrentHashMap`.
- `WarService` (settle hops, claim by row removal, rollback on a failed winner credit, announcements only after admitted writes): read in the adversarial pass, no defect confirmed by a test.
