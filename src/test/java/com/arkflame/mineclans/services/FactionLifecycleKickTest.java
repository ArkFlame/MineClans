package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.managers.LeaderboardManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;

/**
 * The async API kick path, driven through the {@link FactionLifecycleService.LifecycleHost} seam against a real SQLite
 * database. Replaces the old source scan: the achievement evaluation, the {@code MemberLeaveEvent} and the server-thread
 * hop are now observed as calls on the host, in order, after the transaction commits.
 */
public class FactionLifecycleKickTest {
    private static final Logger LOGGER = Logger.getLogger("FactionLifecycleKickTest");

    /** Records every touchpoint in order and runs server-thread work inline. */
    private static final class RecordingHost implements FactionLifecycleService.LifecycleHost {
        final DisbandTombstones tombstones = new DisbandTombstones();
        final List<String> calls = new ArrayList<>();

        @Override
        public DisbandTombstones tombstones() {
            return tombstones;
        }

        @Override
        public void runOnServerThread(Runnable task) {
            calls.add("serverThread");
            task.run();
        }

        @Override
        public void forgetClanCaches(UUID factionId) {
        }

        @Override
        public void forgetPluginServices(UUID factionId) {
        }

        @Override
        public void forgetBankPrompts(java.util.Collection<UUID> memberIds) {
            for (UUID memberId : memberIds) {
                calls.add("forgetBankPrompts:" + memberId);
            }
        }

        @Override
        public void recordDisband(String clanName, String actorName) {
        }

        @Override
        public Player onlinePlayer(UUID playerId) {
            return null;
        }

        @Override
        public void memberLeft(Player player, Faction faction, boolean kicked) {
            calls.add("memberLeft:kicked=" + kicked);
        }

        @Override
        public void clanChanged(UUID factionId) {
            calls.add("clanChanged");
        }

        @Override
        public void removeMember(Faction faction, UUID playerId) {
            List<UUID> rest = new ArrayList<>(faction.getMembers());
            rest.remove(playerId);
            faction.setMembers(rest);
            calls.add("removeMember");
        }
    }

    private final DatabaseExecutor executor = new DatabaseExecutor();
    private final FactionManager factionManager = new FactionManager(executor);
    private final LeaderboardManager leaderboards = new LeaderboardManager(executor, null);
    private final RecordingHost host = new RecordingHost();
    private final UUID owner = UUID.randomUUID();
    private final UUID moderator = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private File dir;
    private DatabaseProvider provider;

    @Before
    public void openDatabase() throws Exception {
        dir = Files.createTempDirectory("lifecycle-kick-").toFile();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
    }

    @After
    public void closeDatabase() {
        provider.close();
        executor.shutdown();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        dir.delete();
    }

    private FactionLifecycleService service() {
        return new FactionLifecycleService(executor, provider, factionManager,
                new FactionPlayerManager(executor), null, null, leaderboards, host);
    }

    /** A clan with an owner, a moderator (the actor), and a plain member (the kick target). */
    private Faction clan() {
        Faction faction = new Faction(UUID.randomUUID());
        faction.setName("Alpha");
        faction.setOwner(owner);
        faction.setMembers(new ArrayList<>(Arrays.asList(owner, moderator, target)));
        faction.setRank(owner, Rank.LEADER);
        faction.setRank(moderator, Rank.MODERATOR);
        faction.setRank(target, Rank.MEMBER);
        factionManager.cache(faction);
        return faction;
    }

    @Test
    public void kickByAModeratorRemovesTheMemberThenFiresTheEventAndTheAchievementCheck() throws Exception {
        Faction clan = clan();

        service().kickPlayer(moderator, target, clan.getId()).get(10, TimeUnit.SECONDS);

        assertFalse("the kicked member must leave the clan", clan.isMember(target));
        assertEquals(Arrays.asList("serverThread", "removeMember", "forgetBankPrompts:" + target,
                "memberLeft:kicked=true", "clanChanged"), host.calls);
    }

    @Test
    public void aKickedMemberLosesAPendingBankPrompt() throws Exception {
        Faction clan = clan();

        service().kickPlayer(moderator, target, clan.getId()).get(10, TimeUnit.SECONDS);

        assertTrue("a kicked member must not keep a deposit or withdraw prompt: " + host.calls,
                host.calls.contains("forgetBankPrompts:" + target));
    }

    @Test
    public void aSelfLeaveLosesAPendingBankPrompt() throws Exception {
        Faction clan = clan();

        service().leaveFaction(target, clan.getId()).handle((ok, error) -> null).get(10, TimeUnit.SECONDS);

        assertTrue("a member who leaves must not keep a deposit or withdraw prompt: " + host.calls,
                host.calls.contains("forgetBankPrompts:" + target));
    }

    @Test
    public void kickByAPlainMemberIsRefusedAndNothingIsFired() throws Exception {
        Faction clan = clan();
        UUID plainMember = UUID.randomUUID();
        clan.setMembers(new ArrayList<>(Arrays.asList(owner, moderator, target, plainMember)));
        clan.setRank(plainMember, Rank.MEMBER);

        service().kickPlayer(plainMember, target, clan.getId()).get(10, TimeUnit.SECONDS);

        assertTrue("the target must stay in the clan", clan.isMember(target));
        assertTrue("a refused kick must not fire the event or the achievement check: " + host.calls,
                host.calls.isEmpty());
    }
}
