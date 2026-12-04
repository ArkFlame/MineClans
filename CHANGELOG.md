# Changelog

## Unreleased

### Added
- `/f roles` with no arguments opens a leader-only role permission grid. Rows are the roles (the leader row is fixed),
  columns are the configured permissions. Leaders click a cell to allow or deny it; other members see the grid
  read-only. Configured in `role-editor.yml`, which has an `enabled` switch; when it is off, `/f roles` prints the text
  list as before.
- `RolePermissionRules`: the pure rules behind the editor (who may edit, leader row lock, disbanded clans, unknown
  roles and permissions, reset, value toggle, viewer rank per clan).
- `features.roles.locked` and `features.roles.disbanded` messages, in `en`, `es` and `messages.yml`.
- `menus.role-editor.*` menu messages, in `en`, `es` and `messages.yml`.

### Fixed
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
  `FactionsClaimCommand.settleFill`. Both are covered by behavioural tests instead of a source scan. The async API kick
  keeps a source check, because it needs the Bukkit server.
- `RoleEditorMenu` reads the plugin through an injectable host, so its click wiring is tested with real Bukkit click
  events and proxy fakes. Server behaviour is unchanged.
