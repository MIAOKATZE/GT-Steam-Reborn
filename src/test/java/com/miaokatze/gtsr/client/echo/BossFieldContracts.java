// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.ContractSupport.check;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalSilence;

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
        for (Style style : Style.values()) for (int skill = 1; skill <= 10; skill++)
            for (CombatGeometry g : footprints) for (int step = 0; step < 8; step++) {
                boolean compact = (step & 1) != 0;
                int stage = step / 4, age = step % 4 < 2 ? 1 : 38;
                mesh.build(style, g, skill, stage, age, 40, compact, 3, 4);
                boolean throne = style == Style.ROYAL && skill == 8
                    && (g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING
                        || g.shape == CombatGeometry.CIRCLE);
                if (throne) check(
                    mesh.fill == 0 && mesh.solid == mesh.size
                        && mesh.size % 3 == 0
                        && (mesh.size == 0) == (g.inner > 0 || stage == 1 && age >= 2),
                    "throne must leave only a brief floor rim");
                else if (style == Style.ROYAL && skill == 1
                    && (g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING))
                    check(
                        mesh.fill == 0 && mesh.solid == mesh.size && (mesh.size == 0) == (stage == 1 && age >= 3),
                        "crush must retire the dark seams at contact");
                else if (style == Style.ROYAL && skill == 2
                    && (g.shape == CombatGeometry.RING || g.shape == CombatGeometry.CIRCLE))
                    check(
                        mesh.fill == 0 && mesh.solid == mesh.size && (mesh.size == 0) == (stage == 1 && age >= 4),
                        "silence must leave only one low dust cut");
                else if (style == Style.ROYAL && skill == 3 && g.shape == CombatGeometry.POINT)
                    check(mesh.fill == 0 && mesh.solid == mesh.size && mesh.size > 0, "meteor shadow or crater");
                else if (style == Style.ROYAL && skill == 4
                    && (g.shape == CombatGeometry.CIRCLE || g.shape == CombatGeometry.RING))
                    check(
                        mesh.fill == 0 && mesh.solid == mesh.size && (mesh.size == 0) == (stage == 1 && age >= 5),
                        "domain marks left their closing beat");
                else if (style == Style.ROYAL && skill == 5
                    && (g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING))
                    check(mesh.fill == 0 && (mesh.solid > 0) == (stage == 0), "traction painted a spent warning");
                else if (style == Style.ROYAL && skill == 10
                    && g.shape != CombatGeometry.CONE
                    && g.shape != CombatGeometry.CIRCLE)
                    check(
                        mesh.fill == 0 && mesh.solid == mesh.size && (mesh.size == 0) == (stage == 1 && age >= 5),
                        "verdict left a false hazard");
                else if (style == Style.ROYAL && skill == 9
                    && (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN))
                    check(
                        mesh.fill == 0 && mesh.solid == mesh.size && (mesh.size == 0) == (stage == 1 && age >= 3),
                        "edict wall lingered");
                else if (style == Style.ROYAL && skill == 7
                    && (g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING))
                    check(
                        mesh.fill == 0 && mesh.solid == mesh.size && (mesh.size == 0) == (stage == 1 && age >= 6),
                        "crown scuff outlived the passing tooth");
                else if (style == Style.ROYAL && skill == 6
                    && (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN))
                    check(
                        mesh.fill == 0 && mesh.solid == mesh.size && (mesh.size == 0) == (stage == 1 && age >= 8),
                        "seal cut outlived its imprint");
                else check(
                    mesh.fill > 0 && mesh.fill % 6 == 0
                        && mesh.solid > mesh.fill
                        && mesh.solid % 3 == 0
                        && mesh.size > mesh.solid
                        && mesh.size % 3 == 0,
                    "missing floor or cast triangles");
                check(
                    mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT),
                    "excessive boss vertex budget");
                boolean domain = style == Style.ROYAL && skill == 4 && g.shape == CombatGeometry.CIRCLE;
                for (int i = 0; i < mesh.size; i++) {
                    if (!Double.isFinite(mesh.x[i] + mesh.y[i] + mesh.z[i]) || !Float.isFinite(mesh.alpha[i])
                        || mesh.alpha[i] < 0
                        || mesh.alpha[i] > 1) throw new AssertionError("nonfinite or invalid boss vertex");
                    if (i >= mesh.solid) continue;
                    if ((i < mesh.fill) != (mesh.rgb[i] == style.base))
                        throw new AssertionError("floor material overlaps a boundary or misses warning triangles");
                    double x = mesh.x[i], z = mesh.z[i];
                    if (domain) {
                        double dx = Math.max(0, Math.abs(x - g.x) - 3), dz = Math.max(0, Math.abs(z - g.z) - 4);
                        if (dx * dx + dz * dz > 9.000001) throw new AssertionError("outside body perimeter");
                    } else {
                        // Probe a tiny step toward an interior point to allow floating-point boundary error.
                        double u = g.x, v = g.z;
                        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN
                            || g.shape == CombatGeometry.CONE) {
                            u += (g.tx - g.x) * .5;
                            v += (g.tz - g.z) * .5;
                        }
                        if (!g.contains(x + (u - x) * 1e-7, g.y, z + (v - z) * 1e-7))
                            throw new AssertionError("outside locked geometry " + g.shape);
                    }
                    if (g.inner > 0) {
                        int j = i % 3 == 2 ? i - 2 : i + 1;
                        double dx = (x + mesh.x[j]) / 2 - g.x, dz = (z + mesh.z[j]) / 2 - g.z;
                        if (Math.hypot(dx, dz) < g.inner - 1e-6) throw new AssertionError("tinted inner refuge");
                    }
                }
            }
        verifySquad(mesh, footprints);
        for (Style style : Style.values()) verifyContact(style, footprints[4]);
        verifyThrone(mesh);
        verifyCrush(mesh);
        verifySilence(mesh);
        verifyMeteor(mesh);
        verifyGravity(mesh);
        verifyRoyalRelease(mesh, new CombatGeometry(CombatGeometry.POINT, -12, 84, 6, 0, 0, 9, 0));
        verifyRoyalWall();
        verifyRoyalGlare(mesh);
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
        mesh.build(Style.MIRROR, footprints[4], 7, 0, 12, 29, false, 2, 2);
        int rewind = mesh.size;
        mesh.build(Style.MIRROR, footprints[4], 8, 0, 12, 29, false, 2, 2);
        check(mesh.size > rewind, "forecast missing its second cut");
        verifyMirror(mesh, footprints[4]);
        verifyCourt(mesh);
        mesh.build(Style.MIRROR, footprints[2], 2, 1, 12, 12, false, 2, 2);
        check(mesh.size == 0 && mesh.fill == 0 && mesh.solid == 0, "impact lingers beyond its server duration");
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
                mesh.build(
                    Style.COURT,
                    area,
                    fold,
                    warning ? 0 : 1,
                    age,
                    warning ? start : CourtClock.end(fold) - start,
                    compact,
                    0,
                    0,
                    32,
                    1);
                check(mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT), "fold budget");
                boolean visible = false;
                for (int i = 0; i < mesh.solid; i++) {
                    visible |= mesh.alpha[i] > .05;
                    check(
                        Math.abs(mesh.x[i]) <= 7.00001 && mesh.z[i] >= z - .00001 && mesh.z[i] <= area.tz + .00001,
                        "fold edge outside moving strike");
                }
                check(visible, "moving fold lost its warning");
            }
            for (int zone = 2; zone <= 3; zone++) {
                check(!BossFieldMesh.courtLead(8, zone, 79.5), "verdict axis preceded exterior");
                check(BossFieldMesh.courtLead(8, zone, 80), "one verdict axis lagged a beat");
                check(CourtClock.freeze(8, zone) == 94, "wrong verdict freeze");
            }
        }
    }

    private static void verifyMirror(BossFieldMesh mesh, CombatGeometry step) {
        CombatGeometry eye = new CombatGeometry(CombatGeometry.CONE, 0, 84, 0, 1, 0, 44, 0);
        for (boolean compact : new boolean[] { true, false }) {
            mesh.build(Style.MIRROR, eye, 6, 0, 49, 54, compact, 0, 0);
            mesh.focusMirror(0, 5, !ObserverClock.facing(-1, 0, 90));
            int open = mesh.size;
            boolean pupil = false;
            for (int i = mesh.solid; i < open; i++) pupil |= mesh.rgb[i] == 0xC95642;
            check(pupil, "dangerous gaze has no pupil");
            mesh.focusMirror(0, 5, !ObserverClock.facing(-1, 0, -90));
            check(mesh.size < open && mesh.size > mesh.solid, "turning away did not close the eye");
            for (int i = 0; i < mesh.size; i++)
                check(mesh.rgb[i] != 0xC95642 && mesh.rgb[i] != Style.MIRROR.light, "averted gaze still armed");
            for (int beat = 0; beat < ObserverClock.count(7, 4); beat++) {
                int contact = ObserverClock.contact(7, beat), duration = contact - ObserverClock.lock(7, beat);
                int previous = ObserverClock.contact(7, beat - 1);
                double last = Double.MAX_VALUE;
                for (int age = 0; age <= duration; age++) {
                    mesh.build(Style.MIRROR, step, 7, 0, age, duration, compact, 0, 0, 32 + beat, 1);
                    mesh.focusMirror(beat, duration - age, false);
                    check(mesh.size - mesh.solid == 12 + 3 * (beat + 1), "recorded step count changed");
                    int i = mesh.solid + 2;
                    check(
                        (mesh.rgb[i] == Style.MIRROR.light) == (contact - duration + age >= previous),
                        "two recorded steps competed for focus");
                    double distance = Math.hypot(mesh.x[i] - step.x, mesh.z[i] - step.z);
                    check(distance < last, "split failed to close on the sampled footprint");
                    last = distance;
                }
                mesh.build(Style.MIRROR, step, 7, 1, 3, ObserverClock.AFTER, compact, 0, 0, 32 + beat, 1);
                mesh.focusMirror(beat, ObserverClock.AFTER - 3, false);
                for (int i = 0; i < mesh.size; i++) {
                    if (i < mesh.solid) check(mesh.alpha[i] == 0, "spent step still paints a hazard");
                    else check(
                        mesh.rgb[i] != Style.MIRROR.light
                            && Math.hypot(mesh.x[i] - step.x, mesh.z[i] - step.z) < step.radius * .25,
                        "spent crack obscures the next footprint");
                }
            }
        }
    }

    private static void verifyHive(BossFieldMesh mesh) {
        CombatGeometry axis = new CombatGeometry(CombatGeometry.LINE, -45, 84, 0, 45, 0, 3, 0);
        mesh.eye(0, 90, -22);
        for (boolean compact : new boolean[] { true, false }) {
            // Enlarging a warning must not turn a single wax seed into an opaque, screen-wide pennant.
            CombatGeometry outer = new CombatGeometry(CombatGeometry.RING, 0, 84, 0, 0, 0, 32, 12);
            for (int skill = 1; skill <= HiveClock.CHORUS; skill++) {
                for (int frame : new int[] { 0, 38, 41, 48 }) {
                    boolean warned = frame < 40;
                    mesh.build(
                        Style.HIVE,
                        outer,
                        skill,
                        warned ? 0 : 1,
                        warned ? frame : frame - 40,
                        warned ? 40 : 12,
                        compact,
                        0,
                        0,
                        32 + HiveClock.FINAL,
                        0);
                    check(mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT), "wax budget");
                    for (int i = mesh.solid; i < mesh.size; i++) {
                        int j = i % 3 == 2 ? i - 2 : i + 1;
                        check(Math.hypot(mesh.x[i] - mesh.x[j], mesh.z[i] - mesh.z[j]) < 3, "oversized hive cell");
                    }
                }
            }
            for (int slot : new int[] { 1, 2, 4, 5 }) {
                int color = CombatEffectsClient.hiveTint(slot);
                for (int prior = 1; prior < slot; prior++)
                    check(CombatEffectsClient.hiveTint(prior) != color, "two singers share a color");
                mesh.build(Style.HIVE, axis, HiveClock.CHORUS, 0, 13, HiveClock.LEAD, compact, 0, 0, 32 + slot, 0);
                check(mesh.rgb[mesh.fill] == color, "answer renumbered after a broken voice");
                int floor = mesh.size;
                mesh.singer(-5, 86, 9, slot);
                check(mesh.size == floor + 6 + 3 * slot && mesh.rgb[floor] == color, "wrong worker barbs");
                check(mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT), "worker budget");
                for (int i = 0; i < floor; i++) check(Math.abs(mesh.z[i]) <= 3.00001, "worker moved locked ray");
                for (int i = floor; i < mesh.size; i++) check(mesh.z[i] > 8, "worker pointer left its singer");
            }
            for (int side : new int[] { -1, 1 }) {
                CombatGeometry silk = new CombatGeometry(
                    CombatGeometry.LINE,
                    -45,
                    84,
                    side * 14.5,
                    45,
                    side * 14.5,
                    13,
                    0);
                mesh.build(Style.HIVE, silk, 9, 0, 18, 20, compact, 0, 0);
                for (int i = 0; i < mesh.size; i++) check(mesh.z[i] * side >= 1.5 - 1e-6, "silk covered passage");
            }
            CombatGeometry egg = new CombatGeometry(CombatGeometry.POINT, 0, 84, 0, 0, 0, 6, 2);
            mesh.build(Style.HIVE, egg, 7, 0, 41, 50, compact, 0, 0);
            check(mesh.size > 0, "visible egg footprint");
            for (int i = 0; i < mesh.size; i++)
                check(Math.hypot(mesh.x[i], mesh.z[i]) >= 2 - 1e-6, "pod covered refuge");
            BossFieldMesh bridge = new BossFieldMesh((x, y, z) -> x < 0 ? y : z < 0 ? y + 2 : y - 4);
            bridge.build(Style.HIVE, axis, 4, 0, 29, 40, compact, 0, 0);
            boolean visible = false;
            for (int i = 0; i < bridge.size; i += 3) {
                boolean drawn = bridge.alpha[i] + bridge.alpha[i + 1] + bridge.alpha[i + 2] > 0;
                visible |= drawn;
                if (drawn) for (int j = i; j < i + 3; j++) check(bridge.x[j] < 0, "membrane crossed floors");
            }
            check(visible, "missing supported side of bridge");
        }
        CombatGeometry hit = new CombatGeometry(CombatGeometry.CIRCLE, 0, 91, 0, 0, 0, 2, 0);
        float prior = 0;
        for (int step = 0; step <= 16; step++) {
            mesh.eye(step * .25, 91, 0);
            mesh.spore(hit, 2, false);
            check(mesh.solid == 0 && mesh.size == 36 && mesh.alpha[2] >= prior, "spore bloom opacity");
            check(step > 2 || mesh.alpha[2] == 0, "burst blocked reticle");
            for (int i = 0; i < mesh.size; i++) check(mesh.y[i] >= hit.y, "burst moved to a lower floor");
            prior = mesh.alpha[2];
        }
        check(prior > .6, "no burst at actual collision");
    }

    private static void verifyRoyalGlare(BossFieldMesh mesh) {
        CombatGeometry disk = new CombatGeometry(CombatGeometry.POINT, 0, 84, 0, 0, 0, 3.25, 0);
        CombatGeometry cut = new CombatGeometry(CombatGeometry.LINE, -32, 84, 0, 32, 0, 1.55, 0);
        for (boolean compact : new boolean[] { false, true }) {
            mesh.build(Style.ROYAL, cut, 6, 1, 1, 12, compact, 3, 3, 0, 1);
            int firstCut = mesh.size;
            mesh.build(Style.ROYAL, cut, 6, 1, 1, 12, compact, 3, 3, 4, 1);
            check(mesh.size == firstCut + 6, "second seal lacks the first cut at its crossing");
            mesh.build(Style.ROYAL, disk, 7, 0, 6, 16, compact, 3, 3, 5, 1);
            double tooth = mesh.z[mesh.size - 1];
            mesh.build(Style.ROYAL, disk, 7, 0, 6, 16, compact, 3, 3, 5, 4);
            check(tooth > 0 && Math.abs(tooth + mesh.z[mesh.size - 1]) < 1e-6, "crown failed to reverse");
            for (int direction = 1; direction <= 5; direction++) {
                mesh.eye(12, 85.62, 0);
                mesh.build(Style.ROYAL, disk, 5, 0, 3, 14, compact, 3, 3);
                int first = mesh.size;
                mesh.traction(direction, 2);
                check(mesh.size == first + 18 && mesh.alpha[first] == 1, "distant pull arrow lost");
                float[] far = mesh.alpha.clone();
                mesh.eye(0, 85.62, 0);
                mesh.build(Style.ROYAL, disk, 5, 0, 3, 14, compact, 3, 3);
                mesh.traction(direction, 2);
                for (int i = 0; i < mesh.solid; i++) check(mesh.alpha[i] == far[i], "pull footprint dimmed");
                check(mesh.size > first && mesh.alpha[first] < .5F, "close pull obscures the eye or lost direction");
                for (int tip = first; tip < mesh.size; tip += 6) for (int i = tip; i < tip + 6; i++)
                    check(Math.abs(mesh.alpha[i] - far[i] * mesh.alpha[tip]) < 1e-6, "split arrow fade");
            }
            for (int beat = 0; beat <= 4; beat++) {
                boolean lane = beat < 3;
                double x = beat == 0 ? -8 : beat == 1 ? 8 : 0;
                CombatGeometry zone = lane ? new CombatGeometry(CombatGeometry.LINE, x, 84, 8, x, 20, 3, 0)
                    : new CombatGeometry(CombatGeometry.POINT, x, 84, 14, 0, 0, beat == 3 ? 7 : 9, 0);
                for (int stage = 0; stage <= 1; stage++) {
                    int duration = stage == 1 ? 12 : lane ? 52 : beat == 3 ? 54 : 90;
                    mesh.build(Style.ROYAL, zone, 10, stage, 1, duration, compact, 3, 3, beat * 4, 1);
                    int edges = 0;
                    for (int i = 0; i < mesh.size; i++) {
                        double dx = mesh.x[i] - x, dz = mesh.z[i] - 14;
                        check(
                            lane ? Math.abs(dx) <= 3.00001 && Math.abs(dz) <= 6.00001
                                : Math.hypot(dx, dz) <= zone.radius + 1e-5,
                            "verdict outside collision footprint");
                        if (Math.abs(dx + zone.radius) < 1e-5) edges |= 1;
                        if (Math.abs(dx - zone.radius) < 1e-5) edges |= 2;
                        if (Math.abs(dz + (lane ? 6 : zone.radius)) < 1e-5) edges |= 4;
                        if (Math.abs(dz - (lane ? 6 : zone.radius)) < 1e-5) edges |= 8;
                    }
                    check(edges == 15, "missing verdict perimeter " + beat + "/" + stage);
                }
            }
            for (int slot = 0; slot < 2; slot++) {
                double z = slot == 0 ? -19.1 : 19.1;
                CombatGeometry wall = new CombatGeometry(CombatGeometry.LINE, -38, 84, z, 38, z, 18, 0);
                mesh.build(Style.ROYAL, wall, 9, 0, 13.9, 14, compact, 3, 3, slot, 1);
                for (int i = 0; i < mesh.size; i++) {
                    check(Math.abs(mesh.z[i]) >= 1.10 - 1e-6 && mesh.y[i] <= 84.3, "edict covered aisle");
                }
                check(Math.abs(mesh.z[mesh.size - 1]) < 1.3, "edict closed away from aisle");
            }
        }
    }

    private static void verifyRoyalWall() {
        // A westward edict samples the sealed door at x=9 in both detail modes.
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
        for (boolean compact : new boolean[] { false, true }) for (Style style : Style.values()) {
            raised[0] = 0;
            mesh.build(style, lane, 9, 0, 3, 14, compact, 3, 3);
            boolean royal = style == Style.ROYAL, wall = false, terrace = false;
            boolean rejectsWalls = royal || style == Style.FOUNDRY || style == Style.MIRROR;
            int end = royal ? (compact ? 16 : 32) * 18 : mesh.fill;
            for (int i = 0; i < end; i++) {
                if (royal && i % 18 >= 6) continue;
                int bx = (int) Math.floor(mesh.x[i]);
                wall |= bx == 9;
                terrace |= bx == -39;
                int lift = bx == 4 ? 1 : bx == -39 || !rejectsWalls && (bx == 9 || bx == -58) ? 2 : 0;
                check(Math.abs(mesh.y[i] - lane.y - lift - (royal ? .027 : .105)) < 1e-6, "wall or V3 terrace height");
            }
            check(wall && terrace && (raised[0] > 0) == rejectsWalls, "wrong projection probe scope");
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
                mesh.build(Style.ROYAL, g, 8, 0, tick, duration, compact, 3, 3);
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
                mesh.build(Style.ROYAL, g, 8, 1, tick, RoyalGravity.HOLD + 5, compact, 3, 3);
                check(mesh.size == (tick == 2 ? 0 : count), "throne impact duration");
                for (int i = 0; i < mesh.size; i++)
                    check(mesh.alpha[i] == before[i] * (1 - tick * .5), "throne contact opacity");
                check(mesh.releaseFloor(0) == mesh.size, "previous throne beat outlived its lock");
            }
        }
    }

    private static void verifyMeteor(BossFieldMesh mesh) {
        CombatGeometry g = new CombatGeometry(CombatGeometry.POINT, 0, 84, 0, 0, 0, 8, 0);
        mesh.eye(-15, 86, 0);
        for (boolean compact : new boolean[] { false, true }) {
            double last = 0;
            for (int tick = 0; tick <= EntitySilentKing.METEOR_IMPACT_TICKS; tick++) {
                int update = Math.min(tick / 5 * 5, EntitySilentKing.METEOR_TRACKING_TICKS);
                mesh.build(
                    Style.ROYAL,
                    g,
                    3,
                    0,
                    tick - update,
                    EntitySilentKing.METEOR_IMPACT_TICKS - update,
                    compact,
                    0,
                    0);
                double radius = Math.hypot(mesh.x[2], mesh.z[2]);
                check(radius >= last && radius <= 8, "a tracker update reset the meteor shadow");
                last = radius;
                mesh.meteorFlight(tick, 0);
                check(
                    mesh.size >= mesh.solid + 24
                        && mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT),
                    "meteor draw budget");
                int sides = compact ? 6 : 10;
                int wake = tick > EntitySilentKing.METEOR_WARNING_TICKS ? sides * 3 : 0;
                int shell = wake + sides * 21 + (compact ? 0 : 6);
                check(
                    mesh.shellStart == mesh.solid + wake && mesh.shellEnd == mesh.solid + shell,
                    "depth writes included the wake, floor or loose chips");
                for (int point = mesh.shellStart; point < mesh.shellEnd; point++)
                    check(mesh.alpha[point] == 1, "translucent meteor fragment wrote depth");
                if (tick <= EntitySilentKing.METEOR_TRACKING_TICKS)
                    check(mesh.size == mesh.solid + shell, "loose chips appeared before the lock");
                double bottom = Double.POSITIVE_INFINITY;
                for (int point = mesh.solid; point < mesh.solid + shell; point++) {
                    bottom = Math.min(bottom, mesh.y[point]);
                    check(Math.hypot(mesh.x[point], mesh.z[point]) < 4, "stone or wake left the strike core");
                }
                check(
                    Math.abs(bottom - 84 - RoyalSkillVisual.meteorHeight(tick)) < 1e-6,
                    "stone lost its ground clock");
                mesh.eye(6, bottom + 2.3, 0);
                mesh.size = mesh.solid;
                mesh.meteorFlight(tick, 2);
                check(
                    mesh.size > mesh.solid && mesh.shellStart == 0 && mesh.shellEnd == 0,
                    "near-eye shell wrote depth or vanished");
                mesh.eye(0, bottom + 2.3, 0);
                mesh.size = mesh.solid;
                mesh.meteorFlight(tick, 2);
                check(mesh.size == mesh.solid, "stone obscured a player directly inside the impact");
                mesh.eye(-15, 86, 0);
            }
            check(last > 7, "meteor missed the court");
            mesh.build(Style.ROYAL, g, 3, 0, 60, 84, compact, 0, 0);
            mesh.meteorFlight(60, 0);
            check(mesh.shellEnd > mesh.shellStart, "no opaque shell above overlapping slash");
            CombatGeometry cut = new CombatGeometry(CombatGeometry.LINE, -21, 84, 0, 21, 0, 2.65, 0);
            mesh.build(Style.ROYAL, cut, 6, 0, 0, 20, compact, 0, 0);
            check(mesh.shellStart == 0 && mesh.shellEnd == 0, "slash inherited meteor depth writes");
        }
    }

    private static void verifySilence(BossFieldMesh mesh) {
        for (boolean compact : new boolean[] { false, true }) for (int beat = 0; beat <= 1; beat++) {
            CombatGeometry g = new CombatGeometry(
                beat == 0 ? CombatGeometry.RING : CombatGeometry.CIRCLE,
                0,
                84,
                0,
                0,
                0,
                beat == 0 ? 25 : 11,
                beat == 0 ? 9 : 0);
            int duration = beat == 0 ? RoyalSilence.FIRST : RoyalSilence.REPRISE;
            for (int tick = 0; tick <= duration + 4; tick++) {
                boolean warning = tick <= duration;
                mesh.build(
                    Style.ROYAL,
                    g,
                    2,
                    warning ? 0 : 1,
                    warning ? tick : tick - duration,
                    warning ? duration : 12,
                    compact,
                    0,
                    0);
                double high = 0, min = g.radius, max = 0;
                check(mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT), "silence budget");
                for (int i = 0; i < mesh.size; i++) {
                    double r = Math.hypot(mesh.x[i], mesh.z[i]);
                    high = Math.max(high, mesh.y[i] - g.y);
                    min = Math.min(min, r);
                    max = Math.max(max, r);
                    if (!warning) check(mesh.x[i] == mesh.x[0], "second dust front");
                }
                check(min >= g.inner - 1e-6 && max <= g.radius + 1e-6, "silence left its lock");
                if (warning) {
                    double tone = 1 - RoyalSilence.hush(tick + RoyalSilence.LISTEN - duration);
                    check(Math.abs(g.radius - max) < 1e-6 && min < g.inner + .2, "silence edge moved");
                    check(high >= .044 + .18 * tone && high <= .046 + .44 * tone, "waveform did not go flat");
                } else check(high < .3 && (mesh.size == 0) == (tick == duration + 4), "lingering silence");
            }
        }
    }

    private static void verifyCrush(BossFieldMesh mesh) {
        mesh.eye(0, 85.62, 0);
        for (boolean compact : new boolean[] { false, true }) for (int level = 0; level <= 2; level++) {
            for (int beat = 0; beat < 2; beat++) {
                CombatGeometry g = new CombatGeometry(
                    beat == 0 ? CombatGeometry.POINT : CombatGeometry.RING,
                    0,
                    84,
                    0,
                    0,
                    0,
                    beat == 0 ? 3.25 : 12,
                    beat == 0 ? 0 : 2.75);
                int lock = beat == 0 ? RoyalCrush.FIRST : RoyalCrush.REPRISE;
                int lastGold = 0;
                float darkness = 0;
                double lastTip = .49;
                for (int half = -2 * lock; half <= 2 * RoyalCrush.AFTER; half++) {
                    double t = half * .5;
                    boolean warning = t < 0;
                    mesh.crush(
                        g,
                        warning ? 0 : 1,
                        warning ? lock + t : t,
                        warning ? lock : RoyalCrush.AFTER,
                        compact,
                        level,
                        Math.PI);
                    check(
                        mesh.fill == 0 && mesh.size % 3 == 0
                            && mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT),
                        "crush budget");
                    check((mesh.solid > 0) == (t < 3), "wrong seam lifetime");
                    if (level == 2 || t <= -RoyalCrush.LOAD || t >= 10)
                        check(mesh.size == mesh.solid, "unwanted airborne debris");
                    if (level < 2 && (t == -4 || t == 3))
                        check(mesh.size > mesh.solid, "missing downstroke or flank bursts at eye height");
                    int gold = 0;
                    double tip = 0;
                    for (int i = 0; i < mesh.size; i++) {
                        double r = Math.hypot(mesh.x[i], mesh.z[i]);
                        int j = i % 3 == 2 ? i - 2 : i + 1;
                        double chord = Math.hypot(mesh.x[i] + mesh.x[j], mesh.z[i] + mesh.z[j]) * .5;
                        check(r <= g.radius + 1e-6 && Math.min(r, chord) >= g.inner - 1e-6, "crush crossed its lock");
                        check(
                            mesh.y[i] > g.y && mesh.y[i] <= g.y + 1.2 && mesh.alpha[i] >= 0 && mesh.alpha[i] <= 1,
                            "crush obscures the target");
                        if (mesh.rgb[i] == 0xFFD491) gold++;
                        if (i < mesh.solid) tip = Math.max(tip, mesh.y[i] - g.y);
                    }
                    if (warning) {
                        check(gold >= lastGold && mesh.alpha[0] >= darkness, "pressure ran backwards");
                        check(tip <= lastTip && (t > -RoyalCrush.LOAD || tip > .4), "pressure ticks rose or vanished");
                        lastTip = tip;
                        lastGold = gold;
                        darkness = mesh.alpha[0];
                    } else check(gold == 0, "spent countdown");
                }
                check(lastGold > 0 && darkness > .5 && lastTip < .07, "missing pressure or countdown");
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

    private static void verifyRoyalRelease(BossFieldMesh mesh, CombatGeometry g) {
        for (boolean compact : new boolean[] { false, true }) for (int tick = 0; tick <= 3; tick++) {
            // No additive pass may survive the radial mark.
            mesh.build(Style.ROYAL, g, 10, 1, tick + 1, 12, compact, 3, 3);
            int solid = mesh.solid, size = mesh.size;
            check(solid > mesh.fill && size == solid, "missing verdict or added glare");
            float[] before = mesh.alpha.clone();
            int first = mesh.releaseFloor(tick);
            check(first == (tick == 3 ? solid : 0) && mesh.size == size, "wrong royal release range");
            for (int i = first; i < solid; i++)
                check(Math.abs(mesh.alpha[i] - before[i] * (3 - tick) / 3) < 1e-6, "wrong royal floor opacity");
        }
    }

    private static void verifyContact(Style style, CombatGeometry g) {
        // Royal skill one uses the pressure floor. Exercise the shared seal with the next skill.
        int skill = style == Style.ROYAL ? 2 : 1;
        BossFieldMesh near = new BossFieldMesh((x, y, z) -> y);
        BossFieldMesh far = new BossFieldMesh((x, y, z) -> y);
        far.eye(g.x + 22, g.y + 1.6, g.z);
        near.eye(g.x, g.y + 1.6, g.z);
        double prior = g.radius;
        for (int tick = 0; tick <= 40; tick++) {
            near.build(style, g, skill, 0, tick, 40, false, 0, 0);
            double r = sealRadius(near, g);
            check(r < prior, "landing mark must converge until contact");
            prior = r;
            int[] lit = new int[4];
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
        far.build(style, g, skill, 1, 0, 12, false, 0, 0);
        check(near.solid == far.solid, "footprint changed at impact");
        for (int i = 0; i < near.solid; i++) {
            check(
                near.x[i] == far.x[i] && near.y[i] == far.y[i]
                    && near.z[i] == far.z[i]
                    && near.rgb[i] == far.rgb[i]
                    && near.alpha[i] == far.alpha[i],
                "landing mark jumped on contact");
        }
        for (int tick = 1; tick < 12; tick++) {
            near.build(style, g, skill, 1, tick, 12, false, 0, 0);
            double r = sealRadius(near, g);
            check(r > prior, "spent mark must open after contact");
            prior = r;
        }
        near.build(style, g, skill, 1, 3, 12, false, 0, 0);
        far.build(style, g, skill, 1, 3, 12, false, 0, 0);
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
