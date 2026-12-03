package com.arkflame.mineclans.menu;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.MenuConfig;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.ColorUtil;
import com.arkflame.mineclans.utils.InventoryUtil;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.Materials;

public class FactionsClaimsInventoryMenu {
    private static final String BASE_PATH = "factions.claims.menu.";

    private final Player player;
    private final Faction faction;
    private final List<ChunkCoordinate> claims;
    private final MenuConfig config;
    private final int rows;
    private final int claimsPerPage;
    private final int[] claimSlots;
    private final int previousSlot;
    private final int nextSlot;
    private final int pageSlot;
    private final int closeSlot;
    private final int totalPages;
    private int currentPage;
    private Inventory menu;

    public FactionsClaimsInventoryMenu(Player player, Faction faction, List<ChunkCoordinate> claims) {
        this.player = player;
        this.faction = faction;
        this.claims = claims;
        this.config = MenuConfig.load(MineClans.getInstance(), "claims");
        this.rows = config.rows(5);
        this.claimsPerPage = Math.max(1, config.number("claims-per-page", 21));
        this.claimSlots = innerSlots(rows, claimsPerPage);
        this.previousSlot = config.number("previous-page-slot", (rows - 1) * 9 + 3);
        this.nextSlot = config.number("next-page-slot", (rows - 1) * 9 + 5);
        this.pageSlot = config.number("page-slot", (rows - 1) * 9 + 4);
        this.closeSlot = config.number("close-slot", (rows - 1) * 9 + 8);
        this.totalPages = Math.max(1, (int) Math.ceil((double) claims.size() / claimsPerPage));
        this.currentPage = 1;
    }

    /** Builds the centered claim grid: every inner row, skipping the border columns. */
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

    public void openInventory(Player player, Inventory inventory) {
        if (menu == null) {
            return;
        }
        MineClans.runForEntity(player, () -> {
            player.closeInventory();
            MineClans.getInstance().getClaimsMenuListener().registerMenu(player, this);
            player.openInventory(menu);
        });
    }

    public boolean owns(Inventory inventory) {
        return menu == inventory;
    }

    public void open() {
        createMenu();
        MineClans.getInstance().getSounds().playMenuOpen(player);
        openInventory(player, menu);
    }

    private void createMenu() {
        MineClans mineClans = MineClans.getInstance();
        ConfigWrapper messages = mineClans.getMessages(player);

        String menuTitle = ChatColors.color(messages.getText(BASE_PATH + "title")
                .replace("%faction%", faction.getDisplayName())
                .replace("%page%", String.valueOf(currentPage))
                .replace("%max_page%", String.valueOf(totalPages)));
        // Count visible characters only: colour codes in the translated title must not be cut in half.
        menuTitle = ColorUtil.truncateVisible(menuTitle, 32);

        menu = mineClans.getServer().createInventory(null, rows * 9, menuTitle);
        fillBorder();

        int startIndex = (currentPage - 1) * claimsPerPage;
        int endIndex = Math.min(startIndex + claimsPerPage, claims.size());
        for (int i = startIndex; i < endIndex; i++) {
            ChunkCoordinate claim = claims.get(i);
            int slotIndex = i - startIndex;
            if (slotIndex >= claimSlots.length) {
                break;
            }
            menu.setItem(claimSlots[slotIndex], createClaimItem(claim, i, isPlayerInChunk(player, claim), messages));
        }

        if (currentPage > 1) {
            menu.setItem(previousSlot, navigation(config.material("previous-material", "ARROW"),
                    messages.getText(BASE_PATH + "previous_page")));
        }
        if (currentPage < totalPages) {
            menu.setItem(nextSlot, navigation(config.material("next-material", "ARROW"),
                    messages.getText(BASE_PATH + "next_page")));
        }
        if (pageSlot >= 0 && pageSlot < menu.getSize()) {
            menu.setItem(pageSlot, navigation(config.material("page-material", "PAPER"),
                    messages.getText(BASE_PATH + "page_info")
                            .replace("%page%", String.valueOf(currentPage))
                            .replace("%max_page%", String.valueOf(totalPages))));
        }
        if (closeSlot >= 0 && closeSlot < menu.getSize()) {
            menu.setItem(closeSlot, navigation(config.material("close-material", "BARRIER"),
                    messages.getText(BASE_PATH + "close")));
        }
    }

    private void fillBorder() {
        Material pane = config.material("border-material", "BLACK_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        short data = config.data("border-data", (short) 7);
        ItemStack filler = new ItemStack(pane, 1, data);
        ItemMeta meta = filler.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            filler.setItemMeta(meta);
        }
        for (int slot = 0; slot < menu.getSize(); slot++) {
            int row = slot / 9;
            int column = slot % 9;
            if (row == 0 || row == rows - 1 || column == 0 || column == 8) {
                menu.setItem(slot, filler);
            }
        }
    }

    private ItemStack createClaimItem(ChunkCoordinate claim, int index, boolean isCurrentChunk,
            ConfigWrapper messages) {
        Material material = isCurrentChunk
                ? config.material("current-claim-material", "EMERALD_BLOCK")
                : config.material("claim-material", "GRASS_BLOCK", "GRASS");
        if (material == null) {
            material = Materials.get("GRASS_BLOCK", "GRASS");
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String displayName = ChatColors.color(messages.getText(BASE_PATH + "claim_item_name")
                    .replace("%index%", String.valueOf(index + 1))
                    .replace("%x%", String.valueOf(claim.getX()))
                    .replace("%z%", String.valueOf(claim.getZ())));

            List<String> lore = new ArrayList<>();
            for (String loreLine : messages.getStringList(BASE_PATH + "claim_item_lore")) {
                lore.add(ChatColors.color(loreLine
                        .replace("%index%", String.valueOf(index + 1))
                        .replace("%x%", String.valueOf(claim.getX()))
                        .replace("%z%", String.valueOf(claim.getZ()))
                        .replace("%world%", String.valueOf(claim.getWorldName()))
                        .replace("%server%", shortServer(claim.getServerName()))));
            }
            lore.add(ChatColors.color(messages.getText(BASE_PATH + "click_to_teleport")));
            meta.setDisplayName(displayName);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String shortServer(String server) {
        return server == null ? "" : server.substring(0, Math.min(5, server.length()));
    }

    private ItemStack navigation(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColors.color(name));
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isPlayerInChunk(Player player, ChunkCoordinate claim) {
        int chunkX = player.getLocation().getBlockX() >> 4;
        int chunkZ = player.getLocation().getBlockZ() >> 4;
        return claim.getX() == chunkX && claim.getZ() == chunkZ
                && String.valueOf(claim.getWorldName()).equals(player.getWorld().getName())
                && String.valueOf(claim.getServerName()).equals(MineClans.getServerId());
    }

    public void nextPage() {
        if (currentPage < totalPages) {
            currentPage++;
            MineClans.getInstance().getSounds().playMenuClick(player);
            createMenu();
            openInventory(player, menu);
        }
    }

    public void previousPage() {
        if (currentPage > 1) {
            currentPage--;
            MineClans.getInstance().getSounds().playMenuClick(player);
            createMenu();
            openInventory(player, menu);
        }
    }

    public void teleportToClaim(int slotIndex) {
        int claimIndex = (currentPage - 1) * claimsPerPage;
        for (int i = 0; i < claimSlots.length; i++) {
            if (claimSlots[i] == slotIndex) {
                claimIndex += i;
                break;
            }
        }
        if (claimIndex >= 0 && claimIndex < claims.size()) {
            teleportToClaimIndex(claimIndex);
        }
    }

    private void teleportToClaimIndex(int claimIndex) {
        MineClans mineClans = MineClans.getInstance();
        ConfigWrapper messages = mineClans.getMessages(player);

        ChunkCoordinate targetClaim = claims.get(claimIndex);
        String worldName = targetClaim.getWorldName();

        if (worldName == null || mineClans.getServer().getWorld(worldName) == null) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText("factions.tpclaim.invalid_world")));
            return;
        }

        mineClans.getSounds().playMenuClick(player);
        player.closeInventory();

        org.bukkit.World targetWorld = mineClans.getServer().getWorld(worldName);
        if (targetWorld == null || MineClans.scheduler() == null) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText("factions.tpclaim.invalid_world")));
            return;
        }
        MineClans.scheduler().runTaskForRegion(targetWorld, targetClaim.getX(), targetClaim.getZ(), () -> {
            Chunk chunk = targetWorld.getChunkAt(targetClaim.getX(), targetClaim.getZ());
            Location targetLocation = new Location(chunk.getWorld(), chunk.getX() * 16 + 8,
                    chunk.getWorld().getHighestBlockYAt(chunk.getX() * 16 + 8, chunk.getZ() * 16 + 8) + 1,
                    chunk.getZ() * 16 + 8);

            MineClans.runForEntity(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                int warmup = mineClans.getCfg().getInt("claims.warmup", 10);
                ChatColors.sendMessage(player, ChatColors.color(messages.getText("factions.tpclaim.teleporting")
                        .replace("{time}", String.valueOf(warmup))
                        .replace("{claim}", String.valueOf(claimIndex))
                        .replace("{x}", String.valueOf(targetClaim.getX()))
                        .replace("{z}", String.valueOf(targetClaim.getZ()))));
                mineClans.getSounds().playTeleportCountdown(player);
                mineClans.getTeleportScheduler().schedule(player, new LocationData(targetLocation, null), warmup);
            });
        });
    }

    public void handleClick(int slot) {
        if (slot == previousSlot) {
            previousPage();
        } else if (slot == nextSlot) {
            nextPage();
        } else if (slot == closeSlot) {
            MineClans.getInstance().getSounds().playMenuClick(player);
            player.closeInventory();
        } else {
            for (int claimSlot : claimSlots) {
                if (claimSlot == slot) {
                    teleportToClaim(slot);
                    break;
                }
            }
        }
    }

    /** Kept for tests and callers that build a page without the inventory. */
    public int getCurrentPage() {
        return currentPage;
    }

    public int getTotalPages() {
        return totalPages;
    }
}
