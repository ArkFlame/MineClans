package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.services.PreviewGate;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.services.UpgradesService;
import com.arkflame.mineclans.services.UpgradesService.Requirement;
import com.arkflame.mineclans.services.UpgradesService.Tier;
import com.arkflame.mineclans.utils.InventoryUtil;

/**
 * Clan upgrade shop: one icon per upgrade track. Only a plain click on an icon may start a purchase; the purchase
 * gate in {@link UpgradesService} stops a second attempt while the first is still running.
 *
 * <p>The menu reads the plugin through {@link Host}. The live server supplies {@link Host#live}; unit tests supply a
 * fake, so the click table runs without a running plugin.
 */
public final class UpgradesMenu extends Menu {
    private static final String BASE_PATH = "menus.upgrades.";
    private static final UpgradeType[] TYPES = {UpgradeType.MEMBER_CAP, UpgradeType.POWER_CAP,
            UpgradeType.CHEST_PAGES, UpgradeType.HOME_SLOTS};

    /** The power cap track is hidden while clan power is switched off. */
    private static UpgradeType[] visibleTypes() {
        if (com.arkflame.mineclans.models.Faction.powerEnabled()) {
            return TYPES;
        }
        return java.util.Arrays.stream(TYPES).filter(t -> t != UpgradeType.POWER_CAP).toArray(UpgradeType[]::new);
    }

    /** Everything the menu reads from or writes to the plugin. */
    interface Host {
        String text(Player who, String path);

        String title(Player viewer, Faction faction);

        int rows(int fallback);

        int number(String path, int fallback);

        Material material(String path, String fallback, String... legacy);

        short data(String path, short fallback);

        void send(Player who, String text);

        void playOpen(Player who);

        void playFail(Player who);

        boolean disbanded(UUID clan);

        /** The leader, or a bank-permitted member when the bank can pay. Checked again on every click. */
        boolean canPurchase(Faction faction, Player who);

        Tier nextTier(Faction faction, UpgradeType type);

        CompletableFuture<List<Requirement>> canUpgradeAsync(Faction faction, Player who, Tier tier);

        void upgrade(Faction faction, Player who, UpgradeType type, Tier tier, Runnable refresh);

        void runForEntity(Player who, Runnable task);

        /** True while the menu is the viewer's open inventory. A closed menu never receives a late value. */
        boolean isOpenFor(Player who, UpgradesMenu menu);

        void warn(String message);

        /** The server-backed host: every call goes to the live plugin, as the menu did before the seam. */
        static Host live(UpgradesService service) {
            return new LiveHost(service);
        }
    }

    private final Host host;
    private final Faction faction;
    private final Player viewer;
    private final PreviewGate previews = new PreviewGate();

    public UpgradesMenu(UpgradesService service, Faction faction, Player viewer) {
        this(viewer, faction, Host.live(service));
    }

    UpgradesMenu(Player viewer, Faction faction, Host host) {
        super(host.title(viewer, faction), host.rows(5));
        this.host = host;
        this.faction = faction;
        this.viewer = viewer;
        border();
        render(viewer);
        setItem(closeSlot(), closeButton());
        host.playOpen(viewer);
    }

    /** Shift, double, number-key, middle and drop clicks must not start a purchase, so only plain clicks act. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    private void border() {
        Material pane = host.material("border-material", "GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        short data = host.data("border-data", (short) 7);
        MenuItem filler = new MenuItem(pane, 1, data, " ");
        int rows = getSize() / 9;
        for (int slot = 0; slot < getSize(); slot++) {
            int row = slot / 9;
            int column = slot % 9;
            if (row == 0 || row == rows - 1 || column == 0 || column == 8) {
                setItem(slot, filler);
            }
        }
    }

    private int closeSlot() {
        return host.number("close-slot", UpgradesMenuLayout.closeSlot(getSize()));
    }

    private MenuItem closeButton() {
        Material material = host.material("close-material", "BARRIER");
        return new MenuItem(material, 1, (short) 0, host.text(viewer, BASE_PATH + "close.name"),
                host.text(viewer, BASE_PATH + "close.lore")) {
            @Override
            public void onClick(Player player, int slot) {
                player.closeInventory();
            }
        };
    }

    /**
     * Builds every icon at once. An icon whose requirements need a wallet balance shows a "checking" line first, and the
     * real lines replace it when the balance arrives on this viewer's thread. A newer render, or a closed menu, drops
     * the late value (see {@link PreviewGate}). Nothing here waits on the economy thread.
     */
    private void render(Player viewer) {
        long renderId = previews.beginRender();
        boolean leader = host.canPurchase(faction, viewer);
        UpgradeType[] types = visibleTypes();
        int[] slots = UpgradesMenuLayout.iconSlots(getSize(), types.length);
        for (int i = 0; i < types.length; i++) {
            UpgradeType type = types[i];
            int slot = slots[i];
            Tier tier = host.nextTier(faction, type);
            if (tier == null) {
                setItem(slot, icon(type, viewer, leader, null, null));
                continue;
            }
            CompletableFuture<List<Requirement>> pending = host.canUpgradeAsync(faction, viewer, tier);
            if (pending.isDone()) {
                setItem(slot, icon(type, viewer, leader, tier, pending.join()));
                continue;
            }
            setItem(slot, icon(type, viewer, leader, tier, null));
            previews.fill(renderId, pending, task -> host.runForEntity(viewer, task), () -> host.isOpenFor(viewer, this),
                    (requirements, error) -> {
                        if (error != null) {
                            host.warn("MineClans could not read the upgrade preview: " + error);
                            return;
                        }
                        setItem(slot, icon(type, viewer, leader, tier, requirements));
                    });
        }
    }

    /**
     * One upgrade icon. {@code tier} is null for max level. {@code requirements} is null while the balance is loading.
     */
    private MenuItem icon(UpgradeType type, Player viewer, boolean leader, Tier tier, List<Requirement> requirements) {
        List<String> lore = new ArrayList<>();
        lore.add(host.text(viewer, BASE_PATH + "level").replace("%level%",
                String.valueOf(faction.getUpgradeLevel(type))));
        if (tier == null) {
            lore.add(host.text(viewer, BASE_PATH + "max_level"));
        } else {
            String effect = type == UpgradeType.CHEST_PAGES
                    ? host.text(viewer, BASE_PATH + "next_effect.chest_pages").replace("%value%",
                            String.valueOf(tier.value))
                    : host.text(viewer, BASE_PATH + "next_effect." + type.key()).replace("%value%",
                            String.valueOf(tier.value));
            lore.add(host.text(viewer, BASE_PATH + "next_effect_line").replace("%effect%", effect));
            if (requirements == null) {
                lore.add(host.text(viewer, BASE_PATH + "requirement.checking"));
            } else {
                for (Requirement requirement : requirements) {
                    String key = requirement.passed ? BASE_PATH + "requirement.passed"
                            : BASE_PATH + "requirement.failed";
                    lore.add(host.text(viewer, key).replace("%requirement%",
                            requirement.localize(catalog -> host.text(viewer, catalog))));
                }
            }
            lore.add(leader ? host.text(viewer, BASE_PATH + "click") : host.text(viewer, BASE_PATH + "leader_only"));
        }
        Material material = host.material("icons." + type.key(), type.icon);
        return new MenuItem(material, 1, (short) 0, host.text(viewer, BASE_PATH + "icon." + type.key()), lore) {
            @Override
            public void onClick(Player player, int slot) {
                purchaseClick(player, type, tier);
            }
        };
    }

    /**
     * One plain click on an icon. The purchase rights are read again here, not from the render, so a menu opened before
     * a demotion or a disband cannot still buy. A purchase that is already running is refused by the clan's gate in the
     * service, so two quick clicks start one attempt.
     */
    private void purchaseClick(Player player, UpgradeType type, Tier tier) {
        if (host.disbanded(faction.getId()) || !host.canPurchase(faction, player)) {
            // Disbanded clan or lost role: the menu is stale, so close it instead of offering a purchase.
            host.send(player, host.text(player, "features.upgrades.leader-only"));
            player.closeInventory();
            return;
        }
        if (tier == null) {
            // Maximum level: say so, instead of a silent click.
            host.send(player, host.text(player, "features.upgrades.max-level"));
            host.playFail(player);
            return;
        }
        host.upgrade(faction, player, type, tier, () -> {
            if (host.isOpenFor(player, this)) {
                render(player);
            }
        });
    }

    public Faction getFaction() {
        return faction;
    }

    public Player getViewer() {
        return viewer;
    }

    /** The live server. Every call goes to the plugin singleton, exactly as the menu did before the seam existed. */
    private static final class LiveHost implements Host {
        private final UpgradesService service;
        private final MenuConfig config;

        LiveHost(UpgradesService service) {
            this.service = service;
            this.config = MenuConfig.load(MineClans.getInstance(), "upgrades");
        }

        @Override
        public String text(Player who, String path) {
            return MineClans.getInstance().getMessages(who).getText(path);
        }

        @Override
        public String title(Player viewer, Faction faction) {
            return MineClans.getInstance().getMessages(viewer).getText(BASE_PATH + "title",
                    "%faction%", faction.getDisplayName());
        }

        @Override
        public int rows(int fallback) {
            return config.rows(fallback);
        }

        @Override
        public int number(String path, int fallback) {
            return config.number(path, fallback);
        }

        @Override
        public Material material(String path, String fallback, String... legacy) {
            return config.material(path, fallback, legacy);
        }

        @Override
        public short data(String path, short fallback) {
            return config.data(path, fallback);
        }

        @Override
        public void send(Player who, String text) {
            who.sendMessage(text);
        }

        @Override
        public void playOpen(Player who) {
            MineClans.getInstance().getSounds().playMenuOpen(who);
        }

        @Override
        public void playFail(Player who) {
            MineClans.getInstance().getSounds().playUpgradeFail(who);
        }

        @Override
        public boolean disbanded(UUID clan) {
            return MineClans.getInstance().getDisbandTombstones().isDisbanded(clan);
        }

        @Override
        public boolean canPurchase(Faction faction, Player who) {
            return service.canPurchase(faction, who);
        }

        @Override
        public Tier nextTier(Faction faction, UpgradeType type) {
            return service.nextTier(faction, type);
        }

        @Override
        public CompletableFuture<List<Requirement>> canUpgradeAsync(Faction faction, Player who, Tier tier) {
            return service.canUpgradeAsync(faction, who, tier);
        }

        @Override
        public void upgrade(Faction faction, Player who, UpgradeType type, Tier tier, Runnable refresh) {
            service.upgrade(faction, who, type, tier, refresh);
        }

        @Override
        public void runForEntity(Player who, Runnable task) {
            MineClans.runForEntity(who, task);
        }

        @Override
        public boolean isOpenFor(Player who, UpgradesMenu menu) {
            return who.isOnline() && InventoryUtil.getTopInventory(who).getHolder() == menu;
        }

        @Override
        public void warn(String message) {
            MineClans.getInstance().getLogger().warning(message);
        }
    }
}
