package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.MenuConfig;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.LocationUtil;

/**
 * Several named clan homes managed from a dashboard menu. Homes live in the
 * generic per-clan feature storage (same table as warps); the number of
 * usable slots is {@code base-slots} from homes.yml plus the HOME_SLOTS upgrade.
 */
public final class HomesFeature extends FeatureCommand {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,16}");
    /** Dashboard layout: homes on row 2, set buttons below them. */
    static final int[] HOME_SLOTS = {10, 11, 12, 13, 14, 15, 16};
    static final int MAX_SLOTS = HOME_SLOTS.length;
    private static final String PATH = "homes.menu.";

    /** Last click type per viewer, filled before MenuListener runs so items can tell left from right. */
    private static final Map<UUID, ClickType> LAST_CLICK = new ConcurrentHashMap<>();
    /** Per-player home teleport cooldown expiry (epoch millis), set on successful arrival. */
    private static final Map<UUID, Long> COOLDOWN_UNTIL = new ConcurrentHashMap<>();

    public HomesFeature(MineClans plugin) {
        super(plugin, "home", "homes");
    }

    static String normalize(String name) {
        return name != null && NAME.matcher(name).matches() ? name.toLowerCase(Locale.ROOT) : null;
    }

    /** Pure slot maths: base slots plus the upgrade effect, clamped to what the dashboard can show. */
    static int totalSlots(int base, int upgradeEffect, int configuredMax) {
        long total = (long) Math.max(0, base) + Math.max(0, upgradeEffect);
        int cap = Math.max(1, Math.min(MAX_SLOTS, configuredMax));
        return (int) Math.max(1, Math.min(cap, total));
    }

    /** Lowest free auto name home1, home2, ... for the dashboard set button. */
    static String nextName(java.util.Collection<String> used) {
        for (int i = 1; i <= MAX_SLOTS + used.size() + 1; i++) {
            String candidate = "home" + i;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        return "home";
    }

    /** Usable home slots for a clan: homes.yml base plus the HOME_SLOTS upgrade, capped. */
    public static int slotsFor(MineClans plugin, Faction faction) {
        int base = plugin.getConfigService().getInt("homes", "base-slots", 1);
        int max = plugin.getConfigService().getInt("homes", "max-slots", MAX_SLOTS);
        int bonus = plugin.getUpgradesService() == null ? 0
                : plugin.getUpgradesService().effect(faction, UpgradeType.HOME_SLOTS);
        return totalSlots(base, bonus, max);
    }

    private int slots(Faction faction) {
        return slotsFor(plugin, faction);
    }

    private boolean owns(UUID faction, LocationData location) {
        if (!plugin.getConfigService().isEnabled("claims")) {
            return true;
        }
        ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(location);
        return claim != null && faction.equals(claim.getFactionId());
    }

    private boolean allowed(Faction faction, Player player, String action) {
        return !plugin.getConfigService().isEnabled("roles")
                || plugin.getRolesService().allows(faction, member(player).getRank(), action);
    }

    private boolean stillMember(Player player, UUID id) {
        FactionPlayer current = member(player);
        Faction faction = current == null ? null : current.getFaction();
        return faction != null && id.equals(faction.getId());
    }

    @Override
    public void execute(Player player, String[] args) {
        String action = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "menu":
            case "list":
                openMenu(player);
                return;
            case "set":
                set(player, args.length > 1 ? args[1] : null);
                return;
            case "delete":
            case "del":
                delete(player, args.length > 1 ? args[1] : null);
                return;
            case "go":
            case "tp":
                go(player, args.length > 1 ? args[1] : null);
                return;
            default:
                go(player, args[0]);
        }
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("menu", "set", "delete", "go");
        }
        return Collections.emptyList();
    }

    public void openMenu(Player player) {
        Faction own = faction(player, false);
        if (own == null) {
            return;
        }
        UUID id = own.getId();
        final LocationData legacy = own.getHome();
        guardedWrite(player, id, () -> {
            Map<String, String> stored = new java.util.LinkedHashMap<>();
            boolean usable = legacy != null && legacy.getWorldName().indexOf(',') < 0
                    && legacy.getServerName().indexOf(',') < 0;
            try {
                stored.putAll(dao().getFeatures(id, feature));
                if (stored.isEmpty() && usable) {
                    String value = LocationUtil.locationDataToString(legacy);
                    dao().setFeature(id, feature, "home", value);
                    stored.put("home", value);
                }
            } catch (RuntimeException error) {
                // Home storage failed: still open the dashboard with the clan's own home so /home keeps working.
                plugin.getLogger().log(java.util.logging.Level.WARNING,
                        "MineClans home storage failed; showing the clan home only", error);
                stored.clear();
                if (usable) {
                    stored.put("home", LocationUtil.locationDataToString(legacy));
                }
            }
            return stored;
        }, homes -> {
            if (stillMember(player, id)) {
                new HomesMenu(this, own, player, homes).openInventory(player);
            }
        });
    }

    void set(Player player, String requested) {
        Faction own = faction(player, false);
        if (own == null) {
            return;
        }
        if (!allowed(own, player, "sethome")) {
            send(player, "homes.no-permission");
            return;
        }
        String name = requested == null ? null : normalize(requested);
        if (requested != null && name == null) {
            send(player, "homes.invalid");
            return;
        }
        LocationData location = new LocationData(player.getLocation(), MineClans.getServerId());
        if (!owns(own.getId(), location) || location.getWorldName().indexOf(',') >= 0
                || location.getServerName().indexOf(',') >= 0) {
            send(player, "homes.own-land");
            return;
        }
        UUID id = own.getId();
        int limit = slots(own);
        String value = LocationUtil.locationDataToString(location);
        guardedWrite(player, id, () -> {
            Map<String, String> homes = dao().getFeatures(id, feature);
            String key = name == null ? nextName(homes.keySet()) : name;
            if (!homes.containsKey(key) && homes.size() >= limit) {
                return null;
            }
            dao().setFeature(id, feature, key, value);
            return key;
        }, saved -> {
            if (saved == null) {
                send(player, "homes.limit", "%slots%", Integer.toString(limit));
            } else {
                MineClans.getInstance().getSounds().playMenuClick(player);
                send(player, "homes.saved", "%home%", saved);
            }
        });
    }

    void delete(Player player, String requested) {
        Faction own = faction(player, false);
        String key = normalize(requested);
        if (own == null) {
            return;
        }
        if (key == null) {
            send(player, "homes.usage");
            return;
        }
        if (!allowed(own, player, "sethome")) {
            send(player, "homes.no-permission");
            return;
        }
        UUID id = own.getId();
        guardedWrite(player, id, () -> dao().setFeature(id, feature, key, null),
                removed -> send(player, removed ? "homes.deleted" : "homes.missing", "%home%", key));
    }

    void go(Player player, String requested) {
        Faction own = faction(player, false);
        String key = normalize(requested);
        if (own == null) {
            return;
        }
        if (key == null) {
            send(player, "homes.usage");
            return;
        }
        UUID id = own.getId();
        query(player, () -> dao().getFeatures(id, feature).get(key), value -> {
            if (!stillMember(player, id)) {
                return;
            }
            teleport(player, id, key, value);
        });
    }

    void teleport(Player player, UUID id, String key, String value) {
        LocationData data = value == null ? null : LocationUtil.parseLocationData(value);
        if (data == null) {
            send(player, "homes.missing", "%home%", key);
            return;
        }
        if (!MineClans.getServerId().equals(data.getServerName()) || !owns(id, data)) {
            send(player, "homes.unavailable", "%home%", key);
            return;
        }
        int cooldown = plugin.getConfigService().getInt("homes", "teleport-cooldown", 0);
        long now = System.currentTimeMillis();
        if (cooldown > 0) {
            long remainingMillis = cooldownRemainingMillis(player.getUniqueId(), now);
            if (remainingMillis > 0) {
                send(player, "homes.cooldown", "%seconds%", Long.toString((remainingMillis + 999L) / 1000L));
                return;
            }
        }
        int warmup = plugin.getCfg().getInt("home.warmup", 10);
        send(player, "homes.warmup", "%seconds%", Integer.toString(warmup));
        plugin.getTeleportScheduler().scheduleAction(player, warmup,
                () -> query(player, () -> value.equals(dao().getFeatures(id, feature).get(key)), unchanged -> {
                    if (!unchanged || !stillMember(player, id)) {
                        send(player, "homes.unavailable", "%home%", key);
                        return;
                    }
                    Location destination = data.getLocation();
                    MineClans.teleport(player, destination).whenComplete((arrived, error) -> {
                        boolean ok = error == null && Boolean.TRUE.equals(arrived);
                        if (ok && cooldown > 0) {
                            startCooldown(player.getUniqueId(), cooldown);
                        }
                        MineClans.runForEntity(player, () -> send(player,
                                ok ? "homes.arrived" : "homes.unavailable", "%home%", key));
                    });
                }));
    }

    /** Milliseconds left on the player's home teleport cooldown at {@code now}; 0 when none. */
    static long cooldownRemainingMillis(UUID player, long now) {
        Long until = COOLDOWN_UNTIL.get(player);
        if (until == null) {
            return 0L;
        }
        if (until <= now) {
            forgetExpiredCooldown(player, now);
            return 0L;
        }
        return until - now;
    }

    /**
     * Drops the player's cooldown entry when it has already expired at {@code now}. A live cooldown is kept, so a
     * player who quits and rejoins cannot skip the rest of it. Called on quit, so the map only holds players whose
     * cooldown is still running or who have not quit since it expired.
     */
    static void forgetExpiredCooldown(UUID player, long now) {
        COOLDOWN_UNTIL.computeIfPresent(player, (id, until) -> until <= now ? null : until);
    }

    /** Number of tracked cooldown entries; for tests that check the map stays bounded. */
    static int cooldownEntries() {
        return COOLDOWN_UNTIL.size();
    }

    /** Starts the home teleport cooldown and drops expired entries so the map stays small. */
    static void startCooldown(UUID player, int seconds) {
        startCooldown(player, seconds, System.currentTimeMillis());
    }

    /** Clock-injected form of {@link #startCooldown(UUID, int)} so tests can pin the start time. */
    static void startCooldown(UUID player, int seconds, long now) {
        COOLDOWN_UNTIL.values().removeIf(expiry -> expiry <= now);
        COOLDOWN_UNTIL.put(player, now + seconds * 1000L);
    }

    /** Records the click type of the viewer before MenuListener dispatches to the item. */
    public static final class ClickTracker implements Listener {
        @EventHandler(priority = EventPriority.LOWEST)
        public void onClick(InventoryClickEvent event) {
            if (event.getInventory().getHolder() instanceof HomesMenu) {
                LAST_CLICK.put(event.getWhoClicked().getUniqueId(), event.getClick());
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            LAST_CLICK.remove(event.getPlayer().getUniqueId());
            forgetExpiredCooldown(event.getPlayer().getUniqueId(), System.currentTimeMillis());
        }
    }

    /** The "Homes Dashboard" inventory. */
    public static final class HomesMenu extends Menu {
        private final HomesFeature feature;
        private final Faction faction;
        private final MenuConfig config;
        private String pendingDelete;

        HomesMenu(HomesFeature feature, Faction faction, Player viewer, Map<String, String> homes) {
            super(MineClans.getInstance().getMessages(viewer).getText(PATH + "title"),
                    MenuConfig.load(MineClans.getInstance(), "homes").rows(4));
            this.feature = feature;
            this.faction = faction;
            this.config = MenuConfig.load(MineClans.getInstance(), "homes");
            render(viewer, homes);
            MineClans.getInstance().getSounds().playMenuOpen(viewer);
        }

        private String text(Player viewer, String key, String... replacements) {
            return MineClans.getInstance().getMessages(viewer).getText(PATH + key, replacements);
        }

        private void render(Player viewer, Map<String, String> homes) {
            Material pane = config.material("border-material", "GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
            short data = config.data("border-data", (short) 7);
            MenuItem filler = new MenuItem(pane, 1, data, " ");
            for (int slot = 0; slot < getSize(); slot++) {
                setItem(slot, filler);
            }
            int unlocked = feature.slots(faction);
            List<String> names = new ArrayList<>(homes.keySet());
            Material bed = config.material("home-material", "RED_BED", "BED");
            Material set = config.material("set-material", "RED_DYE", "INK_SACK");
            Material locked = config.material("locked-material", "GRAY_DYE", "INK_SACK");
            Material banner = config.material("banner-material", "BLUE_BANNER", "BANNER");
            for (int i = 0; i < MAX_SLOTS; i++) {
                int homeSlot = HOME_SLOTS[i];
                int buttonSlot = HomesMenuLayout.buttonSlot(homeSlot);
                HomesMenuLayout.Cell cell = HomesMenuLayout.cellFor(i, names.size(), unlocked);
                if (cell == HomesMenuLayout.Cell.HOME) {
                    setItem(homeSlot, homeItem(viewer, bed, names.get(i), homes.get(names.get(i)), homes));
                    setItem(buttonSlot, filler);
                } else if (cell == HomesMenuLayout.Cell.SET) {
                    setItem(homeSlot, filler);
                    setItem(buttonSlot, new MenuItem(set, 1, (short) 1, text(viewer, "set.name"),
                            text(viewer, "set.lore")) {
                        @Override
                        public void onClick(Player player, int slot) {
                            player.closeInventory();
                            feature.set(player, null);
                        }
                    });
                } else {
                    setItem(homeSlot, filler);
                    setItem(buttonSlot, new MenuItem(locked, 1, (short) 8, text(viewer, "locked.name"),
                            text(viewer, "locked.lore")) {
                        @Override
                        public void onClick(Player player, int slot) {
                            MineClans.getInstance().getSounds().playUpgradeFail(player);
                        }
                    });
                }
            }
            setItem(4, new MenuItem(banner, 1, (short) 0,
                    text(viewer, "info.name", "%faction%", faction.getDisplayName()),
                    text(viewer, "info.lore", "%used%", Integer.toString(names.size()),
                            "%slots%", Integer.toString(unlocked)).split("\n")));
            setItem(config.number("close-slot", 31), new MenuItem(
                    config.material("close-material", "BARRIER"), 1, (short) 0,
                    text(viewer, "close.name"), text(viewer, "close.lore")) {
                @Override
                public void onClick(Player player, int slot) {
                    player.closeInventory();
                }
            });
        }

        private MenuItem homeItem(Player viewer, Material bed, String name, String value,
                Map<String, String> homes) {
            LocationData data = LocationUtil.parseLocationData(value);
            String where = data == null ? "?" : data.getWorldName() + " " + (int) data.getX() + ", "
                    + (int) data.getY() + ", " + (int) data.getZ();
            boolean confirming = name.equals(pendingDelete);
            List<String> lore = new ArrayList<>();
            lore.add(text(viewer, "home.location", "%location%", where));
            lore.add(text(viewer, confirming ? "home.confirm" : "home.click"));
            Material material = confirming
                    ? config.material("confirm-material", "BARRIER") : bed;
            return new MenuItem(material, 1, (short) 0, text(viewer, "home.name", "%home%", name), lore) {
                @Override
                public void onClick(Player player, int slot) {
                    ClickType click = LAST_CLICK.getOrDefault(player.getUniqueId(), ClickType.LEFT);
                    if (click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT) {
                        if (!name.equals(pendingDelete)) {
                            pendingDelete = name;
                            render(player, homes);
                            return;
                        }
                        player.closeInventory();
                        feature.delete(player, name);
                        return;
                    }
                    player.closeInventory();
                    feature.teleport(player, faction.getId(), name, value);
                }
            };
        }
    }
}
