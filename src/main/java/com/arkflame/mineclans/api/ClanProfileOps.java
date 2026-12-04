package com.arkflame.mineclans.api;

import java.util.regex.Pattern;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.HomeChangeEvent;
import com.arkflame.mineclans.api.results.AnnouncementResult;
import com.arkflame.mineclans.api.results.DiscordResult;
import com.arkflame.mineclans.api.results.FriendlyFireResult;
import com.arkflame.mineclans.api.results.HomeResult;
import com.arkflame.mineclans.api.results.HomeResult.HomeResultState;
import com.arkflame.mineclans.api.results.OpenResult;
import com.arkflame.mineclans.api.results.SetHomeResult;
import com.arkflame.mineclans.api.results.SetHomeResult.SetHomeResultState;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.LocationData;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanProfileOps {
    private final ApiContext ctx;

    ClanProfileOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    /** Compiled once; {@code String#matches} recompiles on every call. */
    private static final Pattern DISCORD_LINK_PATTERN = Pattern
            .compile("^(https?://)?(www\\.)?(discord\\.gg|discord\\.com/invite)/[a-zA-Z0-9]{1,16}$");

    FriendlyFireResult toggleFriendlyFire(Player player) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FriendlyFireResult(FriendlyFireResult.FriendlyFireResultState.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.COLEADER)) {
            return new FriendlyFireResult(FriendlyFireResult.FriendlyFireResultState.NO_PERMISSION);
        }

        Faction faction = factionPlayer.getFaction();
        boolean friendlyFire = !faction.isFriendlyFire();
        ctx.factionManager.updateFriendlyFire(faction.getId(), friendlyFire);
        ctx.factionManager.saveFactionToDatabase(faction);

        // Send redis update
        ctx.redisProvider.updateFriendlyFire(faction.getId(), friendlyFire);

        return new FriendlyFireResult(friendlyFire ? FriendlyFireResult.FriendlyFireResultState.ENABLED
                : FriendlyFireResult.FriendlyFireResultState.DISABLED);
    }

    SetHomeResult setHome(Player player, LocationData homeLocation) {
        return setHome(player, homeLocation, true);
    }

    /** When {@code fireEvent} is false the caller has already dispatched the cancellable {@link HomeChangeEvent}. */
    SetHomeResult setHome(Player player, LocationData homeLocation, boolean fireEvent) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new SetHomeResult(SetHomeResultState.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.COLEADER)) {
            return new SetHomeResult(SetHomeResultState.NO_PERMISSION);
        }
        Faction faction = factionPlayer.getFaction();

        if (ctx.getClaimedChunks().isChunkClaimed(homeLocation)) {
            ChunkCoordinate claim = ctx.getClaimedChunks().getChunkAt(homeLocation);
            if (claim != null && !claim.getFactionId().equals(faction.getId())) {
                return new SetHomeResult(SetHomeResultState.AT_ENEMY_CLAIM);
            }
        }

        if (fireEvent && EventDispatcher.fireCancellable(
                new HomeChangeEvent(player, faction, HomeChangeEvent.Action.SET, homeLocation))) {
            return new SetHomeResult(SetHomeResultState.CANCELLED);
        }

        ctx.factionManager.updateHome(faction.getId(), homeLocation);
        ctx.redisProvider.updateHome(faction.getId(), homeLocation);

        // Save changes to the faction
        ctx.factionManager.saveFactionToDatabase(faction);

        return new SetHomeResult(SetHomeResultState.SUCCESS);
    }

    HomeResult getHome(Player player) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new HomeResult(HomeResultState.NOT_IN_FACTION);
        }

        LocationData homeLocation = factionPlayer.getFaction().getHome();
        if (homeLocation == null) {
            return new HomeResult(HomeResultState.NO_HOME_SET);
        }
        Faction faction = factionPlayer.getFaction();
        if (ctx.getClaimedChunks().isChunkClaimed(homeLocation)) {
            ChunkCoordinate claim = ctx.getClaimedChunks().getChunkAt(homeLocation);
            if (claim != null && !claim.getFactionId().equals(faction.getId())) {
                return new HomeResult(HomeResultState.HOME_IN_ENEMY_CLAIM);
            }
        }

        return new HomeResult(HomeResultState.SUCCESS, homeLocation);
    }

    DiscordResult setDiscord(Player player, String discordLink) {
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();

        if (playerFaction == null) {
            return new DiscordResult(DiscordResult.DiscordResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new DiscordResult(DiscordResult.DiscordResultState.NO_PERMISSION);
        }

        // Updated Regex for a valid Discord invite link
        Pattern pattern = DISCORD_LINK_PATTERN;

        // Check if the discordLink is null, empty, or doesn't match the pattern
        if (discordLink == null || discordLink.isEmpty() || !pattern.matcher(discordLink).matches()) {
            if (playerFaction.setDiscord(null)) {
                ctx.factionManager.saveFactionToDatabase(playerFaction);
            }
            return new DiscordResult(DiscordResult.DiscordResultState.INVALID_DISCORD_LINK);
        }

        try {
            if (playerFaction.setDiscord(discordLink)) {
                ctx.factionManager.saveFactionToDatabase(playerFaction);
            }
            return new DiscordResult(DiscordResult.DiscordResultState.SUCCESS, playerFaction);
        } catch (IllegalArgumentException ex) {
            return new DiscordResult(DiscordResult.DiscordResultState.ERROR, playerFaction);
        }
    }

    AnnouncementResult setAnnouncement(Player player, String announcement) {
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();

        if (playerFaction == null) {
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.NO_PERMISSION);
        }

        // Check if the discordLink is null, empty, or doesn't match the pattern
        if (announcement == null || announcement.isEmpty()) {
            if (playerFaction.setAnnouncement(null)) {
                ctx.factionManager.saveFactionToDatabase(playerFaction);
                ctx.redisProvider.setAnnouncement(playerFaction.getId(), null);
            }
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.NO_ANNOUNCEMENT);
        }

        try {
            if (playerFaction.setAnnouncement(announcement)) {
                ctx.factionManager.saveFactionToDatabase(playerFaction);
                ctx.redisProvider.setAnnouncement(playerFaction.getId(), announcement);
            }
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.SUCCESS, playerFaction);
        } catch (IllegalArgumentException ex) {
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.ERROR, playerFaction);
        }
    }

    OpenResult toggleOpen(Player player) {
        // Retrieve the FactionPlayer instance for the given player
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new OpenResult(OpenResult.OpenResultState.NO_FACTION);
        }

        // Retrieve the Faction instance for the player's faction
        Faction faction = factionPlayer.getFaction();

        // Check if the player is part of a faction
        if (faction == null) {
            return new OpenResult(OpenResult.OpenResultState.NO_FACTION);
        }

        // Check if the player has sufficient rank to toggle the open state
        if (factionPlayer.getRank().isLowerThan(Rank.COLEADER)) {
            return new OpenResult(OpenResult.OpenResultState.NO_PERMISSION);
        }

        // Retrieve the current open state of the faction
        boolean currentlyOpen = faction.isOpen();

        // Toggle the open state
        boolean newOpenState = !currentlyOpen;
        faction.setOpen(newOpenState);

        // Save changes to the faction
        ctx.factionManager.saveFactionToDatabase(faction);

        // Return the result indicating the new state of the faction
        return new OpenResult(OpenResult.OpenResultState.SUCCESS, faction, newOpenState);
    }

}
