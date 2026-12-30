package com.mineplexbridges.economy;

/** Configured reward amounts. */
public record RewardRules(int win, int kill, int assist, int completion, int firstWin, int maxPaidKills, int minimumSeconds,
                          int winXp, int killXp, int completionXp) {

    public static final RewardRules DEFAULT = new RewardRules(150, 15, 5, 25, 100, 20, 60, 100, 10, 25);

    public record Result(long coins, long xp) { }

    /**
     * Kills above the cap and matches shorter than the minimum pay nothing, which removes the incentive to farm.
     */
    public Result calculate(boolean won, int kills, int assists, boolean firstWinToday, long secondsPlayed) {
        if (secondsPlayed < minimumSeconds) {
            return new Result(0, 0);
        }
        int paidKills = Math.min(Math.max(0, kills), maxPaidKills);
        int paidAssists = Math.min(Math.max(0, assists), maxPaidKills);
        long coins = completion + (long) paidKills * kill + (long) paidAssists * assist;
        long xp = completionXp + (long) paidKills * killXp;
        if (won) {
            coins += win + (firstWinToday ? firstWin : 0);
            xp += winXp;
        }
        return new Result(coins, xp);
    }
}
