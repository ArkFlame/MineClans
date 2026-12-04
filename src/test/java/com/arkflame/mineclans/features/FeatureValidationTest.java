package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;

/**
 * Argument and rank checks of the clan feature commands, run through {@link FeatureSeam} with a fake seam and a
 * java.lang.reflect.Proxy player. No server, no MineClans singleton, no Mockito. Each test names the reply key the
 * command must send, so a changed order or a missing usage line fails here.
 */
public class FeatureValidationTest {

    private static final UUID SENDER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    /** Records every reply key in order; settings come from a map and fall back to the caller's default. */
    static final class FakeSeam implements FeatureSeam {
        boolean on = true;
        Standing standing;
        final Map<String, Long> settings = new HashMap<>();
        final List<String> replies = new ArrayList<>();

        @Override
        public boolean enabled(String feature) {
            return on;
        }

        @Override
        public Standing standing(UUID playerId) {
            return standing;
        }

        @Override
        public long longSetting(String feature, String path, long fallback) {
            Long value = settings.get(path);
            return value == null ? fallback : value;
        }

        @Override
        public int intSetting(String feature, String path, int fallback) {
            Long value = settings.get(path);
            return value == null ? fallback : value.intValue();
        }

        @Override
        public void reply(Player player, String key, String... replacements) {
            replies.add(key);
        }
    }

    private static Player sender() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getUniqueId":
                            return SENDER;
                        case "getName":
                            return "tester";
                        case "equals":
                            return proxy == args[0];
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "toString":
                            return "fake-player";
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    private static FeatureSeam.Standing clanAt(Rank rank) {
        return new FeatureSeam.Standing(new Faction(UUID.randomUUID(), SENDER, "clan", "Clan"), rank);
    }

    private static FeatureSeam.Standing clanless() {
        return new FeatureSeam.Standing(null, null);
    }

    private static List<String> keys(String... expected) {
        return Arrays.asList(expected);
    }

    // Check order for every feature subcommand (FeatureCommand.gate): feature switch, then clan and rank, then arguments.

    @Test
    public void trustWhenFeatureOffRepliesDisabledEvenForAClanless() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanless();
        new ClaimTrustFeature(null, seam).trust(sender(), null);
        assertEquals(keys("disabled"), seam.replies);
    }

    @Test
    public void untrustWhenFeatureOffRepliesDisabledEvenForAClanless() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanless();
        new ClaimTrustFeature(null, seam).untrust(sender(), null);
        assertEquals(keys("disabled"), seam.replies);
    }

    @Test
    public void trustedWhenFeatureOffRepliesDisabledEvenForAClanless() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanless();
        new ClaimTrustFeature(null, seam).list(sender(), null);
        assertEquals(keys("disabled"), seam.replies);
    }

    @Test
    public void tagWhenFeatureOffRepliesDisabledBeforeThePermissionCheck() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanless();
        new TagFeature(null, seam).execute(sender(), new String[] {"x"});
        assertEquals(keys("disabled"), seam.replies);
    }

    @Test
    public void welcomeWhenFeatureOffRepliesDisabledBeforeThePermissionCheck() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanless();
        new WelcomeFeature(null, seam).execute(sender(), new String[] {"x"});
        assertEquals(keys("disabled"), seam.replies);
    }

    @Test
    public void trustWithoutClanRepliesNoClanWhenFeatureIsOn() {
        FakeSeam seam = new FakeSeam();
        seam.standing = clanless();
        new ClaimTrustFeature(null, seam).trust(sender(), "bob");
        assertEquals(keys("no-clan"), seam.replies);
    }

    @Test
    public void trustWithoutCachedRecordRepliesNoClan() {
        FakeSeam seam = new FakeSeam();
        seam.standing = null;
        new ClaimTrustFeature(null, seam).trust(sender(), "bob");
        assertEquals(keys("no-clan"), seam.replies);
    }

    @Test
    public void trustByMemberBelowModeratorIsRankDenied() {
        FakeSeam seam = new FakeSeam();
        seam.standing = clanAt(Rank.MEMBER);
        new ClaimTrustFeature(null, seam).trust(sender(), "bob");
        assertEquals(keys("no-permission"), seam.replies);
    }

    @Test
    public void trustWhenFeatureDisabledRepliesDisabled() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanAt(Rank.MODERATOR);
        new ClaimTrustFeature(null, seam).trust(sender(), "bob");
        assertEquals(keys("disabled"), seam.replies);
    }

    @Test
    public void trustWithMissingTargetRepliesUsage() {
        FakeSeam seam = new FakeSeam();
        seam.standing = clanAt(Rank.MODERATOR);
        new ClaimTrustFeature(null, seam).trust(sender(), null);
        assertEquals(keys("trust-usage"), seam.replies);
    }

    @Test
    public void trustWithBlankTargetRepliesUsage() {
        FakeSeam seam = new FakeSeam();
        seam.standing = clanAt(Rank.LEADER);
        new ClaimTrustFeature(null, seam).trust(sender(), "   ");
        assertEquals(keys("trust-usage"), seam.replies);
    }

    // untrust: same order as trust

    @Test
    public void untrustWithMissingTargetRepliesUsage() {
        FakeSeam seam = new FakeSeam();
        seam.standing = clanAt(Rank.COLEADER);
        new ClaimTrustFeature(null, seam).untrust(sender(), "");
        assertEquals(keys("untrust-usage"), seam.replies);
    }

    @Test
    public void untrustWhenFeatureDisabledRepliesDisabled() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanAt(Rank.MODERATOR);
        new ClaimTrustFeature(null, seam).untrust(sender(), "bob");
        assertEquals(keys("disabled"), seam.replies);
    }

    @Test
    public void untrustByRecruitIsRankDenied() {
        FakeSeam seam = new FakeSeam();
        seam.standing = clanAt(Rank.RECRUIT);
        new ClaimTrustFeature(null, seam).untrust(sender(), null);
        assertEquals(keys("no-permission"), seam.replies);
    }

    // trusted (list): a read, so no rank check, only the clan and the switch

    @Test
    public void trustedWithoutClanRepliesNoClan() {
        FakeSeam seam = new FakeSeam();
        seam.standing = clanless();
        new ClaimTrustFeature(null, seam).list(sender(), "2");
        assertEquals(keys("no-clan"), seam.replies);
    }

    @Test
    public void trustedWhenFeatureDisabledRepliesDisabled() {
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        seam.standing = clanAt(Rank.RECRUIT);
        new ClaimTrustFeature(null, seam).list(sender(), null);
        assertEquals(keys("disabled"), seam.replies);
    }

    // stuck: no arguments, so the only checks are the settings and the per-player cooldown

    @Test
    public void stuckInsideCooldownRepliesCooldownWithoutTeleport() {
        FakeSeam seam = new FakeSeam();
        seam.settings.put("cooldown-seconds", 300L);
        StuckFeature stuck = new StuckFeature(null, seam);
        stuck.lastUse.put(SENDER, System.currentTimeMillis());
        stuck.execute(sender(), new String[0]);
        assertEquals(keys("stuck.cooldown"), seam.replies);
    }

    @Test
    public void stuckRepliesTheRealDisabledKeyWhenSwitchOffThroughBaseCommand() {
        // The router checks enabled() before execute; the base reply for an off switch is the shared disabled key.
        FakeSeam seam = new FakeSeam();
        seam.on = false;
        StuckFeature stuck = new StuckFeature(null, seam);
        assertTrue(!stuck.enabled());
        stuck.disabled(sender());
        assertEquals(keys("disabled"), seam.replies);
    }
}
