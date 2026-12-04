package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.utils.NumberUtil;
import com.arkflame.mineclans.utils.Paginator;

/**
 * Paged, symmetric member list for one clan. Rows and slots are configured in
 * menus.yml; names, lore and status text come from the language catalogs.
 *
 * <p>The menu reads the plugin through {@link Host}. The live server supplies {@link Host#live}; unit tests supply a
 * fake, so the page-turn and close clicks run without a running plugin.
 */
public final class MembersMenu extends Menu {
    private static final String BASE_PATH = "menus.members.";

    /** Everything the menu reads from the plugin and the server. */
    interface Host {
        String text(Player who, String path);

        List<String> lines(Player who, String path);

        String title(Player viewer, Faction faction);

        int rows(int fallback);

        int number(String path, int fallback);

        Material material(String path, String fallback, String... legacy);

        short data(String path, short fallback);

        void playOpen(Player viewer);

        /** The online player with this id, or null. */
        Player online(UUID memberId);

        /** The name already cached for this member, or null. Never fetches a profile. */
        String cachedName(UUID memberId);

        /** The cached profile for this member, or null. */
        FactionPlayer profile(UUID memberId);

        boolean disbanded(UUID clan);

        /** The server-backed host: every call goes to the live plugin, as the menu did before the seam. */
        static Host live() {
            return new LiveHost();
        }
    }

    private final Player viewer;
    private final Faction faction;
    private final Host host;
    private final int entriesPerPage;
    private final int[] entrySlots;
    private final int previousSlot;
    private final int nextSlot;
    private final int pageSlot;
    private final int closeSlot;
    private final List<UUID> members;
    private final Paginator<UUID> paginator;
    private int page;

    public MembersMenu(Player viewer, Faction faction) {
        this(viewer, faction, Host.live());
    }

    MembersMenu(Player viewer, Faction faction, Host host) {
        super(host.title(viewer, faction), host.rows(6));
        this.viewer = viewer;
        this.faction = faction;
        this.host = host;
        this.entriesPerPage = Math.max(1, host.number("entries-per-page", 28));
        this.entrySlots = innerSlots(getSize() / 9, entriesPerPage);
        this.previousSlot = host.number("previous-page-slot", (getSize() / 9 - 1) * 9 + 3);
        this.nextSlot = host.number("next-page-slot", (getSize() / 9 - 1) * 9 + 5);
        this.pageSlot = host.number("page-slot", (getSize() / 9 - 1) * 9 + 4);
        this.closeSlot = host.number("close-slot", getSize() - 1);
        this.members = new ArrayList<>(faction.getMembers());
        this.paginator = new Paginator<>(members, entriesPerPage);
        this.page = 1;
        render();
        host.playOpen(viewer);
    }

    /** Only a plain click turns a page or closes; shift, double, middle and drop clicks do nothing. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    private static int[] innerSlots(int rows, int count) {
        List<Integer> slots = new ArrayList<>();
        for (int row = 1; row < rows - 1 && slots.size() < count; row++) {
            for (int column = 1; column < 8 && slots.size() < count; column++) {
                slots.add(row * 9 + column);
            }
        }
        int[] result = new int[slots.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = slots.get(i);
        }
        return result;
    }

    private int totalPages() {
        return Math.max(1, paginator.getTotalPages());
    }

    private void render() {
        border();

        int slotIndex = 0;
        for (UUID member : paginator.getPage(page)) {
            if (slotIndex >= entrySlots.length) {
                break;
            }
            setItem(entrySlots[slotIndex++], entry(member));
        }

        int pages = totalPages();
        if (page > 1) {
            setItem(previousSlot, navigation(host.material("previous-material", "ARROW"),
                    host.text(viewer, BASE_PATH + "previous_page"), -1));
        }
        if (page < pages) {
            setItem(nextSlot, navigation(host.material("next-material", "ARROW"),
                    host.text(viewer, BASE_PATH + "next_page"), 1));
        }
        if (pageSlot >= 0 && pageSlot < getSize()) {
            setItem(pageSlot, navigation(host.material("page-material", "PAPER"),
                    host.text(viewer, BASE_PATH + "page_info")
                            .replace("%page%", String.valueOf(page))
                            .replace("%max_page%", String.valueOf(pages)), 0));
        }
        setItem(closeSlot, new MenuItem(host.material("close-material", "BARRIER"), 1, (short) 0,
                host.text(viewer, BASE_PATH + "close")) {
            @Override
            public void onClick(Player player, int slot) {
                player.closeInventory();
            }
        });
    }

    private void border() {
        Material pane = host.material("border-material", "CYAN_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        short data = host.data("border-data", (short) 3);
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

    private MenuItem entry(UUID memberId) {
        Player online = host.online(memberId);
        String cached = host.cachedName(memberId);
        String name = displayName(online == null ? null : online.getName(), cached, memberId);
        Rank rank = faction.getRank(memberId);
        FactionPlayer profile = host.profile(memberId);
        String status = host.text(viewer, BASE_PATH + "status."
                + (online != null && online.isOnline() ? "online" : "offline"));

        List<String> lore = new ArrayList<>();
        for (String line : host.lines(viewer, BASE_PATH + "entry.lore")) {
            lore.add(line.replace("%rank%", rank == null ? "" : rank.name())
                    .replace("%status%", status)
                    .replace("%power%", profile == null ? "0" : NumberUtil.formatPower((int) profile.getPower()))
                    .replace("%kills%", profile == null ? "0" : String.valueOf(profile.getKills()))
                    .replace("%deaths%", profile == null ? "0" : String.valueOf(profile.getDeaths())));
        }

        Material material = host.material("member-material", "PLAYER_HEAD", "SKULL_ITEM");
        MenuItem item = new MenuItem(material, 1, host.data("member-data", (short) 0),
                host.text(viewer, BASE_PATH + "entry.name").replace("%player%", name), lore);
        applyOwner(item, online, cached);
        return item;
    }

    /** Who the skull is set to. Pure. */
    enum OwnerSource { ONLINE, CACHED_NAME, NONE }

    /**
     * Picks the skull owner source. An online member is the live player; an offline member is used only by the name
     * already cached. Any other UUID leaves a plain skull: Bukkit.getOfflinePlayer(UUID) can start a profile fetch on
     * Paper, and this menu is built on the viewer's thread. Pure.
     */
    static OwnerSource ownerSource(boolean online, String cachedName) {
        if (online) {
            return OwnerSource.ONLINE;
        }
        return cachedName != null && !cachedName.isEmpty() ? OwnerSource.CACHED_NAME : OwnerSource.NONE;
    }

    /** Pure choice of the label: live name first, then the cached record, then a short UUID. */
    static String displayName(String liveName, String cachedName, UUID id) {
        if (liveName != null) {
            return liveName;
        }
        if (cachedName != null) {
            return cachedName;
        }
        return id.toString().substring(0, 8);
    }

    /**
     * Sets the skull owner across 1.8 to modern Bukkit without hard linking. Online members get the live player
     * (1.12+ setOwningPlayer, else the legacy name setter); cached offline names use the name setter only; any other
     * member keeps a plain skull and makes no Bukkit profile call.
     */
    private static void applyOwner(ItemStack item, Player online, String cachedName) {
        OwnerSource source = ownerSource(online != null, cachedName);
        if (source == OwnerSource.NONE) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof SkullMeta)) {
            return;
        }
        SkullMeta skull = (SkullMeta) meta;
        boolean set = source == OwnerSource.ONLINE
                ? setOwningPlayer(skull, online) || setOwnerName(skull, online.getName())
                : setOwnerName(skull, cachedName);
        if (set) {
            item.setItemMeta(skull);
        }
    }

    private static boolean setOwningPlayer(SkullMeta skull, OfflinePlayer owner) {
        try {
            SkullMeta.class.getMethod("setOwningPlayer", OfflinePlayer.class).invoke(skull, owner);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError missing) {
            return false;
        }
    }

    private static boolean setOwnerName(SkullMeta skull, String name) {
        try {
            SkullMeta.class.getMethod("setOwner", String.class).invoke(skull, name);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError missing) {
            return false;
        }
    }

    private MenuItem navigation(Material material, String name, int step) {
        return new MenuItem(material, 1, (short) 0, name) {
            @Override
            public void onClick(Player player, int slot) {
                if (host.disbanded(faction.getId())) {
                    // The clan is gone: close the stale list instead of paging through it.
                    player.closeInventory();
                    return;
                }
                page = Math.max(1, Math.min(totalPages(), page + step));
                refresh();
            }
        };
    }

    /** Clears every slot this page owns, arrows included, so an arrow that no longer applies is not left behind. */
    private void refresh() {
        for (int slot : entrySlots) {
            removeItem(slot);
        }
        removeItem(previousSlot);
        removeItem(nextSlot);
        removeItem(pageSlot);
        render();
        viewer.openInventory(getInventory());
    }

    public int getPage() {
        return page;
    }

    public int getTotalPages() {
        return totalPages();
    }

    /** Returns true when the click was consumed by page navigation. */
    public boolean handleClick(int slot) {
        if (slot == previousSlot && page > 1) {
            page--;
            refresh();
            return true;
        }
        if (slot == nextSlot && page < totalPages()) {
            page++;
            refresh();
            return true;
        }
        return false;
    }

    public Collection<UUID> getMembers() {
        return members;
    }

    /** The server-backed host. */
    private static final class LiveHost implements Host {
        private final MenuConfig config = MenuConfig.load(MineClans.getInstance(), "members");

        @Override
        public String text(Player who, String path) {
            return MineClans.getInstance().getMessages(who).getText(path);
        }

        @Override
        public List<String> lines(Player who, String path) {
            return MineClans.getInstance().getMessages(who).getStringList(path);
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
        public void playOpen(Player viewer) {
            MineClans.getInstance().getSounds().playMenuOpen(viewer);
        }

        @Override
        public Player online(UUID memberId) {
            return Bukkit.getPlayer(memberId);
        }

        @Override
        public String cachedName(UUID memberId) {
            return MineClans.getInstance().getFactionPlayerManager().cachedName(memberId);
        }

        @Override
        public FactionPlayer profile(UUID memberId) {
            return MineClans.getInstance().getFactionPlayerManager().getIfCached(memberId);
        }

        @Override
        public boolean disbanded(UUID clan) {
            return MineClans.getInstance().getDisbandTombstones().isDisbanded(clan);
        }
    }
}
