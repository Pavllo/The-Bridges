package com.mineplexbridges.config;

import com.mineplexbridges.statistics.Stat;

/** A quest or an achievement. The period is DAILY or WEEKLY for quests and empty for achievements. */
public record ProgressDefinition(String id, String period, Stat stat, long target, long reward, String icon) { }
