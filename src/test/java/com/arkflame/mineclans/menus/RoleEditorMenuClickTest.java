package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFactory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.menus.listeners.MenuListener;

/**
 * Click wiring of the role editor, driven through the real {@link MenuListener} with real Bukkit click events.
 * The plugin is replaced by {@link RoleEditorMenu.Host}; the Bukkit server, player, inventory and item factory are
 * java.lang.reflect.Proxy stand-ins. No Mockito and no running server.
 *
 * <p>Layout under test: row 0 is the info, reset (slot 7) and close (slot 8) row; the leader row starts at slot 9
 * and the co-leader row at slot 18, with the permission cells in the columns after the role label.
 */
public class RoleEditorMenuClickTest {
    private static final int LEADER_INVITE = 10;
    private static final int COLEADER_INVITE = 19;
    private static final int COLEADER_KICK = 20;
    private static final int RESET = 7;
    private static final int CLOSE = 8;
    private static final int OUTSIDE_THE_MENU = 60;

    private final List<String> sent = new ArrayList<>();
    private final List<String> writes = new ArrayList<>();
    private final Map<String, Boolean> allowed = new HashMap<>();
    private final List<String> permissions = Arrays.asList("invite", "kick", "claim");
    private final Faction faction = new Faction(UUID.randomUUID(), UUID.randomUUID(), "clan", "Clan");
    private int clears;
    private int viewerOpens;
    private int viewerCloses;
    private Rank viewerRank = Rank.LEADER;
    private boolean disbanded;

    private final UUID viewerId = UUID.randomUUID();
    private final Player viewer = proxy(Player.class, (self, method, args) -> {
        switch (method.getName()) {
            case "getUniqueId":
                return viewerId;
            case "openInventory":
                viewerOpens++;
                return null;
            case "closeInventory":
                viewerCloses++;
                return null;
            default:
                return zeroOrFalse(method);
        }
    });

    private final RoleEditorMenu.Host host = new RoleEditorMenu.Host() {
        @Override
        public String text(Player who, String path) {
            return path;
        }

        @Override
        public List<String> lines(Player who, String path) {
            return Collections.singletonList(path);
        }

        @Override
        public String title(Player who, Faction clan) {
            return "title";
        }

        @Override
        public Material material(String path, String fallback, String... legacy) {
            return Material.STONE;
        }

        @Override
        public short data(String path, short fallback) {
            return fallback;
        }

        @Override
        public void send(Player who, String text) {
            sent.add(text);
        }

        @Override
        public void playOpen(Player who) {
        }

        @Override
        public Rank rankIn(Player who, UUID clan) {
            return viewerRank;
        }

        @Override
        public boolean disbanded(UUID clan) {
            return disbanded;
        }

        @Override
        public List<String> permissions() {
            return permissions;
        }

        @Override
        public boolean allows(Faction clan, Rank role, String permission) {
            return allowed.getOrDefault(role + "." + permission, false);
        }

        @Override
        public boolean set(Faction clan, Rank role, String permission, boolean allow) {
            writes.add(role + "." + permission + "=" + allow);
            allowed.put(role + "." + permission, allow);
            return true;
        }

        @Override
        public void clear(Faction clan) {
            clears++;
        }
    };

    @Before
    public void installBukkitStandIns() {
        if (Bukkit.getServer() == null) {
            Bukkit.setServer(proxy(Server.class, (self, method, args) -> {
                switch (method.getName()) {
                    case "createInventory":
                        return inventory((InventoryHolder) args[0], (Integer) args[1]);
                    case "getBukkitVersion":
                        return "1.20.1-R0.1-SNAPSHOT";
                    case "getLogger":
                        return java.util.logging.Logger.getLogger("RoleEditorMenuClickTest");
                    case "getItemFactory":
                        return itemFactory();
                    default:
                        return zeroOrFalse(method);
                }
            }));
        }
    }

    private RoleEditorMenu open(Rank rank) {
        viewerRank = rank;
        return new RoleEditorMenu(viewer, faction, host);
    }

    /** Dispatches one click the way the server does: a real event on the menu's view, then the shared listener. */
    private InventoryClickEvent click(RoleEditorMenu menu, int rawSlot, ClickType clickType, InventoryAction action) {
        InventoryView view = view(menu.getInventory(), viewer);
        InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, rawSlot,
                clickType, action);
        new MenuListener().onInventoryClick(event);
        return event;
    }

    private InventoryClickEvent plainClick(RoleEditorMenu menu, int slot) {
        return click(menu, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    @Test
    public void leaderClickOnACellFlipsThePermissionAndRedrawsTheMenu() {
        RoleEditorMenu menu = open(Rank.LEADER);
        int opensBefore = viewerOpens;

        InventoryClickEvent event = plainClick(menu, COLEADER_INVITE);

        assertTrue(event.isCancelled());
        assertEquals(Collections.singletonList("COLEADER.invite=true"), writes);
        assertEquals(Collections.singletonList("features.roles.saved"), sent);
        assertEquals("the menu is reopened after a write", opensBefore + 1, viewerOpens);
    }

    @Test
    public void aSecondLeaderClickFlipsBackToDeny() {
        RoleEditorMenu menu = open(Rank.LEADER);
        plainClick(menu, COLEADER_INVITE);

        plainClick(menu, COLEADER_INVITE);

        assertEquals(Arrays.asList("COLEADER.invite=true", "COLEADER.invite=false"), writes);
        assertFalse(allowed.get("COLEADER.invite"));
    }

    @Test
    public void nonLeaderClickOnACellIsRefusedAndNothingIsWritten() {
        RoleEditorMenu menu = open(Rank.MODERATOR);

        InventoryClickEvent event = plainClick(menu, COLEADER_INVITE);

        assertTrue(event.isCancelled());
        assertTrue(writes.isEmpty());
        assertEquals(Collections.singletonList("features.roles.no-permission"), sent);
    }

    @Test
    public void leaderRowClickIsIgnoredAndNothingIsWritten() {
        RoleEditorMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = plainClick(menu, LEADER_INVITE);

        assertTrue(event.isCancelled());
        assertTrue(writes.isEmpty());
        assertEquals(Collections.singletonList("features.roles.locked"), sent);
    }

    @Test
    public void staleMenuAfterDemotionIsRefusedAndNothingIsWritten() {
        RoleEditorMenu menu = open(Rank.LEADER);
        viewerRank = Rank.MEMBER;

        plainClick(menu, COLEADER_KICK);

        assertTrue(writes.isEmpty());
        assertEquals(Collections.singletonList("features.roles.no-permission"), sent);
    }

    @Test
    public void resetClickClearsTheTableForTheLeader() {
        RoleEditorMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = plainClick(menu, RESET);

        assertTrue(event.isCancelled());
        assertEquals(1, clears);
        assertEquals(Collections.singletonList("features.roles.reset"), sent);
    }

    @Test
    public void resetSlotHoldsNoButtonForANonLeaderSoTheClickDoesNothing() {
        RoleEditorMenu menu = open(Rank.MODERATOR);

        InventoryClickEvent event = plainClick(menu, RESET);

        assertTrue(event.isCancelled());
        assertEquals(0, clears);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void closeClickClosesTheViewersInventory() {
        RoleEditorMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = plainClick(menu, CLOSE);

        assertTrue(event.isCancelled());
        assertEquals(1, viewerCloses);
    }

    @Test
    public void clickInTheViewersOwnInventoryIsCancelledWithoutAnyAction() {
        RoleEditorMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = click(menu, OUTSIDE_THE_MENU, ClickType.LEFT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertTrue(writes.isEmpty());
        assertTrue(sent.isEmpty());
    }

    @Test
    public void shiftDoubleClickAndNumberKeyClicksAreCancelledAndNeverWriteTheTable() {
        RoleEditorMenu menu = open(Rank.LEADER);
        Object[][] table = {
            {ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.SHIFT_RIGHT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR},
            {ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP},
            {ClickType.MIDDLE, InventoryAction.CLONE_STACK},
            {ClickType.DROP, InventoryAction.DROP_ONE_SLOT},
        };
        for (Object[] row : table) {
            InventoryClickEvent event = click(menu, COLEADER_INVITE, (ClickType) row[0], (InventoryAction) row[1]);
            assertTrue(row[0] + " must be cancelled", event.isCancelled());
        }
        assertTrue("a non-plain click must not change a permission: " + writes, writes.isEmpty());
    }

    @Test
    public void rightClickIsAPlainClickAndStillToggles() {
        RoleEditorMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = click(menu, COLEADER_INVITE, ClickType.RIGHT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertEquals(Collections.singletonList("COLEADER.invite=true"), writes);
    }

    // ---- Bukkit stand-ins -------------------------------------------------------------------------------------

    private static InventoryView view(Inventory top, Player player) {
        return new InventoryView() {
            @Override
            public Inventory getTopInventory() {
                return top;
            }

            @Override
            public Inventory getBottomInventory() {
                return null;
            }

            @Override
            public HumanEntity getPlayer() {
                return player;
            }

            @Override
            public InventoryType getType() {
                return InventoryType.CHEST;
            }

            @Override
            public String getTitle() {
                return "title";
            }

            @Override
            public String getOriginalTitle() {
                return "title";
            }

            @Override
            public void setTitle(String title) {
            }
        };
    }

    private static Inventory inventory(InventoryHolder holder, int size) {
        Map<Integer, Object> slots = new HashMap<>();
        return proxy(Inventory.class, (self, method, args) -> {
            switch (method.getName()) {
                case "getSize":
                    return size;
                case "getHolder":
                    return holder;
                case "setItem":
                    slots.put((Integer) args[0], args[1]);
                    return null;
                case "getItem":
                    return slots.get((Integer) args[0]);
                default:
                    return zeroOrFalse(method);
            }
        });
    }

    private static ItemFactory itemFactory() {
        return proxy(ItemFactory.class, (self, method, args) -> {
            switch (method.getName()) {
                case "getItemMeta":
                    // MenuItem casts the meta to Damageable for the durability, so the fake implements both.
                    return Proxy.newProxyInstance(ItemMeta.class.getClassLoader(),
                            new Class<?>[] {ItemMeta.class, Damageable.class},
                            (meta, m, a) -> zeroOrFalse(m));
                case "isApplicable":
                    return true;
                default:
                    return zeroOrFalse(method);
            }
        });
    }

    private static Object zeroOrFalse(Method method) {
        Class<?> type = method.getReturnType();
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0D;
        }
        if (type == float.class) {
            return 0F;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == char.class) {
            return (char) 0;
        }
        return null;
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (self, method, args) -> {
                    if ("hashCode".equals(method.getName()) && method.getParameterCount() == 0) {
                        return System.identityHashCode(self);
                    }
                    if ("equals".equals(method.getName()) && method.getParameterCount() == 1) {
                        return self == args[0];
                    }
                    if ("toString".equals(method.getName()) && method.getParameterCount() == 0) {
                        return type.getSimpleName() + "-fake";
                    }
                    return handler.invoke(self, method, args);
                }));
    }
}
