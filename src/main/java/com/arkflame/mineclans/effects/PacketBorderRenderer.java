package com.arkflame.mineclans.effects;

import java.util.List;

import org.bukkit.entity.Player;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.protocol.particle.Particle;
import com.github.retrooper.packetevents.protocol.particle.data.ParticleDustData;
import com.github.retrooper.packetevents.protocol.particle.type.ParticleTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;

/**
 * PacketEvents renderer. Only loaded once the PacketEvents plugin has been
 * detected, so servers without it never link against these classes.
 */
final class PacketBorderRenderer implements BorderRenderer {
    private final PlayerManager players;

    private PacketBorderRenderer() {
        PacketEventsAPI<?> api = PacketEvents.getAPI();
        if (api == null || !api.isInitialized()) {
            throw new IllegalStateException("PacketEvents is not initialized");
        }
        players = api.getPlayerManager();
    }

    static BorderRenderer create() {
        try {
            return new PacketBorderRenderer();
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void draw(Player viewer, List<BorderGeometry.Point> points, double y, BorderRelation relation,
            BorderPalette palette) {
        if (points.isEmpty()) {
            return;
        }
        float[] rgb = palette.dust(relation);
        Particle<?> particle = new Particle<>(ParticleTypes.DUST, new ParticleDustData(1.0f, rgb[0], rgb[1], rgb[2]));
        Vector3f offset = new Vector3f(0.0f, 0.0f, 0.0f);
        for (BorderGeometry.Point point : points) {
            players.sendPacket(viewer, new WrapperPlayServerParticle(particle, true, new Vector3d(point.x, y, point.z),
                    offset, 0.0f, 1));
        }
    }

    @Override
    public void clear(Player viewer) {
        // Particles are transient and disappear on the client on their own.
    }

    @Override
    public void clearAll() {
    }

    @Override
    public void shutdown() {
    }
}
