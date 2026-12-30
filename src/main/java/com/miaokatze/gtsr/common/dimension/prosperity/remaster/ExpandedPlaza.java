// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;

/** Revision two uses the same site identity. Existing revision zero/one sites never enter this path. */
public final class ExpandedPlaza {

    static final String ID = "fiction_expansion_project";
    static final int REVISION = 2, CENTER = 78, LIFT = 28;
    public static final String FLAG = "expandedPlaza";
    private static final int RIM = 42;

    private ExpandedPlaza() {}

    static boolean supports(String prefab, int variant, String layout, int y) {
        return ID.equals(prefab) && variant == 0 && "natural-prefab".equals(layout) && y >= 2 && y + 109L + LIFT <= 254;
    }

    static boolean applies(RemasterSite site) {
        return site.planRevision == REVISION && ID.equals(site.prefab);
    }

    private static final class Header {

        static final JsonObject DATA = create();

        private static JsonObject create() {
            JsonObject source = RemasterCatalog.descriptor(ID, 0);
            JsonObject copy = new JsonParser().parse(source.toString())
                .getAsJsonObject();
            copy.addProperty("planRevision", REVISION);
            copy.addProperty("yMax", 109 + LIFT);
            copy.addProperty("solidCount", 68801);
            copy.addProperty("airCount", 49461);
            for (String key : new String[] { "max", "extent", "nominal" }) {
                JsonArray bounds = source.getAsJsonArray(key);
                JsonArray shifted = new JsonArray();
                for (int i = 0; i < 3; i++) shifted.add(
                    new com.google.gson.JsonPrimitive(
                        bounds.get(i)
                            .getAsInt() + (i == 1 ? LIFT : 0)));
                copy.add(key, shifted);
            }
            return copy;
        }
    }

    static JsonObject descriptor() {
        return Header.DATA;
    }

    private static final class Layout {

        static final RemasterPrefab PLAN = new PlazaGeometry().build(RemasterCatalog.get(ID, 0));
    }

    static RemasterPrefab plan() {
        return Layout.PLAN;
    }

    /** Called only for an admitted owner chunk. Do not force adjacent chunks to load during world generation. */
    static void checkChunk(World world, RemasterSite site, int cx, int cz) {
        RemasterData data = RemasterData.get(world);
        String id = site.id();
        if (data.flag(id, FLAG) || !intersects(site, cx, cz) || data.flag(id, stamp(cx, cz))) return;
        if (obstruction(world, site, cx, cz) != null) return;
        data.flag(id, stamp(cx, cz), true);
        verify(world, site);
    }

    private static String stamp(int x, int z) {
        return "plazaChecked:" + x + ":" + z;
    }

    private static boolean intersects(RemasterSite s, int cx, int cz) {
        int x = s.x + CENTER, z = s.z + CENTER;
        int dx = Math.max(0, Math.max((cx << 4) - x, x - (cx << 4) - 15));
        int dz = Math.max(0, Math.max((cz << 4) - z, z - (cz << 4) - 15));
        return dx * dx + dz * dz <= RIM * RIM;
    }

    /** Horizontal clearance of a 0.6-block player, including positions between cell centres. */
    static boolean touchesArena(int dx, int dz) {
        double x = Math.max(0, Math.abs(dx) - .8), z = Math.max(0, Math.abs(dz) - .8);
        return x * x + z * z <= 36 * 36;
    }

    /** Explicit audit for a fully loaded site, also accepting prior checks on unloaded owner chunks. */
    public static boolean verify(World world, RemasterSite site) {
        if (world.isRemote || !applies(site)) return false;
        RemasterData data = RemasterData.get(world);
        String id = site.id();
        RemasterSite saved = data.site(id);
        if (saved == null || !applies(saved) || saved.y != site.y) return false;
        if (data.flag(id, FLAG)) return true;
        int x = site.x + CENTER, z = site.z + CENTER;
        for (int cx = (x - RIM) >> 4; cx <= (x + RIM) >> 4; cx++) {
            for (int cz = (z - RIM) >> 4; cz <= (z + RIM) >> 4; cz++) {
                if (!intersects(site, cx, cz) || data.flag(id, stamp(cx, cz))) continue;
                if (!data.flag(id, "geom:" + cx + ":" + cz) || !world.blockExists(cx << 4, site.y, cz << 4)
                    || obstruction(world, site, cx, cz) != null) return false;
                data.flag(id, stamp(cx, cz), true);
            }
        }
        data.flag(id, FLAG, true);
        return true;
    }

    /** Read-only detail for a failed admission. Never load chunks, repair cells or grant stamps here. */
    public static String diagnose(World w, RemasterSite s) {
        String id = s.id();
        int x = s.x + CENTER, z = s.z + CENTER;
        StringBuilder out = new StringBuilder("site=").append(id)
            .append(" origin=")
            .append(s.x)
            .append(',')
            .append(s.y)
            .append(',')
            .append(s.z)
            .append(" feet=")
            .append(x)
            .append(',')
            .append(s.y + 1)
            .append(',')
            .append(z)
            .append(" revision=")
            .append(s.planRevision);
        if (w.isRemote || !applies(s)) return out.append(" invalid-side-or-plan")
            .toString();
        RemasterData data = RemasterData.get(w);
        RemasterSite saved = data.site(id);
        if (saved == null) return out.append(" missing-saved-site")
            .toString();
        if (!applies(saved) || saved.y != s.y) return out.append(" saved-revision=")
            .append(saved.planRevision)
            .append(" saved-y=")
            .append(saved.y)
            .toString();
        StringBuilder missing = new StringBuilder(), unloaded = new StringBuilder(), blocked = new StringBuilder();
        int total = 0, checked = 0, failures = 0;
        for (int cx = (x - RIM) >> 4; cx <= (x + RIM) >> 4; cx++) {
            for (int cz = (z - RIM) >> 4; cz <= (z + RIM) >> 4; cz++) {
                if (!intersects(s, cx, cz)) continue;
                total++;
                if (data.flag(id, stamp(cx, cz))) checked++;
                String chunk = " [" + cx + "," + cz + "]";
                boolean geom = data.flag(id, "geom:" + cx + ":" + cz);
                if (!geom) missing.append(chunk);
                if (!w.blockExists(cx << 4, s.y, cz << 4)) {
                    unloaded.append(chunk);
                    continue;
                }
                String reason = obstruction(w, s, cx, cz);
                if (reason == null && !geom) reason = missingGeometry(w, s, cx, cz);
                if (reason != null && ++failures <= 4) blocked.append(chunk)
                    .append(' ')
                    .append(reason);
            }
        }
        return out.append(" checked=")
            .append(checked)
            .append('/')
            .append(total)
            .append(" missing-geom=")
            .append(missing)
            .append(" unloaded=")
            .append(unloaded)
            .append(" blocked=")
            .append(failures)
            .append(blocked)
            .toString();
    }

    private static String missingGeometry(World w, RemasterSite s, int cx, int cz) {
        String[] first = { null };
        int[] cells = { 0 };
        RemasterWorldgen.geometry(s, s.plan(), (x, y, z, b, m, flags) -> {
            if (first[0] != null) return false;
            cells[0]++;
            String key = b + "#" + m;
            if (w.getBlock(x, y, z) != RemasterRuntime.resolve(key)
                || w.getBlockMetadata(x, y, z) != RemasterRuntime.meta(key))
                first[0] = "expected " + key + " " + cell(w, s, x, y, z);
            return false;
        }, cx, cz);
        return first[0] == null ? "unadmitted cells=" + cells[0] : first[0];
    }

    private static String cell(World w, RemasterSite s, int x, int y, int z) {
        return "world=" + x
            + ","
            + y
            + ","
            + z
            + " local="
            + (x - s.x)
            + ","
            + (y - s.y)
            + ","
            + (z - s.z)
            + " actual="
            + Block.blockRegistry.getNameForObject(w.getBlock(x, y, z))
            + "#"
            + w.getBlockMetadata(x, y, z);
    }

    private static String obstruction(World w, RemasterSite s, int cx, int cz) {
        int centerX = s.x + CENTER, centerZ = s.z + CENTER;
        for (int x = cx << 4; x <= (cx << 4) + 15; x++) for (int z = cz << 4; z <= (cz << 4) + 15; z++) {
            int dx = x - centerX, dz = z - centerZ;
            int distance = dx * dx + dz * dz;
            if (distance > 41.45 * 41.45) continue;
            AxisAlignedBB floor = w.getBlock(x, s.y, z)
                .getCollisionBoundingBoxFromPool(w, x, s.y, z);
            if (floor == null || floor.maxY < s.y + 1)
                return "floor top=" + (floor == null ? "none" : floor.maxY) + " " + cell(w, s, x, s.y, z);
            if (!touchesArena(dx, dz)) continue;
            // Include the full 14 x 18 body, the seven-block drift and the observer's offset to the east.
            int top = Math.abs(dx) <= 16 && Math.abs(dz) <= 14 ? 46 : 7;
            for (int y = s.y + (distance == 0 ? 2 : 1); y <= s.y + top; y++)
                if (!w.isAirBlock(x, y, z) && w.getBlock(x, y, z)
                    .getCollisionBoundingBoxFromPool(w, x, y, z) != null)
                    return "blocked clearance through y=" + (s.y + top) + " " + cell(w, s, x, y, z);
        }
        for (JsonObject node : RemasterRuntime.nodes(s)) {
            String key = RemasterRuntime.string(node, "id", "");
            boolean control = "core-story-reading".equals(key) || "single-archive-submit".equals(key);
            if (!control && !ChestTier.observerReward(s, node)) continue;
            int[] p = RemasterRuntime.nodePosition(w, s, node);
            if (p == null) return "missing node position " + key;
            if ((p[0] >> 4) != cx || (p[2] >> 4) != cz) continue;
            TileEntity te = w.getTileEntity(p[0], p[1], p[2]);
            if (control && te instanceof TileRemasterNode controller
                && s.id()
                    .equals(controller.siteId)
                && key.equals(controller.nodeId)) continue;
            if (!control && te instanceof TileEntitySealedChest chest
                && chest.isRemasterNode(s.id(), key)
                && w.getBlockMetadata(p[0], p[1], p[2]) == RemasterFacing.nodeMeta(s, node)) continue;
            String tile = te == null ? "null"
                : te.getClass()
                    .getName();
            if (te instanceof TileRemasterNode controller)
                tile += "/" + controller.siteId + "/" + controller.nodeId + "/" + controller.role;
            if (te instanceof TileEntitySealedChest chest)
                tile += "/" + chest.getRemasterSite() + "/" + chest.getRemasterNode();
            return "node=" + key
                + " expected="
                + RemasterRuntime.string(node, "block", "")
                + " installed="
                + RemasterData.get(w)
                    .flag(s.id(), "node:" + key)
                + " "
                + cell(w, s, p[0], p[1], p[2])
                + " TE="
                + tile;
        }
        return null;
    }
}
