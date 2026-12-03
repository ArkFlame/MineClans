# MineClans

MineClans is a Bukkit clans plugin for Minecraft 1.8–26.x. Use `/mineclans help` or `/f help`. `/factions` remains a compatibility alias.

## Existing features and commands

| Area | Commands and behavior |
| --- | --- |
| Membership and roles | `/f create`, `disband`, `open`, `invite`, `uninvite`, `invites`, `join`, `leave`, `kick`, `promote`, `demote`, `transfer`; ranked membership controls clan actions. |
| Identity and relations | `/f who`, `list`, `rename`, `displayname`, `discord`, `announcement`, `ally`, `enemy`, `neutral`, `focus`; announcements are shown to clan members on join. |
| Territory | `/f claim`, `unclaim`, `claims`, `map`, `tpclaim`, `power`, `fly`, `god`; claimed chunks have protection and a claims inventory/map. |
| Coordination | `/f chat`, `telllocation`, `friendlyfire`, `home`, `sethome`, `rally`, `nearby`; clan and alliance chat, one clan home, and rally locations. |
| Economy and progression | `/f bank`, `deposit`, `withdraw`, `chest`, `upgrades`, `buff`, `events`; personal banking, shared paginated clan chest, upgrades and buff menus, event objectives, and existing kill/score tracking with PvP death power loss. |
| Presentation and administration | Claim holograms, sounds, `/f melody`, and the administrative `/f delete`. |

MineClans already covered the clan, claims, rank, and chat basics common to FactionsUUID and SaberFactions-style servers. Named warps complement the single clan home, a public description complements the private announcement, and claim flags give moderators control beyond the existing friendly-fire setting. The leaderboard exposes the scores already used by placeholders, and invite expiry makes old invitations stop granting access. Dedicated wars, auto-claiming, offline protection, and a TNT bank are not included.

## New features

Each file below has an `enabled: true` switch. Changing a switch takes effect after a restart.

| Feature | Commands | Configuration |
| --- | --- | --- |
| Clan warps | `/f warp list`, `/f warp go <name>`, `/f warp set <name>`, `/f warp delete <name>`. Moderators and leaders manage up to 16 named warps in their claims. Members use the home teleport warmup and can only warp on the server where the warp was set, while the clan still owns the destination. | `warps.yml` |
| Public clan description | `/f description`, `/f description show [clan]`, `/f description set <text>`, `/f description clear`. Moderators and leaders can set up to 120 plain-text characters. Anyone can look up a clan by name. | `description.yml` |
| Claim flags | `/f claimflags` shows the settings. Moderators and leaders use `/f claimflags <pvp\|explosions\|mobs> <allow\|deny>` to change them for all their claims. Denials cover direct player/projectile PvP, explosion damage to blocks, or creature spawning. `allow` does not override other protections. | `claim-flags.yml` |
| Score leaderboard | `/f top [page]` shows ten clans per page, ranked by the existing weighted score, with kills shown alongside the score. | `leaderboard.yml` |
| Expiring invitations | `/f inviteexpiry` shows the configured lifetime. `/f invite`, `/f invites`, and `/f join` respect deadlines. Default: 1,440 minutes. Old invitations without deadlines remain valid; turning off the switch stops adding deadlines to new invitations without reviving expired ones. | `invite-expiry.yml` |

The SQL migrations run on startup. Existing SQLite and MySQL-family databases use the same schema changes; new command queries and writes run on the database executor.
