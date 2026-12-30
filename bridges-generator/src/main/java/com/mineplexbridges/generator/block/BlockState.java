package com.mineplexbridges.generator.block;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** An immutable, fully specified block state such as {@code oak_stairs[facing=north,half=bottom,...]}. */
public final class BlockState {

    private static final String[] DIRECTIONS = {"north", "east", "south", "west"};

    private final String name;
    private final Map<String, String> properties;
    private final String text;

    private BlockState(String name, Map<String, String> properties) {
        this.name = name;
        this.properties = properties;
        if (properties.isEmpty()) {
            this.text = name;
        } else {
            StringBuilder builder = new StringBuilder(name).append('[');
            for (Map.Entry<String, String> entry : properties.entrySet()) {
                if (builder.charAt(builder.length() - 1) != '[') {
                    builder.append(',');
                }
                builder.append(entry.getKey()).append('=').append(entry.getValue());
            }
            this.text = builder.append(']').toString();
        }
    }

    public static BlockState parse(String raw, BlockRegistry registry) {
        String value = raw.startsWith("minecraft:") ? raw.substring(10) : raw;
        int bracket = value.indexOf('[');
        String name = bracket < 0 ? value : value.substring(0, bracket);
        BlockRegistry.Block block = registry.block(name);
        Map<String, String> given = new LinkedHashMap<>();
        if (bracket >= 0) {
            for (String pair : value.substring(bracket + 1, value.length() - 1).split(",")) {
                int eq = pair.indexOf('=');
                given.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
        Map<String, String> full = new TreeMap<>();
        for (BlockRegistry.Property property : block.properties()) {
            String chosen = given.remove(property.name());
            if (chosen == null) {
                chosen = property.defaultValue();
            } else if (!property.values().contains(chosen)) {
                throw new IllegalArgumentException("Invalid value " + chosen + " for " + property.name() + " in " + raw);
            }
            full.put(property.name(), chosen);
        }
        if (!given.isEmpty()) {
            throw new IllegalArgumentException("Unknown properties " + given.keySet() + " in " + raw);
        }
        return new BlockState(name, full);
    }

    public String name() {
        return name;
    }

    public Map<String, String> properties() {
        return properties;
    }

    public String get(String property) {
        return properties.get(property);
    }

    public BlockState with(String property, String value) {
        if (!properties.containsKey(property) || properties.get(property).equals(value)) {
            return this;
        }
        Map<String, String> copy = new TreeMap<>(properties);
        copy.put(property, value);
        return new BlockState(name, copy);
    }

    public BlockState rename(String newName, BlockRegistry registry) {
        BlockState target = parse(newName, registry);
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            target = target.with(entry.getKey(), entry.getValue());
        }
        return target;
    }

    /** Rotates clockwise seen from above; a position (x, z) maps to (-z, x) for one turn. */
    public BlockState rotate(int quarterTurns) {
        int turns = Math.floorMod(quarterTurns, 4);
        if (turns == 0 || properties.isEmpty()) {
            return this;
        }
        Map<String, String> result = new TreeMap<>(properties);
        String facing = properties.get("facing");
        if (facing != null && index(facing) >= 0) {
            result.put("facing", DIRECTIONS[(index(facing) + turns) % 4]);
        }
        String axis = properties.get("axis");
        if (axis != null && turns % 2 == 1 && !axis.equals("y")) {
            result.put("axis", axis.equals("x") ? "z" : "x");
        }
        String rotation = properties.get("rotation");
        if (rotation != null) {
            result.put("rotation", Integer.toString((Integer.parseInt(rotation) + 4 * turns) % 16));
        }
        if (properties.containsKey("north") && properties.containsKey("west")) {
            for (int i = 0; i < 4; i++) {
                result.put(DIRECTIONS[(i + turns) % 4], properties.get(DIRECTIONS[i]));
            }
        }
        String shape = properties.get("shape");
        if (shape != null && turns % 2 == 1 && shape.equals("north_south")) {
            result.put("shape", "east_west");
        } else if (shape != null && turns % 2 == 1 && shape.equals("east_west")) {
            result.put("shape", "north_south");
        }
        return new BlockState(name, result);
    }

    private static int index(String direction) {
        for (int i = 0; i < 4; i++) {
            if (DIRECTIONS[i].equals(direction)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BlockState state && state.text.equals(text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    @Override
    public String toString() {
        return text;
    }
}
