package com.mineplexbridges.generator.block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Maps block states to dense ids. Id 0 is always air. */
public final class StatePalette {

    private final BlockRegistry registry;
    private final List<BlockState> states = new ArrayList<>();
    private final Map<String, Integer> byRawText = new HashMap<>();
    private final Map<BlockState, Integer> byState = new HashMap<>();
    private final Map<Long, Integer> rotated = new HashMap<>();

    public StatePalette(BlockRegistry registry) {
        this.registry = registry;
        id("air");
    }

    public BlockRegistry registry() {
        return registry;
    }

    public int id(String raw) {
        Integer known = byRawText.get(raw);
        if (known != null) {
            return known;
        }
        int id = id(BlockState.parse(raw, registry));
        byRawText.put(raw, id);
        return id;
    }

    public int id(BlockState state) {
        Integer known = byState.get(state);
        if (known != null) {
            return known;
        }
        int id = states.size();
        if (id > Short.MAX_VALUE) {
            throw new IllegalStateException("Too many block states in one structure");
        }
        states.add(state);
        byState.put(state, id);
        return id;
    }

    public BlockState state(int id) {
        return states.get(id);
    }

    public int rotate(int id, int quarterTurns) {
        int turns = Math.floorMod(quarterTurns, 4);
        if (turns == 0) {
            return id;
        }
        return rotated.computeIfAbsent((long) id << 2 | turns, key -> id(states.get(id).rotate(turns)));
    }

    public int size() {
        return states.size();
    }
}
