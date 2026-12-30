package com.mineplexbridges.generator.maps;

import com.mineplexbridges.generator.IslandContext;
import com.mineplexbridges.generator.arch.StructureGenerator;
import com.mineplexbridges.generator.block.Canvas;

import java.util.Map;

/** Small helpers shared by the map definitions. */
final class MapKit {

    private MapKit() {
    }

    static Map<String, double[]> slots(Object... values) {
        Map<String, double[]> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 3) {
            map.put((String) values[i], new double[] {((Number) values[i + 1]).doubleValue(), ((Number) values[i + 2]).doubleValue()});
        }
        return map;
    }

    /** Four chests around the middle of the central island, one per side, facing outward. */
    static void ring(IslandContext ctx, int distance, int height, String tier) {
        int y = ctx.slot("CORE").y() + height;
        ctx.fourfold(c -> ctx.chest(c, 0, y, -distance, tier));
    }

    static void corners(IslandContext ctx, int distance, int height, String tier) {
        int y = ctx.slot("CORE").y() + height;
        ctx.fourfold(c -> ctx.chest(c, distance, y, -distance, tier));
    }

    /** Four chests on the terrain between the gates and the core. */
    static void field(IslandContext ctx, int x, int z, String tier) {
        ctx.fourfold(c -> {
            int y = ctx.ground(x, z);
            c.foundation(x, y, z, 3, ctx.style().trim());
            ctx.chest(c, x, y + 1, z, tier);
        });
    }

    static Canvas core(IslandContext ctx) {
        return ctx.canvas().at(0, ctx.slot("CORE").y(), 0);
    }

    static void lampsAlongPaths(IslandContext ctx, int count) {
        ctx.scatter(count, 1, 0.8, c -> ctx.arch().lamp(c, 3));
    }

    /** Keep on large maps, a single tower where a keep would not fit. */
    static void stronghold(IslandContext ctx, Canvas c, StructureGenerator.Roof roof) {
        if (ctx.large()) {
            ctx.arch().keep(c, ctx.scale(8, 6), 12, roof);
        } else {
            ctx.arch().squareTower(c, 3, 12, roof);
        }
    }
}
