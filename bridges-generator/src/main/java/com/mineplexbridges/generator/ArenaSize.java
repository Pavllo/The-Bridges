package com.mineplexbridges.generator;

/** Initial size targets. Resource budgets scale with the number of players a size is meant for. */
public enum ArenaSize {
    DUEL(40, 30, 16, 20, 0.30, 1),
    SMALL(56, 40, 20, 24, 0.45, 4),
    MEDIUM(74, 54, 24, 30, 0.70, 4),
    CLASSIC(94, 70, 28, 36, 1.00, 10),
    MEGA(124, 92, 34, 42, 1.60, 15);

    private final int islandDiameter;
    private final int centerDiameter;
    private final int gap;
    private final int depth;
    private final double budget;
    private final int playersPerTeam;

    ArenaSize(int islandDiameter, int centerDiameter, int gap, int depth, double budget, int playersPerTeam) {
        this.islandDiameter = islandDiameter;
        this.centerDiameter = centerDiameter;
        this.gap = gap;
        this.depth = depth;
        this.budget = budget;
        this.playersPerTeam = playersPerTeam;
    }

    public int islandDiameter() { return islandDiameter; }

    public int islandRadius() { return islandDiameter / 2; }

    public int centerRadius() { return centerDiameter / 2; }

    public int gap() { return gap; }

    public int depth() { return depth; }

    public double budget() { return budget; }

    public int playersPerTeam() { return playersPerTeam; }
}
