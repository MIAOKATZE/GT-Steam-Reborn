// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.entity.Entity;

import org.joml.Matrix4d;
import org.joml.Vector3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** DO-01 uses the original three broken rings. Their centre is deliberately empty. */
@SideOnly(Side.CLIENT)
public final class CourtMotion {

    /** Follow the active shard, including BossPose's interpolation between two actions. */
    public static boolean socket(Entity entity, float partial, int skill, int blade, Vector3d point) {
        BossPose pose = BossPose.recent(entity, partial);
        if (pose == null) return false;
        String joint;
        switch (skill) {
            case CourtClock.BOLT -> {
                point.set(-10.06, 4.51, -4.46);
                joint = "meridian_stratum_2";
            }
            case CourtClock.BOUNCE -> {
                point.set(-6.28, 28.96, 14.44);
                joint = "fold_axis_stratum_1";
            }
            case CourtClock.CROSS -> {
                if (blade == 0) {
                    point.set(20.89, 20.82, 6.81);
                    joint = "meridian_stratum_0";
                } else {
                    point.set(-9.77, 40.95, -4.35);
                    joint = "meridian_stratum_1";
                }
            }
            default -> {
                point.set(1.21, 14.99, -11.88);
                joint = "horizon_stratum_2";
            }
        }
        Matrix4d frame = pose.observerJoint(joint);
        if (frame == null) return false;
        frame.transformPosition(point)
            .mul(.79)
            .rotateY(Math.toRadians(180 - pose.facing()));
        point.add(
            entity.lastTickPosX + partial * (entity.posX - entity.lastTickPosX),
            entity.lastTickPosY + partial * (entity.posY - entity.lastTickPosY) + 6,
            entity.lastTickPosZ + partial * (entity.posZ - entity.lastTickPosZ));
        return true;
    }

    private static final double[] WEIGHTS = { 0, .9, .57, .86, .97, .72, .91, .92, .95, .85, .88, .84, .68, .86, .78,
        .94 };
    private static final String[] RINGS = { "meridian", "horizon", "fold_axis" };
    private static final double[] SPIN = { .0069, -.0105, .013 };
    private final Map<String, double[]> axes = new HashMap<>();
    private final double[][] spokes = new double[9][];
    private double[][] channels;
    private RigAsset source;
    private double t, tick, form, flash, strength, roll, aperture;
    private int skill;
    private boolean authored, sampled;

    private static double ramp(double t, double a, double b) {
        return smooth((t - a) / (b - a));
    }

    private double span(double a, double b, double c, double d) {
        return ramp(t, a, b) * (1 - ramp(t, c, d));
    }

    void sample(String clip, int slot, double age, double stage, double now) {
        authored = "spawn".equals(clip) || clip.startsWith("death");
        skill = authored || CourtClock.end(slot) <= 0 ? 0 : slot;
        form = stage / 60;
        t = age;
        tick = skill == 0 ? now : skill == CourtClock.RIFT ? Math.min(t, 200) : t;
        sampled = false;
        flash = roll = aperture = 0;
        if (authored) {
            strength = "spawn".equals(clip) ? ramp(t, 0, 87) : 1 - ramp(t, 15, 129);
            return;
        }
        strength = .52 + .14 * Math.sin(.045 * tick);
        if (skill == 0) return;
        int end = CourtClock.end(skill);
        int first = CourtClock.contact(skill, 0);
        int last = Math.min(end - 24, CourtClock.through(skill, CourtClock.count(skill) - 1));
        double power = switch (skill) {
            case CourtClock.RIFT -> span(36, 182, 260, 295);
            case CourtClock.STASIS -> span(10, 48, 108, 135);
            default -> span(8, first, last, end - 8);
        };
        for (int i = 0; i < CourtClock.count(skill); i++) {
            int at = CourtClock.contact(skill, i);
            if (skill == CourtClock.RIFT && i > 0) {
                int lastPulse = CourtClock.through(skill, i);
                at = Math.min(
                    lastPulse,
                    at + Math.max(0, (int) ((t - at + 3) / CourtClock.RIFT_INTERVAL)) * CourtClock.RIFT_INTERVAL);
            }
            flash = Math.max(flash, span(at - 3, at, at + .5, at + 10));
        }
        // A radial cue moves each third of the rim, never the glow child or the empty centre.
        switch (skill) {
            case CourtClock.GATE -> aperture = -4.9 * span(24, 64, 66, 90);
            case CourtClock.SPIKES -> strength *= 1 - .68 * span(8, 31, 62, 97);
            case CourtClock.BOIL -> {
                aperture = -2.9 * span(8, 45, 49, 77);
                strength *= 1 - .79 * power;
                power *= .22;
            }
            case CourtClock.CROSS -> {
                roll = -.37 * span(12, 56, 59, 81) + .41 * span(93, 115, 120, 153);
                strength *= 1 - .68 * span(8, 31, 118, 159);
            }
            case CourtClock.SURGE -> aperture = -2.1 * span(21, 60, 62, 83) + 3.3 * span(67, 98, 99, 123)
                - 3.5 * span(108, 136, 139, 174);
            case CourtClock.RIFT -> {
                aperture = 3 * ramp(tick, 147, 200);
                strength *= 1 - .84 * span(70, 176, 260, 299);
                power *= .52;
            }
            case CourtClock.STASIS -> {
                strength *= 1 - .37 * span(30, 56, 118, 149);
                flash = Math.max(flash, span(44, 48, 49, 56));
                aperture = -5.2 * span(10, CourtClock.STOP, CourtClock.RESUME, 124)
                    + 2.1 * span(CourtClock.RESUME, 116, 117, 151);
            }
        }
        strength += power * .37 + flash * .5;
    }

    // The two authored layers share Euler axes. Accumulate their angles before constructing one YXZ
    // rotation, so a turn of the meridian never rotates a subsequent translation of a single shard.
    private void pose(RigAsset rig) {
        sampled = true;
        if (source != rig) {
            source = rig;
            axes.clear();
            for (int i = 0; i < spokes.length; i++) {
                String ring = RINGS[i / 3], shard = ring + "_stratum_" + i % 3;
                JsonArray center = rig.groups.get(ring)
                    .getAsJsonArray("pivot");
                JsonArray pivot = rig.groups.get(shard)
                    .getAsJsonArray("pivot");
                double[] c = spokes[i] = new double[9];
                double square = 0;
                for (int axis = 0; axis < 3; axis++) {
                    double d = pivot.get(axis)
                        .getAsDouble()
                        - center.get(axis)
                            .getAsDouble();
                    c[6 + axis] = d;
                    square += d * d;
                }
                double length = Math.max(.001, Math.sqrt(square));
                for (int axis = 6; axis < 9; axis++) c[axis] /= length;
                axes.put(shard, c);
            }
            for (String name : rig.groups.keySet()) if (!axes.containsKey(name)) axes.put(name, new double[6]);
            channels = axes.values()
                .toArray(new double[0][]);
        }
        for (double[] channel : channels) Arrays.fill(channel, 0, 6, 0);
        accumulate(rig, "idle", tick % 160, .86);
        if (skill > 0) {
            int duration = skill == CourtClock.RIFT ? 200
                : skill == CourtClock.STASIS ? 100 : CourtClock.end(skill) - 4;
            String action = CourtClock.clip(skill);
            accumulate(rig, action, rig.frames(action) * Math.min(1, tick / duration), WEIGHTS[skill]);
        }
        for (int k = 0; k < RINGS.length; k++) {
            double[] a = axes.get(RINGS[k]);
            if (a == null) continue;
            int sign = k == 1 ? -1 : 1;
            a[2 - k] += SPIN[k] * tick;
            switch (skill) {
                case 0 -> a[(k + 1) % 3] += sign * .21 * form;
                case CourtClock.GATE -> {
                    if (k == 1) a[0] += 1.41 * span(18, 64, 66, 106);
                    a[5] -= (k - 1) * 2.8 * span(19, 64, 65, 100);
                }
                case CourtClock.SPIKES -> {
                    a[0] -= sign * .96 * span(20, 54, 62, 96);
                    a[4] += (k - 1) * 1.8 * span(32, 55, 56, 64) + 2.6 * flash - 1.9 * span(21, 49, 53, 62);
                }
                case CourtClock.BOLT -> {
                    a[(3 - k) % 3] += sign * (1.44 * span(10, 56, 82, 119) - .63 * span(100, 119, 123, 143));
                    a[4] += sign * 2.45 * flash;
                }
                case CourtClock.FOLD -> {
                    if (k == 0) a[1] += 1.04 * span(12, 73, 77, 129);
                    a[0] -= .47 * span(42 + 4 * k, 61 + 6 * k, 72 + 6 * k, 105 + 6 * k);
                }
                case CourtClock.BOIL -> a[4] -= 1.7 * flash * (k - 1);
                case CourtClock.BOOK -> {
                    if (k == 2) a[1] -= .9 * span(23, 90, 95, 151);
                    else a[2] += sign * .81 * span(20, 90, 99, 156);
                }
                case CourtClock.FALL -> {
                    a[(4 - k) % 3] += (k - 1) * .51 * span(20, 55, 104, 141);
                    a[4] += 1.85 * span(9, 44, 48, 80) - (3.9 - .63 * k) * span(54, 80, 81, 104 + 6 * k);
                }
                case CourtClock.CROSS -> a[1] += (k - 1) * (.82 * roll - .39 * span(62, 88, 90, 115));
                case CourtClock.SURGE -> a[0] += (k == 0 ? 1.26 : -.45) * span(0, 18, 140, 180);
                case CourtClock.RIFT -> a[1] += sign * .68 * ramp(t, 28, 172);
                case CourtClock.STASIS -> a[2] += sign * .44 * ramp(t, 12, 58);
                case CourtClock.RAIN -> {
                    a[4] += (k - 1) * 2.75 * span(27, 57, 91, 125) + 1.41 * rainLift(k);
                    a[1] += sign * (.44 * span(46, 58, 62, 73) - .59 * span(70, 80, 85, 101));
                }
                case CourtClock.WEIGHT -> {
                    a[0] += (k == 0 ? 1.47 : -.28) * span(8, 36, 44, 74);
                    a[4] -= (2.2 + .95 * k) * span(9 + 4 * k, 40, 44, 74);
                }
                case CourtClock.BOUNCE -> {
                    a[4] += (k == 2 ? 2.4 : -.9) * span(12, 31, 33, 49) - sign * 1.12 * flash;
                    a[2] += sign * .76 * flash;
                    a[0] += sign
                        * (.53 * span(60, 79, 83, 94) - .47 * span(83, 102, 105, 118) + .35 * span(105, 123, 127, 144));
                }
                case CourtClock.TIDE -> {
                    a[1] += (k - 1) * .97 * span(15, 50, 100, 147);
                    a[0] += .58 * span(17, 47, 48, 63) - .91 * span(49, 69, 96, 138);
                }
            }
        }
        // Offsets are in the rotating parent frame. The last three values hold the cached unit spoke.
        if (aperture != 0)
            for (double[] c : spokes) for (int axis = 0; axis < 3; axis++) c[3 + axis] += aperture * c[6 + axis];
    }

    private void accumulate(RigAsset rig, String clip, double time, double weight) {
        JsonObject layer = rig.rig.getAsJsonObject("animations")
            .getAsJsonObject(clip);
        if (layer == null) return;
        JsonArray tracks = layer.getAsJsonArray("tracks");
        for (int i = 0; i < tracks.size(); i++) {
            JsonObject track = tracks.get(i)
                .getAsJsonObject();
            double[] c = axes.get(RigAsset.text(track, "group", ""));
            if (c == null) continue;
            String axis = RigAsset.text(track, "axis", "+Y");
            int index = "XYZ".indexOf(axis.charAt(axis.length() - 1));
            if (index < 0) continue;
            double v = weight * RigAsset.sample(track.getAsJsonArray("keys"), time, false);
            if (axis.startsWith("-")) v = -v;
            switch (RigAsset.text(track, "channel", "")) {
                case "rotate" -> c[index] += Math.toRadians(v);
                case "translate" -> c[index + 3] += v;
            }
        }
    }

    void apply(RigAsset rig, String name, String clip, double time, Matrix4d out, double hurt) {
        if (name.equals("root")) {
            JsonElement ring = rig.groups.get("meridian");
            if (ring != null) {
                JsonArray p = ring.getAsJsonObject()
                    .getAsJsonArray("pivot");
                out.rotateZ(roll)
                    .translate(
                        -p.get(0)
                            .getAsDouble(),
                        -p.get(1)
                            .getAsDouble(),
                        -p.get(2)
                            .getAsDouble());
            }
        }
        if (authored) {
            rig.transform(out, name, clip, time);
            return;
        }
        if (!sampled || source != rig) pose(rig);
        double[] c = axes.get(name);
        if (c != null) out.translate(c[3], c[4], c[5])
            .rotateYXZ(c[1], c[0], c[2]);
    }

    private double rainLift(int k) {
        int delay = 5 * k;
        return span(38 + delay, 58 + delay, 59 + delay, 67 + delay)
            + span(61 + delay, 80 + delay, 81 + delay, 89 + delay);
    }

    float light(String name) {
        if (authored) return (float) strength;
        int k = name.startsWith("meridian") ? 0 : name.startsWith("horizon") ? 1 : 2;
        // Leave the other rims in half-light while one carries its own beat of the cast.
        double charge = switch (skill) {
            case CourtClock.BOLT, CourtClock.CROSS, CourtClock.SURGE, CourtClock.RIFT -> {
                int beat = CourtClock.contact(skill, k);
                yield span(beat - 20, beat, beat + 1, beat + 11);
            }
            case CourtClock.RAIN -> rainLift(k);
            case CourtClock.WEIGHT -> span(15 - 5 * k, 39 - 5 * k, 40 - 5 * k, 48 - 5 * k);
            default -> 0;
        };
        return (float) Math.min(1.4, Math.max(.08, strength + .11 * Math.cos(.084 * tick + k * 2.094) + .39 * charge));
    }
}
