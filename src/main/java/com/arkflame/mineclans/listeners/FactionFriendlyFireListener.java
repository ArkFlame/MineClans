package com.arkflame.mineclans.listeners;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.projectiles.ProjectileSource;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.RelationsService;

public class FactionFriendlyFireListener implements Listener {
    private static final long FRIENDLY_FIRE_MESSAGE_COOLDOWN = 10000;
    private final Map<UUID, Long> lastMessageCooldowns = new ConcurrentHashMap<>();

    public boolean updateLastMessageCooldown(Entity entity) {
        UUID id = entity.getUniqueId();
        Long previous = lastMessageCooldowns.get(id);
        long now = System.currentTimeMillis();
        if (previous == null) {
            return lastMessageCooldowns.putIfAbsent(id, now) != null;
        }
        return now - previous < FRIENDLY_FIRE_MESSAGE_COOLDOWN || !lastMessageCooldowns.replace(id, previous, now);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastMessageCooldowns.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(ignoreCancelled = true, priority = org.bukkit.event.EventPriority.LOW)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        if (damager instanceof Projectile) {
            Projectile projectile = (Projectile) damager;
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Entity) {
                damager = (Entity) shooter;
            }
        }
        Entity entity = event.getEntity();
        if (damager == entity) {
            return;
        }
        if (!(damager instanceof Player) || !(entity instanceof Player)) {
            return;
        }
        Faction attackerFaction = MineClans.getInstance().getAPI().getFactionByPlayer(((Player) damager).getUniqueId());
        if (attackerFaction == null) {
            return;
        }
        Faction entityFaction = MineClans.getInstance().getAPI().getFactionByPlayer(((Player) entity).getUniqueId());
        if (entityFaction == null) {
            return;
        }
        RelationType relation = MineClans.getInstance().getFactionManager().getEffectiveRelation(attackerFaction, entityFaction);
        RelationsService relations = MineClans.getInstance().getRelationsService();
        boolean allow = FriendlyFireRules.hitAllowed(relation, attackerFaction.isFriendlyFire(),
                relations == null ? null : relations::friendlyFireAllowed);
        if (!allow) {
            event.setCancelled(true);
            Entity attacker = damager;
            MineClans.runForEntity(attacker, () -> {
                if (!updateLastMessageCooldown(attacker)) {
                    ChatColors.sendMessage(attacker, MineClans.getInstance().getMessages(attacker)
                            .getText("factions.friendly_fire.cannot_attack"));
                }
            });
        }
    }
}





