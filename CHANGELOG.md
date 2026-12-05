# Changelog

## Unreleased

## 2.0.2

- Fixed: `/c list`, `/c who` and `/c upgrades` no longer show power or claims when those features are disabled.
- Removed: `/c warp` (use `/c home`; warp data is kept).
- Changed: clan chat status messages show how to switch channels (`/c chat` rotates, `/c chat <f|a|t|public>` sets one).

- Fixed: the clan quests menu drew quest icons over the left and right border columns. Quests now fill the inner
  7-column grid, 28 per page, so the frame stays whole and page 1 holds more quests.
- Changed: the menus share one style (`menus/MenuStyle`): the same title, label and requirement colours, the same grey
  filler pane for the perks and quests menus, and the same bottom-row previous, page and next slots for members and
  quests. Config keys and the shipped `menus.yml` values are unchanged.
- Added: `MenuStyleLayoutTest` checks that navigation sits on the bottom row, content never lands on the border or the
  navigation row, and the inner grid has seven columns at every row count.
- Changed (refactor, no behaviour change): `FactionsCommand` is split along its existing seams. The subcommand table
  moves to `FactionsSubcommands`, the feature list to `FactionsFeatureRegistry`, the help pages to `FactionsHelpUsages`
  and the tab suggestions to `FactionsTabSuggestions`. `ChunkProtectionListener` keeps its handlers and moves the
  non-player ownership decisions to `ChunkProtectionPhysics`. `MineClans` delegates its thread and region helpers to
  `MineClansScheduling`. Public signatures are unchanged. Added `FactionsSubcommandTableTest`, `MineClansSchedulingTest`.
- Added: `ColorCodeHygieneTest` guards every `messages.yml`, `lang/en.yml` and `lang/es.yml` value against a doubled
  `&&`, a stray `&` that is not a colour code, and an unfinished `&#` hex colour.
- Added: radar team-colour glow (`glow.enabled` in `radar.yml`, default off). Each viewer gets green member, blue ally
  and red enemy teams that exist only on their client, with a glowing effect refreshed while the target is in range.
  Needs PacketEvents and a 1.9+ client; otherwise the action-bar compass alone is shown. Any packet failure turns the
  glow off for the run and logs one warning. Not yet checked on a live server.
- Added: radar particle trail (`trail.enabled`, `trail.particle`, default off), one particle per target in range,
  shown to the viewer only.
- Added: Bloodbath kill feed. Members of the two clans involved see `event.bloodbath.kill-feed` on each counted kill,
  at most one line every 3 seconds. At the end the three clans with the most kills are broadcast.
- Added: scheduled Bloodbath (and any preset): `schedule.every-minutes` in `events.yml` starts the preset every N
  minutes, at the next gap between events. Default 0 keeps the random pool only.
- Changed: `/f events` follows `events.yml` `enabled: false`: it disappears from help and tab completion and says the
  events feature is disabled. `/radar` offers no tab completions.
- Added: `power.enabled` in `power.yml` (default `true`). When `false`, power gates nothing: the claim cap is the plain
  hard cap, raids through power never happen, no power is lost on death, recovery does not run, `/f power` says power
  is off, and `%factions_power%` / `%factions_max_power%` return `0`. Servers that had `enabled: false` there before
  (which only stopped recovery) now also lose the power cap and raid rule.
- Added: `/f tasks` shows the clan's rank among clans and a progress bar toward the nearest upgrade that waits on tasks.
  The upgrades menu shows the tasks requirement as current/required (for example `Tasks: 9/10`), green when met.
- Added: `%mineclans_tasks%` placeholder, a short alias of `%factions_tasks_completed%` (old name kept).
- Added: `daily-cap` and `weekly-cap` in `tasks.yml` (default `0`, unlimited). Completions are counted from the task
  log for the current UTC day or ISO week; a completion over the cap is refused and not logged.
- Added: `events.min-score` in `tasks.yml` (default `1`). A clan must score that many event points in a run to earn
  its participation or win credit. Default behaviour changes only for clans that took part with zero or negative points.
- Fixed: chest pages whose save failed after every retry are written to a `chest_parked` table (new versioned
  migration), so a restart before the retry succeeds no longer loses them. They reload on the first chest activity
  after startup.
- Fixed: Dynmap and BlueMap remove a claim marker when the new owner is not in the faction cache, instead of leaving
  the previous owner's marker on the map.
- Fixed: Redis reconnects back off from 1 second to 30 seconds (they were every second), and each outage logs once.
  Publish failures log one warning per outage.
- Fixed: a deprecated `PlayerInteractEvent.isCancelled` call goes through `Cancellable`. Behaviour is unchanged.
- Added: `/f radar` (permission `mineclans.radar`) toggles an action-bar compass with nearby clan members (green),
  allies (blue) and enemies (red), with direction arrows from the viewer's yaw and distances in blocks. Configured in
  `radar.yml`: `radius`, `include-enemies`, `max-targets`, `update-interval-ticks` and the colours. The PacketEvents
  glow renderer is not in this build; the action bar is used on every version.
- Added: Bloodbath event preset (`mode: bloodbath` in `events.yml`, example commented out). The clan with the most
  kills wins. Only kills between different clans count (allies only with `allies-count: true`), a repeat of the same
  victim inside `repeat-cooldown-seconds` does not count, and zero kills means no winner. During a running Bloodbath,
  nearby players are shown to everyone on the action bar as enemies (`reveal-radius`, or `reveal-mode: all`).
- Added: base-reveal rules (`BaseRevealRules`: which clans can be revealed and the hint line). The event preset, the
  action bar, bossbar, hologram and `/f events bases` are not built yet.
- Changed: `/c` runs any real subcommand by default (`command-alias.mode: smart`), so `/c create Alpha`, `/c join`
  and `/c invite` work. Other first words are clan chat. `command-alias.allow-list` is now an optional override,
  `mode: allow-list` restores the old model, and `command-alias.block-list` (empty by default) lists words that are
  always chat. `/c chat <word>` says a subcommand word in chat. Tab completion after `/c` offers the same words.
- Added: `commands.yml` with `labels` and `disable-labels`. Unregisters labels such as `f` at startup (restart needed),
  so `/clans` can be the only label players see. Help and usage text show the first remaining label.
- Added: `branding.yml` with `name` (default `MineClans`, placeholder `%brand%`) and `plural-name` (`%brand_plural%`).
  `enabled: false` restores the Factions wording. Lang and messages files now use `%label%` for the usage prefix.
- Changed: claim subcommands (`claim`, `unclaim`, `claims`, `tpclaim`, `map`, `mapmode`) follow `claims.yml`
  `enabled` and are hidden from help and tab when claiming is off. FAQ in the README explains what power still does.
- Clan TASKS counter: every clan quest completion and event participation or win adds to a per-clan
  `tasks_completed` total (quest 1, participation 1, win 2; weights and on/off switches in `tasks.yml`). Stored in
  `clan_task_stats` and `clan_task_log` through a versioned migration, with idempotent writes per period and purge on
  disband.
- Upgrades can require `tasks: N` (shown as a "Tasks" line in the upgrades menu).
- PlaceholderAPI: `%factions_tasks_completed%` (cached, non-blocking).
- Changed: `%factions_upgrade_*%` and `%factions_leaderboard_N%` resolve without allocating a substring or an
  upper-cased copy per request (about 40% less time per upgrade placeholder). Same answers, covered by
  `FactionPlaceholdersEquivalenceTest`.
- Fixed: the home teleport cooldown map drops a player's entry on quit once it has expired, and on read after expiry.
  A live cooldown is kept on quit, so relogging does not skip it.
- Added: scoped micro-benchmarks for protection rules, placeholder keys, chat decoration and command label resolution
  (`PERF18` lines, PERFORMANCE.md section 18).

## 2.0.0 - 2026-12-04

Headline features: clan join requests (`/f request`, `/f requests`, `/f accept`, `/f deny`), clan rename with a
database-checked unique name, `/f bans`, `/f roles` as a leader-only permission grid, clan MOTD settings in `motd.yml`,
`/f compare`, `/f achievements` with tiered rewards, a daily login streak, clan chat slow mode and history, kill
milestones, respawn at clan home, and a `/c` shortcut that only runs allow-listed words.

Fixes of note: database work moved off the server thread, chest saves that fail after every retry are held and
retried, bank money calls are classified as refused or uncertain, and migrations for MySQL players and invites keys
are crash-safe.

### Upgrading from 1.2.1

- **New tables.** Two tables are created on first start, named with your table prefix: `<prefix>_player_joins` (join
  history) and `<prefix>_marker_preferences` (map marker settings). Join requests need no table; they are stored per clan.
- **New files.** Each feature has its own `.yml` file, including `requests.yml`, `motd.yml`, `role-editor.yml`,
  `rename.yml`, `login-streak.yml`, `kill-milestones.yml`, `slow-chat.yml`, `respawn-home.yml`, `chat-history.yml`,
  `compare.yml` and `achievements.yml`. Missing files get their defaults on start; see the README upgrade section.
- **Deprecated keys** are listed in the start-up deprecation log: `holograms.yml` `distance` is now
  `max-horizontal-distance`, and `offset` is now `height-offset`; `extras.yml` `motd-max-length` moved to `motd.yml`
  `max-length`.
- **`/c` routing.** A first word after `/c` runs a command only when it is on the `allow-list` under `command-alias` in
  `chat.yml`. Every other first word, such as `leave`, `kick` or `disband`, is sent to clan chat as typed. `/f`, `/clan`,
  `/clans`, `/guild`, `/guilds` and `/factions` still run every subcommand.
- **Reward commands.** The `%clan%` placeholder is sanitised for the console: spaces become underscores and selector,
  separator and argument characters are removed, so the clan `Blue Clan` reaches the command as `Blue_Clan`. Check
  any reward command that expected the raw name.
- **Chest pages** that cannot be saved are held in memory and retried; they are lost if the server restarts before a
  retry succeeds. The severe log names the clan and page.

### Added
- `/f rename <name>` (leader only) checks the name against the database on the database lane, so two clans cannot take the same name, ignoring case. Its cooldown and optional Vault cost come from `rename.yml`, which is enabled by default and set to a 60-second cooldown and a free rename. A paid rename that does not finish is refunded. A rename writes an audit row, tells online members on their own threads, and updates the cached name. A database error after the name changed in memory is logged for staff.
- `/f bans [page]` lists the clan's banned players, ten per page, for moderators. `/f unban` completes names from the cached ban list, so a Tab press never reads the database.
- Join requests (`requests.yml`) get five extras. A requester who is online hears the answer to `/f accept` or `/f deny` on their own thread. Reviewers who can accept requests get one alert when a request arrives, at most once per `alert-cooldown-seconds`. A request older than `expire-hours` (72 by default, 0 keeps them) is dropped when the clan's list is read, with no timer. A clan's denial blocks the same player's new request for `deny-cooldown-hours` (24 by default). `/f accept` and `/f deny` complete requester names from an in-memory list that never reads the database on a tab press.

### Changed
- The clan MOTD has its own `motd.yml`: `max-length` (moved from `extras.yml`, which the deprecation list now reports), `show-on-join`, `join-delay-ticks`, `throttle-seconds` and `who-may-set`. `enabled: false` turns `/f motd` off.
- The MOTD is cleaned on save and on display: obfuscation codes, click and hover JSON and interactive tags are removed.

### Fixed (review notes)
- A chest page saved on a retry from the held queue now publishes the Redis chest refresh, so other servers reload it.
- A join request left at a clan is dropped when the requester has joined another clan, instead of inviting them again.
- The chunk index for faction benefits no longer loses a player when a move and a prune of the same chunk race.
- The clan quests menu title uses the opening player's language; the menu was built with no viewer before.
- `/f rename` refreshes the Dynmap and BlueMap marker descriptions, the live claim holograms and the cached leaderboard pages, so none of them shows the old name after the rename. Open inventory titles still show the old name until the menu is reopened, because Bukkit cannot retitle an open inventory.
- A disbanded clan's ban list is cleared from memory, so `/f unban` completion no longer offers names for a clan that is gone.
- A chest page save that fails is retried on a timer instead of sleeping on the database thread, so a failing clan no longer delays other clans' saves. The clan's own later saves still wait behind its retry, so page order is kept.
- Bank money calls are classified the same way for withdrawals and deposits. A clean refusal (Vault answers failure, no provider, or the call never reached Vault because the server-thread hop was rejected) is rolled back or reported as an error. A throw from Vault after the call may have run is UNCERTAIN: the debit or charge is kept and staff get a severe log line. A deposit whose charge throws reports the new `UNCERTAIN` deposit result (`deposit.uncertain` message) instead of a plain error. A throw from the balance check counts as "cannot afford" with a warning. `EconomyThread` documents which outcomes return and which throw.
- The `withdraw.uncertain` message is also in the legacy `messages.yml` catalog, so the catalog parity tests pass again.
- BlueMap claim updates and the enable refresh no longer throw a NullPointerException when no scheduler exists. Without a scheduler they run inline on the server thread, and are otherwise dropped with a one-time warning.
- Dynmap marker updates are never applied from a non-server thread when no scheduler exists. The batch is drained and the change is skipped with a one-time warning; on the server thread the flush runs at once.
- A clan deposit whose clan store throws after the player was charged refunds the player, and the throw is logged at severe once.
- A withdrawal whose Vault payment throws is no longer rolled back, because the player may already have the money. The clan keeps the debit, the severe log names the player, clan and amount for staff, and the player is told to contact staff (new `UNCERTAIN` result, `withdraw.uncertain` message). A payment Vault refuses is still rolled back.
- MySQL players and invites key migrations are crash-safe: the new table is built under a shadow name, copied, row-counted, then swapped with one atomic `RENAME TABLE`. A failure leaves the original table in place and drops only the shadow; a shadow left by an earlier start is rebuilt.
- MySQL servers damaged by the earlier non-atomic players or invites migration are repaired on startup. When the players or invites table is missing and its leftover backup (the original data) or shadow copy exists, that copy is renamed back before the migrations run, and a severe log line says what was renamed. If the rename fails, the migrations stop for this start so an empty table is not created over the data.
- A failed schema migration is logged at severe with its id, is not recorded as applied, and stops the migrations after it in that start. Before, one failed migration could abort database startup.
- Achievement rewards are retried when the grant write fails; the reached tier set is remembered only after the write succeeds.
- Achievement payouts and login streak rewards check whether the player is online on the player's own thread, not on the economy thread.
- Reward money that is NaN, infinite, negative or too large is paid as 0, with a one-time warning naming the setting.
- A login streak is rewarded once when the same player joins twice at the same time on one server.
- MySQL achievement grants no longer hide errors such as truncation or foreign-key failures as "already granted".
- Claim trust is not granted for a clan the sender has just left.
- The event timer reads the current event once per pass, so clearing the event on the command thread cannot throw a NullPointerException on the timer. The countdown title captures the event name before its region-thread lambda runs.
- A chest page that fails to save after every retry is held in memory and saved again on the next chest open, edit or close, instead of being dropped. The first such failure logs a severe message; the edit is still lost if the server restarts before a retry succeeds.
- A server-switch request made at the same moment another reply finishes is no longer lost. The request could be added to a queue that was already removed, so its callback never ran.
- A malformed Redis clan or player update, or a handler failure on one, is logged and skipped. Before, it ended the subscription and every server missed updates until the reconnect.
- A missing Vault economy provider counts as a failed bank call instead of a NullPointerException.
- A Vault deposit that throws after a clan withdrawal is rolled back to the clan, and a failed refund that throws is logged at severe level instead of escaping.
- The event table is published as an immutable snapshot. A reload swaps the whole table, so the timer thread never reads a map that is being rebuilt.

### Added (this round, documented)
- Clan compare (`/f compare`), clan achievements (`/f achievements`), daily login streak, `/c` command-alias routing,
  role editor, clan chat history, kill milestones, respawn at clan home and clan chat slow mode (`/f slowchat`) are
  now listed in the README feature, command, permission and configuration tables, and in `docs/HANDOFF.md`.
- `docs/LIVE-TEST-PLAN.md` P3.4 to P3.7: slow chat, chat history, respawn at clan home, and menus closing on disband
  and reload.
- Join requests to closed clans: `/f request <clan>` asks to join, `/f requests` lists pending asks, and moderators
  approve with `/f accept <player>` (an invite, so the player runs `/f join`) or drop with `/f deny <player>`. Requests
  are stored per clan without a new table, capped by `max-pending` in `requests.yml`, and toggled by `enabled`.
  Tab completion of player names is not offered (it would query the database on a tab press).

### Changed
- Menu close paths (`OpenMenus`, `MenuLifecycleListener`) take a `Host` seam for the server calls. The disband and
  reload close paths are unit tested with fakes.
- Slow chat prunes its send map at most once a minute instead of on every message.
- Kill milestones parse `kill-milestones.yml` once per configured value instead of on every kill.
- Title placeholder requests check a lock-free loaded set before taking the cache monitor.

### Tests
- `MenuLifecycleCloseTest`: each open menu of an online clan member closes exactly once; other players are untouched;
  reload closes every open plugin menu.
- `PerkServicePurchaseTest`: two concurrent buy attempts charge the clan once.
- Scoped micro-benchmarks for the features added since section 15 (`Section16MicroBenchTest`,
  `ChatAliasMicroBenchTest`, `ProtectionSettingsMicroBenchTest`); numbers in `docs/PERFORMANCE.md` section 16.

### Added
- `/f roles` with no arguments opens a leader-only role permission grid. Rows are the roles (the leader row is fixed),
  columns are the configured permissions. Leaders click a cell to allow or deny it; other members see the grid
  read-only. Configured in `role-editor.yml`, which has an `enabled` switch; when it is off, `/f roles` prints the text
  list as before.
- `RolePermissionRules`: the pure rules behind the editor (who may edit, leader row lock, disbanded clans, unknown
  roles and permissions, reset, value toggle, viewer rank per clan).
- `features.roles.locked` and `features.roles.disbanded` messages, in `en`, `es` and `messages.yml`.
- `menus.role-editor.*` menu messages, in `en`, `es` and `messages.yml`.

### Added
- `BankMoveFlow`: one deposit or withdraw from `/f deposit`, `/f withdraw` and the chat amount prompt, run through the
  async API with the reply sent back on the player's thread once.
- `BankClickPolicy`: the clan, withdraw-role and in-flight checks for a personal bank click, as one pure decision.
- `FactionsCommandHostileFuzzTest`: hostile tokens through every subcommand and tab completion for console, an
  unpermitted player and a permitted player.

### Fixed
- Deposits and withdrawals from `/f deposit`, `/f withdraw`, the chat prompt and the personal bank menu ran the Vault
  call on the region thread. They now use the async API and never block the region.
- The personal bank menu said "success" for every deposit or withdraw result, including refusals. It now sends the
  real outcome.
- A deposit that came back `CANCELLED` or `NO_VAULT` got no reply at all. It now gets the error or no-economy line.
- A pending bank amount prompt survived a quit, so a rejoin could accept a stale chat line as a deposit. Quit now
  drops it, and so does deleting or disbanding the clan, for every member.
- `ClanTitleCache` kept one generation entry for every forgotten clan for the life of the server. Entries are now
  removed as soon as no token for that clan is outstanding, so a stale grant or load still cannot write back, and the
  map no longer grows with disbanded clans.
- Uppercase or padded permission names in `roles.yml` were refused silently by `/f roles set`, because only the typed
  name was lower-cased. The configured list is now normalised once per load (trimmed, lower-cased, blanks, non-string
  entries and duplicates dropped), with one warning when anything changed. Set, check and the editor use the same names.
- Shift, double-click, number-key, middle and drop clicks in the role editor flipped permissions, because the menu ran
  the cell action for any click. The editor now acts only on plain left and right clicks (`Menu.plainClicksOnly()`,
  opt-in; other menus are unchanged). Every click type is still cancelled.

### Changed
- The post-kick side effects are an ordered list (`MemberLeaveSteps`) and the `/f claim fill` success path is
  `FactionsClaimCommand.settleFill`. Both are covered by behavioural tests instead of a source scan.
- The async API kick path (`FactionLifecycleService.kickPlayer`) runs through a lifecycle host seam. `FactionLifecycleKickTest`
  checks the order (server thread, member removal, member-left event with `kicked=true`, clan refresh), and that a
  member cannot kick. The source scan (`AchievementTriggerCallSitesTest`) is removed.
- `RoleEditorMenu`, `UpgradesMenu` and `MembersMenu` read the plugin through an injectable host, so their click wiring is
  tested with real Bukkit click events and proxy fakes. Server behaviour is unchanged apart from the fixes below.
- `Menu.removeItem(int)` empties a slot in the inventory and the click table.

### Fixed (menu seams, bank lockout, silent reflection failures)
- Quests, personal bank and its deposit/withdraw screens read the plugin through host seams and have click-table tests
  through the real `MenuListener`. A bank move that fails before it starts, or a balance read that fails, now shows the
  error line and frees the slot instead of locking the player out; a player with no clan is closed out of the bank and
  the quests menu instead of acting on a stale clan.
- Border particles, title packets, packet particles and the rank table log each distinct failure once (`FINE` for
  expected absences, `WARNING` for a refused spawn or an unknown rank name) instead of swallowing it.

### Fixed (menus and money, from the click-table audit)
- Upgrades menu: shift, double-click, number-key, middle and drop clicks started a purchase. Only plain left and right
  clicks buy now. A disbanded clan closes the menu.
- Members menu: a page arrow that no longer applied (next on the last page, previous on page one) stayed clickable. Stale
  arrows are removed. A disbanded clan closes the list on a page turn.
- Personal bank: a percentage or specific-amount withdraw did not check the `withdraw` role (`/f withdraw` does). It
  does now. Two quick clicks could both withdraw the same share of the balance; a per-player in-flight gate
  (`BankClickGate`) refuses the second, for deposits and withdraws.
- Perks, buffs, quests and clan chest page arrows acted on every click type. A perk or buff purchase now needs a plain
  click, and so does a page turn. A buff charge takes the same in-flight gate, so two quick clicks charge once.
- Perks menu: a buy click is refused unless the viewer is still the clan's owner-leader, so a demoted, moved or
  disbanded viewer cannot buy from an open menu. The menu reads the plugin through a host seam (`PerksMenuClickTest`).
- Buffs menu: a player with no clan is refused before any charge. Before, the buff was charged and then reported as
  "no clan" with nothing applied. The buff item reads the plugin through a host seam (`BuffsMenuClickTest`).

### Fixed (pending bank prompt on leave, kick and demotion)
- A pending deposit or withdraw amount prompt is now cancelled when the member leaves the clan, is kicked (both the
  lifecycle kick and the member-ops kick), or is demoted to a rank without the withdraw permission. A deposit prompt
  survives a demotion, because it needs no withdraw permission. Rules live in `BankPromptRules`.
- `RoleGate.allowedForRank` checks a permission for a rank of a clan, under the same roles switch as `RoleGate.allowed`.
- `EconomyHopCompositionTest` used `Thread.onSpinWait()` (Java 9), so the test tree did not compile at the Java 8
  source level; it now uses `Thread.yield()`.

### Fixed (bank amount prompt and typed amounts)
- One parser, `AmountParser`, reads every typed amount: `/f deposit`, `/f withdraw` and the chat prompt. It accepts a
  plain positive decimal and refuses `NaN`, `Infinity`, `5d`, hex, `1e9`, signs, locale commas and text longer than 15
  characters. Refused text is echoed back capped at 32 characters with colour codes removed. Behaviour change: `1e9`
  typed into `/f deposit` is now refused; type `1000000000`.
- The bank chat prompt stayed armed after a successful amount, so the next 30 seconds of chat were answered as bad
  amounts. It is now one-shot.
- A typed amount in clan or alliance chat mode went to clan chat. A pending bank prompt now takes the line first.
- The word `cancel` ends a bank prompt (`factions.bank.cancelled` in `en`, `es` and `messages.yml`). A refused amount
  keeps the prompt open until the 30 second window ends.
- The "time expired" notice could fire after a deposit or for a newer prompt. It fires only for the prompt it was set
  for.

### Tests
- `HostileArgumentFuzzTest`: hostile tokens through the argument accessors, `AmountParser` and the routing and
  completion helpers. The full `onCommand` and `tabComplete` fuzz needs a server and is not in this round.

### Docs
- `docs/VERIFICATION.md` section 0 lists the last four rounds, what each one changed, and what is still unverified.
- `docs/LIVE-TEST-PLAN.md`: a prioritised checklist for a human on Paper 1.8, 1.20 and 26.x and Folia (about 60
  minutes), linked from `README.md` and `docs/HANDOFF.md`. Nothing in it has been run on a live server yet.
