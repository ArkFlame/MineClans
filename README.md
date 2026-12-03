# MineClans

MineClans is a Bukkit clans plugin for Minecraft 1.8–26.x. Clans claim land, rank
their members, chat privately, and compete for score. The main command is
`/mineclans`, with the aliases `f`, `c`, `clans`, `clan`, `guilds`, `guild` and
`factions` kept for compatibility.

## Features

| Feature | What it does |
| --- | --- |
| Split configuration | One YAML file per feature instead of one large `config.yml`. Every toggleable feature file starts with `enabled: true`. |
| Clan upgrades | `/f upgrades` opens a menu where leaders buy permanent member-cap, power-cap and chest-page upgrades with money, members, kills and items. |
| Paginated clan chest | `/f chest` shares one chest across the clan; upgrades add pages, each page holds 27 slots. |
| Claim holograms | A short hologram shows clan name, members, power and claims when a player enters a claim, if `show-on-claim-enter` is enabled. DecentHolograms, FancyHolograms and PacketEvents backends are supported. |
| Sounds | Configurable Bukkit sound cues for informational messages and claim entry. |
| Languages | Bundled English and Spanish catalogs with `/f lang <code>`, optional player-locale detection and a configurable default. |
| Colors | Message catalogs and clan display names accept `&`-style color codes. |
| Named warps | Up to 16 named warps per clan inside owned claims, with the normal home warmup. |
| Claim flags | Per-clan PvP, explosion and mob-spawn overrides managed with `/f claimflags`. |
| Score leaderboard | `/f top [page]` ranks clans by the weighted score and shows kills. |
| Public descriptions | `/f description` stores up to 120 plain-text characters that any player can look up. |
| Expiring invitations | New invitations carry a deadline, so stale invites stop granting access. |
| Cross-server support | Optional Redis updates and homes that remember the server they were set on. |
| Claim protection | Chunk claims, WorldGuard overlap checks, enter/leave messages and PvP protection. |

## Commands

All subcommands work with `/mineclans` or any alias.

| Area | Commands |
| --- | --- |
| Membership and roles | `/f create <name>`, `disband`, `open`, `invite`, `uninvite`, `invites`, `join`, `leave`, `kick`, `promote`, `demote`, `transfer` |
| Identity and relations | `/f who [clan]`, `list`, `rename`, `displayname`, `discord`, `announcement`, `ally`, `enemy`, `neutral`, `focus`, `unfocus` |
| Territory | `/f claim`, `unclaim [all]`, `claims`, `map`, `tpclaim [number]`, `power`, `fly`, `god` |
| Coordination | `/f chat`, `tl`/`telllocation`, `ff`/`friendlyfire`, `home`, `sethome`, `rally`, `nearby` |
| Economy and progression | `/f bank`, `deposit`, `withdraw`, `carry`, `chest`, `upgrades`, `buff`, `events` |
| Feature commands | `/f warp [list\|go <name>\|set <name>\|delete <name>]`, `description [show [clan]\|set <text>\|clear]`, `claimflags [<pvp\|explosions\|mobs> <allow\|deny>]`, `top [page]`, `inviteexpiry` |
| Presentation and administration | `/f melody <melody>`, `lang <code>`, `help [page]`, `delete <clan>` |

Command aliases: `/c` and `/clans` are short forms, and `/clan`, `/guild`,
`/guilds` and `/factions` are compatibility names for servers migrating from
other clans plugins.

## Permissions

| Permission | Default | Grants |
| --- | --- | --- |
| `mineclans.upgrades` | true | View the upgrades menu and buy upgrades as clan leader. |
| `mineclans.fly` | op | Use `/f fly` inside owned claims. |
| `mineclans.god` | op | Use `/f god` inside owned claims. |
| `mineclans.vanish` | op | Stay hidden from `/f nearby` while vanished. |
| `mineclans.power.<tier>` | op | Raise the player's maximum power to the configured tier, e.g. `mineclans.power.30`. |
| `mineclans.power-multiplier.<multiplier>` | op | Apply a power recovery multiplier, e.g. `mineclans.power-multiplier.3`. |
| `mineclans.events.start` | op | Start a clan competition. |
| `mineclans.events.end` | op | End a running clan competition. |
| `mineclans.admin` | op | Administrative claim actions such as forced unclaim. |
| `mineclans.admin.delete` | op | Delete any clan with `/f delete <clan>`. |

## Soft dependencies

All of these are optional; MineClans starts without them and enables the related
integration when the plugin is present.

| Plugin | Integration |
| --- | --- |
| PlaceholderAPI | Registers the `mineclans` and `factions` placeholder expansions. |
| Vault | Economy for deposits, withdrawals, buffs and money-based upgrade costs. |
| Dynmap | Live claim areas and clan marker descriptions on the web map. |
| WorldGuard | Prevents claims that overlap protected regions. |
| PacketEvents | Fallback backend for claim holograms. |
| DecentHolograms | Preferred claim hologram backend. |
| FancyHolograms | Claim hologram backend when DecentHolograms is absent. |

## Configuration files

| File | Controls |
| --- | --- |
| `general.yml` | Server identity, cross-server homes, home warmup and score weights. |
| `database.yml` | Storage backend, table prefix, SQLite file and MySQL connection settings. |
| `redis.yml` | Cross-server updates: enable switch, host, port, TLS, channel and auth. |
| `chat.yml` | Clan and alliance chat toggle. |
| `chest.yml` | Shared clan chest toggle. |
| `claims.yml` | Claiming toggle and claim teleport warmup. |
| `power.yml` | Power recovery toggle, permission-based power tiers and multipliers. |
| `bank.yml` | Clan bank toggle and personal bank/deposit menu titles. |
| `events.yml` | Competition toggle, interval, time limit and the custom event definitions. |
| `buffs.yml` | Buff shop toggle, buff effects, prices, slots and icons. |
| `warps.yml` | Named warps toggle. |
| `description.yml` | Public clan description toggle. |
| `claim-flags.yml` | Claim flag toggle. |
| `leaderboard.yml` | Score leaderboard toggle. |
| `invite-expiry.yml` | Invitation expiry toggle and lifetime in minutes. |
| `upgrades.yml` | Upgrades toggle, base member cap and upgrade tier costs and effects. |
| `holograms.yml` | Hologram toggle, duration, distance, claim-entry behavior and lines. |
| `sounds.yml` | Sound toggle and the sound, volume and pitch of each cue. |
| `language.yml` | Language toggle, default language and locale auto-detection. |
| `messages.yml` | Legacy English message catalog; also the fallback key set. |
| `lang/en.yml`, `lang/es.yml` | Bundled English and Spanish catalogs, key-identical to `messages.yml`. |
| `plugin.yml` | Plugin metadata, command alias list and permission declarations. |

## Placeholders

PlaceholderAPI expansions are registered under `mineclans` and `factions`.

`placeholders.txt` lists the relational placeholder `%rel_factions_prefix%`.

| Placeholder | Value |
| --- | --- |
| `%factions_name%` | Clan name. |
| `%factions_displayname%` | Clan display name. |
| `%factions_prefix%` | Rank stars, clan display name and a trailing space. |
| `%factions_online%` | Number of online clan members. |
| `%factions_owner%` | Clan owner name. |
| `%factions_balance%` | Clan bank balance. |
| `%factions_members%` | Total clan member count. |
| `%factions_focus_name%` | Display name of the focused clan. |
| `%factions_focus_online%` | Online members of the focused clan. |
| `%factions_event_name%` | Current or next competition name. |
| `%factions_event_time_left%` | Time left in the current competition. |
| `%factions_leaderboard_<n>%` | Clan name at leaderboard position `n`. |
| `%rel_factions_prefix%` | Relational prefix colored by the viewer's relation to the target. |
| `%rel_factions_color%` | Relational color code for the target. |

The same placeholders are available through the `mineclans` identifier.
