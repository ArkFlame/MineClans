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
