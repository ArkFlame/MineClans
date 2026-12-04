package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.menus.listeners.MenuListener;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.services.UpgradesService.Requirement;
import com.arkflame.mineclans.services.UpgradesService.Tier;

/**
 * Click table of the upgrades menu, driven through the real {@link MenuListener} with Bukkit click events. The plugin,
 * the upgrades service and the economy are replaced by {@link UpgradesMenu.Host}; the Bukkit server, player and
 * inventory are proxies. Every click is cancelled; only a plain click may purchase.
 */
public class UpgradesMenuClickTest {
    private static final int SIZE = 45;
    private static final int CLOSE = UpgradesMenuLayout.closeSlot(SIZE);
    private static final int MEMBER_CAP_SLOT = UpgradesMenuLayout.iconSlots(SIZE, 4)[0];
    private static final int OUTSIDE_THE_MENU = 60;

    private final List<String> sent = new ArrayList<>();
    private final List<String> upgradeCalls = new ArrayList<>();
    private final List<String> failSounds = new ArrayList<>();
    private int viewerCloses;
    private boolean canPurchase = true;
    private boolean disbanded;
    private boolean maxLevel;
    /** The purchase gate the real service holds per clan, so a double click is tested against it. */
    private final Faction faction = new Faction(UUID.randomUUID(), UUID.randomUUID(), "clan", "Clan");
    private final Tier tier = tier(5);

    private final UUID viewerId = UUID.randomUUID();
    private final Player viewer = MenuTestStandIns.proxy(Player.class, (self, method, args) -> {
        switch (method.getName()) {
            case "getUniqueId":
                return viewerId;
            case "closeInventory":
                viewerCloses++;
                return null;
            default:
                return MenuTestStandIns.zeroOrFalse(method);
        }
    });

    private final UpgradesMenu.Host host = new UpgradesMenu.Host() {
        @Override
        public String text(Player who, String path) {
            return path;
        }

        @Override
        public String title(Player who, Faction clan) {
            return "title";
        }

        @Override
        public int rows(int fallback) {
            return 5;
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
        public void send(Player who, String text) {
            sent.add(text);
        }

        @Override
        public void playOpen(Player who) {
        }

        @Override
        public void playFail(Player who) {
            failSounds.add("fail");
        }

        @Override
        public boolean disbanded(UUID clan) {
            return disbanded;
        }

        @Override
        public boolean canPurchase(Faction clan, Player who) {
            return canPurchase;
        }

        @Override
        public Tier nextTier(Faction clan, UpgradeType type) {
            return maxLevel ? null : tier;
        }

        @Override
        public CompletableFuture<List<Requirement>> canUpgradeAsync(Faction clan, Player who, Tier next) {
            return CompletableFuture.completedFuture(Collections.emptyList());
        }

        @Override
        public void upgrade(Faction clan, Player who, UpgradeType type, Tier next, Runnable refresh) {
            upgradeCalls.add(type.key());
            // The real service holds the clan's purchase gate until the attempt ends. A second click is refused here.
            if (clan.beginUpgrade()) {
                upgradeCalls.add("started");
            }
        }

        @Override
        public void runForEntity(Player who, Runnable task) {
            task.run();
        }

        @Override
        public boolean isOpenFor(Player who, UpgradesMenu menu) {
            return true;
        }

        @Override
        public void warn(String message) {
        }
    };

    @Before
    public void installBukkitStandIns() {
        MenuTestStandIns.installBukkit();
    }

    private static Tier tier(int value) {
        try {
            Constructor<Tier> constructor = Tier.class.getDeclaredConstructor(int.class, double.class, int.class,
                    int.class, List.class);
            constructor.setAccessible(true);
            return constructor.newInstance(value, 0D, 0, 0, Collections.emptyList());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private UpgradesMenu open() {
        return new UpgradesMenu(viewer, faction, host);
    }

    private InventoryClickEvent click(UpgradesMenu menu, int rawSlot, ClickType clickType, InventoryAction action) {
        InventoryClickEvent event = new InventoryClickEvent(
                MenuTestStandIns.view(menu.getInventory(), viewer), InventoryType.SlotType.CONTAINER, rawSlot,
                clickType, action);
        new MenuListener().onInventoryClick(event);
        return event;
    }

    private InventoryClickEvent plainClick(UpgradesMenu menu, int slot) {
        return click(menu, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    @Test
    public void aLeaderPlainClickIsCancelledAndCallsTheFlowOnce() {
        UpgradesMenu menu = open();

        InventoryClickEvent event = plainClick(menu, MEMBER_CAP_SLOT);

        assertTrue(event.isCancelled());
        assertEquals(Arrays.asList(upgradeKey(), "started"), upgradeCalls);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void aDoubleClickDoesNotDoublePurchaseBecauseTheClanGateHoldsTheFirstAttempt() {
        UpgradesMenu menu = open();

        plainClick(menu, MEMBER_CAP_SLOT);
        plainClick(menu, MEMBER_CAP_SLOT);

        assertEquals("both clicks reach the flow, the gate lets only one start",
                1, upgradeCalls.stream().filter("started"::equals).count());
        assertFalse(faction.beginUpgrade());
    }

    @Test
    public void everyNonPlainClickIsCancelledAndNeverPurchases() {
        UpgradesMenu menu = open();
        Object[][] table = {
            {ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.SHIFT_RIGHT, InventoryAction.MOVE_TO_OTHER_INVENTORY},
            {ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR},
            {ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP},
            {ClickType.MIDDLE, InventoryAction.CLONE_STACK},
            {ClickType.DROP, InventoryAction.DROP_ONE_SLOT},
        };
        for (Object[] row : table) {
            InventoryClickEvent event = click(menu, MEMBER_CAP_SLOT, (ClickType) row[0], (InventoryAction) row[1]);
            assertTrue(row[0] + " must be cancelled", event.isCancelled());
        }
        assertTrue("a non-plain click must not purchase: " + upgradeCalls, upgradeCalls.isEmpty());
    }

    @Test
    public void rightClickIsAPlainClickAndPurchases() {
        UpgradesMenu menu = open();

        InventoryClickEvent event = click(menu, MEMBER_CAP_SLOT, ClickType.RIGHT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertFalse(upgradeCalls.isEmpty());
    }

    @Test
    public void aNonLeaderClickIsRefusedClosesTheMenuAndNeverPurchases() {
        canPurchase = false;
        UpgradesMenu menu = open();

        InventoryClickEvent event = plainClick(menu, MEMBER_CAP_SLOT);

        assertTrue(event.isCancelled());
        assertTrue(upgradeCalls.isEmpty());
        assertEquals(Collections.singletonList("features.upgrades.leader-only"), sent);
        assertEquals(1, viewerCloses);
    }

    @Test
    public void aLeaderDemotedAfterOpeningIsRefusedOnTheNextClick() {
        UpgradesMenu menu = open();
        canPurchase = false;

        plainClick(menu, MEMBER_CAP_SLOT);

        assertTrue("a stale menu must not purchase after a demotion", upgradeCalls.isEmpty());
        assertEquals(1, viewerCloses);
    }

    @Test
    public void aDisbandedClanClosesTheMenuAndNeverPurchases() {
        UpgradesMenu menu = open();
        disbanded = true;

        plainClick(menu, MEMBER_CAP_SLOT);

        assertTrue(upgradeCalls.isEmpty());
        assertEquals(1, viewerCloses);
    }

    @Test
    public void aMaxLevelClickSaysSoPlaysTheFailSoundAndNeverPurchases() {
        maxLevel = true;
        UpgradesMenu menu = open();

        InventoryClickEvent event = plainClick(menu, MEMBER_CAP_SLOT);

        assertTrue(event.isCancelled());
        assertTrue(upgradeCalls.isEmpty());
        assertEquals(Collections.singletonList("features.upgrades.max-level"), sent);
        assertEquals(1, failSounds.size());
    }

    @Test
    public void theCloseButtonClosesTheViewersInventory() {
        UpgradesMenu menu = open();

        InventoryClickEvent event = plainClick(menu, CLOSE);

        assertTrue(event.isCancelled());
        assertEquals(1, viewerCloses);
        assertTrue(upgradeCalls.isEmpty());
    }

    @Test
    public void aClickInTheViewersOwnInventoryIsCancelledWithoutAnyAction() {
        UpgradesMenu menu = open();

        InventoryClickEvent event = click(menu, OUTSIDE_THE_MENU, ClickType.LEFT, InventoryAction.PICKUP_ALL);

        assertTrue(event.isCancelled());
        assertTrue(upgradeCalls.isEmpty());
        assertTrue(sent.isEmpty());
    }

    private static String upgradeKey() {
        return UpgradeType.MEMBER_CAP.key();
    }
}
