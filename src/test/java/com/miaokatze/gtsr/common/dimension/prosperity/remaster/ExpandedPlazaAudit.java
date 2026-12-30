// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Reads production slices without booting Minecraft. Also used by the offline acceptance probe. */
public final class ExpandedPlazaAudit {

    private static final int SIZE = 156;
    private final byte[] grid = new byte[SIZE * SIZE * 139];
    private final RemasterSite site = new RemasterSite(ExpandedPlaza.ID, 0, 17, -29, 67, 39, "natural-prefab");
    private final RemasterPrefab plan = site.plan();
    private int solids, air, floor, centers, swept, vaults, bindings;
    private double clearance = Double.POSITIVE_INFINITY;

    private static void require(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }

    private static int index(int x, int y, int z) {
        return (y + 1) * SIZE * SIZE + z * SIZE + x;
    }

    private boolean solid(int x, int y, int z) {
        return grid[index(x, y, z)] > 1;
    }

    private void unpack() {
        require(site.planRevision == 2 && plan.max[1] == 137 && site.maxY() == 204, "revision / roof");
        for (int cx = 0; cx < 10; cx++) for (int cz = 0; cz < 10; cz++) {
            for (RemasterPrefab.Run run : plan.slice(cx, cz)) {
                for (int i = 0; i < run.length; i++) {
                    int x = run.x + i, z = run.z, y = run.y;
                    require(x >> 4 == cx && z >> 4 == cz, "slice crossing");
                    require(site.intersects(site.x + x >> 4, site.z + z >> 4), "owner missing");
                    int key = index(x, y, z);
                    require(grid[key] == 0, "two writes to the same cell");
                    grid[key] = (byte) (run.paletteIndex + 1);
                    if (run.paletteIndex == 0) air++;
                    else solids++;
                }
            }
        }
        require(solids == 68801 && air == 49461, "packed material counts");
    }

    private void clearance() {
        for (int x = 36; x <= 120; x++) for (int z = 36; z <= 120; z++) {
            int u = Math.abs(x - 78), v = Math.abs(z - 78);
            double center = Math.hypot(u, v);
            if (center <= 41.45) {
                floor++;
                require(solid(x, 0, z), "hole in floor");
            }
            if (center <= 36) centers++;
            double nearest = Math.hypot(Math.max(0, u - .5 - .3), Math.max(0, v - .5 - .3));
            boolean touch = nearest <= 36;
            require(touch == ExpandedPlaza.touchesArena(u, v), "continuous player footprint");
            if (touch) swept++;
            for (int y = center == 0 ? 2 : 1; y <= 7; y++) {
                if (solid(x, y, z)) clearance = Math.min(clearance, nearest);
                if (touch) require(grid[index(x, y, z)] == 1, "missing explicit arena air");
            }
            if (u <= 16 && v <= 14) for (int y = 2; y <= 46; y++) require(!solid(x, y, z), "boss intersects ring");
        }
        require(floor == 5409 && centers == 4053 && swept == 4297 && clearance > 36, "playable footprint");
    }

    private void fixtures() {
        int controls = 0, unchanged = 0;
        JsonObject source = RemasterCatalog.get(ExpandedPlaza.ID, 0).metadata;
        for (String group : new String[] { "nodes", "lootPlan7" }) {
            JsonArray nodes = plan.metadata.getAsJsonArray(group);
            for (int i = 0; i < nodes.size(); i++) {
                JsonObject node = nodes.get(i)
                    .getAsJsonObject();
                JsonObject old = source.getAsJsonArray(group)
                    .get(i)
                    .getAsJsonObject();
                String id = node.get("id")
                    .getAsString();
                require(
                    node.get("id")
                        .equals(old.get("id")),
                    "node identity");
                int x = node.get("x")
                    .getAsInt(),
                    y = node.get("y")
                        .getAsInt(),
                    z = node.get("z")
                        .getAsInt();
                String material = plan.palette[grid[index(x, y, z)] - 1];
                boolean vault = id.startsWith("antimeme-vault-");
                if (!vault && !"single-archive-submit".equals(id)) {
                    require(old.equals(node), "unrelated node changed");
                    if ("core-story-reading".equals(id))
                        require("gtsr:fiction_starter#0".equals(material) && x == 78 && z == 78 && y == 1, "starter");
                    if ("lootPlan7".equals(group)) unchanged++;
                    continue;
                }
                for (JsonElement e : plan.metadata.getAsJsonArray("productionNodeBindings")) {
                    JsonObject binding = e.getAsJsonObject();
                    if (!node.get("id")
                        .equals(binding.get("id"))) continue;
                    JsonArray at = binding.getAsJsonArray("at");
                    require(
                        at.get(0)
                            .getAsInt() == x
                            && at.get(1)
                                .getAsInt() == y
                            && at.get(2)
                                .getAsInt() == z
                            && binding.get("after")
                                .getAsString()
                                .equals(material),
                        "binding");
                    bindings++;
                }
                JsonArray approach = node.getAsJsonArray("approach");
                int ax = approach.get(0)
                    .getAsInt(),
                    az = approach.get(2)
                        .getAsInt();
                require(solid(ax, 0, az) && !solid(ax, 1, az) && !solid(ax, 2, az), "blocked approach");
                if (vault) {
                    int face = RemasterFacing.nodeMeta(site, node);
                    require(face == RemasterFacing.nodeMeta(site, old) && face >= 2 && face <= 5, "chest facing");
                    require(
                        ax == x + (face == 4 ? -1 : face == 5 ? 1 : 0)
                            && az == z + (face == 2 ? -1 : face == 3 ? 1 : 0),
                        "chest opens away from approach");
                    require(y == 2 && solid(x, 1, z) && !solid(x, 3, z), "chest footing or lid");
                    vaults++;
                } else {
                    require(x == 77 && z == 115 && y == 1 && !solid(x, 1, 108), "old console remains");
                    require(
                        node.getAsJsonArray("interactionEye")
                            .get(2)
                            .getAsDouble() == 115.5
                            && node.getAsJsonArray("interactionTarget")
                                .get(2)
                                .getAsDouble() == 115.5,
                        "interaction");
                    controls++;
                }
            }
        }
        require(controls == 1 && unchanged == 8 && vaults == 10 && bindings == 11, "moved nodes");
    }

    public static void main(String... args) {
        ExpandedPlazaAudit audit = new ExpandedPlazaAudit();
        audit.unpack();
        audit.clearance();
        audit.fixtures();
        System.out.println(
            "PASS solids=" + audit.solids
                + " air="
                + audit.air
                + " floor="
                + audit.floor
                + " centers="
                + audit.centers
                + " swept="
                + audit.swept
                + " clearRadius="
                + audit.clearance
                + " vaults="
                + audit.vaults
                + " bindings="
                + audit.bindings);
    }
}
