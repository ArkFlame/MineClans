# MineClans operations

For server owners and admins. It covers upgrading the jar safely, how config files
merge on start and reload, backups, the MySQL and SQLite choice, Redis across
servers, and the log lines to look for when something is wrong. The settings
themselves are listed in the README "Configuration files" table.

## Before you change anything

1. Stop the server, or run `/mineclans reload` only for changes you know are
   reloadable. Restart-only settings are listed in the README.
2. Back up the data (see [Backups](#backups)).
3. Read the new release notes. A new version may add migrations that create tables
   on first start, and those cannot be undone by replacing the jar.

## Upgrading safely

MineClans works in three layers on each start: the jar is loaded, config files are
merged with new keys, and database migrations run. Each is safe to repeat, but the
database changes are one-way.

1. Stop the server.
2. Back up the plugin folder `plugins/MineClans/` and the database (see Backups).
3. Replace `MineClans.jar` in `plugins/`. Do not keep two MineClans jars.
4. Start the server and watch the console for the lines in the table below.
5. Run `/f help` as a player and `/f reload` as an admin, and check that the
   features you use still answer.

Downgrading is not supported once a new migration has run. Restore the backup taken
in step 2 and run the older jar against it.

What to look for in the startup log:

| Log line | Meaning |
| --- | --- |
| `MineClans config: <file>: added N new key(s): ...` | The upgrade added keys to that feature file. Read them once, then adjust values if you want. |
| `MineClans config: <file> has no block-style parent for new key(s), add them by hand: ...` | A new key sits under a parent written inline (for example `limits: {}`). Add the key yourself. |
| `MineClans config: <file> was not upgraded with new keys: ...` | The merge failed and the file was left as it was. The plugin still runs on defaults for that file. Fix the YAML and reload. |
| `MineClans config: ...` (warning with the key) | A value is invalid. The bundled default is used in memory. The file on disk keeps your value. |
| `MineClans feature enabled: <name>` | One line per enabled feature. |
| `MineClans self-check: N feature(s) enabled, M config warning(s)` | Summary. Any warnings are listed above it. |
| `Migration failed: <id>` (severe) | A migration stopped. See [Migration problems](#migration-problems). |

## How config files merge

Each feature file (`<feature>.yml`) is compared with the copy bundled in the jar,
on every start and every reload:

- Keys that the bundled file has and your file lacks are added with their comments,
  under the section they belong to. Your values are never changed, even when they
  differ from the defaults.
- A file is only written when something was added. A file that is already complete
  is not touched.
- Deleting a key does not stay deleted. The next start adds it back. To turn a
  setting off, set its value (for example `enabled: false`), not remove it.
- `custom-events` (in `events.yml`) and `custom-buffs` (in `buffs.yml`) are the only
  exception. Those example collections are never added back, so you can remove them.
- The merge is text-based. Comments and layout are kept. A file that cannot be
  merged is reported and left alone.
- A legacy single `config.yml` is migrated once, into the feature files. The old file
  is renamed to `config.yml.bak`. Keep that file for reference; its presence stops
  the migration from running again, so a `config.yml` you create later is ignored
  while that `.bak` exists.

`/f reload` runs the same merge and re-reads every feature file. Settings in the
restart-only list (database and Redis connection values) keep their running value.
The reload reply and the log name each restart-only key whose value changed.

## Backups

MineClans does not take database backups on its own. The plugin writes a few backup
tables during some migrations, but those are not a backup strategy. Back up the
following regularly:

| What | Where | How |
| --- | --- | --- |
| Config and feature files | `plugins/MineClans/*.yml`, `lang/` | Copy the folder. Small, so keep a copy per release. |
| SQLite database | `plugins/MineClans/mineclans.db` (or `database.sqlite.file`) | Stop the server, then copy the file. Do not copy it while the server is writing. |
| MySQL database | The `database.mysql.database` schema | `mysqldump --single-transaction <database> > backup.sql`. Include the tables that start with `database.table-prefix` (default `mineclans_`). |
| Migration backup tables | `<prefix>_players__mc_backup_20260614` (MySQL only) | Kept by the migration. Check the data, then drop the table yourself when you no longer need it. MineClans never drops it. |

Test a restore on a copy before you need it. Restoring the database and the config
folder from the same moment avoids mismatches between files and rows.

## MySQL and SQLite

`database.yml` picks one backend with `type`:

- **SQLITE** (default). One file per server, `sqlite.file` (default `mineclans.db`),
  relative to the plugin folder. Suitable for one server. Clans are not shared with
  other servers, because each server has its own file.
- **MYSQL**. One shared database for every server that should see the same clans.
  Set `mysql.host`, `port`, `database`, `username`, `password`, `use-ssl` and
  `pool-size`. `url` is an optional full JDBC URL that overrides the host, port,
  database and TLS fields. The database user needs rights to create, rename and alter
  tables and to read and write rows in them.

`shutdown-wait-seconds` (default 10) bounds how long a stop waits for queued database
writes. Playtime, bank and progress state is flushed before that wait starts. If writes are
still queued when it expires, the server logs how many were dropped and then closes the pool.

Notes:

- Changing `type`, `table-prefix`, `sqlite.file` or any `mysql.*` value needs a
  restart. It does not switch databases on a live server.
- Changing the backend does not copy data. Moving from SQLite to MySQL is a manual
  export and import, so plan it as a migration project.
- Every table name starts with `table-prefix` (default `mineclans`). Two MineClans
  installs on one MySQL database need different prefixes. The prefix can only use
  letters, digits and underscores, must start with a letter, and is at most 32
  characters.
- A MySQL `players` table created by an old version stores `player_id` as text. The
  upgrade rebuilds it as `CHAR(36)` and keeps the old table as
  `<prefix>_players__mc_backup_20260614`. The step checks the row counts first. If
  they differ, it stops, logs `Row count mismatch in migration`, and leaves the
  original table in place. Do not retry until you have checked the data.
- Keep `pool-size` modest. Each server uses its own pool, so the total connections
  to MySQL are the sum over all servers.

## Redis and cross-server behaviour

Redis is optional. With `redis.yml` `enabled: false` the plugin logs
`Redis is disabled in the configuration file. Buffs and locations wont synchronize.`
and does not connect.

When it is on:

- Every server subscribes to one channel (`redis.channel`, default `mineclansUpdates`)
  and publishes clan updates to it: membership, ranks, relations, bank, homes,
  claims, chat, buffs and announcements.
- A message carries the sending server's random instance id. A server skips its own
  messages, so it does not apply its own updates twice.
- Publishing happens on one background thread with a queue of 1024 messages. If the
  queue is full the update is dropped with a warning. Subscribing reconnects every
  second after a failure.
- Redis messages are not stored. A server that is offline or disconnected misses the
  updates sent meanwhile. Its in-memory caches catch up as data is read from the
  database, and a restart reloads everything from the database.
- The database is the record of truth. Every server that shares clans must use the
  same MySQL database (see above). Redis only keeps running caches in step.
- With `general.yml` `cross-server-homes: true`, a home remembers the server it was
  set on. Whether a player can be sent there from another server depends on your
  proxy setup, because MineClans uses `BungeeUtil` for server switches.
- Claim updates sent over Redis include a server name, so the other servers know
  which server a claim update came from.

Changes to `redis.yml` (host, port, SSL, channel, auth) apply after a restart.

## Troubleshooting

| Symptom | Likely cause | What to do |
| --- | --- | --- |
| Console: `WARNING: This method should not be called from the main thread.` with a stack trace | Some code ran SQL on the server thread. The query still ran. | Note the stack trace and report it. Do not ignore it, it causes lag spikes. |
| Console: `Cannot connect to Redis. Please check your configuration files.` (severe, repeated) | Wrong host, port, SSL or auth, or Redis is down. | Test the host and port from the server. Check `redis.yml`. The plugin retries every second and keeps running without sync. |
| Console: `MineClans Redis publisher queue is full; an update was skipped.` | Redis is slow or down and updates are piling up. | Fix Redis. Restart the server if other servers look out of date. |
| Console: `Could not publish a MineClans Redis update.` | A publish failed while Redis was reachable or not. | Check Redis and the network. |
| Console: `Could not dispatch <Event>` | A listener in another plugin threw an exception. | Look at the stack trace; the event's owner is the cause. |
| Console: `Migration tables already exist for ... Manual intervention required.` | A shadow or backup table from an earlier attempt exists. | Check the tables by hand, decide which copy is right, then remove or rename the extra table. Restart. |
| Console: `Row count mismatch in migration: source=... shadow=...` | The copy did not match the source. Nothing was renamed. | Check the source table, then fix the cause (usually a write during the copy). Restart with the server stopped. |
| Console: `Migration failed: <id>` | A SQL error during the step. | Read the message, restore from backup if the table is partly changed, and report the id. |
| `Invalid database type '...'` when the database starts | `database.type` is not `SQLITE` or `MYSQL`. | Fix the value in `database.yml` and restart. |
| `Invalid table prefix` on start | `table-prefix` does not match the allowed pattern. | Use letters, digits and underscores, starting with a letter. |
| `Missing bundled configuration: <file>` | The jar is incomplete or was built without a resource. | Reinstall the jar. |
| `/f <feature>` answers with the "feature disabled" message | The feature's `enabled:` is `false`. | Set `enabled: true` and `/f reload`, or leave it off. |
| `/f reload` says a setting needs a restart | The key is restart-only. | Restart the server. |
| Placeholders such as `%factions_homes_count%` are empty | They load from the database in the background. The first request returns empty. | Normal on the first request. Re-check after a second. |
| Claim holograms or glow missing | The backend plugin is missing (DecentHolograms, FancyHolograms, PacketEvents). | Install one, or accept that the feature is off. |
| Players see stale clan data across servers | Redis is off or disconnected, or the servers use different databases. | Check the Redis log lines above and the shared database settings. |
| An action seems to be lost | It was refused before it was written, or it was rolled back. Audit entries are only written after success. | Check `/f audit` to confirm what was recorded. |
| `features.disabled` or "no clan" messages in a language you did not set | The player's language is auto-detected. | Set `/f lang <code>` or change `language.yml`. |

If a problem is not on this list, collect the lines around the first `severe` or
`warning` entry from `MineClans` and the server version, then report it with the
steps that reproduce it. Do not paste your database password or Redis credentials.

## Related pages

- [README.md](../README.md): features, commands, permissions, and the configuration table.
- [ARCHITECTURE.md](ARCHITECTURE.md): developer view of threads, configs and migrations.
- [PERFORMANCE.md](PERFORMANCE.md): performance notes.
