# Handoff

For whoever takes over MineClans with no one to ask. Start with `docs/VERIFICATION.md`: it says what the tests
prove and what has never run on a server.

## What changed in the last pass

- `main` was merged into this branch before the work started.
- Death and kill bookkeeping in `ClanCombatOps` now run through `DeathPorts` and `KillPorts` seams. Production wiring
  is the same as before; tests use in-memory fakes (`ClanCombatOpsDeathTest`, `ClanCombatOpsKillTest`).
- Fixed: a death's power loss was never published to redis, so other servers kept the pre-death power. The applied,
  floor-clamped delta is now published.
- Fixed: `Faction.updatePower` truncated each member's fractional power. Members are summed as doubles, then truncated.
- Docs: CHANGELOG `Unreleased` entries for both fixes, README `power.yml` row names `power-loss-on-death`,
  VERIFICATION has a section for this pass.

## Test first on a test server

1. Read `docs/VERIFICATION.md` section 2 (never run on a server) and section 3 (manual checklists).
2. Run checklist item 7 (Redis cross-server) with `power-loss-on-death` set to 2 on both servers. Die on server A and
   check the power on server B. Before this pass B kept the old value.
3. Check that a kill and a death on a clan with power below zero still save and show the right clan total.
4. Then the items for features you ship: stuck (`/f stuck`), creation fee refund, BlueMap (opt-in).

## Config files to review before shipping

- `power.yml`: `power-loss-on-death` (0 disables it). The -10 floor is hard-coded in `FactionPlayer.setPower`, not
  configurable.
- `protection.yml`: ally and truce grants per action. All default to `false`.
- `stuck.yml`, `creation-fee.yml`, `welcome.yml`: new in recent releases; check defaults and the lang keys they use.
- `bluemap.yml`: `enabled: false` by default. Never run against BlueMap.
- `redis.yml`: needed to test the cross-server power fix.

## Known open items

- Maven is hook-blocked in the agent sandbox. Verification here used javac with the `~/.m2` jars and JUnit 4.13.2.
  Run `mvn -o test` once on a machine where it is allowed.
- Under that javac run, 45 of 995 tests fail with environment errors (HikariCP, sqlite-jdbc and Jedis class init,
  a slf4j provider clash). They are not caused by this pass, but no baseline was taken. Treat them as unverified.
- Death and kill tests exercise the seams, not the real `PlayerDeathListener`/`PlayerKillListener` callers.
- The `ProtectionRules` and listener work belongs to another owner. This pass did not touch it.
- The `addDeath` path logs nothing on failure beyond the `ERROR` result. Consider a warning log for production.
- Manual checklists have no items yet for `/f stuck` or the creation fee refund (see VERIFICATION section "Death power").
