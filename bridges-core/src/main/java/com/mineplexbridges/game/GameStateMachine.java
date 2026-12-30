package com.mineplexbridges.game;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/** Holds the current state of one arena and refuses transitions that are not part of the match flow. */
public final class GameStateMachine {

    private static final Map<GameState, Set<GameState>> ALLOWED = new EnumMap<>(GameState.class);

    static {
        ALLOWED.put(GameState.WAITING, EnumSet.of(GameState.STARTING, GameState.RESETTING));
        ALLOWED.put(GameState.STARTING, EnumSet.of(GameState.WAITING, GameState.PRE_GAME, GameState.RESETTING));
        ALLOWED.put(GameState.PRE_GAME, EnumSet.of(GameState.BRIDGES_ACTIVATING, GameState.ENDING, GameState.RESETTING));
        ALLOWED.put(GameState.BRIDGES_ACTIVATING, EnumSet.of(GameState.BRIDGES_ACTIVE, GameState.ENDING, GameState.RESETTING));
        ALLOWED.put(GameState.BRIDGES_ACTIVE, EnumSet.of(GameState.DEATHMATCH, GameState.ENDING, GameState.RESETTING));
        ALLOWED.put(GameState.DEATHMATCH, EnumSet.of(GameState.ENDING, GameState.RESETTING));
        ALLOWED.put(GameState.ENDING, EnumSet.of(GameState.RESETTING));
        ALLOWED.put(GameState.RESETTING, EnumSet.of(GameState.WAITING));
    }

    private final String owner;
    private final Logger logger;
    private final List<BiConsumer<GameState, GameState>> listeners = new ArrayList<>();
    private GameState state = GameState.WAITING;

    public GameStateMachine(String owner, Logger logger) {
        this.owner = owner;
        this.logger = logger;
    }

    public GameState state() {
        return state;
    }

    /** Listeners receive the previous and the new state. */
    public void onChange(BiConsumer<GameState, GameState> listener) {
        listeners.add(listener);
    }

    public static boolean canTransition(GameState from, GameState to) {
        return ALLOWED.get(from).contains(to);
    }

    public boolean transition(GameState next) {
        if (!canTransition(state, next)) {
            logger.warning("Arena " + owner + ": rejected state change " + state + " -> " + next);
            return false;
        }
        GameState previous = state;
        state = next;
        for (BiConsumer<GameState, GameState> listener : List.copyOf(listeners)) {
            listener.accept(previous, next);
        }
        return true;
    }
}
