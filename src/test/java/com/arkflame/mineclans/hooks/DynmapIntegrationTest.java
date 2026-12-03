package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DynmapIntegrationTest {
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
