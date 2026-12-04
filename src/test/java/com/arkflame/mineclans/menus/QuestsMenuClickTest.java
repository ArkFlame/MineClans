package com.arkflame.mineclans.menus;

import static com.arkflame.mineclans.menus.MenuClickFakes.NON_PLAIN_CLICKS;
import static com.arkflame.mineclans.menus.MenuClickFakes.click;
import static com.arkflame.mineclans.menus.MenuClickFakes.plainClick;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;

/**
 * Click wiring of the quests menu, through the real {@link com.arkflame.mineclans.modernlib.menus.listeners.MenuListener}.
 * The plugin is replaced by {@link QuestsMenu.Host}. The menu pages 21 quests per page; 30 quests make two pages.
 */
public class QuestsMenuClickTest {
    private static final int QUEST_ICON = 9;
    private static final int PREVIOUS = 48;
    private static final int NEXT = 50;

    private final MenuClickFakes.Viewer viewer = new MenuClickFakes.Viewer();
    private final Faction faction = new Faction(UUID.randomUUID(), UUID.randomUUID(), "clan", "Clan");
    private final List<QuestsMenu.Entry> entries = new ArrayList<>();
    private UUID currentClan = faction.getId();
    private boolean disbanded;

    private final QuestsMenu.Host host = new QuestsMenu.Host() {
        @Override
        public String text(Player who, String key, String... placeholders) {
            return key;
        }

        @Override
        public List<QuestsMenu.Entry> entries(Faction clan) {
            return entries;
        }

        @Override
        public UUID currentClan(Player who) {
            return currentClan;
        }

        @Override
        public boolean disbanded(UUID clan) {
            return disbanded;
        }
    };

    @Before
    public void setUp() {
        MenuClickFakes.installBukkit();
        for (int i = 0; i < 30; i++) {
            entries.add(new QuestsMenu.Entry("quest" + i, "do it", 0, 10, false, false, true, 0, 0, 0));
        }
    }

    private QuestsMenu open(int page) {
        return new QuestsMenu(host, faction, viewer.player, page);
    }

    @Test
    public void plainLeftClickOnNextOpensTheNextPage() {
        QuestsMenu menu = open(1);

        InventoryClickEvent event = plainClick(menu, viewer, NEXT);

        assertTrue(event.isCancelled());
        assertEquals(1, viewer.opens);
        assertEquals(2, ((QuestsMenu) viewer.lastMenu()).page());
    }

    @Test
    public void plainRightClickOnNextAlsoOpensTheNextPage() {
        QuestsMenu menu = open(1);

        InventoryClickEvent event = click(menu, viewer, NEXT, ClickType.RIGHT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertEquals(1, viewer.opens);
    }

    @Test
    public void shiftDoubleNumberMiddleAndDropClicksOnNextDoNothing() {
        QuestsMenu menu = open(1);
        for (Object[] row : NON_PLAIN_CLICKS) {
            InventoryClickEvent event = click(menu, viewer, NEXT, (ClickType) row[0], (InventoryAction) row[1]);
            assertTrue(row[0] + " must be cancelled", event.isCancelled());
        }
        assertEquals("no non-plain click may page", 0, viewer.opens);
    }

    @Test
    public void previousOnTheFirstPageIsInert() {
        QuestsMenu menu = open(1);

        InventoryClickEvent event = plainClick(menu, viewer, PREVIOUS);

        assertTrue(event.isCancelled());
        assertEquals(0, viewer.opens);
    }

    @Test
    public void previousOnTheSecondPageGoesBack() {
        QuestsMenu menu = open(2);

        plainClick(menu, viewer, PREVIOUS);

        assertEquals(1, viewer.opens);
        assertEquals(1, ((QuestsMenu) viewer.lastMenu()).page());
    }

    @Test
    public void nextOnTheLastPageIsInert() {
        QuestsMenu menu = open(2);

        plainClick(menu, viewer, NEXT);

        assertEquals(0, viewer.opens);
    }

    @Test
    public void questIconIsCancelledAndDoesNothing() {
        QuestsMenu menu = open(1);

        InventoryClickEvent event = plainClick(menu, viewer, QUEST_ICON);

        assertTrue(event.isCancelled());
        assertEquals(0, viewer.opens);
        assertEquals(0, viewer.closes);
    }

    @Test
    public void staleMenuAfterLeavingTheClanClosesAndDoesNotPage() {
        QuestsMenu menu = open(1);
        currentClan = UUID.randomUUID();

        plainClick(menu, viewer, NEXT);

        assertEquals("the other clan's quests must not be shown", 0, viewer.opens);
        assertEquals(1, viewer.closes);
    }

    @Test
    public void menuOpenedWithNoClanAnymoreClosesAndDoesNotPage() {
        QuestsMenu menu = open(1);
        currentClan = null;

        plainClick(menu, viewer, NEXT);

        assertEquals(0, viewer.opens);
        assertEquals(1, viewer.closes);
    }

    @Test
    public void disbandClosesTheMenuOnTheNextClick() {
        QuestsMenu menu = open(1);
        disbanded = true;
        currentClan = null;

        plainClick(menu, viewer, NEXT);

        assertEquals(0, viewer.opens);
        assertEquals(1, viewer.closes);
    }

    @Test
    public void clickOutsideTheMenuIsCancelledWithoutAction() {
        QuestsMenu menu = open(1);

        InventoryClickEvent event = plainClick(menu, viewer, 60);

        assertNotNull(event);
        assertTrue(event.isCancelled());
        assertEquals(0, viewer.opens + viewer.closes);
    }
}
