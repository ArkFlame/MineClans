package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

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

import com.arkflame.mineclans.buff.Buff;
import com.arkflame.mineclans.menus.items.BuffItem;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.menus.listeners.MenuListener;

/**
 * Click wiring of the buff shop, driven through the real {@link MenuListener} with real Bukkit click events. The plugin,
 * the economy and the faction lookup are replaced by {@link BuffItem.Host}; the Bukkit server, player and inventory are
 * java.lang.reflect.Proxy stand-ins. No Mockito and no running server.
 *
 * <p>The buff shop has no clan rank gate: a buff is charged to the buying player and applied to the clan the player
 * belongs to at click time, so the refusals under test are "no clan" (a player who left the clan) and "not paid".
 */
public class BuffsMenuClickTest {
    private static final int SPEED_SLOT = 10;
    private static final int HASTE_SLOT = 11;
    private static final int OUTSIDE_THE_MENU = 40;

    private final Buff speed = new Buff("speed", "Speed", Collections.emptyList(), Collections.emptyList(), 25,
            SPEED_SLOT, "POTION");
    private final Buff haste = new Buff("haste", "Haste", Collections.emptyList(), Collections.emptyList(), 0,
            HASTE_SLOT, "POTION");
    private final UUID viewerId = UUID.randomUUID();
    private final Faction faction = new Faction(UUID.randomUUID(), viewerId, "clan", "Clan");

    private final List<String> charges = new ArrayList<>();
    private final List<String> activations = new ArrayList<>();
    private final List<String> sent = new ArrayList<>();
    private final Map<String, CompletableFuture<Boolean>> pending = new HashMap<>();
    private boolean inClan = true;
    private boolean vault = true;
    private int viewerCloses;
    private Inventory openTop;

    private final Player viewer = proxy(Player.class, (self, method, args) -> {
        switch (method.getName()) {
            case "getUniqueId":
                return viewerId;
            case "getName":
                return "viewer";
            case "isOnline":
                return true;
            case "getOpenInventory":
                return openTop == null ? null : view(openTop, (Player) self);
            case "closeInventory":
                viewerCloses++;
                return null;
            default:
                return zeroOrFalse(method);
        }
    });

    private final BuffItem.Host items = new BuffItem.Host() {
        @Override
        public void runForEntity(Player who, Runnable task) {
            task.run();
        }

        @Override
        public boolean vaultHooked() {
            return vault;
        }

        @Override
        public Faction factionOf(Player who) {
            return inClan ? faction : null;
        }

        @Override
        public CompletableFuture<Boolean> charge(Buff buff, Player who) {
            charges.add(buff.getName());
            CompletableFuture<Boolean> future = new CompletableFuture<>();
            pending.put(buff.getName() + "#" + charges.size(), future);
            return future;
        }

        @Override
        public void sendNoFaction(Player who) {
            sent.add("no_faction");
        }

        @Override
        public void sendNoMoney(Player who, Buff buff) {
            sent.add("no_money:" + buff.getName());
        }

        @Override
        public void activate(Player who, Buff buff, double price) {
            activations.add(buff.getName() + "@" + price);
        }

        @Override
        public void chargeFailed(Buff buff, Throwable error) {
            sent.add("failed:" + buff.getName());
        }
    };

    private final BuffsMenu.Host host = new BuffsMenu.Host() {
        @Override
        public String title(Player who) {
            return "title";
        }

        @Override
        public BuffItem.Host items() {
            return items;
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
                        return java.util.logging.Logger.getLogger("BuffsMenuClickTest");
                    case "getItemFactory":
                        return itemFactory();
                    default:
                        return zeroOrFalse(method);
                }
            }));
        }
    }

    private BuffsMenu open() {
        BuffsMenu menu = new BuffsMenu(viewer, java.util.Arrays.asList(speed, haste), host);
        openTop = menu.getInventory();
        return menu;
    }

    private InventoryClickEvent click(BuffsMenu menu, int rawSlot, ClickType clickType, InventoryAction action) {
        InventoryView view = view(menu.getInventory(), viewer);
        InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, rawSlot,
                clickType, action);
        new MenuListener().onInventoryClick(event);
        return event;
    }

    private InventoryClickEvent plainClick(BuffsMenu menu, int slot) {
        return click(menu, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    @Test
    public void leftClickOnAPaidBuffChargesOnceAndActivatesAfterPaymentOnly() {
        BuffsMenu menu = open();

        InventoryClickEvent event = plainClick(menu, SPEED_SLOT);

        assertTrue(event.isCancelled());
        assertEquals(Collections.singletonList("speed"), charges);
        assertTrue("nothing is applied before the charge settles", activations.isEmpty());
        pending.get("speed#1").complete(true);
        assertEquals(Collections.singletonList("speed@25.0"), activations);
    }

    @Test
    public void rightClickIsAPlainClickAndAlsoChargesOnce() {
        BuffsMenu menu = open();

        InventoryClickEvent event = click(menu, HASTE_SLOT, ClickType.RIGHT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertEquals(Collections.singletonList("haste"), charges);
    }

    @Test
    public void twoQuickClicksOnTheSameBuffChargeOnlyOnce() {
        BuffsMenu menu = open();

        plainClick(menu, SPEED_SLOT);
        plainClick(menu, SPEED_SLOT);

        assertEquals("the in-flight PAYMENT gate drops the second click while the first charge runs", 1,
                charges.size());
        pending.get("speed#1").complete(true);
        assertEquals(1, activations.size());
    }

    @Test
    public void aClickAfterTheChargeSettlesCanChargeAgain() {
        BuffsMenu menu = open();
        plainClick(menu, SPEED_SLOT);
        pending.get("speed#1").complete(true);

        plainClick(menu, SPEED_SLOT);

        assertEquals(2, charges.size());
    }

    @Test
    public void shiftDoubleNumberMiddleAndDropClicksAreCancelledAndNeverCharge() {
        BuffsMenu menu = open();
        Object[][] table = {
            {ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.SHIFT_RIGHT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR},
            {ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP},
            {ClickType.MIDDLE, InventoryAction.CLONE_STACK},
            {ClickType.DROP, InventoryAction.DROP_ONE_SLOT},
        };
        for (Object[] row : table) {
            InventoryClickEvent event = click(menu, SPEED_SLOT, (ClickType) row[0], (InventoryAction) row[1]);
            assertTrue(row[0] + " must be cancelled", event.isCancelled());
        }
        assertTrue("a non-plain click must not charge: " + charges, charges.isEmpty());
        assertTrue(activations.isEmpty());
    }

    @Test
    public void aPlayerWhoLeftTheClanIsRefusedBeforeAnyCharge() {
        BuffsMenu menu = open();
        inClan = false;

        plainClick(menu, SPEED_SLOT);

        assertTrue("a buff must not be charged when there is no clan to apply it to", charges.isEmpty());
        assertEquals(Collections.singletonList("no_faction"), sent);
        assertTrue(activations.isEmpty());
    }

    @Test
    public void aFailedChargeActivatesNothing() {
        BuffsMenu menu = open();
        plainClick(menu, SPEED_SLOT);

        pending.get("speed#1").complete(false);

        assertTrue(activations.isEmpty());
        assertEquals(Collections.singletonList("no_money:speed"), sent);
    }

    @Test
    public void aFreeBuffWithoutVaultIsActivatedWithoutAnyCharge() {
        vault = false;
        BuffsMenu menu = open();

        plainClick(menu, HASTE_SLOT);

        assertTrue(charges.isEmpty());
        assertEquals(Collections.singletonList("haste@0.0"), activations);
    }

    @Test
    public void clickInTheViewersOwnInventoryIsCancelledWithoutAnyAction() {
        BuffsMenu menu = open();

        InventoryClickEvent event = click(menu, OUTSIDE_THE_MENU, ClickType.LEFT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertTrue(charges.isEmpty());
        assertTrue(sent.isEmpty());
    }

    @Test
    public void disbandClosesAnOpenBuffsMenu() {
        open();

        OpenMenus.closeFor(viewer);

        assertEquals("the open buffs menu is closed when the clan disbands", 1, viewerCloses);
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
