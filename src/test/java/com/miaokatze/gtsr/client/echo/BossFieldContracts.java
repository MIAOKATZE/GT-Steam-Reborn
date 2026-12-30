// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.ContractSupport.check;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

/** Run the actual world mesh builder without a display, GL context or Minecraft instance. */
public final class BossFieldContracts {

    private BossFieldContracts() {}

    public static void verify() {
        BossFieldMesh mesh = new BossFieldMesh((x, y, z) -> y);
        CombatGeometry[] footprints = { new CombatGeometry(CombatGeometry.CIRCLE, -12, 84, 6, 0, 0, 3, 0),
            new CombatGeometry(CombatGeometry.RING, -12, 84, 6, 0, 0, 16, 12),
            new CombatGeometry(CombatGeometry.LINE, -44, 84, -12, 42, 4, 1.3, 0),
            new CombatGeometry(CombatGeometry.CONE, -12, 84, 6, -6, -8, 17, 0),
            new CombatGeometry(CombatGeometry.POINT, -12, 84, 6, 0, 0, 4, 0),
            new CombatGeometry(CombatGeometry.RING, -12, 84, 6, 0, 0, 46, 15),
            new CombatGeometry(CombatGeometry.CHAIN, -44, 84, -12, 42, 4, 5, 0) };
        verifySquad(mesh, footprints);
        verifyFoundry(mesh);
        verifyContact(Style.FOUNDRY, new CombatGeometry(CombatGeometry.CIRCLE, 0, 84, 9, 0, 0, 3.6, 0));
        verifyContact(Style.HIVE, footprints[4]);
        verifyThrone(mesh);
        verifyGravity(mesh);
        verifyVerdict(mesh);
        verifyRoyalWall();
        verifyHive(mesh);
        // Summoned echoes also produce bursts, including directly above the camera.
        mesh.eye(0, 70, 0);
        for (int axis = 0; axis < 3; axis++) {
            double previous = 0;
            for (int i = 0; i <= 56; i++) {
                double d = .125 * i;
                double gain = mesh.airVisibility(axis == 0 ? d : 0, 70 + (axis == 1 ? d : 0), axis == 2 ? d : 0, 1.15);
                check(gain >= previous && gain <= 1, "squad impact fade is discontinuous");
                check(d > 1.25 || gain == 0, "close impact obscures reticle");
                check(d < 5 || gain == 1, "distant squad impact faded out");
                previous = gain;
            }
        }
        verifyCourt(mesh);
        mesh.build(Style.COURT, footprints[2], CourtClock.FOLD, 1, 12, 12, false, 0);
        check(mesh.size == 0 && mesh.fill == 0 && mesh.solid == 0, "impact lingers beyond its server duration");
    }

    private static void verifyFoundry(BossFieldMesh mesh) {
        for (int skill : new int[] { 1, 2, FoundryClock.SUNDER }) {
            CombatGeometry area = switch (skill) {
                case 1 -> new CombatGeometry(CombatGeometry.CIRCLE, 0, 84, 9, 0, 0, 3.6, 0);
                case 2 -> new CombatGeometry(CombatGeometry.LINE, 0, 84, 1.5, 0, 22.5, 3.5, 0);
                default -> new CombatGeometry(CombatGeometry.LINE, -1.8, 84, -2.4, 16.2, 21.6, 4.5, 0);
            };
            for (int stage = 0; stage < 2; stage++) {
                int duration = stage == 0 ? FoundryClock.contact(skill, 0) : skill == 2 ? 31 : 10;
                for (boolean compact : new boolean[] { false, true }) for (int tick = 0; tick < duration; tick++) {
                    mesh.build(Style.FOUNDRY, area, skill, stage, tick, duration, compact, 0);
                    checkField(mesh, Style.FOUNDRY, area, compact);
                }
            }
        }
    }

    private static void checkField(BossFieldMesh mesh, Style style, CombatGeometry g, boolean compact) {
        boolean royal = style == Style.ROYAL;
        check(mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT), "boss vertex budget");
        check(mesh.fill % 6 == 0 && mesh.solid % 3 == 0 && mesh.size % 3 == 0, "split triangle");
        check(
            mesh.solid > mesh.fill
                && (royal ? mesh.fill == 0 && mesh.size == mesh.solid : mesh.fill > 0 && mesh.size > mesh.solid),
            "missing field layers");
        boolean lane = g.shape == CombatGeometry.LINE;
        double u = lane ? (g.x + g.tx) / 2 : g.x, v = lane ? (g.z + g.tz) / 2 : g.z;
        for (int i = 0; i < mesh.size; i++) {
            check(
                Double.isFinite(mesh.x[i] + mesh.y[i] + mesh.z[i]) && mesh.alpha[i] >= 0 && mesh.alpha[i] <= 1,
                "invalid boss vertex");
            if (i >= mesh.solid) continue;
            check((i < mesh.fill) == (mesh.rgb[i] == style.base), "floor material crossed the locked outline");
            double x = mesh.x[i], z = mesh.z[i];
            check(g.contains(x + (u - x) * 1e-7, g.y, z + (v - z) * 1e-7), "outside locked geometry");
        }
    }

    private static void verifySquad(BossFieldMesh mesh, CombatGeometry[] footprints) {
        for (SquadMark mark : SquadMark.values()) for (CombatGeometry g : footprints) {
            if (mark == SquadMark.MEND && g.shape != CombatGeometry.CHAIN) continue;
            boolean aimed = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN
                || g.shape == CombatGeometry.CONE;
            double u = g.x + (aimed ? (g.tx - g.x) / 2 : 0);
            double v = g.z + (aimed ? (g.tz - g.z) / 2 : 0);
            for (int frame = 0; frame < 32; frame++) {
                boolean compact = (frame & 1) == 0;
                mesh.squad(mark, g, frame / 16, (frame / 2) % 8, 8, compact);
                check(
                    mesh.size > 0 && mesh.size % 3 == 0
                        && mesh.solid % 3 == 0
                        && mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : SquadMark.LIMIT),
                    "squad mesh budget");
                check((mesh.solid == 0) == (mark == SquadMark.MEND), "healing showed a danger edge");
                for (int i = 0; i < mesh.size; i++) {
                    double x = mesh.x[i], z = mesh.z[i];
                    if (!(mesh.y[i] >= g.y && mesh.y[i] <= g.y + 1.3 && mesh.alpha[i] >= 0 && mesh.alpha[i] <= 1))
                        throw new AssertionError("squad hit curtain");
                    if (!g.contains(x + (u - x) * 1e-7, g.y, z + (v - z) * 1e-7))
                        throw new AssertionError("squad escaped footprint " + mark + " " + g.shape);
                    if (g.inner == 0) continue;
                    int j = i % 3 == 2 ? i - 2 : i + 1;
                    double dx = (x + mesh.x[j]) / 2 - g.x, dz = (z + mesh.z[j]) / 2 - g.z;
                    if (Math.hypot(dx, dz) < g.inner - 1e-6) throw new AssertionError("squad tinted safe centre");
                }
            }
            mesh.squad(mark, g, 1, 8, 8, false);
            check(mesh.size == 0 && mesh.solid == 0, "squad blurred the next strike");
        }
        BossFieldMesh upper = new BossFieldMesh((x, y, z) -> y + 2);
        upper.squad(SquadMark.PLATE, footprints[2], 0, 5, 10, false);
        for (int i = 0; i < upper.size; i++) check(upper.alpha[i] == 0, "squad warning jumped floors");
    }

    private static void verifyCourt(BossFieldMesh mesh) {
        mesh.eye(0, 91, -20);
        for (boolean compact : new boolean[] { false, true }) {
            int fold = CourtClock.FOLD;
            check(CourtClock.zones(fold) == 1, "one rolling fold must have one announced axis");
            int start = CourtClock.zoneContact(fold, 0), last = CourtClock.FOLD_LAST;
            check(start == 58 && last == 92 && CourtClock.end(fold) == 141, "fold clock");
            CombatGeometry axis = new CombatGeometry(CombatGeometry.LINE, 0, 82, 0, 0, 30, 7, 4);
            for (int t = 0; t <= last; t++) {
                boolean warning = t < start;
                int age = warning ? t : t - start;
                CombatGeometry area = CreaseScene.footprint(axis, warning, age);
                double z = warning ? -2 : CourtClock.crease(t) - 4;
                check(
                    Math.abs(area.z - z) < 1e-7 && Math.abs(area.tz - (warning ? 30 : CourtClock.crease(t) + 4)) < 1e-7,
                    "fold moved off clock");
                check(area.radius == 7 && area.x == 0 && area.tx == 0 && area.inner == 0, "fold turned mid-cast");
                int span = warning ? start : CourtClock.end(fold) - start;
                mesh.build(Style.COURT, area, fold, warning ? 0 : 1, age, span, compact, 32);
                checkField(mesh, Style.COURT, area, compact);
                boolean visible = false;
                for (int i = 0; i < mesh.solid; i++) {
                    visible |= mesh.alpha[i] > .05;
                    check(
                        Math.abs(mesh.x[i]) <= 7.00001 && mesh.z[i] >= z - .00001 && mesh.z[i] <= area.tz + .00001,
                        "fold edge outside moving strike");
                }
                check(visible, "moving fold lost its warning");
            }
        }
    }

    private static void verifyHive(BossFieldMesh mesh) {
        mesh.eye(0, 90, -22);
        CombatEffects.Signal s = new CombatEffects.Signal();
        for (boolean compact : new boolean[] { true, false }) {
            int limit = compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT;
            for (int skill = 1; skill <= 14; skill++) {
                for (int beat = 0; HiveClock.contact(skill, beat) >= 0; beat++) {
                    s.skill = skill;
                    s.sequence = 32 + HiveClock.slot(skill, beat);
                    s.direction = beat;
                    s.geometry = switch (skill) {
                        case 3 -> new CombatGeometry(CombatGeometry.CIRCLE, 0, 84, 0, 0, 1, 8, 0);
                        case 6 -> new CombatGeometry(CombatGeometry.CONE, 0, 84, 0, 0, 1, 11, 3);
                        case 9 -> new CombatGeometry(CombatGeometry.LINE, -8, 84, 2, -8, 22, 5, 0);
                        case 13 -> new CombatGeometry(CombatGeometry.LINE, -5.4, 84, 5, -12, 24, .9, 0);
                        default -> new CombatGeometry(CombatGeometry.POINT, 0, 84, 14, 0, 3, 4, 0);
                    };
                    for (int stage = 0; stage <= 1; stage++) {
                        s.stage = stage;
                        s.duration = HiveClock.span(skill, beat, stage);
                        boolean lit = false;
                        for (int tick = 0; tick < s.duration; tick++) {
                            if (skill == HiveClock.SPORE)
                                mesh.build(Style.HIVE, s.geometry, skill, stage, tick, s.duration, compact, 0);
                            else HiveField.build(mesh, null, s, tick, compact);
                            check(mesh.size % 3 == 0 && mesh.size <= limit, "hive mesh budget");
                            int vents = 0, crests = 0, grain = -1;
                            for (int i = 0; i < mesh.size; i++) {
                                lit |= mesh.alpha[i] > .01;
                                check(Double.isFinite(mesh.x[i] + mesh.y[i] + mesh.z[i] + mesh.alpha[i]), "hive NaN");
                                if (skill == 3) {
                                    double r = Math.hypot(mesh.x[i], mesh.z[i]);
                                    check(r <= 8 + 1e-6, "pollen escaped the marked circle");
                                    if (mesh.y[i] > 88 && mesh.alpha[i] > .45) vents++;
                                    if (r > 7 && mesh.y[i] > 84.38 && mesh.y[i] < 85.3 && mesh.alpha[i] > .21) crests++;
                                    if (mesh.y[i] > 85.3 && mesh.y[i] < 85.8 && mesh.alpha[i] > .6) grain = i;
                                }
                                if (skill == 9) check(mesh.x[i] <= -3 + 1e-6, "silk covered the passage");
                                if (skill == 6) {
                                    double r = Math.hypot(mesh.x[i], mesh.z[i]);
                                    check(r >= 3 && r <= 11, "wing beyond the swept annulus");
                                }
                            }
                            if (skill == 3 && stage == 0 && tick >= 34) check(vents >= 6, "missing vent charge");
                            if (skill == 3 && stage == 1 && tick >= 5 && tick <= 8)
                                check(crests >= 6, "pollen vanished before the edge");
                            if (skill == 3 && stage == 1 && tick == 4) {
                                check(grain >= 0, "missing airborne pollen");
                                mesh.eye(mesh.x[grain], mesh.y[grain], mesh.z[grain]);
                                HiveField.build(mesh, null, s, tick, compact);
                                check(mesh.alpha[grain] == 0, "pollen across the camera");
                                mesh.eye(0, 90, -22);
                            }
                        }
                        check(lit, "invisible hive cue H" + skill + "/" + beat + "/" + stage);
                    }
                }
            }
            BossFieldMesh bridge = new BossFieldMesh((x, y, z) -> x < 0 ? y : z < 0 ? y + 2 : y - 4);
            s.skill = 9;
            s.direction = s.stage = 0;
            s.geometry = new CombatGeometry(CombatGeometry.LINE, -8, 84, -10, 8, 10, 5, 0);
            HiveField.build(bridge, null, s, 29, compact);
            check(bridge.size > 0, "missing supported side of bridge");
            for (int i = 0; i < bridge.size; i++) check(bridge.x[i] < .1, "web crossed unsupported ledge");
        }
    }

    /** Interleave the catch and landing with every verdict beat on the same frame buffer. */
    private static void verifyVerdict(BossFieldMesh mesh) {
        int skill = EntitySilentKing.SKILL_VERDICT;
        CombatGeometry disk = RoyalGravity.mark(EntitySilentKing.SKILL_THRONE, 0, 0, 84, 14, 0);
        BossFieldMesh fresh = new BossFieldMesh((x, y, z) -> y);
        for (boolean compact : new boolean[] { false, true }) {
            for (int beat = 0; beat <= 4; beat++) {
                CombatGeometry zone = RoyalGravity.mark(skill, beat, 0, 84, 14, Math.PI / 2);
                boolean lane = beat < 3;
                double x = beat == 0 ? -8 : beat == 1 ? 8 : 0;
                for (int stage = 0; stage <= 1; stage++) {
                    int duration = stage == 1 ? 12 : RoyalGravity.verdict(beat) - RoyalGravity.warning(beat);
                    int seq = 96 + 4 * beat;
                    for (int age = 0; age < duration; age++) {
                        mesh.gravity(disk, 64, 0, RoyalGravity.FIRST - 1, RoyalGravity.FIRST, !compact, 0);
                        mesh.build(Style.ROYAL, zone, skill, stage, age, duration, compact, seq);
                        fresh.build(Style.ROYAL, zone, skill, stage, age, duration, compact, seq);
                        checkSameField(mesh, fresh);
                        if (stage == 1 && age >= 5) check(mesh.size == 0, "spent verdict left a hazard");
                        else {
                            checkField(mesh, Style.ROYAL, zone, compact);
                            int edges = 0;
                            for (int i = 0; i < mesh.size; i++) {
                                double dx = mesh.x[i] - x, dz = mesh.z[i] - 14;
                                if (Math.abs(dx + zone.radius) < 1e-5) edges |= 1;
                                if (Math.abs(dx - zone.radius) < 1e-5) edges |= 2;
                                if (Math.abs(dz + (lane ? 6 : zone.radius)) < 1e-5) edges |= 4;
                                if (Math.abs(dz - (lane ? 6 : zone.radius)) < 1e-5) edges |= 8;
                            }
                            check(edges == 15, "missing verdict perimeter");
                        }
                        // Stage one of the slam can throw chips but must never paint a second grab.
                        mesh.gravity(disk, 132, 1, 2, 12, compact, 0);
                        check(mesh.solid == 0 && mesh.fill == 0 && mesh.size > 0, "verdict survived into slam");
                        mesh.gravity(disk, 160, 0, 28, RoyalGravity.FIRST, compact, 2);
                        fresh.gravity(disk, 160, 0, 28, RoyalGravity.FIRST, compact, 2);
                        checkSameField(mesh, fresh);
                        checkField(mesh, Style.ROYAL, disk, compact);
                    }
                }
            }
        }
    }

    private static void checkSameField(BossFieldMesh a, BossFieldMesh b) {
        check(a.size == b.size && a.solid == b.solid && a.fill == b.fill, "mixed cast buffers");
        for (int i = 0; i < a.size; i++) check(
            a.x[i] == b.x[i] && a.y[i] == b.y[i]
                && a.z[i] == b.z[i]
                && a.alpha[i] == b.alpha[i]
                && a.rgb[i] == b.rgb[i],
            "prior cast changed the next field");
    }

    private static void verifyRoyalWall() {
        // A westward lane samples the sealed door at x=9 in both detail modes.
        CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, 18.5, 84, 17.95, -57.5, 17.95, 18, 0);
        int[] raised = { 0 };
        BossFieldMesh mesh = new BossFieldMesh((x, y, z) -> {
            int bx = (int) Math.floor(x);
            if (y > lane.y) {
                check(bx == 9 || bx == -39 || bx == -58, "extra probe on ordinary floor");
                raised[0]++;
            }
            if (bx == -58) return y + 2; // CombatGeometry.groundY fallback for unloaded columns.
            int height = bx == 9 ? 6 : bx == -39 ? 2 : bx == 4 ? 1 : 0;
            return Math.min(y + 2, lane.y + height);
        });
        for (boolean compact : new boolean[] { false, true })
            for (Style style : new Style[] { Style.ROYAL, Style.FOUNDRY }) {
                raised[0] = 0;
                int skill = style == Style.ROYAL ? EntitySilentKing.SKILL_VERDICT : FoundryClock.SUNDER;
                mesh.build(style, lane, skill, 0, 3, 14, compact, 0);
                boolean royal = style == Style.ROYAL, wall = false, terrace = false;
                int end = royal ? (compact ? 16 : 32) * 18 : mesh.fill;
                for (int i = 0; i < end; i++) {
                    if (royal && i % 18 >= 6) continue;
                    int bx = (int) Math.floor(mesh.x[i]);
                    wall |= bx == 9;
                    terrace |= bx == -39;
                    int lift = bx == 4 ? 1 : bx == -39 ? 2 : 0;
                    check(
                        Math.abs(mesh.y[i] - lane.y - lift - (royal ? .027 : .105)) < 1e-6,
                        "wall or V3 terrace height");
                }
                check(wall && terrace && raised[0] > 0, "wrong projection probe scope");
            }
    }

    private static void verifyThrone(BossFieldMesh mesh) {
        for (boolean compact : new boolean[] { false, true }) for (int beat = 0; beat < 2; beat++) {
            for (int slot = 0; slot < 4; slot++) {
                int sequence = 32 + 4 * beat + slot;
                check(BossFieldMesh.throneSlam(Style.ROYAL, 8, sequence) == ((beat & 1) != 0), "wrong capture beat");
                check(!BossFieldMesh.throneSlam(Style.ROYAL, 10, sequence), "suppressed verdict");
                check(!BossFieldMesh.throneSlam(Style.MIRROR, 8, sequence), "suppressed mirror");
            }
            if ((beat & 1) != 0) continue;
            CombatGeometry g = new CombatGeometry(CombatGeometry.POINT, -12, 84, 6, 0, 0, 4.25, 0);
            int duration = RoyalGravity.FIRST;
            int lastGold = 0;
            for (int tick = 0; tick <= duration; tick++) {
                mesh.build(Style.ROYAL, g, 8, 0, tick, duration, compact, 0);
                int gold = 0;
                boolean outside = false;
                for (int i = 0; i < mesh.size; i++) {
                    double r = Math.hypot(mesh.x[i] - g.x, mesh.z[i] - g.z);
                    check(mesh.y[i] > g.y && mesh.y[i] <= g.y + .06, "throne rim left the floor");
                    check(g.radius - r < .9, "broad throne fill");
                    if (mesh.rgb[i] == Style.ROYAL.light) gold++;
                    outside |= Math.abs(g.radius - r) < 1e-6;
                }
                check(outside, "missing locked throne edge");
                check(gold >= lastGold && (tick > duration - 8 || gold == 0), "early or reversed throne clock");
                lastGold = gold;
            }
            check(lastGold > 0, "missing throne countdown");
            int count = mesh.size;
            float[] before = mesh.alpha.clone();
            for (int tick = 0; tick <= 2; tick++) {
                mesh.build(Style.ROYAL, g, 8, 1, tick, RoyalGravity.HOLD + 5, compact, 0);
                check(mesh.size == (tick == 2 ? 0 : count), "throne impact duration");
                for (int i = 0; i < mesh.size; i++)
                    check(mesh.alpha[i] == before[i] * (1 - tick * .5), "throne contact opacity");
            }
        }
    }

    private static void verifyGravity(BossFieldMesh mesh) {
        mesh.eye(5, 85.62, 0);
        for (boolean compact : new boolean[] { false, true }) {
            for (int level = 0; level <= 2; level++) for (int beat = 0; beat < 2; beat++) {
                boolean press = (beat & 1) == 1;
                int sequence = 32 + 4 * beat;
                CombatGeometry g = new CombatGeometry(CombatGeometry.POINT, -12, 84, 6, 0, 0, 4.25, 0);
                double max = 0;
                for (int i = -2 * RoyalGravity.FIRST; i <= 2 * (RoyalGravity.HOLD + 5); i++) {
                    double t = i * .5;
                    boolean warning = t < 0;
                    int duration = warning ? RoyalGravity.FIRST : press ? 12 : RoyalGravity.HOLD + 5;
                    mesh.gravity(g, sequence, warning ? 0 : 1, warning ? duration + t : t, duration, compact, level);
                    check(
                        mesh.size % 3 == 0
                            && mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT),
                        "gravity draw budget");
                    check(press || !warning || mesh.solid > 0, "lost capture warning");
                    if (press) check(mesh.solid == 0, "slam must not paint a second danger footprint");
                    if (level == 2) check(mesh.size == mesh.solid, "minimal particles must keep only the warning");
                    if (t >= (press ? 10 : RoyalGravity.HOLD + 4) || press && t <= 0)
                        check(mesh.size == 0, "expired pressure");
                    for (int j = mesh.solid; j < mesh.size; j++) {
                        check(
                            Double.isFinite(mesh.x[j] + mesh.y[j] + mesh.z[j]) && mesh.alpha[j] >= 0
                                && mesh.alpha[j] <= 1,
                            "invalid leaf vertex");
                        max = Math.max(max, mesh.y[j] - g.y);
                    }
                }
                if (level < 2) check(press ? max > .1 && max < 1 : max > 2, "lift and dust silhouettes");
            }
        }
    }

    private static void verifyContact(Style style, CombatGeometry g) {
        int skill = style == Style.HIVE ? HiveClock.SPORE : 1;
        BossFieldMesh near = new BossFieldMesh((x, y, z) -> y);
        BossFieldMesh far = new BossFieldMesh((x, y, z) -> y);
        far.eye(g.x + 22, g.y + 1.6, g.z);
        near.eye(g.x, g.y + 1.6, g.z);
        double prior = g.radius;
        for (int tick = 0; tick <= 40; tick++) {
            near.build(style, g, skill, 0, tick, 40, false, 0);
            double r = sealRadius(near, g);
            check(r < prior, "landing mark must converge until contact");
            prior = r;
            int[] lit = new int[4];
            checkField(near, style, g, false);
            for (int i = near.fill; i < near.solid; i++) {
                double dx = near.x[i] - g.x, dz = near.z[i] - g.z;
                if (near.rgb[i] != style.light || Math.hypot(dx, dz) < g.radius - .001) continue;
                // Count every copy of each vertex. Rotate the quadrant division away from axis vertices.
                double angle = Math.atan2(dz, dx) + Math.PI * 2 + .01;
                lit[(int) (angle * 2 / Math.PI) % 4]++;
            }
            for (int i = 1; i < 4; i++) check(lit[i] == lit[0], "one-sided countdown");
            check(lit[0] == 3 * (tick * 12 / 40), "rim clock does not match remaining time");
        }
        far.build(style, g, skill, 1, 0, 12, false, 0);
        check(near.solid == far.solid, "footprint changed at impact");
        // On contact the dark bevel narrows while the true perimeter remains fixed.
        for (int i = near.fill; i < near.solid; i++) {
            check(
                near.x[i] == far.x[i] && near.y[i] == far.y[i]
                    && near.z[i] == far.z[i]
                    && near.rgb[i] == far.rgb[i]
                    && near.alpha[i] == far.alpha[i],
                "landing mark jumped on contact");
        }
        for (int tick = 1; tick < 12; tick++) {
            near.build(style, g, skill, 1, tick, 12, false, 0);
            double r = sealRadius(near, g);
            check(r > prior, "spent mark must open after contact");
            prior = r;
        }
        near.build(style, g, skill, 1, 3, 12, false, 0);
        far.build(style, g, skill, 1, 3, 12, false, 0);
        boolean dimmed = false;
        for (int i = 0; i < near.size; i++) {
            if (i < near.solid) check(near.alpha[i] == far.alpha[i], "near-eye fade erased a locked footprint");
            else {
                check(near.alpha[i] <= far.alpha[i], "close ornament grew brighter");
                dimmed |= near.alpha[i] < far.alpha[i];
            }
        }
        check(dimmed, "close ornaments washed out the warning");
    }

    private static double sealRadius(BossFieldMesh mesh, CombatGeometry g) {
        double r = 0;
        for (int i = mesh.fill; i < mesh.solid; i++) {
            double d = Math.hypot(mesh.x[i] - g.x, mesh.z[i] - g.z);
            if (d < .68 * g.radius) r = Math.max(r, d);
        }
        return r;
    }
}
