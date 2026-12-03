package com.arkflame.mineclans.effects;

import org.bukkit.entity.Player;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.protocol.potion.PotionTypes;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEffect;

/**
 * Applies a client-side glowing outline through packets. Only loaded once the
 * PacketEvents plugin has been detected.
 */
final class PacketGlowRenderer implements GlowRenderer {
    private static final byte FLAGS = (byte) 0x03; // ambient + visible particles, no icon
    private final PlayerManager players;

    private PacketGlowRenderer() {
        PacketEventsAPI<?> api = PacketEvents.getAPI();
        if (api == null || !api.isInitialized()) {
            throw new IllegalStateException("PacketEvents is not initialized");
        }
        players = api.getPlayerManager();
    }

    static GlowRenderer create() {
        try {
            return new PacketGlowRenderer();
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void glow(Player viewer, Player target, int durationTicks) {
        if (viewer.equals(target)) {
            return;
        }
        int duration = Math.max(1, durationTicks);
        players.sendPacket(viewer, new WrapperPlayServerEntityEffect(target.getEntityId(), PotionTypes.GLOWING, 0,
                duration, FLAGS));
    }

    @Override
    public void shutdown() {
    }
}
