package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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
import com.arkflame.mineclans.services.PerkService;

/**
 * Click wiring of the clan perk shop, driven through the real {@link MenuListener} with real Bukkit click events.
 * The plugin and {@link PerkService} are replaced by {@link PerksMenu.Host}; the Bukkit server, player, inventory and
 * item factory are java.lang.reflect.Proxy stand-ins. No Mockito and no running server.
 *
 * <p>Layout under test: perks fill slots 0 and 1 in the order the host lists them. The in-flight purchase gate lives in
 * {@link PerkService} and is covered by PerkServicePurchaseTest; here the menu must hand each plain click to the
 * service exactly once and must never buy on any other click.
 */
public class PerksMenuClickTest {
    private static final int SPEED = 0;
    private static final int HASTE = 1;
    private static final int OUTSIDE_THE_MENU = 40;

    private final List<String> sent = new ArrayList<>();
    private final List<String> purchases = new ArrayList<>();
    private Inventory openTop;
    private final PerkService.Perk speed = new PerkService.Perk("speed", "Speed", Material.POTION, 100, 60_000L,
            Collections.emptyList());
    private final PerkService.Perk haste = new PerkService.Perk("haste", "Haste", Material.GOLDEN_PICKAXE, 50,
            60_000L, Collections.emptyList());
    private final UUID viewerId = UUID.randomUUID();
    private final Faction faction = new Faction(UUID.randomUUID(), viewerId, "clan", "Clan");
    private Rank viewerRank = Rank.LEADER;
    private UUID viewerClan;
    private boolean disbanded;
    private int viewerOpens;
    private int viewerCloses;

    private final Player viewer = proxy(Player.class, (self, method, args) -> {
        switch (method.getName()) {
            case "getUniqueId":
                return viewerId;
            case "isOnline":
                return true;
            case "getOpenInventory":
                return openTop == null ? null : view(openTop, (Player) self);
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

    private final PerksMenu.Host host = new PerksMenu.Host() {
        @Override
        public String text(Player who, String key, String... replacements) {
            return key;
        }

        @Override
        public List<PerkService.Perk> perks() {
            return Arrays.asList(speed, haste);
        }

        @Override
        public boolean owns(Faction clan, PerkService.Perk perk) {
            return false;
        }

        @Override
        public long remainingMinutes(Faction clan, PerkService.Perk perk) {
            return 0;
        }

        @Override
        public Rank rankIn(Player who, UUID clan) {
            return viewerClan == null || viewerClan.equals(clan) ? viewerRank : null;
        }

        @Override
        public boolean disbanded(UUID clan) {
            return disbanded;
        }

        @Override
        public void send(Player who, String text) {
            sent.add(text);
        }

        @Override
        public void purchase(Faction clan, Player who, PerkService.Perk perk, Runnable refresh) {
            purchases.add(perk.key);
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
                        return java.util.logging.Logger.getLogger("PerksMenuClickTest");
                    case "getItemFactory":
                        return itemFactory();
                    default:
                        return zeroOrFalse(method);
                }
            }));
        }
    }

    private PerksMenu open(Rank rank) {
        viewerRank = rank;
        return new PerksMenu(viewer, faction, host);
    }

    private InventoryClickEvent click(PerksMenu menu, int rawSlot, ClickType clickType, InventoryAction action) {
        InventoryView view = view(menu.getInventory(), viewer);
        InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, rawSlot,
                clickType, action);
        new MenuListener().onInventoryClick(event);
        return event;
    }

    private InventoryClickEvent plainClick(PerksMenu menu, int slot) {
        return click(menu, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    @Test
    public void leftClickOnAPerkBuysItExactlyOnce() {
        PerksMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = plainClick(menu, SPEED);

        assertTrue(event.isCancelled());
        assertEquals(Collections.singletonList("speed"), purchases);
    }

    @Test
    public void rightClickIsAPlainClickAndAlsoBuysExactlyOnce() {
        PerksMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = click(menu, HASTE, ClickType.RIGHT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertEquals(Collections.singletonList("haste"), purchases);
    }

    @Test
    public void oneClickHandsThePurchaseToTheServiceExactlyOnce() {
        // The menu does not charge by itself: each plain click is one call to PerkService.purchase, whose
        // PurchaseGate drops a second call while the first is in flight (see PerkServicePurchaseTest).
        PerksMenu menu = open(Rank.LEADER);

        plainClick(menu, SPEED);

        assertEquals("one click, one purchase call", 1, purchases.size());
    }

    @Test
    public void shiftDoubleNumberMiddleAndDropClicksAreCancelledAndNeverBuy() {
        PerksMenu menu = open(Rank.LEADER);
        Object[][] table = {
            {ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.SHIFT_RIGHT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR},
            {ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP},
            {ClickType.MIDDLE, InventoryAction.CLONE_STACK},
            {ClickType.DROP, InventoryAction.DROP_ONE_SLOT},
        };
        for (Object[] row : table) {
            InventoryClickEvent event = click(menu, SPEED, (ClickType) row[0], (InventoryAction) row[1]);
            assertTrue(row[0] + " must be cancelled", event.isCancelled());
        }
        assertTrue("a non-plain click must not buy: " + purchases, purchases.isEmpty());
    }

    @Test
    public void demotedViewerIsRefusedAndNothingIsBought() {
        PerksMenu menu = open(Rank.LEADER);
        viewerRank = Rank.MEMBER;

        plainClick(menu, SPEED);

        assertTrue(purchases.isEmpty());
        assertEquals(Collections.singletonList("leader-only"), sent);
    }

    @Test
    public void viewerWhoNoLongerBelongsToTheMenuClanIsRefusedAndNothingIsBought() {
        PerksMenu menu = open(Rank.LEADER);
        viewerClan = UUID.randomUUID();

        plainClick(menu, SPEED);

        assertTrue("a stale menu for a clan the viewer left must not charge it", purchases.isEmpty());
        assertEquals(Collections.singletonList("leader-only"), sent);
    }

    @Test
    public void aLeaderWhoIsNotTheClanOwnerIsRefused() {
        viewerRank = Rank.LEADER;
        Faction ownedByAnother = new Faction(UUID.randomUUID(), UUID.randomUUID(), "other", "Other");
        PerksMenu notOurs = new PerksMenu(viewer, ownedByAnother, host);

        plainClick(notOurs, SPEED);

        assertTrue(purchases.isEmpty());
        assertEquals(Collections.singletonList("leader-only"), sent);
    }

    @Test
    public void aDisbandedClanCannotBuy() {
        PerksMenu menu = open(Rank.LEADER);
        disbanded = true;

        plainClick(menu, SPEED);

        assertTrue(purchases.isEmpty());
        assertEquals(Collections.singletonList("leader-only"), sent);
    }

    @Test
    public void clickInTheViewersOwnInventoryIsCancelledWithoutAnyAction() {
        PerksMenu menu = open(Rank.LEADER);

        InventoryClickEvent event = click(menu, OUTSIDE_THE_MENU, ClickType.LEFT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertTrue(purchases.isEmpty());
        assertTrue(sent.isEmpty());
    }

    @Test
    public void disbandClosesAnOpenPerksMenu() {
        PerksMenu menu = open(Rank.LEADER);
        openTop = menu.getInventory();

        OpenMenus.closeFor(viewer);

        assertEquals("the open perks menu is closed when the clan disbands", 1, viewerCloses);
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
        java.util.Map<Integer, Object> slots = new java.util.HashMap<>();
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
