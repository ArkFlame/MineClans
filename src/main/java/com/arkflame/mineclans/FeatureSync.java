package com.arkflame.mineclans;

/**
 * Pure diff rules for feature toggles: given whether a feature is wanted and whether its listener
 * is currently registered, say what the plugin must do. {@link MineClans} applies the action.
 */
final class FeatureSync {
    enum Action {
        REGISTER, UNREGISTER, /** Unregister and register again (the chat listener's flags changed). */ REBUILD, NONE
    }

    private FeatureSync() {
    }

    /** Register when wanted and missing, unregister when registered but no longer wanted. */
    static Action decide(boolean wanted, boolean registered) {
        if (wanted && !registered) {
            return Action.REGISTER;
        }
        if (!wanted && registered) {
            return Action.UNREGISTER;
        }
        return Action.NONE;
    }

    /**
     * The chat listener serves chat and bank. It is built only when one of them is on, and is
     * rebuilt when the flags it was built with differ from the current ones.
     *
     * @param hasListener a chat listener currently exists
     * @param listenerChat the existing listener was built with chat on
     * @param listenerBank the existing listener was built with bank on
     */
    static Action chat(boolean hasListener, boolean listenerChat, boolean listenerBank, boolean chat, boolean bank) {
        boolean wanted = chat || bank;
        if (!hasListener) {
            return wanted ? Action.REGISTER : Action.NONE;
        }
        if (listenerChat != chat || listenerBank != bank) {
            return wanted ? Action.REBUILD : Action.UNREGISTER;
        }
        return Action.NONE;
    }
}
