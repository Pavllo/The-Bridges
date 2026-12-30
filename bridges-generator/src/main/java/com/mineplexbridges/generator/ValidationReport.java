package com.mineplexbridges.generator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Human-readable result of a validation run. */
public record ValidationReport(MapMetadata metadata, long blocks, long millis) {

    public static ValidationReport of(ArenaMap map) {
        return new ValidationReport(map.metadata(), map.blocks().countBlocks(), map.generationMillis());
    }

    public String toMarkdown() {
        MapMetadata m = metadata;
        StringBuilder out = new StringBuilder();
        out.append("# ").append(m.displayName).append("\n\n");
        out.append("- Map ID: `").append(m.id).append("`\n- Seed: ").append(m.seed).append("\n- Status: ").append(m.validated ? "VALID" : "INVALID")
                .append("\n- Layout: ").append(m.layout).append(", size ").append(m.size).append(", hazard ").append(m.hazard)
                .append("\n- Total blocks: ").append(blocks).append("\n- Generation time: ").append(millis).append(" ms\n");
        if (!m.resources.isEmpty()) {
            List<String> keys = new ArrayList<>(m.resources.get(0).keySet());
            out.append("\n## Resources per team\n\n| Team | Island area |");
            keys.forEach(k -> out.append(' ').append(k).append(" |"));
            out.append("\n|---|---:|").append("---:|".repeat(keys.size())).append('\n');
            for (Map.Entry<Integer, Map<String, Integer>> team : m.resources.entrySet()) {
                out.append("| ").append(team.getKey()).append(" | ").append(m.islandArea.get(team.getKey())).append(" |");
                keys.forEach(k -> out.append(' ').append(team.getValue().get(k)).append(" |"));
                out.append('\n');
            }
            out.append("\n## Bridges\n\n| Bridge | Length | Width | Blocks |\n|---|---:|---:|---:|\n");
            m.bridges.forEach(b -> out.append("| ").append(b.id()).append(" | ").append(Math.round(b.length())).append(" | ").append(b.width()).append(" | ").append(b.blocks()).append(" |\n"));
        }
        if (!m.points.isEmpty()) {
            out.append("\n## Interaction points\n\nAll ").append(m.points.size()).append(" points were checked for walkable access from spawn.\n");
        }
        section(out, "Errors", m.errors);
        section(out, "Warnings", m.warnings);
        return out.toString();
    }

    private static void section(StringBuilder out, String title, List<String> lines) {
        out.append("\n## ").append(title).append("\n\n");
        if (lines.isEmpty()) {
            out.append("None.\n");
        }
        lines.forEach(line -> out.append("- ").append(line).append('\n'));
    }
}
