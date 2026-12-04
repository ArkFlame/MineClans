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
import com.arkflame.mineclans.utils.AmountParser;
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
    /** Typed in place of an amount to end a bank prompt early. Not localized: it is a fixed command word. */
    static final String BANK_CANCEL_WORD = "cancel";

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
            // A pending bank amount prompt takes the next line before any clan channel can, so a typed amount
            // never reaches clan or public chat.
            if (bankEnabled && handleBankPrompt(event, player, factionPlayer, message)) {
                return;
            }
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

        }

        if (!event.isCancelled() && chatEnabled) {
            decorateGlobal(event, player, plugin.getChatSettings());
        }
    }

    /**
     * Answers the one pending bank prompt with this chat line. Returns false when no prompt is pending, so the
     * line goes on through normal routing. When a prompt is pending the line is always cancelled, so it never
     * reaches public chat, whatever it says.
     *
     * <p>The line is parsed here with {@link AmountParser}. A refused amount keeps the prompt open so it can be
     * typed again until the window closes. The cancel word ends the prompt. A valid amount consumes the prompt
     * and is handed to the same command path as /f deposit and /f withdraw, which re-checks the role at the
     * moment the amount arrives, on the region thread of the player.
     */
    private boolean handleBankPrompt(AsyncPlayerChatEvent event, Player player, FactionPlayer factionPlayer,
            String message) {
        EnteringType pending = factionPlayer.getEnteringTypeIfValid();
        if (pending == null) {
            return false;
        }
        event.setCancelled(true);
        String text = message == null ? "" : message.trim();

        if (BANK_CANCEL_WORD.equalsIgnoreCase(text)) {
            factionPlayer.cancelEnteringAmount();
            sendLocalized(player, "factions.bank.cancelled");
            return true;
        }
        if (!AmountParser.isValid(text)) {
            String basePath = pending == EnteringType.WITHDRAWAL ? "factions.withdraw." : "factions.deposit.";
            String echo = AmountParser.echo(text);
            sendLocalized(player, basePath + "invalid_amount", "%amount%", echo);
            return true;
        }

        EnteringType taken = factionPlayer.consumeEnteringAmount();
        if (taken == null) {
            return true; // The window closed between the check and the take; the line stays private.
        }
        MineClans.runForEntity(player, () -> {
            if (taken == EnteringType.WITHDRAWAL) {
                FactionsWithdrawCommand.onCommand(player, text);
            } else {
                FactionsDepositCommand.onCommand(player, text);
            }
        });
        return true;
    }

    private static void sendLocalized(Player player, String key, String... replacements) {
        MineClans.runForEntity(player, () -> {
            String line = MineClans.getInstance().getMessages(player).getText(key);
            for (int i = 0; i + 1 < replacements.length; i += 2) {
                line = line.replace(replacements[i], replacements[i + 1]);
            }
            ChatColors.sendMessage(player, line);
        });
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
