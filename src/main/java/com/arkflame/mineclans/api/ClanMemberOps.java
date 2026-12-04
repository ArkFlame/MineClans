package com.arkflame.mineclans.api;

import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.MemberJoinEvent;
import com.arkflame.mineclans.api.events.MemberLeaveEvent;
import com.arkflame.mineclans.api.results.InviteResult;
import com.arkflame.mineclans.api.results.JoinResult;
import com.arkflame.mineclans.api.results.JoinResult.JoinResultState;
import com.arkflame.mineclans.api.results.KickResult;
import com.arkflame.mineclans.api.results.KickResult.KickResultType;
import com.arkflame.mineclans.api.results.RankChangeResult;
import com.arkflame.mineclans.api.results.RankChangeResult.RankChangeResultType;
import com.arkflame.mineclans.api.results.UninviteResult;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.AchievementRewardService;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.features.MuteFeature;
import com.arkflame.mineclans.features.RejoinCooldownFeature;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.BankPromptRules;
import com.arkflame.mineclans.services.RankAssignmentRules;
import com.arkflame.mineclans.services.RoleGate;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanMemberOps {
    private final ApiContext ctx;

    ClanMemberOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    InviteResult invite(Player player, String toInvite) {
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new InviteResult(InviteResult.InviteResultState.NO_FACTION);
        }
        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new InviteResult(InviteResult.InviteResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.MODERATOR)) {
            return new InviteResult(InviteResult.InviteResultState.NO_PERMISSION);
        }

        FactionPlayer targetPlayer = ctx.factionPlayerManager.getOrLoad(toInvite);

        if (targetPlayer == null) {
            return new InviteResult(InviteResult.InviteResultState.PLAYER_NOT_FOUND, targetPlayer, faction);
        }

        UUID targetPlayerId = targetPlayer.getPlayerId();

        if (faction.getMembers().contains(targetPlayerId)) {
            return new InviteResult(InviteResult.InviteResultState.MEMBER_EXISTS, targetPlayer, faction);
        }

        if (ctx.provider.getInvitedDAO().isMemberInvited(faction.getId(), targetPlayerId)) {
            return new InviteResult(InviteResult.InviteResultState.ALREADY_INVITED, targetPlayer, faction);
        }

        // Cache-only: a target whose clan is unknown is allowed here, and the join validates it.
        if (isInOtherClan(ctx.factionManager, targetPlayer, faction)) {
            return new InviteResult(InviteResult.InviteResultState.ALREADY_IN_CLAN, targetPlayer, faction);
        }

        long deadline = com.arkflame.mineclans.services.InviteExpiry.newDeadline();
        ctx.provider.getInvitedDAO().addInvitedMember(faction.getId(), targetPlayerId, deadline);
        ctx.factionManager.invitePlayerToFaction(faction.getId(), targetPlayerId, deadline);
        ctx.redisProvider.invite(faction.getId(), targetPlayerId, deadline);
        return new InviteResult(InviteResult.InviteResultState.SUCCESS, targetPlayer, faction);
    }

    UninviteResult uninvite(Player player, String toUninvite) {
        if (toUninvite == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.NULL_NAME);
        }

        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.NO_FACTION);
        }
        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.MODERATOR)) {
            return new UninviteResult(UninviteResult.UninviteResultState.NO_PERMISSION);
        }

        FactionPlayer targetPlayer = ctx.factionPlayerManager.getOrLoad(toUninvite);

        if (targetPlayer == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.PLAYER_NOT_FOUND);
        }

        UUID targetPlayerId = targetPlayer.getPlayerId();

        if (!ctx.provider.getInvitedDAO().isMemberInvited(faction.getId(), targetPlayerId)) {
            return new UninviteResult(UninviteResult.UninviteResultState.NOT_INVITED);
        }

        ctx.factionManager.uninvitePlayerFromFaction(faction.getId(), targetPlayerId);
        ctx.provider.getInvitedDAO().removeInvitedMember(faction.getId(), targetPlayerId);
        ctx.redisProvider.uninvite(faction.getId(), targetPlayerId);
        return new UninviteResult(UninviteResult.UninviteResultState.SUCCESS);
    }

    RankChangeResult promote(Player player, String playerName) {
        return promote(player, playerName, null);
    }

    /**
     * Promotes a member one step, or to {@code requested} when given. An explicit rank must be
     * strictly below the sender's rank and above the target's, and never LEADER.
     */
    RankChangeResult promote(Player player, String playerName, Rank requested) {
        FactionPlayer target = ctx.getFactionPlayer(playerName);
        FactionPlayer sender = ctx.getFactionPlayer(player.getUniqueId());

        if (target == null || sender == null) {
            return new RankChangeResult(RankChangeResultType.PLAYER_NOT_FOUND, null);
        }

        if (!ctx.isSameFaction(sender, target)) {
            return new RankChangeResult(RankChangeResultType.NOT_IN_FACTION, null);
        }

        if (sender.getRank().isLowerThan(Rank.LEADER)) {
            return new RankChangeResult(RankChangeResultType.NO_PERMISSION, null);
        }

        if (target.getRank().isEqualOrHigherThan(sender.getRank())) {
            return new RankChangeResult(RankChangeResultType.SUPERIOR_RANK, null);
        }

        Rank nextRank;
        if (requested != null) {
            RankChangeResultType verdict = RankAssignmentRules.checkAssignment(true,
                    sender.getRank(), target.getRank(), requested);
            if (verdict != RankChangeResultType.SUCCESS) {
                return new RankChangeResult(verdict, null);
            }
            nextRank = requested;
        } else {
            nextRank = target.getRank().getNext();
            if (nextRank == null) {
                return new RankChangeResult(RankChangeResultType.CANNOT_PROMOTE, null);
            }
            if (nextRank == Rank.LEADER) {
                return new RankChangeResult(RankChangeResultType.CANNOT_PROMOTE_TO_LEADER, null);
            }
            if (nextRank == sender.getRank()) {
                return new RankChangeResult(RankChangeResultType.CANNOT_PROMOTE, null);
            }
        }

        UUID targetPlayerId = target.getPlayerId();

        ctx.factionPlayerManager.updateRank(targetPlayerId, nextRank);
        ctx.factionPlayerManager.save(target);
        ctx.provider.getRanksDAO().setRank(targetPlayerId, nextRank);

        // Send update to redis
        ctx.redisProvider.updateRank(targetPlayerId, nextRank);
        AuditLogFeature.record(sender.getFaction(), player.getName(), "promote",
                playerName + " -> " + nextRank.name());
        return new RankChangeResult(RankChangeResultType.SUCCESS, nextRank);
    }

    RankChangeResult demote(Player senderPlayer, String targetName) {
        return demote(senderPlayer, targetName, null);
    }

    /**
     * Demotes a member one step, or to {@code requested} when given. An explicit rank must be
     * strictly below the target's current rank and strictly below the sender's, and never LEADER.
     */
    RankChangeResult demote(Player senderPlayer, String targetName, Rank requested) {
        FactionPlayer target = ctx.getFactionPlayer(targetName);
        FactionPlayer sender = ctx.getFactionPlayer(senderPlayer.getUniqueId());

        if (target == null || sender == null) {
            return new RankChangeResult(RankChangeResultType.PLAYER_NOT_FOUND, null);
        }

        if (!ctx.isSameFaction(sender, target)) {
            return new RankChangeResult(RankChangeResultType.NOT_IN_FACTION, null);
        }

        if (sender.getRank().isLowerThan(Rank.LEADER)) {
            return new RankChangeResult(RankChangeResultType.NO_PERMISSION, null);
        }

        if (target.getRank().isEqualOrHigherThan(sender.getRank())) {
            return new RankChangeResult(RankChangeResultType.SUPERIOR_RANK, null);
        }

        Rank previousRank;
        if (requested != null) {
            RankChangeResultType verdict = RankAssignmentRules.checkAssignment(false,
                    sender.getRank(), target.getRank(), requested);
            if (verdict != RankChangeResultType.SUCCESS) {
                return new RankChangeResult(verdict, null);
            }
            previousRank = requested;
        } else {
            previousRank = target.getRank().getPrevious();
            if (previousRank == null) {
                return new RankChangeResult(RankChangeResultType.CANNOT_DEMOTE, null);
            }
        }

        UUID targetPlayerId = target.getPlayerId();

        ctx.factionPlayerManager.updateRank(targetPlayerId, previousRank);
        ctx.factionPlayerManager.save(target);
        ctx.provider.getRanksDAO().setRank(targetPlayerId, previousRank);

        // Send update to redis
        ctx.redisProvider.updateRank(targetPlayerId, previousRank);
        // A withdraw prompt armed before the demotion must not finish after the member lost the permission.
        if (BankPromptRules.mustCancelAfterRankChange(target.getEnteringTypeIfValid(),
                RoleGate.allowedForRank(target.getFaction(), previousRank, "withdraw"))) {
            target.cancelEnteringAmount();
        }
        AuditLogFeature.record(sender.getFaction(), senderPlayer.getName(), "demote",
                targetName + " -> " + previousRank.name());
        return new RankChangeResult(RankChangeResultType.SUCCESS, previousRank);
    }

    JoinResult join(Player player, String factionName) {
        if (factionName == null) {
            return new JoinResult(JoinResultState.NULL_NAME, null, null);
        }

        UUID playerId = player.getUniqueId();
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(playerId);
        if (factionPlayer == null) {
            return new JoinResult(JoinResultState.NO_FACTION, null, null);
        }
        Faction faction = factionPlayer.getFaction();

        if (faction != null) {
            return new JoinResult(JoinResultState.ALREADY_HAVE_FACTION, faction, factionPlayer);
        }

        faction = ctx.factionManager.getFaction(factionName);

        if (faction != null) {
            UUID factionId = faction.getId();
            if (com.arkflame.mineclans.features.ExtrasFeature.isBanned(faction, playerId)) {
                return new JoinResult(JoinResultState.BANNED, faction, factionPlayer);
            }
            if (RejoinCooldownFeature.isCoolingDown(faction, playerId, System.currentTimeMillis())) {
                return new JoinResult(JoinResultState.COOLDOWN, faction, factionPlayer);
            }
            if (faction.isOpen() || ctx.provider.getInvitedDAO().isMemberInvited(factionId, playerId)) {
                MemberJoinEvent joinEvent = EventDispatcher.fire(new MemberJoinEvent(player, faction));
                if (joinEvent.isCancelled()) {
                    return new JoinResult(JoinResultState.CANCELLED, faction, factionPlayer);
                }
                if (!ctx.provider.getMemberDAO().addMemberBelowCap(factionId, playerId, faction.getMemberCap())) {
                    return new JoinResult(JoinResultState.FACTION_FULL, faction, factionPlayer);
                }
                // Update Faction
                ctx.factionPlayerManager.updateFaction(playerId, faction);
                ctx.factionPlayerManager.updateRank(playerId, Rank.RECRUIT);
                ctx.factionPlayerManager.save(factionPlayer);

                // Update Player
                ctx.factionManager.addPlayer(factionId, playerId);
                ctx.factionManager.uninvitePlayerFromFaction(factionId, playerId);
                ctx.provider.getInvitedDAO().removeInvitedMember(factionId, playerId);
                ctx.factionManager.saveFactionToDatabase(faction);
                AchievementRewardService.clanChanged(factionId);

                // Update Rank/Members
                ctx.provider.getRanksDAO().setRank(playerId, Rank.RECRUIT);
                // A member needs no claim trust: drop any grant this player held from other clans.
                if (MineClans.getInstance() != null && MineClans.getInstance().getClaimTrust() != null) {
                    MineClans.getInstance().getClaimTrust().forgetPlayer(playerId);
                }

                // Send update to redis
                ctx.redisProvider.updateFaction(playerId, faction.getName());
                ctx.redisProvider.updateRank(playerId, Rank.RECRUIT);
                ctx.redisProvider.addPlayer(factionId, playerId);
                ctx.redisProvider.uninvite(factionId, playerId);
                AuditLogFeature.record(faction, player.getName(), "join", "");
                return new JoinResult(JoinResultState.SUCCESS, faction, factionPlayer);
            } else {
                return new JoinResult(JoinResultState.NOT_INVITED, faction, factionPlayer);
            }
        } else {
            return new JoinResult(JoinResultState.NO_FACTION, faction, factionPlayer);
        }
    }

    KickResult kick(String playerName) {
        return kick(null, playerName);
    }

    KickResult kick(Player kicker, String playerName) {
        try {
            // Validate kicker if provided
            Faction kickerFaction = null;
            FactionPlayer kickerPlayer = null;

            if (kicker != null) {
                kickerPlayer = ctx.factionPlayerManager.getOrLoad(kicker.getUniqueId());
                if (kickerPlayer == null) {
                    return new KickResult(KickResultType.NOT_IN_FACTION, null, null);
                }

                kickerFaction = kickerPlayer.getFaction();
                if (kickerFaction == null) {
                    return new KickResult(KickResultType.NOT_IN_FACTION, null, null);
                }

                KickResultType denied = kickerRefusal(kickerPlayer.getRank());
                if (denied != null) {
                    return new KickResult(denied, kickerFaction, null);
                }
            }

            // Load player to kick with additional validation
            FactionPlayer kickedPlayer = ctx.factionPlayerManager.getOrLoad(playerName);
            if (kickedPlayer == null) {
                return new KickResult(KickResultType.PLAYER_NOT_FOUND, kickerFaction, null);
            }

            Faction faction = kickedPlayer.getFaction();
            KickResultType refusal = targetRefusal(faction, kickedPlayer.getPlayerId(), kickedPlayer.getRank(),
                    kickerFaction, kickerPlayer == null ? null : kickerPlayer.getPlayerId(),
                    kickerPlayer == null ? null : kickerPlayer.getRank());
            if (refusal != null) {
                return new KickResult(refusal, refusalClan(refusal, kickerFaction, faction), kickedPlayer);
            }

            KickResultType removal;
            synchronized (faction) {
                removal = memberRemovalRefusal(faction.isMember(kickedPlayer.getPlayerId()),
                        faction.getMembers().size());
                if (removal == null) {
                    faction.removeMember(kickedPlayer.getPlayerId());
                    kickedPlayer.setFaction(null);
                }
            }
            if (removal != null) {
                return new KickResult(removal, faction, kickedPlayer);
            }

            applyKickSideEffects(faction, kickedPlayer, kicker, kickerPlayer != null, playerName);
            return new KickResult(KickResultType.SUCCESS, faction, kickedPlayer);
        } catch (Exception e) {
            MineClans.getInstance().getLogger().log(Level.SEVERE, "Error processing kick command", e);
            return new KickResult(KickResultType.ERROR, null, null);
        }
    }

    /** Kicker must hold moderator rank or higher. Null when the kicker may proceed. */
    static KickResultType kickerRefusal(Rank kickerRank) {
        return kickerRank.isLowerThan(Rank.MODERATOR) ? KickResultType.NOT_MODERATOR : null;
    }

    /**
     * Rules that protect the target, in order: no clan, owner or leader rank, another clan
     * than the kicker's, the kicker themselves, then a rank at or above the kicker's.
     * Kicker arguments are null for a kick with no acting player. Null when allowed.
     */
    static KickResultType targetRefusal(Faction targetClan, UUID targetId, Rank targetRank,
            Faction kickerClan, UUID kickerId, Rank kickerRank) {
        if (targetClan == null) {
            return KickResultType.NO_FACTION;
        }
        if (targetId.equals(targetClan.getOwner()) || targetRank.isEqualOrHigherThan(Rank.LEADER)) {
            return KickResultType.FACTION_OWNER;
        }
        if (kickerClan != null && !kickerClan.getId().equals(targetClan.getId())) {
            return KickResultType.DIFFERENT_FACTION;
        }
        if (kickerId != null) {
            if (kickerId.equals(targetId)) {
                return KickResultType.NOT_YOURSELF;
            }
            if (targetRank.isEqualOrHigherThan(kickerRank)) {
                return KickResultType.SUPERIOR_RANK;
            }
        }
        return null;
    }

    /** The clan a refusal reports: the kicker's own clan for NO_FACTION and DIFFERENT_FACTION. */
    static Faction refusalClan(KickResultType refusal, Faction kickerClan, Faction targetClan) {
        return refusal == KickResultType.NO_FACTION || refusal == KickResultType.DIFFERENT_FACTION
                ? kickerClan : targetClan;
    }

    /** Checked under the clan lock: still a member, and not the last one. Null when removal may proceed. */
    static KickResultType memberRemovalRefusal(boolean stillMember, int memberCount) {
        if (!stillMember) {
            return KickResultType.ALREADY_KICKED;
        }
        return memberCount <= 1 ? KickResultType.LAST_MEMBER : null;
    }

    /** Persists the removal and fires the event, cooldown and audit records after a kick succeeded. */
    private void applyKickSideEffects(Faction faction, FactionPlayer kickedPlayer, Player kicker,
            boolean kickedByMember, String playerName) {
        MemberLeaveSteps.run(new MemberLeaveSteps.Sink() {
            @Override
            public void redisUpdateFaction(UUID player) {
                ctx.redisProvider.updateFaction(player, null);
            }

            @Override
            public void redisRemovePlayer(UUID clan, UUID player) {
                ctx.redisProvider.removePlayer(clan, player);
            }

            @Override
            public void saveMember(FactionPlayer member) {
                ctx.factionPlayerManager.save(member);
            }

            @Override
            public void removeMemberRow(UUID clan, UUID player) {
                ctx.provider.getMemberDAO().removeMember(clan, player);
            }

            @Override
            public void clearBankPrompt(FactionPlayer member) {
                member.cancelEnteringAmount();
            }

            @Override
            public void fireLeave(Faction clan, FactionPlayer member, boolean byMember) {
                EventDispatcher.fire(new MemberLeaveEvent(member.getPlayer(), clan, byMember));
            }

            @Override
            public void clanChanged(UUID clan) {
                AchievementRewardService.clanChanged(clan);
            }

            @Override
            public void markLeft(Faction clan, UUID player, long now) {
                RejoinCooldownFeature.markLeft(clan, player, now);
            }

            @Override
            public void clearMute(Faction clan, UUID player) {
                MuteFeature.clearOnKick(clan, player);
            }

            @Override
            public void audit(Faction clan, String actor, String action, String target) {
                AuditLogFeature.record(clan, actor, action, target);
            }
        }, faction, kickedPlayer, kickedByMember, kicker == null ? "" : kicker.getName(), playerName,
                System.currentTimeMillis());
    }

    /**
     * True when the target is recorded in a different clan that is loaded and still lists
     * them as a member. Uses only cached state, so it never touches the database.
     */
    static boolean isInOtherClan(FactionManager factionManager, FactionPlayer target, Faction inviting) {
        UUID clanId = target.getFactionIdRaw();
        if (clanId == null || clanId.equals(inviting.getId())) {
            return false;
        }
        Faction clan = factionManager.getFactionIfCached(clanId);
        return clan != null && clan.isMember(target.getPlayerId());
    }

}
