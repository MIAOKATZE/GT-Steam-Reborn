// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;

import com.github.bsideup.jabel.Desugar;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

/** Identical survival marks for the integrated server and a dedicated pair. Camera offsets never move the victim. */
final class TechniqueTakes {

    @Desugar
    private record Mark(String key, String code, int skill, int phase, int end, double x, double z, int yaw, int pitch,
        double[] eye, double[] look) {}

    @Desugar
    private record Strafe(String key, int from, int until, double distance) {}

    private static final Gson GSON = new Gson();
    private static final Mark[] ALL = {
        new Mark("F1", "dc-02", 1, 1, 110, -1.5, -11.7, -7, -26, point(-16, 5.7, -8), point(0, 5.2, -5)),
        new Mark("F3", "dc-02", 2, 1, 136, 0, -16, 0, -19, point(-19, 6.5, -9), point(0, 5.9, -10)),
        new Mark("F2", "dc-02", 3, 2, 1048, 0, -13, 0, -25, point(-20, 9, -13), point(0, 6, 0)),
        new Mark("F4", "dc-02", 4, 2, 125, 0, -7.8, 0, -24, point(-9, 7.8, -15), point(0, 4, -6.4)),
        new Mark("F5", "dc-02", 5, 3, 162, 0, -13, 0, -19, point(19, 13, -16), point(0, 5, -9)),
        new Mark("F6", "dc-02", 6, 3, 134, 0, -8, 0, -29, point(19, 14, -21), point(0, 4, 0)),
        new Mark("F7", "dc-02", 7, 3, 165, 0, -13, 0, -18, point(-14, 13, -17), point(0, 4, -8)),
        new Mark("F8", "dc-02", 8, 4, 166, 0, -13, 0, -18, point(-14, 15, -17), point(-1, 4, -7)),
        new Mark("F9", "dc-02", 9, 4, 160, 0, -17, 0, -16, point(-19, 19, -26), point(0, 4, -12)),
        new Mark("F10", "dc-02", 10, 4, 150, 0, -8, 0, -32, point(-16, 7, -12), point(0, 5.8, -6)),
        new Mark("F11", "dc-02", 11, 4, 202, 0, -19, 0, -32, point(19, 13, -16), point(0, 8.4, -9)),
        new Mark("H1", "dc-08", 1, 1, 138, 0, 15, 180, -24, point(-10, 8.5, 16), point(0, 7, 4)),
        new Mark("H2", "dc-08", 2, 1, 126, -2, 14, -172, -26, point(-15, 11.8, 15.2), point(-1, 6.4, 8.2)),
        new Mark("H3", "dc-08", 3, 1, 96, 0, 6, 180, -32, point(12, 6, 14), point(0, 5, 3)),
        new Mark("H5", "dc-08", 5, 2, 253, 0, 16, 180, -20, point(-10, 7, 15), point(0, 5.5, 6)),
        new Mark("H6", "dc-08", 6, 2, 160, 0, 9, 180, -25, point(-8, 13, 17), point(0, 4, 4)),
        new Mark("H8", "dc-08", 8, 2, 173, 0, 12, 180, -23, point(-14, 8.5, 18), point(0, 5, 6)),
        new Mark("H13", "dc-08", 13, 2, 159, 0, 14, 180, -14, point(-14, 7, 18), point(0, 4, 8)),
        new Mark("H4", "dc-08", 4, 3, 157, 0, 17, 180, -21, point(12, 10, 17), point(0, 5, 9)),
        new Mark("H7", "dc-08", 7, 3, 330, 0, 12, 180, -22, point(11, 8, 16), point(0, 4, 7)),
        new Mark("H9", "dc-08", 9, 3, 179, 0, 12, 180, -16, point(16, 12, 17), point(0, 4, 8)),
        new Mark("H14", "dc-08", 14, 3, 154, 0, 14, 180, -22, point(11, 11, 16), point(0, 5, 8)),
        new Mark("H10", "dc-08", 10, 4, 273, 0, 16, 180, -22, point(12, 9, 17), point(0, 5.7, 5)),
        new Mark("H11", "dc-08", 11, 4, 182, 0, 16, 180, -19, point(-13, 6, 17), point(0, 4, 8)),
        new Mark("H12", "dc-08", 12, 4, 192, 0, 17, 180, -21, point(11, 11, 15), point(0, 6.4, 6)),
        new Mark("K1", "dc-10", 1, 1, 98, -14, 0, -90, -13, point(-19, 5, -11), point(-8, 4, 0)),
        new Mark("K2", "dc-10", 2, 1, 120, -14, 0, -90, -13, point(-10, 8, 15), point(-8, 4, 0)),
        new Mark("K4", "dc-10", 4, 1, 105, -5.5, 0, -90, -40, point(-14, 5.2, -11), point(-7, 4, 0)),
        new Mark("K3", "dc-10", 8, 2, 168, -14, 2, -98, -12, point(-12, 5.1, 6.8), point(-10.4, 4.9, 0)),
        new Mark("K5", "dc-10", 5, 2, 174, -14, 0, -90, -20, point(-16, 9, 17), point(-11, 4.5, 0)),
        new Mark("K12", "dc-10", 12, 2, 209, -14, 0, -90, -14, point(-17, 9, 13), point(-9, 4, -1)),
        new Mark("K6", "dc-10", 7, 3, 170, -14, 0, -90, -14, point(-19, 8.8, -11), point(-9, 4, 0)),
        new Mark("K7", "dc-10", 6, 3, 204, -14, 0, -90, -16, point(-21, 7, 12), point(-10, 4, 0)),
        new Mark("K8", "dc-10", 3, 3, 206, -14, 0, -90, -18, point(-17, 6, -14), point(-10, 4.5, 0)),
        new Mark("K9", "dc-10", 9, 4, 385, -14, 0, -90, -12, point(-24, 9.8, 8), point(-8, 3.2, 0)),
        new Mark("K11", "dc-10", 10, 4, 309, -14, 0, -90, -16, point(-23, 8, 20), point(-9, 7.2, 0)),
        new Mark("M1", "do-02", 1, 1, 100, 5, 14, 180, -27, point(-9, 10, 18), point(5, 6, 7)),
        new Mark("M2", "do-02", 2, 1, 656, 5, 14, 180, -30, point(15, 9, 14), point(5, 8, 0)),
        new Mark("M4", "do-02", 4, 1, 116, 5, 16, 180, -28, point(11, 4.9, 22), point(5, 5.15, 12)),
        new Mark("M3", "do-02", 3, 2, 165, 5, 14, 180, -28, point(15, 7, 17), point(5, 6, 7)),
        new Mark("M5", "do-02", 5, 2, 128, 5, 14, 180, -27, point(-6, 6.5, 18), point(5, 5.5, 9)),
        new Mark("M6", "do-02", 6, 3, 144, 5, 14, 180, -28, point(19, 8.5, 15), point(5, 6, 8)),
        new Mark("M7", "do-02", 7, 3, 120, 5, 14, 180, -25, point(-8, 7, 18), point(5, 5.2, 9)),
        new Mark("M8", "do-02", 8, 4, 158, 5, 16, 180, -24, point(20, 15, 14), point(5, 6, 5)),
        new Mark("M9", "do-02", 9, 4, 376, 5, 14, 180, -30, point(-8, 10, 13), point(5, 7, 3)),
        new Mark("M10", "do-02", 10, 4, 186, 5, 12, 180, -27, point(-16, 18, 24), point(5, 8, 5)),
        new Mark("M11", "do-02", 11, 4, 148, 5, 14, 180, -26, point(17, 7, 18), point(5, 6, 9)),
        new Mark("C1", "do-01", 1, 1, 126, 0, 14, 180, -67, point(-17, 11, 21), point(0, 8, 10)),
        new Mark("C2", "do-01", 2, 1, 120, 0, 14, 180, -67, point(14, 9, 21), point(0, 7, 11)),
        new Mark("C12", "do-01", 12, 1, 149, 0, 14, 180, -67, point(16, 8, 20), point(0, 7, 11)),
        new Mark("C13", "do-01", 13, 1, 462, 0, 14, 180, -67, point(-10, 6.5, 20), point(0, 6, 12)),
        new Mark("C3", "do-01", 3, 2, 156, 0, 14, 180, -67, point(-19, 13, 18), point(0, 9, 10)),
        new Mark("C4", "do-01", 4, 2, 151, 0, 18, 180, -67, point(-28, 15.8, 21.8), point(-14, 23.75, 15.9)),
        new Mark("C14", "do-01", 14, 2, 184, 0, 14, 180, -67, point(19, 9, 19), point(0, 7, 11)),
        new Mark("C15", "do-01", 15, 2, 168, 0, 14, 180, -67, point(-21, 12, 20), point(0, 7, 9)),
        new Mark("C5", "do-01", 5, 3, 255, 0, 14, 180, -67, point(-3.5, 2.9, 16.6), point(0, 1.1, 14)),
        new Mark("C6", "do-01", 6, 3, 170, 12, 13, 139, -61, point(-6, 17, 29), point(0, 9, 6)),
        new Mark("C7", "do-01", 7, 3, 156, 0, 14, 180, -67, point(15, 10, 20), point(0, 9, 11)),
        new Mark("C8", "do-01", 8, 4, 182, 0, 14, 180, -67, point(-19, 16, 21), point(0, 6, 11)),
        new Mark("C9", "do-01", 9, 4, 196, 0, 14, 180, -67, point(22, 15, 18), point(0, 7, 8)),
        new Mark("C10", "do-01", 10, 4, 312, 0, 5, 180, -55, point(-22, 14, 22), point(0, 7, 9)),
        new Mark("C11", "do-01", 11, 4, 178, 0, 20, 180, -52, point(9, 4.2, 24), point(0, 2, 19)),
        new Mark("C11-side", "do-01", 11, 4, 178, 0, 20, 180, -52, point(17, 4.8, 14), point(3, 1.65, 23)) };

    private static final Mark[] SHOTS = selected();

    private static Mark[] selected() {
        String filter = System.getProperty("gtsr.testlab.raid.takes", "");
        if (filter.isEmpty()) return ALL;
        String[] keys = filter.split(",");
        Mark[] selected = new Mark[keys.length];
        for (int i = 0; i < keys.length; i++) {
            for (Mark shot : ALL) if (shot.key()
                .equals(keys[i])) selected[i] = shot;
            if ("H12-clear".equals(keys[i])) selected[i] = new Mark(
                "H12-clear",
                "dc-08",
                12,
                4,
                322,
                0,
                17,
                180,
                -21,
                point(11, 11, 15),
                point(0, 6.4, 6));
            if (selected[i] == null) throw new IllegalArgumentException("Unknown camera " + keys[i]);
        }
        return selected;
    }

    private static double[] point(double x, double y, double z) {
        return new double[] { x, y, z };
    }

    private TechniqueTakes() {}

    static float spectatorFov(int index) {
        return switch (SHOTS[index].key()) {
            case "C5" -> 62F;
            case "C6", "C8", "C9", "C10", "C15" -> 86F;
            case "F11", "F5", "F8", "K9", "C1", "C2", "C3", "C7", "C12", "C13", "C14", "M6" -> 82F;
            case "H2", "K5", "M8", "M10", "H1", "H7", "H8", "H10", "H12" -> 79F;
            case "F1", "F3", "K3", "K11", "C4", "C11", "C11-side" -> 70F;
            default -> 76F;
        };
    }

    /** The armoured boss circles its target long after the plates close. Only turn the camera. */
    static void trackFoundry(EntityPlayer camera, Entity boss) {
        double dx = boss.posX - camera.posX, dz = boss.posZ - camera.posZ;
        double dy = boss.posY + 6 - (camera.posY + 1.62 - camera.yOffset);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        camera.prevRotationYaw = camera.rotationYaw;
        camera.prevRotationPitch = camera.rotationPitch;
        camera.rotationYaw += Math.max(-12, Math.min(12, MathHelper.wrapAngleTo180_float(yaw - camera.rotationYaw)));
        camera.rotationPitch += Math.max(-6, Math.min(6, pitch - camera.rotationPitch));
    }

    /** These turns are ordinary player input. Never rotate a captured or inverted player. */
    static void follow(RoyalTake shot, int age, EntityPlayer player) {
        if ("do-01".equals(shot.arenaCode)) {
            if (shot.skill == 11 && age >= 43) return;
            player.rotationPitch = lookDown(shot, age);
            if (shot.skill == 1) {
                player.rotationYaw = (float) (shot.yaw - 58 * ease(age, 17, 47) + 58 * ease(age, 72, 107));
            } else if (shot.skill == 8) {
                player.rotationYaw = (float) (shot.yaw - 32 * ease(age, 40, 81) + 32 * ease(age, 103, 148));
            } else if (shot.skill == 14) {
                // Follow the two bounces with the eye. The camera never translates the living player.
                player.rotationYaw = (float) (shot.yaw - 62 * ease(age, 58, 83)
                    + 123 * ease(age, 88, 120)
                    - 61 * ease(age, 132, 164));
            }
            return;
        }
        double pan = 0;
        double pitch = switch (shot.key) {
            case "F1" -> 37 * ease(age, 19, 39) * (1 - ease(age, 51, 79));
            case "F4" -> 46 * ease(age, 19, 52) * (1 - ease(age, 64, 99));
            case "F5", "F7", "F8" -> 17 * ease(age, 17, 46) * (1 - ease(age, 100, 128));
            case "F6" -> 27 * ease(age, 11, 33) * (1 - ease(age, 86, 111));
            case "F9" -> 15 * ease(age, 55, 79) * (1 - ease(age, 109, 138));
            case "F10" -> -28 * ease(age, 8, 39) + 49 * ease(age, 49, 65) - 21 * ease(age, 76, 121);
            case "F11" -> -17 * ease(age, 44, 80) + 41 * ease(age, 96, 110) - 24 * ease(age, 128, 172);
            case "H3" -> 23 * ease(age, 9, 31) * (1 - ease(age, 44, 65));
            case "H4", "H8", "H13", "H14" -> 22 * ease(age, 22, 50);
            case "H6", "H9" -> 31 * ease(age, 11, 38);
            case "H7" -> 37 * ease(age, 26, 65);
            case "H1", "H5", "H10", "H11", "H12" -> 15 * ease(age, 39, 78);
            case "M1", "M8" -> 28 * ease(age, 12, 42) * (1 - ease(age, 93, 136));
            case "M6" -> 8 * ease(age, 12, 38) + 27 * ease(age, 86, 95) - 35 * ease(age, 101, 136);
            case "M10" -> -12 * ease(age, 8, 38) + 48 * ease(age, 55, 85) - 32 * ease(age, 107, 132);
            case "M5", "M7", "M11" -> -6 * ease(age, 19, 43) + 6 * ease(age, 70, 91);
            case "K1", "K2" -> 8 * ease(age, 12, 35) * (1 - ease(age, 54, 80));
            case "K4" -> 12 * ease(age, 15, 33) + 10 * ease(age, 34, 53);
            case "K5" -> 22 * ease(age, 27, 56) * (1 - ease(age, 113, 146));
            case "K6" -> 13 * ease(age, 29, 51) * (1 - ease(age, 91, 136));
            case "K7" -> -52 * ease(age, 14, 42) + 86 * ease(age, 52, 86) - 34 * ease(age, 123, 158);
            case "K8" -> -62 * ease(age, 28, 76) + 82 * ease(age, 110, 125) - 20 * ease(age, 130, 161);
            case "K9" -> 11 * ease(age, 63, 110);
            case "K12" -> -32 * ease(age, 35, 74) + 31 * ease(age, 137, 174);
            default -> 0;
        };
        switch (shot.key) {
            case "M4", "M5", "M7", "M11" -> pan = -11 * ease(age, 37, 54);
            // The eight iris blades start outside the player's radius. Look over the shoulder, then back in.
            case "F9" -> pan = -92 * ease(age, 46, 77) - 17 * ease(age, 108, 130);
            case "K6" -> pan = -62 * ease(age, 23, 56) + 114 * ease(age, 69, 97) - 52 * ease(age, 108, 141);
            case "K8" -> pan = -82 * ease(age, 105, 122) + 57 * ease(age, 129, 166);
            case "K9" -> pan = -56 * ease(age, 47, 93) + 105 * ease(age, 129, 193) - 49 * ease(age, 212, 264);
        }
        if (pitch != 0) player.rotationPitch = (float) (shot.pitch + pitch);
        if (pan != 0) player.rotationYaw = (float) (shot.yaw + pan);
    }

    /** The pilot looks down from the Court to the approaching ridge or blades before control is taken away. */
    static float lookDown(RoyalTake shot, int age) {
        if (shot.skill == 11) return (float) (shot.pitch + (-9 - shot.pitch) * ease(age, 11, 39));
        double up = shot.pitch;
        double floor = switch (shot.skill) {
            case 1, 2, 6, 8, 9, 15 -> 9;
            case 3, 5, 13 -> -7;
            case 7 -> -67 + 65 * ease(age, 67, 84);
            case 12 -> 6 - 42 * ease(age, 56, 83);
            case 14 -> -40 + 37 * ease(age, 41, 58)
                - 42 * ease(age, 60, 75)
                + 40 * ease(age, 76, 91)
                - 43 * ease(age, 92, 107)
                + 43 * ease(age, 108, 124);
            default -> -4;
        };
        return (float) (up + (floor - up) * ease(age, 12, 42));
    }

    /** Pan the detached lens as the beam or the victim rises, without moving either participant. */
    static float spectatorPitch(RoyalTake shot, int age) {
        double[] from = shot.eye, to = shot.look;
        double angle = Math.toDegrees(Math.atan2(from[1] - to[1], Math.hypot(from[0] - to[0], from[2] - to[2])));
        if ("dc-02".equals(shot.arenaCode) && shot.skill == 11)
            angle -= 26 * ease(age, 29, 80) * (1 - ease(age, 96, 110));
        else if ("dc-02".equals(shot.arenaCode) && shot.skill == 1)
            angle -= 15 * ease(age, 5, 23) * (1 - ease(age, 33, 41));
        else if ("F10".equals(shot.key)) angle -= 18 * ease(age, 7, 31) * (1 - ease(age, 44, 63));
        else if ("dc-08".equals(shot.arenaCode) && shot.skill == 2)
            angle += 8 * ease(age, 27, 44) * (1 - ease(age, 79, 101));
        else if ("do-01".equals(shot.arenaCode) && shot.skill == 4)
            angle += 56 * ease(age, 14, 57) * (1 - ease(age, 102, 144));
        else if ("dc-10".equals(shot.arenaCode) && shot.skill == 8)
            angle -= 10 * ease(age, 40, 60) * (1 - ease(age, 80, 90));
        else if ("dc-08".equals(shot.arenaCode) && shot.skill == 7)
            angle += 7 * ease(age, 32, 85) * (1 - ease(age, 260, 313));
        else if ("do-01".equals(shot.arenaCode) && shot.skill != 11) {
            double after = switch (shot.skill) {
                case 2, 3, 7, 12, 13, 14 -> -7;
                case 5, 6, 8, 9, 10 -> 0;
                default -> -2;
            };
            double atRing = shot.skill == 5 ? -57 : -29;
            angle += atRing + (after - atRing) * ease(age, 12, shot.skill == 5 ? 51 : 48);
        } else if ("do-02".equals(shot.arenaCode)) {
            angle -= switch (shot.skill) {
                case 4, 10 -> 0;
                case 5, 7, 11 -> 8 * (1 - ease(age, 24, 45));
                default -> 5;
            };
        }
        return (float) angle;
    }

    private static double ease(int age, int from, int to) {
        double t = Math.max(0, Math.min(1, (age - from) / (double) (to - from)));
        return t * t * (3 - 2 * t);
    }

    static int size() {
        return SHOTS.length;
    }

    static boolean reprise(int index) {
        return "C11-side".equals(SHOTS[index].key());
    }

    static JsonObject row(int index) {
        Mark shot = SHOTS[index];
        JsonObject row = GSON.toJsonTree(shot)
            .getAsJsonObject();
        row.addProperty("warm", 82);
        row.addProperty("before", 48);
        Strafe[] inputs = switch (shot.key()) {
            case "F9" -> new Strafe[] { new Strafe("right", 29, 54, 5.1) };
            case "H6" -> new Strafe[] { new Strafe("left", 9, 43, 7.9), new Strafe("forward", 10, 29, 0),
                new Strafe("right", 49, 119, 0) };
            case "H9" -> new Strafe[] { new Strafe("left", 9, 47, 8), new Strafe("right", 70, 110, 0) };
            case "H14" -> new Strafe[] { new Strafe("right", 18, 56, 6), new Strafe("forward", 44, 59, 0) };
            // Take the hit near the edge. At the centre the lens sits inside a solid crown tooth.
            case "K6" -> new Strafe[] { new Strafe("back", 5, 23, 2.26) };
            case "K7" -> new Strafe[] { new Strafe("right", 47, 96, 7.3) };
            case "K8" -> new Strafe[] { new Strafe("right", 74, 119, 9.5) };
            case "M1" -> new Strafe[] { new Strafe("back", 9, 40, 6.1) };
            case "M4", "M5", "M7", "M11" -> new Strafe[] { new Strafe("right", 16, 38, 3.5) };
            default -> null;
        };
        if (inputs != null) row.add("inputs", GSON.toJsonTree(inputs));
        return row;
    }

    static String code(int index) {
        return SHOTS[index].code();
    }

    static RoyalTake take(int index) {
        return RoyalTake.parse(row(index), new FilmStage(code(index)).arena);
    }

    /** A single-player take needs an explicit side-camera request. Otherwise it stays inside the actual player. */
    static RoyalTake take(JsonObject setup) {
        int index = setup.get("index")
            .getAsInt();
        JsonObject shot = row(index);
        if (!setup.has("side") || !setup.get("side")
            .getAsBoolean()) shot.remove("eye");
        if (setup.has("overrides")) {
            for (var item : setup.getAsJsonObject("overrides")
                .entrySet()) {
                if (!shot.has(item.getKey()) && !item.getKey()
                    .equals("fieldAt")) throw new IllegalArgumentException("Unexpected field");
                shot.add(item.getKey(), item.getValue());
            }
        }
        RoyalTake take = RoyalTake.parse(shot, new FilmStage(code(index)).arena);
        take.followUp = setup.has("followUp") && setup.get("followUp")
            .getAsBoolean();
        if (setup.has("freeUntil")) {
            take.freeUntil = setup.get("freeUntil")
                .getAsInt();
            if (!take.followUp || take.freeUntil < 1 || take.freeUntil >= take.end)
                throw new IllegalArgumentException("Invalid free combat window");
        }
        if (setup.has("armed") && setup.get("armed")
            .getAsBoolean()) {
            if (take.weapon() != null) throw new IllegalArgumentException("Two weapons on one take");
            take.armed = true;
        }
        return take;
    }
}
