package com.arkflame.mineclans.api.results;

public enum ClaimResult {
    SUCCESS("factions.claim.success"),
    ALREADY_CLAIMED("factions.claim.already_claimed"),
    FACTION_NOT_FOUND("factions.claim.not_in_faction"),
    CLAIM_LIMIT_REACHED("factions.claim.limit_reached"),
    NO_ADJACENT_CLAIM("factions.claim.no_adjacent"),
    NOT_RAIDABLE("factions.claim.not_raidable"),
    CANCELLED("factions.claim.cancelled"),
    CHUNK_FACTION_GONE("factions.claim.success"),
    /** The claiming clan is being disbanded; the claim was not written. */
    CLAN_GONE("factions.claim.clan_gone"),
    /** A batch claim (for example {@code /f claim fill}) could not be saved; nothing was claimed. */
    WRITE_FAILED("factions.claim.write_failed");

    private final String messagePath;

    ClaimResult(String messagePath) {
        this.messagePath = messagePath;
    }

    public String getMessagePath() {
        return messagePath;
    }

    public boolean isSuccess() {
        return this == SUCCESS || this == CHUNK_FACTION_GONE;
    }
}