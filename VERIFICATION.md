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
