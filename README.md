# MineClans

MineClans is a Bukkit clans plugin for Minecraft 1.8–26.x, with Folia support.
Clans claim land, rank their members, chat privately, and compete for score. The
main command is `/mineclans`, with the aliases `f`, `c`, `clans`, `clan`, `guilds`,
`guild` and `factions` kept for compatibility.

Deeper guides live in `docs/`:

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): package map, threading, config system, feature commands, database and events.
- [`docs/OPERATIONS.md`](docs/OPERATIONS.md): upgrades, config merging, backups, MySQL and SQLite, Redis, troubleshooting.
- [`docs/PERFORMANCE.md`](docs/PERFORMANCE.md) and [`TESTING.md`](TESTING.md): performance notes and how to run the tests.
- [`docs/CHANGELOG.md`](docs/CHANGELOG.md): changes by theme, with upgrade notes for config, database, permissions and startup.
- [`docs/VERIFICATION.md`](docs/VERIFICATION.md): what automated tests cover, what has never run on a live server, and manual test checklists.
- [`docs/LIVE-TEST-PLAN.md`](docs/LIVE-TEST-PLAN.md): the prioritised, copy-pasteable checklist for a human to run on Paper 1.8, 1.20 and 26.x and Folia (about 60 minutes).

## Features

| Feature | What it does |
| --- | --- |
| Split configuration | One YAML file per feature instead of one large `config.yml`. Every toggleable feature file starts with a top-level `enabled:` switch. |
| Clan upgrades | `/f upgrades` opens a menu where leaders buy permanent `member_cap`, `power_cap`, `chest_pages` and `home_slots` upgrades with money, members, kills and items. |
| Paginated clan chest | `/f chest` shares one chest across the clan; `chest_pages` upgrades add pages, each page holds 27 slots. |
| Clan homes | `/f home` opens a dashboard of named homes inside the clan's own claims. `home_slots` upgrades add slots. `homes.yml` `teleport-cooldown` (seconds, default 30) limits how often a player can teleport home after arriving. |
| Named warps | Named warps per clan inside owned claims, with the normal home warmup (`/f warp`). |
| Quests | `/f quests` lists daily and weekly clan quests with shared rewards. |
| Perks | `/f perks [buy <perk>]` sells temporary potion perks paid from the clan bank. |
| Buffs | `/f buff` opens the clan buff shop. Buff effects, prices and slots are defined in `buffs.yml`. |
| Levels | Clans earn experience and levels (`/f level`) that feed the upgrade system. |
| Relations | Ally, truce, enemy and neutral relations with requests, limits and colors (`/f relations`). |
| War scoreboard | Kills a clan scores on a clan it has declared an enemy show up in `/f war`, with who is leading. The tally resets when the enemy relation ends. Toggle with `war.yml`. |
| War results | `/f war end` (mutual, both sides must agree) ends a war as a draw or with the side that has more kills. A war also ends automatically at `win-kills` kills (0 disables) or after `duration-hours` (0 disables). The winner takes money from the loser bank (`reward-mode: percent` or `fixed`) through the bank log. Finished wars are kept in the war history table and listed by `/f war history [page]`. A `WarEndedEvent` fires for other plugins. Configured in `war.yml`. |
| Bank history | `/f banklog [page]` lists every deposit and withdrawal with the player, amount and time. |
| Join requests | A closed clan takes requests: `/f request <clan>` asks to join, moderators list them with `/f requests`, approve with `/f accept <player>` (the player then runs `/f join`) or drop with `/f deny <player>`. Open clans are joined directly. Reviewers get a throttled alert, requesters hear the answer when online, requests expire after `expire-hours`, and a denial blocks a new request for `deny-cooldown-hours`. Toggle and tune these in `requests.yml`. |
| Bank interest | Optional periodic interest on every clan bank balance (`bank-interest.yml`, off by default), paid from the database executor with an optional cap. Each clan's payout is one `interest` row in the bank log per run. |
| Bank log retention | `banklog.yml` `keep-days` is applied at start and then every six hours, on the database executor, so older entries are removed even on a long-running server. |
| Rejoin cooldown pruning | Expired rejoin cooldown rows are deleted when read and by a background prune every ten minutes, so the table does not grow with old players. |
| Clan tag | A short 2-5 character tag (`/f tag <tag>`, leader only) shown in chat and `%factions_tag%`, separate from the clan name. Tags are unique (case-insensitive), letters and digits only, checked against the clan-name blacklist, and may use colour codes with `mineclans.color`. Clearing it (`/f tag clear`) shows the name again. Toggle and set length limits in `tag.yml`. |
| Member playtime | Online time per clan member, counted in memory and written to the database every few minutes and on quit (`playtime.yml`). `/f playtime [player]` shows a member of your clan, and `%factions_playtime%` shows your own total. Toggle and flush interval in `playtime.yml`. |
| Clan summary | `/f stats [clan]` shows members, kills and deaths, level, bank, claims and power (`stats.yml`, with `show-bank` to hide the balance). |
| Last seen | `/f seen [clan]` shows each member's last login from Bukkit offline-player data (`seen.yml`). |
| Clan compare | `/f compare <clan> <clan>` puts two clan summaries side by side. The leading side of each row is green, a tie is yellow. Read-only; `show-bank` in `compare.yml` hides the bank row. |
| Clan achievements | `/f achievements [clan]` lists the tiers a clan has reached on kills, level, claimed chunks, members and TASKS, and the next tier. Tiers are thresholds in `achievements.yml`. Optional money, console-command rewards and titles are granted once per clan and recorded in `clan_achievements`; they stay off until `rewards.enabled: true`. |
| Login streak | Daily login streak per player. A new local day (the `timezone` in `login-streak.yml`) extends the streak; a missed day starts it at 1. Optional money and console-command rewards per day, off until `enabled: true`. Checked only when the player joins. |
| Claim trust | `/f trust <player>` lets a clanless, neutral or allied player build, break and interact in your clan's claims. Moderators and above manage the list (`trust.yml`). Enemies cannot be trusted. |
| Claim fill | `/f claim fill` claims the unclaimed region enclosed around you in one go, refused if it is open ground or exceeds `fill-max-chunks` (`claims.yml`). |
| Claim info | `/f claiminfo` names the clan that owns the chunk you stand in and its relation to you (`claiminfo.yml`). |
| Chat spy | Staff with `mineclans.chatspy` get a read-only copy of clan and alliance chat from clans they are not in (`chatspy.yml`). |
| Clan welcome | `/f welcome <title> \| <subtitle>` (leader) sets the title a player sees when they join the clan, in place of the generic join title. `/f welcome clear` removes it. Stored per clan, read from memory on join. |
| Clan chat history | Optional (`chat-history.yml`, off by default). The newest clan chat lines are kept in memory for each clan, and a member who joins the server is shown them again, in their own language. Nothing is written to disk; a restart or a disband clears them. |
| Claim alerts | Online clan members get a chat line when an outsider is stopped from changing blocks in their claim (raid) or an enemy or clanless player walks into it (intrusion). Each kind is rate-limited per clan (`claim-alerts.yml`, 60 seconds by default). Nothing is stored; alerts only reach members who are online. |
| Kill milestones | Online clan members are told when the clan's kill count passes each milestone in `kill-milestones.yml` (10, 25, 50 and 100 by default). Each one is announced once, on the kill that reaches it, so a restart never repeats it. |
| Clan chat slow mode | `/f slowchat <seconds\|off>` (moderator or above) makes each member wait between clan and alliance messages, from 1 to 3600 seconds. Moderators are never slowed. The setting is held in memory, so a restart clears it (`slow-chat.yml`). |
| Respawn at clan home | Optional (`respawn-home.yml`, off by default). A member who dies respawns at the clan home set with `/f sethome`. A player's own bed or respawn anchor still wins, and a home on another server or in an unloaded world is ignored. |
| Clan creation fee | Optional fee taken from the Vault economy when a clan is created (`creation-fee.yml`, off by default). It is returned if creation fails, and to the leader on disband when `refund-on-disband` is true. |
| Roles | Per-role clan permissions that leaders can override with `/f roles`. The leader grid is set up in `role-editor.yml`, and the roles themselves in `roles.yml`. |
| Command shortcut `/c` | `/c` is clan chat. In the default `command-alias.mode: smart`, a first word that names any subcommand, alias or feature runs it (`/c create Alpha`, `/c invite Steve`); any other word is chat. Say a subcommand word in chat with `/c chat <word>`. Switch it off with `command-alias.enabled: false`. |
| Events | Recurring clan competitions; the winning clan earns rewards. The Bloodbath preset (`events.yml`) makes the clan with the most kills win, with nearby players revealed on the action bar. |
| Radar | `/f radar` shows nearby clan members, allies and enemies on the action bar (`radar.yml`). |
| Audit log | `/f audit [page]` records joins, leaves, kicks, rank changes, claims, home and relation changes, large bank withdrawals, upgrades, renames, mutes and disbands. Each kind can be switched off in `audit.yml`. |
| Chat mutes | Moderators silence a member in clan chat with `/f mute` and `/f unmute` (`mute.yml`). |
| Rejoin cooldown | A player who left or was kicked waits before rejoining the same clan (`rejoin-cooldown.yml`, 60 minutes by default). |
| Inactive members | Optional daily removal of members offline for too long (`inactive.yml`, off by default). The clan leader is never removed. |
| Claim borders | `/f borders` toggles client-side claim borders drawn for each player. |
| Auto-claim | `/f autoclaim` and `/f autounclaim` claim or unclaim chunks as players walk. |
| Claim holograms | A short hologram shows clan name, members, power and claims when a player enters a claim, if `show-on-claim-enter` is enabled. DecentHolograms, FancyHolograms and PacketEvents backends are supported. |
| Glow | Member glow through PacketEvents; without it no glow is shown at all. |
| Sounds | Configurable Bukkit sound cues for informational messages and claim entry. |
| Languages | Bundled English and Spanish catalogs with `/f lang <code>`, optional player-locale detection and a configurable default. |
| Colors | Message catalogs and clan display names accept `&`-style color codes. |
| Claim flags | Per-clan PvP, explosion and mob-spawn overrides managed with `/f claimflags`. |
| Map | `/f map` shows an ASCII claim map around the player. |
| Score leaderboard | `/f top [power\|kills\|balance\|score\|tasks] [page]` ranks clans by the weighted score and shows kills. `tasks` ranks by the TASKS counter and shows events won. Each sort's pages are cached for 30 seconds, so a request never scans the database. |
| Clan tasks | `/f tasks` (permission `mineclans.tasks`) shows the clan's TASKS counter with its quest, event and event-win totals, its rank among clans, and a progress bar toward the nearest upgrade that waits on tasks. Hidden while `enabled: false` in `tasks.yml`. |
| Public descriptions | `/f description` stores up to 120 plain-text characters that any player can look up. |
| Extras | Clan MOTD, clan bans, `/f near` and `/f delhome`. |
| Expiring invitations | New invitations carry a deadline, so stale invites stop granting access. |
| Webhook | Optional Discord-compatible webhook that receives clan activity. Off by default. |
| Cross-server support | Optional Redis updates and homes that remember the server they were set on. |
| Claim protection | Chunk claims, WorldGuard overlap checks, enter/leave messages and PvP protection. |

## Commands

All subcommands work with `/mineclans` or any alias. A subcommand whose feature
is switched off in its `enabled:` file answers with the "feature disabled" message.

| Area | Commands |
| --- | --- |
| Membership and roles | `/f create <name>`, `disband`, `open`, `invite`, `uninvite`, `invites`, `join <clan>` (alias `accept`), `leave`, `kick <player> [reason]` (the kicked player sees the reason when online), `promote`, `demote`, `transfer`, `members [clan]` |
| Identity and relations | `/f who [player\|clan]` (alias `show`, `info`), `list [page]`, `rename`, `displayname`, `discord [invite]`, `announcement [message]`, `ally`, `enemy`, `neutral`, `truce`, `focus <clan>` |
| Territory | `/f claim`, `unclaim [all]`, `claims [page]`, `map`, `tpclaim <number>` (alias `claimtp`), `autoclaim`, `autounclaim`, `borders`, `mapmode` (alias `claimparticles`), `power [player]`, `fly`, `god` |
| Coordination | `/f chat [f\|a\|t\|public]` (alias `c`), `tl`/`telllocation`, `ff`/`friendlyfire`, `sethome`, `rally`, `nearby`/`near [radius]`, `motd [text]`, `ban <player>`, `unban <player>`, `bans [page]` (moderators), `delhome` |
| Oversight | `/f audit [page]` lists the newest joins, leaves, kicks, rank changes, claims, unclaims, home changes, relation changes, large bank withdrawals, upgrade purchases, renames, blocked disband attempts and mutes. Each entry is written only after its action succeeds, so refused or rolled-back actions never appear (moderators and above; each kind can be switched off under `events:` in `audit.yml`). `/f audit disbanded [page]` lists completed disbands with the clan name; those entries survive the clan's deletion (admins with `mineclans.admin.audit`). A player who left or was kicked waits 60 minutes before rejoining the same clan (see `rejoin-cooldown.yml`); an admin can clear that wait with `/f cooldown clear <player>`. A kick also lifts any clan mute the player had. `/f mute <player> <minutes>`, `/f unmute <player>` |
| Comparison and progress | `/f compare <clan> <clan>` (permission `mineclans.compare`, settings in `compare.yml`; adds a TASKS row while `tasks.yml` is enabled), `/f achievements [clan]` (permission `mineclans.achievements`, tiers in `achievements.yml`), `/f tasks` (permission `mineclans.tasks`) |
| Economy and progression | `/f bank`, `deposit <amount>` (alias `d`), `withdraw <amount>` (alias `w`), `chest`, `upgrades`, `level`, `quests`, `perks [buy <perk>]`, `buff`, `events [start\|end]` (alias `event`), `banklog [page]` |
| Join requests | `request <clan>`, `requests`, `accept <player>`, `deny <player>` |
| Homes and warps | `/f home [menu\|go <name>\|set [name]\|delete <name>]`, `/f warp [list\|go <name>\|set <name>\|delete <name>]` |
| Relations and roles | `/f relations [list\|ally\|truce\|enemy\|neutral\|accept\|deny <clan>]`, `relationaccept <clan>` (alias `acceptrelation`), `relationdeny <clan>` (alias `denyrelation`), `/f roles` (opens the leader-only permission grid; leaders can also use `set <role> <permission> <allow\|deny>` and `reset`) |
| Feature commands | `welcome [<title> \| <subtitle>\|clear]`, `description [show [clan]\|set <text>\|clear]`, `claimflags [<pvp\|explosions\|mobs> <allow\|deny>]`, `top [power\|kills\|balance\|score\|tasks] [page]`, `tasks`, `inviteexpiry`, `war` (kill tally against enemy clans; `war end`, `war history [page]`), `tag [<tag>\|clear]`, `playtime [player]`, `stats [clan]`, `seen [clan]`, `claiminfo`, `stuck` (safe-ground teleport with a cooldown), `chatspy` (staff only), `slowchat [<seconds>\|off]` (clan chat slow mode, moderators set it) |
| Presentation and administration | `/f melody <melody>`, `lang [code]`, `help [page]`, `reload` (needs `mineclans.admin`), `delete <clan>` (needs `mineclans.admin.delete`), `cooldown clear <player>` (needs `mineclans.admin.cooldown`) |

`/f home` accepts `list` and `tp` as aliases for `menu` and `go`, and `del` for
`delete`. `/f chat` is also `/f c`. The plugin command is `/mineclans`; `/f`, `/c`,
`/clans`, `/clan`, `/guild`, `/guilds` and `/factions` are the registered aliases,
kept for servers migrating from other clans plugins.

`/c` is the clan chat shortcut. In `chat.yml` under `command-alias`:

- `mode: smart` (default): the first word after `/c` runs the command when it is a real subcommand, alias or feature,
  (`/c create Alpha`, `/c join Foo`, `/c who`). Subcommand names are the English ones; `/f` aliases count too. Any other first word is clan chat as
  typed (`/c hello there`).
- `mode: allow-list`: only the words in `allow-list` run; the built-in list (help, info, who, list, top, chat, seen,
  motd, home, bank, upgrades, perks, claims, map, invites) applies when the key is absent.
- `allow-list` (optional in smart mode): when present, only these words run, which narrows smart mode.
- `block-list` (empty by default): words that are always clan chat, whatever the mode.
- A no-argument command with words after it is chat: `/c leave now` says "leave now" and does not leave the clan.
- Collision: `/c create` is the create command, and `/c kick` with no name runs kick. To say a subcommand word in
  clan chat, type `/c chat <word>` (for example `/c chat create`). `/c chat` alone and `/c chat f|a|t|public` still
  switch channel.

Set `command-alias.enabled: false` to make every `/c` line chat. `/f` and the other aliases are unchanged.

## Permissions

Defaults are taken from `plugin.yml`. `op` means only operators have the node by
default; `false` means nobody has it until a permissions plugin grants it.

| Permission | Default | Grants |
| --- | --- | --- |
| `mineclans.*` | op | Every node in this table, including the tiered power nodes. Grant only when that is intended. |
| `mineclans.admin.*` | op | The three admin nodes below. |
| `mineclans.admin` | op | Reload the configuration with `/f reload` and use admin-only clan actions. Also grants the three admin nodes below. |
| `mineclans.admin.delete` | op | Delete any clan with `/f delete <clan>`. |
| `mineclans.admin.audit` | op | View the disband ledger of deleted clans with `/f audit disbanded [page]`. |
| `mineclans.admin.cooldown` | op | Clear a player's clan rejoin cooldown in every clan with `/f cooldown clear <player>`. |
| `mineclans.upgrades` | true | View the upgrades menu and buy upgrades as clan leader. |
| `mineclans.autoclaim` | true | Toggle automatic claiming and unclaiming of chunks. |
| `mineclans.relations` | true | Manage clan relations. |
| `mineclans.roles` | true | View and edit per-role clan permissions. |
| `mineclans.map` | true | Show the ASCII claim map. |
| `mineclans.extras` | true | Use the extra clan commands such as MOTD, bans, `/f near` and `/f delhome`. |
| `mineclans.audit` | true | View the clan audit log with `/f audit [page]`. Moderators and above only. |
| `mineclans.mute` | true | Mute and unmute clan members in clan chat with `/f mute` and `/f unmute`. Moderators and above only. |
| `mineclans.borders` | true | Toggle the client-side claim border view. |
| `mineclans.banklog` | true | View the clan bank history with `/f banklog [page]`. |
| `mineclans.war` | true | View the kill tally, end a war with `/f war end` and browse `/f war history`. |
| `mineclans.tag` | true | Set or clear the short clan tag with `/f tag` (leaders). |
| `mineclans.requests` | true | Ask to join a closed clan with `/f request`; moderators review requests with `/f requests`, `/f accept` and `/f deny`. |
| `mineclans.welcome` | true | Set or clear the clan welcome title shown on join with `/f welcome` (leaders). |
| `mineclans.playtime` | true | View member online time with `/f playtime [player]`. |
| `mineclans.stats` | true | View a clan summary with `/f stats [clan]`. |
| `mineclans.compare` | true | Compare two clan summaries with `/f compare <clan> <clan>`. |
| `mineclans.achievements` | true | View clan achievement tiers with `/f achievements [clan]`. |
| `mineclans.tasks` | true | View the clan TASKS counter with `/f tasks`. |
| `mineclans.slowchat` | true | Read the clan chat slow mode with `/f slowchat`. Setting it needs moderator or above. |
| `mineclans.color` | true | Store colour codes, hex and gradients in clan MOTD and description. Without it they are stripped. |
| `mineclans.chatspy` | op | Use `/f chatspy` to read clan and alliance chat from other clans. |
| `mineclans.radar` | everyone | Use `/f radar` to show nearby clan members, allies and enemies on the action bar (`radar.yml`). |
| `mineclans.fly` | op | Use `/f fly` inside owned claims. |
| `mineclans.god` | op | Use `/f god` inside owned claims. |
| `mineclans.vanish` | op | Players with this node are left out of `/f nearby` results. |
| `mineclans.events.start` | op | Start a clan competition with `/f events start`. |
| `mineclans.events.end` | op | End a running clan competition early with `/f events end`. |
| `mineclans.power.<tier>` | false | Raise the player's maximum power to the configured tier. Declared tiers are 15, 20, 25, 30 and 40. Tiers come from `max_power_permissions` in `power.yml`. |
| `mineclans.power-multiplier.<multiplier>` | false | Apply a power recovery multiplier. Declared multipliers are 2 to 6. Multipliers come from `power_multipliers` in `power.yml`. |

Features with no permission node of their own are switched by their file, not by a permission:
the login streak (`login-streak.yml`), clan chat history (`chat-history.yml`), kill milestones
(`kill-milestones.yml`), respawn at clan home (`respawn-home.yml`) and the `/c` command shortcut rules
(`command-alias` in `chat.yml`). The role grid (`/f roles`) needs `mineclans.roles`, and clan chat slow mode
(`/f slowchat`) needs `mineclans.slowchat` to use it, and moderator rank or above to set it.

## Soft dependencies

All of these are optional; MineClans starts without them and enables the related
integration when the plugin is present.

| Plugin | Integration |
| --- | --- |
| PlaceholderAPI | Registers the `factions` and `mineclans` placeholder expansions (same values, two names). |
| Vault | Economy for deposits, withdrawals, buffs and money-based upgrade costs. |
| Dynmap | Live claim areas and clan marker descriptions on the web map. |
| BlueMap | Optional, off by default (`bluemap.yml`). Claim areas on the BlueMap web map, one colour per clan. Reflection only: no compile dependency. |
| WorldGuard | Prevents claims that overlap protected regions. |
| PacketEvents | Member glow, and fallback backend for claim holograms. |
| DecentHolograms | Preferred claim hologram backend. |
| FancyHolograms | Claim hologram backend when DecentHolograms is absent. |

## Configuration files

Each feature lives in its own file in `plugins/MineClans/`. A feature file starts
with a top-level `enabled:` switch with a comment above it. Set it to `false` to
switch the feature off without deleting its settings. Feature files are routed
through `ConfigService` and checked by `ConfigValidator` on load and on reload.
Core files (`database.yml`, `general.yml`) and text catalogs have no switch.

### Upgrading an existing server

On every start, and on every reload, each feature file is compared with the copy
bundled in the plugin jar. Keys the bundled file has but your file lacks are added
with their comments, placed under the existing section they belong to. Your own values
are never changed, even when they differ from the default, and a file is only written
when something was actually added. The log names each file and key it touched. If a
new key's parent section is written inline (for example `limits: {}`), the key is
reported as skipped so you can add it by hand. Keys you delete on purpose are added
back on the next start, so keep a setting in place and change its value instead. The
example collections `custom-events` (`events.yml`) and `custom-buffs` (`buffs.yml`) are
the exception: they are never added or re-created by an upgrade.

Invalid values never stop the plugin. They are logged as `MineClans config:` warnings
and replaced with the bundled default in memory. At startup the log also shows one
`MineClans feature enabled:` line per enabled feature and a `self-check` summary.

### Upgrading to 2.0.0

Version 2.0.0 is a feature release over 1.2.1. Stop the server, back up the plugin folder and your database, then
replace the jar and start the server once. What to check afterwards:

- Two new tables appear on first start, named with your table prefix: `<prefix>_player_joins` and
  `<prefix>_marker_preferences`. No table is dropped or renamed unless a MySQL players or invites migration runs.
- New feature files are written with their defaults and then merged on each start, as described above. Review
  `requests.yml`, `motd.yml` and `role-editor.yml` to set the limits and switches for the new features.
- Deprecated keys are reported in the start-up log: `holograms.yml` `distance` (now `max-horizontal-distance`),
  `holograms.yml` `offset` (now `height-offset`) and `extras.yml` `motd-max-length` (now `max-length` in `motd.yml`).
- `/c` runs a first word that names a real subcommand (smart mode, the default). Any other first word is clan chat.
  If a clan word you say often collides with a subcommand (`/c create`), say it as `/c chat create`, or add it to
  `command-alias.block-list` in `chat.yml`.
- The `%clan%` placeholder in reward commands is sanitised: spaces become underscores and selector or separator
  characters are removed. `Blue Clan` becomes `Blue_Clan`. Update reward commands that expected the raw name.

### Reloading without a restart

`/f reload` re-reads every feature file, language catalog, upgrade, clan level,
quest, perk, webhook, hologram, sound, buff, clan event and claim protection setting
(the `protections` toggles in `claim-flags.yml`). Commands and listeners are not
re-registered, so reloading repeatedly is safe. Keys that are only read at startup
are listed in the reply and the log after a reload that changed them. Restart the
server to apply them:

- `database.yml`: `type`, `table-prefix`, `sqlite.file`, and every `mysql.*` key.
- `redis.yml`: `enabled`, `host`, `port`, `ssl`, `channel` and every `auth.*` key.

| File | Controls | `enabled` toggle |
| --- | --- | --- |
| `audit.yml` | Clan audit log: `max-entries` kept per clan (default 200) and `page-size` (default 8) for `/f audit`. `events:` toggles each recorded action (join, leave, kick, promote, demote, claim, unclaim, home-set, home-delete, relation, bank-withdraw, upgrade, rename, disband, mute, unmute). `bank-withdraw-threshold` (default 1000) sets the smallest withdrawal that is logged. | `enabled: true` |
| `autoclaim.yml` | Automatic claiming and unclaiming as players walk. | `enabled: true` |
| `bank.yml` | Clan bank, deposits and withdrawals, and the personal bank and deposit menu titles. | `enabled: true` |
| `bank-interest.yml` | Periodic interest on clan bank balances: `interval-minutes`, `rate-percent`, `max-balance` cap. | `enabled: false` (off by default) |
| `banklog.yml` | `/f banklog` history: `keep-days` of entries kept (0 keeps everything). | `enabled: true` |
| `border-effects.yml` | Client-side claim borders drawn for each player individually. | `enabled: true` |
| `buffs.yml` | Buff shop: potion effects, prices, slots and icons. | `enabled: true` |
| `branding.yml` | The product name in player-visible text: `name` (default `MineClans`) fills `%brand%` and `plural-name` (default `clans`) fills `%brand_plural%` in messages, menus and help. Set `name: Clans` to rename it with one key. `enabled: false` restores the older Factions wording. Internal ids, permissions and `%factions_...%` placeholders do not change. | `enabled: true` |
| `commands.yml` | Command labels. `labels` lists the labels to keep registered, in order (declared in plugin.yml only). `disable-labels` unregisters labels at startup, for example `[f]` leaves `/clans` to type. Help and usage text show the first remaining label. Restart after changing it. | `enabled: true` |
| `chat.yml` | Clan and alliance chat switching and the `clan-tag` chat format. `command-alias` (`enabled`, `mode`, `allow-list`, `block-list`) sets which words typed after `/c` run a subcommand instead of chat. | `enabled: true` |
| `chatspy.yml` | Staff read-only copy of clan and alliance chat (`/f chatspy`). | `enabled: true` |
| `chest.yml` | Shared clan chest. | `enabled: true` |
| `claim-flags.yml` | Claim flags changed with `/f claimflags`, and the `protections` toggles. Each one defaults to `true` (protected). The `entity-placement` and `entity-block-change` toggles were added with the gap closures. | `enabled: true` |
| `claiminfo.yml` | `/f claiminfo`: which clan owns the chunk you stand in. | `enabled: true` |
| `claims.yml` | Claiming, unclaiming, claim list, `/f claim fill` (claims the enclosed unclaimed region around you, up to `fill-max-chunks`, default 25), claim teleport warmup, and the hard claim cap. `power-cap-upgrade-raises-claim-limit: true` (default) lets the Power Cap upgrade raise the cap by N chunks (40 + N, still limited by power); `false` keeps the cap at min(40, power) and ignores the upgrade. | `enabled: true` |
| `database.yml` | Storage backend (`SQLITE` or `MYSQL`), table prefix, SQLite file and MySQL connection. | none (core setting) |
| `description.yml` | Public clan description. | `enabled: true` |
| `events.yml` | Competition interval, time limit and custom event definitions. | `enabled: true` |
| `extras.yml` | Bans, `/f near` and `/f delhome`. | `enabled: true` |
| `motd.yml` | `/f motd`: the longest visible length, whether the MOTD is shown when a member joins, the delay and per-player throttle for that, and the lowest rank that may set it. | `enabled: true` |
| `general.yml` | Server identity (`server-id`), cross-server homes, home warmup and score weights. | none (core setting) |
| `glow.yml` | Member glow (requires PacketEvents). | `enabled: true` |
| `holograms.yml` | Hologram duration, placement (`height-offset`, `max-vertical-distance`, `max-horizontal-distance`), claim-entry behavior and lines. The hologram sits at the centre of the player's chunk and is removed when that claim is unclaimed or the clan disbands. | `enabled: true` |
| `homes.yml` | Clan homes dashboard, base slots and maximum slots. | `enabled: true` |
| `inactive.yml` | Daily removal of members offline longer than `days` (0 disables the check). | `enabled: false` (off by default) |
| `invite-expiry.yml` | Invitation expiry and lifetime in minutes. | `enabled: true` |
| `disband-confirm.yml` | Two-step `/f disband`: the first run asks the leader to run `/f disband confirm` within `window-seconds` (default 30). Turn it off to disband in one step, as before. | `enabled: true` |
| `language.yml` | Language choice, default language and locale auto-detection. | `enabled: true` |
| `leaderboard.yml` | Score leaderboard (`/f top`). | `enabled: true` |
| `levels.yml` | Clan experience sources and levels. | `enabled: true` |
| `map.yml` | ASCII claim map (`/f map`) size. | `enabled: true` |
| `menus.yml` | Each menu can be disabled independently of its command. | `enabled: true` |
| `messages.yml` | Legacy English message catalog; also the fallback key set. | none (text catalog) |
| `mute.yml` | Clan chat mutes: `max-minutes` a moderator may set (default 1440). | `enabled: true` |
| `perks.yml` | Temporary potion perks bought with clan bank money. | `enabled: true` |
| `playtime.yml` | Member playtime tracking (`/f playtime`) and how often it is written (`flush-minutes`). | `enabled: true` |
| `plugin.yml` | Plugin metadata, command aliases and permission declarations. | none (plugin descriptor) |
| `power.yml` | Power recovery, permission-based power tiers and multipliers, and `power-loss-on-death` (power lost per death; `0` disables it). Loss stops at -10. `enabled: false` switches the whole power system off: no claim cap, raids, death loss, recovery or power display (see the FAQ below). | `enabled: true` |
| `protection.yml` | Per-action switches for allies and truce partners inside your claims: `ally.build`, `ally.break`, `ally.interact`, `ally.container-access`, and the same four under `truce`. All default to `false`, so nothing changes until an owner turns one on. Enemies, neutral clans and clanless players are never granted. Boarding a vehicle uses the `interact` switch. `ender-chest-in-foreign-claims` (default `true`) lets any player open an ender chest inside a claim they do not belong to, because ender chests are personal storage; breaking or placing one still follows the claim rules. `structure-growth` (default `true`, 1.13+ only) stops tree and mushroom growth from crossing into a claim owned by another clan or from the wilderness; growth into unclaimed land or inside the sapling's own claim is unchanged. `projectile-interact` (default `true`, 1.11+) stops a player's arrow or other projectile from switching a button, pressure plate, target or bell inside a claim the player may not interact with; the allies, truce and trust interact grants apply. `lectern` (default `true`, 1.14+) applies the same interact grant to taking a book from a lectern. | `enabled: true` |
| `quests.yml` | Daily and weekly clan quests and their rewards. | `enabled: true` |
| `redis.yml` | Cross-server updates: host, port, TLS, channel and auth. | `enabled: true` |
| `radar.yml` | Nearby clan radar for `/f radar`: `radius` in blocks, `include-enemies`, `max-targets` and `update-interval-ticks`, and the colours of members, allies and enemies. `glow.enabled` adds a team-colour glow seen only by the viewer (PacketEvents, 1.9+ clients); `trail.enabled` adds a viewer-only particle at each target. Both are off by default. | `enabled: true` |
| `rejoin-cooldown.yml` | `cooldown-minutes` before a player who left or was kicked can rejoin that clan (default 60). Turning it off removes the wait. | `enabled: true` |
| `relations.yml` | Ally, truce, enemy and neutral relation requests and limits. | `enabled: true` |
| `roles.yml` | Per-role clan permissions and leader overrides. Permission names are case-insensitive: they are trimmed and lower-cased on load. | `enabled: true` |
| `role-editor.yml` | Leader-only grid that `/f roles` opens to allow or deny each permission per role, with its icons. | `enabled: true` |
| `seen.yml` | `/f seen`, last-login times for members. | `enabled: true` |
| `compare.yml` | `/f compare <clan> <clan>` side-by-side summary and `show-bank`. | `enabled: true` |
| `achievements.yml` | `/f achievements`: tier thresholds for kills, level, claimed chunks, members and TASKS (`tasks: [10, 50, 100]`). An empty list turns a track off. Optional `rewards.enabled` pays money and console commands once per clan. | `enabled: true` |
| `login-streak.yml` | Daily login streak: `timezone`, `cap`, and per-day `reward.money-per-day` and `reward.commands`. | `enabled: false` |
| `stuck.yml` | `/f stuck` moves you to the nearest safe ground when you are wedged in blocks: cooldown in seconds and search radius. | `enabled: true` |
| `sounds.yml` | Sound, volume and pitch of each feedback cue. | `enabled: true` |
| `stats.yml` | `/f stats` summary and `show-bank`. | `enabled: true` |
| `tag.yml` | Short clan tag (`/f tag`): on/off and the 2-5 character length limits. | `enabled: true` |
| `requests.yml` | Join requests to closed clans (`/f request`, `/f requests`, `/f accept`, `/f deny`) and the pending cap `max-pending`. | `enabled: true` |
| `welcome.yml` | Clan welcome title on join (`/f welcome`): on/off, the length limit and the title timing. | `enabled: true` |
| `trust.yml` | Claim trust: `/f trust <player>`, `/f untrust <player>` and `/f trusted`. A clan moderator or above grants a clanless, neutral or allied player build, break and interact access inside the clan's claims. Enemies are never trusted. `max-trusted-per-clan` caps the list (default 25), and `actions` picks what is granted (`container-access` is off by default). | `enabled: true` |
| `chat-history.yml` | Clan chat history kept in memory only: on/off, the lines kept per clan (`size`, 1 to 200) and the lines a member is shown on join (`replay`). Nothing is written to disk. | `enabled: false` |
| `claim-alerts.yml` | Online clan members are alerted to raids (an outsider stopped from changing blocks in a claim) and intrusions (an enemy or clanless player walking into a claimed chunk). Separate toggles for each, the cooldown per clan and kind in seconds (default 60, capped at 3600), and `moderators-only` to limit alerts to moderators and above. | `enabled: true` |
| `kill-milestones.yml` | Online clan members get a line when the clan's kill count reaches each value in `milestones` (default 10, 25, 50, 100). Each milestone is announced once, on the kill that passes it; an empty list turns this off. At most 10 values are read. | `enabled: true` |
| `slow-chat.yml` | Clan chat slow mode, set with `/f slowchat` and a number of seconds, or `off`. The setting is held in memory and cleared by a restart; moderators and above are never slowed. | `enabled: true` |
| `respawn-home.yml` | Respawn a clan member at the clan home instead of the world spawn when they die. A player's own bed or respawn anchor, a home on another server and a home in an unloaded world keep the normal respawn. | `enabled: false` |
| `bluemap.yml` | Clan claims as coloured areas on the BlueMap web map (one colour per clan). Needs BlueMap; never verified on a live server yet, see `docs/VERIFICATION.md`. | `enabled: false` (off by default) |
| `creation-fee.yml` | Clan creation fee from Vault, its amount, and whether disband refunds it. Off by default. | `enabled: false` |
| `rename.yml` | `/f rename <name>`: whether it is allowed, the seconds a clan waits after a rename, and an optional Vault cost per rename (zero means free). | `enabled: true` |
| `tasks.yml` | The clan TASKS counter: completed clan quests and clan event participation (a win is worth more) add to one total per clan. Feeds the `tasks:` upgrade requirement, `%factions_tasks_completed%`, and the per-type `quests.enabled`, `events.enabled` switches and weights. `daily-cap` and `weekly-cap` limit how many completions one clan counts per UTC day or ISO week (`0`, the default, is unlimited; a completion over the cap is not logged). `events.min-score` (default `1`) is the points a clan must score in an event run to count, so an idle clan gets no participation credit. | `enabled: true` |
| `upgrades.yml` | Upgrade tracks, base member cap, tier costs and effects. A level can require `tasks:` (completed tasks, see `tasks.yml`). | `enabled: true` |
| `warps.yml` | Named clan warps (`/f warp`). | `enabled: true` |
| `war.yml` | Clan war scoreboard, `win-kills`, `duration-hours`, and the money reward (`reward-mode`, `reward-percent`, `reward-fixed`). | `enabled: true` |
| `webhook.yml` | Discord-compatible webhook URL, rate limit, queue and timeout. | `enabled: false` (off by default) |
| `lang/en.yml`, `lang/es.yml` | Bundled English and Spanish catalogs, key-identical to `messages.yml`. | none (text catalogs) |

`ReadmeConfigTableTest` checks this table against the bundled files: every file
under `src/main/resources` must appear here, every `enabled:` value written in the
table must match the top-level key in that file, and a file with a switch must name
it in its row.

## FAQ: disabling claims

**How do I turn claiming off?** Set `enabled: false` in `claims.yml`. Then `/f claim`, `unclaim`, `claims`, `tpclaim`,
`map` and `mapmode` are hidden from help and tab completion, and typing them says the feature is disabled (after `/c`
they are clan chat). The claim menus do not open, and the chunk protection listener is not registered, so there are
no claim borders, raid or intrusion alerts, and no claim-based protection.

**Does power still gate anything claim-related then?** No. The claim cap (`min(40 + Power Cap effect, power)`) is only
read by the claim commands, and the overclaim (raid) rule is only read by chunk protection. Both are off, so power
has no claim effect. Power still does its other jobs: `/f power`, recovery, tiers, death loss, and the clan power shown
in stats and leaderboards.

**Can I turn power off entirely?** Yes. `power.yml` `enabled: false` (default `true`) switches the whole power system
off. Power then gates nothing: the claim cap is the plain hard cap (40, plus the Power Cap upgrade effect when it raises
the limit), no clan can be raided through power, no power is lost on death, power recovery does not run, `/f power`
says power is turned off, and `%factions_power%` and `%factions_max_power%` return `0`. Claiming itself stays on
or off through `claims.yml` `enabled`, and turning claims off does not change how power behaves. Servers that already
had `enabled: false` in `power.yml` (which only stopped recovery before) now also lose the power cap and raid rule,
so check that setting before upgrading.

## Placeholders

PlaceholderAPI expansions are registered under `factions` and `mineclans`; both
names answer the same placeholders. The full list, one per line, is in
`placeholders.txt`.

Values that load from the database say so in the table. The first request for such
a value returns empty and starts a background load; later requests return the cached
number.

| Placeholder | Value |
| --- | --- |
| `%factions_name%` | Clan name. |
| `%factions_displayname%` | Clan display name. |
| `%factions_prefix%` | Rank stars, clan display name and a trailing space. |
| `%factions_tag%` | The clan's short tag, or the clan name when it has none. Used by the default `clan-tag` in `chat.yml`. |
| `%factions_online%` | Number of online clan members. |
| `%factions_members%` | Total clan member count. |
| `%factions_owner%` | Clan owner name. |
| `%factions_balance%` | Clan bank balance. |
| `%factions_power%` | Clan power. |
| `%factions_max_power%` | Clan maximum power (`%factions_power_max%` is the same value). |
| `%factions_upgrades%` | Sum of purchased levels on the `member_cap`, `power_cap` and `chest_pages` tracks. `home_slots` is not included. |
| `%factions_upgrade_<type>%` | Purchased level of one upgrade track: `member_cap`, `power_cap`, `chest_pages` or `home_slots`. |
| `%factions_upgrade_points%` | Upgrade points available to spend. |
| `%factions_homes_count%` | Number of saved clan homes. Loads asynchronously, so it is empty on the first request. |
| `%factions_homes_slots%` | Usable clan home slots: `homes.yml` `base-slots` plus the `HOME_SLOTS` upgrade, capped by `max-slots`. Loads asynchronously, so it is empty on the first request. |
| `%factions_banklog_entries%` | Number of recorded bank deposits and withdrawals. Loads asynchronously, so it is empty on the first request. |
| `%factions_playtime%` | Your own total online time, for example `2d 3h 4m`. Loads asynchronously, so it is empty on the first request. |
| `%factions_warps%` | Number of clan warps. Loads asynchronously. |
| `%factions_level%` | Current clan level. |
| `%factions_level_xp%` | Current clan experience. |
| `%factions_level_next%` | Experience needed for the next level. |
| `%factions_perks_active%` | Number of active clan perks. |
| `%factions_quests_completed%` | Number of quests the clan has completed. |
| `%factions_tasks_completed%` | The clan's TASKS total (completed quests and event participation, weighted by `tasks.yml`). Loads asynchronously, so it is empty on the first request. `%mineclans_tasks%` is a short alias with the same value (the `mineclans` identifier is the same expansion). |
| `%factions_quest_progress_<id>%` | Clan progress on the quest with that id (`id` is matched without regard to case). Empty when no quest has that id. |
| `%factions_quest_target_<id>%` | Target value of the quest with that id. |
| `%factions_focus_name%` | Display name of the focused clan. |
| `%factions_focus_online%` | Online members of the focused clan. |
| `%factions_event_name%` | Current or next competition name. |
| `%factions_event_time_left%` | Time left in the current competition. |
| `%factions_leaderboard_<n>%` | Clan name at leaderboard position `n`. |
| `%rel_factions_prefix%` | Relational prefix colored by the viewer's relation to the target. |
| `%rel_factions_color%` | Relational color code for the target. |

## Cross-server behavior

Set `redis.yml` `enabled: true` on every server that shares clans, with the same
`host`, `port` and `channel`. Servers then publish clan updates to Redis and apply
the updates other servers publish; each server skips its own messages. Redis
messages are not stored, so the database is the record of truth. Clans shared
between servers need the same MySQL database; SQLite files are per server. Homes
keep the server they were set on when `cross-server-homes` is true in `general.yml`.
See [`docs/OPERATIONS.md`](docs/OPERATIONS.md) for details and troubleshooting.

## Building and testing

```
mvn -o -q test          # unit tests, offline
mvn -o -q -DskipTests compile
```

See [`TESTING.md`](TESTING.md) for single-class runs and notes.
