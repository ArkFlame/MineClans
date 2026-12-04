package com.arkflame.mineclans.menus;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFactory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * java.lang.reflect.Proxy stand-ins for the Bukkit types a menu touches when it is built and clicked: the server (for
 * {@code Bukkit.createInventory} and item factory), an inventory, a view and a generic proxy helper. No Mockito, no
 * running server.
 */
final class MenuTestStandIns {
    private MenuTestStandIns() {
    }

    /** Installs a fake server once per JVM, so {@code Menu} and {@code MenuItem} can be constructed. */
    static void installBukkit() {
        if (Bukkit.getServer() == null) {
            Bukkit.setServer(proxy(Server.class, (self, method, args) -> {
                switch (method.getName()) {
                    case "createInventory":
                        return inventory((InventoryHolder) args[0], (Integer) args[1]);
                    case "getBukkitVersion":
                        return "1.20.1-R0.1-SNAPSHOT";
                    case "getLogger":
                        return java.util.logging.Logger.getLogger("MenuTestStandIns");
                    case "getItemFactory":
                        return itemFactory();
                    default:
                        return zeroOrFalse(method);
                }
            }));
        }
    }

    static InventoryView view(Inventory top, Player player) {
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

    static Inventory inventory(InventoryHolder holder, int size) {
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

    static ItemFactory itemFactory() {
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
