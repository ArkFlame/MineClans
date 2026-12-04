package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;

/**
 * The disband and reload close paths, run through a fake host. Every open plugin menu of the clan's online members
 * closes exactly once, other players are untouched, and a reload closes every open plugin menu.
 */
public class MenuLifecycleCloseTest {

    /** Stands in for a plugin {@code Menu} or clan chest page: the fake host treats it as a plugin menu. */
    private static final class FakeMenu implements InventoryHolder {
        @Override
        public org.bukkit.inventory.Inventory getInventory() {
            return null;
        }
    }

    /** A chest or the player's own inventory: never a plugin menu. */
    private static final class ForeignHolder implements InventoryHolder {
        @Override
        public org.bukkit.inventory.Inventory getInventory() {
            return null;
        }
    }

    /** Records every close; closing removes the open top inventory, as the real server does. */
    private static final class FakeHost implements OpenMenus.Host {
        final Map<Player, InventoryHolder> top = new IdentityHashMap<>();
        final Set<Player> claims = Collections.newSetFromMap(new IdentityHashMap<>());
        final List<Player> closed = new ArrayList<>();
        final List<Player> scheduled = new ArrayList<>();

        @Override
        public boolean isPluginMenu(InventoryHolder holder) {
            return holder instanceof FakeMenu;
        }

        @Override
        public boolean hasClaimsMenu(Player player) {
            return claims.contains(player);
        }

        @Override
        public InventoryHolder topHolder(Player player) {
            return top.get(player);
        }

        @Override
        public void closeInventory(Player player) {
            closed.add(player);
            top.remove(player);
            claims.remove(player);
        }

        @Override
        public void runOnPlayerThread(Player player, Runnable task) {
            scheduled.add(player);
            task.run();
        }

        int closesOf(Player player) {
            int count = 0;
            for (Player p : closed) {
                if (p == player) {
                    count++;
                }
            }
            return count;
        }
    }

    private static Player player(String name) {
        return (Player) Proxy.newProxyInstance(MenuLifecycleCloseTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "equals":
                            return proxy == args[0];
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "toString":
                            return "player:" + name;
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    private static Faction clan(UUID... members) {
        Faction faction = new Faction(UUID.randomUUID());
        for (UUID member : members) {
            faction.getMembers().add(member);
        }
        return faction;
    }

    @Test
    public void disbandClosesEachOpenMenuOfAnOnlineMemberExactlyOnce() {
        FakeHost host = new FakeHost();
        Player menuMember = player("menu");
        Player claimsMember = player("claims");
        Player chestMember = player("chest");
        Player idleMember = player("idle");
        Player outsiderMenu = player("outsider");
        UUID offlineId = UUID.randomUUID();
        Map<UUID, Player> online = new HashMap<>();
        Faction faction = new Faction(UUID.randomUUID());
        for (Player member : Arrays.asList(menuMember, claimsMember, chestMember, idleMember)) {
            UUID id = UUID.randomUUID();
            faction.getMembers().add(id);
            online.put(id, member);
        }
        faction.getMembers().add(offlineId);
        host.top.put(menuMember, new FakeMenu());
        host.claims.add(claimsMember);
        host.top.put(chestMember, new ForeignHolder());
        host.top.put(outsiderMenu, new FakeMenu());

        new MenuLifecycleListener(online::get, host).closeMenusOfMembers(faction);

        assertEquals(1, host.closesOf(menuMember));
        assertEquals(1, host.closesOf(claimsMember));
        assertEquals(0, host.closesOf(chestMember));
        assertEquals(0, host.closesOf(idleMember));
        assertEquals("a player outside the clan keeps its menu", 0, host.closesOf(outsiderMenu));
        assertEquals("only the four online members are scheduled", 4, host.scheduled.size());
    }

    @Test
    public void disbandOfAClanWithNoOnlineMembersClosesNothing() {
        FakeHost host = new FakeHost();
        Player outsider = player("outsider");
        host.top.put(outsider, new FakeMenu());

        new MenuLifecycleListener(id -> null, host).closeMenusOfMembers(clan(UUID.randomUUID()));

        assertTrue(host.closed.isEmpty());
    }

    @Test
    public void nullFactionIsIgnored() {
        FakeHost host = new FakeHost();
        new MenuLifecycleListener(id -> null, host).closeMenusOfMembers(null);
        assertTrue(host.scheduled.isEmpty());
    }

    @Test
    public void reloadClosesEveryOpenPluginMenuAndNothingElse() {
        FakeHost host = new FakeHost();
        Player menu = player("menu");
        Player claims = player("claims");
        Player chest = player("chest");
        Player idle = player("idle");
        host.top.put(menu, new FakeMenu());
        host.claims.add(claims);
        host.top.put(chest, new ForeignHolder());

        OpenMenus.closeFor(host, Arrays.asList(menu, claims, chest, idle));

        assertEquals(1, host.closesOf(menu));
        assertEquals(1, host.closesOf(claims));
        assertEquals(0, host.closesOf(chest));
        assertEquals(0, host.closesOf(idle));
    }

    @Test
    public void disbandThenReloadClosesAMenuOnlyOnce() {
        FakeHost host = new FakeHost();
        Player member = player("member");
        Faction faction = clan(UUID.randomUUID());
        Map<UUID, Player> online = new HashMap<>();
        UUID id = UUID.randomUUID();
        faction.getMembers().add(id);
        online.put(id, member);
        host.top.put(member, new FakeMenu());

        MenuLifecycleListener listener = new MenuLifecycleListener(online::get, host);
        listener.closeMenusOfMembers(faction);
        OpenMenus.closeFor(host, Collections.singletonList(member));

        assertEquals("the second close finds no menu left to close", 1, host.closesOf(member));
    }

    @Test
    public void nullPlayersInACloseListAreSkipped() {
        FakeHost host = new FakeHost();
        Player menu = player("menu");
        host.top.put(menu, new FakeMenu());

        OpenMenus.closeFor(host, Arrays.asList(null, menu));

        assertEquals(1, host.closesOf(menu));
        assertEquals(1, host.scheduled.size());
    }
}
