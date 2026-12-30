package com.mineplexbridges.config;

/** One entry of cosmetics.yml. */
public record CosmeticDefinition(String id, Category category, long price, String icon, String particle, String sound, String permission) {

    public enum Category { KILL_EFFECT, VICTORY_EFFECT, BRIDGE_PARTICLE, LOBBY_TRAIL, TITLE, CHAT_TAG, TEAM_SELECT }
}
