# MineClans

MineClans is a Bukkit clans plugin for Minecraft 1.8–26.x. Clans claim land, rank
their members, chat privately, and compete for score. The main command is
`/mineclans`, with the aliases `f`, `c`, `clans`, `clan`, `guilds`, `guild` and
`factions` kept for compatibility.

## Features

| Feature | What it does |
| --- | --- |
| Split configuration | One YAML file per feature instead of one large `config.yml`. Every toggleable feature file starts with a top-level `enabled:` switch. |
| Clan upgrades | `/f upgrades` opens a menu where leaders buy permanent `member_cap`, `power_cap`, `chest_pages` and `home_slots` upgrades with money, members, kills and items. |
| Paginated clan chest | `/f chest` shares one chest across the clan; `chest_pages` upgrades add pages, each page holds 27 slots. |
| Clan homes | `/f home` opens a dashboard of named homes inside the clan's own claims. `home_slots` upgrades add slots. |
| Quests | `/f quests` lists daily and weekly clan quests with shared rewards. |
| Perks | `/f perks [buy <perk>]` sells temporary potion perks paid from the clan bank. |
| Levels | Clans earn experience and levels (`/f level`) that feed the upgrade system. |
| Relations | Ally, truce, enemy and neutral relations with requests, limits and colors (`/f relations`). |
| War scoreboard | Kills a clan scores on a clan it has declared an enemy show up in `/f war`, with who is leading. The tally resets when the enemy relation ends. Toggle with `war.yml`. |
| War results | `/f war end` (mutual, both sides must agree) ends a war as a draw or with the side that has more kills. A war also ends automatically at `win-kills` kills (0 disables) or after `duration-hours` (0 disables). The winner takes money from the loser bank (`reward-mode: percent` or `fixed`) through the bank log. Finished wars are kept in the war history table and listed by `/f war history [page]`. A `WarEndedEvent` fires for other plugins. Configured in `war.yml`. |
| Bank interest | Optional periodic interest on every clan bank balance (`bank-interest.yml`, off by default), paid from the database executor with an optional cap. Each clan's payout is one `interest` row in the bank log per run. |
| Bank log retention | `banklog.yml` `keep-days` is applied at start and then every six hours, on the database executor, so older entries are removed even on a long-running server. |
| Rejoin cooldown pruning | Expired rejoin cooldown rows are deleted when read and by a background prune every ten minutes, so the table does not grow with old players. |
| Clan tag | A short 2-5 character tag (`/f tag <tag>`, leader only) shown in chat and `%factions_tag%`, separate from the clan name. Tags are unique (case-insensitive), letters and digits only, checked against the clan-name blacklist, and may use colour codes with `mineclans.color`. Clearing it (`/f tag clear`) shows the name again. Toggle and set length limits in `tag.yml`. |
| Member playtime | Online time per clan member, counted in memory and written to the database every few minutes and on quit (`playtime.yml`). `/f playtime [player]` shows a member of your clan, and `%factions_playtime%` shows your own total. Toggle and flush interval in `playtime.yml`. |
| Roles | Per-role clan permissions that leaders can override with `/f roles`. |
| Events | Recurring clan competitions; the winning clan earns rewards. |
| Claim borders | `/f borders` toggles client-side claim borders drawn for each player. |
| Auto-claim | `/f autoclaim` and `/f autounclaim` claim or unclaim chunks as players walk. |
| Claim holograms | A short hologram shows clan name, members, power and claims when a player enters a claim, if `show-on-claim-enter` is enabled. DecentHolograms, FancyHolograms and PacketEvents backends are supported. |
| Glow | Member glow through PacketEvents; without it no glow is shown at all. |
| Sounds | Configurable Bukkit sound cues for informational messages and claim entry. |
| Languages | Bundled English and Spanish catalogs with `/f lang <code>`, optional player-locale detection and a configurable default. |
| Colors | Message catalogs and clan display names accept `&`-style color codes. |
| Named warps | Named warps per clan inside owned claims, with the normal home warmup. |
| Claim flags | Per-clan PvP, explosion and mob-spawn overrides managed with `/f claimflags`. |
| Map | `/f map` shows an ASCII claim map around the player. |
| Score leaderboard | `/f top [power\|kills\|balance\|score] [page]` ranks clans by the weighted score and shows kills. |
| Public descriptions | `/f description` stores up to 120 plain-text characters that any player can look up. |
| Extras | Clan MOTD, clan bans, `/f near` and `/f delhome`. |
| Expiring invitations | New invitations carry a deadline, so stale invites stop granting access. |
| Webhook | Optional Discord-compatible webhook that receives clan activity. Off by default. |
| Cross-server support | Optional Redis updates and homes that remember the server they were set on. |
| Claim protection | Chunk claims, WorldGuard overlap checks, enter/leave messages and PvP protection. |

## Commands

All subcommands work with `/mineclans` or any alias.

| Area | Commands |
| --- | --- |
| Membership and roles | `/f create <name>`, `disband`, `open`, `invite`, `uninvite`, `invites`, `join`, `leave`, `kick`, `promote`, `demote`, `transfer` |
| Identity and relations | `/f who [clan]`, `list`, `rename`, `displayname`, `discord`, `announcement`, `ally`, `enemy`, `neutral`, `truce`, `focus`, `unfocus` |
| Territory | `/f claim`, `unclaim [all]`, `claims`, `map`, `tpclaim [number]`, `autoclaim`, `autounclaim`, `borders`, `mapmode`, `power`, `fly`, `god` |
| Coordination | `/f chat`, `tl`/`telllocation`, `ff`/`friendlyfire`, `sethome`, `rally`, `nearby`/`near`, `motd [text]`, `ban <player>`, `unban <player>`, `delhome`, `mute <player> <minutes>`, `unmute <player>` |
| Oversight | `/f audit [page]` lists the newest joins, leaves, kicks, rank changes, claims, unclaims, home changes, relation changes, large bank withdrawals, upgrade purchases, renames, blocked disband attempts and mutes. Each entry is written only after its action succeeds, so refused or rolled-back actions never appear (moderators and above; each kind can be switched off under `events:` in `audit.yml`). `/f audit disbanded [page]` lists completed disbands with the clan name; those entries survive the clan's deletion (admins with `mineclans.admin.audit`). A player who left or was kicked waits 60 minutes before rejoining the same clan (see `rejoin-cooldown.yml`); an admin can clear that wait with `/f cooldown clear <player>`. A kick also lifts any clan mute the player had. |
| Economy and progression | `/f bank`, `deposit <amount>`, `withdraw <amount>`, `carry`, `chest`, `upgrades`, `level`, `quests`, `perks [buy <perk>]`, `buff`, `events [start\|end]` |
| Homes and warps | `/f home [menu\|go <name>\|set [name]\|delete <name>]`, `/f warp [list\|go <name>\|set <name>\|delete <name>]` |
| Relations and roles | `/f relations [list\|ally\|truce\|enemy\|neutral\|accept\|deny <clan>]`, `relationaccept <clan>`, `relationdeny <clan>`, `/f roles [set <role> <permission> <allow\|deny>\|reset]` |
| Feature commands | `description [show [clan]\|set <text>\|clear]`, `claimflags [<pvp\|explosions\|mobs> <allow\|deny>]`, `top [power\|kills\|balance\|score] [page]`, `inviteexpiry`, `war` (kill tally against enemy clans; needs `mineclans.war`), `tag [<tag>\|clear]` (leader sets the short clan tag), `playtime [player]` (member online time) |
| Presentation and administration | `/f melody <melody>`, `lang <code>`, `help [page]`, `reload`, `delete <clan>` |

`/f home` accepts `list` and `tp` as aliases for `menu` and `go`, and `del` for
`delete`. `/f chat` is also `/f c`. Command aliases: `/c` and `/clans` are short forms,
and `/clan`, `/guild`, `/guilds` and `/factions` are compatibility names for servers
migrating from other clans plugins.

## Permissions

| Permission | Default | Grants |
| --- | --- | --- |
| `mineclans.admin` | op | Reload the configuration and use admin-only clan actions such as forced unclaim. |
| `mineclans.admin.delete` | op | Delete any clan with `/f delete <clan>`. |
| `mineclans.admin.cooldown` | op | Clear a player's clan rejoin cooldown in every clan with `/f cooldown clear <player>`. |
| `mineclans.upgrades` | true | View the upgrades menu and buy upgrades as clan leader. |
| `mineclans.autoclaim` | true | Toggle automatic claiming and unclaiming of chunks. |
| `mineclans.relations` | true | Manage clan relations. |
| `mineclans.roles` | true | View and edit per-role clan permissions. |
| `mineclans.map` | true | Show the ASCII claim map. |
| `mineclans.extras` | true | Use the extra clan commands such as MOTD and bans. |
| `mineclans.audit` | true | View the clan audit log with `/f audit [page]`. Moderators and above only. |
| `mineclans.admin.audit` | op | View the disband ledger of deleted clans with `/f audit disbanded [page]`. |
| `mineclans.mute` | true | Mute and unmute clan members in clan chat with `/f mute` and `/f unmute`. Moderators and above only. |
| `mineclans.borders` | true | Toggle the client-side claim border view. |
| `mineclans.fly` | op | Use `/f fly` inside owned claims. |
| `mineclans.god` | op | Use `/f god` inside owned claims. |
| `mineclans.vanish` | op | Stay hidden from `/f nearby` while vanished. |
| `mineclans.power.<tier>` | false | Raise the player's maximum power to the configured tier, e.g. `mineclans.power.30`. Tiers come from `max_power_permissions` in `power.yml`. |
| `mineclans.power-multiplier.<multiplier>` | false | Apply a power recovery multiplier, e.g. `mineclans.power-multiplier.3`. Multipliers come from `power_multipliers` in `power.yml`. |
| `mineclans.events.start` | op | Start a clan competition. |
| `mineclans.events.end` | op | End a running clan competition. |

## Soft dependencies

All of these are optional; MineClans starts without them and enables the related
integration when the plugin is present.

| Plugin | Integration |
| --- | --- |
| PlaceholderAPI | Registers the `mineclans` and `factions` placeholder expansions. |
| Vault | Economy for deposits, withdrawals, buffs and money-based upgrade costs. |
| Dynmap | Live claim areas and clan marker descriptions on the web map. |
| WorldGuard | Prevents claims that overlap protected regions. |
| PacketEvents | Member glow, and fallback backend for claim holograms. |
| DecentHolograms | Preferred claim hologram backend. |
| FancyHolograms | Claim hologram backend when DecentHolograms is absent. |

## Configuration files

Each feature lives in its own file in `plugins/MineClans/`. A feature file starts
with a top-level `enabled:` switch with a comment above it. Set it to `false` to
switch the feature off without deleting its settings. Feature files are routed
through `ConfigService` and checked by `ConfigValidator` on load and on reload.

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
| `autoclaim.yml` | Automatic claiming and unclaiming as players walk. | `enabled: true` |
| `bank.yml` | Clan bank, deposits and withdrawals, and the personal bank and deposit menu titles. | `enabled: true` |
| `border-effects.yml` | Client-side claim borders drawn for each player individually. | `enabled: true` |
| `buffs.yml` | Buff shop: potion effects, prices, slots and icons. | `enabled: true` |
| `chat.yml` | Clan and alliance chat switching. | `enabled: true` |
| `chest.yml` | Shared clan chest. | `enabled: true` |
| `claim-flags.yml` | Claim flags changed with `/f claimflags`. | `enabled: true` |
| `claims.yml` | Claiming, unclaiming, claim list and claim teleport warmup. | `enabled: true` |
| `database.yml` | Storage backend (`SQLITE` or `MYSQL`), table prefix, SQLite file and MySQL connection. | none (core setting) |
| `description.yml` | Public clan description. | `enabled: true` |
| `events.yml` | Competition interval, time limit and custom event definitions. | `enabled: true` |
| `audit.yml` | Clan audit log: `max-entries` kept per clan (default 200) and `page-size` (default 8) for `/f audit`. `events:` toggles each recorded action (join, leave, kick, promote, demote, claim, unclaim, home-set, home-delete, relation, bank-withdraw, upgrade, rename, disband, mute, unmute). `bank-withdraw-threshold` (default 1000) sets the smallest withdrawal that is logged. | `enabled: true` |
| `extras.yml` | Clan MOTD, bans, `/f near` and `/f delhome`. | `enabled: true` |
| `mute.yml` | Clan chat mutes: `max-minutes` a moderator may set (default 1440). | `enabled: true` |
| `rejoin-cooldown.yml` | `cooldown-minutes` before a player who left or was kicked can rejoin that clan (default 60). Turning it off removes the wait. | `enabled: true` |
| `general.yml` | Server identity, cross-server homes, home warmup and score weights. | none (core setting) |
| `glow.yml` | Member glow (requires PacketEvents). | `enabled: true` |
| `holograms.yml` | Hologram duration, distance, claim-entry behavior and lines. | `enabled: true` |
| `homes.yml` | Clan homes dashboard, base slots and maximum slots. | `enabled: true` |
| `invite-expiry.yml` | Invitation expiry and lifetime in minutes. | `enabled: true` |
| `language.yml` | Language choice, default language and locale auto-detection. | `enabled: true` |
| `leaderboard.yml` | Score leaderboard (`/f top`). | `enabled: true` |
| `levels.yml` | Clan experience sources and levels. | `enabled: true` |
| `map.yml` | ASCII claim map (`/f map`) size. | `enabled: true` |
| `menus.yml` | Each menu can be disabled independently of its command. | `enabled: true` |
| `perks.yml` | Temporary potion perks bought with clan bank money. | `enabled: true` |
| `power.yml` | Power recovery, permission-based power tiers and multipliers. | `enabled: true` |
| `quests.yml` | Daily and weekly clan quests and their rewards. | `enabled: true` |
| `redis.yml` | Cross-server updates: host, port, TLS, channel and auth. | `enabled: true` |
| `relations.yml` | Ally, truce, enemy and neutral relation requests and limits. | `enabled: true` |
| `roles.yml` | Per-role clan permissions and leader overrides. | `enabled: true` |
| `sounds.yml` | Sound, volume and pitch of each feedback cue. | `enabled: true` |
| `upgrades.yml` | Upgrade tracks, base member cap, tier costs and effects. | `enabled: true` |
| `warps.yml` | Named clan warps (`/f warp`). | `enabled: true` |
| `tag.yml` | Short clan tag (`/f tag`): on/off and the 2-5 character length limits. | `enabled: true` |
| `playtime.yml` | Member playtime tracking (`/f playtime`) and how often it is written (`flush-minutes`). | `enabled: true` |
| `war.yml` | Clan war scoreboard, `win-kills`, `duration-hours`, and the money reward (`reward-mode`, `reward-percent`, `reward-fixed`). | `enabled: true` |
| `webhook.yml` | Discord-compatible webhook URL, rate limit, queue and timeout. | `enabled: false` (off by default) |
| `messages.yml` | Legacy English message catalog; also the fallback key set. | none (text catalog) |
| `lang/en.yml`, `lang/es.yml` | Bundled English and Spanish catalogs, key-identical to `messages.yml`. | none (text catalogs) |
| `plugin.yml` | Plugin metadata, command aliases and permission declarations. | none (plugin descriptor) |

## Placeholders

PlaceholderAPI expansions are registered under `mineclans` and `factions`.

`placeholders.txt` lists the relational placeholder `%rel_factions_prefix%`.

| Placeholder | Value |
| --- | --- |
| `%factions_name%` | Clan name. |
| `%factions_displayname%` | Clan display name. |
| `%factions_prefix%` | Rank stars, clan display name and a trailing space. |
| `%factions_online%` | Number of online clan members. |
| `%factions_members%` | Total clan member count. |
| `%factions_owner%` | Clan owner name. |
| `%factions_balance%` | Clan bank balance. |
| `%factions_power%` | Clan power. |
| `%factions_max_power%` | Clan maximum power (`%factions_power_max%` is the same value). |
| `%factions_upgrades%` | Total purchased upgrade levels across all tracks. |
| `%factions_upgrade_<type>%` | Purchased tier of one upgrade track, for example `%factions_upgrade_member_cap%`. |
| `%factions_homes_count%` | Number of saved clan homes. Loads asynchronously, so it is empty on the first request. |
| `%factions_homes_slots%` | Usable clan home slots: `homes.yml` `base-slots` plus the `HOME_SLOTS` upgrade, capped by `max-slots`. Loads asynchronously, so it is empty on the first request. |
| `%factions_banklog_entries%` | Number of recorded bank deposits and withdrawals. Loads asynchronously, so it is empty on the first request. |
| `%factions_tag%` | The clan's short tag, or the clan name when it has none. Used by the default `clan-tag` in `chat.yml`. |
| `%factions_playtime%` | Your own total online time, for example `2d 3h 4m`. Loads asynchronously, so it is empty on the first request. |
| `%factions_warps%` | Number of clan warps. |
| `%factions_level%` | Current clan level. |
| `%factions_level_xp%` | Current clan experience. |
| `%factions_level_next%` | Experience needed for the next level. |
| `%factions_upgrade_points%` | Upgrade points available to spend. |
| `%factions_perks_active%` | Number of active clan perks. |
| `%factions_quests_completed%` | Number of quests the clan has completed. |
| `%factions_focus_name%` | Display name of the focused clan. |
| `%factions_focus_online%` | Online members of the focused clan. |
| `%factions_event_name%` | Current or next competition name. |
| `%factions_event_time_left%` | Time left in the current competition. |
| `%factions_leaderboard_<n>%` | Clan name at leaderboard position `n`. |
| `%rel_factions_prefix%` | Relational prefix colored by the viewer's relation to the target. |
| `%rel_factions_color%` | Relational color code for the target. |
