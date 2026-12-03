package com.arkflame.mineclans.tasks;

import java.util.Iterator;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.buff.ActiveBuff;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.tasks.ModernTask;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.Titles;

public class BuffExpireTask extends ModernTask {
    public BuffExpireTask() {
        super(MineClans.getInstance(), 20L, true);
    }

    @Override
    public void run() {
        Iterator<ActiveBuff> iterator = MineClans.getInstance().getBuffManager().getActiveBuffs().iterator();
        while (iterator.hasNext()) {
            ActiveBuff activeBuff = iterator.next();
            if (!activeBuff.isActive()) {
                iterator.remove();
                Faction faction = activeBuff.getFaction();
                if (faction != null) {
                    faction.removeBuff(activeBuff);
                    faction.forEachOnlinePlayer(player -> {
                        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
                        String buff = activeBuff.getDisplayName();
                        Titles.sendTitle(player, messages.getText("factions.buffs.expired.title", "%buff%", buff),
                                messages.getText("factions.buffs.expired.subtitle", "%buff%", buff), 0, 0, 0);
                        ChatColors.sendMessage(player, messages.getText("factions.buffs.expired.msg", "%buff%", buff));
                    });
                }
            }
        }
    }

}
