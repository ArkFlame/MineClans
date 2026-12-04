package com.arkflame.mineclans.services;

/**
 * One pending "type the amount in chat" prompt for one player.
 *
 * <p>Pure state, no Bukkit. Rules: a prompt lasts {@link #WINDOW_MILLIS} after it is armed; arming a new prompt
 * replaces the old one and gets a new token; {@link #consume} hands the type out once and clears the prompt, so
 * the next chat line is public again; {@link #expireIfCurrent} lets a delayed "time expired" notice fire only for
 * the prompt it was scheduled for. Chat threads and region threads both touch it, so every method is synchronized.
 *
 * @param <T> the prompt type, for the bank this is the deposit or withdraw kind
 */
public final class BankPromptState<T> {
    /** How long a typed amount is accepted after the prompt was armed. */
    public static final long WINDOW_MILLIS = 30_000L;

    private T type;
    private long armedAt;
    private long token;
    private boolean armed;

    /** Arms a prompt, replacing any earlier one. @return the token that identifies this prompt */
    public synchronized long arm(T newType, long now) {
        this.type = newType;
        this.armedAt = now;
        this.armed = true;
        this.token++;
        return token;
    }

    /** @return the armed type while the window is open, else null. Does not clear the prompt. */
    public synchronized T peek(long now) {
        return isPendingLocked(now) ? type : null;
    }

    /** @return true while an armed prompt is still inside its window */
    public synchronized boolean isPending(long now) {
        return isPendingLocked(now);
    }

    /** Takes the type for one typed amount: returns it and clears the prompt, or null when none is pending. */
    public synchronized T consume(long now) {
        if (!isPendingLocked(now)) {
            clearLocked();
            return null;
        }
        T taken = type;
        clearLocked();
        return taken;
    }

    /** Clears the prompt without using it (cancel word, quit, disband). */
    public synchronized void cancel() {
        clearLocked();
    }

    /**
     * Clears the prompt only when it is still the one identified by {@code expectedToken}.
     *
     * @return true when the prompt was cleared here, so the caller should send the "time expired" notice
     */
    public synchronized boolean expireIfCurrent(long expectedToken) {
        if (!armed || token != expectedToken) {
            return false;
        }
        clearLocked();
        return true;
    }

    private boolean isPendingLocked(long now) {
        return armed && now - armedAt <= WINDOW_MILLIS;
    }

    private void clearLocked() {
        armed = false;
        type = null;
    }
}
