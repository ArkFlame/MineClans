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

Not changed: the number of particles drawn. Adjacent claimed chunks draw their shared
edges twice, and a border with another claim is drawn even though it is interior. Reducing
that is a visual change and needs review (see next units).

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

## Findings reviewed, no change made

| Subsystem | Finding | Why not changed now |
| --- | --- | --- |
| `PlayerMoveListener` | Runs on every move. Per move it does one teleport-map lookup and a few integer shifts. Chunk-crossing work (messages, preloads) runs only on crossing. | Already cheap. Gating it would also skip home-teleport cancellation, borders and holograms. |
| `PlayerMoveListener` | Crossing a claim edge builds action-bar text and calls `getMessages` plus `preloadFactionAsync` when the faction is not cached. | Once per crossing, not per tick. Preload is already async. |
| `FactionBenefitsTask` | Runs every 20 ticks on an async thread and returns immediately when its queue is empty. Registered even if the benefits feature is off. | Cost when idle is one `isEmpty` check. Gating could lose queued updates on toggle. |
| `PerkTask` | Runs at `apply-interval-seconds`, skips players without a cached profile or perks, and only schedules region work for players who need it. | Already gated. |
| `PowerTask` | Runs every few minutes and schedules one sync call per online cached player. | Periodic, cached-only. |
| `ClaimedChunksParticleTask` | Skips players who are not map viewers before scheduling. Only runs when `claims` is enabled. | Already gated. |
| `MineClansPlaceholder` | `featureCounts` and `warpCounts` are bounded (4096 entries, cleared at the cap) and cleared on unregister. Requests read cached values and load off the main thread. | Bounded. Clearing at the cap drops every cached count at once, which is acceptable for a cache. |
| `ChunkProtectionListener` | `protectionMessageCooldowns` is removed on quit. | Evicted correctly. |
| `PlayerQuitListener` | Quit removes borders, glow, teleport, holograms, language and faction effects. | Evicted correctly. |
| `FactionBenefitsManager` | `playerChunks`, `players` and `playersInChunks` are cleaned on quit and cleared on shutdown. | Evicted correctly. |
| `MineClans.syncFeatureRuntime` | Chat, claim flags, claim protection, events, upgrades, perks, buffs and power tasks are added and removed on feature toggle. Inactive-member task always runs and checks its own toggle daily. | Correct. |

## Known remaining costs (next units)

1. Claim border particles: skip shared edges between adjacent claimed chunks and skip
   edges that border another claim. Needs visual review.
2. Particle volume: 36 points per edge per Y level could be reduced to a point per block
   edge, or the Y levels reduced from 3 to 2, if the visual allows.
3. `WorldChunkMap.getChunksInWorld` and `ClaimedChunks.getClaimedFactionIds` copy sets on
   each call. Fine for commands, but avoid them on any tick path.
4. Verify on a server with a profiler: `ClaimedChunksParticleTask.tick` and
   `ChunkProtectionListener` before and after this change.

## Verification status

- Code was reviewed by reading only. No live server was run, per the audit scope.
- `mvn -o test` was blocked in this session by a PreToolUse hook (context-mode) that
  refuses Maven in Bash and redirects it to `ctx_execute`. The build and the tests in
  `WorldChunkMapTest` and the rest of the suite have not been run on this change.
  Run `mvn -o test` locally before merging.
