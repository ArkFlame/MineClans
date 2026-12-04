package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.UUID;

import com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO;
import com.arkflame.mineclans.utils.AmountParser;

/**
 * Pure rules for achievement rewards and titles. A tier entry in achievements.yml is either a plain threshold
 * ({@code 50}) or a map ({@code {at: 50, title: "Reaper", reward: {money: 500, commands: [...]}}}). Both forms count
 * toward {@link ClanAchievementRules#parse}, so the progress view does not change when rewards are added.
 */
public final class AchievementRewards {
    private static final Logger LOGGER = Logger.getLogger("MineClans");
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();


    private AchievementRewards() {
    }

    /** One tier of one track, with its optional title and reward. */
    public static final class Tier {
        public final String track;
        public final int threshold;
        public final String title;
        public final double money;
        public final List<String> commands;

        Tier(String track, int threshold, String title, double money, List<String> commands) {
            this.track = track;
            this.threshold = threshold;
            this.title = title;
            this.money = money;
            this.commands = Collections.unmodifiableList(commands);
        }

        /** Stable grant key stored in clan_achievements, for example {@code kills:50}. */
        public String key() {
            return track + ":" + threshold;
        }
    }

    /**
     * Cleans one track's raw list. Bad entries are skipped, duplicate thresholds keep the first entry, and the track
     * is capped at {@link ClanAchievementRules#MAX_TIERS} ascending thresholds.
     */
    public static List<Tier> parseTrack(String track, List<?> raw) {
        if (raw == null) {
            return Collections.emptyList();
        }
        TreeMap<Integer, Tier> byThreshold = new TreeMap<>();
        for (Object item : raw) {
            Integer threshold = ClanAchievementRules.thresholdOf(item);
            if (threshold == null || threshold <= 0 || byThreshold.containsKey(threshold)) {
                continue;
            }
            String title = null;
            double money = 0.0;
            List<String> commands = new ArrayList<>();
            if (item instanceof Map) {
                Map<?, ?> entry = (Map<?, ?>) item;
                Object rawTitle = entry.get("title");
                if (rawTitle != null && !rawTitle.toString().trim().isEmpty()) {
                    title = rawTitle.toString().trim();
                }
                Object reward = entry.get("reward");
                if (reward instanceof Map) {
                    Map<?, ?> rewardMap = (Map<?, ?>) reward;
                    money = number(rewardMap.get("money"));
                    Object rawCommands = rewardMap.get("commands");
                    if (rawCommands instanceof List) {
                        for (Object command : (List<?>) rawCommands) {
                            if (command != null && !command.toString().trim().isEmpty()) {
                                commands.add(command.toString());
                            }
                        }
                    }
                }
            }
            byThreshold.put(threshold, new Tier(track, threshold, title, moneyOf(track + ":" + threshold, money), commands));
        }
        List<Tier> tiers = new ArrayList<>();
        for (Tier tier : byThreshold.values()) {
            if (tiers.size() == ClanAchievementRules.MAX_TIERS) {
                break;
            }
            tiers.add(tier);
        }
        return Collections.unmodifiableList(tiers);
    }

    /** Every tier whose threshold the current value reaches, in track order then threshold order. */
    public static List<Tier> due(Map<String, List<Tier>> tracks, Map<String, Long> values) {
        List<Tier> due = new ArrayList<>();
        for (Map.Entry<String, List<Tier>> track : tracks.entrySet()) {
            Long value = values.get(track.getKey());
            if (value == null) {
                continue;
            }
            for (Tier tier : track.getValue()) {
                if (value >= tier.threshold) {
                    due.add(tier);
                }
            }
        }
        return due;
    }

    /**
     * Records each due tier the clan does not hold yet and returns the ones this call inserted. Insert-if-absent in the
     * database makes a tier granted once even when evaluations overlap. Call on the database lane.
     */
    public static List<Tier> grantNew(ClanAchievementDAO dao, UUID clanId, List<Tier> due, long now) {
        List<Tier> granted = new ArrayList<>();
        for (Tier tier : due) {
            if (dao.grantIfAbsent(clanId, tier.key(), now)) {
                granted.add(tier);
            }
        }
        return granted;
    }

    /** The title of the highest granted tier that has one, or null when no granted tier carries a title. */
    public static String title(List<Tier> granted) {
        Tier best = null;
        for (Tier tier : granted) {
            if (tier.title == null) {
                continue;
            }
            if (best == null || tier.threshold > best.threshold) {
                best = tier;
            }
        }
        return best == null ? null : best.title;
    }

    /** The title for a clan given the grant keys it holds. Keys that match no configured tier are ignored. */
    public static String titleFor(Map<String, List<Tier>> tracks, Set<String> grantedKeys) {
        List<Tier> granted = new ArrayList<>();
        for (List<Tier> tiers : tracks.values()) {
            for (Tier tier : tiers) {
                if (grantedKeys.contains(tier.key())) {
                    granted.add(tier);
                }
            }
        }
        return title(granted);
    }

    /**
     * Fills {@code %player%} and {@code %clan%} in a reward command. Both values are user text, so each one is reduced
     * to letters, digits, '_' and '-' first: a clan name cannot add selectors, arguments, separators or placeholders.
     */
    public static String command(String template, String player, String clan) {
        return template.replace("%player%", safeToken(player)).replace("%clan%", safeToken(clan));
    }

    /**
     * The players that pass {@code online}, in order. Call it on the server thread, where {@code isOnline} is a safe
     * Bukkit call, and hand the result to the economy thread: the list is fixed before the hop.
     */
    public static <P> List<P> onlineOf(List<P> players, Predicate<P> online) {
        List<P> out = new ArrayList<>(players.size());
        for (P player : players) {
            if (online.test(player)) {
                out.add(player);
            }
        }
        return out;
    }

    /** True when a reward command names {@code %player%}; such a command runs once per online member, others once. */
    public static boolean perPlayer(String template) {
        return template.contains("%player%");
    }

    static String safeToken(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            boolean plain = c < 128 && (Character.isLetterOrDigit(c) || c == '_' || c == '-');
            out.append(plain ? c : '_');
        }
        return out.toString();
    }

    /**
     * Reward money from config: 0 when absent or zero, the amount when {@link AmountParser#isRewardAmount} accepts it,
     * otherwise 0 with a warning. The warning is printed once per {@code where}, so a bad value does not repeat on
     * every reload or every grant.
     */
    public static double moneyOf(String where, double value) {
        if (value == 0.0) {
            return 0.0;
        }
        if (AmountParser.isRewardAmount(value)) {
            return value;
        }
        if (WARNED.add(where)) {
            LOGGER.warning("MineClans: reward money at " + where + " is " + value
                    + ", not a finite positive amount; paying 0 instead.");
        }
        return 0.0;
    }

    /** Config number as a double. Absent is 0; text that is not a number is NaN so {@link #moneyOf} rejects it. */
    private static double number(Object raw) {
        if (raw instanceof Number) {
            return ((Number) raw).doubleValue();
        }
        if (raw instanceof String) {
            try {
                return Double.parseDouble(((String) raw).trim());
            } catch (NumberFormatException e) {
                return Double.NaN;
            }
        }
        return 0.0;
    }
}
