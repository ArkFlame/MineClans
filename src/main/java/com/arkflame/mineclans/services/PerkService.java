package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.daos.sql.PerkDAO;

/**
 * Clan shop-lite: leaders buy temporary potion perks with clan bank money. The
 * effects are only applied while a member stands inside their own claims.
 */
public final class PerkService {
    public static final String FEATURE = "perks";

    public static final class Perk {
        public final String key;
        public final String name;
        public final Material material;
        public final double price;
        public final long durationMillis;
        public final List<PotionEffect> effects;

        public Perk(String key, String name, Material material, double price, long durationMillis,
                List<PotionEffect> effects) {
            this.key = key;
            this.name = name;
            this.material = material;
            this.price = price;
            this.durationMillis = durationMillis;
            this.effects = effects;
        }
    }

    private final MineClans plugin;
    /** Replaced wholesale by reload(); read from region threads, so never mutated in place. */
    private volatile Map<String, Perk> perks = Collections.emptyMap();
    private final Map<UUID, Map<String, Long>> active = new ConcurrentHashMap<>();
    private volatile boolean enabled;

    public PerkService(MineClans plugin) {
        this.plugin = plugin;
        reload();
    }

    public synchronized void reload() {
        ConfigService configs = plugin.getConfigService();
        enabled = configs == null || configs.isEnabled(FEATURE);
        Map<String, Perk> loaded = new LinkedHashMap<>();
        ConfigurationSection section = configs == null ? null : configs.getSection(FEATURE, "perks");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Perk perk = parse(key, section.getConfigurationSection(key));
                if (perk != null) {
                    loaded.put(key.toLowerCase(Locale.ROOT), perk);
                }
            }
        }
        perks = Collections.unmodifiableMap(loaded);
    }

    /**
     * True when a periodic apply pass has any work for this member's clan: perks
     * not loaded yet (the pass loads them) or at least one owned perk.
     */
    public boolean mayApply(FactionPlayer profile) {
        if (!enabled || profile == null) {
            return false;
        }
        Faction faction = profile.getFactionIfCached();
        if (faction == null) {
            return false;
        }
        Map<String, Long> owned = active.get(faction.getId());
        return owned == null || !owned.isEmpty();
    }

    private Perk parse(String key, ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        Material material = Material.matchMaterial(section.getString("material", "POTION"));
        if (material == null || material == Material.AIR) {
            plugin.getLogger().warning("Ignoring perk " + key + ": unknown material");
            return null;
        }
        List<PotionEffect> effects = new ArrayList<>();
        for (String entry : section.getStringList("effects")) {
            String[] parts = entry.split(",");
            if (parts.length < 2) {
                continue;
            }
            PotionEffectType type = PotionEffectType.getByName(parts[0].trim().toUpperCase(Locale.ROOT));
            if (type == null) {
                plugin.getLogger().warning("Ignoring perk effect " + parts[0] + " on " + key);
                continue;
            }
            int amplifier;
            try {
                amplifier = Math.max(0, Integer.parseInt(parts[1].trim()));
            } catch (NumberFormatException ignored) {
                amplifier = 0;
            }
            // Duration is refreshed continuously while inside claims.
            effects.add(new PotionEffect(type, 20 * 15, amplifier, true, false));
        }
        if (effects.isEmpty()) {
            return null;
        }
        return new Perk(key.toLowerCase(Locale.ROOT), section.getString("name", key), material,
                Math.max(0, section.getDouble("price", 0)),
                Math.max(1, section.getInt("duration-minutes", 60)) * 60_000L, effects);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<Perk> perks() {
        return new ArrayList<>(perks.values());
    }

    public Perk perk(String key) {
        return key == null ? null : perks.get(key.toLowerCase(Locale.ROOT));
    }

    /** Loads a clan's active perks; called when a leader opens the menu. */
    public void load(Faction faction) {
        load(faction, null);
    }

    /** Loads owned perks once, then runs {@code then} (on whichever thread finished the load). */
    public void load(Faction faction, Runnable then) {
        loadThen(faction, then == null ? null : ok -> then.run());
    }

    /** As {@link #load(Faction, Runnable)}, but tells the callback whether the load succeeded. */
    private void loadThen(Faction faction, Consumer<Boolean> then) {
        if (!enabled || faction == null) {
            return;
        }
        UUID id = faction.getId();
        if (active.containsKey(id)) {
            if (then != null) {
                then.accept(true);
            }
            return;
        }
        plugin.getDatabaseExecutor()
                .run(() -> active.putIfAbsent(id, new ConcurrentHashMap<>(
                        plugin.getDatabaseProvider().getPerkDAO().load(id))))
                .whenComplete((ignored, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not load perks for " + id, error);
                    }
                    if (then != null) {
                        then.accept(error == null);
                    }
                });
    }

    public boolean owns(Faction faction, Perk perk) {
        if (faction == null || perk == null) {
            return false;
        }
        Map<String, Long> owned = active.get(faction.getId());
        Long expires = owned == null ? null : owned.get(perk.key);
        return PerkRules.isOwned(expires, System.currentTimeMillis());
    }

    /** Remaining minutes rounded up, or 0 when not owned. */
    public long remainingMinutes(Faction faction, Perk perk) {
        if (faction == null || perk == null) {
            return 0;
        }
        Map<String, Long> owned = active.get(faction.getId());
        Long expires = owned == null ? null : owned.get(perk.key);
        return PerkRules.remainingMinutes(expires, System.currentTimeMillis());
    }

    /** Money and persistence touchpoints of one purchase, so the charge-then-grant order can be tested. */
    interface PurchaseStore {
        boolean withdraw(UUID factionId, double amount);

        void deposit(UUID factionId, double amount);

        void saveFaction(Faction faction);

        void savePerk(UUID factionId, String perkKey, long expiresAt);
    }

    enum PurchaseOutcome { GRANTED, NO_MONEY }

    /**
     * Charges the clan and records the perk. Order: check balance, withdraw, save the clan, save the perk, then
     * publish in memory. If either save throws, the money is deposited back and the clan saved again before the
     * failure propagates, so a failed purchase leaves the balance unchanged and the perk unowned.
     */
    static PurchaseOutcome settlePurchase(PurchaseStore store, Map<UUID, Map<String, Long>> active,
            Faction faction, Perk perk, long now) {
        UUID id = faction.getId();
        if (!PerkRules.canAfford(faction.getBalance(), perk.price)) {
            return PurchaseOutcome.NO_MONEY;
        }
        if (!store.withdraw(id, perk.price)) {
            return PurchaseOutcome.NO_MONEY;
        }
        Long current = active.getOrDefault(id, Collections.emptyMap()).get(perk.key);
        long expires = PerkRules.expiryAfterPurchase(now, current, perk.durationMillis);
        try {
            store.saveFaction(faction);
            store.savePerk(id, perk.key, expires);
        } catch (RuntimeException failure) {
            store.deposit(id, perk.price);
            store.saveFaction(faction);
            throw failure;
        }
        active.computeIfAbsent(id, ignored -> new ConcurrentHashMap<>()).put(perk.key, expires);
        return PurchaseOutcome.GRANTED;
    }

    /** Per-clan in-flight guard: a second purchase for the same clan is dropped until the first settles. */
    static final class PurchaseGate {
        private final java.util.Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

        boolean tryEnter(UUID factionId) {
            return inFlight.add(factionId);
        }

        void leave(UUID factionId) {
            inFlight.remove(factionId);
        }
    }

    /**
     * Hands a purchase body to {@code submitter} and releases the clan's gate when it settles. A submitter that
     * throws synchronously (the pool refused the task) also releases the gate, and the body never runs, so the
     * refusal reaches the caller's exceptionally handler instead of locking the clan out until restart. The caller
     * must already hold the gate via {@link PurchaseGate#tryEnter}.
     */
    static CompletableFuture<Void> submitPurchase(PurchaseGate gate, UUID factionId,
            Function<Runnable, CompletableFuture<Void>> submitter, Runnable body) {
        CompletableFuture<Void> settled;
        try {
            settled = submitter.apply(body);
        } catch (RuntimeException rejected) {
            gate.leave(factionId);
            CompletableFuture<Void> failed = new CompletableFuture<>();
            failed.completeExceptionally(rejected);
            return failed;
        }
        return settled.whenComplete((ignored, error) -> gate.leave(factionId));
    }

    private final PurchaseGate buying = new PurchaseGate();

    public void purchase(Faction faction, Player player, Perk perk, Runnable refresh) {
        if (!enabled || faction == null || player == null || perk == null) {
            return;
        }
        FactionPlayer profile = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
        if (profile == null || !profile.getRank().isEqualOrHigherThan(Rank.LEADER)
                || !player.getUniqueId().equals(faction.getOwner())) {
            player.sendMessage(plugin.getMessages(player).getText("features.perks.leader-only"));
            return;
        }
        UUID id = faction.getId();
        if (!buying.tryEnter(id)) {
            return;
        }
        if (!active.containsKey(id)) {
            buying.leave(id);
            loadThen(faction, loaded -> {
                if (PerkRules.retryPurchaseAfterLoad(loaded)) {
                    MineClans.runForEntity(player, () -> purchase(faction, player, perk, refresh));
                }
            });
            return;
        }
        PurchaseStore store = new PurchaseStore() {
            @Override
            public boolean withdraw(UUID factionId, double amount) {
                return plugin.getFactionManager().withdraw(factionId, amount);
            }

            @Override
            public void deposit(UUID factionId, double amount) {
                plugin.getFactionManager().deposit(factionId, amount);
            }

            @Override
            public void saveFaction(Faction clan) {
                plugin.getFactionManager().saveFactionToDatabase(clan);
            }

            @Override
            public void savePerk(UUID factionId, String perkKey, long expiresAt) {
                plugin.getDatabaseProvider().getPerkDAO().save(factionId, perkKey, expiresAt);
            }
        };
        submitPurchase(buying, id, task -> plugin.getDatabaseExecutor().run(task::run), () -> {
            if (settlePurchase(store, active, faction, perk, System.currentTimeMillis()) == PurchaseOutcome.NO_MONEY) {
                if (player.isOnline()) {
                    MineClans.runForEntity(player, () -> player.sendMessage(
                            plugin.getMessages(player).getText("features.perks.no-money")));
                }
                return;
            }
            if (player.isOnline()) {
                MineClans.runForEntity(player, () -> {
                    player.sendMessage(plugin.getMessages(player).getText("features.perks.purchased",
                            "%perk%", perk.name, "%minutes%", Long.toString(perk.durationMillis / 60_000L)));
                    if (refresh != null) {
                        refresh.run();
                    }
                });
            }
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "Could not purchase perk " + perk.key + " for " + id, error);
            return null;
        });
    }

    /**
     * Re-applies owned perk effects for a member standing in their own claim.
     * Called from the repeating benefits task, so it must stay cheap.
     */
    public void apply(FactionPlayer profile, Player player) {
        if (!enabled || profile == null || player == null) {
            return;
        }
        Faction faction = profile.getFactionIfCached();
        if (faction == null) {
            return;
        }
        Map<String, Long> owned = active.get(faction.getId());
        if (owned == null) {
            // Nothing loaded yet (for example after a restart); load once so
            // members standing in their claims still receive owned perks.
            load(faction);
            return;
        }
        if (owned.isEmpty()) {
            return;
        }
        ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(player.getLocation().getBlockX() >> 4,
                player.getLocation().getBlockZ() >> 4, player.getLocation().getWorld().getName());
        if (claim == null || !faction.getId().equals(claim.getFactionId())) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Map.Entry<String, Long> entry : owned.entrySet()) {
            if (entry.getValue() <= now) {
                owned.remove(entry.getKey(), entry.getValue());
                changed = true;
                continue;
            }
            Perk perk = perks.get(entry.getKey());
            if (perk == null) {
                continue;
            }
            for (PotionEffect effect : perk.effects) {
                if (!hasStronger(player, effect)) {
                    player.addPotionEffect(effect, true);
                }
            }
        }
        if (changed && owned.isEmpty()) {
            active.remove(faction.getId(), owned);
        }
    }

    /** Legacy-safe check for an equal or stronger effect already applied. */
    private boolean hasStronger(Player player, PotionEffect effect) {
        for (PotionEffect current : player.getActivePotionEffects()) {
            if (current.getType().equals(effect.getType()) && current.getAmplifier() >= effect.getAmplifier()
                    && current.getDuration() > 40) {
                return true;
            }
        }
        return false;
    }

    public Map<String, Long> owned(Faction faction) {
        Map<String, Long> owned = faction == null ? null : active.get(faction.getId());
        return owned == null ? new LinkedHashMap<>() : new LinkedHashMap<>(owned);
    }

    public void forget(UUID factionId) {
        active.remove(factionId);
    }

    public void clear() {
        active.clear();
    }
}
