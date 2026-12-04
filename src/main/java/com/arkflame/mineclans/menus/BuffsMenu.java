package com.arkflame.mineclans.menus;

import java.util.Collection;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.buff.Buff;
import com.arkflame.mineclans.menus.items.BuffItem;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.utils.Materials;

/**
 * Buff shop. Every buff item reads the plugin through {@link BuffItem.Host}; this menu reads only the title and the
 * item host from {@link Host}, so the click wiring runs in tests without the plugin singleton.
 */
public final class BuffsMenu extends Menu {
    /** What the menu reads from the plugin: the localised title and the host for each buff item. */
    interface Host {
        String title(Player viewer);

        BuffItem.Host items();

        static Host live() {
            return new LiveHost();
        }
    }

    /** A buy click charges the clan bank; only a plain click may start one. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    /** Built per viewer so the title follows that player's language. */
    public BuffsMenu(Player viewer, Collection<Buff> buffs) {
        this(viewer, buffs, Host.live());
    }

    BuffsMenu(Player viewer, Collection<Buff> buffs, Host host) {
        super(host.title(viewer), 5);

        // Set buffs in the menu
        for (Buff buff : buffs) {
            setItem(buff.getSlot(), new BuffItem(buff, host.items()));
        }

        // Set background
        setBackground(Materials.get("STAINED_GLASS_PANE", "GRAY_STAINED_GLASS_PANE"), (short) 7, " ");
    }

    private static final class LiveHost implements Host {
        @Override
        public String title(Player viewer) {
            return MineClans.getInstance().getMessages(viewer).getText("menus.buffs.title");
        }

        @Override
        public BuffItem.Host items() {
            return BuffItem.Host.live();
        }
    }
}
