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
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.utils.NumberUtil;
import com.arkflame.mineclans.utils.Paginator;

/**
 * Paged, symmetric member list for one clan. Rows and slots are configured in
 * menus.yml; names, lore and status text come from the language catalogs.
 */
public final class MembersMenu extends Menu {
    private static final String BASE_PATH = "menus.members.";

    private final Player viewer;
    private final Faction faction;
    private final MenuConfig config;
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
        super(title(viewer, faction), MenuConfig.load(MineClans.getInstance(), "members").rows(6));
        this.viewer = viewer;
        this.faction = faction;
        this.config = MenuConfig.load(MineClans.getInstance(), "members");
        this.entriesPerPage = Math.max(1, config.number("entries-per-page", 28));
        this.entrySlots = innerSlots(getSize() / 9, entriesPerPage);
        this.previousSlot = config.number("previous-page-slot", (getSize() / 9 - 1) * 9 + 3);
        this.nextSlot = config.number("next-page-slot", (getSize() / 9 - 1) * 9 + 5);
        this.pageSlot = config.number("page-slot", (getSize() / 9 - 1) * 9 + 4);
        this.closeSlot = config.number("close-slot", getSize() - 1);
        this.members = new ArrayList<>(faction.getMembers());
        this.paginator = new Paginator<>(members, entriesPerPage);
        this.page = 1;
        render();
        MineClans.getInstance().getSounds().playMenuOpen(viewer);
    }

    private static String title(Player viewer, Faction faction) {
        return MineClans.getInstance().getMessages(viewer).getText(BASE_PATH + "title",
                "%faction%", faction.getDisplayName());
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
        ConfigWrapper messages = MineClans.getInstance().getMessages(viewer);

        int slotIndex = 0;
        for (UUID member : paginator.getPage(page)) {
            if (slotIndex >= entrySlots.length) {
                break;
            }
            setItem(entrySlots[slotIndex++], entry(member, messages));
        }

        int pages = totalPages();
        if (page > 1) {
            setItem(previousSlot, navigation(config.material("previous-material", "ARROW"),
                    messages.getText(BASE_PATH + "previous_page"), -1));
        }
        if (page < pages) {
            setItem(nextSlot, navigation(config.material("next-material", "ARROW"),
                    messages.getText(BASE_PATH + "next_page"), 1));
        }
        if (pageSlot >= 0 && pageSlot < getSize()) {
            setItem(pageSlot, navigation(config.material("page-material", "PAPER"),
                    messages.getText(BASE_PATH + "page_info")
                            .replace("%page%", String.valueOf(page))
                            .replace("%max_page%", String.valueOf(pages)), 0));
        }
        setItem(closeSlot, new MenuItem(config.material("close-material", "BARRIER"), 1, (short) 0,
                messages.getText(BASE_PATH + "close")) {
            @Override
            public void onClick(Player player, int slot) {
                player.closeInventory();
            }
        });
    }

    private void border() {
        Material pane = config.material("border-material", "CYAN_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        short data = config.data("border-data", (short) 3);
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

    private MenuItem entry(UUID memberId, ConfigWrapper messages) {
        Player online = Bukkit.getPlayer(memberId);
        String cached = MineClans.getInstance().getFactionPlayerManager().cachedName(memberId);
        String name = displayName(online == null ? null : online.getName(), cached, memberId);
        Rank rank = faction.getRank(memberId);
        FactionPlayer profile = MineClans.getInstance().getFactionPlayerManager().getIfCached(memberId);
        String status = messages.getText(BASE_PATH + "status."
                + (online != null && online.isOnline() ? "online" : "offline"));

        List<String> lore = new ArrayList<>();
        for (String line : messages.getStringList(BASE_PATH + "entry.lore")) {
            lore.add(line.replace("%rank%", rank == null ? "" : rank.name())
                    .replace("%status%", status)
                    .replace("%power%", profile == null ? "0" : NumberUtil.formatPower((int) profile.getPower()))
                    .replace("%kills%", profile == null ? "0" : String.valueOf(profile.getKills()))
                    .replace("%deaths%", profile == null ? "0" : String.valueOf(profile.getDeaths())));
        }

        Material material = config.material("member-material", "PLAYER_HEAD", "SKULL_ITEM");
        MenuItem item = new MenuItem(material, 1, config.data("member-data", (short) 0),
                messages.getText(BASE_PATH + "entry.name").replace("%player%", name), lore);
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
                page = Math.max(1, Math.min(totalPages(), page + step));
                refresh();
            }
        };
    }

    private void refresh() {
        for (int slot : entrySlots) {
            getInventory().setItem(slot, null);
        }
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
}
