package com.mineplexbridges.generator;

/** Shape and materials of a map's bridges. */
public record BridgeStyle(Form form, String deck, String slab, String edge, String rail, String support, String lamp) {

    public enum Form { FLAT, ARCH, SAG, HUMPS }

    public static final BridgeStyle STONE_ARCH = new BridgeStyle(Form.ARCH, "stone_bricks", "stone_brick_slab", "polished_andesite",
            "stone_brick_wall", "stone_bricks", "lantern");
}
