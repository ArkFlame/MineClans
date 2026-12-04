package com.arkflame.mineclans.menus;

import static com.arkflame.mineclans.menus.MenuClickFakes.NON_PLAIN_CLICKS;
import static com.arkflame.mineclans.menus.MenuClickFakes.click;
import static com.arkflame.mineclans.menus.MenuClickFakes.plainClick;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * Click wiring of the personal bank and its deposit/withdraw screens, through the real
 * {@link com.arkflame.mineclans.modernlib.menus.listeners.MenuListener}. The plugin is replaced by
 * {@link PersonalBankMenu.Host}: the economy, the clan bank and the scheduler are fakes whose completion the test
 * controls, so the in-flight gate can be observed while a move is still running.
 */
public class PersonalBankMenuClickTest {
    private static final int DEPOSIT_SCREEN = 11;
    private static final int WITHDRAW_SCREEN = 15;
    private static final int BALANCE = 13;
    private static final int BANK_CLOSE = 31;
    private static final int HALF = 13;
    private static final int SPECIFIC_AMOUNT = 29;
    private static final int BACK = 31;

    private final MenuClickFakes.Viewer viewer = new MenuClickFakes.Viewer();
    private final Faction clan = new Faction(UUID.randomUUID(), UUID.randomUUID(), "clan", "Clan");
    private final List<String> sent = new ArrayList<>();
    private final List<String> moves = new ArrayList<>();
    private final List<CompletableFuture<Double>> balanceReads = new ArrayList<>();
    private final List<CompletableFuture<String>> pendingMoves = new ArrayList<>();
    private final List<Long> expiryTasks = new ArrayList<>();
    private Faction currentClan;
    private boolean mayWithdraw = true;
    private boolean failNextBalanceRead;
    private boolean throwOnWithdraw;
    private FactionPlayer profile;

    private final PersonalBankMenu.Host host = new PersonalBankMenu.Host() {
        @Override
        public String label(Player who, String path) {
            return path;
        }

        @Override
        public String message(Player who, String path) {
            return path;
        }

        @Override
        public int rows(int fallback) {
            return fallback;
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
        public Faction clanOf(Player who) {
            return currentClan;
        }

        @Override
        public FactionPlayer factionPlayer(Player who) {
            return currentClan == null ? null : profile;
        }

        @Override
        public boolean mayWithdraw(Player who) {
            return mayWithdraw;
        }

        @Override
        public void send(Player who, String text) {
            sent.add(text);
        }

        @Override
        public void playOpen(Player who) {
        }

        @Override
        public void runForEntity(Player who, Runnable task) {
            task.run();
        }

        @Override
        public void runForEntityLater(Player who, Runnable task, long delayTicks) {
            expiryTasks.add(delayTicks);
        }

        @Override
        public CompletableFuture<Double> vaultBalance(Player who) {
            CompletableFuture<Double> read = new CompletableFuture<>();
            balanceReads.add(read);
            if (failNextBalanceRead) {
                failNextBalanceRead = false;
                read.completeExceptionally(new IllegalStateException("vault down"));
            }
            return read;
        }

        @Override
        public CompletableFuture<String> deposit(Player who, double amount) {
            moves.add("deposit=" + amount);
            CompletableFuture<String> move = new CompletableFuture<>();
            pendingMoves.add(move);
            return move;
        }

        @Override
        public CompletableFuture<String> withdraw(Player who, double amount) {
            if (throwOnWithdraw) {
                throw new IllegalStateException("bank locked");
            }
            moves.add("withdraw=" + amount);
            CompletableFuture<String> move = new CompletableFuture<>();
            pendingMoves.add(move);
            return move;
        }
    };

    @Before
    public void setUp() {
        MenuClickFakes.installBukkit();
        clan.setBalance(200.0);
        currentClan = clan;
        profile = new FactionPlayer(viewer.id);
    }

    private PersonalBankMenu bank() {
        return new PersonalBankMenu(viewer.player, host);
    }

    /** Opens the deposit or withdraw screen the way a click on the bank menu does, and returns it. */
    private DepositWithdrawMenu screen(int bankSlot) {
        PersonalBankMenu bank = bank();
        plainClick(bank, viewer, bankSlot);
        return (DepositWithdrawMenu) viewer.lastMenu();
    }

    private void assertNoMoveStarted() {
        assertTrue("no money may move: " + moves, moves.isEmpty());
    }

    // ---- the bank menu -----------------------------------------------------------------------------------------

    @Test
    public void plainLeftClickOnDepositOpensTheDepositScreen() {
        PersonalBankMenu bank = bank();

        InventoryClickEvent event = plainClick(bank, viewer, DEPOSIT_SCREEN);

        assertTrue(event.isCancelled());
        assertEquals(1, viewer.opens);
        assertEquals(EnteringType.DEPOSIT, ((DepositWithdrawMenu) viewer.lastMenu()).enteringType());
    }

    @Test
    public void plainRightClickOnWithdrawOpensTheWithdrawScreen() {
        PersonalBankMenu bank = bank();

        click(bank, viewer, WITHDRAW_SCREEN, ClickType.RIGHT, InventoryAction.PICKUP_ALL);

        assertEquals(1, viewer.opens);
        assertEquals(EnteringType.WITHDRAWAL, ((DepositWithdrawMenu) viewer.lastMenu()).enteringType());
    }

    @Test
    public void shiftDoubleNumberMiddleAndDropClicksOnTheScreenButtonsDoNothing() {
        PersonalBankMenu bank = bank();
        for (Object[] row : NON_PLAIN_CLICKS) {
            InventoryClickEvent event = click(bank, viewer, DEPOSIT_SCREEN, (ClickType) row[0],
                    (InventoryAction) row[1]);
            assertTrue(row[0] + " must be cancelled", event.isCancelled());
        }
        assertEquals(0, viewer.opens);
    }

    @Test
    public void balanceLabelIsInert() {
        PersonalBankMenu bank = bank();

        InventoryClickEvent event = plainClick(bank, viewer, BALANCE);

        assertTrue(event.isCancelled());
        assertEquals(0, viewer.opens);
        assertEquals(0, viewer.closes);
    }

    @Test
    public void closeButtonClosesTheMenu() {
        PersonalBankMenu bank = bank();

        plainClick(bank, viewer, BANK_CLOSE);

        assertEquals(1, viewer.closes);
    }

    @Test
    public void leftClanOrDisbandedClanClosesTheBankInsteadOfOpeningAScreen() {
        PersonalBankMenu bank = bank();
        currentClan = null;

        plainClick(bank, viewer, DEPOSIT_SCREEN);

        assertEquals(0, viewer.opens);
        assertEquals(1, viewer.closes);
        assertEquals(oneLine("factions.bank.no_faction"), sent);
    }

    private static List<String> oneLine(String line) {
        List<String> one = new ArrayList<>();
        one.add(line);
        return one;
    }

    // ---- the deposit and withdraw screens -----------------------------------------------------------------------

    @Test
    public void plainLeftClickOnHalfDepositStartsOneMoveOfHalfTheWallet() {
        DepositWithdrawMenu screen = screen(DEPOSIT_SCREEN);

        InventoryClickEvent event = plainClick(screen, viewer, HALF);

        assertTrue(event.isCancelled());
        assertEquals(1, balanceReads.size());
        balanceReads.get(0).complete(200.0);
        assertEquals(oneLine("deposit=100.0"), moves);
        pendingMoves.get(0).complete("success");
        assertEquals(oneLine("factions.deposit.success_menu"), sent);
    }

    @Test
    public void plainLeftClickOnHalfWithdrawUsesTheClanBalance() {
        DepositWithdrawMenu screen = screen(WITHDRAW_SCREEN);

        plainClick(screen, viewer, HALF);

        assertEquals(oneLine("withdraw=100.0"), moves);
        pendingMoves.get(0).complete("success");
        assertEquals(oneLine("factions.withdraw.success_menu"), sent);
    }

    @Test
    public void nonPlainClicksOnAPercentageButtonDoNothingAndCancel() {
        DepositWithdrawMenu screen = screen(WITHDRAW_SCREEN);
        for (Object[] row : NON_PLAIN_CLICKS) {
            InventoryClickEvent event = click(screen, viewer, HALF, (ClickType) row[0], (InventoryAction) row[1]);
            assertTrue(row[0] + " must be cancelled", event.isCancelled());
        }
        assertEquals(0, balanceReads.size());
        assertNoMoveStarted();
    }

    @Test
    public void inFlightGatePreventsADoubleActionUntilTheMoveEnds() {
        DepositWithdrawMenu screen = screen(DEPOSIT_SCREEN);

        plainClick(screen, viewer, HALF);
        plainClick(screen, viewer, HALF);
        assertEquals("a second click while the balance read runs is refused", 1, balanceReads.size());

        balanceReads.get(0).complete(200.0);
        plainClick(screen, viewer, HALF);
        assertEquals("a second click while the move runs is refused", 1, moves.size());

        pendingMoves.get(0).complete("success");
        plainClick(screen, viewer, HALF);
        assertEquals("the slot is released when the move ends", 2, balanceReads.size());
    }

    @Test
    public void staleWithdrawRoleIsRefusedWithNoMove() {
        DepositWithdrawMenu screen = screen(WITHDRAW_SCREEN);
        mayWithdraw = false;

        plainClick(screen, viewer, HALF);

        assertNoMoveStarted();
        assertTrue(sent.get(0).endsWith("factions.withdraw.no_permission"));
    }

    @Test
    public void leavingTheClanClosesTheScreenWithNoMove() {
        DepositWithdrawMenu screen = screen(DEPOSIT_SCREEN);
        currentClan = null;

        plainClick(screen, viewer, HALF);

        assertEquals(1, viewer.closes);
        assertEquals(0, balanceReads.size());
        assertNoMoveStarted();
    }

    @Test
    public void failedBalanceReadReportsTheErrorAndReleasesTheSlot() {
        DepositWithdrawMenu screen = screen(DEPOSIT_SCREEN);
        failNextBalanceRead = true;

        plainClick(screen, viewer, HALF);

        assertEquals(oneLine("factions.deposit.error"), sent);
        plainClick(screen, viewer, HALF);
        assertEquals("the slot must be free again after a failed read", 2, balanceReads.size());
    }

    @Test
    public void synchronousMoveFailureReportsTheErrorAndReleasesTheSlot() {
        DepositWithdrawMenu screen = screen(WITHDRAW_SCREEN);
        throwOnWithdraw = true;

        plainClick(screen, viewer, HALF);

        assertEquals(oneLine("factions.withdraw.error"), sent);
        throwOnWithdraw = false;
        plainClick(screen, viewer, HALF);
        assertEquals("a move that could not start must not lock the player out", oneLine("withdraw=100.0"), moves);
    }

    @Test
    public void specificAmountButtonArmsOnePromptAndMovesNothing() {
        DepositWithdrawMenu screen = screen(DEPOSIT_SCREEN);

        InventoryClickEvent event = plainClick(screen, viewer, SPECIFIC_AMOUNT);

        assertTrue(event.isCancelled());
        assertEquals(1, viewer.closes);
        assertEquals(1, expiryTasks.size());
        assertTrue(sent.get(0).endsWith("factions.bank.type_amount"));
        assertNoMoveStarted();
    }

    @Test
    public void backButtonReturnsToTheBankMenu() {
        DepositWithdrawMenu screen = screen(DEPOSIT_SCREEN);

        plainClick(screen, viewer, BACK);

        assertEquals("the screen opened by the bank click plus the back click", 2, viewer.opens);
        assertTrue(viewer.lastMenu() instanceof PersonalBankMenu);
    }

    @Test
    public void disbandOnTheScreenClosesItAndMovesNothing() {
        DepositWithdrawMenu screen = screen(WITHDRAW_SCREEN);
        currentClan = null;

        plainClick(screen, viewer, HALF);

        assertEquals(1, viewer.closes);
        assertFalse(sent.isEmpty());
        assertNoMoveStarted();
    }
}
