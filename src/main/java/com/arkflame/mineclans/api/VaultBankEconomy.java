package com.arkflame.mineclans.api;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.scheduler.EconomyThread;

import net.milkbowl.vault.economy.Economy;

/**
* A {@link BankEconomy} over a Vault {@link Economy} supplied on each call. A null provider is a failed call, never a
* NullPointerException.
* Every Vault call runs on the server thread through {@link EconomyThread}. Each method uses the blocking
* {@link EconomyThread#await} form, so call it only from an async or database thread. Region and main-thread callers use
* the non-blocking {@code MineClansAPI.withdrawAsync} and {@code depositAsync} instead.
*
* <p>Outcome mapping (see {@link BankEconomy} for the contract):
* <ul>
* <li>Vault answers SUCCESS: {@code true}. Any other answer, including a null response: {@code false}.</li>
* <li>The hop was refused before the call started (no scheduler): {@link BankEconomy.NotStarted}. Vault never saw it.</li>
* <li>Vault threw: the exception escapes unchanged. The call may have run, so it is uncertain.</li>
* <li>The wait was interrupted: an {@code IllegalStateException} escapes. The call may still run later, so it is
* uncertain too.</li>
* </ul>
*/
final class VaultBankEconomy implements BankEconomy {
private final Supplier<Economy> economy;
private final EconomyThread thread;

VaultBankEconomy(Supplier<Economy> economy) {
this(economy, EconomyThread.server());
}

VaultBankEconomy(Supplier<Economy> economy, EconomyThread thread) {
this.economy = economy;
this.thread = thread;
}

/** A missing provider (Vault unhooked or unregistered) is a failed call, never a NullPointerException. */
@Override
public boolean has(Player player, double amount) {
return attempt(vault -> vault.has(player, amount));
}

@Override
public boolean withdraw(Player player, double amount) {
return attempt(vault -> ClanBankOps.succeeded(vault.withdrawPlayer(player, amount)));
}

@Override
public boolean deposit(Player player, double amount) {
return attempt(vault -> ClanBankOps.succeeded(vault.depositPlayer(player, amount)));
}

/**
 * Runs one Vault call on the server thread and returns its answer. Rethrows what Vault threw, except that a refused
 * hop becomes {@link NotStarted}. The {@code started} flag separates the two: it is set only once the call is on the
 * server thread, so a rejection that happened before that point cannot have moved money.
 */
private boolean attempt(Function<Economy, Boolean> call) {
    AtomicBoolean started = new AtomicBoolean(false);
    try {
        return thread.await(() -> {
            Economy vault = economy.get();
            if (vault == null) {
                return false;
            }
            started.set(true);
            return call.apply(vault);
        });
    } catch (RejectedExecutionException refused) {
        if (!started.get()) {
            throw new NotStarted(refused);
        }
        throw refused;
    }
}
}
