// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import static com.miaokatze.gtsr.common.dimension.prosperity.remaster.ExpandedPlaza.CENTER;
import static com.miaokatze.gtsr.common.dimension.prosperity.remaster.ExpandedPlaza.LIFT;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/** One lazy transformation of the real revision-one slices. The temporary grids are discarded after packing. */
final class PlazaGeometry {

    private static final int SIDE = 156, LEVEL = SIDE * SIDE, TOP = 109 + LIFT;
    // Zero means unauthored. Keep explicit AIR so old wall and roof footprints are still cleared.
    private static final byte AIR = 1, BASE = 3, BANDS = 5, GOLD = 6, BRONZE = 9, OATH = 10, DARK = 19, INLAY = 21,
        STARTER = 30, CHEST = 31;
    private final byte[] blocks = new byte[(TOP + 2) * LEVEL];

    private static int at(int x, int y, int z) {
        return (y + 1) * LEVEL + z * SIDE + x;
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new IllegalStateException("fiction_expansion_project r2: " + reason);
    }

    RemasterPrefab build(RemasterPrefab source) {
        require(
            source.palette.length == 41 && source.max[1] == 109
                && "gtsr:SealedChest#2".equals(source.palette[CHEST - 1])
                && "gtsr:fiction_starter#0".equals(source.palette[STARTER - 1]),
            "unexpected source");
        for (int cx = 0; cx < 10; cx++) for (int cz = 0; cz < 10; cz++) {
            for (RemasterPrefab.Run run : source.slice(cx, cz)) {
                int pos = at(run.x, run.y, run.z);
                java.util.Arrays.fill(blocks, pos, pos + run.length, (byte) (run.paletteIndex + 1));
            }
        }
        JsonObject metadata = new JsonParser().parse(source.metadata.toString())
            .getAsJsonObject();
        for (String key : new String[] { "size", "nominal" }) {
            JsonArray size = metadata.getAsJsonArray(key);
            JsonArray raised = new JsonArray();
            raised.add(size.get(0));
            raised.add(
                new JsonPrimitive(
                    size.get(1)
                        .getAsInt() + LIFT));
            raised.add(size.get(2));
            metadata.add(key, raised);
        }
        liftRings();
        layFloor();
        moveFixtures(metadata);
        clearRim();
        require(blocks[at(CENTER, 1, CENTER)] == STARTER, "missing starter");
        return new RemasterPrefab(source, metadata, LIFT, pack());
    }

    private void clearRim() {
        // Six west-side curb blocks clear a centre-point check, but clip a player's shoulder at radius 35.45.
        // Sink those courses one block, retaining the original material and the footing beneath them.
        for (int offset : new int[] { -7, -6, -5, 5, 6, 7 }) {
            int p = at(CENTER - 36, 1, CENTER + offset);
            require(blocks[p] > AIR && blocks[p - LEVEL * 2] <= AIR, "west curb");
            blocks[p - LEVEL * 2] = blocks[p - LEVEL];
            blocks[p - LEVEL] = blocks[p];
            blocks[p] = AIR;
        }
        for (int u = -36; u <= 36; u++) for (int v = -36; v <= 36; v++) {
            if (!ExpandedPlaza.touchesArena(u, v)) continue;
            for (int y = u == 0 && v == 0 ? 2 : 1; y <= 7; y++) {
                int p = at(CENTER + u, y, CENTER + v);
                require(blocks[p] <= AIR, "obstructed arena");
                blocks[p] = AIR;
            }
        }
    }

    /** Select connected assemblies by all 26 neighbours. Supporting towers outside the rings stay anchored. */
    private void liftRings() {
        BitSet seen = new BitSet(), raised = new BitSet();
        int[] queue = new int[34000];
        int count = 0, low = at(0, 22, 0);
        for (int origin = low; origin < at(0, 110, 0); origin++) {
            if (blocks[origin] <= AIR || seen.get(origin)) continue;
            int end = 1;
            queue[0] = origin;
            seen.set(origin);
            boolean anchored = false, central = false;
            for (int head = 0; head < end; head++) {
                int pos = queue[head];
                int u = pos % SIDE - CENTER, v = pos / SIDE % SIDE - CENTER;
                anchored |= pos < low + LEVEL;
                central |= u * u + v * v < 45 * 45;
                for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
                    int next = pos + y * LEVEL + z * SIDE + x;
                    if (next < low || blocks[next] <= AIR || seen.get(next)) continue;
                    seen.set(next);
                    queue[end++] = next;
                }
            }
            if (anchored || !central) continue;
            count++;
            for (int i = 0; i < end; i++) raised.set(queue[i]);
        }
        require(count == 4 && raised.cardinality() == 16927, "rings are no longer detached");
        for (int pos = raised.length() - 1; pos >= 0; pos = raised.previousSetBit(pos - 1)) {
            int up = pos + LIFT * LEVEL;
            require(blocks[up] <= AIR, "ring overlap");
            blocks[up] = blocks[pos];
            blocks[pos] = AIR;
        }
    }

    private void layFloor() {
        for (int u = -41; u <= 41; u++) for (int v = -41; v <= 41; v++) {
            double r = Math.hypot(u, v);
            int p = at(CENTER + u, 0, CENTER + v);
            if (r > 41.45 || r < 23.6 && blocks[p] > AIR) continue;
            int axis = Math.min(Math.abs(u), Math.abs(v));
            double angle = Math.atan2(u, v);
            double six = Math.abs(Math.sin(6 * angle)) * r / 6;
            double twelve = Math.abs(Math.sin(12 * angle)) * r / 12;
            if (axis <= 2) blocks[p] = axis <= 1 ? BASE : BRONZE;
            else if (axis == 3) blocks[p] = r % 8 < 2 ? INLAY : DARK;
            else if (r < 24.6) blocks[p] = DARK;
            else if (r < 25.4) blocks[p] = twelve < 1.75 ? GOLD : BRONZE;
            else if (r < 27) blocks[p] = BASE;
            else if (r < 35) {
                blocks[p] = twelve < .42 ? BRONZE : BANDS;
                if (Math.abs(r - 31) < 1.75 && six < .74) blocks[p] = BASE;
                if (Math.abs(r - 31) < .55 && six < 2.1) blocks[p] = INLAY;
                if (Math.abs(r - 31) < .63 && six < .65) blocks[p] = GOLD;
                if (Math.abs(r - 34.4) < .65 && twelve < 1.47) blocks[p] = BASE;
            } else if (r < 36) blocks[p] = BRONZE;
            else if (r < 37) blocks[p] = twelve > .6 ? DARK : GOLD;
            else if (r < 39) blocks[p] = BASE;
            else if (r < 40.45) blocks[p] = twelve > 1 ? BANDS : INLAY;
            else blocks[p] = DARK;
        }
    }

    /** Move each pedestal, paired lamps, chest and approach together. Preserve original IDs and cardinal facings. */
    private void moveFixtures(JsonObject metadata) {
        int count = 0;
        for (JsonElement element : metadata.getAsJsonArray("lootPlan7")) {
            JsonObject chest = element.getAsJsonObject();
            int x = chest.get("x")
                .getAsInt(),
                z = chest.get("z")
                    .getAsInt();
            if (Math.hypot(x - CENTER, z - CENTER) >= 37) continue;
            require(blocks[at(x, 2, z)] == CHEST, "chest moved without its tile");
            int dx = x == 43 ? -3 : (int) Math.round((x - CENTER) * 4.25 / 35);
            int dz = x == 43 ? -6 : (int) Math.round((z - CENTER) * 4.25 / 35);
            move(x, z, 2, 2, dx, dz, false);
            shiftNode(metadata, chest, dx, dz);
            require(blocks[at(x + dx, 2, z + dz)] == CHEST, "missing vault");
            count++;
        }
        require(count == 10, "wrong number of vaults");
        move(CENTER, CENTER + 30, 5, 1, 0, 7, true);
        for (JsonElement element : metadata.getAsJsonArray("nodes")) {
            JsonObject node = element.getAsJsonObject();
            if (!"single-archive-submit".equals(
                node.get("id")
                    .getAsString()))
                continue;
            shiftNode(metadata, node, 0, 7);
            return;
        }
        throw new IllegalStateException("missing archive console");
    }

    private static void shiftNode(JsonObject metadata, JsonObject node, int dx, int dz) {
        node.addProperty(
            "x",
            node.get("x")
                .getAsInt() + dx);
        node.addProperty(
            "z",
            node.get("z")
                .getAsInt() + dz);
        for (String key : new String[] { "approach", "interactionEye", "interactionTarget" }) {
            if (node.has(key)) shiftPoint(node, key, dx, dz);
        }
        for (JsonElement entry : metadata.getAsJsonArray("productionNodeBindings")) {
            JsonObject binding = entry.getAsJsonObject();
            if (!node.get("id")
                .equals(binding.get("id"))) continue;
            shiftPoint(binding, "at", dx, dz);
            return;
        }
        throw new IllegalStateException("missing production binding for " + node.get("id"));
    }

    private static void shiftPoint(JsonObject target, String key, int dx, int dz) {
        JsonArray from = target.getAsJsonArray(key), to = new JsonArray();
        to.add(
            new JsonPrimitive(
                from.get(0)
                    .getAsDouble() + dx));
        to.add(from.get(1));
        to.add(
            new JsonPrimitive(
                from.get(2)
                    .getAsDouble() + dz));
        target.add(key, to);
    }

    private void move(int cx, int cz, int halfX, int halfZ, int dx, int dz, boolean gate) {
        int[] from = new int[192];
        int count = 0;
        for (int x = cx - halfX; x <= cx + halfX; x++) {
            for (int z = gate ? cz : cz - halfZ; z <= cz + halfZ; z++) {
                if (Math.hypot(x - CENTER, z - CENTER) >= 39) continue;
                for (int y = 1; y <= 5; y++) {
                    int pos = at(x, y, z);
                    byte m = blocks[pos];
                    if (m <= AIR || cx == 43 && z == cz && y >= 3) continue;
                    if (gate || m == CHEST
                        || m == 38
                        || m == INLAY
                        || m == 13
                        || m == 8
                        || m == OATH
                        || m == BASE
                        || m == GOLD
                        || m == BANDS) from[count++] = pos;
                }
            }
        }
        // Process the leading edge first so the base can move through its own old supports.
        int delta = dx + dz * SIDE;
        java.util.Arrays.sort(from, 0, count);
        for (int i = 0; i < count; i++) {
            int p = from[delta > 0 ? count - i - 1 : i], next = p + delta;
            require(blocks[next] <= AIR, "fixture overlap");
            blocks[next] = blocks[p];
            blocks[p] = AIR;
            if (next / LEVEL == 2) blocks[next - LEVEL] = blocks[next] == OATH ? INLAY : BASE;
        }
    }

    private List<RemasterPrefab.Run> pack() {
        List<RemasterPrefab.Run> runs = new ArrayList<>();
        int solid = 0;
        for (int y = -1; y <= TOP; y++) for (int z = 0; z < SIDE; z++) {
            for (int x = 0; x < SIDE;) {
                int p = at(x, y, z);
                byte m = blocks[p];
                int end = Math.min(SIDE, (x | 15) + 1), n = 1;
                while (x + n < end && blocks[p + n] == m) n++;
                if (m != 0) runs.add(new RemasterPrefab.Run(x, y, z, n, m - 1));
                if (m > AIR) solid += n;
                x += n;
            }
        }
        require(solid == 68801, "solid count " + solid);
        return runs;
    }
}
