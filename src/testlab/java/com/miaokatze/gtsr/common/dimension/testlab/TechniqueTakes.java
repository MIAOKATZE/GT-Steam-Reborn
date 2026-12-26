// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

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
    private static final Mark[] SHOTS = {
        new Mark("F1", "dc-02", 1, 1, 110, -1.5, -11.7, -7, -26, point(-16, 5.7, -8), point(0, 5.2, -5)),
        new Mark("F3", "dc-02", 2, 1, 136, 0, -16, 0, -19, point(-19, 6.5, -9), point(0, 5.9, -10)),
        new Mark("F11", "dc-02", 11, 4, 202, 0, -19, 0, -32, point(17.5, 10, -24.5), point(-4, 11, -7)),
        new Mark("H2", "dc-08", 2, 1, 126, -2, 14, -172, -26, point(-15, 11.8, 15.2), point(-1, 6.4, 8.2)),
        new Mark("K3", "dc-10", 8, 2, 168, -14, 2, -98, -12, point(-12, 5.1, 6.8), point(-10.4, 4.9, 0)),
        new Mark("K11", "dc-10", 10, 4, 309, -14, 0, -90, -16, point(-23, 8, 20), point(-9, 7.2, 0)),
        new Mark("M4", "do-02", 4, 1, 116, 5, 16, 180, -28, point(11, 4.9, 22), point(5, 5.15, 12)),
        new Mark("C4", "do-01", 4, 2, 151, 0, 18, 180, -55, point(-28, 15.8, 21.8), point(-14, 23.75, 15.9)),
        new Mark("C11", "do-01", 11, 4, 178, 0, 20, 180, -52, point(9, 4.2, 24), point(0, 2, 19)),
        new Mark("C11-side", "do-01", 11, 4, 178, 0, 20, 180, -52, point(17, 4.8, 14), point(3, 1.65, 23)) };

    private static double[] point(double x, double y, double z) {
        return new double[] { x, y, z };
    }

    private TechniqueTakes() {}

    static float spectatorFov(int index) {
        return switch (SHOTS[index].key()) {
            case "F11" -> 82F;
            case "H2" -> 79F;
            case "M4" -> 76F;
            default -> 70F;
        };
    }

    /** The pilot looks down from the Court to the approaching ridge or blades before control is taken away. */
    static float lookDown(RoyalTake shot, int age) {
        double pitch = shot.skill == 4 ? -5 : -9;
        return (float) (shot.pitch + (pitch - shot.pitch) * ease(age, 11, 39));
    }

    /** Pan the detached lens as the beam or the victim rises, without moving either participant. */
    static float spectatorPitch(RoyalTake shot, int age) {
        double[] from = shot.eye, to = shot.look;
        double angle = Math.toDegrees(Math.atan2(from[1] - to[1], Math.hypot(from[0] - to[0], from[2] - to[2])));
        if ("dc-02".equals(shot.arenaCode) && shot.skill == 11)
            angle -= 15.5 * ease(age, 29, 80) * (1 - ease(age, 96, 110));
        else if ("dc-02".equals(shot.arenaCode) && shot.skill == 1)
            angle -= 15 * ease(age, 5, 23) * (1 - ease(age, 33, 41));
        else if ("dc-08".equals(shot.arenaCode) && shot.skill == 2)
            angle += 8 * ease(age, 27, 44) * (1 - ease(age, 79, 101));
        else if ("do-01".equals(shot.arenaCode) && shot.skill == 4)
            angle += 56 * ease(age, 14, 57) * (1 - ease(age, 102, 144));
        else if ("dc-10".equals(shot.arenaCode) && shot.skill == 8)
            angle -= 10 * ease(age, 40, 60) * (1 - ease(age, 80, 90));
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
        if ("M4".equals(shot.key())) {
            row.add("inputs", GSON.toJsonTree(new Strafe[] { new Strafe("right", 16, 38, 3.5) }));
        }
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
        if (setup.has("armed") && setup.get("armed")
            .getAsBoolean()) {
            if (take.weapon() != null) throw new IllegalArgumentException("Two weapons on one take");
            take.armed = true;
        }
        return take;
    }
}
