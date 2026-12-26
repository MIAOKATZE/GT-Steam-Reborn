// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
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
        HUSH(-.7F, .019F, 0),
        METEOR(3.45F, .165F, 0),
        OUT(2.8F, -.072F, 0),
        IN(-2.1F, .036F, 0),
        PULL(-2.25F, -.044F, .68F),
        CUT(1.52F, .056F, 1.32F),
        ORBIT(.65F, 0, .95F),
        WALL(-.92F, 0, .71F),
        FINAL(2.45F, .14F, 0),
        HAMMER(2.85F, .157F, .64F),
        RAM(2.21F, .053F, 1.38F),
        STEP(1.46F, .098F, .31F),
        SHEAR(.85F, .026F, 1.04F),
        VISE(-1.67F, .041F, .62F),
        BROOD(1.38F, -.06F, .34F),
        POD(1.85F, .081F, .44F),
        WING(.91F, .021F, 1.55F),
        SILK(-1.32F, 0, .61F),
        ANSWER(-1.08F, 0, .26F),
        CHOIR(2.57F, -.085F, 0),
        BLINK(-1.95F, 0, 0),
        RECALL(-1.42F, -.028F, .31F),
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

    void crush(double proximity, boolean second) {
        if (proximity > 0) ground((float) (proximity * (second ? 1 : .88)), 0, Accent.DROP);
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
        Accent accent = switch (skill) {
            case EntitySilentKing.SKILL_PULSE -> Accent.HUSH;
            case EntitySilentKing.SKILL_CROWN -> Accent.METEOR;
            case EntitySilentKing.SKILL_SHOCK -> beat == 0 ? Accent.OUT : Accent.IN;
            case EntitySilentKing.SKILL_SWEEP -> Accent.PULL;
            case EntitySilentKing.SKILL_SEAL -> Accent.CUT;
            case EntitySilentKing.SKILL_ORBIT -> Accent.ORBIT;
            case EntitySilentKing.SKILL_EDICT -> Accent.WALL;
            case EntitySilentKing.SKILL_VERDICT -> beat == 3 ? Accent.LIFT : Accent.FINAL;
            default -> Accent.FINAL;
        };
        ground(impulse, axis * 3.125, accent);
    }

    void foundry(int skill, int beat, double proximity, double bearing) {
        if (proximity <= 0) return;
        Accent accent = switch (skill) {
            case 1 -> beat == 0 ? Accent.HAMMER : Accent.STEP;
            case 2 -> Accent.RAM;
            case 3 -> Accent.STEP;
            case 4, 7, 8 -> Accent.SHEAR;
            case 6, 9 -> Accent.VISE;
            case 10 -> beat == 2 || beat == 3 || beat == 5 ? Accent.HAMMER : Accent.SHEAR;
            default -> Accent.HAMMER;
        };
        double weight = switch (skill) {
            case 1 -> beat == 0 ? 1 : .69;
            case 3 -> .70 + .085 * beat;
            case 6, 9 -> .55 + .10 * beat;
            case 7, 8 -> .71;
            case 10 -> beat == 5 ? 1 : .60 + .065 * beat;
            default -> .89;
        };
        ground((float) Math.min(1, proximity * weight), bearing, accent);
    }

    /** Each live reply briefly draws the lens in. Only the mother's closing note releases it. */
    void hive(int skill, int beat, double proximity, double bearing) {
        if (proximity <= 0 || HiveClock.contact(skill, beat) < 0) return;
        Accent accent = switch (skill) {
            case 1, 5, 7, 8 -> Accent.BROOD;
            case 6 -> beat < 2 ? Accent.WING : Accent.POD;
            case 9 -> beat < 4 ? Accent.SILK : Accent.POD;
            case HiveClock.CHORUS -> beat == 0 || beat == HiveClock.FINAL ? Accent.CHOIR : Accent.ANSWER;
            default -> Accent.POD;
        };
        double weight = switch (accent) {
            case BROOD -> .54 + .06 * beat;
            case WING -> .84;
            case SILK -> .76;
            case ANSWER -> .45 + .045 * beat;
            case CHOIR -> beat == 0 ? .65 : 1;
            default -> .78;
        };
        ground((float) Math.min(1, weight * proximity), bearing, accent);
    }

    /** The gaze closes in place. Rewinding a marked step never inverts the player's horizon. */
    void eye(int skill, int beat, double proximity, double bearing) {
        if (proximity <= 0 || ObserverClock.contact(skill, beat) < 0) return;
        Accent accent = switch (skill) {
            case 1 -> beat == 0 ? Accent.BLINK : Accent.ERASE;
            case 2, 4, 5 -> Accent.FRACTURE;
            case 3 -> beat == 1 ? Accent.DROP : Accent.LIFT;
            case 6 -> Accent.BLINK;
            case 7 -> Accent.RECALL;
            default -> switch (beat) {
                    case 0, 3 -> Accent.BLINK;
                    case 2 -> Accent.FRACTURE;
                    default -> Accent.ERASE;
                };
        };
        double force = skill == 7 ? .43 + .124 * beat : skill == 8 && beat == 4 ? 1 : skill == 4 ? .57 : .81;
        ground((float) Math.min(1, force * proximity), bearing, accent);
    }

    /** A plane rotates the horizon. The crest of a tide and the last seal land squarely on axis. */
    void court(int skill, int zone, double proximity, double bearing) {
        int beat = CourtClock.beat(skill, zone);
        if (beat < 0 || proximity <= 0) return;
        Accent accent = switch (skill) {
            case 1, 4, 5, 7 -> Accent.PLANE;
            case 2 -> beat == 0 ? Accent.IN : Accent.OUT;
            case 3 -> Accent.SEAL;
            case 6 -> beat == 0 ? Accent.OUT : Accent.IN;
            default -> beat == 0 ? Accent.IN : beat == 1 ? Accent.OUT : Accent.SEAL;
        };
        double force = switch (skill) {
            case 3 -> .48 + .15 * beat;
            case 4 -> .31 + .069 * beat;
            case 7 -> .52 + .12 * beat;
            case 8 -> .58 + .21 * beat;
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
            boolean sustained = gesture == Accent.ORBIT || gesture == Accent.PULL;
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
