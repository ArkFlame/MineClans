package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class DynmapIntegrationTest {
    /** Without a scheduler, a flush must never run on a region or async thread: it is skipped unless already on the server thread. */
    @Test
    public void flushPlanNeverRunsDynmapOffTheServerThreadWithoutAScheduler() {
        assertEquals(DynmapIntegration.FlushPlan.SCHEDULE, DynmapIntegration.planFlush(true, false));
        assertEquals(DynmapIntegration.FlushPlan.SCHEDULE, DynmapIntegration.planFlush(true, true));
        assertEquals(DynmapIntegration.FlushPlan.RUN_NOW, DynmapIntegration.planFlush(false, true));
        assertEquals(DynmapIntegration.FlushPlan.SKIP, DynmapIntegration.planFlush(false, false));
    }

    /** A skipped flush drains the batch, so the next change schedules again instead of waiting forever. */
    @Test
    public void drainingAfterASkipRearmsTheBatch() {
        DynmapMarkerBatch batch = new DynmapMarkerBatch();
        UUID clan = UUID.randomUUID();
        assertTrue(batch.add("m1", DynmapMarkerBatch.Change.claim(1, 2, "world", clan)));
        assertFalse(batch.add("m2", DynmapMarkerBatch.Change.claim(3, 4, "world", clan)));
        batch.drain();
        assertTrue(batch.add("m3", DynmapMarkerBatch.Change.claim(5, 6, "world", clan)));
    }

    @Test
    public void escapesMarkupSoClanNamesCannotInjectHtml() {
        assertEquals("&lt;b&gt;Bold&lt;/b&gt; &amp; &quot;x&quot; &#39;y&#39;",
                DynmapIntegration.escapeHtml("<b>Bold</b> & \"x\" 'y'"));
        assertEquals("", DynmapIntegration.escapeHtml(null));
    }

    @Test
    public void describesEachLineFromCatalogTemplateWithEscapedValues() {
        String template = "<div>%label%: %value%</div>";
        assertEquals("<div>Power: 10/20</div>",
                DynmapIntegration.describeLine(template, "Power", "10/20"));
        assertEquals("<div>Owner: &lt;img&gt;</div>",
                DynmapIntegration.describeLine(template, "Owner", "<img>"));
    }
}
