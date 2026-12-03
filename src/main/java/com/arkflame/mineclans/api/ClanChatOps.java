package com.arkflame.mineclans.api;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.FactionChatResult;
import com.arkflame.mineclans.api.results.ToggleChatResult;
import com.arkflame.mineclans.chat.ChatChannel;
import com.arkflame.mineclans.chat.ChatFormat;
import com.arkflame.mineclans.chat.ChatSettings;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanChatOps {
    private final ApiContext ctx;

    ClanChatOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    ToggleChatResult toggleChat(Player player) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new ToggleChatResult(ToggleChatResult.ToggleChatState.NOT_IN_FACTION);
        }

        factionPlayer.toggleChat();
        return new ToggleChatResult(factionPlayer.getChatMode());
    }

    ToggleChatResult setChatMode(Player player, ToggleChatResult.ToggleChatState mode) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new ToggleChatResult(ToggleChatResult.ToggleChatState.NOT_IN_FACTION);
        }
        factionPlayer.setChatMode(mode);
        return new ToggleChatResult(factionPlayer.getChatMode());
    }

    /** Colored role symbol of the sender in chat.yml terms. Empty when the rank has none. */
    private static String roleSymbol(Faction faction, Player player) {
        return MineClans.getInstance().getChatSettings().roleSymbol(faction.getRank(player.getUniqueId()));
    }

    /** Renders a clan channel line from chat.yml. Placeholders are filled in one pass, so player text is never expanded. */
    private String renderChannel(ChatChannel channel, Player player, Faction faction, String message) {
        ChatSettings settings = MineClans.getInstance().getChatSettings();
        Map<String, String> values = new HashMap<>();
        values.put("prefix", settings.prefix(channel));
        values.put("role", roleSymbol(faction, player));
        values.put("player", player.getName());
        values.put("clan", faction.getDisplayName());
        values.put("message", message);
        return ChatFormat.render(settings.format(channel), values);
    }

    FactionChatResult sendFactionMessage(Player player, String message) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FactionChatResult(FactionChatResult.FactionChatState.NOT_IN_FACTION, message, null,
                    factionPlayer);
        }

        Faction faction = factionPlayer.getFaction();
        if (MineClans.getInstance().getLanguages().isEnabled()) {
            String role = roleSymbol(faction, player);
            ctx.factionManager.sendLocalizedChat(faction, player.getName(), role, message, false);
            ctx.redisProvider.sendLocalizedChat(faction.getId(), player.getName(), role, message, false);
            return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
        }
        String formattedMessage = renderChannel(ChatChannel.FACTION, player, faction, message);

        // Send faction message
        ctx.factionManager.sendFactionMessage(faction, formattedMessage);

        // Send by redis
        ctx.redisProvider.sendFactionMessage(faction.getId(), formattedMessage);

        return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
    }

    FactionChatResult sendAllianceMessage(Player player, String message) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FactionChatResult(FactionChatResult.FactionChatState.NOT_IN_FACTION, message, null,
                    factionPlayer);
        }

        Faction faction = factionPlayer.getFaction();
        if (MineClans.getInstance().getLanguages().isEnabled()) {
            String role = roleSymbol(faction, player);
            ctx.factionManager.sendLocalizedChat(faction, player.getName(), role, message, true);
            ctx.redisProvider.sendLocalizedChat(faction.getId(), player.getName(), role, message, true);
            return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
        }
        String formattedMessage = renderChannel(ChatChannel.ALLIANCE, player, faction, message);

        // Send faction message
        ctx.factionManager.sendFactionMessage(faction, formattedMessage);

        // Send alliance message
        ctx.factionManager.sendAllianceMessage(faction, formattedMessage);

        // Send by redis
        ctx.redisProvider.sendFactionMessage(faction.getId(), formattedMessage);
        ctx.redisProvider.sendAllianceMessage(faction.getId(), formattedMessage);

        return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
    }

    FactionChatResult sendTruceMessage(Player player, String message) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FactionChatResult(FactionChatResult.FactionChatState.NOT_IN_FACTION, message, null,
                    factionPlayer);
        }

        Faction faction = factionPlayer.getFaction();
        if (MineClans.getInstance().getLanguages().isEnabled()) {
            String role = roleSymbol(faction, player);
            ctx.factionManager.sendLocalizedTruceChat(faction, player.getName(), role, message);
            ctx.redisProvider.sendLocalizedChat(faction.getId(), player.getName(), role, message, false);
            ctx.redisProvider.sendLocalizedTruceChat(faction.getId(), player.getName(), role, message);
            return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
        }
        String formattedMessage = renderChannel(ChatChannel.TRUCE, player, faction, message);

        ctx.factionManager.sendTruceMessage(faction, formattedMessage);
        ctx.redisProvider.sendFactionMessage(faction.getId(), formattedMessage);
        ctx.redisProvider.sendTruceMessage(faction.getId(), formattedMessage);

        return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
    }

}
