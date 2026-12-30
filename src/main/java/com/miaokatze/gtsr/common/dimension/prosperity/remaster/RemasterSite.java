// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import net.minecraft.nbt.NBTTagCompound;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/** A persisted revision-seven anchor. The prefab name and variant never change after registration. */
public final class RemasterSite {

    public final String prefab;
    public final int variant, x, y, z;
    public final long seed;
    public final String layout;
    // Plan selection is deliberately outside id(): a revision never creates another progress ledger.
    public final int planRevision;
    private final JsonObject descriptor;
    // Old saves retain their cage coordinates, chest facings and factory plan under the same site ID.
    final boolean originalSpawners;
    // Only new land scenes own a graded perimeter. An absent tag keeps every old owner and slice unchanged.
    final int apron;

    public RemasterSite(String prefab, int variant, long seed, int x, int y, int z) {
        this(prefab, variant, seed, x, y, z, "compact-prefab");
    }

    public RemasterSite(String prefab, int variant, long seed, int x, int y, int z, String layout) {
        this(
            prefab,
            variant,
            seed,
            x,
            y,
            z,
            layout,
            false,
            0,
            ExpandedPlaza.supports(prefab, variant, layout, y) ? ExpandedPlaza.descriptor()
                : RemasterCatalog.current(prefab, variant));
    }

    private RemasterSite(String prefab, int variant, long seed, int x, int y, int z, String layout,
        boolean originalSpawners, int apron, JsonObject descriptor) {
        this.descriptor = descriptor;
        this.planRevision = descriptor == null ? -1 : RemasterCatalog.revision(descriptor);
        this.originalSpawners = originalSpawners;
        this.apron = apron;
        this.prefab = prefab;
        this.variant = variant;
        this.seed = seed;
        this.x = x;
        this.y = y;
        this.z = z;
        this.layout = layout;
    }

    RemasterSite atSurface(int y, int width) {
        return new RemasterSite(prefab, variant, seed, x, y, z, layout, false, width, descriptor);
    }

    public String id() {
        return "echo:r7:" + seed + ":" + prefab + ":" + variant + ":" + x + ":" + z + ":" + layout;
    }

    private boolean savedFactory() {
        return originalSpawners && variant == 0 && "subsided_factory".equals(prefab);
    }

    boolean knownPlan() {
        return descriptor != null && (!originalSpawners || planRevision == 0);
    }

    public JsonObject descriptor() {
        if (!knownPlan()) throw new IllegalStateException("Unavailable remaster plan " + id());
        return descriptor;
    }

    public RemasterPrefab plan() {
        if (ExpandedPlaza.applies(this)) return ExpandedPlaza.plan();
        return savedFactory() ? RemasterCatalog.savedFactory() : RemasterCatalog.get(descriptor());
    }

    public boolean intersects(int cx, int cz) {
        // Ownership flags are persisted text; out-of-range chunk numbers must not wrap onto a real owner.
        long bx = (long) cx << 4, bz = (long) cz << 4;
        return bx <= (long) x + bound("max", 0) + apron && bx + 15 >= (long) x + bound("min", 0) - apron
            && bz <= (long) z + bound("max", 2) + apron
            && bz + 15 >= (long) z + bound("min", 2) - apron;
    }

    public int minX() {
        return x + bound("min", 0);
    }

    public int minZ() {
        return z + bound("min", 2);
    }

    public int maxX() {
        return x + bound("max", 0);
    }

    public int maxZ() {
        return z + bound("max", 2);
    }

    /** The grading strip participates in population and collision checks only, never mission admission. */
    public int ownerMinX() {
        return minX() - apron;
    }

    public int ownerMinZ() {
        return minZ() - apron;
    }

    public int ownerMaxX() {
        return maxX() + apron;
    }

    public int ownerMaxZ() {
        return maxZ() + apron;
    }

    boolean hasContent(int cx, int cz) {
        return apron == 0 || overlaps(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15, 0);
    }

    private int authoredBound(String side, int axis) {
        if (savedFactory()) return "min".equals(side) ? plan().min[axis] : plan().max[axis];
        return descriptor().getAsJsonArray(side)
            .get(axis)
            .getAsInt();
    }

    public int minY() {
        return y + authoredBound("min", 1);
    }

    public int maxY() {
        return y + authoredBound("max", 1);
    }

    /** Player progress excludes the natural entry apron, which only participates in chunk ownership. */
    boolean containsAuthored(int px, int py, int pz) {
        return px >= x + authoredBound("min", 0) && px <= x + authoredBound("max", 0)
            && pz >= z + authoredBound("min", 2)
            && pz <= z + authoredBound("max", 2)
            && py >= minY()
            && py <= maxY() + 2;
    }

    private int bound(String side, int axis) {
        // The native canopy/encounter bound is independent of the fixed preview capture's extent.
        if ("tree-overlay".equals(layout)) return "min".equals(side) ? axis == 0 ? 0 : -8 : axis == 0 ? 320 : 312;
        int authored = authoredBound(side, axis);
        if (!"natural-prefab".equals(layout)) return authored;
        int entry = descriptor().getAsJsonObject("placement")
            .getAsJsonObject("futurePlacement")
            .getAsJsonArray("entrance")
            .get(axis)
            .getAsInt();
        // The small natural apron participates in owner indexing and placement collision checks.
        return "min".equals(side) ? Math.min(authored, entry - 2) : Math.max(authored, entry + 2);
    }

    public boolean overlaps(int x0, int z0, int x1, int z1, int margin) {
        return minX() - margin <= x1 && maxX() + margin >= x0 && minZ() - margin <= z1 && maxZ() + margin >= z0;
    }

    public int entryX() {
        JsonObject entry = entrance();
        return entry != null && entry.has("x") ? x + entry.get("x")
            .getAsInt() : x + authoredMin(0) + 4;
    }

    public int entryZ() {
        JsonObject entry = entrance();
        return entry != null && entry.has("z") ? z + entry.get("z")
            .getAsInt() : z + authoredMin(2) + 4;
    }

    /** Predicted sites and old save anchors are navigable only inside the vanilla world boundary. */
    public double entryDistanceSquared(double fromX, double fromZ) {
        int ex = entryX(), ez = entryZ();
        if (!GTSRVoronoiRiverField.ArrivalSearch.fitsWorld(ex, ez, 0)) return Double.POSITIVE_INFINITY;
        double dx = ex - fromX, dz = ez - fromZ;
        return dx * dx + dz * dz;
    }

    private int authoredMin(int axis) {
        return "tree-overlay".equals(layout) ? bound("min", axis) : authoredBound("min", axis);
    }

    public int entryY() {
        JsonObject entry = entrance();
        return entry != null && entry.has("topY") ? y + entry.get("topY")
            .getAsInt() + 1 : y + 1;
    }

    private JsonObject entrance() {
        // The shallow factory has no surfaceEntrance of its own. Keep its revision-zero surface access.
        return RemasterCatalog.entrance(descriptor());
    }

    public NBTTagCompound save() {
        NBTTagCompound n = new NBTTagCompound();
        n.setString("prefab", prefab);
        n.setInteger("variant", variant);
        n.setLong("seed", seed);
        n.setInteger("x", x);
        n.setInteger("y", y);
        n.setInteger("z", z);
        n.setString("layout", layout);
        n.setInteger("planRevision", planRevision);
        n.setBoolean("distributedSpawners", !originalSpawners);
        if (apron != 0) n.setByte("landApron", (byte) apron);
        return n;
    }

    public static RemasterSite read(NBTTagCompound n) {
        String prefab = n.getString("prefab");
        int variant = n.getInteger("variant");
        // Absence always means the released baseline, even after later revisions are installed.
        int revision = n.getInteger("planRevision");
        String layout = n.getString("layout");
        int y = n.getInteger("y");
        int width = n.hasKey("landApron", 1) ? n.getByte("landApron") : 0;
        JsonObject descriptor = revision == ExpandedPlaza.REVISION && ExpandedPlaza.supports(prefab, variant, layout, y)
            ? ExpandedPlaza.descriptor()
            : RemasterCatalog.savedDescriptor(prefab, variant, revision);
        if (width < 0 || descriptor == null
            || !"natural-prefab".equals(layout)
            || width > 0 && width > SceneApron.maxWidth(descriptor)) width = 0;
        return new RemasterSite(
            prefab,
            variant,
            n.getLong("seed"),
            n.getInteger("x"),
            y,
            n.getInteger("z"),
            layout,
            !n.getBoolean("distributedSpawners"),
            width,
            descriptor);
    }
}
