package com.mineplexbridges.abilities;

/** What an ability type does. Returning false means nothing happened, so neither cooldown nor cost applies. */
@FunctionalInterface
public interface Ability {
    boolean use(AbilityContext context);
}
