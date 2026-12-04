# Live test plan (about 60 minutes)

This is the checklist for a person to run on a real server. Nothing in the menu, claim, bank or lifecycle work listed
here has run in a live Minecraft server or on Folia. The automated tests cover the rules and the click tables with
fakes; they do not cover what a client shows or what a server logs.

Run the steps in order. Stop at the first P0 failure and report it before going on, because later steps depend on
the clan and the startup state.

Covered versions: Paper 1.8, Paper 1.20.x and Paper 26.x, and Folia (one of the 1.20 or 26.x builds). Where a step says
"all versions", run it on each. Record the server version on every result line.

## Setup (5 minutes, P0)

```
# on the test server only, never a production world; take a backup first
cp -r world world.backup-before-live-test
cp target/MineClans-*.jar plugins/
```

1. Start the server with a clean `plugins/MineClans` folder.
2. Make three accounts: `Alpha` (leader), `Beta` (member), `Gamma` (outsider or second clan).
3. As `Alpha`: `/f create LiveTest` then `/f claim`.
4. As `Alpha`: `/f invite Beta`, then `Beta` runs `/f join LiveTest` (or accepts the invite, whichever the server
   shows).
5. Give `Alpha` and `Beta` enough money in the economy plugin for the steps below (about 5000 each).

## P0: the server starts and nothing is broken (5 minutes)

### P0.1 Startup stage order

- Command: none. Read the console right after start.
- Expected: stage lines in this order: `config`, `services-core`, `database`, `hooks`, `services`, `tasks`,
  `listeners`, `commands`, `hooks-placeholders`, `feature-sync`, `hooks-economy`, `self-check`.
- Failure looks like: a stage line missing, or the plugin disables itself at a stage.
- Inspect: the console. Source: `VERIFICATION.md` item 10.

### P0.2 No errors on start or reload

- Command: `/f reload`
- Expected: a reply that names any restart-only key. No stack traces.
- Failure looks like: `Exception` or `SEVERE` lines in the console.
- Inspect: `logs/latest.log` for `SEVERE`, `Exception`, `Unknown sound`.

## P1: the menus and the money paths (about 25 minutes)

### P1.0 Tasks counter: quests and events add to the total
- Command: complete one clan quest, then run `/papi parse me %factions_tasks_completed%` (or read the placeholder).
- Expected: the total rises by 1 per quest. A clan that wins a finished event gains 2 and one that only takes part gains 1.
- Failure looks like: the total stays at 0, or it rises twice for one quest.
- Inspect: `tasks.yml` weights, the `clan_task_log` table, and the console for `SEVERE` lines from the task writer.

These are the features that changed the most. Each one is a click table, so test each click type, not only a left click.

### P1.1 Upgrades menu: plain clicks only, one charge

- Command: `/f upgrades` as `Alpha` (leader).
- Expected: four icons (member cap, power cap, chest pages, home slots), each with level, next effect and a
  "click" line.
- Step A: left-click one affordable icon. Expected: the level goes up by one, the charge is taken once, the menu
  refreshes.
- Step B: quickly double-click an icon. Expected: at most one level gained. Check the balance: one charge only.
- Step C: shift-click, middle-click and Q (drop) on an icon. Expected: nothing is bought, no charge, the menu stays.
- Step D: right-click an icon. Expected: it counts as a plain click and buys (this is intended).
- Step E: on a maxed track, click. Expected: the "max level" message and a fail sound, no charge.
- Step F: as `Beta` (a member without the leader rank), open `/f upgrades` and click. Expected: the leader-only
  message and the menu closes.
- Step G: `Alpha` runs `/f disband` with the upgrades menu open on a second screen. Expected: that menu closes.
- Failure looks like: a shift-click charges; two charges from a double click; `Beta` can buy.
- Inspect: the clan bank and the wallet balance before and after; `config`: `upgrades.yml`, `menus.yml`.

### P1.2 Members menu: arrows follow the page

- Command: `/f members` as `Alpha`, with at least 29 members to get two pages. Fill the clan with fake accounts
  or use the test clan on a seeded database. If you cannot reach 29 members, skip to step D and note it.
- Step A: on page 1 the previous arrow is absent. Click the next arrow. Expected: page 2 opens, the next arrow is
  absent on page 2.
- Step B: on page 2, click the (now absent) next-arrow slot. Expected: nothing happens, no redraw flicker.
- Step C: click the previous arrow. Expected: back on page 1, one redraw.
- Step D: shift-click or double-click an arrow. Expected: the page does not turn.
- Step E: `Alpha` disbands with the members menu open on page 2. Then click next. Expected: the list closes.
- Failure looks like: an arrow that turns the page to nothing; a stale arrow still works after the last page.
- Inspect: `config`: `menus.yml`, members section; the title and entry text keys if they show raw.

### P1.3 Personal bank: role check, one move per click

- Command: `/f bank` as `Beta` (member). Set `Beta`'s role to a role without `withdraw` in `roles.yml`
  (or in `/f roles`), then `/f reload`.
- Step A: open the bank, choose Withdraw, pick 25 percent. Expected: the message `factions.withdraw.no_permission`
  text, no money moves.
- Step B: specific amount withdraw as `Beta` (same role). Expected: the same refusal, the chat prompt does not start.
- Step C: give `Beta` the withdraw role back (`/f roles`, toggle, or edit `roles.yml`, then `/f reload`).
  Click Deposit, 25 percent, twice quickly. Expected: the balance moves once; the second click does nothing.
- Step D: Withdraw 25 percent twice quickly. Expected: the clan balance drops once by 25 percent.
- Step E: `Alpha` (leader) withdraws 100 percent. Expected: the message, the balance goes to zero.
- Failure looks like: a withdraw without the role; two moves from two quick clicks.
- Inspect: `factions.withdraw.no_permission` and `factions.withdraw.success_menu` text in the message file; the
  clan balance in `/f info` before and after; `banklog.yml` for the deposit and withdraw rows.

### P1.4 Clan chest: page arrows, pagination and rank

- Command: `/f chest` as `Alpha`. Fill the chest so it has more than one page (`chest` config sets page count).
- Step A: left-click next, then previous. Expected: each page shows its own items, nothing duplicated, nothing lost.
- Step B: shift-click or middle-click a page arrow. Expected: the page does not turn.
- Step C: reopen the chest. Expected: the same page content as when closed.
- Step D: rapid-click next several times. Expected: no duplicated items, no console error.
- Step E: `Beta` (member) moves an item in and out. Expected: allowed for a member rank; a lower rank is refused.
- Failure looks like: a page turns on a shift click; an item is duplicated during rapid clicks.
- Inspect: console for `Exception` during chest clicks; `config`: `chest` section.

### P1.5 Perks, buffs and quests: purchase and arrows on plain clicks

- Commands: `/f perks` (confirm the command with `/f help` if it differs), `/f buffs`, `/f quests`.
- Perks, step A: as `Alpha`, shift-click an unowned perk. Expected: nothing bought, no charge.
- Perks, step B: left-click it. Expected: charged once, the remaining minutes show in the lore.
- Buffs, step A: shift-click a buff, then middle-click. Expected: no charge, no effect.
- Buffs, step B: left-click a buff, then click it again at once. Expected: charged once; the effect starts once.
- Quests, step A: left-click the next arrow, then shift-click it. Expected: one page turn on the plain click only.
- Failure looks like: a charge from a shift or middle click; a buff charged twice from two quick clicks.
- Inspect: the wallet or clan balance; `perks.yml`, `buffs.yml`, `quests.yml`; the message keys shown (a raw key
  such as `factions.buffs.activated` means a missing text).

### P1.6 Kick through the async API path

- Command: `/f kick Beta` as `Alpha`. Then, as a second run, call the kick from the API if your test plugin has
  one (optional).
- Expected: `Beta` is removed and told. The clan member count drops by one. The member-leave event fires: a clan
  achievement or a quit-leave listener of yours, if you use one, shows the kicked flag `true`. The clan list
  (`/f members`) no longer shows `Beta` on the next open.
- Step B: as `Beta` (a member, not a leader), run `/f kick Gamma`. Expected: refused.
- Failure looks like: `Beta` still listed; a member-count mismatch; an exception in the console from the kick path.
- Inspect: console for `Exception` around the kick; `/f info` before and after.

### P1.7 Clan achievements and login streak (new features)

- Achievements: `achievements.yml` tier with `at`, `title`, `reward`. Set a tier at a low kill or level number, then
  reach it. Expected: the title and the reward once; a second check does not pay again (restart and check again).
- Login streak: `login-streak.yml` with `enabled: true`, `timezone`, `cap` and a money reward. Log in on day 1, then
  log in again the same day. Expected: the second login changes nothing. Log in the next local day. Expected: the
  streak goes up and the reward is paid once.
- Failure looks like: a reward paid twice on one day; a tier paid on every check.
- Inspect: `achievements.yml`, `login-streak.yml`; database table `clan_achievements`, `player_login_streak`.

### P1.8 Radar glow, trail and Bloodbath polish (new in this round, all unverified on a server)

- Radar glow: set `glow.enabled: true` in `radar.yml` with PacketEvents installed, reload. Two clients, one clan on
  each side, within `radius`. Expected: the viewer sees the member glow green and the enemy red; the other client sees
  no glow on the viewer. Leave range: the glow ends within about 3 seconds. A 1.8 client: no glow, compass only.
  Failure looks like: a glow on the wrong client, a glow stuck after leaving range, a log line "Radar glow disabled".
- Radar trail: `trail.enabled: true`, `trail.particle: CRIT`. Expected: particles at each target for the viewer only.
- Bloodbath kill feed: run a Bloodbath with two clans. Expected: members of both clans get one kill-feed line per kill,
  no more than one line every 3 seconds. End: the chat lists "Bloodbath top clans" with up to three lines, most kills first.
- Scheduled start: add `schedule: every-minutes: 1` to a preset (test value). Expected: after the first minute the next
  gap between events starts that preset. The random pool still runs in between.
- Events off: `events.yml` `enabled: false`. Expected: `/f help` and `/f <tab>` do not list `events`; `/f events`
  says the events feature is disabled. `/radar <tab>` offers nothing.
- Inspect: `radar.yml` (`glow`, `trail`), `events.yml` (`schedule`), `messages.yml` (`event.bloodbath.kill-feed`,
  `event.bloodbath.summary`).

## P2: claims, protection and trust (about 20 minutes)

### P2.1 Claim trust (item 20 of `VERIFICATION.md`)

- Commands: `/f trust Gamma`, `/f trusted`, `/f untrust Gamma`.
- Expected: the trust message; `/f trusted` lists `Gamma`; `Gamma` breaks and places inside the claim; right-click
  on a chest is denied (container access off).
- Trust an enemy clan member: refused with the enemy message.
- Failure looks like: an enemy trusted; a trusted player denied building.
- Inspect: `trust.yml`.

### P2.2 Claim fill (item 21)

- Command: `/f claim fill` standing in a walled 3x3 pocket.
- Expected: nine chunks claimed, the count message. On open ground: refused. Inside a claim: refused.
- Set `fill-max-chunks: 4`, `/f reload`, repeat the pocket: refused as too large.
- Inspect: `claims.yml`.

### P2.3 Projectile and lectern (item 22)

- Outsider fires an arrow at a button inside a claim. Expected: no press. Member: press.
- Outsider takes a book from a lectern. Expected: denied; the book stays.
- Set `projectile-interact: false`, `/f reload`. Expected: the outsider's arrow now presses the button.
- Note the server version: the projectile check depends on the version.
- Inspect: `protection.yml`.

### P2.4 Ender chest and ally/truce (items 16 and 17)

- Ally right-clicks a chest in your claim: opens with `ally.container-access: true`. Breaks a block: denied.
- Truce member places a block: denied with `truce.build: false`.
- Enemy opens your ender chest with `ender-chest-in-foreign-claims: true`: opens. Breaks it: denied.
- Set the ender switch `false`, `/f reload`: the ender chest stays shut for the enemy.
- Inspect: `protection.yml`; the denial message and whether the chest flashes open on the client.

### P2.5 Claim alerts (item 19) and `/f stuck` (item 14)

- Alerts: outsider breaks a block in a claim. Expected: one line to the online member with the coordinates; a
  second break within 60 seconds gives no second line.
- Stuck: wedge `Gamma` in blocks and run `/f stuck`. Expected: moved to safe ground; a second run shows the
  cooldown with about 300 seconds left.
- Inspect: `claim-alerts.yml`, `stuck.yml`.

### P2.6 Creation fee and refund (item 15)

- Set `creation-fee.yml` `enabled: true`, `cost: 1000.0`, `refund-on-disband: true`, restart.
- Create a clan with a balance of 1500. Expected: balance 500, fee message.
- Disband it. Expected: refund message, balance back at 1500 once. Disband again (repeat the command): no second refund.
- Inspect: `creation-fee.yml`; the Vault balance before and after.

### P2.7 Dynmap and BlueMap (items 12 and 13), if installed

- Dynmap: claim a chunk, open the web map. Expected: the claim area and the clan marker.
- BlueMap: `bluemap.yml` `enabled: true`. Expected: one square per claim, two clans in two colours. Log line to
  watch: `BlueMap marker update failed`. Any such line is a bug, report the BlueMap version and the stack trace.
- Inspect: `dynmap.yml`, `bluemap.yml`.

## P3: the rest, when time allows (about 10 minutes)

### P3.1 Role permission grid (`/f roles`)

- As `Alpha`: `/f roles` opens the grid. Click a cell to toggle a permission. Expected: the value flips, the
  leader row is locked. As `Beta`: read-only grid, clicks change nothing.
- Failure looks like: `Beta` can toggle; the leader row can be changed.
- Inspect: `role-editor.yml`, `roles.yml`.

### P3.2 `/c` alias and kill milestones

- `/c help` lists the help, and `/c create Alpha` runs the create command (smart mode, the default in
  `command-alias.mode`). Expected: the help text and the create flow, not a chat line.
- `/c leave now` must go to clan chat as "leave now" (a no-argument command with words after it), not run `leave`.
- `/c chat create` says "create" in clan chat. Set `command-alias.mode: allow-list` in `chat.yml`, run `/f reload`,
  and check that `/c create Alpha` is now chat while `/c who` still runs.
- If the kill milestone feature is enabled in its feature file, a milestone announces once, not on every kill
  after it. Set `milestones: [2]` in `kill-milestones.yml`, run `/f reload`, and get two kills: the line appears on the
  second kill only.
- Inspect: `plugin.yml` aliases; `kill-milestones.yml`, `chat.yml`.

### P3.3 Labels, branding and claims toggle

- Set `disable-labels: [f, c, clan, guilds, guild, factions]` in `commands.yml` and restart. `/f help` must say
  "Unknown command" for each removed label, `/clans help` must work, and the usage lines must start with `/clans`.
  Check the tab list of a client that reconnects.
- Set `branding.yml` `name: Clans` and restart. Messages, help and menu text that used `%brand%` must say "Clans".
- Set `claims.yml` `enabled: false` and restart. `/clans claim` must say the feature is disabled, `/clans help` must
  not list claim commands, and `/c claim` must be clan chat.
- Inspect: `commands.yml`, `branding.yml`, `claims.yml`; the console line "commands.yml: unregistered [...]".

### P3.4 Clan chat slow mode (`/f slowchat`)

- As a leader: `/f slowchat 10`, then send two clan messages within 10 seconds. Expected: the first goes out, the second
  is held and the player sees a wait line with whole seconds. After 10 seconds it goes out.
- As a moderator: the same messages are never held. `/f slowchat off` clears it.
- Failure looks like: a held message reaches clan chat, or a moderator is slowed.
- Inspect: `slow-chat.yml`. Slow mode is memory only: a restart clears it.

### P3.5 Clan chat history (`chat-history.yml`, off by default)

- Set `enabled: true`, `/f reload`, send three clan lines, then rejoin the server as a member. Expected: the lines are
  shown on join, in the player's language. Nothing is written to disk.
- Failure looks like: lines shown after a restart (should be cleared), or no lines at all after `/f reload`.

### P3.6 Respawn at clan home (`respawn-home.yml`, off by default)

- Set `enabled: true`, `/f reload`. Set a clan home with `/f sethome`, die elsewhere. Expected: respawn at the clan
  home. With a bed set, the bed wins.
- Failure looks like: respawn at world spawn with the switch on and a home set in the same world.

### P3.7 Menus close on disband and on reload

- As a leader, open `/f perks` or `/f buff`. Have another member disband the clan from a second window (or disband
  as the leader). Expected: the open menu closes for every online member of the clan. A player outside the clan keeps
  an open menu.
- Run `/f reload`. Expected: every open plugin menu closes; the players reopen it on the new state.

### P3.3 Clan compare (`/f compare`)

- Command: `/f compare LiveTest <other clan>`. Expected: both clans' power, members and balance. No error.
- Inspect: console for `Exception`.

### P3.9 Ban list (`/f bans`) and unban completion

- As a moderator with 11 bans (`/f ban` eleven test names), run `/f bans`: expect the header `(11) - page 1/2` and ten
  names sorted A-Z ignoring case. `/f bans 2` shows the eleventh. `/f bans 9` clamps to page 2.
- Type `/f unban ` and press Tab: expect the banned names, not online players. A player who is not a moderator gets the
  no-permission line from `/f bans`.
- Failure looks like: a Tab press that stalls, names from other clans, an unsorted or unclamped page.
- Inspect: the `features` rows for feature `extras`, key `bans`.

### P3.8 Join requests: alerts, answers, deny cooldown, tab completion (`requests.yml`)

- As `Gamma` (not in a clan) run `/f request <closed clan>`. As a moderator of that clan (online, role has `invite`),
  expect one alert line `asked to join your clan`. A second request from another player within 60 seconds gives no
  second alert.
- As the moderator run `/f deny Gamma`. Expected: `Gamma` (online) sees the denial at once. `Gamma` runs
  `/f request <clan>` again: expect `denied your last request`, not a new request.
- As the moderator run `/f accept <other player>`, then type `/f accept ` and press Tab. Expected: the pending
  requester names come up without a delay. The accepted player sees the accept line and runs `/f join`.
- Set `expire-hours: 0.001` (about 3.6 seconds), `/f reload`, make a request, wait, then run `/f requests`. Expected:
  the request is gone and the list says there are no pending requests.
- Failure looks like: a second alert within the cooldown, a denied player able to ask again at once, a Tab press that
  lags while the database is busy, an expired request still listed.
- Inspect: `requests.yml`, the database `features` rows for feature `requests` and `request-denied`.

### P3.10 Clan rename (`/f rename`, `rename.yml`)

- As a clan leader run `/f rename Gamma2`. Expected: the success line, the new name in `/f who`, and an online member
  sees `The clan was renamed from ... to ...` on their screen. Run `/f rename` again at once: expect the cooldown line.
- With `cost: 500.0` and a Vault economy, a leader with too little money gets the insufficient-funds line and keeps
  the money. With no economy plugin, the no-economy line appears and nothing is taken.
- Two clans race for one name (case changed, e.g. `ABC` and `abc`): the second gets the already-exists line and its
  name stays unchanged after `/f reload` and a restart.
- Failure looks like: a name that reverts after a restart, a charge with no rename, a cooldown that ignores
  `cooldown-seconds`, a rename that does not refresh the dynmap label or the placeholder.
- Inspect: the faction row `name` in the database, the `audit` row with action `rename`, `rename.yml`.
- After a rename, with a claim that has the Dynmap or BlueMap marker on: the marker description shows the new name
  (`/f map` and the web map). A member standing in the claim with a hologram showing sees the new name at once.
  `/f top` and the leaderboard pages show the new name, not a cached old one, right after the rename.

### P3.11 Clan MOTD (`/f motd`, `motd.yml`)

- As a moderator run `/f motd Welcome &aFriends`. Expected: the saved line with the colour. `/f motd` shows it back.
- Try `/f motd &kHidden {"text":"x"}`: the stored text has no obfuscation and no braces. Try a 200-character text:
  expect the too-long line with the `max-length` value.
- A member below `who-may-set` (default MODERATOR) gets the no-permission line when setting the MOTD.
- Leave and rejoin inside `throttle-seconds`: the MOTD does not repeat. Join after the window: it shows once,
  `join-delay-ticks` after the join.
- `show-on-join: false`: `/f motd` still works and nothing shows on join.
- `/f motd clear` removes it.
- Failure looks like: the MOTD repeats on every rejoin, the message appears before the player is on the server,
  a click or hover tag survives in the text, or a 1.8 server shows a broken hex code.

## Folia (about 10 minutes; needs a Folia server)

1. Start on Folia. Expected: no scheduler errors in the console.
2. Walk across a region boundary inside a claim. Expected: no `Accessing ... off thread` message.
3. Run `/f home` from two regions at once. Expected: both teleport without error.
4. Buy a paid buff from a region other than the global thread. Expected: charged once, the click does not stall the
   region (watch the tick time).
5. Personal bank, deposit and withdraw 25 percent. Expected: the message appears on the player's region, no error.
6. Finish an event with a positive `deposit`. Expected: the winners are paid once; no `MineClans could not pay the
   event reward` warning.
7. Shut the server down with a faction chest open in another region. Expected: no thread error; the chest saved.
8. Disband with members in several regions. Expected: each member's open clan menu closes on its own region.

Known gap: the upgrade purchase in `UpgradesService` still runs its wallet and bank calls during the click (see
`docs/PERFORMANCE.md` section 11). Watch the tick time when buying an upgrade with a wallet on a busy region.

## Power switch and task polish (about 10 minutes)

- Power on (default): `/f power` shows power, the claim cap is `min(40, power)`, and a clan with negative power can be
  raided. Expected: unchanged from before this release.
- Set `power.enabled: false` in `power.yml`, restart, then: `/f power` says power is turned off; `/papi parse me
  %factions_power%` and `%factions_max_power%` print `0`; claiming past 40 chunks is refused only at 40 (the hard cap).
  Kill a player and confirm their power does not drop (no death loss). Wait two minutes: no recovery message or change.
- Set `power.enabled: true` again and restart: power behaves as before.
- `/f tasks`: header, five totals lines, a `Rank:` line (or `not ranked yet` for a clan with no tasks), and a
  `Next upgrade:` line with a `[####------]` bar when an upgrade's `tasks:` requirement is above the clan's count.
- Open `/f upgrades`: the tier with a `tasks:` requirement shows `Tasks: <current>/<required>` in green or red.
- `%mineclans_tasks%` and `%factions_tasks_completed%` print the same number.
- `tasks.yml`: set `daily-cap: 2`, complete three clan quests on one UTC day. The third is not counted (the
  `clan_task_log` table has two new rows that day). Set the cap back to `0` and reload.
- `events.min-score: 5`: in an event where a clan scored fewer than five points, the clan gets no `TASKS` credit.

## Recording results

One line per step in your notes:

`<step id> <date> <server version> <PASS|FAIL|PARTIAL> <screenshot path or console line>`

A PASS needs the observed result from the step, not only the absence of errors. Attach a screenshot for every menu
step. A FAIL goes back with the step id, the server version, the screenshot and the console excerpt.

### P3.12 Radar (`/f radar`, `radar.yml`)

- Two players in the same clan, one in an allied clan and one enemy within `radius`. Run `/f radar`. Expected: the
  action bar shows a compass line with green member, blue ally and red enemy entries and distances in blocks, and the
  arrows turn when you turn. Run `/f radar` again: the line stops.
- Set `include-enemies: false`: the enemy disappears. Walk out of `radius`: the target disappears.
- Failure looks like: the line stays after the toggle is off, a player on another world shows, or the log has no
  renderer line once at enable.
- Known gap: no PacketEvents glow renderer in this build; PacketEvents present only changes the log text.

### P3.13 Bloodbath (`events.yml`, example commented out)

- Uncomment the `bloodbath:` example, `/f reload`, then `/f events start` with two clans. Two clans kill each other
  with the kills counting only between different clans. Expected: the clan with more kills wins at the end.
- Zero kills: the end title shows the default winner text. Ties: the clan that reached the top count first wins.
- Repeat the same victim inside `repeat-cooldown-seconds`: it does not count again.
- Failure looks like: a clan-mate kill counts, or the rewards go to a clan with fewer kills.
- During a running Bloodbath, nearby players appear on everyone's action bar in red, even without `/f radar`
  (`reveal-radius` and `reveal-mode` set the range). The timer uses `radar.yml` `update-interval-ticks`, not the
  event's `update-ticks`, which is read but not used yet.

### P3.14 Base reveal (not built)

- Rules only (`BaseRevealRules`). No event preset, no action bar, no hologram, no `/f events bases` list yet.
