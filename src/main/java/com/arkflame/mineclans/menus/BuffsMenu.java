package com.arkflame.mineclans.menus;

import java.util.Collection;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.buff.Buff;
import com.arkflame.mineclans.menus.items.BuffItem;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.utils.Materials;

public class BuffsMenu extends Menu {
    /** A buy click charges the clan bank; only a plain click may start one. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }


    /** Built per viewer so the title follows that player's language. */
    public BuffsMenu(Player viewer, Collection<Buff> buffs) {
        super(MineClans.getInstance().getMessages(viewer).getText("menus.buffs.title"), 5);

        // Set buffs in the menu
        for (Buff buff : buffs) {
            setItem(buff.getSlot(), new BuffItem(buff));
        }

        // Set background
        setBackground(Materials.get("STAINED_GLASS_PANE", "GRAY_STAINED_GLASS_PANE"), (short) 7, " ");
    }
    
}
