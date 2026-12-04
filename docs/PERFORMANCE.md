# MineClans performance audit

Scope: a code-reading audit of per-tick, per-move and per-event hot paths, plus
UUID and faction-keyed memory. No server was run and no profiler was used, so
every finding is from reading the code. Numbers are not measured.

## Login streak and achievement rewards (2026-12-04)

Scope: code reading only. No profiler was run and no numbers are measured.

- No periodic task is added. Nothing here runs on a timer.
- Login streak: when `login-streak.yml` is disabled (the default), the join path returns before any database call. When
  enabled, each join does one read on the database lane, and one write only on a new local day.
- Achievement rewards: off by default. When on, the clan's tiers are checked on `/f achievements` and on member join:
  one stats read and one insert-if-absent per tier that is due. Titles are read from memory.
- Money and reward commands run on the economy thread and on each player's own thread, so no Bukkit call runs on
  a foreign thread (Folia-safe).

## Changes made

### 1. Particle spawning (biggest per-second cost)

Subsystem: claim border particles (`ClaimedChunksParticleTask`, 1 s interval, for each
map viewer). Each viewer draws up to 9 claimed chunks x 3 Y levels x 36 points, which
is up to about 972 particle calls per viewer per second.

Before:
- `ParticleUtil.getParticleOrEffect` called `Particle.valueOf(name)` and then
  `Effect.valueOf(name)` for every particle. Both throw `IllegalArgumentException` on a
  miss. The same-faction names are `VILLAGER_HAPPY` and `HAPPY_VILLAGER`, and the first
  one is a miss on modern Bukkit, so each particle threw at least one exception and
  often two.
- `PacketParticleUtil.spawnParticle` ran first on every particle. On modern servers the
  legacy `net.minecraft.server.<ver>.PacketPlayOutWorldParticles` class does not exist,
  so each call threw and swallowed a `ClassNotFoundException` before falling back.
- Type dispatch used `getClass().getSimpleName().equals(...)` on every particle.

After:
- `ParticleUtil` caches the resolved `Particle`/`Effect` per name, including a sentinel for
  names that match neither. Each name is resolved once. Lookups are a map get.
- Type dispatch uses `instanceof`.
- `PacketParticleUtil` sets a volatile flag the first time the packet class is missing and
  returns early on later calls.

Expected effect: removes the per-particle exception throws and reflection failures. Exact
gain is not measured.

The number of particles drawn is addressed in section 5.

### 2. Claim lookup on block and move events

Subsystem: `WorldChunkMap`, used by `ChunkProtectionListener` (every block break, place,
piston, fluid, fire and hopper check) and by `PlayerMoveListener` on chunk crossings.

Before: `getChunk` walked four nested `ConcurrentHashMap` levels and boxed `x` and `z` as
`Integer` objects. Values outside -128..127 allocated on every lookup.

After: the innermost level is keyed by a `long` packed as `(x << 32) | (z & 0xFFFFFFFF)`.
Lookups do three map hops. The public API is unchanged. Distinct coordinate pairs always
produce distinct keys, which is covered by a unit test.

Correction, resolved (section 7): the innermost map was still `Map<Long, ...>`, which boxed
the packed key (about 51 bytes per `getChunk`). It is now a primitive-keyed `LongObjectMap`
behind a read/write lock, and a steady-state lookup allocates 0 bytes.

### 3. `ChunkCoordinate.hashCode`

Subsystem: every `HashSet`/`ConcurrentHashMap` use of claim records (`allChunks`, faction
chunk sets).

Before: `Objects.hash(...)` allocated a varargs array and boxed `x` and `z`.
After: the same fields are combined by hand with the same semantics. `equals` is unchanged.

### 4. Tests

- `WorldChunkMapTest` gained cases for packed keys with negative and far coordinates,
  emptying and refilling a world, and hash equality for equal chunks.

### 5. Claim border particles: geometry, gating and caps

Subsystem: `ClaimedChunksParticleTask` with the pure geometry in
`claims/ClaimBorderGeometry`. Settings live in `claims.yml`.

Before: every map viewer redrew every claimed chunk in a 3x3 neighbourhood, every
second, on all sides of each chunk. Each chunk drew 4 edges x 9 samples x 3 Y layers.
Shared edges between adjacent own claims and edges that border another claim were drawn
twice or drawn although interior. Each draw allocated a new `Location` per chunk border.

After:
- Geometry is pure Java with no Bukkit types. It walks the viewer's chunk neighbourhood
  nearest ring first. An edge between two chunks of the same owner is skipped. An edge
  between two different owners is drawn once, by the chunk that comes first in
  `(chunkX, chunkZ)` order. An edge to an unclaimed chunk, or to a claim outside the
  viewer's radius, is drawn by the claimed side.
- Each drawn edge emits samples on a half-open range `[start, end)`. A closed loop of
  drawn edges therefore has one sample per corner and no duplicate corners.
- Output goes into a reusable `Points` buffer sized to the cap. No per-draw arrays.
- A `Location` is reused for the whole draw. Settings are read once per timer run.
- Gating: the timer runs every 10 ticks on the global thread. Only map viewers get a
  region task (`MineClans.runForEntity`). A viewer is redrawn only when they changed
  chunk or when `claims.particle-refresh-ticks` (default 20) have passed since the last
  draw. A viewer who turns map view off loses their state at the next timer run.
- Settings in `claims.yml`, each clamped in code and validated by `ConfigValidator`:
  - `border-particles-enabled` (default `true`): off turns the whole task into a no-op.
  - `particle-density` (default `0.5`): particles per block along an edge. 0.5 is one
    sample every two blocks, which matches the old step. Clamped to 1/16 through 1.0.
  - `view-distance-chunks` (default `1`): chunks around the viewer. Clamped to 0 through 4.
  - `max-points-per-player` (default `400`): cap on particle spawns per viewer per draw.
    Each sample is spawned on 3 Y layers, so the buffer holds `400 / 3` = 133 samples.
  - `particle-refresh-ticks` (default `20`).
- The tick thread no longer reads player locations. The region thread does that, as
  Folia requires.

Expected effect, by counting and not measured: a single isolated claim with the default
settings draws 32 samples, down from 36 per Y layer. A 3x3 block of one owner draws 96
samples on its outer boundary, down from 9 chunks x 4 edges x 9 = 324 before. The
spawn cap bounds the worst case at 400 spawns per viewer per draw. Redraw frequency is
now event-driven for stationary viewers, not one draw per second for everyone.

Visual change: the drawn set is smaller. Interior lines between own claims disappear, and
a shared border with an enemy is drawn once, not twice. This needs a check on a live
server before it is treated as accepted.

Tests: `ClaimBorderGeometryTest` covers shared same-owner edges (with and without the
neighbour in view), a single shared enemy edge drawn once and in the drawing claim's
style, enemy edges to out-of-view neighbours, the outer boundary of a 3x3 block, corners
appearing exactly once, the nearest-ring-first cap, the hard capacity limit, and the
settings clamps.

## Findings reviewed, no change made

| Subsystem | Finding | Why not changed now |
| --- | --- | --- |
| `PlayerMoveListener` | Runs on every move. Per move it does one teleport-map lookup and a few integer shifts. Chunk-crossing work (messages, preloads) runs only on crossing. | Already cheap. Gating it would also skip home-teleport cancellation, borders and holograms. |
| `PlayerMoveListener` | Crossing a claim edge builds action-bar text and calls `getMessages` plus `preloadFactionAsync` when the faction is not cached. | Once per crossing, not per tick. Preload is already async. |
| `FactionBenefitsTask` | Runs every 20 ticks on an async thread and returns immediately when its queue is empty. Registered even if the benefits feature is off. | Cost when idle is one `isEmpty` check. Gating could lose queued updates on toggle. |
| `PerkTask` | Runs at `apply-interval-seconds`, skips players without a cached profile or perks, and only schedules region work for players who need it. | Already gated. |
| `PowerTask` | Runs every few minutes and schedules one sync call per online cached player. | Periodic, cached-only. |
| `ClaimedChunksParticleTask` | Skips players who are not map viewers before scheduling. Only runs when `claims` is enabled. Now also redraws only on chunk change or after `particle-refresh-ticks` (section 5). | Changed in section 5. |
| `MineClansPlaceholder` | `featureCounts` and `warpCounts` are bounded (4096 entries, cleared at the cap) and cleared on unregister. Requests read cached values and load off the main thread. | Bounded. Clearing at the cap drops every cached count at once, which is acceptable for a cache. |
| `ChunkProtectionListener` | `protectionMessageCooldowns` is removed on quit. | Evicted correctly. |
| `PlayerQuitListener` | Quit removes borders, glow, teleport, holograms, language and faction effects. | Evicted correctly. |
| `FactionBenefitsManager` | `playerChunks`, `players` and `playersInChunks` are cleaned on quit and cleared on shutdown. | Evicted correctly. |
| `MineClans.syncFeatureRuntime` | Chat, claim flags, claim protection, events, upgrades, perks, buffs and power tasks are added and removed on feature toggle. Inactive-member task always runs and checks its own toggle daily. | Correct. |

## 6. Hot-path listener audit and per-move split

Scope: the listeners that fire most often in normal play. Read-only review of the code
paths plus one behaviour-preserving refactor. No profiler or live server was used, so
the shares below are operation counts from reading the code, not measured time.

### Work per event in normal use (static operation count)

| Event | Listener(s) | Common-path work | Early exit | Config or DB on path |
| --- | --- | --- | --- | --- |
| `PlayerMoveEvent` (about 20 per second per moving player) | `PlayerMoveListener`, `FactionBenefitsListener` | One teleport-map lookup, four shifts, two `int` compares. No allocation. | Same chunk and same world returns before any claim or message work. | None. |
| `EntityDamageByEntityEvent` | `FactionFriendlyFireListener` (LOW), `ChunkProtectionListener` | Non-player pairs return on two `instanceof` checks. Player pairs do two faction-by-UUID lookups and one relation lookup. | Non-player and same-entity exit first. | None. Friendly-fire toggles are read from cached `RelationsService` state. |
| `BlockBreakEvent`, `BlockPlaceEvent` | `ChunkProtectionListener` (HIGH) | One `WorldChunkMap` lookup (two hash gets), an OP check, and one cached faction-player lookup only when the chunk is claimed. | Unclaimed chunk returns after the first lookup. | None. Protection toggles are `volatile` fields set in `reloadSettings()`. |
| `PlayerInteractEvent` | `ChunkProtectionListener` (HIGH) | `Materials.interactables` is a concurrent key set (one hash lookup). Only interactable blocks reach the claim check. | Non-block and non-interactable clicks return before any lookup. | None. |
| `AsyncPlayerChatEvent` | `ChatListener` (HIGHEST) | One cached faction-player lookup, channel routing from fields, mute check only when a clan channel is set. | Players with no faction skip the clan path. | Chat and bank flags are final fields. |

Findings:

- No listener on these paths reads a config file, touches the database, or looks up a
  faction by name. Database work goes through `preloadPlayerAsync` and
  `preloadFactionAsync`, which deduplicate pending names and ids before queuing.
- `ChunkProtectionListener.reloadSettings()` caches all twelve protection toggles, so
  the protection path reads fields, not `ConfigService`.
- `Materials.interactables` is a `ConcurrentHashMap` key set, so the interact filter is O(1).
- No violation of the O(1) rule was found on these paths. The change below is a
  maintainability split of the one long handler, not a speed-up.

### Change: `PlayerMoveListener.onPlayerMove` split

- The 112-line handler is now a short entry point plus three private helpers:
  `cancelTeleportIfMovedAway`, `handleChunkChange`, and `announceLeaving` /
  `announceEntering`.
- The same-chunk exit now uses `MovementGeometry.changedChunk`, a pure `int` and
  `boolean` function in `listeners/MovementGeometry.java`. It has no allocation.
- Behaviour is unchanged. The head-rotation return, the one-block teleport cancel
  radius (`distanceSquared` only computed when worlds match, because Bukkit rejects
  cross-world input), the border callback order, and the leave and enter message
  conditions all match the previous code.
- The unused `ChunkCoordinate` parameter on `announceLeaving` was removed.

### Change: `FactionsCommand.tabComplete` split

- The 124-line method now delegates the language-code list to
  `languageCodesStartingWith` and the second-argument switch to
  `addSecondArgumentSuggestions`. The switch body is moved verbatim.
- Tab completion is not on a hot path, so this is a readability change only.

### Micro-tests added

- `MovementGeometryTest` (6 tests): chunk index for positive and negative blocks, the
  same-chunk non-change, the border and world-change cases, the rotation-only rule, and
  the strict `> 1.0` cancel radius.

### Build fix found while verifying

- `utils/RefreshingCache.java`: inside the anonymous `LinkedHashMap` subclass, `Entry`
  resolved to the inherited `Map.Entry` member type, so `removeEldestEntry` did not
  compile. It now names `RefreshingCache.Entry<V>`. This is needed for any build of the
  merged `main`.

### Verification status (this change)

- Main sources and tests were compiled with `javac --release 8` against the local
  `~/.m2` jars, spigot-api 1.20.1 and snakeyaml 2.0 first on the classpath, with
  `-proc:none`. Maven was blocked by a PreToolUse hook, so this is not authoritative.
- JUnitCore over all 91 test classes: 588 run, 57 failures. The failures are in
  `UpgradeItemRequirementTest`, `SqlIndexesTest`, `ConfigValidatorTest`,
  `ConfigServiceTest`, `UpgradesServiceTest` and similar classes that use Bukkit `Material`
  initialisation or SQL. They are not in the files changed here. They look like
  classpath or environment failures (`NoClassDefFoundError` for `Material`, a null SQL
  connection), but they were not compared with a baseline run, so this is not proven.
- `MovementGeometryTest`, `FactionsCommandTest` and `RefreshingCacheTest` pass.
- No live server was used, and no frame or profiler run was done.

## 7. Scoped perf composition (micro-benchmarks as tests)

Method: one component per test, 100k calls (about one simulated second of one hot path).
Each test has a loose wall-clock ceiling (2 s) and, where the path should not allocate,
a per-thread allocation ceiling read from `ThreadMXBean`. Tests skip when the JVM does not
report allocation. Helper: `src/test/java/com/arkflame/mineclans/perf/MicroBench.java`.
Tests: `perf/MovementMicroBenchTest`, `perf/ClaimLookupMicroBenchTest`,
`hooks/PlaceholderMicroBenchTest`, `tasks/PowerRegenMicroBenchTest`,
`holograms/HologramPlacementMicroBenchTest`.

Per-operation cost measured on the javac fallback build, steady state, 1M calls each:

| Component | ns/op | Allocation per call | Notes |
| --- | --- | --- | --- |
| Move geometry (`MovementGeometry.changedChunk`) | 3.9 | 0 | Per move, about 20 per second per player |
| Claim lookup (`WorldChunkMap.getChunk`) | 59.0 (median of 3 rounds; before 85.2 in the same session) | 0 B, was 50.8 B | Primitive `LongObjectMap` key, read lock, two map hops |
| Placeholder resolution (`FactionPlaceholders.resolve`) | 55.3 | string results | Includes a constant-answer `Proxy` facts source, so the proxy dominates |
| Hologram placement (`HologramPlacement.compute`) | 15.0 | one `Point` (32 B) | Per viewer position change |
| Power regen (`PowerTask.regenPerUpdate`) | not in the mix | 0 | Runs once per 2 minutes per cached player, negligible |

Composition for one player, one simulated second, using the mix above (20 moves, one claim
lookup, one placeholder refresh, one hologram placement):

| Subsystem | ns per second | Share |
| --- | --- | --- |
| Claim lookup | 59.0 | 28.6% |
| Move geometry | 77.0 | 37.3% |
| Placeholder resolution | 55.3 | 26.8% |
| Hologram placement | 15.0 | 7.3% |
| Total | 206.3 | 100% |

Reading: the whole mix costs about 0.2 microseconds per player per second, against a 50 ms
tick budget. None of these paths is a measurable share of the server. The claim lookup is no
longer the largest share: the move geometry is, because it runs 20 times per simulated second.
The shares depend on the assumed frequencies, so treat them as a ranking, not a measured
server profile.

Fixes in this unit:
- `FactionPlaceholders.upgradeType` called `UpgradeType.values()` (an array clone) and
  scanned it on every `upgrade_*` placeholder. It now uses a name index built once.
- `PowerTask` regen formula moved into the pure `regenPerUpdate` so it can be measured
  without Bukkit state. The arithmetic is unchanged.

Checked and not changed: `PlayerMoveListener` already returns before any allocation on the
same-chunk path. `ClaimedChunks.chunkKey` builds a string, but it is used only on the write
path (claim and unclaim), not on lookups.

Done (this unit): the `Map<Long, ChunkCoordinate>` in `WorldChunkMap` is replaced by
`claims/LongObjectMap`, an open-addressing map with linear probing and backward-shift deletion,
kept at most half full. `WorldChunkMap` guards it with one `ReentrantReadWriteLock`: readers
(region threads) share the read lock, and writers take the write lock. This replaces the old
`synchronized` writers. Lock order is always the `ClaimedChunks` monitor, then the map lock.

Measured with the same scratch harness as the micro-bench, 100k lookups per round, 3 rounds:

| Build | Allocation per lookup | ns per lookup (3 rounds) |
| --- | --- | --- |
| Before (`Map<Long, ...>`) | 50.8 B | 97.7, 68.3, 85.2 |
| After (`LongObjectMap`) | 0 B | 67.3, 50.8, 59.0 |

The timing is noisy on this machine; the allocation figure is exact.

Tests: `claims/LongObjectMapTest` (collisions in one probe chain, cluster deletion, resize,
conditional remove, and 200k random operations against `HashMap`) and
`claims/WorldChunkMapConcurrencyTest` (real threads, bounded awaits: writers resize and remove
while readers check that every hit is the requested coordinate).

## 8. Per-event allocation composition after the trust, alert and fill work

Static reading of the event paths, not a timed run. Shares are per event in normal use
(a player walking inside claimed land, breaking and placing in their own clan's claim, and
taking damage). "None" means no object is created on that path.

| Path | Allocations per event (after this change) | Share of the work |
| --- | --- | --- |
| `PlayerMoveListener.onPlayerMove`, same chunk | None | Fast path returns before any list or string is built |
| `PlayerMoveListener.handleChunkChange`, claim crossing | Action-bar text only when the message is sent | Most of the cost is the claim lookup, not the text |
| `ChunkProtectionListener.canPlayerModifyInChunk`, break/place/interact | Before: one `EnumSet` copy per event in `Trust.of`. After: none (`Trust.state` picks one of three precomputed instances) | Trust lookup is a map read plus a boxed `Boolean` from the cache (`Boolean.TRUE`/`FALSE`, no new object) |
| `ChunkProtectionListener.PluginMembers.trusted` | None; two map reads (`getIfCached`) and an enemy check | Runs only for a non-member, non-ally actor |
| `ClaimAlertFeature.raid` / `intrusion`, not sent (cooldown open or not) | None: config reads and a `long[]` slot check | Denied and crossing events reach here often |
| `ClaimAlertFeature.notifyClan`, alert sent | One `ArrayList` of recipients and one replacement array, only when a member is online | Rare: at most once per cooldown per clan and kind |

Changes in this unit:

- `Trust.of` per event replaced by `Trust.states` built on config load (`ChunkProtectionListener.reloadSettings`).
- Claim alert cooldown: `long[]` per clan indexed by `Kind.ordinal()` replaces the string key `kind:clanId`.
  The check is primitive (`ClaimAlertRules.due`) and happens before any recipient list is built.
- The cooldown is only spent when at least one member is online, so an offline clan does not silence its next alert.

Not changed, and still open:

1. `ClaimAlertFeature` reads config (`getBoolean`, `getInt`) on every raid and intrusion check.
   Caching these values on reload would remove that cost. Not done, because the config reads were
   already present and no timing was taken to show they matter.
2. `FactionsCommand` and the protection tab path were not re-measured.
3. No timed or counter-based test was added for this unit. The composition above is from reading the code.

## Known remaining costs (next units)

1. Claim border particles: shared-edge and interior-edge removal is done (section 5).
   Still open: the visual review on a live server.
2. Particle volume: the Y layers are still fixed at 3. Reducing to 2 is a visual choice
   and is not made here.
3. `WorldChunkMap.getChunksInWorld` and `ClaimedChunks.getClaimedFactionIds` copy sets on
   each call. Fine for commands, but avoid them on any tick path.
4. Verify on a server with a profiler: `ClaimedChunksParticleTask.tick` and
   `ChunkProtectionListener` before and after this change.

## Verification status

- Code was reviewed by reading only. No live server was run, per the audit scope.
- `mvn -o test` was blocked in this session by a PreToolUse hook (context-mode) that
  refuses Maven in Bash and redirects it to `ctx_execute`. The build and the tests in
  `WorldChunkMapTest` and the rest of the suite have not been run on this change.
- Section 5 was checked in part: `ClaimBorderGeometry` and `ClaimBorderGeometryTest`
  were compiled with `javac --release 8` and run with JUnit 4.13.2 directly. 17 of 17
  pass. `ClaimedChunksParticleTask`, `ConfigService` and `ConfigValidator` were not
  compiled against the Bukkit API in this session, so `mvn -o test` is still required.
- The live visual check of the new borders has not been done.
  Run `mvn -o test` locally before merging.
- Section 7 unit (primitive claim index): `mvn` was refused by the context-mode PreToolUse hook
  again, so the check is a `javac --release 8` build and JUnitCore run, not Maven. The claims and
  perf test set (11 classes, 60 tests) passes. Beware: `~/.m2` contains a `MineClans-1.2.1.jar`,
  so a classpath that lists `~/.m2` first loads the old `WorldChunkMap` and silently measures the
  wrong code. The scratch classpath used here excludes `com/arkflame` jars.

## 9. Blocking-call audit: main, entity and region threads (2026-12-04)

Scope: every `src/main/java` call that can block or touch disk or network on the thread that runs gameplay: offline
UUID and name lookups, file I/O, JDBC, HTTP, `Thread.sleep`, `Future.get` and `join`, `synchronized` around database
work, and Vault economy. No live server was used. Verdicts come from reading the call site and the thread it runs on.
"OPEN" means the risk is real or unverified and was not changed.

| Call site | Thread it runs on | Verdict |
| --- | --- | --- |
| `HologramService.show` to `Faction.getOwnerName()` (was `Bukkit.getOfflinePlayer(owner).getName()`) | player owning thread (main on Paper, region on Folia) | FIXED: owner name now comes from the clan player cache (`FactionPlayerManager.cachedName`). Uncached owner shows the label. |
| `DynmapIntegration.applyChange` to `getOwnerName()` | dynmap marker batch flush | FIXED: same cache lookup. |
| `MembersMenu.nameOf` (was `Bukkit.getOfflinePlayer(id).getName()`) | viewer thread, menu build | FIXED: cached name, then UUID prefix. No Bukkit lookup. |
| `MembersMenu` `applyOwner(Bukkit.getOfflinePlayer(memberId), ...)` | viewer thread, menu build | FIXED: online members own the skull, a cached offline name uses `setOwner(String)`, others keep a plain skull. No `getOfflinePlayer(UUID)`. Test: `MembersMenuNameTest` (`ownerSource`). |
| `PlayerJoinListener.onAsyncPlayerPreLogin` `preloadAsync(id).join()` | async login thread | FIXED: bounded `get` with a 10 s wait. A late preload keeps running and join loads it. |
| `StatsFeature.lines` (`getOfflinePlayer` only for `isOnline`) | database executor | FIXED: `Bukkit.getPlayer(id) != null`, same answer, no offline object per member. |
| `InactiveMemberTask.sweep` (per member of every clan, every sweep) | database executor | FIXED: online members are skipped with `Bukkit.getPlayer` before any offline lookup. Offline members keep `getOfflinePlayer` (needed for `getLastPlayed` and the kick name). |
| `SeenFeature.rows` (`getOfflinePlayer` per member) | database executor, via `query` | OK: the offline object is needed for `getLastPlayed`; the name uses the cache first. Not changed. |
| `ClaimTrustFeature.displayName` (`getOfflinePlayer(UUID).getName()` when not in the local name map) | database executor | OK: runs only on a miss, and the result is remembered. Not changed. |
| `FactionsWhoCommand.buildMemberList` (`getOfflinePlayer` for the name) | database executor (`runDatabaseThenForEntity`) | FIXED: the clan player's cached name is used first; `getOfflinePlayer(UUID).getName()` is only the fallback. Online flag from `Bukkit.getPlayer`. |
| `MuteFeature.resolve`, `ExtrasFeature`, `RejoinCooldownFeature`, `FactionsPowerCommand`: `Bukkit.getOfflinePlayer(String)` | database executor | OK: name lookup can use a network call, and it runs off the server thread. |
| `FactionsDisbandCommand.refundCreationFee` (was `Bukkit.getOfflinePlayer(UUID)` on the entity callback) | entity callback after disband | FIXED: the owner UUID is passed to `CreationFeeService.giveBack(UUID, amount)`; the `OfflinePlayer` is built inside the `EconomyThread` server-thread hop. Test: `CreationFeeRefundHopTest`. |
| `CreationFeeService.VaultEconomy` `has`, `withdraw`, `deposit` | command thread, creation path | FIXED: each call hops through `EconomyThread.await`. Inline on the server thread. |
| `Buff`, `UpgradesService` wallets, `PersonalBankMenu` `getBalance`, `ClanBankOps` via API | player thread or event task | FIXED: every Vault call goes through `EconomyThread` (`VaultBankEconomy` for `ClanBankOps`). One hop per click. |
| `ClanEvent.rewardWinnerFaction` deposits (one hop per winning member, each queued behind other regions) | event end, then each member's region for commands | FIXED: all winner deposits run in one server-thread hop; commands still run per player on that player's thread. See section 10. |
| `BankInterestTask.payInterest` | database executor | OK: no Vault call; pure database work with a single-payout guard. |
| `Faction.getOwnerName()` (Bukkit overload) | no caller in `src/main` | Dead code. Off-thread only by its own javadoc. Left in place (public model API). |
| `WebhookService` `HttpURLConnection` | dedicated `MineClans-Webhook` single thread | OK: HTTP never runs on the server thread. |
| Update checker HTTP | none found in `src/main` | N/A |
| `RedisProvider` publish (Jedis `publish`) | publisher executor | OK: queued off the server thread. |
| `RedisJedis` `Thread.sleep(1000)` | Redis subscriber daemon | OK. |
| `RetryPolicy` `Thread.sleep` (via `ChestSaveSequencer`) | database lane | OK: runs on the database executor. |
| `DisbandDrain.deleteNow` to `awaitWriters` (bounded) | shutdown branch only, on the disabling thread | OK: bounded by the in-flight drain timeout, and only at shutdown. |
| `EventDispatcher.fire` for `Cancellable` events from a non-primary thread (`get` 5 s) | caller off the primary thread | OK: bounded. UNVERIFIED on Folia, where `isPrimaryThread` semantics differ. |
| `DisbandTombstones.awaitWriters` (`get` with timeout) | waiter pool, or shutdown | OK: bounded. |
| `ConfigService`, `LanguageService`, `ConfigWrapper` file I/O | startup and `/f reload` | OK: small local YAML, not per tick. |
| `FactionPlayerManager.save` (`runOrInline`) | any thread | OK: queued off the database thread. |
| `FactionPlayerManager.getOrLoad` on the server thread | server thread | OK: a cache hit returns at once. A miss schedules an async preload and returns null. |
| `DatabaseProvider` JDBC from the server tick thread | guarded by `mainThreadWarningCount` | Existing guard: warns and counts. |
| `WarDAO`, `WarKillDAO`, `PlaytimeDAO` JDBC methods | database thread | FIXED: every caller traced. One server-thread caller (`RelationsService.apply`) now goes through `WarService.forget` on the database executor. The rest already run on the database executor. Counter writes use `CounterUpsert` (lock), tested on SQLite. |

### Fixes in this change

- `Faction.getOwnerName(Function<UUID, String>)` is the non-blocking form. The Bukkit overload is documented as
  off-thread only.
- `FactionPlayerManager.cachedName(UUID)` reads the cache only.
- `HologramService.format` takes the resolved owner name (test: `HologramOwnerNameTest`).
- `MembersMenu.displayName` is a pure choice of label (test: `MembersMenuNameTest`).
- `PlayerJoinListener` waits at most `PRELOAD_WAIT_SECONDS` (10) for the clan preload.
- `scheduler/EconomyThread`: Vault calls run on the server thread. `await` is inline there and waits for the hop
  elsewhere. The wait has no timeout, on purpose: an abandoned money call can still finish later, and a retry would
  charge twice. Tests: `EconomyThreadTest`, `VaultBankEconomyHopTest`.
- `MembersMenu.applyOwner` uses `ownerSource` (online, cached name, or none). No offline profile lookup.
- `RelationsService.apply` uses `WarService.forget`. War DAO writes are off the command thread.
- `providers/daos/sql/CounterUpsert`: the update and insert of a counter run under one lock.
  Test: `CounterUpsertSqliteTest`.

- `ClanEvent.rewardWinnerFaction`: winners' deposits batched into one hop (section 10).
- `StatsFeature`, `InactiveMemberTask`, `FactionsWhoCommand`: no offline object for online members, cached name first.
- `CounterUpsertSqliteTest`: `simultaneousFirstInsertOfEachKeyLosesNothing` added. Without the lock 2 of 3 tests fail
  (the single-key test passes by chance), with the lock 3 of 3 pass.

### Not verified

- No Folia server was run. The Folia rows need a region-thread check. Region callers of `buff`, the personal bank
  menu, the create fee and the event payout now use `EconomyThread.call` and do not wait (section 11). The upgrade
  purchase in `UpgradesService` still waits on the global thread from a region. Section 10 measures the queue wait
  with a simulated global thread, not on Folia.
- The skull profile fetch on Paper was not measured live. The fix removes the lookup by construction, not by timing.
- The unit tests were compiled and run with `javac` and JUnit against `~/.m2` jars, because `mvn` is blocked in this
  session. No full-suite run: about 15 test classes (holograms, hooks, listeners, perf micro-benches, one SQLite lifecycle test)
need dependencies missing from that classpath, so they were left out. The 67 tests touching the changed classes ran.

## 10. Economy hop composition (scoped, one component)

Test: `EconomyHopCompositionTest`. One `EconomyThread` with an injected single-thread "global" executor, 8 caller
threads, 250 economy calls each, each call a simulated Vault call of 20 microseconds busy work. The test counts hops
and splits each hop's time into waiting (queued before the global thread picks it up) and doing (the Vault work). It
asserts only the hop count, and prints the composition.

Measured on this machine (one run): 2000 hops, waiting 551.6 ms, doing 107.1 ms, waiting share 83.7 percent.
Most of the time a caller spends in a hop is queue time behind the one global thread, not the Vault call itself.

Decision: a loop that makes one hop per member is worth batching. Applied to:

- `ClanEvent.rewardWinnerFaction`: was one hop per winning member, each on the member's region. Now one hop for all
  winner deposits. Commands still run per member.
- `BankInterestTask`: no hop at all (database only). Nothing to batch.
- Disband refund: one hop per disband (one owner). No mass refund exists in `src/main`, so nothing to batch.
- `Buff`, `UpgradesService`, `PersonalBankMenu`, `ClanBankOps`: one hop per player action. Not a loop. Kept.

Not verified: the composition is from a simulated global thread on this machine. The real share on Folia and on a busy
Paper tick is unmeasured.

- `BankInterestTask` does not touch Vault. Its only mention of a lock is for the bank balance, so no hop was added.
- Maven was blocked by the sandbox hook, so the build was checked with javac against the local repository. The tests
  listed above were run with JUnit 4 directly, not through `mvn test`.

## 11. Folia region hops (non-blocking economy callers)

Rule: a caller on a region, entity or main thread must not wait on the global thread, because the global thread may be
waiting on that same region. Such a caller uses `EconomyThread.call` and chains a continuation. Only an async or database
thread may use `await`.

- `buff/Buff.withdraw`: returns a future. `menus/items/BuffItem` hops back to the player's region for the message and the
  activation. The `no_money` message is sent by `Buff.sendNoMoney` on the region.
- `menus/PersonalBankMenu` (percentage deposit and withdraw): the Vault balance read uses `call`. The clan bank call
  blocks on the server thread, so it runs on an async thread and the message returns to the region.
- `commands/subcommands/FactionsCreateCommand`: the fee charge runs on an async thread, then the create and the outcome
  message on the creator's region. The fee settlement runs on an async thread, then the settlement line and the outcome
  on the region, in the same order as before.
- `events/ClanEvent.rewardWinnerFaction`: fire-and-forget `call`. Failures are logged as a warning.
- `MineClans` shutdown chest close: on Folia, an unowned player is only scheduled. The direct close is gone.

Measured: not measured live. The change removes a wait on the region thread by construction. Test:
`EconomyThreadTest.regionCallerDoesNotBlockWhileGlobalTaskIsPending` (a parked global task, a region thread that must
return from `call` before the task is released).

Still blocking on a region thread, and not fixed: `services/UpgradesService` purchase. Its `charge` reads
`wallet.balance()` and calls `wallet.withdraw` and `chargeBank` through `await`, during the click on the region. Moving it
needs a state machine across the async payment steps, and the item and inventory steps must stay on the region.
Measure before changing it: watch tick time while an upgrade is bought with a wallet on Folia.

Shared sync paths (`ClanBankOps`, `CreationFeeLedger`, `VaultBankEconomy`) still use `await`. They are correct only
from async or database threads. The region callers in this review reach them through an async hop. Other API callers
(`MineClansAPI` bank and fee methods) were not audited for their calling thread.

## 12. Purchase chain, bank API and Folia thread review (2026-12-04)

Scope: the upgrade purchase (`services/UpgradesService`, new `services/UpgradePurchaseFlow`), the public bank API
(`api/MineClansAPI`, `ClanBankOps`), the cancellable event dispatch (`api/events/EventDispatcher`) and the listeners and
flows named for the Folia review. No live server or Folia server was run. Verdicts come from the code and from the seam
tests listed below.

### 12.1 Upgrade purchase: non-blocking chain (FIXED, supersedes the open item in section 11)

Before: `charge()` ran on the buyer's region and called `wallet.balance()`, `wallet.withdraw()` and the bank event through
`await`, so the region waited on the global thread during the click.

Now, in order:

1. `UpgradeEvent` is dispatched with `EventDispatcher.fireCancellableAsync`. The gate (`Faction.beginUpgrade`) stays held.
2. Balance read: `Wallet.balance()` is `EconomyThread.call`. The continuation hops back to the buyer (`MineClans.runForEntity`).
3. Requirements are checked on the buyer thread. Item and inventory reads stay there.
4. Bank charge: `BankTransactionEvent` through `fireCancellableAsync`; the bank write runs in its continuation.
5. Wallet withdraw: `Wallet.withdraw()` is `EconomyThread.call`, then a buyer hop.
6. Items are removed on the buyer thread (`takeItems`).
7. Tier advance on the database thread, inside the existing `DisbandTombstones` ticket.
8. Settle: the gate is released first, then the announcement runs on the buyer thread.

Gate: one purchase in flight per clan and upgrade (`Faction.beginUpgrade`). `UpgradePurchaseFlow` releases it through a
single `AtomicBoolean`, so it is released once on every path, including an exception in any step and a refused hop.

Refunds, exactly once (an `AtomicBoolean` guards the refund):

- The advance was refused before it ran (`RejectedExecutionException`): money goes back at once (bank return or wallet
  deposit, hopped), and the items go back on the buyer thread.
- The save failed, the advance threw, or the advance returned false: one stored refund row, paid at the buyer's next join.
  Nothing is refunded now, so there is no second payment.
- A purchase whose advance was saved is never refunded, even if the announcement throws.

Both former blocking reads are now non-blocking (section 12.6). No `await` is left on a region in the upgrade menu or
the join payout.

Tests (`UpgradePurchaseFlowTest`, 10): success order with the gate released before the announcement; insufficient funds
refuses before any withdraw; bank refusal; database failure stores exactly one refund; a refused advance refunds once now;
an exception in the middle (items changed) releases the gate and refunds once; a withdraw exception refunds nothing; a
vault decline; and the region latch: `start()` returns while the economy thread is parked, and the chain finishes after
the release.

### 12.2 Public bank and fee API (thread rule documented, non-blocking variant added)

| Public method | Thread it blocks on | Verdict |
| --- | --- | --- |
| `MineClansAPI.withdraw`, `deposit` | `ClanBankOps` -> `VaultBankEconomy` -> `EconomyThread.await` (waits for the server thread) | Javadoc now says: blocking, async or database threads only. Non-blocking `withdrawAsync` and `depositAsync` added: they run the same call on the database lane (`ClanBankOps.offload`). |
| `MineClansAPI.disband` -> `ClanLifecycleOps.disband` -> `CreationFeeService.refundOwedOnDisband` -> `VaultEconomy.deposit` (`await`) | the caller's thread | OPEN. The command runs it on the database lane, so the command path is fine. A direct API call from a region thread still waits. The fix is to move the fee refund to the database lane (the row must be read before the delete). Not changed. |
| `MineClansAPI.claimChunk`, `unclaimChunk`, `claimChunks`, `canBeClaimed` | database and memory only, no economy | OK. |
| `CreationFeeLedger` (through `CreationFeeService`) | database thread or `EconomyThread.call` (section 11) | OK for the command paths. The disband refund is the OPEN item above. |
| `VaultBankEconomy` | `await` | Class javadoc states the rule. Package-private; callers are the sync API and `ClanBankOps`. |

The requested guard that refuses a sync call on a region thread is NOT added. Reason: the Folia scheduler reports the global
thread as primary (`FoliaSchedulerProvider.isPrimaryThread` is `server.isPrimaryThread()`), and no scheduler call tells a
region thread from an async thread without an entity or a location. A refusal on the Paper main thread would break callers
that work today (the inline await is safe there). The non-blocking variant is the route offered instead.

Tests (`ClanBankOffloadTest`, 3): the work runs on the database lane and not on the caller; the caller returns while the
work is parked; a missing or stopped lane fails the future and never runs the work on the caller.

### 12.3 Cancellable events from a region thread (FIXED for the purchase; OPEN elsewhere)

Bug found during this review: `EventDispatcher.fireCancellable` from a non-primary thread calls `callSync(...).get(5 s)`.
On Folia a region caller therefore waited up to 5 s on the global thread. The upgrade purchase used it for `UpgradeEvent`
and `BankTransactionEvent` on the buyer's region.

Fix: `EventDispatcher.fireCancellableAsync(Cancellable)` returns a future. The thread check, hop and dispatch are injected
in `cancelledAsync` for tests. Tests (`EventDispatcherAsyncTest`, 5): inline dispatch on the primary thread; a region
caller gets the future at once and the listener runs only when the hop runs; uncancelled; listener failure; refused hop.

The 11 other call sites were reviewed in section 13. None of them is notification-style: each one gates a result the
caller returns, so none moved to `fireCancellableAsync` in this pass.

### 12.4 Folia review of the named listeners and flows

| Flow | Event or entry thread | What it touches | Verdict |
| --- | --- | --- | --- |
| `LecternProtectionListener` (`PlayerTakeLecternBookEvent`) | the region that owns the lectern (Bukkit event thread on Folia) | `event.getLectern().getBlock()` (the event's own block) and the claim lookup, which is in memory | OK. |
| `ProjectileProtectionListener` (`ProjectileHitEvent`) | the region of the projectile | `hitBlock.getType()`, which can be in another region; for a dispenser shooter, `getBlock()` on the dispenser, which can be in another region. `remove()` on the projectile is on its own region. | FIXED (section 12.7): the material is read only when the thread owns the hit block's region. A foreign hit is decided from the claim data. |
| `StructureGrowthListener` (`StructureGrowEvent`) | the region of the sapling or growth origin | the `BlockState` list is removed from in place (no world write); owner lookup is in memory | OK. Grown blocks in other regions are not written by this listener. |
| `ClaimTrustFeature` (trust menus and commands) | command thread, then the database lane | `Bukkit.getPlayerExact` (a player map read), `Bukkit.getOfflinePlayer(...).getName()` only on a miss, on the database lane | OK. Section 9 covers the name lookups. |
| Claim fill (`FactionsClaimCommand.fill`, `planFill`, `claimPlannedFill`) | plan on the player's region, write on the database lane, result on the player's region | `ClaimedChunks` (memory), and `WorldGuardReflectionUtil.chunkOverlapsRegion` | FIXED (section 12.8): the WorldGuard answers are resolved on the player's thread before the database hop. The batch on the lane reads only those answers. |
| Disband confirm (`FactionsDisbandCommand`, `DisbandConfirmation`) | confirm on the player's region; `disband` on the database lane; outcome on the region | `disband` reads and writes the clan (memory and database), `unclaimAllChunks` (memory), and the fee refund (blocking, see 12.2). `FactionDisbandEvent` is non-cancellable and goes through `runTask`. | OK for the command path. The API-direct refund wait is the OPEN item in 12.2. |

Projectile material read: FIXED in section 12.7. Claim-fill WorldGuard call: section 12.8.

### 12.5 Verification status for section 12

- Compiled with `javac --release 17` over all of `src/main/java` against the jars in `~/.m2` (`mvn` is blocked for this
  session). The classpath and the exact steps are in the session log, not in the repo.
- Ran with JUnit 4.13.2 (`JUnitCore`), 76 tests: `UpgradePurchaseFlowTest` (10), `EventDispatcherAsyncTest` (5),
  `ClanBankOffloadTest` (3), `UpgradesServiceTest`, `EconomyThreadTest`, `PerkServicePurchaseTest`,
  `CreationFeeLedgerTest`, `VaultBankEconomyHopTest`, `ClanBankOpsRefundTest`. All passed.
- Not run: the full suite (about 15 classes need jars missing from this classpath, as in section 9), any live Paper or
  Folia server, the purchase end to end with a real Vault provider, and the Folia region behaviour. The region claims
  above come from the code and from the injected-thread seam tests, not from a Folia run.

### 12.6 Upgrade menu preview and join payout (FIXED, supersedes the OPEN items in 12.1)

- Menu preview: `UpgradesService.canUpgradeAsync` returns a future. The clan and inventory state is read on the viewer's
  thread first. The balance comes from `Wallet.balance()` (`EconomyThread.call`). `UpgradesMenu.render` sets every icon at
  once. An icon whose balance is pending shows the `requirement.checking` line. The real requirement lines replace it
  through `PreviewGate.fill`, which hops to the viewer's region. A late value is dropped when a newer render started or
  the menu is no longer the viewer's open inventory. A failed balance read is shown as "Vault unavailable".
- Join payout: `settlePayout` runs `AsyncStepChain.runInOrder` over the claimed rows, one step at a time. A clan-bank
  refund stays on the region as before. A wallet refund calls `Wallet.deposit` (`EconomyThread.call`) and continues on
  the region with the items and the notice. A failed deposit moves no money: the row is written back, and nothing is
  handed out. The old code could hand out items, then throw, then write the row back and pay it twice. That path is gone.
- Blocking calls removed: `Wallet.balanceNow` and `Wallet.depositNow` (the only `await` calls in those two flows).
- Tests (javac and JUnitCore, not Folia): `AsyncStepChainTest` (4, includes the region latch: the caller returns while the
  first deposit is parked), `PreviewGateTest` (4: a value lands only when current and open, a closed menu never gets it,
  a stale render is dropped, a failure is passed on through the hop). Menu rendering and the payout's Bukkit calls are
  not unit tested.
- Not measured: tick time while a menu opens with Vault on Folia. Expected: the region no longer waits for the global thread.

### 12.8 Claim fill WorldGuard lookup (FIXED)

The fill (`/f claim fill`) used to call `chunkOverlapsRegion` for every candidate chunk inside the plan predicate, which
ran on the database lane. The plan is now split in two:

- `planFill` runs on the player's thread (`runForEntity`). It reads only the in-memory claims. Every WorldGuard overlap
  answer the plan needs is read here through an `OverlapMemo` (`claims/OverlapMemo.java`), one call per chunk.
- `claimPlannedFill` runs on the database lane. `ClanClaimOps.claimChunks` takes the memo's `failClosed` predicate as
  its WorldGuard answer, so the lane never asks WorldGuard. A chunk that was never resolved counts as overlapping, so
  the batch refuses it rather than guessing.

The single-chunk claim (`/f claim`) already checks WorldGuard on the player's thread before its database hop. Its
second check inside `ClanClaimOps.claimChunk` still runs on the database lane. That is a remaining item, not fixed in
this pass (see the table in 12.4).

Tests: `OverlapMemoTest` (4 tests: one hook call per chunk, the handed-over predicate never calls the hook, an unresolved
chunk fails closed, a plan built from the memo skips an overlapping chunk). Not verified on a live Folia or Paper
server; WorldGuard was a fake hook.

### 12.7 Projectile hit on a block in another region (FIXED)

`ProjectileHitEvent` fires on the projectile's region. The hit block can lie in a different region. Reading its
`getType()` there is a wrong-thread world read on Folia.

- `ProjectileProtectionListener` reads the hit material only when `ownsBlock` is true. On Folia the default is
  `SchedulerProvider.isOwnedByCurrentRegion(block.getLocation())`. On Paper it is the primary thread check, so Paper
  behaviour is unchanged.
- A hit the thread does not own is decided from the claim data alone. The predicates (`mayInteractWithBlock`,
  `dispenserMayFireAt`) use the in-memory claim cache, so they read no block state. An unclaimed chunk is always
  "allowed", so an unclaimed foreign hit is left alone, as before.
- A claimed foreign hit that the shooter may not switch is cancelled and the projectile removed, whatever the block. The
  listener cannot know the material there, so it fails closed. This is an over-approximation: a plain wall hit across a
  region border inside a foreign claim is also removed. The effect is limited to border hits.
- The dispenser shooter's `getBlock()` is still called. It returns a block handle and the predicate needs only its chunk
  owner. It is not read for its material.
- Tests (`ProjectileProtectionListenerTest`, 14 total, 3 new): a denied foreign hit is cancelled with no material read;
  an allowed foreign hit is left alone with no material read; an owned hit still reads its material.
- Not verified on Folia. Not verified on a live server.

## 13. Blocking `EventDispatcher.fireCancellable` call sites (2026-12-04)

Rule applied: `fireCancellableAsync` only where the caller does not need the decision to return its own result. Every
site below returns the decision to its caller (a boolean, a result object or a null), so a continuation would change an
API contract, and none of these moved. A site that a region thread reached was moved to the database lane instead, the
same pattern as the claim, unclaim and rename commands. On the database lane (or on the primary thread) a blocking
dispatch is correct: the caller waits on nothing that waits on it.

| Call site | Caller thread | Needs result? | Verdict |
| --- | --- | --- | --- |
| `api/ClanBankOps` `withdraw` (sync, line 80) | any: sync API | yes (boolean) | Kept blocking. Javadoc says blocking, async or database threads only. `withdrawAsync` (section 12.2) is the region route. |
| `api/ClanBankOps` `deposit` (sync, line 151) | any: sync API | yes (boolean) | Kept blocking, same as withdraw. `depositAsync` is the region route. |
| `api/ClanClaimOps` `unclaimChunk` (line 61) | command runs on DB lane (`FactionsUnclaimCommand`) | yes (boolean) | Kept blocking. The caller is the database lane. |
| `api/ClanClaimOps` `claimChunk` (line 97) | command runs on DB lane (`FactionsClaimCommand`), `AutoClaimFeature` on DB | yes (`ClaimResult`) | Kept blocking. Both callers are the database lane. |
| `api/ClanClaimOps` `claimChunks` (line 146) | fill, "runs on the database thread" (its javadoc) | yes (`ClaimResult`, all-or-nothing) | Kept blocking, database lane only. |
| `api/ClanProfileOps` `setHome` (line 73) | was the region (`FactionsSetHomeCommand`) | yes (`SetHomeResult`) | FIXED: the command now calls the API on the database lane and shows the result on the player's region. The API itself is unchanged. |
| `api/ClanRelationOps` `setRelation` (line 71) | DB lane (`WarService`, `RelationsService`) and sync API | yes (`SetRelationResult`) | Kept blocking. No region command calls it. |
| `api/ClanLifecycleOps` `rename` (line 210) | DB lane (`FactionsRenameCommand`) | yes (`RenameResult`) | Kept blocking. The caller is the database lane. |
| `services/FactionLifecycleService` `adminCheck` (line 193) | DB lane (`deleteAsAdmin` `supplyAsync`); the sync branch runs only while the plugin disables, on the primary thread | yes (`AdminDeleteResult`) | Kept blocking. Inline on the primary thread at shutdown. |
| `services/FactionLifecycleService` `disbandCheck` (line 405) | DB lane (`disbandFaction` supplies it on the database executor) | yes (null means refused) | Kept blocking. Database lane only. |
| `services/WarService` `chargeOnServerThread` (line 290) | the global thread (`MineClans.runSync`) | yes (zeroes the reward) | Kept. Already on the primary thread, so the dispatch is inline and waits on nothing. |

Result: one region-thread caller removed (set-home). The other ten callers were already on the database lane or the
primary thread. The remaining ones are documented, not changed.

Not verified: no Folia server. The set-home change was compiled with javac (`FactionsSetHomeCommand`), not run in game.
The bungee branch's callback thread was not traced. The hop goes to the database lane from whatever thread calls it,
so the result does not depend on that thread.

## 14. Last Folia items (2026-12-04)

Closes the open items of sections 12.2, 12.4, 12.8 and 13. No live or Folia server was run. Verdicts come from the code and the seam tests.

| Item | Thread before | Change | Verdict |
| --- | --- | --- | --- |
| Single-chunk `/f claim`: WorldGuard checked again in `ClanClaimOps.claimChunk` (12.8 remaining item) | region for the first check, database lane for the second | The command resolves the chunk in an `OverlapMemo` on the region and passes `failClosed()`. The lane reads the memo only. | FIXED. Test: `OverlapMemoTest`. |
| Disband fee refund from a direct API call (12.2 OPEN) | region caller waited on the server thread | `CreationFeeService.giveBackAsync` and `MineClansAPI.refundCreationFeeAsync` use `EconomyThread.call`. `disband()` itself pays nothing and never waits on economy, so the caller pays the `DisbandResult` refund through the async call. The command path is unchanged. | FIXED. Test: `CreationFeeRefundHopTest` (new cases). |
| Dispenser shooter `getBlock()` on a foreign region (12.4 / 12.7) | projectile region | Kept. The dispenser handle gives only its coordinates and world (the claim owner lookup). No material, state or chunk is read. A test pins it. | DOCUMENTED. The Bukkit handle is taken from the shooter, not read from the world (UNVERIFIED against the pinned server source). Test: `ProjectileProtectionListenerTest`. |
| Set-home BungeeCord reply thread (13, bungee branch not traced) | Bukkit plugin-message thread (main on Paper; on Folia, the player's thread is expected but unverified) | The callback table is keyed per player (the reply names the player). A request with no reply is answered with a null server name after 20 s. The callback itself starts only `runAsync`, then a database-lane hop. Nothing on the message thread touches a region or world. | FIXED. Test: `PendingServerRepliesTest`. |

Not verified: all Folia thread claims above (no Folia server), and the live Bungee path (timing of the reply against the 20 s expiry).

## 15. Memory audit: static and per-player/per-clan caches (2026-12-04)

Scope: every static collection field in `src/main` and every collection field whose key is a player UUID, clan UUID,
name, chunk or world. A row says what grows the map, what removes entries, and the verdict. Triggers were read from
the `remove`, `clear`, `removeIf` and `recordUse` calls in each class; where a row says "remove on X" the call was
found, and the exact caller of X was not traced for every row. Per-call local maps (inside one method) are left out.

Verdicts: **bounded** (fixed key set or hard cap), **cleaned** (removed on quit, disband, reload or age), **fixed**
(this change), **intentional** (grows by design, pruning would lose data).

| Class | Field (key to value) | Bound | Cleanup trigger | Verdict |
| --- | --- | --- | --- | --- |
| `buff/BuffManager` | `buffs` (String to Buff) | config keys | `clear()` on reload | bounded |
| `claims/FactionChunkMap` | `chunksByFaction` (clan to chunk set) | claimed chunks | `remove(clan)`, `clear()` | cleaned |
| `claims/WorldChunkMap` | `chunkData` (world, server to chunks) | claimed chunks | `clear()`, `remove(server)` | cleaned |
| `claims/WorldChunkMap` | `allChunks` (chunk set) | claimed chunks | removal on unclaim | cleaned |
| `claims/ClaimedChunks` | `pendingByKey`, `reservedKeys` | in-flight claims | decrement to null, `removeAll` | cleaned |
| `claims/ClaimedChunksParticleTask` (tasks) | `viewers` (UUID to state) | online viewers | `remove` on quit, `clear()` | cleaned |
| `events/ClanEventManager` | `eventConfigs` (String to config) | config keys | `clear()` on reload | bounded |
| `services/WelcomeService` | `titles`, `subtitles` (UUID to String) | per id | `remove` on read and clan removal | cleaned |
| `services/UpgradeRefundQueue` | `unsaved` (UUID to list) | pending refunds | `remove` when list empties | cleaned |
| `services/TagService` | `tags`, `owners` | per clan | `remove` on rename and disband | cleaned |
| `services/LanguageService` | `preferences` (UUID to code) | players who chose a language | none: it is the persisted mirror, and `save()` writes the whole map | intentional, not pruned (a prune would delete saved choices) |
| `services/LanguageService` | `detected` (UUID to code) | online players | `forget()` on quit | cleaned |
| `services/ClanLevelService` | `levels`, `factions` | per clan | `remove` on disband, `clear()` | cleaned |
| `services/QuestService` | `cache`, `factions` | per clan | `remove` on disband, `clear()` | cleaned |
| `services/QuestService` | `pending`, `values`, `rewarded` (inside Progress) | per clan progress | entry lifetime, `clear()` | cleaned |
| `services/RolesService` | `overrides` (clan to map) | per clan | `remove` on disband and reset | cleaned |
| `services/ConfigService` | `configs`, `defaults`, `defaultTexts` | fixed file set | replaced on reload | bounded |
| `services/DisbandConfirmation` | `deadlines` (player to time) | players who started a disband | `remove` on confirm or cancel; no age prune | bounded in practice, minor (entry waits for the next use) |
| `services/DisbandTombstones` | `marked`, `inFlight` | disbanded clans | `remove` on the commit and in-flight paths | cleaned; `marked` grows one id per disband |
| `services/WarService` | `settling` (war pair key) | wars settling now | `remove` on finish (4 sites) | cleaned |
| `services/PerkService` | `active` (clan to perks), `inFlight` | per clan | `remove` on disband, `clear()`; `inFlight` removed after use | cleaned |
| `services/ConfigService`, `DeprecatedConfigKeys`, `ConfigValidator` | static lists | fixed | none needed | bounded |
| `chat/ClanChatHistory` | `lines` (clan to ring buffer) | clan, ring size | `remove` on clan removal | cleaned |
| `utils/PendingServerReplies` | `byPlayer` (player to queue) | pending replies | `expire()` drops old entries and empty queues | cleaned |
| `features/ClaimTrustFeature` | `pending` (clan) | loads in flight | `remove` on completion | cleaned |
| `features/ClaimTrustFeature` | `names` (UUID to name) | trusted players seen | **fixed**: capped at 4096, emptied when full (`remember()`, tested) | fixed |
| `features/ClaimTrustCache` | `trustedByClan` (clan to set) | per clan | `remove` on clan removal | cleaned |
| `features/ClaimAlertFeature` | `lastSent` (clan to 2 slots) | clans that had an alert | **fixed**: fully expired entries dropped above 1024 clans (`pruneExpiredClans`, tested) | fixed |
| `features/ClaimFlagsFeature` | `denied` (clan to flags) | per clan | `remove` on disband and reset | cleaned |
| `features/AutoClaimFeature` | `toggles`, `cooldowns` (UUID) | per player | `remove` on quit | cleaned |
| `features/HomesFeature` | `LAST_CLICK` (UUID) | per player | `remove` on quit | cleaned |
| `features/HomesFeature` | `COOLDOWN_UNTIL` (UUID to time) | per player | expired entries removed on every write | cleaned |
| `features/SlowChatFeature` | `SECONDS` (clan), `LAST_SENT` (UUID) | per clan, per player | `remove` on use and clan removal, `clear()` | cleaned |
| `features/MuteFeature` | `ACTIVE`, `SESSIONS` (UUID) | muted players | `remove` on expiry and quit | cleaned |
| `features/StuckFeature` | `lastUse` (UUID to time) | per player | `recordUse()` drops expired cooldowns on every write; quit does not clear (relog must not skip the cooldown) | cleaned |
| `features/KillMilestoneFeature` | `WARNED` (invalid entry text) | invalid config entries | bounded by the config file | bounded |
| `features/QuestListener` (listeners) | `recentKills` (killer:killed to time) | kill pairs | removed by age once the map exceeds 5000 | cleaned (may exceed 5000 briefly) |
| `features/WarsFeature`, `providers/daos/sql/*DAO` | `enemies`, `ranks`, `players`, `byFaction`, `result` | per call | local to one method, not a field cache | not a cache |
| `listeners/ProtectionMessageThrottle` | `lastMessageAt` (UUID) | per player | `remove` on quit | cleaned |
| `listeners/FactionFriendlyFireListener` | `lastMessageCooldowns` (UUID) | per player | `remove` on quit | cleaned |
| `api/ChestSaveSequencer` | `busy` (clan to job queue) | clans with pending saves | `remove` when the queue drains | cleaned |
| `tasks/PlaytimeLedger` | `stored`, `pendingMillis`, `inFlight` (UUID) | per player | `remove` after flush and quit | cleaned |
| `tasks/PlaytimeTracker` | `sessionStart` (UUID) | online players | `remove` on quit | cleaned |
| `tasks/TeleportWarmups` | `pending` (UUID) | players with a warm-up | `remove` on use or cancel, `clear()` | cleaned |
| `tasks/ClaimedChunksParticleTask` | `viewers` (UUID to state) | online viewers | not on quit: the timer pass drops entries whose player is offline (`removeIf`), so an entry lives at most one pass | cleaned (corrected: was listed as "remove on quit") |
| `managers/FactionManager` | `factionCacheByName`, `factionCacheByID`, `savedScores` | loaded clans | `evictIfOversized()` at 4096, idle clans first; `remove` on disband | bounded |
| `managers/FactionManager` | `pendingNames`, `pendingIds` | loads in flight | removed on completion | cleaned |
| `managers/FactionPlayerManager` | `factionPlayerCacheById`, `...ByName`, `online`, `offline` | loaded players | `online` removed on quit; quit moves the player to `offline`, capped at `offlineLimit`; `clear()` on reload | bounded (corrected from "remove on quit") |
| `managers/FactionBenefitsManager` | `playersInChunks`, `playerChunks` | online players | `remove` on move and quit, `clear()` | cleaned |
| `managers/ChatSpyManager` | `spies` (UUID) | spy toggles | `forget` on quit (`PlayerQuitListener`) | **fixed**: no quit path existed, so a staff member who quit while spying stayed in the set (tested in `ChatSpyStateTest`) | fixed |
| `scheduler/TaskRegistry` | `running`, `fingerprints` | named tasks | `remove` on cancel, `clear()` | bounded |
| `hooks/MineClansPlaceholder` | `warpCounts`, `featureCounts` | clans, feature names | `clear()` on refresh | cleaned |
| `hooks/ProtocolLibHook` | `beaconCache` (UUID) | per player | `remove` on quit, `clear()` | cleaned |
| `hooks/DynmapMarkerBatch` | `pending` (marker key) | markers changed since flush | `clear()` on flush | cleaned |
| `holograms/HologramService` | `active`, `lastShown` (UUID) | online viewers | `remove` on quit, `clear()` | cleaned |
| `effects/BorderService` | `states` (UUID) | per player | `remove` on quit, `clear()` | cleaned |
| `effects/GlowService` | `applied` (viewer to targets) | per viewer | `remove` on quit, `clear()` | cleaned |
| `modernlib/menus/Menu` | `items` | per menu instance | lives with the menu object | not a cache |
| `modernlib/config/ConfigWrapper` | `colorTextMap`, `baseTextMap` | config keys | `clear()` on reload | bounded |
| `providers/redis/FactionMessageSub` | `factionActions` | fixed action names | registered at startup | bounded |
| `utils/Materials`, `FactionNamingUtil`, `MaterialFallbacks`, `FactionsCommand`, `CommandPermissions`, `FactionPlaceholders`, `ReloadPlan` | static sets and maps | fixed or config | set at startup or reload | bounded |
| `utils/SoundUtil`, `utils/particle/*`, `utils/Titles` | reflection and sound lookup caches | fixed class and name set | never removed; keys are fixed | bounded |
| `MineClans` | `startupStageFailures` | one per failing stage | cleared with the plugin | bounded |

Changes in this pass: `ClaimAlertFeature.lastSent` and `ClaimTrustFeature.names` are now capped. Each has a test
(`ClaimAlertRulesTest.aClanIsDroppableOnlyWhenEverySlotIsDueOrNeverSent`, `ClaimTrustNameCacheTest`). The alert
check, record and prune now run as one atomic per-clan `ConcurrentHashMap` operation (`ClaimAlertCooldowns`). The
old prune could drop a clan's fresh array while another thread was about to record a send into it, so a second
thread could win the same slot. `ClaimAlertCooldownsTest.concurrentClaimsGiveExactlyOneWinnerPerClanAndKind` failed
3 of 3 runs on the old logic (two winners for one slot) and passes on the new logic 3 of 3 runs.

### Quit and disband trace (2026-12-04, end to end)

Each quit or disband row was followed from the event or command to the cleanup call. Registration was checked in
`MineClans.enableListenersStage` and `listeners/ListenerPlan`.

| Row | Path traced | Verdict |
| --- | --- | --- |
| `LanguageService.detected` | `PlayerQuitListener` calls `getLanguages().forget` (always registered) | wired |
| `PlayerQuitListener` borders, glow, teleport, holograms, effects | same listener; `BorderService.quit`, `GlowService.quit`, `HologramService.hide`, `Faction.removeEffects` | wired |
| `FactionPlayerManager` cache | `PlayerQuitListener` calls `saveOnQuit`, which saves, removes from `online`, and moves the player to the `offline` set. That set is capped at `offlineLimit` and drops its oldest entry (corrected: quit does not remove the player outright) | wired, bounded |
| `AutoClaimFeature` toggles, cooldowns | `AutoClaimFeature.onQuit`; registered when auto-claim is enabled (`ListenerPlan.AUTO_CLAIM`) | wired |
| `HomesFeature` `LAST_CLICK` | `HomesFeature.ClickTracker.onQuit`; registered with the auto-claim gate that also gates the writer | wired |
| `MuteFeature` `ACTIVE`, `SESSIONS` | `MuteFeature.onQuit` calls `endSession`; always registered | wired |
| `FactionFriendlyFireListener` cooldowns | `onQuit`; always registered | wired |
| `PlayerMoveListener` holograms | `onQuit` calls `holograms.forget`; always registered | wired |
| `PlaytimeTracker` `sessionStart` | `onQuit`; registered with the tracker | wired |
| `FactionBenefitsManager` `playerChunks`, `players` | `FactionBenefitsListener.onPlayerQuit` calls `setChunk(null)`, which removes both | wired |
| `ChunkProtectionListener` throttle | `onQuit` calls `messageThrottle.forget`. The listener is registered only while claims are enabled, so a disable during a session leaves entries until restart (small, bounded by players seen while enabled) | wired, minor gap noted |
| `ChatSpyManager` `spies` | no quit handler existed | **was not wired, fixed** (`PlayerQuitListener` calls `forget`) |
| `ClaimedChunksParticleTask` `viewers` | no quit handler; the timer pass removes offline entries | row wording corrected |
| Disband: player `/f disband` | `ClanLifecycleOps.disband` clears chat history, claims, members, then `FactionManager.disbandFaction`, which clears quest, perk, level, slow-chat, tag, welcome, war, claim flags, roles | wired |
| Disband: admin `/f delete` | `FactionLifecycleService.commitDelete` cleared levels, tags, welcome, wars, claim flags, roles only | **was not wired for quest, perk, slow-chat and chat history, fixed** in `SingletonHost.forgetPluginServices`. Singleton wiring is not unit tested (it needs the plugin singleton) |
| `ClanChatHistory`, `SlowChatFeature`, `QuestService`, `PerkService` on the async `FactionLifecycleService.disbandFaction` path | that method is not called from any command in `src/main` (only tests use it) | not reachable from a player |

Not verified: no server was run, so there is no heap measurement. The quit and disband traces are read from source and
registration code; the singleton-wired lines are not executed by any test.

## 16. Scoped composition for the features added since section 15 (2026-12-04)

Method: the section 7 style. One component per test, 1M calls each (the prune scan uses 10k
calls, because 1M scans of 2000 entries is a multi-second run on its own). Each run is a
warm-up of a tenth of the calls, then a timed loop. Allocation is read from `ThreadMXBean` over
100k calls. Tests: `features/Section16MicroBenchTest`, `commands/ChatAliasMicroBenchTest`,
`listeners/ProtectionSettingsMicroBenchTest`. The numbers are printed as `PERF16 ...` lines in
the test output. The assertions are allocation floors (0 B) and a 10 s ceiling per run, not timing
thresholds. Single JVM, javac build, busy machine: treat the ns figures as ±30%.

Per-operation cost after this change:

| Component | ns/call | Allocation | Notes |
| --- | --- | --- | --- |
| Command-alias routing (`ChatAliasRules.dispatches`), lower-case allow-listed word | 13.7 | 0 B | 15-word default allow-list. Mixed case 37.9 ns and allocates the lower-cased copy |
| Protection snapshot read (volatile load plus field reads) | 2.8 | 0 B | The snapshot is built only on reload |
| Title placeholder, cache hit (`ClanTitleCache.get`) | 8.0 | 0 B | Lock-free `ConcurrentHashMap` read |
| Title placeholder, cache hit with `requestTitle` (`isLoaded`) | 8.7 | 0 B | Was a monitor-guarded `startLoad` call on every hit (fixed, see below) |
| Slow chat, held message (`SlowChatFeature.reserve`, 1 sender) | 24.7 | 0 B | Read from the code, the old path allocated a capturing `removeIf` lambda per message (not measured before the change) |
| Slow chat prune scan, 2000 senders (old per-message cost) | 18,516 | per call | Measured on `pruneSent` alone; this is what every message paid before the throttle |
| Kill milestone check, old (parse per kill) | 66.4 | per call | `KillMilestoneRules.parse` ran on every kill |
| Kill milestone check, cached (`milestonesFor`) | 3.8 | 0 B | Same list object returned until reload |

Composition for one active player, one simulated second, with these assumed rates (a ranking,
not a server profile): 1 slow-chat message, 0.1 `/c` alias routing checks, 1 title placeholder
read, 2 protection snapshot reads (block and interact events), 0.01 kill (1 kill per 100 s):

| Subsystem | ns per second (after) | Share (after) | ns per second (before) |
| --- | --- | --- | --- |
| Slow chat (held or sent path) | 24.7 | 61% | 24.7 + prune scan (see note) |
| Title placeholder | 8.7 | 22% | 8.7 |
| Protection snapshot | 5.6 | 14% | 5.6 |
| Command-alias routing | 1.4 | 3% | 1.4 |
| Kill milestones | 0.04 | 0.1% | 0.66 |
| Total | 40.4 | 100% | 41.1 + prune scan |

Note on the "before" slow-chat cost: the old `reserve` scanned the whole send map on every message.
Its cost grows with the number of players who spoke in slow mode recently. At 2000 senders that scan
alone is 18.5 microseconds per message, about 750 times the new held-path cost. A normal server has far
fewer recent senders, so the prune scan is not in the table above; the scan figure is the worst case
the fix removes.

Reading: none of these paths is a measurable share of a 50 ms tick at normal use. The slow-chat held
path is the largest share only because the other paths are cheaper; it runs once per message and only
in a clan with slow mode on. Without slow mode, `reserve` returns at the first check.

Fixes in this unit (each one is covered by the numbers above):

- `SlowChatFeature.reserve` pruned the send map on every message, and its `removeIf` lambda captured
  `now`, so every message allocated and scanned the map. The prune now runs at most once per minute
  (`PRUNE_EVERY_MILLIS`). A stale entry gives no wait, so pruning only frees memory; correctness is
  unchanged. The double lookup (`containsKey` then `get`) is now one `get`.
- `AchievementRewardService.requestTitle` took the cache monitor (`startLoad`) on every placeholder
  request, even when the title was already loaded. It now checks `ClanTitleCache.isLoaded`, which is
  lock-free, and only takes the monitor on a miss.
- `KillMilestoneFeature.announce` parsed and validated the configured milestone list on every kill.
  It now caches the parsed list keyed by the configured object (`milestonesFor`). The config read
  returns the same object until a reload, so a reload produces a new parse. The one-time invalid-entry
  warning now runs with the parse, once per configured value.

Checked and not changed:

- `PlayerMoveListener` and the chat listener's routing: the slow-chat and mute checks are primitive; the
  chat event allocates nothing new on the non-clan path.
- `MineClansPlaceholder.title()` wraps its lookup in a `withFaction` lambda that captures `this`. That is
  one small object per placeholder call. Not changed in this unit: it is a per-placeholder cost of tens of
  nanoseconds, below what a scoreboard refresh would notice. Open item.
- `ChatAliasRules.dispatches` lower-cases the typed word. Lower-case input returns the same string, so the
  common path allocates nothing; mixed-case input allocates one copy. Not changed.

Not measured in this unit: the move event path (section 6 and 8 cover it), the full
`FactionPlaceholders.resolve` path with a real facts source (section 7 covers it), and any server-side
profile. No live server was run.

## 17. Radar hot path: composition (scoped, one component)

Test: `perf/RadarMicroBenchTest`. One run is 20 radar passes over 100 viewers against 100 players
(a 10x stress case: radar.yml's default is one pass per 10 ticks). It times the production kernel
`RadarTopK.consider`, change detection `RadarTopK.prepare`, the action-bar line build, and the snapshot
comparison that every player does per pass. Allocation is read from `ThreadMXBean` over the scan and
change detection only. The test prints the shares; the figures below are shares, not absolute times.

Measured composition (two runs on the same machine; the spread between runs is shown):

| Phase | Share, run 1 | Share, run 2 | Note |
| --- | --- | --- | --- |
| Candidate scan (`consider`, radius test first) | 59.6% | 45.7% | Largest share; the fixed-size top-K insert is inside it |
| Change detection (`prepare`) | 13.7% | 10.3% | Arrow index per kept target, compared to the last sent frame |
| Action-bar line build | 25.8% | 43.3% | The benchmark changes the viewer yaw every pass, so almost every frame differs; real frames are often unchanged and skip this phase |
| Snapshot comparison (`sameState`) | 0.9% | 0.7% | One compare per player per pass |

Allocation: the scan and change detection allocate nothing per candidate. The test asserts under 64 KB
for the whole 20-pass scan (2000 viewer passes, 200,000 candidates). The per-viewer ally lambda is built once
per viewer in the test; in the live service one small lambda is built per viewer per pass.

Before this change the render built a `RadarRules.Target` per candidate, sorted the full list, and
built the line every pass. It read `radar.yml` and translated the colour codes for every viewer on every
pass. Those costs are gone: settings are cached and reloaded, colours are translated once, the buffer is
fixed at 20 targets, and an unchanged frame is skipped until a 30-tick keepalive.

Not measured: the per-player region hop (one `runForEntity` per online player per pass while radar or a
Bloodbath is active). Its cost depends on the server's scheduler and is not reproducible in a unit test.
On Folia that is one task per player per interval; on Paper it runs inline on the primary thread.

## 18. Hot-path composition for chat, protection, placeholders and labels (scoped, one component per test)

Method: section 7 and 16 style. One component per test, 1M calls each (warm-up a tenth, then a timed loop), with
allocation read from `ThreadMXBean` over 100k calls where the path is expected to be allocation-free. The tests print
`PERF18` lines; the assertions are allocation floors (0 B) and a 10 s ceiling per run, not timing thresholds. Javac
build, single JVM, busy machine: treat ns figures as plus or minus 30%. Shares are the ranking under the stated rates,
not a server profile.

Tests: `listeners/ProtectionDecisionMicroBenchTest`, `hooks/PlaceholderKeysMicroBenchTest`,
`chat/ChatFormatMicroBenchTest`, `commands/CommandLabelMicroBenchTest`. Equivalence tests for the fixes:
`hooks/FactionPlaceholdersEquivalenceTest`, `features/HomesCooldownPruneTest`.

### Chat decoration (clan and global chat)

| Component | ns/call | Allocation per call | Notes |
| --- | --- | --- | --- |
| `ChatFormat.render`, clan template (5 placeholders) | 358 | about 456 B | One `substring` per placeholder key, the builder, and `toString` |
| `ChatFormat.render`, global template (6 placeholders) | 365 | similar | Same code path |
| `ChatFormat.insertBeforeName` (Vault format) | 29 | about 56 B | `escapeFormat` copy and the concatenation |

Composition, one chat line (one render, and one `insertBeforeName` when a Vault format is set): render 92.4%,
insertBeforeName 7.6%. The render is the biggest per-call allocation found in this section (about 456 B per line).
Not changed: each placeholder key is a `substring` because `Map<String,String>` needs a `String` key. Removing it
needs callers to pass pre-indexed values, which changes the chat listener contract. Declined in this unit; next unit.

### Placeholder resolution (all keys a scoreboard or chat format reads)

Facts source is the constant-answer `Proxy` from section 7, so the proxy's own cost is included and dominates the
`quest_progress_*` and `upgrade_*` rows.

| Key | ns/call before | ns/call after | Share after (one read of each key) |
| --- | --- | --- | --- |
| `power` | 10.0 | 27.5 | 6.0% |
| `online` | 25.1 | 32.5 | 7.1% |
| `tasks` | 41.8 | 23.8 | 5.2% |
| `name` | 42.1 | 20.9 | 4.6% |
| `prefix` | 25.9 | 28.7 | 6.3% |
| `title` | 38.4 | 45.2 | 9.9% |
| `leaderboard_3` | 103.2 | 29.7 | 6.5% |
| `upgrade_member_cap` | 215.0 | 119.6 | 26.2% |
| `quest_progress_daily` | 82.6 | 88.4 | 19.3% |
| `unknown_thing` | 108.9 | 41.0 | 9.0% |
| Total (one read of each) | 693.0 | 457.1 | 100% |

The "before" and "after" columns come from two runs on the same machine. The rows without a changed code path (power,
online, tasks, name, prefix, title) moved by the run-to-run noise, which is about the size of the change in those rows;
only the `upgrade_*` and `leaderboard_*` rows are a real improvement. The `power` row at 10 ns in the first run and 27
ns in the second is the noise band, not a regression.

Fixes in this unit:
- `FactionPlaceholders.resolve` took `substring` of the suffix for `leaderboard_N` and `upgrade_*`, and
  `upgradeType` upper-cased the suffix (a new string for any lower-case input). `leaderboardPosition` now parses
  short digit runs in place (anything else still goes through `Integer.parseInt`), and `upgradeTypeAt` compares ASCII
  suffixes against the enum names in place. Non-ASCII suffixes take the original string path.
  `FactionPlaceholdersEquivalenceTest` checks every case against the old expression.
- `quest_progress_*` and `quest_target_*` still take a substring, because the facts interface takes a `String`.
  Declined: changing that interface touches the facts providers. Next unit if it shows in a real profile.

### Protection decision (pure part)

| Component | ns/call | Allocation per 100k calls | Share (one block event, assumed rates) |
| --- | --- | --- | --- |
| `ProtectionRules.relationOf` | 9.0 | 0 B | 13.6% |
| `ProtectionRules.playerMayAct` with grants | 17.5 | 0 B | 26.4% |
| `ProtectionRules.capabilityOf` | 39.2 | not measured (enum switch) | 59.1% |
| `ProtectionRules.dispenserProjectileMayFire` | 6.3 | not measured | 0.9% |

Rates assumed: one `relationOf`, one `playerMayAct`, one `capabilityOf` per event, one dispenser check per 10 events.
The decision is allocation-free already (`EnumSet.contains`, enum switches). The Bukkit adapter in
`ChunkProtectionListener` is excluded from this section by design. Nothing changed. `capabilityOf` is the largest
share at 39 ns but is still below 0.1 microseconds per event.

### Command label resolution and chat alias routing

- `CommandLabelRules.resolve`: 351 ns per call, but it runs once per enable and per reload, not per command. Not a
  hot path; no change.
- `ChatAliasRules.dispatches` (smart mode): measured in section 16 (13.7 ns lower-case, 37.9 ns mixed-case with the
  copy). Re-measured nothing in this unit.

### Not measured in this unit

- Clan-task `recordEvent` cache path: `TaskService.cached` is a `ConcurrentHashMap.get`, the same shape as the title
  cache in section 16 (8 ns, 0 B). `TaskService` needs a live `MineClans` plugin for its constructor, so it cannot be
  built in a unit test without a plugin fake. `recordEvent` itself runs once per event run and copies the participant
  set (one `HashSet` per run). Not hot; not changed.
- Move event pure parts: `MovementGeometry.changedChunk` is in section 7 (3.9 ns, 0 B). No new measurement.

### Static and per-player cache audit (non-excluded packages)

| Cache | Key | Bound and eviction | Result |
| --- | --- | --- | --- |
| `HomesFeature.COOLDOWN_UNTIL` | player | Removed on `startCooldown` (expired entries) only, not on quit | Fixed: quit and read after expiry remove the expired entry; live entries kept |
| `HomesFeature.LAST_CLICK` | player | Removed on quit | OK |
| `SlowChatFeature.SECONDS`, `LAST_SENT` | clan, player | Clan removal on disband; sends pruned at most once a minute (section 16) | OK |
| `JoinRequestFeature.PENDING_NAMES`, `LAST_ALERT` | clan | Removed on clan disband | OK, bounded by clans |
| `ExtrasFeature.BAN_NAMES` | clan | Removed on clan disband | OK, bounded by clans |
| `MuteFeature.ACTIVE`, `SESSIONS` | player | Removed on quit | OK |
| `SoundUtil.SOUNDS` | config string | One entry per distinct configured sound name | OK in practice; bounded by config |
| `ParticleUtil`, `PacketParticleUtil`, `Titles` caches | class or method name | Finite set of reflected names | OK |
| `FactionNamingUtil.BLACKLIST`, `FactionPlaceholders.UPGRADES_BY_NAME` | static | Built once | OK |

### Verification

- Full harness (`mc-all`, javac of main and test, JUnit over every `*Test`): exit 0, 2009 tests OK. This includes the
  gate tests FactionsSubcommandCatalogTest, CatalogKeyUsageTest, NewFeatureCatalogTest, ResourceYamlStyleTest,
  ReadmeConfigTableTest, LanguageServiceTest and BrandWordingTest.
- No live server was run. The numbers are from the javac fallback build in one JVM.
- Files not changed by this unit: `ChunkProtectionListener`, `FactionsCommand`, `MineClans` and `menus/` (owned by
  other work). No changes there were needed.
