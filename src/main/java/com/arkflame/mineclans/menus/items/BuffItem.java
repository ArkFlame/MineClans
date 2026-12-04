package com.arkflame.mineclans.menus.items;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.buff.Buff;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.services.BankClickGate;
import com.arkflame.mineclans.utils.Materials;

public class BuffItem extends MenuItem {
    /** One buff charge in flight per player, so two quick clicks charge once. */
    private static final BankClickGate PAYMENT = new BankClickGate();

    /** Everything a buy click reads from or does to the plugin. The live server supplies {@link #live()}. */
    public interface Host {
        /** Runs the task on the player's region thread (or inline when that is already the current thread). */
        void runForEntity(Player player, Runnable task);

        boolean vaultHooked();

        /** The clan the player belongs to right now, or null. */
        Faction factionOf(Player player);

        /** Withdraws the buff price; completes with true when the buff may be activated. */
        CompletableFuture<Boolean> charge(Buff buff, Player player);

        void sendNoFaction(Player player);

        void sendNoMoney(Player player, Buff buff);

        /** Applies the buff to the player's clan after payment. Call on the player's region thread. */
        void activate(Player player, Buff buff, double price);

        void chargeFailed(Buff buff, Throwable error);

        static Host live() {
            return new LiveHost();
        }
    }

    private final Buff buff;
    private final Host host;

    public BuffItem(Buff buff) {
        this(buff, Host.live());
    }

    public BuffItem(Buff buff, Host host) {
        super(Materials.get(buff.getMaterial(), "PAPER"), 1, (short) 0,
                buff.getDisplayName(), buff.getLore());
        this.buff = buff;
        this.host = host;
    }

    @Override
    public void onClick(Player player, int slot) {
        host.runForEntity(player, () -> {
            if (buff == null) {
                return;
            }
            final Buff clicked = buff;
            // Refuse before any charge: a player with no clan would otherwise pay for a buff that is never applied.
            if (host.factionOf(player) == null) {
                host.sendNoFaction(player);
                return;
            }
            if (!host.vaultHooked()) {
                host.activate(player, clicked, 0);
                return;
            }
            double price = clicked.getPrice();
            UUID playerId = player.getUniqueId();
            if (!PAYMENT.tryBegin(playerId)) {
                // A charge for this player is already running; a second click must not charge again.
                return;
            }
            // The click stays on this region; the Vault charge hops to the server thread and does not block here.
            // The continuation returns to the player's region before any message or effect.
            host.charge(clicked, player).whenComplete((paid, error) -> PAYMENT.end(playerId))
                    .thenAccept(paid -> host.runForEntity(player, () -> {
                        if (!paid) {
                            host.sendNoMoney(player, clicked);
                            return;
                        }
                        host.activate(player, clicked, price);
                    })).exceptionally(error -> {
                        host.chargeFailed(clicked, error);
                        return null;
                    });
        });
    }

    /** The server-backed host: every call goes to the live plugin, as the item did before the seam. */
    private static final class LiveHost implements Host {
        @Override
        public void runForEntity(Player player, Runnable task) {
            MineClans.runForEntity(player, task);
        }

        @Override
        public boolean vaultHooked() {
            return MineClans.getInstance().isVaultHooked();
        }

        @Override
        public Faction factionOf(Player player) {
            return MineClans.getInstance().getAPI().getFaction(player);
        }

        @Override
        public CompletableFuture<Boolean> charge(Buff buff, Player player) {
            return buff.withdraw(player);
        }

        @Override
        public void sendNoFaction(Player player) {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("factions.buffs.no_faction"));
        }

        @Override
        public void sendNoMoney(Player player, Buff buff) {
            buff.sendNoMoney(player);
        }

        @Override
        public void activate(Player player, Buff buff, double price) {
            ConfigWrapper messages = MineClans.getInstance().getMessages(player);
            String msg = messages.getString("factions.buffs.activated");
            if (price > 0) {
                msg = msg
                        .replace("%activated_price%",
                                messages.getString("factions.buffs.activated_price"))
                        .replace("%price%", String.valueOf(price));
            } else {
                msg = msg.replace("%activated_price%", "");
            }
            msg = msg.replace("%buff%", buff.getDisplayName());
            ChatColors.sendMessage(player, ChatColors.color(msg));

            Faction faction = factionOf(player);
            if (faction == null) {
                sendNoFaction(player);
                return;
            }
            buff.giveEffects(faction);
            buff.notify(player.getName(), faction);
            if (MineClans.getInstance().getRedisProvider() != null) {
                final Faction buffFaction = faction;
                final String buffName = buff.getName();
                final String playerName = player.getName();
                MineClans.runAsync(() -> MineClans.getInstance().getRedisProvider().activateBuff(
                        buffFaction.getId(), playerName, buffName));
            }
            player.closeInventory();
        }

        @Override
        public void chargeFailed(Buff buff, Throwable error) {
            MineClans.getInstance().getLogger().log(java.util.logging.Level.WARNING,
                    "MineClans could not charge the buff " + buff.getName(), error);
        }
    }
}
