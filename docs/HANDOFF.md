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
- Homes, warps, `stuck`, description, tag, welcome, MOTD, bans, mute, rejoin cooldown, audit log, disband confirmation.
- Optional integrations, each behind a switch and a soft-dependency check: Vault (creation fee), Dynmap, BlueMap
  (opt-in, never run), PacketEvents (glow, holograms), ProtocolLib, Redis, MySQL and SQLite storage.
- Reload: `/f reload` (needs `mineclans.admin`) runs `ReloadPlan`: config, catalogs, presentation, features, tasks.
  Optional stages are isolated, so one failure does not stop the rest.

## Config files

| File | What it controls | Reload |
| --- | --- | --- |
| `general.yml` | Server id, name blacklist, clan-wide defaults | live |
| `database.yml` | SQLite or MySQL, table prefix, pool size | restart |
| `redis.yml` | Cross-server channel and auth | restart |
| `claims.yml`, `claim-flags.yml` | Claim rules, particles, protection switches | live |
| `protection.yml` | Ally and truce grants; structure-growth, projectile-interact, lectern | live |
| `trust.yml` | Claim trust on or off, max per clan, actions granted | live |
| `claim-alerts.yml` | Raid and intrusion alerts, cooldown, moderators-only | live |
| `disband-confirm.yml` | Two-step disband switch and window | live |
| `power.yml` | `power-loss-on-death` (0 disables), multipliers | live |
| `stuck.yml`, `creation-fee.yml`, `welcome.yml` | `/f stuck`, clan creation fee and refund, welcome text | live |
| `bluemap.yml` | BlueMap markers, `enabled: false` by default | live |
| `messages.yml`, `lang/en.yml`, `lang/es.yml` | Player text; both catalogs must share one key set | live |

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

## How it was verified here

- Maven is hook-blocked in the agent sandbox, so `mvn -o test` has not been run. Run it once where it is allowed.
- The javac route that works: compile `src/main/java` and `src/test/java` with `-source 8 -target 8` against the `~/.m2`
  jars: spigot-api 1.20.1, bungeecord-chat, HikariCP 3.4.5, sqlite-jdbc 3.46.0.0, mysql-connector-j 8.3.0, jedis 5.2.0,
  ProtocolLib 5.3.0, packetevents 2.14.0, VaultAPI 1.7, placeholderapi 2.11.5, guava 33.8.0-jre, snakeyaml 2.2,
  junit 4.13.2 and hamcrest-core 1.3. Put guava and snakeyaml 2.x first. Do not use the stale `MineClans-1.2.1.jar`.
- Result on 2026-12-04: 1243 JUnit 4 tests pass in that run. The earlier 45 failures came from old guava and
  snakeyaml jars on the classpath, not from the code.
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
