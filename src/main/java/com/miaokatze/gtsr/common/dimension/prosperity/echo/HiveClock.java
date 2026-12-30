// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** All times are server ticks. The hard eggs and protection outlive the cast that created them. */
public final class HiveClock {

    public static final int SPORE = 2, CHORUS = 10, WARNING = 40, RELEASE = 16, EXPOSED = 55;
    public static final int INCUBATION = 200, BLESSING = 160, SILK = 92, MARCH = 40, BEES = 48;
    public static final int CHORUS_DELAY = 2400, THRESHOLD = 11;
    public static final double MOUTH_Y = 4.14534, MOUTH_FORWARD = 3.08373;
    public static final double PULSE_RADIUS = 14, WING_REACH = 15.5, WING_HALF = Math.toRadians(21);
    public static final int MAX_MARKS = 20;
    private static final double HEX_DEPTH = 4.5 * Math.sqrt(3);
    static final double NEEDLE_END = 29;
    private static final int[][] BEATS = { {}, { 40, 56, 72 }, { 40, 72 }, { 40 }, { 50, 61, 72, 83, 94, 105, 116 },
        { 40 }, { 40, 86 }, { 48, 68, 88 }, { 40, 56, 72, 88, 104 }, { 36 }, { 40 }, { 40, 70 }, { 40, 60, 80, 100 },
        { 40, 63, 86, 109 }, { 46, 60, 74, 88, 102, 116 } };
    private static final int[] END = { 0, 127, 116, 85, 146, 242, 149, 141, 162, 168, 262, 171, 181, 148, 143 };
    private static final String[] CLIPS = { "idle", "summon_brood", "brood_mortar", "command_pulse", "brood_mortar",
        "command_pulse", "wing_wheel", "split_eggs", "brood_ring", "split_eggs", "recall", "summon_brood",
        "summon_brood", "brood_mortar", "brood_mortar" };

    private HiveClock() {}

    public static String clip(int skill) {
        return skill > 0 && skill < CLIPS.length ? CLIPS[skill] : "idle";
    }

    public static int contact(int skill, int beat) {
        if (skill < 1 || skill >= BEATS.length || beat < 0 || beat >= BEATS[skill].length) return -1;
        return BEATS[skill][beat];
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }

    /** The roster owns both gifts after the first beat. Their display timelines never block the next attack. */
    public static int recovery(int skill) {
        return skill == 5 || skill == CHORUS ? contact(skill, 0) : end(skill);
    }

    public static int slot(int skill, int beat) {
        return switch (skill) {
            case 1 -> beat == 0 ? 0 : 2 + 2 * beat;
            case 7, 13 -> 5 * beat;
            case 8, 11 -> 2 * beat;
            default -> beat;
        };
    }

    /** H12 is one row per signal. The individual workers use the ordinary entity tracker. */
    static int marks(int skill, int beat) {
        return switch (skill) {
            case 1 -> beat == 0 ? 4 : 2;
            case 2 -> beat == 0 ? 1 : 6;
            case 7, 13 -> 5;
            case 8, 9, 11 -> 2;
            default -> 1;
        };
    }

    public static int span(int skill, int beat, int stage) {
        if (stage == 2 || contact(skill, beat) < 0) return 0;
        if (stage == 0) return switch (skill) {
            case 4 -> 50;
            case 7 -> 44;
            case 9 -> 36;
            default -> WARNING;
        };
        return switch (skill) {
            case SPORE -> beat == 0 ? 12 : 22;
            case 3 -> 6;
            case 4 -> 22;
            case 5 -> BLESSING;
            case 6 -> 19;
            case 9 -> SILK;
            case 10 -> end(skill) - contact(skill, 0);
            case 11 -> MARCH + 1;
            case 13 -> 25;
            case 14 -> 16;
            default -> 10;
        };
    }

    /** Offset from impact to the last frame at which a shot is still seated in its port. */
    public static int lead(int skill) {
        return switch (skill) {
            case 4 -> 31;
            case 7 -> 23;
            case 13 -> 8;
            case 14 -> 33;
            default -> 0;
        };
    }

    public static int beat(int skill, int sequence, int direction) {
        return direction;
    }

    /** A single low wing sweeps from 91° to 24° on its own side. The inner three blocks stay empty. */
    public static double wing(int beat, double elapsed) {
        return (beat == 0 ? -1 : 1) * Math.toRadians(91 - 67 * clamp(elapsed / 18));
    }

    public static boolean wingHit(CombatGeometry g, int beat, int elapsed, double x, double z) {
        double dx = x - g.x, dz = z - g.z, d2 = dx * dx + dz * dz;
        if (elapsed < 0 || elapsed > 18 || d2 < 9 - 1E-8 || d2 > g.radius * g.radius + 1E-8) return false;
        double a = wing(beat, elapsed) + Math.atan2(g.tx - g.x, g.tz - g.z);
        return dx * Math.sin(a) + dz * Math.cos(a) + 1E-8 >= Math.sqrt(d2) * Math.cos(WING_HALF);
    }

    static boolean needleHit(CombatGeometry g, int age, double x, double z) {
        if (age < 0 || age > 24) return false;
        double ax = g.tx - g.x, az = g.tz - g.z, dx = x - g.x, dz = z - g.z;
        double u = (dx * ax + dz * az) / (ax * ax + az * az);
        u = Math.min(age / 24., Math.max(Math.max(age - 1, 0) / 24., u));
        dx -= ax * u;
        dz -= az * u;
        return dx * dx + dz * dz <= g.radius * g.radius + 1E-8;
    }

    public static double clamp(double t) {
        return Math.min(1, Math.max(0, t));
    }

    public static double smooth(double t) {
        t = clamp(t);
        return t * t * (3 - 2 * t);
    }

    /** Six equally spaced rebounds share one damage group and leave the spent center open. */
    public static CombatGeometry spore(int slot, double x, double y, double z, double dx, double dz) {
        double start = slot == 0 ? MOUTH_FORWARD : 14;
        double side = slot == 0 ? 0 : ((slot & 1) == 0 ? 1 : -1) * (slot <= 2 ? 9 : 4.5);
        double forward = slot <= 2 ? 14 : slot <= 4 ? 14 - HEX_DEPTH : 14 + HEX_DEPTH;
        return new CombatGeometry(
            CombatGeometry.POINT,
            x + forward * dx + side * dz,
            y,
            z + forward * dz - side * dx,
            x + start * dx,
            z + start * dz,
            slot == 0 ? 6.5 : 4.75,
            0);
    }

    public static double flight(int beat, double tick) {
        int start = beat == 0 ? RELEASE : contact(SPORE, 0);
        return (tick - start) / (contact(SPORE, beat) - start);
    }

    public static double height(int beat, double u) {
        return (1 - u) * (beat == 0 ? MOUTH_Y : .37) + .42 * u + 4 * u * (1 - u) * (beat == 0 ? 4.38 : 4);
    }

    public static double travel(int skill, double age) {
        return switch (skill) {
            case 4 -> clamp((age + lead(4)) / lead(4));
            case 14 -> smooth((age + lead(14)) / 19);
            case 13 -> clamp(age / 24);
            default -> 0;
        };
    }

    public static double altitude(int skill, double age, int slot) {
        double u = travel(skill, age);
        if (skill == 4) return 12.8 * (1 - u) + .42 * u + 19 * u * (1 - u);
        if (skill == 13) {
            double port = switch (Math.abs(slot % 5 - 2)) {
                case 0 -> MOUTH_Y;
                case 1 -> 5.44;
                default -> 8.35;
            };
            return 1.35 + (port - 1.35) * smooth(-age / 8);
        }
        double fall = clamp((age + 7) / 7);
        double y = 14.4 + (-5.28 + .24 * Math.sin(age * .21)) * u + Math.sin(u * Math.PI) * 4.48;
        return y + (.58 - y) * fall * fall;
    }

    /** Recover the locked facing from the two ends of the lane, including when the queen is out of view. */
    public static double needle(CombatGeometry g, int slot, boolean alongZ, double age) {
        double start = alongZ ? g.z : g.x, end = alongZ ? g.tz : g.tx;
        if (age >= 0) return start + (end - start) * travel(13, age);
        int bank = slot % 5 - 2;
        double offset = needleOffset(slot), spread = .55 * offset;
        double path = NEEDLE_END - 5;
        double dx = g.tx - g.x, dz = g.tz - g.z, divisor = path * path + spread * spread;
        double fx = (path * dx - spread * dz) / divisor, fz = (path * dz + spread * dx) / divisor;
        double radius = Math.abs(bank) == 1 ? 3.74 : 4.9;
        double gate = Math.signum(bank) * radius * .8660254;
        double forward = bank == 0 ? MOUTH_FORWARD : .5 * radius;
        double delta = (alongZ ? fz : fx) * (forward - 5) + (alongZ ? -fx : fz) * (gate - .45 * offset);
        return start + delta * smooth(-age / 8);
    }

    static double needleOffset(int slot) {
        int row = slot / 5;
        return (row == 2 ? 7 : 6) * (slot % 5 - 2) + (row == 1 ? -3 : row == 3 ? 3 : 0);
    }
}
