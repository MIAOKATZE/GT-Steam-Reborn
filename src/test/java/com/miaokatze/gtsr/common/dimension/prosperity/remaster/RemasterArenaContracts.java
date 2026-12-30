// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import static com.miaokatze.gtsr.ContractSupport.check;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;

/** Test the walkable surface of the shipped slices, including the rock between excavated factory floors. */
public final class RemasterArenaContracts {

    private static final byte AIR = 0, BARRIER = 1, FLOOR = 2, STAIR = 3;
    private final RemasterPrefab plan;
    private final int row, layer;
    private final int[] directions;
    private final byte[] cells;
    private final boolean[] reached;
    private final BitSet conduits = new BitSet();
    private final BitSet authored = new BitSet();

    private RemasterArenaContracts(RemasterPrefab plan) {
        this.plan = plan;
        row = plan.extent[0] + 2;
        layer = row * (plan.extent[2] + 2);
        directions = new int[] { 1, -1, row, -row };
        // An empty border prevents wrapping around X/Z. Three extra layers cover a rising player's head.
        cells = new byte[layer * (plan.extent[1] + 4)];
        reached = new boolean[cells.length];
        for (int y = plan.min[1]; y <= 0; y++) for (int z = plan.min[2]; z <= plan.max[2]; z++) {
            int first = index(plan.min[0], y, z);
            Arrays.fill(cells, first, first + plan.extent[0], FLOOR);
        }
        byte[] palette = new byte[plan.palette.length];
        for (int i = 0; i < palette.length; i++) {
            String key = plan.palette[i];
            if (key.equals("minecraft:air#0")) continue;
            if (key.contains("_stairs#"))
                palette[i] = (byte) (STAIR + Integer.parseInt(key.substring(key.indexOf('#') + 1)));
            else palette[i] = key.contains("fence") || key.contains("chain") ? BARRIER : FLOOR;
        }
        for (int cx = plan.min[0] >> 4; cx <= plan.max[0] >> 4; cx++)
            for (int cz = plan.min[2] >> 4; cz <= plan.max[2] >> 4; cz++)
                for (RemasterPrefab.Run run : plan.slice(cx, cz)) {
                    int first = index(run.x, run.y, run.z);
                    Arrays.fill(cells, first, first + run.length, palette[run.paletteIndex]);
                    authored.set(first, first + run.length);
                    if ("gtsr:ruins_masonry#14".equals(plan.palette[run.paletteIndex]))
                        conduits.set(first, first + run.length);
                }
        JsonObject entry = RemasterCatalog.entrance(plan.id, plan.variant);
        walk(index(value(entry, "x"), value(entry, "topY"), value(entry, "z")));
    }

    private static int value(JsonObject point, String axis) {
        return point.get(axis)
            .getAsInt();
    }

    private int index(int x, int y, int z) {
        return (y - plan.min[1] + 1) * layer + (z - plan.min[2] + 1) * row + x - plan.min[0] + 1;
    }

    private int index(JsonArray point) {
        return index(
            point.get(0)
                .getAsInt(),
            point.get(1)
                .getAsInt(),
            point.get(2)
                .getAsInt());
    }

    private int index(JsonObject point) {
        return index(value(point, "x"), value(point, "y"), value(point, "z"));
    }

    private boolean stand(int floor) {
        return cells[floor] >= FLOOR && cells[floor + layer] == AIR && cells[floor + 2 * layer] == AIR;
    }

    /** Four-way, reversible one-block steps. Both columns must clear the higher head position. */
    private void walk(int entry) {
        check(stand(entry), plan.id + " blocked entrance");
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(entry);
        reached[entry] = true;
        while (!queue.isEmpty()) {
            int from = queue.remove();
            for (int step : directions) for (int dy = -layer; dy <= layer; dy += layer) {
                int to = from + step + dy;
                if (reached[to] || !stand(to)) continue;
                if (dy != 0 && cells[(dy > 0 ? from : to) + 3 * layer] != AIR) continue;
                reached[to] = true;
                queue.add(to);
            }
        }
    }

    private boolean beside(int target) {
        for (int side : directions) for (int n = 0; n <= 2; n++) if (reached[target + side - n * layer]) return true;
        return false;
    }

    private void access() {
        for (JsonElement raw : plan.metadata.getAsJsonArray("productionNodeBindings")) {
            JsonObject node = raw.getAsJsonObject();
            check(beside(index(node.getAsJsonArray("at"))), plan.id + " unreachable " + node.get("id"));
        }
        boolean[] freight = new boolean[4];
        for (JsonElement raw : plan.metadata.getAsJsonArray("stairFlights")) {
            JsonObject flight = raw.getAsJsonObject();
            int start = index(flight.getAsJsonArray("start")), length = value(flight, "length");
            int facing = value(flight, "direction"), width = value(flight, "width");
            int rise = layer + directions[facing], across = facing < 2 ? row : 1;
            JsonArray end = flight.getAsJsonArray("end");
            check(start + rise * (length - 1) == index(end), "Malformed stair " + flight);
            check(reached[start - rise] && reached[index(end) + directions[facing]], "Sealed landing " + flight);
            for (int i = 0; i < length; i++) for (int w = 0; w < width; w++) {
                int at = start + i * rise + (w - width / 2) * across;
                check(reached[at] && cells[at] == STAIR + facing, plan.id + " broken step " + i + " in " + flight);
            }
            int depth = -end.get(1)
                .getAsInt();
            if (width == 5 && length == 8 && depth >= 0 && depth < 32 && depth % 8 == 0) freight[depth / 8] = true;
        }
        if (plan.id.equals("subsided_factory"))
            for (int i = 0; i < freight.length; i++) check(freight[i], "Missing freight flight at depth " + i * 8);
    }

    /** Translate the complete collision footprint on the same floor, without relying on flight or jump movement. */
    private void arena(int feet, EchoKind kind, int radius) {
        int half = (int) Math.ceil((kind.width - 1) / 2);
        int span = radius + half;
        for (int x = -span; x <= span; x++) for (int z = -span; z <= span; z++) {
            // Distance to the square footprint gives the union of all placements inside the movement disk.
            int dx = Math.max(0, Math.abs(x) - half), dz = Math.max(0, Math.abs(z) - half);
            if (dx * dx + dz * dz > radius * radius) continue;
            int at = feet + x + z * row, floor = at - layer;
            check(reached[floor] && cells[floor] == FLOOR, plan.id + " missing footing near " + x + "," + z);
            for (int h = 0; h < kind.height; h++)
                if (cells[at + h * layer] != AIR) throw new AssertionError(plan.id + " low roof near " + x + "," + z);
        }
    }

    /** Cover the entire swept hitbox, including diagonal drift along the edge of the court. */
    private void flightVolume(int origin, int halfWidth, int height, int drift) {
        int span = halfWidth + drift;
        for (int x = -span; x <= span; x++) for (int z = -span; z <= span; z++) {
            double dx = Math.max(0, Math.abs(x) - halfWidth - .5);
            double dz = Math.max(0, Math.abs(z) - halfWidth - .5);
            if (dx * dx + dz * dz > drift * drift) continue;
            for (int y = 0; y < height; y++) {
                int cell = origin + x + row * z + y * layer;
                check(cells[cell] == AIR, "Obstructed flight path " + x + "/" + y + "/" + z);
            }
        }
    }

    /** Trace unobstructed floor paths from the recessed lights, including the outer player lanes. */
    private void checkHiveLighting(int feet) {
        BitSet lit = new BitSet();
        ArrayDeque<Integer> open = new ArrayDeque<>();
        int low = (feet / layer - 1) * layer;
        for (int i = conduits.nextSetBit(low); i >= 0 && i < low + layer; i = conduits.nextSetBit(i + 1)) {
            if (cells[i + layer] != AIR) continue;
            lit.set(i);
            open.add(i);
        }
        for (int d = 0; d < 6; d++) {
            for (int count = open.size(); count > 0; count--) {
                int from = open.remove();
                for (int step : directions) {
                    int to = from + step;
                    if (lit.get(to) || cells[to] < FLOOR || cells[to + layer] != AIR) continue;
                    lit.set(to);
                    open.add(to);
                }
            }
        }
        for (int x = -32; x <= 32; x++) for (int z = -32; z <= 32; z++) {
            int floor = feet - layer + x + z * row;
            if (x * x + z * z <= 32 * 32 && stand(floor)) check(lit.get(floor), "Unlit hive approach " + x + "," + z);
        }
    }

    /** Unknown cells retain the host terrain. Never depend on stone to fill the dais or shape the filter press. */
    private void authoredDisk(int center, int radius, boolean floor) {
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (x * x + z * z > radius * radius) continue;
            int at = center + x + z * row;
            check(authored.get(at) && (!floor || cells[at] == FLOOR), plan.id + " terrain gap " + at);
        }
    }

    private void outlets(int center) {
        JsonArray mouths = plan.metadata.getAsJsonArray("hiveMouths");
        // The twelve recessed lights belong to this shipped floor. They no longer select spawn sites.
        check(mouths.size() == 12, "Missing brood outlets");
        BitSet seen = new BitSet();
        for (int slot = 0; slot < mouths.size(); slot++) {
            int at = index(
                mouths.get(slot)
                    .getAsJsonArray());
            int dx = at % row - center % row, dz = (at % layer - center % layer - dx) / row;
            int radius = dx * dx + dz * dz;
            check(
                !seen.get(at) && at / layer == center / layer && radius >= 16 * 16 && radius <= 17 * 17,
                "Brood outlet " + slot);
            seen.set(at);
            check(conduits.get(at - layer) && reached[at - layer], "Sealed brood outlet " + slot);
            for (int h = 0; h < 3; h++) check(cells[at + h * layer] == AIR, "Low ceiling above brood outlet");
        }
    }

    public interface Floor {

        boolean solid(int x, int y, int z);
    }

    /** Collision sample for the native hive test, relative to the authored boss's standing position. */
    public static Floor factoryFloor(boolean saved) {
        RemasterArenaContracts map = new RemasterArenaContracts(
            saved ? RemasterCatalog.savedFactory() : RemasterCatalog.get("subsided_factory", 0));
        int origin = map.boss(EchoKind.DC08, saved ? 6 : 10);
        return (x, y, z) -> {
            int at = origin + x + z * map.row + y * map.layer;
            return at < 0 || at >= map.cells.length || map.cells[at] != AIR;
        };
    }

    private int boss(EchoKind kind, int radius) {
        for (JsonElement raw : plan.metadata.getAsJsonArray("spawns")) {
            JsonObject spawn = raw.getAsJsonObject();
            if (!kind.code.equals(
                spawn.get("code")
                    .getAsString()))
                continue;
            arena(index(spawn), kind, radius);
            return index(spawn);
        }
        throw new AssertionError(plan.id + " missing " + kind);
    }

    /** A partially generated save may still need to admit the guard while the original cage is intact. */
    static void savedCages(RemasterPrefab plan) {
        JsonArray cages = plan.metadata.getAsJsonArray("originalSpawners");
        if (cages == null || cages.size() == 0) return;
        for (JsonElement raw : plan.metadata.getAsJsonArray("spawns")) {
            JsonObject spawn = raw.getAsJsonObject();
            EchoKind kind = EchoKind.byCode(
                spawn.get("code")
                    .getAsString());
            for (JsonElement element : cages) {
                JsonObject cage = element.getAsJsonObject();
                int dx = Math.abs(value(cage, "x") - value(spawn, "x"));
                int dz = Math.abs(value(cage, "z") - value(spawn, "z"));
                int dy = value(cage, "y") - value(spawn, "y");
                boolean separate = dy < 0 || dy >= kind.height || Math.max(dx, dz) * 2 >= kind.width + 1;
                check(separate, plan.id + " " + spawn.get("id") + " intersects saved " + cage.get("id"));
            }
        }
    }

    static void verify() {
        RemasterArenaContracts foundry = new RemasterArenaContracts(RemasterCatalog.get("fallen_foundry", 0));
        foundry.access();
        foundry.boss(EchoKind.DC02, 16);
        RemasterArenaContracts factory = new RemasterArenaContracts(RemasterCatalog.get("subsided_factory", 0));
        factory.access();
        int hive = factory.boss(EchoKind.DC08, 10);
        factory.checkHiveLighting(hive);
        factory.outlets(hive);
        for (int height = 19; height <= 45; height++) factory.authoredDisk(hive + height * factory.layer, 7, false);
        RemasterArenaContracts project = new RemasterArenaContracts(
            RemasterCatalog.get("fiction_expansion_project", 0));
        project.access();
        JsonObject challenge = project.plan.metadata.getAsJsonObject("challenge");
        int eye = project.index(challenge.getAsJsonArray("feet"));
        int court = project.index(
            challenge.getAsJsonObject("court")
                .getAsJsonArray("feet"));
        check(eye == project.index(83, 5, 78) && court == project.index(78, 7, 78), "Floating encounter anchors");
        project.authoredDisk(project.index(78, 0, 78), 27, true);
        project.flightVolume(eye, 5, 12, 6);
        project.flightVolume(court, 7, 18, 7);
        RemasterPrefab saved = RemasterCatalog.savedFactory();
        savedCages(saved);
        RemasterArenaContracts old = new RemasterArenaContracts(saved);
        old.boss(EchoKind.DC08, 6);
        JsonArray original = saved.metadata.getAsJsonArray("originalSpawners");
        check(original.size() == 9, "Missing saved factory activation nodes");
        for (JsonElement raw : original)
            check(old.beside(old.index(raw.getAsJsonObject())), "Inaccessible saved cage " + raw);
    }
}
