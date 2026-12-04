package com.arkflame.mineclans.listeners;

import java.util.EnumSet;
import java.util.UUID;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimTrustRules;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.ConfigService;

/**
 * Production wiring for {@link ChunkProtectionListener}: each adapter implements one of the listener's seams on top of
 * the live {@link MineClans} instance. Tests never load this class; they inject fakes through the listener's
 * package-private constructor.
 */
final class ChunkProtectionAdapters {

    private ChunkProtectionAdapters() {
    }

    static final class PluginClaims implements ChunkProtectionListener.Claims {
        private final MineClans plugin;

        PluginClaims(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public UUID ownerOf(Block block) {
            ChunkCoordinate chunk = plugin.getClaimedChunks().getChunkAt(block);
            return chunk == null ? null : chunk.getFactionId();
        }
    }

    static final class PluginMembers implements ChunkProtectionListener.Members {
        private final MineClans plugin;

        PluginMembers(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public ChunkProtectionListener.Membership cached(UUID playerId, UUID ownerId) {
            FactionPlayer member = plugin.getFactionPlayerManager().getIfCached(playerId);
            if (member == null) {
                return null;
            }
            Faction clan = member.getFaction();
            return clan == null ? new ChunkProtectionListener.Membership(null, null)
                    : new ChunkProtectionListener.Membership(clan.getId(), clan.getRelationType(ownerId));
        }

        @Override
        public void warm(UUID playerId) {
            plugin.getFactionPlayerManager().preloadPlayerAsync(playerId);
        }

        /**
         * Trust for this owner's claims. Enemies are declared one way at a time, so an enemy is any clan that either
         * side has marked ENEMY (the same rule the add path uses). Trust is refused when the owner has declared the
         * actor's clan an enemy, even if the actor's clan has not returned the declaration. When the owner's clan is
         * not in memory yet, the answer is still loading (null), never a guess.
         */
        @Override
        public Boolean trusted(UUID playerId, UUID ownerId) {
            com.arkflame.mineclans.features.ClaimTrustFeature trust = plugin.getClaimTrust();
            if (trust == null) {
                return Boolean.FALSE;
            }
            FactionPlayer actor = plugin.getFactionPlayerManager().getIfCached(playerId);
            Faction actorClan = actor == null ? null : actor.getFaction();
            boolean ownerDeclaresActorEnemy = false;
            if (actorClan != null) {
                Faction owner = plugin.getFactionManager().getFactionIfCached(ownerId);
                if (owner == null) {
                    plugin.getFactionManager().preloadFactionAsync(ownerId);
                    return null;
                }
                ownerDeclaresActorEnemy = owner.getRelationType(actorClan.getId()) == RelationType.ENEMY;
            }
            return ClaimTrustRules.trustAnswer(ownerDeclaresActorEnemy, trust.cachedTrust(playerId, ownerId));
        }
    }

    static final class PluginNotices implements ChunkProtectionListener.Notices {
        private final MineClans plugin;

        PluginNotices(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public void denied(Player player, UUID ownerId, String reasonKey) {
            Faction faction = plugin.getFactionManager().getFactionIfCached(ownerId);
            if (faction == null) {
                plugin.getFactionManager().preloadFactionAsync(ownerId);
            }
            ConfigWrapper messages = plugin.getMessages(player);
            String factionName = faction != null ? faction.getName() : messages.getText("factions.unknown_clan");
            ChatColors.sendMessage(player, messages.getText("factions.protection_denied",
                    "%action%", messages.getText(reasonKey), "%faction%", factionName));
        }

        @Override
        public void loading(Player player) {
            ChatColors.sendMessage(player, plugin.getMessages(player).getText("factions.membership_loading"));
        }

        @Override
        public void raided(Player player, UUID ownerId, Block block) {
            com.arkflame.mineclans.features.ClaimAlertFeature alerts = plugin.getClaimAlerts();
            if (alerts != null && block != null) {
                alerts.raid(player, ownerId, block.getX(), block.getZ());
            }
        }

        @Override
        public void refreshBlock(Player player, Block block) {
            plugin.getProtocolLibHook().sendBlockChange(player, block);
        }

        @Override
        public void refreshInventory(Player player) {
            // Present on every supported version, 1.8 through 26.x
            player.updateInventory();
        }
    }

    static final class ConfigSettings implements ChunkProtectionListener.Settings {
        private final MineClans plugin;

        ConfigSettings(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public boolean flag(String key) {
            ConfigService configs = plugin.getConfigService();
            return configs == null || configs.getBoolean("claim-flags", "protections." + key, true);
        }

        /** Every ally and truce switch in protection.yml; all false when the file is off or missing. */
        @Override
        public ProtectionRules.Grants grants() {
            ConfigService configs = plugin.getConfigService();
            if (configs == null || !configs.isEnabled("protection")) {
                return ProtectionRules.Grants.NONE;
            }
            ProtectionRules.Grants.Builder builder = ProtectionRules.Grants.builder();
            for (ProtectionRules.Relation relation : new ProtectionRules.Relation[] {
                    ProtectionRules.Relation.ALLY, ProtectionRules.Relation.TRUCE}) {
                for (ProtectionRules.Capability capability : ProtectionRules.Capability.values()) {
                    builder.grant(relation, capability,
                            configs.getBoolean("protection", ProtectionRules.configPath(relation, capability), false));
                }
            }
            return builder.build();
        }

        /** Actions from trust.yml's {@code actions} list; empty when the trust feature is off or unreadable. */
        @Override
        public EnumSet<ProtectionRules.Capability> trustActions() {
            ConfigService configs = plugin.getConfigService();
            if (configs == null || !configs.isEnabled("trust")) {
                return EnumSet.noneOf(ProtectionRules.Capability.class);
            }
            return ProtectionRules.trustActions(configs.getStringList("trust", "actions"));
        }

        /** The ender chest switch lives in protection.yml and is off when that file is disabled or missing. */
        @Override
        public boolean enderChestInForeignClaims() {
            ConfigService configs = plugin.getConfigService();
            return configs != null && configs.isEnabled("protection")
                    && configs.getBoolean("protection", "ender-chest-in-foreign-claims", true);
        }
    }
}
