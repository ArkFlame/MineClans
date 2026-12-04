package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.services.RolePermissionRules.Decision;

public class RolePermissionCatalogueTest {
    private static final List<String> DEFAULTS = Arrays.asList("invite", "kick", "claim");

    private final List<String> warnings = new ArrayList<>();

    private RolePermissionCatalogue catalogue() {
        return new RolePermissionCatalogue();
    }

    @Test
    public void mixedCaseEntriesAreLowercasedAndWarnedOnce() {
        List<String> names = catalogue().resolve(Arrays.asList("Invite", "KICK", "claim"), DEFAULTS, warnings::add);

        assertEquals(Arrays.asList("invite", "kick", "claim"), names);
        assertEquals(1, warnings.size());
    }

    @Test
    public void whitespaceAndBlankEntriesAreTrimmedAndDropped() {
        List<String> names = catalogue().resolve(Arrays.asList(" invite ", "", "   ", "\tkick\t"), DEFAULTS,
                warnings::add);

        assertEquals(Arrays.asList("invite", "kick"), names);
        assertEquals(1, warnings.size());
    }

    @Test
    public void duplicatesAfterNormalisationAreDroppedKeepingTheFirst() {
        List<String> names = catalogue().resolve(Arrays.asList("Invite", "invite", " INVITE ", "kick"), DEFAULTS,
                warnings::add);

        assertEquals(Arrays.asList("invite", "kick"), names);
        assertEquals(1, warnings.size());
    }

    @Test
    public void nonStringEntriesAreDropped() {
        List<String> names = catalogue().resolve(Arrays.asList(1, "kick", null, true), DEFAULTS, warnings::add);

        assertEquals(Collections.singletonList("kick"), names);
        assertEquals(1, warnings.size());
    }

    @Test
    public void alreadyCleanListIsNotWarned() {
        List<String> names = catalogue().resolve(Arrays.asList("invite", "kick"), DEFAULTS, warnings::add);

        assertEquals(Arrays.asList("invite", "kick"), names);
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void missingConfigUsesTheFallbackWithoutWarning() {
        List<String> names = catalogue().resolve(null, DEFAULTS, warnings::add);

        assertEquals(DEFAULTS, names);
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void sameConfigListIsNotNormalisedAgain() {
        RolePermissionCatalogue catalogue = catalogue();
        List<String> raw = Arrays.asList("Invite", "kick");

        List<String> first = catalogue.resolve(raw, DEFAULTS, warnings::add);
        List<String> second = catalogue.resolve(raw, DEFAULTS, warnings::add);

        assertTrue(first == second);
        assertEquals(1, warnings.size());
    }

    @Test
    public void aReloadedConfigWithTheSameProblemDoesNotWarnAgain() {
        RolePermissionCatalogue catalogue = catalogue();

        catalogue.resolve(Arrays.asList("Invite"), DEFAULTS, warnings::add);
        List<String> reloaded = catalogue.resolve(Arrays.asList("Kick", " Claim "), DEFAULTS, warnings::add);

        assertEquals(Arrays.asList("kick", "claim"), reloaded);
        assertEquals("the one-time warning must not repeat on reload", 1, warnings.size());
    }

    @Test
    public void setAndCheckAgreeOnAMixedCaseConfiguredPermission() {
        List<String> names = catalogue().resolve(Arrays.asList("Invite", "Kick"), DEFAULTS, warnings::add);

        // The set path normalises the name it is given before the membership test, exactly as the check does.
        assertTrue(names.contains(RolePermissionRules.normalise("  INVITE ")));
        assertEquals(Decision.ALLOW, RolePermissionRules.checkToggle(
                com.arkflame.mineclans.enums.Rank.LEADER, com.arkflame.mineclans.enums.Rank.MEMBER,
                "  INVITE ", names, false));
    }
}
