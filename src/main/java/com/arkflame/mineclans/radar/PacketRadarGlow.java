package com.arkflame.mineclans.radar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.entity.Player;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.potion.PotionTypes;
import com.github.retrooper.packetevents.protocol.util.LegacyComponent;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEffect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.CollisionRule;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.NameTagVisibility;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.OptionData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.ScoreBoardTeamInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode;

import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Radar glow over PacketEvents: each viewer gets three scoreboard teams (member green, ally blue, enemy red) that only
 * exist on that viewer's client, the target is added to the team of its relation, and a glowing effect is refreshed
 * while the target stays in range. Glow colours come from the team, so it needs a 1.9+ client; older viewers keep the
 * action-bar compass only.
 *
 * <p>Failure policy: any throwable from PacketEvents or the adventure types turns the sink off for the rest of the run
 * and logs one warning. Nothing else is affected, the compass keeps running.
 */
final class PacketRadarGlow implements RadarGlowSink {
    private static final int EFFECT_TICKS = 60;
    private static final byte FLAGS = (byte) 0x03; // ambient + visible particles, no icon

    private final PlayerManager players;
    private final Logger logger;
    private final Map<UUID, Map<UUID, Shown>> shown = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> teamsSent = new ConcurrentHashMap<>();
    private volatile boolean disabled;

    /** One target shown to one viewer. */
    private static final class Shown {
        final String name;
        final RadarRules.Relation relation;
        final int entityId;
        long effectSentAt = Long.MIN_VALUE;

        Shown(String name, RadarRules.Relation relation, int entityId) {
            this.name = name;
            this.relation = relation;
            this.entityId = entityId;
        }
    }

    private PacketRadarGlow(PlayerManager players, Logger logger) {
        this.players = players;
        this.logger = logger;
    }

    /** Returns the sink, or null when PacketEvents is missing, not initialised or unusable. Never throws. */
    static RadarGlowSink tryCreate(Logger logger) {
        try {
            PacketEventsAPI<?> api = PacketEvents.getAPI();
            if (api == null || !api.isInitialized()) {
                return null;
            }
            return new PacketRadarGlow(api.getPlayerManager(), logger);
        } catch (Throwable failure) {
            logger.log(Level.WARNING, "Radar glow unavailable, the action-bar compass stays on", failure);
            return null;
        }
    }

    @Override
    public void show(Player viewer, UUID targetId, String targetName, int targetEntityId,
            RadarRules.Relation relation) {
        if (disabled) {
            return;
        }
        try {
            if (!supportsGlow(viewer) || RadarGlowRules.teamName(relation) == null) {
                return;
            }
            Map<UUID, Shown> perViewer = shown.computeIfAbsent(viewer.getUniqueId(), k -> new ConcurrentHashMap<>());
            Shown state = perViewer.get(targetId);
            if (state == null || state.relation != relation || state.entityId != targetEntityId) {
                if (state != null) {
                    removeFromTeam(viewer, state.relation, state.name);
                }
                ensureTeam(viewer, relation);
                players.sendPacket(viewer, new WrapperPlayServerTeams(RadarGlowRules.teamName(relation),
                        TeamMode.ADD_ENTITIES, Optional.empty(), Collections.singletonList(targetName)));
                state = new Shown(targetName, relation, targetEntityId);
                perViewer.put(targetId, state);
            }
            long now = System.currentTimeMillis();
            if (RadarGlowRules.refreshDue(state.effectSentAt, now, EFFECT_TICKS * 50L / 2)) {
                players.sendPacket(viewer, new WrapperPlayServerEntityEffect(targetEntityId, PotionTypes.GLOWING, 0,
                        EFFECT_TICKS, FLAGS));
                state.effectSentAt = now;
            }
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    @Override
    public void retain(Player viewer, Set<UUID> visible) {
        if (disabled) {
            return;
        }
        try {
            Map<UUID, Shown> perViewer = shown.get(viewer.getUniqueId());
            if (perViewer == null || perViewer.isEmpty()) {
                return;
            }
            Iterator<Map.Entry<UUID, Shown>> it = perViewer.entrySet().iterator();
            List<Shown> dropped = new ArrayList<>();
            while (it.hasNext()) {
                Map.Entry<UUID, Shown> entry = it.next();
                if (!visible.contains(entry.getKey())) {
                    dropped.add(entry.getValue());
                    it.remove();
                }
            }
            for (Shown state : dropped) {
                removeFromTeam(viewer, state.relation, state.name);
            }
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    @Override
    public void forget(UUID viewerId) {
        shown.remove(viewerId);
        teamsSent.remove(viewerId);
    }

    private boolean supportsGlow(Player viewer) {
        ClientVersion version = players.getClientVersion(viewer);
        return version != null && version.isNewerThanOrEquals(ClientVersion.V_1_9);
    }

    /** Creates the three teams once for this viewer, before the first player is added to one of them. */
    private void ensureTeam(Player viewer, RadarRules.Relation relation) {
        String team = RadarGlowRules.teamName(relation);
        Set<String> sent = teamsSent.computeIfAbsent(viewer.getUniqueId(), k -> new HashSet<>());
        if (sent.add(team)) {
            players.sendPacket(viewer, new WrapperPlayServerTeams(team, TeamMode.CREATE,
                    Optional.of(teamInfo(relation)), Collections.<String>emptyList()));
        }
    }

    private void removeFromTeam(Player viewer, RadarRules.Relation relation, String name) {
        players.sendPacket(viewer, new WrapperPlayServerTeams(RadarGlowRules.teamName(relation),
                TeamMode.REMOVE_ENTITIES, Optional.empty(), Collections.singletonList(name)));
    }

    private static ScoreBoardTeamInfo teamInfo(RadarRules.Relation relation) {
        NamedTextColor colour;
        switch (relation) {
            case MEMBER:
                colour = NamedTextColor.GREEN;
                break;
            case ALLY:
                colour = NamedTextColor.BLUE;
                break;
            default:
                colour = NamedTextColor.RED;
                break;
        }
        LegacyComponent empty = new LegacyComponent("");
        return new ScoreBoardTeamInfo(empty, empty, empty, NameTagVisibility.ALWAYS, CollisionRule.ALWAYS, colour,
                OptionData.NONE);
    }

    /** Turns the sink off for the run after the first failure, with one warning. */
    private void fail(Throwable failure) {
        if (!disabled) {
            disabled = true;
            shown.clear();
            teamsSent.clear();
            logger.log(Level.WARNING, "Radar glow disabled for this run after an error; the compass stays on", failure);
        }
    }
}
