package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** JSON string quoting for webhook bodies: a clan name must never break out of its string literal. */
public class WebhookQuoteTest {

    @Test
    public void plainNameIsWrappedUnchanged() {
        assertEquals("\"Iron Wolves\"", WebhookService.quote("Iron Wolves"));
    }

    @Test
    public void nullBecomesAnEmptyString() {
        assertEquals("\"\"", WebhookService.quote(null));
    }

    @Test
    public void quotesAndBackslashesAreEscaped() {
        assertEquals("\"say \\\"hi\\\" \\\\ bye\"", WebhookService.quote("say \"hi\" \\ bye"));
    }

    @Test
    public void lineBreaksAndTabsUseTheirEscapes() {
        assertEquals("\"a\\nb\\rc\\td\"", WebhookService.quote("a\nb\rc\td"));
    }

    @Test
    public void otherControlCharactersBecomeUnicodeEscapes() {
        assertEquals("\"\\u0001x\\u001f\"", WebhookService.quote("\u0001x\u001f"));
    }

    @Test
    public void nonAsciiTextPassesThrough() {
        assertEquals("\"Ærø clan\"", WebhookService.quote("Ærø clan"));
    }
}
