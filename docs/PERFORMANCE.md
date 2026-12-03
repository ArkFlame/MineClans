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
Lookups do three map hops and no boxing. The public API is unchanged. Distinct coordinate
pairs always produce distinct keys, which is covered by a unit test.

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
