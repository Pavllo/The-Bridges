package com.mineplexbridges.generator;

import com.mineplexbridges.generator.arch.Flora;
import com.mineplexbridges.generator.arch.Style;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Everything that makes one arena concept unique. */
public final class MapSpec {

    public enum Hazard { WATER, VOID }

    /** Radius factor (0..1) by angle in radians, where 0 is the direction of the centre. */
    @FunctionalInterface
    public interface Shape {
        double radius(double angle);
    }

    /** Height above the base plane; x is to the right, z is backward from the centre, both in units of the radius. */
    @FunctionalInterface
    public interface Profile {
        double height(double x, double z, double distance, double noise);
    }

    final String id;
    final String name;
    final String theme;
    final boolean classic;
    Hazard hazard = Hazard.WATER;
    Layout layout = Layout.CROSS;
    Style style;
    Shape shape = a -> 0.92;
    Shape centerShape = a -> 0.95;
    Profile profile = (x, z, d, n) -> 4 + 2 * n;
    Profile centerProfile = (x, z, d, n) -> 5 + 1.5 * n;
    BridgeStyle bridge = BridgeStyle.STONE_ARCH;
    List<Flora.Tree> trees = List.of(Flora.Tree.OAK);
    List<String> plants = List.of("short_grass", "fern");
    double plantDensity = 0.12;
    List<String> caveDecor = List.of("moss_block");
    String crop = "wheat[age=7]";
    List<String> animals = List.of("COW", "COW", "SHEEP", "CHICKEN", "PIG");
    boolean snowCover;
    List<String> strata = List.of();
    Map<String, double[]> slots = Map.of();
    Consumer<IslandContext> island = ctx -> { };
    Consumer<IslandContext> center = ctx -> { };

    public MapSpec(String id, String name, String theme, boolean classic) {
        this.id = id;
        this.name = name;
        this.theme = theme;
        this.classic = classic;
    }

    public MapSpec hazard(Hazard value) { hazard = value; return this; }

    public MapSpec layout(Layout value) { layout = value; return this; }

    public MapSpec style(Style value) { style = value; return this; }

    public MapSpec shape(Shape value) { shape = value; return this; }

    public MapSpec centerShape(Shape value) { centerShape = value; return this; }

    public MapSpec profile(Profile value) { profile = value; return this; }

    public MapSpec centerProfile(Profile value) { centerProfile = value; return this; }

    public MapSpec bridge(BridgeStyle value) { bridge = value; return this; }

    public MapSpec trees(Flora.Tree... value) { trees = List.of(value); return this; }

    public MapSpec plants(double density, String... value) { plantDensity = density; plants = List.of(value); return this; }

    public MapSpec caves(String... value) { caveDecor = List.of(value); return this; }

    public MapSpec crop(String value) { crop = value; return this; }

    public MapSpec animals(String... value) { animals = List.of(value); return this; }

    /** Horizontal rock layers from the surface down to the base plane, for canyons and mesas. */
    public MapSpec strata(String... value) { strata = List.of(value); return this; }

    public MapSpec snow() { snowCover = true; return this; }

    /** Overrides slot positions as {angle in degrees from the centre direction, distance as a share of the radius}. */
    public MapSpec slots(Map<String, double[]> value) { slots = value; return this; }

    public MapSpec island(Consumer<IslandContext> value) { island = value; return this; }

    public MapSpec center(Consumer<IslandContext> value) { center = value; return this; }

    public String id() { return id; }

    public String name() { return name; }

    public String theme() { return theme; }

    public boolean classic() { return classic; }

    public Hazard hazard() { return hazard; }

    public Layout layout() { return layout; }

    public BridgeStyle bridge() { return bridge; }

    public Style style() { return style; }
}
