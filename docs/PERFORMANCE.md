# MineClans performance audit

Scope: a code-reading audit of per-tick, per-move and per-event hot paths, plus
UUID and faction-keyed memory. No server was run and no profiler was used, so
every finding is from reading the code. Numbers are not measured.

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
