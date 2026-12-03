package com.arkflame.mineclans.providers.redis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;

/**
 * Characterization of the Redis faction-update subscriber. These tests pin the observable effects of each
 * message type on the in-memory faction state and on the broadcasts handed to the manager. Broadcasts are
 * recorded by a fake manager, so no server, plugin or database is involved.
 */
public class FactionMessageSubTest {
    private static final String CHANNEL = "mineclans";
    private static final String OWN = "me";
    private static final String REMOTE = "other";

    /** Fake context: records every broadcast the subscriber asks the manager to send. */
    private static final class RecordingManager extends FactionManager {
        final List<String> broadcasts = new ArrayList<>();

        RecordingManager() {
            super(null);
        }

        @Override
        public void sendFactionMessage(Faction faction, String message) {
            broadcasts.add("faction|" + message);
        }

        @Override
        public void sendAllianceMessage(Faction faction, String message) {
            broadcasts.add("alliance|" + message);
        }

        @Override
        public void sendLocalizedChat(Faction faction, String senderName, String roleSymbol, String message,
                boolean alliance) {
            broadcasts.add("localized|" + senderName + "|" + roleSymbol + "|" + message + "|" + alliance);
        }

        @Override
        public void sendTruceToRelatedFactions(Faction faction, String message) {
            broadcasts.add("truce|" + message);
        }

        @Override
        public void sendLocalizedTruceToRelatedFactions(Faction faction, String senderName, String roleSymbol,
                String message) {
            broadcasts.add("localizedTruce|" + senderName + "|" + roleSymbol + "|" + message);
        }
    }

    private final RecordingManager manager = new RecordingManager();
    private final FactionMessageSub sub = new FactionMessageSub(manager, null, CHANNEL, OWN,
            Logger.getLogger("FactionMessageSubTest"));

    private int names;

    private Faction newFaction() {
        return manager.createFaction(UUID.randomUUID(), "Clan" + "x" + (++names));
    }

    private void receive(String instance, String body) {
        sub.onMessage(CHANNEL, instance + ":" + body);
    }

    @Test
    public void ownInstanceEchoIsDroppedForStateAndBroadcasts() {
        Faction faction = newFaction();
        UUID id = faction.getId();
        receive(OWN, "faction:deposit:" + id + ":5.0");
        receive(OWN, "faction:addPlayer:" + id + ":" + UUID.randomUUID());
        receive(OWN, "faction:sendFactionMessage:" + id + ":hello");
        receive(OWN, "faction:createFaction:" + UUID.randomUUID() + ":" + UUID.randomUUID() + ":Gold");

        assertEquals(0.0, faction.getBalance(), 0.0);
        assertTrue(faction.getMembers().isEmpty());
        assertTrue(manager.broadcasts.isEmpty());
        assertNull(manager.getFactionIfCached("Gold"));
    }

    @Test
    public void otherChannelIsIgnored() {
        Faction faction = newFaction();
        sub.onMessage("someOtherChannel", REMOTE + ":faction:deposit:" + faction.getId() + ":5.0");
        assertEquals(0.0, faction.getBalance(), 0.0);
    }

    @Test
    public void remoteDepositAndWithdrawApplyOnce() {
        Faction faction = newFaction();
        UUID id = faction.getId();
        receive(REMOTE, "faction:deposit:" + id + ":10.0");
        assertEquals(10.0, faction.getBalance(), 0.0);
        receive(REMOTE, "faction:withdraw:" + id + ":4.0");
        assertEquals(6.0, faction.getBalance(), 0.0);
    }

    @Test
    public void remoteCreateFactionCreatesOnceAndDuplicateIsIgnored() {
        UUID factionId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        receive(REMOTE, "faction:createFaction:" + factionId + ":" + owner + ":Silver");
        Faction created = manager.getFactionIfCached("Silver");
        assertTrue(created != null && created.getId().equals(factionId));

        receive(REMOTE, "faction:createFaction:" + UUID.randomUUID() + ":" + UUID.randomUUID() + ":Silver");
        assertSame(created, manager.getFactionIfCached("Silver"));
    }

    @Test
    public void focusUpdateAppliesToCachedFaction() {
        Faction faction = newFaction();
        UUID focus = UUID.randomUUID();
        receive(REMOTE, "faction:focus:" + faction.getId() + ":" + focus);
        assertEquals(focus, faction.getFocusedFaction());
    }

    @Test
    public void announcementFriendlyFireOwnerAndNamesAreApplied() {
        Faction faction = newFaction();
        UUID id = faction.getId();
        UUID owner = UUID.randomUUID();

        receive(REMOTE, "faction:announcement:" + id + ":welcome");
        assertEquals("welcome", faction.getAnnouncement());
        receive(REMOTE, "faction:announcement:" + id);
        assertNull(faction.getAnnouncement());

        receive(REMOTE, "faction:updateFriendlyFire:" + id + ":true");
        assertTrue(faction.isFriendlyFire());

        receive(REMOTE, "faction:updateFactionOwner:" + id + ":" + owner);
        assertEquals(owner, faction.getOwner());

        // A display name must match the clan name ignoring case and colour codes.
        String shown = faction.getName().toUpperCase(java.util.Locale.ROOT);
        receive(REMOTE, "faction:updateDisplayName:" + id + ":" + shown);
        assertEquals(shown, faction.getDisplayName());
        receive(REMOTE, "faction:updateName:" + id + ":" + faction.getName());
        assertEquals(faction.getName(), faction.getDisplayName());
    }

    @Test
    public void relationUpdateSetsRelationTowardTarget() {
        Faction faction = newFaction();
        Faction target = newFaction();
        receive(REMOTE, "faction:updateRelation:" + faction.getId() + ":" + target.getId() + ":ally");
        assertEquals(RelationType.ALLY, faction.getRelationType(target.getId()));
    }

    @Test
    public void chestUpdateStartSetsEditingFlags() {
        Faction faction = newFaction();
        receive(REMOTE, "faction:startChestUpdate:" + faction.getId());
        assertTrue(faction.isEditingChest());
        assertTrue(faction.isReceivedSubDuringUpdate());
    }

    @Test
    public void unsupportedFactionActionChangesNothing() {
        Faction faction = newFaction();
        receive(REMOTE, "faction:bogusAction:" + faction.getId() + ":5.0");
        assertEquals(0.0, faction.getBalance(), 0.0);
        assertTrue(manager.broadcasts.isEmpty());
    }

    @Test
    public void plainFactionChatIsBroadcastOnceWithColonsKept() {
        Faction faction = newFaction();
        receive(REMOTE, "faction:sendFactionMessage:" + faction.getId() + ":hello:world");
        receive(REMOTE, "faction:sendAllianceMessage:" + faction.getId() + ":ally:chat");
        assertEquals(2, manager.broadcasts.size());
        assertEquals("faction|hello:world", manager.broadcasts.get(0));
        assertEquals("alliance|ally:chat", manager.broadcasts.get(1));
    }

    @Test
    public void localizedChatIsDecodedAndBroadcastOnce() {
        Faction faction = newFaction();
        String body = RedisChatCodec.encodeBody("hi: there");
        String role = RedisChatCodec.encodeBody("#");
        receive(REMOTE, "faction:" + RedisChatCodec.ACTION_LOCALIZED + ":" + faction.getId()
                + ":Alice:true:" + body + ":" + role);
        assertEquals(1, manager.broadcasts.size());
        assertEquals("localized|Alice|#|hi: there|true", manager.broadcasts.get(0));
    }

    @Test
    public void truceAndLocalizedTruceAreDecodedAndBroadcastOnce() {
        Faction faction = newFaction();
        receive(REMOTE, "faction:" + RedisChatCodec.ACTION_TRUCE + ":" + faction.getId() + ":"
                + RedisChatCodec.encodeBody("peace"));
        receive(REMOTE, "faction:" + RedisChatCodec.ACTION_LOCALIZED_TRUCE + ":" + faction.getId()
                + ":Bob:" + RedisChatCodec.encodeBody("truce text") + ":" + RedisChatCodec.encodeBody("*"));
        assertEquals(2, manager.broadcasts.size());
        assertEquals("truce|peace", manager.broadcasts.get(0));
        assertEquals("localizedTruce|Bob|*|truce text", manager.broadcasts.get(1));
    }

    @Test
    public void malformedBase64ChatIsDroppedWithoutBroadcast() {
        Faction faction = newFaction();
        receive(REMOTE, "faction:" + RedisChatCodec.ACTION_TRUCE + ":" + faction.getId() + ":%%%not-base64");
        receive(REMOTE, "faction:" + RedisChatCodec.ACTION_LOCALIZED + ":" + faction.getId()
                + ":Alice:true:%%%not-base64:" + RedisChatCodec.encodeBody("#"));
        assertTrue(manager.broadcasts.isEmpty());
    }

    @Test
    public void relationNameIsNormalizedAndUnknownNameFallsBackToNeutral() {
        Faction faction = newFaction();
        UUID target = UUID.randomUUID();
        Relation relation = new Relation(faction.getId(), target, "not-a-relation");
        assertEquals(RelationType.NEUTRAL, relation.getRelationType());
    }
}
