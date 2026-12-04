package com.arkflame.mineclans.menus;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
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

import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.listeners.MenuListener;

/**
 * Bukkit stand-ins shared by the menu click tests: a viewer that counts opens and closes, a server with inventories
 * and item factory, and a click dispatcher that goes through the real {@link MenuListener}. Everything is a
 * java.lang.reflect.Proxy; no Mockito and no running server.
 */
final class MenuClickFakes {
    /** Click types that are not a plain left or right click, with the action the server would report for each. */
    static final Object[][] NON_PLAIN_CLICKS = {
        {ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
        {ClickType.SHIFT_RIGHT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
        {ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR},
        {ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP},
        {ClickType.MIDDLE, InventoryAction.CLONE_STACK},
        {ClickType.DROP, InventoryAction.DROP_ONE_SLOT},
    };

    private MenuClickFakes() {
    }

    /** A viewer that counts the inventories opened and closed on it, and remembers the last one opened. */
    static final class Viewer {
        final UUID id = UUID.randomUUID();
        int opens;
        int closes;
        Inventory lastOpened;
        final Player player = proxy(Player.class, (self, method, args) -> {
            switch (method.getName()) {
                case "getUniqueId":
                    return id;
                case "openInventory":
                    opens++;
                    lastOpened = (Inventory) args[0];
                    return null;
                case "closeInventory":
                    closes++;
                    return null;
                default:
                    return zeroOrFalse(method);
            }
        });

        /** The menu behind the last inventory this viewer was shown, or null. */
        Menu lastMenu() {
            return lastOpened == null ? null : (Menu) lastOpened.getHolder();
        }
    }

    /** Installs the Bukkit server stand-in unless a test already installed one. */
    static void installBukkit() {
        if (Bukkit.getServer() == null) {
            Bukkit.setServer(proxy(Server.class, (self, method, args) -> {
                switch (method.getName()) {
                    case "createInventory":
                        return inventory((InventoryHolder) args[0], (Integer) args[1]);
                    case "getBukkitVersion":
                        return "1.20.1-R0.1-SNAPSHOT";
                    case "getLogger":
                        return Logger.getLogger("MenuClickFakes");
                    case "getItemFactory":
                        return itemFactory();
                    default:
                        return zeroOrFalse(method);
                }
            }));
        }
    }

    /** Dispatches one click the way the server does: a real event on the menu's view, then the shared listener. */
    static InventoryClickEvent click(Menu menu, Viewer viewer, int rawSlot, ClickType clickType,
            InventoryAction action) {
        InventoryView view = view(menu.getInventory(), viewer.player);
        InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, rawSlot,
                clickType, action);
        new MenuListener().onInventoryClick(event);
        return event;
    }

    static InventoryClickEvent plainClick(Menu menu, Viewer viewer, int rawSlot) {
        return click(menu, viewer, rawSlot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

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

    static Object zeroOrFalse(Method method) {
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

    static <T> T proxy(Class<T> type, InvocationHandler handler) {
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
