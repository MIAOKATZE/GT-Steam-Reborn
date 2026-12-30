// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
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
    private boolean ground, queuedGround;
    private Accent gesture = Accent.HIT, nextGesture = Accent.HIT;

    /** Lens angle, vertical travel and bank at unit force. All movement resolves about the reticle. */
    private enum Accent {

        HIT(.98F, 0, 0),
        DROP(1.68F, .107F, .46F),
        LIFT(-.9F, -.045F, 0),
        DRIFT(-.7F, .019F, 0),
        METEOR(3.45F, .165F, 0),
        OUT(2.8F, -.072F, 0),
        IN(-2.1F, .036F, 0),
        CUT(1.52F, .056F, 1.32F),
        ORBIT(.65F, 0, .95F),
        WALL(-.92F, 0, .71F),
        FINAL(2.45F, .14F, 0),
        HAMMER(2.85F, .157F, .64F),
        RAM(2.21F, .053F, 1.38F),
        SHEAR(.85F, .026F, 1.04F),
        VISE(-1.67F, .041F, .62F),
        POD(1.85F, .081F, .44F),
        WING(.91F, .021F, 1.55F),
        SILK(-1.32F, 0, .61F),
        CHOIR(-1.08F, 0, 0),
        BLINK(-1.95F, 0, 0),
        FRACTURE(1.14F, 0, .95F),
        ERASE(2.13F, .069F, 0),
        PLANE(-.71F, 0, 1.26F),
        SEAL(2.32F, .086F, 0);

        final float lens, lift, bank;

        Accent(float lens, float lift, float bank) {
            this.lens = lens;
            this.lift = lift;
            this.bank = bank;
        }
    }

    private float health, trail;
    private int delay;

    void begin(SceneBossSignal s) {
        hit = HIT;
        shift = TRANSITION;
        arrival = 0;
        energy = queued = 0;
        ground = queuedGround = false;
        gesture = nextGesture = Accent.HIT;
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
        if (beat < 0 || beat >= 2 || proximity <= 0) return;
        double force = BossRigMotion.throneForce(beat);
        ground((float) (proximity * force * force), bearing, (beat & 1) == 0 ? Accent.LIFT : Accent.DROP);
    }

    void crush(double proximity) {
        if (proximity > 0) ground((float) (proximity * .88), 0, Accent.DROP);
    }

    private void ground(float impulse, double bearing, Accent accent) {
        if (queuedGround && queued >= impulse) return;
        nextGesture = accent;
        queuedGround = true;
        queued = impulse;
        queuedSide = (float) Math.max(-1, Math.min(1, bearing * .32));
    }

    /** Several simultaneous marks comprise one physical contact. Preserve the strongest and its direction. */
    void royal(int skill, int beat, double proximity, double axis) {
        if (proximity <= 0) return;
        double strength = switch (skill) {
            case EntitySilentKing.SKILL_PULSE -> .32;
            case EntitySilentKing.SKILL_WELL -> .24;
            case EntitySilentKing.SKILL_CROWN -> 1;
            case EntitySilentKing.SKILL_SHOCK -> .54;
            case EntitySilentKing.SKILL_SWEEP -> .68;
            case EntitySilentKing.SKILL_SEAL -> .67;
            case EntitySilentKing.SKILL_ORBIT -> .61;
            case EntitySilentKing.SKILL_EDICT -> .34;
            case EntitySilentKing.SKILL_VERDICT -> beat == 4 ? 1 : .42 + beat * .105;
            default -> 0;
        };
        float impulse = (float) (proximity * strength);
        if (impulse <= 0 || queuedGround && queued >= impulse) return;
        Accent accent = switch (skill) {
            case EntitySilentKing.SKILL_PULSE -> Accent.DRIFT;
            case EntitySilentKing.SKILL_WELL -> Accent.LIFT;
            case EntitySilentKing.SKILL_CROWN -> Accent.METEOR;
            case EntitySilentKing.SKILL_SHOCK -> Accent.OUT;
            case EntitySilentKing.SKILL_SWEEP -> Accent.DROP;
            case EntitySilentKing.SKILL_SEAL -> Accent.CUT;
            case EntitySilentKing.SKILL_ORBIT -> Accent.ORBIT;
            case EntitySilentKing.SKILL_EDICT -> Accent.WALL;
            case EntitySilentKing.SKILL_VERDICT -> beat == 3 ? Accent.LIFT : Accent.FINAL;
            default -> Accent.FINAL;
        };
        ground(impulse, axis * 3.125, accent);
    }

    void foundry(int skill, int beat, double proximity, double bearing) {
        if (proximity <= 0 || FoundryClock.contact(skill, beat) < 0) return;
        Accent accent = switch (skill) {
            case 1, 10, 11 -> beat == 0 ? Accent.HAMMER : Accent.DROP;
            case FoundryClock.TOW -> beat == 0 ? Accent.HAMMER : Accent.SHEAR;
            case FoundryClock.SLAG -> Accent.LIFT;
            case FoundryClock.VENT -> Accent.OUT;
            case 2 -> Accent.RAM;
            case 4 -> Accent.VISE;
            case 5, 8 -> Accent.SHEAR;
            default -> null;
        };
        if (accent == null) return;
        double weight = switch (skill) {
            case 1, 10 -> beat == 0 ? 1 : .54;
            case 11 -> beat == 0 ? .89 : .64;
            case 4, FoundryClock.TOW -> .75;
            case FoundryClock.VENT -> .5 + beat * .09;
            case FoundryClock.SLAG -> .46;
            case 5 -> .52;
            case 8 -> .85;
            default -> .89;
        };
        ground((float) Math.min(1, proximity * weight), bearing, accent);
    }

    /** New foundry tools send one oriented origin. Only the current edge can reach the local viewpoint. */
    static double tooling(int slot, int tick, CombatGeometry g, double x, double feet, double z) {
        double dx = g.tx - g.x, dz = g.tz - g.z, length = Math.hypot(dx, dz);
        if (Math.abs(feet - g.y) > 5 || length < .001) return 0;
        double across = ((x - g.x) * dz - (z - g.z) * dx) / length;
        double along = ((x - g.x) * dx + (z - g.z) * dz) / length;
        return FoundryClock.covers(slot, tick, across, along) ? 1 - Math.abs(feet - g.y) / 6 : 0;
    }

    /** Project the incoming tool onto the view's lateral axis, independently of the machine's position. */
    static double toolBearing(int slot, CombatGeometry g, double x, double z, double yaw) {
        double px = x - g.x, pz = z - g.z, c = Math.cos(yaw), s = Math.sin(yaw);
        if (slot == 5 || slot == 8) {
            // At the centre of the sweep the shaft is straight ahead, but the head arrives from the side.
            return 3.125 * (px * s - pz * c) / Math.max(.001, Math.hypot(px, pz));
        }
        if (slot == 4) {
            double dx = g.tx - g.x, dz = g.tz - g.z, len = Math.max(.001, Math.hypot(dx, dz));
            double side = (px * dz - pz * dx) / (len * FoundryClock.JAW);
            return 3.125 * Math.max(-1, Math.min(1, side)) * (dz * c - dx * s) / len;
        }
        return -px * c - pz * s;
    }

    /** No impact on recruiting a child. The chorus is one breath and the silk pulls without an explosion. */
    void hive(int skill, int beat, double proximity, double bearing) {
        if (proximity <= 0 || HiveClock.contact(skill, beat) < 0) return;
        Accent accent = switch (skill) {
            case 2, 3, 4, 14 -> Accent.POD;
            case 6 -> Accent.WING;
            case 9 -> Accent.SILK;
            case HiveClock.CHORUS -> Accent.CHOIR;
            default -> null;
        };
        if (accent == null) return;
        double weight = switch (accent) {
            case WING -> .84;
            case SILK -> .46;
            case CHOIR -> .65;
            default -> .78;
        };
        ground((float) Math.min(1, weight * proximity), bearing, accent);
    }

    /** The delayed cause only explains the first wound. It never triggers a second camera hit. */
    void eye(int skill, int beat, double proximity, double bearing) {
        int damage = ObserverClock.amount(skill, beat);
        if (proximity <= 0 || damage <= 0) return;
        Accent accent = switch (skill) {
            case ObserverClock.EXPOSURE, ObserverClock.GAZE -> Accent.BLINK;
            case ObserverClock.CINDER -> Accent.OUT;
            case ObserverClock.IMPLOSION -> Accent.VISE;
            case ObserverClock.ECLIPSE -> Accent.CUT;
            case ObserverClock.LANCE -> Accent.ERASE;
            default -> Accent.FRACTURE;
        };
        double force = Math.min(1, .36 + damage / 250D);
        ground((float) Math.min(1, force * proximity), bearing, accent);
    }

    /**
     * A stage-one signal carries a coordinate frame. Only a current contact in the union of this beat may shake
     * the camera. Late trackers and the empty middle of a book or breaker receive no impulse.
     */
    static int courtZone(int skill, int zone, int age, CombatGeometry g, double x, double feet, double z) {
        int beat = CourtClock.beat(skill, zone);
        if (beat < 0 || age != CourtClock.contact(skill, beat)
            || CourtClock.damage(skill, beat) == 0
            || skill == CourtClock.STASIS
            || Math.abs(feet - g.y) > 5) return -1;
        double dx = g.tx - g.x, dz = g.tz - g.z, length = Math.hypot(dx, dz);
        if (length < .001) return -1;
        double across = ((x - g.x) * dz - (z - g.z) * dx) / length;
        double along = ((x - g.x) * dx + (z - g.z) * dz) / length;
        int end = CourtClock.firstZone(skill, beat + 1);
        for (int i = CourtClock.firstZone(skill, beat); i < end; ++i) if (CourtClock.area(skill, i)
            .contains(across, along, 0)) return i;
        return -1;
    }

    void court(int skill, int zone, double proximity, double bearing) {
        int beat = CourtClock.beat(skill, zone);
        if (beat < 0 || proximity <= 0 || CourtClock.damage(skill, beat) == 0) return;
        Accent accent = switch (skill) {
            case CourtClock.GATE, CourtClock.FOLD -> Accent.PLANE;
            case CourtClock.SPIKES, CourtClock.RAIN -> Accent.LIFT;
            case CourtClock.BOLT -> beat == 0 ? Accent.LIFT : Accent.OUT;
            case CourtClock.BOOK -> Accent.VISE;
            case CourtClock.FALL -> Accent.METEOR;
            case CourtClock.CROSS -> Accent.CUT;
            case CourtClock.SURGE -> beat == 1 ? Accent.OUT : Accent.IN;
            case CourtClock.RIFT -> beat == 0 ? Accent.IN : beat == 1 ? Accent.OUT : Accent.SEAL;
            case CourtClock.BOUNCE -> Accent.DROP;
            case CourtClock.TIDE -> Accent.WALL;
            default -> Accent.SEAL;
        };
        double force = switch (skill) {
            case CourtClock.BOLT -> .48 + .15 * beat;
            case CourtClock.FOLD -> .31;
            case CourtClock.RAIN -> .28;
            case CourtClock.CROSS -> .49 + .16 * beat;
            case CourtClock.BOUNCE -> .52 + .12 * beat;
            case CourtClock.RIFT -> .58 + .21 * beat;
            default -> .76;
        };
        ground((float) Math.min(1, proximity * force), bearing, accent);
    }

    // The shoulder must actually reach the player. No camera hit at the start of an untravelled lane.
    static double pass(CombatGeometry swept, double x, double y, double z) {
        double dx = swept.tx - swept.x, dz = swept.tz - swept.z;
        double length = Math.hypot(dx, dz);
        if (length < .001 || Math.abs(y - swept.y) >= 5) return 0;
        double along = ((x - swept.x) * dx + (z - swept.z) * dz) / length;
        if (along < 0 || along > length) return 0;
        double across = Math.abs((x - swept.x) * dz - (z - swept.z) * dx) / length;
        double edge = Math.max(0, Math.min(1, (across - swept.radius) / 2));
        return (1 - edge) * (1 - edge) * (1 - Math.abs(y - swept.y) / 5);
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
            gesture = ground ? nextGesture : Accent.HIT;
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
        if (hit >= HIT || side == 0 || ground && gesture.bank == 0) return 0;
        if (ground) {
            boolean sustained = gesture == Accent.ORBIT;
            return side * gesture.bank * (sustained ? impact(partial) : stroke(partial));
        }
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
        if (hit >= HIT || ground && gesture.lift == 0) return 0;
        if (ground) return gesture.lift * stroke(partial);
        return (float) (.025 * impact(partial) * Math.sin((hit + partial) * 1.65));
    }

    float widen(float partial) {
        return 2.8F * broad(partial) + gesture.lens * impact(partial);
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

    static float inversion(double age) {
        return (float) (RoyalGravity.inversion(age) * 180);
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
