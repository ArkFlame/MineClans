package com.arkflame.mineclans.menus.items;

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

    private Buff buff;

    public BuffItem(Buff buff) {
        super(Materials.get(buff.getMaterial(), "PAPER"), 1, (short) 0,
                buff.getDisplayName(), buff.getLore());
        this.buff = buff;
    }

    @Override
    public void onClick(Player player, int slot) {
        MineClans.runForEntity(player, () -> {
            if (buff == null) {
                return;
            }
            if (!MineClans.getInstance().isVaultHooked()) {
                activate(player, 0);
                return;
            }
            double price = buff.getPrice();
            // The click stays on this region; the Vault charge hops to the server thread and does not block here.
            // The continuation returns to the player's region before any message or effect.
            final Buff clicked = buff;
            if (!PAYMENT.tryBegin(player.getUniqueId())) {
                // A charge for this player is already running; a second click must not charge again.
                return;
            }
            clicked.withdraw(player).whenComplete((paid, error) -> PAYMENT.end(player.getUniqueId()))
                    .thenAccept(paid -> MineClans.runForEntity(player, () -> {
                if (!paid) {
                    clicked.sendNoMoney(player);
                    return;
                }
                activate(player, price);
            })).exceptionally(error -> {
                MineClans.getInstance().getLogger().log(java.util.logging.Level.WARNING,
                        "MineClans could not charge the buff " + clicked.getName(), error);
                return null;
            });
        });
    }

    /** Applies the buff after payment. Call on the player's region thread. */
    private void activate(Player player, double price) {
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

        Faction faction = MineClans.getInstance().getAPI().getFaction(player);
        if (faction == null) {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("factions.buffs.no_faction"));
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
}
