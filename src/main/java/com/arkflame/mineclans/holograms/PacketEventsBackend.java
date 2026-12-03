package com.arkflame.mineclans.holograms;

import static com.github.retrooper.packetevents.manager.server.ServerVersion.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnLivingEntity;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;

final class PacketEventsBackend implements HologramBackend {
    private static final AtomicInteger NEXT_ID = new AtomicInteger(-1);
    private final PlayerManager players;
    private final ServerVersion version;

    PacketEventsBackend() {
        PacketEventsAPI<?> api = PacketEvents.getAPI();
        if (api == null || !api.isInitialized()) {
            throw new IllegalStateException("PacketEvents is not initialized");
        }
        players = api.getPlayerManager();
        version = api.getServerManager().getVersion();
    }

    @Override
    public boolean followsViewer() {
        return true;
    }

    @Override
    public Removal show(Player player, Location location, List<String> lines) {
        // These wrappers are encoded in the server protocol, before any client translation.
        boolean display = !version.isOlderThan(V_1_19_4);
        int[] ids = new int[display ? 1 : lines.size()];
        List<PacketWrapper<?>> packets = new ArrayList<>(2 * ids.length);
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i] = NEXT_ID.getAndDecrement();
            UUID uuid = UUID.randomUUID();
            List<EntityData<?>> data = display ? displayData(String.join("\n", lines)) : armorStandData(lines.get(i));
            // An armor stand's name is above its head; align the name, not its feet.
            Vector3d position = new Vector3d(location.getX(),
                    location.getY() - (display ? 0 : 2.0 + i * 0.28), location.getZ());
            if (version.isOlderThan(V_1_19)) {
                packets.add(new WrapperPlayServerSpawnLivingEntity(id, uuid, EntityTypes.ARMOR_STAND,
                        position, 0, 0, 0, new Vector3d(0, 0, 0), data));
            } else {
                packets.add(new WrapperPlayServerSpawnEntity(id, Optional.of(uuid),
                        display ? EntityTypes.TEXT_DISPLAY : EntityTypes.ARMOR_STAND,
                        position, 0, 0, 0, 0, Optional.empty()));
            }
            packets.add(new WrapperPlayServerEntityMetadata(id, data));
        }
        try {
            for (PacketWrapper<?> packet : packets) {
                players.sendPacket(player, packet);
            }
        } catch (RuntimeException | LinkageError failure) {
            try {
                destroy(player, ids);
            } catch (RuntimeException | LinkageError cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        return () -> destroy(player, ids);
    }

    private void destroy(Player player, int[] ids) {
        if (version == V_1_17) {
            for (int id : ids) {
                players.sendPacket(player, new WrapperPlayServerDestroyEntities(id));
            }
        } else {
            players.sendPacket(player, new WrapperPlayServerDestroyEntities(ids));
        }
    }

    private List<EntityData<?>> displayData(String text) {
        // 1.20.2 added position/rotation interpolation before the billboard field.
        int offset = version.isOlderThan(V_1_20_2) ? 0 : 1;
        return Arrays.asList(new EntityData<>(14 + offset, EntityDataTypes.BYTE, (byte) 3),
                new EntityData<>(22 + offset, EntityDataTypes.ADV_COMPONENT,
                        LegacyComponentSerializer.legacySection().deserialize(text)));
    }

    private List<EntityData<?>> armorStandData(String text) {
        return Arrays.asList(new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x20),
                version.isOlderThan(V_1_13) ? new EntityData<>(2, EntityDataTypes.STRING, text)
                        : new EntityData<>(2, EntityDataTypes.OPTIONAL_ADV_COMPONENT,
                                Optional.of(LegacyComponentSerializer.legacySection().deserialize(text))),
                version.isOlderThan(V_1_9) ? new EntityData<>(3, EntityDataTypes.BYTE, (byte) 1)
                        : new EntityData<>(3, EntityDataTypes.BOOLEAN, true));
    }
}
