package com.arkflame.mineclans.modernlib.utils;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;

public class Players {
    public static void setFlying(Player player, boolean flying) {
        if (player == null) {
            return;
        }
        MineClans.runForEntity(player, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (player.getAllowFlight() != flying) {
                player.setAllowFlight(flying);
            }
            if (player.isFlying() != flying) {
                player.setFlying(flying);
            }
        });
    }

    public static void clearInventory(Player player) {
        player.getInventory().setArmorContents(null);
        player.getInventory().clear();
    }

    public static void sendMessage(Player player, List<String> textList) {
        for (String text : textList) {
            ChatColors.sendMessage(player, text);
        }
    }

    public static void heal(Player player) {
        player.setHealth(20D);
        player.setFoodLevel(20);
    }

    public static void teleport(Player player, Location location) {
        if (player == null || location == null) {
            return;
        }
        if (!player.isOnline()) {
            return;
        }
        MineClans.teleport(player, location);
    }
}
