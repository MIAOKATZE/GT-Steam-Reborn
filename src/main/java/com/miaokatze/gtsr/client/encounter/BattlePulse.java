// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** One envelope for the local viewpoint. Overlapping attack primitives never add their impulses. */
final class BattlePulse {

    private static final int HIT = 8, ARRIVAL = 34, TRANSITION = 19;
    private int hit = HIT, arrival = ARRIVAL, shift = TRANSITION;
    private int phase, state;
    private float energy, side, queued, queuedSide;
    private boolean ground, queuedGround, pulling, queuedPull;
    private int gesture, nextGesture;
    private float health, trail;
    private int delay;

    void begin(SceneBossSignal s) {
        hit = HIT;
        shift = TRANSITION;
        arrival = 0;
        energy = queued = 0;
        ground = queuedGround = pulling = queuedPull = false;
        gesture = nextGesture = 0;
        health = trail = s.health;
        delay = 0;
        phase = BossVitality.phase(health, s.maxHealth);
        state = s.state;
    }

    void queue(double strength, double direction) {
        if (queuedGround) return;
        if (strength > queued) {
            queued = (float) Math.min(1, strength);
            queuedSide = direction < 0 ? -1 : 1;
        }
    }

    // A hit and the stomp that caused it share one impulse, even when the hurt packet arrives first.
    void throne(double proximity, double bearing, int beat) {
        if (beat < 0 || beat >= 4 || proximity <= 0) return;
        double force = BossRigMotion.throneForce(beat);
        ground((float) (proximity * force * force), bearing, (beat & 1) == 0);
    }

    void crush(double proximity, boolean second) {
        if (proximity > 0) ground((float) (proximity * (second ? 1 : .88)), 0, false);
    }

    private void ground(float impulse, double bearing, boolean pull) {
        if (queuedGround && queued >= impulse) return;
        nextGesture = 0;
        queuedGround = true;
        queuedPull = pull;
        queued = impulse;
        queuedSide = (float) Math.max(-1, Math.min(1, bearing * .32));
    }

    /** Several simultaneous marks comprise one physical contact. Preserve the strongest and its direction. */
    void royal(int skill, int beat, double proximity, double axis) {
        if (proximity <= 0) return;
        double strength = switch (skill) {
            case EntitySilentKing.SKILL_PULSE -> .57;
            case EntitySilentKing.SKILL_CROWN -> 1;
            case EntitySilentKing.SKILL_SHOCK -> beat == 0 ? .86 : .73;
            case EntitySilentKing.SKILL_SWEEP -> .68;
            case EntitySilentKing.SKILL_SEAL -> beat == 0 ? .63 : .93;
            case EntitySilentKing.SKILL_ORBIT -> .61;
            case EntitySilentKing.SKILL_EDICT -> .47;
            case EntitySilentKing.SKILL_VERDICT -> beat == 4 ? 1 : .42 + beat * .105;
            default -> 0;
        };
        float impulse = (float) (proximity * strength);
        if (impulse <= 0 || queuedGround && queued >= impulse) return;
        ground(
            impulse,
            axis * 3.125,
            skill == EntitySilentKing.SKILL_SWEEP || skill == EntitySilentKing.SKILL_SHOCK && beat != 0);
        nextGesture = skill;
    }

    void tick(SceneBossSignal s) {
        if (arrival < ARRIVAL) arrival++;
        if (shift < TRANSITION) shift++;
        if (hit < HIT) hit++;
        int next = BossVitality.phase(s.health, s.maxHealth);
        if (s.state == 2 && state == 1 || s.state == 2 && next > phase) shift = 0;
        if (state != 2 || s.state != 2 || s.health >= trail) {
            trail = s.health;
            delay = 0;
        } else {
            // Hold for the first hit in a burst only. Continuous fire must not freeze the trail.
            if (health == trail && s.health < health) delay = 4;
            if (delay > 0) delay--;
            else trail = Math.max(s.health, trail - Math.max(24F, (trail - s.health) * .23F));
        }
        state = s.state;
        phase = next;
        health = s.health;
        // Damage and the corresponding ground event can reach the client on adjacent ticks.
        // Keep one full contact and return instead of restarting the motion with the generic hurt sway.
        boolean replace = queuedGround || hit >= HIT
            || !ground && (hit >= 3 && queued > energy * .8F || queued > energy * 1.5F);
        if (queued > 0 && replace) {
            hit = 0;
            energy = queued;
            side = queuedSide;
            ground = queuedGround;
            pulling = queuedGround && queuedPull;
            gesture = ground ? nextGesture : 0;
        }
        queued = 0;
        queuedGround = false;
    }

    float trail() {
        return trail;
    }

    boolean moving() {
        return hit < HIT || arrival < ARRIVAL || shift < TRANSITION;
    }

    private static float envelope(int age, int length, float partial) {
        if (age >= length) return 0;
        float t = Math.max(0, Math.min(1, (age + partial) / length));
        float tail = (1 - t);
        return 6.75F * t * tail * tail;
    }

    float impact(float partial) {
        if (ground) {
            double t = hit + partial;
            return hit >= HIT ? 0
                : (float) (energy * BossRigMotion.smooth(t / .8) * (1 - BossRigMotion.smooth((t - .8) / 5.7)));
        }
        return energy * envelope(hit, HIT, partial);
    }

    float broad(float partial) {
        return Math.max(envelope(arrival, ARRIVAL, partial), .75F * envelope(shift, TRANSITION, partial));
    }

    float roll(float partial) {
        if (gesture == EntitySilentKing.SKILL_SEAL) return side * 1.32F * stroke(partial);
        if (gesture == EntitySilentKing.SKILL_EDICT) return side * .71F * stroke(partial);
        if (gesture == EntitySilentKing.SKILL_ORBIT) return side * .95F * impact(partial);
        if (gesture == EntitySilentKing.SKILL_SWEEP) return side * .68F * impact(partial);
        if (gesture != 0) return 0;
        if (ground) return pulling ? 0 : side * .46F * stroke(partial);
        return (float) (.66 * side * impact(partial) * Math.sin((hit + partial) * 1.18));
    }

    // A sharp compression, one smaller return and a quiet settle. The crosshair stays on axis.
    private float stroke(float partial) {
        if (hit >= HIT) return 0;
        double t = hit + partial;
        return (float) (energy * (BossRigMotion.smooth(t / .85) - 1.26 * BossRigMotion.smooth((t - .85) / 2)
            + .26 * BossRigMotion.smooth((t - 2.85) / 3.65)));
    }

    float lift(float partial) {
        if (gesture != 0) {
            float travel = switch (gesture) {
                case EntitySilentKing.SKILL_CROWN -> .165F;
                case EntitySilentKing.SKILL_VERDICT -> .14F;
                case EntitySilentKing.SKILL_SHOCK -> pulling ? .036F : -.072F;
                case EntitySilentKing.SKILL_SWEEP -> -.044F;
                case EntitySilentKing.SKILL_SEAL -> .056F;
                case EntitySilentKing.SKILL_EDICT, EntitySilentKing.SKILL_ORBIT -> 0F;
                default -> .019F;
            };
            return travel * stroke(partial);
        }
        if (ground) return (pulling ? -.045F : .107F) * stroke(partial);
        return (float) (.025 * impact(partial) * Math.sin((hit + partial) * 1.65));
    }

    float widen(float partial) {
        float shift = switch (gesture) {
            case EntitySilentKing.SKILL_CROWN -> 3.45F;
            case EntitySilentKing.SKILL_PULSE -> -.7F;
            case EntitySilentKing.SKILL_SHOCK -> pulling ? -2.1F : 2.8F;
            case EntitySilentKing.SKILL_SWEEP -> -2.25F;
            case EntitySilentKing.SKILL_SEAL -> 1.52F;
            case EntitySilentKing.SKILL_EDICT -> -.92F;
            case EntitySilentKing.SKILL_ORBIT -> .65F;
            case EntitySilentKing.SKILL_VERDICT -> 2.45F;
            default -> ground ? pulling ? -.9F : 1.68F : .98F;
        };
        return 2.8F * broad(partial) + shift * impact(partial);
    }

    static float strength(int percent, float aim) {
        return Math.max(0, Math.min(100, percent)) * .01F * (1 - .88F * Math.max(0, Math.min(1, aim)));
    }

    // Keep the restrained edge cue at full draw, but lock projection and translation to the player's sight.
    static float lens(int percent, float aim, float incoming, float base) {
        if (incoming < 35 || incoming >= 150 || aim >= 1) return 0;
        float optics = base > 0 && incoming < base ? Math.max(0, 4 * incoming / base - 3) : 1;
        return strength(percent, aim) * (1 - Math.max(0, aim)) * optics;
    }

    static float inversion(double age, boolean second) {
        return (float) (RoyalGravity.inversion(age) * (second ? -180 : 180));
    }

    /** Distance to the impact footprint. Camera roll is driven only by the capture signal. */
    static double proximity(CombatGeometry g, double x, double y, double z) {
        double height = Math.abs(y - g.y);
        if (height >= 6) return 0;
        double dx = x - g.x, dz = z - g.z, distance;
        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN) {
            double ax = g.tx - g.x, az = g.tz - g.z;
            double t = Math.max(0, Math.min(1, (dx * ax + dz * az) / Math.max(.0001, ax * ax + az * az)));
            distance = Math.hypot(dx - t * ax, dz - t * az) - g.radius;
        } else {
            if (g.shape == CombatGeometry.CONE && !g.contains(x, g.y, z)) return 0;
            double r = Math.hypot(dx, dz);
            distance = Math.max(r - g.radius, g.inner - r);
        }
        double k = Math.max(0, 1 - Math.max(0, distance) / 9);
        return k * k * (1 - height / 6);
    }
}
