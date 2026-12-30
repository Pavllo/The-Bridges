package com.mineplexbridges.generator;

/** Where team islands sit around the centre and which bridges connect them. */
public enum Layout {
    /** Islands north, east, south and west with one straight bridge each. */
    CROSS,
    /** Islands on the corners with diagonal bridges. */
    DIAGONAL,
    /** Bridges leave each island on its flank and reach the centre off-axis. */
    PINWHEEL,
    /** Main bridges plus a ring route through neutral islets between neighbours. */
    RING,
    /** Two parallel bridges per team. */
    TWIN,
    /** A neutral stepping island in the middle of every bridge. */
    STEPPING
}
