# Verification

Scope: the ClanTitleCache generation eviction, the role permission editor (`/f roles`), and the docs for both.

## How it was checked

Maven was not used (the local repository is hook-blocked for this workspace). Each check compiled the tree with `javac`
against jars from `~/.m2` (one version per artifact: spigot-api 1.20.1, snakeyaml 2.7, guava 33.5.0-jre, slf4j-api
1.7.30, sqlite-jdbc 3.46.0.0, plus the hook and adventure jars the sources import). `MineClans-1.2.1.jar` was excluded,
and `src/main/resources` was on the test classpath ahead of the compiled classes. Annotation processing was off
(`-proc:none`). JUnit 4.13.2 ran every `*Test` class under `src/test/java`.

## Results

| Step | Evidence |
| --- | --- |
| ClanTitleCache: new eviction tests, red | 2 failures before the change (`aForgottenClanWithNoOutstandingTokenLeavesNoGenerationEntry`, `theGenerationEntryIsKeptWhileAGrantTokenIsOutstandingAndDroppedAfterIt`); the third new test passed on the old code and guards a behaviour the new design must keep. |
| ClanTitleCache: green | `ClanTitleCacheTest` 12 of 12 OK. |
| RolePermissionRules: red | Test class did not compile before the class existed. |
| RolePermissionRules: green | 13 of 13 OK (8+ rule tests plus the viewer-rank gating tests). |
| Full suite, unit 1 | 1551 of 1551 OK. |
| Full suite, final | 1564 of 1564 OK (`mc-run5`). |
| Catalog key check | Found and fixed: the menu read `roles.*` instead of `features.roles.*`. `CatalogKeyUsageTest` caught it; passes now. |

## Not verified

- No live server was started, so the menu was not seen in a running game. Inventory click handling needs a Bukkit
  server; the click decision itself is the pure `RolePermissionRules.checkToggle` and is covered by its tests, but
  the `RoleEditorMenu` item wiring is only checked by compilation.
- Folia thread placement was reasoned from the existing menus (clicks arrive on the player's thread, writes go through
  `RolesService` to the database executor), not run on Folia.
- Legacy (1.8) material and data fallbacks follow the `MenuConfig` pattern used by `members`; not run on a 1.8 server.

## Session: permission names, editor clicks, trigger tests

Same method as above: `javac` against `~/.m2` jars, JUnit 4.13.2, no Maven, no live server. The classpath pinned
spigot-api 1.20.1, snakeyaml 2.7, guava 33.8.0-jre, sqlite-jdbc 3.46.0.0, slf4j-api 2.0.17, and the optional hook jars
the sources import (HikariCP 3.4.5, jedis 5.2.0, packetevents 2.14.0, Vault 1.7.1, dynmap-api 3.3, ProtocolLib 5.3.0,
placeholderapi 2.11.5, bungeecord-chat 1.20, gson 2.10.1).

| Unit | Red | Green |
| --- | --- | --- |
| 1. roles.yml permission names | `RolePermissionCatalogueTest` did not compile (class absent). | 22 of 22 OK with `RolePermissionRulesTest`. |
| 2. Role editor clicks | Table run on the shared listener: shift, double, number-key, middle and drop clicks each flipped a permission (6 writes). | 19 of 19 OK with `OpenMenusTest` and `MembersMenuNameTest`; `RoleEditorMenuClickTest` 10 of 10 after the `plainClicksOnly` fix. |
| 3. Kick and claim-fill triggers | `MemberLeaveStepsTest` and `ClaimFillSettleTest` did not compile (seams absent). | 14 of 14 OK with `ClanMemberOpsTest`; the new suites are in the full run. |

Full suite after each unit: 1584 OK (unit 2), 1582 OK (unit 3, list before the two new classes), 1591 OK (unit 3, all
243 classes). The last full run is the one to trust.

Caveat on unit 1: the red step was a missing class, not a failing assertion. The shipped bug (uppercase entries refused
by `set`) is covered by `setAndCheckAgreeOnAMixedCaseConfiguredPermission`, which fails if the list is not normalised.
`RolesService` itself needs a `MineClans` instance, so its wiring is not run in a test; the pure catalogue is.

## Not verified (this session)

- No server ran. The click table proves the menu's dispatch on Bukkit events with proxy fakes; it does not prove what a
  player sees in the grid.
- `UpgradesMenu` and `MembersMenu` click tables were declined: both need the live upgrade and membership services, and
  a cheap seam was not available in this session. Their click handling is unchanged.
- The async API kick (`FactionLifecycleService.kickPlayer`) keeps a source check; it needs `Bukkit.getPlayer` and
  `MineClans.runSync`.
- The nametag feature (task 4) was declined; see `docs/HANDOFF.md`.
