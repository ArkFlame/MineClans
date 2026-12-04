package com.arkflame.mineclans.buff;

import java.util.List;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.EconomyThread;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.MelodyUtil.Melody;
import com.arkflame.mineclans.utils.MelodyUtil;
import com.arkflame.mineclans.utils.Titles;

import net.milkbowl.vault.economy.Economy;

public class Buff {
    private String name;
    private String displayName;
    private List<String> lore;
    private List<BuffEffect> effects;
    private double price;
    private int slot;
    private String material;

    public Buff(String name, String displayName, List<String> lore, List<BuffEffect> effects, double price, int slot,
            String material) {
        this.name = name;
        this.displayName = displayName;
        this.lore = lore;
        this.effects = effects;
        this.price = price;
        this.slot = slot;
        this.material = material;
    }

    public String getName() {
        return name;
    }

    public String getDisplayName() {
        return displayName;
    }

    public List<String> getLore() {
        return lore;
    }

    public List<BuffEffect> getEffects() {
        return effects;
    }

    public double getPrice() {
        return price;
    }

    public int getSlot() {
        return slot;
    }

    public String getMaterial() {
        return material;
    }

    public boolean withdraw(Player player) {
        double price = getPrice();
        if (price > 0) {
            // Vault runs on the server thread: a purchase can be reached from a menu or an async continuation.
            boolean affordable = EconomyThread.server().await(() -> {
                Economy economy = MineClans.getInstance().getVaultEconomy();
                if (!economy.has(player, price)) {
                    return false;
                }
                economy.withdrawPlayer(player, price);
                return true;
            });
            if (!affordable) {
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("factions.buffs.no_money").replace("%price%", String.valueOf(price)).replace("%buff%", displayName));
                return false;
            }
        }
        return true;
    }

    public void giveEffects(Faction faction) {
        for (BuffEffect effect : getEffects()) {
            ActiveBuff activeBuff = faction.addBuff(new ActiveBuff(this, effect.getType(), effect.getAmplifier(),
                    effect.getDuration() * 1000, faction));
            MineClans.getInstance().getBuffManager().getActiveBuffs().add(activeBuff);
            activeBuff.giveEffectToFaction();
        }
    }

    public void notify(String playerName, Faction faction) {
        faction.forEachOnlinePlayer(player -> {
            ConfigWrapper messages = MineClans.getInstance().getMessages(player);
            String base = "factions.buffs.activated_other.";
            String[] placeholders = {"%player%", playerName, "%buff%", getDisplayName()};
            ChatColors.sendMessage(player, messages.getText(base + "msg", placeholders));
            Titles.sendTitle(player, messages.getText(base + "title"),
                    messages.getText(base + "subtitle", placeholders), 10, 40, 10);
            MelodyUtil.playMelody(MineClans.getInstance(), player, Melody.BUFF_ACTIVE);
        });
    }
}
