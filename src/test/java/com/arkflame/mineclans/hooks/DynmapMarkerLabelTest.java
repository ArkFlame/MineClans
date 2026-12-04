package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.dynmap.markers.AreaMarker;
import org.junit.Test;

/**
 * A clan rename must reach the Dynmap area marker label, not only its description. The marker is found and updated
 * in place, so the label has to be set on the existing marker. A java.lang.reflect proxy stands in for Dynmap.
 */
public class DynmapMarkerLabelTest {

    /** Records every label write; reads return the label as last set. */
    private static final class FakeMarker {
        final List<String> labelWrites = new ArrayList<>();
        String label;

        FakeMarker(String label) {
            this.label = label;
        }

        AreaMarker asAreaMarker() {
            return (AreaMarker) Proxy.newProxyInstance(AreaMarker.class.getClassLoader(),
                    new Class<?>[] {AreaMarker.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getLabel":
                                return label;
                            case "setLabel":
                                label = (String) args[0];
                                labelWrites.add(label);
                                return null;
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "equals":
                                return proxy == args[0];
                            case "toString":
                                return "FakeMarker";
                            default:
                                return null;
                        }
                    });
        }
    }

    @Test
    public void renameUpdatesLabelOfExistingMarker() {
        FakeMarker fake = new FakeMarker("OldName");
        DynmapIntegration.syncMarkerLabel(fake.asAreaMarker(), "NewName");
        assertEquals("NewName", fake.label);
        assertEquals(1, fake.labelWrites.size());
    }

    @Test
    public void unchangedLabelIsNotRewritten() {
        FakeMarker fake = new FakeMarker("SameName");
        DynmapIntegration.syncMarkerLabel(fake.asAreaMarker(), "SameName");
        assertTrue("no write when the label already matches", fake.labelWrites.isEmpty());
    }

    @Test
    public void missingLabelIsWrittenAsTheClanName() {
        FakeMarker fake = new FakeMarker(null);
        DynmapIntegration.syncMarkerLabel(fake.asAreaMarker(), "Clan");
        assertEquals("Clan", fake.label);
    }
}
