package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.menus.listeners.MenuListener;

/**
 * Click table of the paged member list, driven through the real {@link MenuListener}. The plugin, the server's player
 * lookup and the member profiles are replaced by {@link MembersMenu.Host}. Layout under test (54 slots, 28 entries per
 * page): previous arrow 48, page info 49, next arrow 50, close 53.
 */
public class MembersMenuClickTest {
    private static final int PREVIOUS = 48;
    private static final int NEXT = 50;
    private static final int CLOSE = 53;
    private static final int FIRST_ENTRY = 10;
    private static final int OUTSIDE_THE_MENU = 60;

    private final Faction faction = new Faction(UUID.randomUUID(), UUID.randomUUID(), "clan", "Clan");
    private final List<UUID> roster = new ArrayList<>();
    private int opens;
    private int viewerCloses;
    private boolean disbanded;

    private final UUID viewerId = UUID.randomUUID();
    private final Player viewer = MenuTestStandIns.proxy(Player.class, (self, method, args) -> {
        switch (method.getName()) {
            case "getUniqueId":
                return viewerId;
            case "openInventory":
                opens++;
                return null;
            case "closeInventory":
                viewerCloses++;
                return null;
            default:
                return MenuTestStandIns.zeroOrFalse(method);
        }
    });

    private final MembersMenu.Host host = new MembersMenu.Host() {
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
        public int rows(int fallback) {
            return 6;
        }

        @Override
        public int number(String path, int fallback) {
            return fallback;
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
        public void playOpen(Player who) {
        }

        @Override
        public Player online(UUID memberId) {
            return null;
        }

        @Override
        public String cachedName(UUID memberId) {
            return null;
        }

        @Override
        public FactionPlayer profile(UUID memberId) {
            return null;
        }

        @Override
        public boolean disbanded(UUID clan) {
            return disbanded;
        }
    };

    @Before
    public void installBukkitStandIns() {
        MenuTestStandIns.installBukkit();
        for (int i = 0; i < 30; i++) {
            roster.add(UUID.randomUUID());
        }
        faction.setMembers(new ArrayList<>(roster));
    }

    private MembersMenu open() {
        return new MembersMenu(viewer, faction, host);
    }

    private InventoryClickEvent click(MembersMenu menu, int rawSlot, ClickType clickType, InventoryAction action) {
        InventoryClickEvent event = new InventoryClickEvent(
                MenuTestStandIns.view(menu.getInventory(), viewer), InventoryType.SlotType.CONTAINER, rawSlot,
                clickType, action);
        new MenuListener().onInventoryClick(event);
        return event;
    }

    private InventoryClickEvent plainClick(MembersMenu menu, int slot) {
        return click(menu, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    @Test
    public void nextArrowIsCancelledAndAdvancesOnePage() {
        MembersMenu menu = open();

        InventoryClickEvent event = plainClick(menu, NEXT);

        assertTrue(event.isCancelled());
        assertEquals(2, menu.getPage());
    }

    @Test
    public void aClickWhereTheNextArrowWasOnTheLastPageChangesNothingAndDoesNotRedraw() {
        MembersMenu menu = open();
        plainClick(menu, NEXT);
        int opensBefore = opens;

        InventoryClickEvent event = plainClick(menu, NEXT);

        assertTrue(event.isCancelled());
        assertEquals("the stale arrow must not still turn the page", 2, menu.getPage());
        assertEquals("the stale arrow must not still redraw the menu", opensBefore, opens);
    }

    @Test
    public void aClickWhereThePreviousArrowWasOnPageOneChangesNothingAndDoesNotRedraw() {
        MembersMenu menu = open();
        plainClick(menu, NEXT);
        plainClick(menu, PREVIOUS);
        int opensBefore = opens;

        plainClick(menu, PREVIOUS);

        assertEquals(1, menu.getPage());
        assertEquals("the stale arrow must not still redraw the menu", opensBefore, opens);
    }

    @Test
    public void goingBackRedrawsTheMenuOnce() {
        MembersMenu menu = open();
        plainClick(menu, NEXT);
        int opensBefore = opens;

        plainClick(menu, PREVIOUS);

        assertEquals(1, menu.getPage());
        assertEquals("going back redraws the menu", opensBefore + 1, opens);
    }

    @Test
    public void shiftAndDoubleClicksOnTheArrowsDoNotTurnThePage() {
        MembersMenu menu = open();

        InventoryClickEvent shift = click(menu, NEXT, ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
        InventoryClickEvent dbl = click(menu, NEXT, ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR);

        assertTrue(shift.isCancelled());
        assertTrue(dbl.isCancelled());
        assertEquals(1, menu.getPage());
    }

    @Test
    public void aMemberHeadHasNoActionAndTheClickIsCancelled() {
        MembersMenu menu = open();
        int opensBefore = opens;

        InventoryClickEvent event = plainClick(menu, FIRST_ENTRY);

        assertTrue(event.isCancelled());
        assertEquals(1, menu.getPage());
        assertEquals(opensBefore, opens);
    }

    @Test
    public void theCloseButtonClosesTheViewersInventory() {
        MembersMenu menu = open();

        InventoryClickEvent event = plainClick(menu, CLOSE);

        assertTrue(event.isCancelled());
        assertEquals(1, viewerCloses);
    }

    @Test
    public void aClickInTheViewersOwnInventoryIsCancelledWithoutAnyAction() {
        MembersMenu menu = open();

        InventoryClickEvent event = click(menu, OUTSIDE_THE_MENU, ClickType.LEFT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertEquals(1, menu.getPage());
    }

    @Test
    public void aDisbandedClanClosesTheMenuOnPageTurn() {
        MembersMenu menu = open();
        disbanded = true;

        plainClick(menu, NEXT);

        assertEquals("a disbanded clan's member list must close, not turn the page", 1, menu.getPage());
        assertEquals(1, viewerCloses);
    }
}
