package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import com.arkflame.mineclans.services.UpgradesService.Definitions;
import com.arkflame.mineclans.services.UpgradesService.PaymentSource;
import com.arkflame.mineclans.services.UpgradesService.Tier;
import com.arkflame.mineclans.utils.MaterialFallbacks;

/**
 * Turns upgrades.yml sections into tier definitions. Pure parsing: no server, no I/O beyond the given
 * configuration, so it is exercised directly by unit tests.
 */
final class UpgradeDefinitionParser {
    private UpgradeDefinitionParser() {
    }

    static Definitions parse(YamlConfiguration config, Consumer<String> warnings) {
        Map<UpgradeType, List<Tier>> parsed = new EnumMap<>(UpgradeType.class);
        for (UpgradeType type : UpgradeType.values()) {
            List<Tier> levels = new ArrayList<>();
            for (Map<?, ?> entry : config.getMapList("upgrades." + type.key() + ".levels")) {
                try {
                    int previous = levels.isEmpty() ? 0 : levels.get(levels.size() - 1).value;
                    levels.add(parseLevel(type, entry, previous));
                } catch (IllegalArgumentException exception) {
                    warnings.accept("Invalid MineClans " + type.key() + " level "
                            + (levels.size() + 1) + ": " + exception.getMessage());
                    break;
                }
            }
            parsed.put(type, levels);
        }
        PaymentSource source = PaymentSource.PLAYER;
        try {
            source = PaymentSource.parse(config.get("payment-source"));
        } catch (IllegalArgumentException exception) {
            warnings.accept("Invalid MineClans upgrades " + exception.getMessage() + "; using player");
        }
        return new Definitions(config.getBoolean("enabled", true),
                Math.max(1, config.getInt("base_member_cap", 5)), parsed, source);
    }

    /**
     * Parses one level and verifies it raises the effect above {@code previous}.
     * Used by {@link UpgradesService#reload()} so an invalid level is skipped, never applied.
     */
    static Tier parseLevel(UpgradeType type, Map<?, ?> entry, int previous) {
        Tier tier = parseTier(entry);
        int minimum = previous > 0 ? previous : (type == UpgradeType.CHEST_PAGES ? 1 : 0);
        if (tier.value <= minimum) {
            throw new IllegalArgumentException("effect must increase from " + minimum);
        }
        return tier;
    }

    static Tier parseTier(Map<?, ?> entry) {
        Map<?, ?> requirements = values(entry.get("requirements"));
        List<UpgradeItemRequirement> items = new ArrayList<>();
        Object configuredItems = requirements.get("items");
        if (configuredItems != null) {
            if (!(configuredItems instanceof List)) {
                throw new IllegalArgumentException("items must be a list");
            }
            for (Object object : (List<?>) configuredItems) {
                Map<?, ?> item = values(object);
                Material material = MaterialFallbacks.lookup(String.valueOf(item.get("material")),
                        Material::matchMaterial);
                int amount = integer(item.get("amount"), 0);
                if (material == null || material == Material.AIR || amount <= 0) {
                    throw new IllegalArgumentException("invalid item requirement: " + item);
                }
                Integer customModelData = item.get("custom-model-data") == null
                        ? null : integer(item.get("custom-model-data"), 0);
                items.add(new UpgradeItemRequirement(material, amount, text(item.get("name")),
                        text(item.get("lore-contains")), customModelData));
            }
        }
        int value = integer(entry.get("value"), -1);
        if (value <= 0) {
            throw new IllegalArgumentException("level value must be a positive integer: " + entry.get("value"));
        }
        return new Tier(value, number(requirements.get("money"), 0),
                integer(requirements.get("min_members"), 0), integer(requirements.get("min_kills"), 0),
                integer(requirements.get("tasks"), 0), items);
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Map<?, ?> values(Object value) {
        if (value == null) return Collections.emptyMap();
        if (value instanceof ConfigurationSection) return ((ConfigurationSection) value).getValues(false);
        if (value instanceof Map) return (Map<?, ?>) value;
        throw new IllegalArgumentException("expected a mapping");
    }

    private static double number(Object value, double fallback) {
        double amount = value == null ? fallback : Double.parseDouble(value.toString());
        if (!Double.isFinite(amount) || amount < 0) throw new IllegalArgumentException("invalid value: " + value);
        return amount;
    }

    private static int integer(Object value, int fallback) {
        double amount = number(value, fallback);
        if (amount > Integer.MAX_VALUE || amount != (int) amount) {
            throw new IllegalArgumentException("expected a non-negative integer: " + amount);
        }
        return (int) amount;
    }
}
