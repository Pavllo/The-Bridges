package com.mineplexbridges.combat;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.statistics.Stat;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.util.Vector;

/** Decides who may hurt whom and remembers every hit for kill credit. */
public final class CombatManager {

    private final ArenaManager arenas;
    /** Set while an ability deals damage, so listeners credit it correctly. */
    private CombatTracker.Cause forcedCause;

    public CombatManager(ArenaManager arenas) {
        this.arenas = arenas;
    }

    /** The player behind an attack: the attacker, a shooter, whoever lit the TNT, or the owner of a pet. */
    public static Player source(Entity damager) {
        return switch (damager) {
            case Player player -> player;
            case Projectile projectile when projectile.getShooter() instanceof Player player -> player;
            case TNTPrimed tnt when tnt.getSource() instanceof Player player -> player;
            case AreaEffectCloud cloud when cloud.getSource() instanceof Player player -> player;
            case Tameable pet when pet.getOwner() instanceof Player player -> player;
            case null, default -> null;
        };
    }

    public static CombatTracker.Cause cause(Entity damager) {
        return switch (damager) {
            case Projectile ignored -> CombatTracker.Cause.PROJECTILE;
            case TNTPrimed ignored -> CombatTracker.Cause.EXPLOSION;
            case null, default -> CombatTracker.Cause.MELEE;
        };
    }

    /** Same arena, both alive, combat phase, PvP on, and not a protected or friendly target. */
    public boolean canHurt(Player attacker, Player victim) {
        ArenaInstance arena = arenas.of(attacker);
        if (arena == null || arena != arenas.of(victim) || !arena.state().isCombat() || !arena.rules().pvp || attacker.equals(victim)) {
            return false;
        }
        Participant a = arena.participant(attacker.getUniqueId());
        Participant v = arena.participant(victim.getUniqueId());
        return a != null && v != null && a.isAlive() && v.isAlive() && !v.isProtected() && (a.team != v.team || arena.rules().friendlyFire);
    }

    public void hit(Player attacker, Player victim, CombatTracker.Cause cause, double damage) {
        ArenaInstance arena = arenas.of(victim);
        Participant a = arena.participant(attacker.getUniqueId());
        Participant v = arena.participant(victim.getUniqueId());
        if (a == null || v == null || a.team == v.team) {
            return;
        }
        double real = Math.min(damage, victim.getHealth() + victim.getAbsorptionAmount());
        arena.combat().record(v.id, a.id, forcedCause != null ? forcedCause : cause, real);
        a.add(Stat.DAMAGE_DEALT, Math.round(real));
        v.add(Stat.DAMAGE_RECEIVED, Math.round(real));
        a.protectedUntil = 0;
    }

    /** Damage and push from an ability. Returns false when the target may not be hurt. */
    public boolean ability(Player attacker, Player victim, double damage, Vector push) {
        if (!canHurt(attacker, victim)) {
            return false;
        }
        forcedCause = CombatTracker.Cause.ABILITY;
        try {
            if (damage > 0) {
                victim.damage(damage, attacker);
            } else {
                hit(attacker, victim, CombatTracker.Cause.KNOCKBACK, 0);
            }
            if (push != null && !victim.isDead()) {
                victim.setVelocity(push);
            }
        } finally {
            forcedCause = null;
        }
        return true;
    }

    public boolean isAbilityDamage() {
        return forcedCause != null;
    }
}
