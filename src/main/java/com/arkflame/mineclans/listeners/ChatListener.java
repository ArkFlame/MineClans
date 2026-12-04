package com.arkflame.mineclans.listeners;

import java.util.HashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.FactionChatResult;
import com.arkflame.mineclans.api.results.FactionChatResult.FactionChatState;
import com.arkflame.mineclans.chat.ChatChannel;
import com.arkflame.mineclans.chat.ChatFormat;
import com.arkflame.mineclans.chat.ChatSettings;
import com.arkflame.mineclans.commands.subcommands.FactionsDepositCommand;
import com.arkflame.mineclans.commands.subcommands.FactionsWithdrawCommand;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.MuteFeature;
import com.arkflame.mineclans.features.SlowChatFeature;
import com.arkflame.mineclans.menus.EnteringType;
import com.arkflame.mineclans.managers.ChatSpyManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * Routes clan chat and decorates global chat.
 *
 * <p>Runs at HIGHEST with ignoreCancelled, so a mute or filter plugin that cancels
 * earlier stops the line before any clan channel delivers it. Runs as an
 * AsyncPlayerChatEvent: only cache lookups and message sends happen here, never
 * world or entity state. Global decoration extends the format that another chat
 * plugin already set, so it does not overwrite prefixes from Vault chat plugins.
 */
public class ChatListener implements Listener {
    private static final String PLACEHOLDER_API = "PlaceholderAPI";

    private final boolean chatEnabled;
    private final boolean bankEnabled;

    public ChatListener(boolean chatEnabled, boolean bankEnabled) {
        this.chatEnabled = chatEnabled;
        this.bankEnabled = bankEnabled;
    }

    public boolean chatEnabled() {
        return chatEnabled;
    }

    public boolean bankEnabled() {
        return bankEnabled;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        MineClans plugin = MineClans.getInstance();
        FactionPlayer factionPlayer = plugin.getAPI().getFactionPlayer(player.getUniqueId());
        String message = event.getMessage();

        if (factionPlayer != null) {
            ChatChannel channel = ChatChannel.route(chatEnabled, factionPlayer.getChatMode());
            if (channel.isClanChannel()) {
                Faction current = factionPlayer.getFactionIfCached();
                if (current != null && MuteFeature.isMuted(player.getUniqueId(), current.getId(), System.currentTimeMillis())) {
                    event.setCancelled(true); // Muted members cannot speak in clan or alliance chat
                    MuteFeature.notifyMuted(player);
                    return;
                }
                long sentAt = System.currentTimeMillis();
                if (current != null) {
                    Rank rank = factionPlayer.getRank();
                    boolean moderatorOrAbove = rank != null && !rank.isLowerThan(Rank.MODERATOR);
                    long slowWait = SlowChatFeature.reserve(current.getId(), player.getUniqueId(), moderatorOrAbove,
                            sentAt);
                    if (slowWait > 0) {
                        event.setCancelled(true); // Slow mode holds the line back until the wait has passed
                        SlowChatFeature.notifyWait(plugin, player, slowWait);
                        return;
                    }
                }
                FactionChatResult result = sendChannel(channel, player, message);
                if (result.getState() == FactionChatState.SUCCESS) {
                    ChatSpyManager.getInstance().notifySpies(player, result.getFaction(), channelLabel(channel),
                            message);
                    event.setCancelled(true); // Clan channels replace the public line
                    return;
                }
                if (current != null) {
                    // The message did not reach the clan, so its slow-mode slot is given back.
                    SlowChatFeature.release(player.getUniqueId(), sentAt);
                }
            }

            // Check for an active entering type for deposit/withdraw within 30 seconds
            EnteringType enteringType = bankEnabled ? factionPlayer.getEnteringTypeIfValid() : null;
            if (enteringType != null) {
                event.setCancelled(true); // Cancel chat input as we are handling it here

                final String messageText = message;
                MineClans.runForEntity(player, () -> {
                    try {
                        double amount = Double.parseDouble(messageText);

                        switch (enteringType) {
                            case WITHDRAWAL:
                                FactionsWithdrawCommand.onCommand(player, amount);
                                break;
                            case DEPOSIT:
                                FactionsDepositCommand.onCommand(player, amount);
                                break;
                        }

                    } catch (NumberFormatException e) {
                        String basePath = enteringType == EnteringType.WITHDRAWAL ? "factions.withdraw." : "factions.deposit.";
                        ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "invalid_amount").replace("%amount%", messageText));
                    }
                });
            }
        }

        if (!event.isCancelled() && chatEnabled) {
            decorateGlobal(event, player, plugin.getChatSettings());
        }
    }

    private static FactionChatResult sendChannel(ChatChannel channel, Player player, String message) {
        MineClans plugin = MineClans.getInstance();
        switch (channel) {
            case ALLIANCE:
                return plugin.getAPI().sendAllianceMessage(player, message);
            case TRUCE:
                return plugin.getAPI().sendTruceMessage(player, message);
            default:
                return plugin.getAPI().sendFactionMessage(player, message);
        }
    }

    private static String channelLabel(ChatChannel channel) {
        switch (channel) {
            case ALLIANCE:
                return "ALLIANCE";
            case TRUCE:
                return "TRUCE";
            default:
                return "FACTION";
        }
    }

    /**
     * Adds the clan tag in front of the sender name. The tag comes from the
     * PlaceholderAPI hook when that plugin is present and resolves it, and from
     * the fallback template otherwise. Players outside a clan get no tag.
     */
    private void decorateGlobal(AsyncPlayerChatEvent event, Player player, ChatSettings settings) {
        if (!settings.globalEnabled()) {
            return;
        }
        MineClans plugin = MineClans.getInstance();
        FactionPlayer factionPlayer = plugin.getAPI().getFactionPlayer(player.getUniqueId());
        Faction faction = factionPlayer == null ? null : factionPlayer.getFactionIfCached();
        if (faction == null) {
            return;
        }

        String tag = null;
        String template = settings.globalClanTag();
        if (template != null && Bukkit.getPluginManager().isPluginEnabled(PLACEHOLDER_API)) {
            String resolved = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, template);
            // An unresolved placeholder comes back unchanged, so fall through to the fallback.
            if (resolved != null && !resolved.equals(template)) {
                tag = resolved;
            }
        }
        if (tag == null) {
            Map<String, String> values = new HashMap<>();
            values.put("clan", faction.getDisplayName());
            values.put("role", settings.roleSymbol(faction.getRank(player.getUniqueId())));
            tag = ChatFormat.render(settings.globalFallbackTag(), values);
        }
        if (tag.isEmpty()) {
            return;
        }
        event.setFormat(ChatFormat.insertBeforeName(event.getFormat(), tag));
    }
}
