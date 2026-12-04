package com.arkflame.mineclans.listeners;

import java.util.UUID;

import org.bukkit.entity.Player;

/**
 * Pure ordering of the cleanup that runs when a player leaves the server. Every step runs
 * exactly once per quit; the order matches the original listener so behaviour is unchanged.
 */
public final class QuitCleanup {

    private final QuitCleanupHost host;

    public QuitCleanup(QuitCleanupHost host) {
        this.host = host;
    }

    public void run(UUID playerId, Player player) {
        host.stopBorders(player);
        host.stopGlow(player);
        host.cancelTeleport(player);
        host.hideHolograms(player);
        host.forgetLanguage(player);
        host.forgetChatSpy(playerId);
        host.forgetRadar(playerId);
        host.cancelBankPrompt(playerId);
        if (host.hasCachedFaction(playerId)) {
            if (host.hasRallyPoint(playerId)) {
                host.removeFakeBeacon(player);
            }
            host.removeFactionEffects(player);
        }
        host.saveOnQuit(playerId).whenComplete((ignored, error) -> {
            if (error != null) {
                host.reportSaveFailure(playerId, error);
            }
        });
    }
}
