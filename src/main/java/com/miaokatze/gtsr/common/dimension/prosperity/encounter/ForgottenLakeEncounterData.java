// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.BranchBeeSpawner;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.IslandMegaTree;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.MegaTreeAnchors;

/** Persistent authority: absence of an unloaded entity never counts as a kill. */
public class ForgottenLakeEncounterData extends WorldSavedData {

    public static final int CURRENT_LAYOUT = 4;
    public static final int WEST_LANDING_X = RoyalAscent.PIER_START + 2;
    public static final String NAME = "gtsr_forgotten_encounters";
    private final Map<String, NBTTagCompound> records = new HashMap<>();

    public ForgottenLakeEncounterData() {
        super(NAME);
    }

    public ForgottenLakeEncounterData(String n) {
        super(n);
    }

    public static ForgottenLakeEncounterData get(World w) {
        ForgottenLakeEncounterData d = (ForgottenLakeEncounterData) w.perWorldStorage
            .loadData(ForgottenLakeEncounterData.class, NAME);
        if (d == null) {
            d = new ForgottenLakeEncounterData();
            w.perWorldStorage.setData(NAME, d);
        }
        return d;
    }

    /** Read-only queries never create encounter records. */
    public boolean known(String id) {
        return records.containsKey(id);
    }

    public int remaining(String id) {
        NBTTagCompound n = records.get(id);
        if (n == null) return 0;
        int version = n.getInteger("layoutVersion");
        int count = version == 1 ? 12 : version == 2 ? 16 : 32;
        int mask = count == 32 ? -1 : (1 << count) - 1;
        return count - Integer.bitCount(n.getInteger("deaths") & mask);
    }

    public boolean anyPlatformCleared(String id) {
        if (!known(id)) return false;
        for (int p = 0; p < (layoutVersion(id) >= 3 ? 8 : 4); p++) if (platformCleared(id, p)) return true;
        return false;
    }

    public void registerBounds(String id, int ax, int az, int minY, int maxY, int radius) {
        NBTTagCompound n = record(id);
        if (n.hasKey("bounds")) return;
        NBTTagCompound b = new NBTTagCompound();
        b.setInteger("x", ax);
        b.setInteger("z", az);
        b.setInteger("minY", minY);
        b.setInteger("maxY", maxY);
        b.setInteger("radius", radius);
        n.setTag("bounds", b);
        markDirty();
    }

    public boolean contains(String id, double x, double y, double z) {
        NBTTagCompound n = records.get(id);
        if (n == null || !n.hasKey("bounds")) return false;
        NBTTagCompound b = n.getCompoundTag("bounds");
        double dx = x - b.getInteger("x"), dz = z - b.getInteger("z");
        int r = Math.min(160, b.getInteger("radius"));
        return y <= b.getInteger("maxY") && dx * dx + dz * dz <= r * r
            && (y >= b.getInteger("minY") || layoutVersion(id) == 4 && RoyalAscent.onLanding(dx, y, dz));
    }

    /** Night patrols must not spawn on the upper royal deck, even after the vault opens. No chunk lookup. */
    public static boolean excludesNightSpawn(World world, int x, int y, int z) {
        // Even the shortest trunk is 133 blocks above its island. Skip terrain and all lower floors cheaply.
        if (y < IslandMegaTree.TRUNK_HEIGHT_MIN) return false;
        double[] anchor = new double[MegaTreeAnchors.ANCHOR_OUT_LEN];
        if (!MegaTreeAnchors.anchorAt(world.getSeed(), x, z, anchor)) return false;
        int ax = (int) anchor[0], az = (int) anchor[1];
        if (!RoyalThroneCourt.onDeck(x - ax, z - az)) return false;
        NBTTagCompound record = get(world).records.get(ForgottenLakeEncounterStructure.encounterId(world, ax, az));
        if (record == null || record.getInteger("layoutVersion") != 4 || !record.hasKey("bounds")) return false;
        // Bounds end 16 blocks above the trunk. The court floor is two blocks above it.
        int floor = record.getCompoundTag("bounds")
            .getInteger("maxY") - 14;
        return y > floor && y <= floor + 32;
    }

    /** Match a legacy tile against a recorded branch tip without reading or loading any neighbouring chunks. */
    public boolean ownsBeeCage(World world, int x, int y, int z) {
        for (String id : records.keySet()) {
            if (layoutVersion(id) != 3 || !contains(id, x, y, z)) continue;
            NBTTagCompound bounds = records.get(id)
                .getCompoundTag("bounds");
            int ax = bounds.getInteger("x"), az = bounds.getInteger("z"), y0 = bounds.getInteger("minY");
            if (!ForgottenLakeEncounterStructure.encounterId(world, ax, az)
                .equals(id)) continue;
            int trunk = bounds.getInteger("maxY") - y0 - 16;
            List<int[]> tips = IslandMegaTree.branchChestPositions(world.getSeed(), ax, az, y0, trunk);
            for (int i = 0; i < BranchBeeSpawner.COUNT; i++) {
                int[] tip = tips.get(i);
                if (tip[0] + 2 == x && tip[1] == y && tip[2] == z && created(id, BranchBeeSpawner.NODE + i))
                    return true;
            }
        }
        return false;
    }

    public void registerGuardAnchor(String id, int index, double x, double y, double z) {
        if (!known(id) || index < 0 || index >= 32 || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
            return;
        NBTTagCompound n = records.get(id);
        String key = "guardAnchor:" + index;
        if (n.hasKey(key)) {
            NBTTagCompound existing = n.getCompoundTag(key);
            if (existing.getDouble("x") == x && existing.getDouble("y") == y && existing.getDouble("z") == z) return;
        }
        NBTTagCompound a = new NBTTagCompound();
        a.setDouble("x", x);
        a.setDouble("y", y);
        a.setDouble("z", z);
        n.setTag(key, a);
        markDirty();
    }

    public double[] nearestLivingAnchor(String id, double x, double y, double z) {
        NBTTagCompound n = records.get(id);
        if (n == null) return null;
        double[] best = null;
        double distance = Double.MAX_VALUE;
        int count = layoutVersion(id) == 1 ? 12 : layoutVersion(id) == 2 ? 16 : 32;
        for (int i = 0; i < count; i++) {
            if ((n.getInteger("deaths") & (1 << i)) != 0 || !n.hasKey("guardAnchor:" + i)) continue;
            NBTTagCompound a = n.getCompoundTag("guardAnchor:" + i);
            double dx = a.getDouble("x") - x, dy = a.getDouble("y") - y, dz = a.getDouble("z") - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < distance) {
                distance = d;
                best = new double[] { a.getDouble("x"), a.getDouble("y"), a.getDouble("z") };
            }
        }
        return best;
    }

    /** Reconstruct absent guard anchor slots from their saved layout, without loading chunks. */
    public void ensureGuardAnchors(World w, String id) {
        if (!known(id)) return;
        String[] parts = id.split(":");
        if (parts.length != 3) return;
        try {
            int ax = Integer.parseInt(parts[1]), az = Integer.parseInt(parts[2]);
            int[] dimensions = ForgottenLakeEncounterStructure.encounterDimensions(w, ax, az);
            int version = layoutVersion(id);
            for (int room = 0; room < (version >= 3 ? 8 : 4); room++) {
                for (int ordinal = 0; ordinal < guardCount(id, room); ordinal++) {
                    int index = guardIndex(id, room, ordinal);
                    if (records.get(id)
                        .hasKey("guardAnchor:" + index) || guardDead(id, room, ordinal)) continue;
                    int[] p = version == 2
                        ? ForgottenLakeEncounterStructure
                            .guardPositionV2(ax, az, dimensions[0], dimensions[1], room, ordinal)
                        : ForgottenLakeEncounterStructure
                            .guardPosition(ax, az, dimensions[0], dimensions[1], room, ordinal);
                    registerGuardAnchor(id, index, p[0] + .5, p[1], p[2] + .5);
                }
            }
        } catch (NumberFormatException ignored) {}
    }

    private NBTTagCompound record(String id) {
        NBTTagCompound n = records.get(id);
        if (n == null) {
            n = new NBTTagCompound();
            n.setInteger("layoutVersion", CURRENT_LAYOUT);
            records.put(id, n);
            markDirty();
        }
        return n;
    }

    public boolean created(String id, String node) {
        NBTTagCompound n = records.get(id);
        return n != null && n.getBoolean("node:" + node);
    }

    public void createdNode(String id, String node) {
        record(id).setBoolean("node:" + node, true);
        markDirty();
    }

    public int deaths(String id) {
        NBTTagCompound n = records.get(id);
        return n == null ? 0 : n.getInteger("deaths");
    }

    public void registerLayout(String id, int version) {
        boolean fresh = !records.containsKey(id);
        NBTTagCompound n = record(id);
        if (fresh || !n.hasKey("layoutVersion")) {
            n.setInteger("layoutVersion", Math.max(2, Math.min(CURRENT_LAYOUT, version)));
            markDirty();
        }
    }

    public int layoutVersion(String id) {
        NBTTagCompound n = records.get(id);
        return n == null ? CURRENT_LAYOUT : Math.max(2, Math.min(CURRENT_LAYOUT, n.getInteger("layoutVersion")));
    }

    public int guardCount(String id, int platform) {
        int version = layoutVersion(id);
        if (platform < 0 || platform >= (version >= 3 ? 8 : 4)) return 0;
        return version == 1 ? 3 : ForgottenLakeEncounterStructure.ROOM_GUARD_COUNTS[platform];
    }

    public int guardIndex(String id, int platform, int ordinal) {
        if (ordinal < 0 || ordinal >= guardCount(id, platform)) return -1;
        int start = 0;
        for (int p = 0; p < platform; p++) start += guardCount(id, p);
        return start + ordinal;
    }

    public boolean guardDead(String id, int platform, int ordinal) {
        int i = guardIndex(id, platform, ordinal);
        return i >= 0 && (deaths(id) & (1 << i)) != 0;
    }

    public void guardDied(String id, int index) {
        int version = layoutVersion(id);
        int count = version == 1 ? 12 : version == 2 ? 16 : 32;
        int mask = deaths(id);
        if (index >= 0 && index < count && (mask & 1 << index) == 0) {
            record(id).setInteger("deaths", mask | 1 << index);
            markDirty();
        }
    }

    public boolean platformCleared(String id, int platform) {
        int count = guardCount(id, platform);
        if (count == 0) return false;
        int mask = ((1 << count) - 1) << guardIndex(id, platform, 0);
        return (deaths(id) & mask) == mask;
    }

    public boolean allGuardsDead(String id) {
        int version = layoutVersion(id);
        // V3 consumes every bit of the existing int, including the sign bit (guard 31).
        int mask = version == 1 ? 4095 : version == 2 ? 65535 : -1;
        return (deaths(id) & mask) == mask;
    }

    /** Debug mission completion changes only the king activation gate, never guard death or reward state. */
    public boolean kingReady(String id) {
        NBTTagCompound n = records.get(id);
        return n != null && !kingDead(id) && (n.getBoolean("missionBossReady") || allGuardsDead(id));
    }

    public void completeKingMission(String id) {
        if (!known(id) || kingDead(id)) return;
        records.get(id)
            .setBoolean("missionBossReady", true);
        markDirty();
    }

    public boolean kingDead(String id) {
        NBTTagCompound n = records.get(id);
        return n != null && n.getBoolean("kingDead");
    }

    public void kingDied(String id) {
        record(id).setBoolean("kingDead", true);
        markDirty();
    }

    /** Negative one denotes an unlit route. Only the contiguous prefix of fully cleared rooms counts. */
    int lastClearedRoom(String id) {
        int count = 0;
        while (count < ForgottenLakeEncounterStructure.PLATFORM_COUNT && platformCleared(id, count)) count++;
        return count - 1;
    }

    int[] returnBounds(String id, int lampY) {
        NBTTagCompound record = records.get(id);
        if (record == null || layoutVersion(id) != CURRENT_LAYOUT || !record.hasKey("bounds")) return null;
        NBTTagCompound bounds = record.getCompoundTag("bounds");
        int y0 = bounds.getInteger("minY");
        if (lampY != y0 + RoyalAscent.LAMP_Y) return null;
        return new int[] { y0, bounds.getInteger("maxY") - y0 - 16 };
    }

    void refreshCourt(World world, String id, int room) {
        NBTTagCompound record = records.get(id);
        if (record == null || layoutVersion(id) != CURRENT_LAYOUT || !record.hasKey("bounds")) return;
        NBTTagCompound bounds = record.getCompoundTag("bounds");
        int ax = bounds.getInteger("x"), az = bounds.getInteger("z"), y0 = bounds.getInteger("minY");
        int h = bounds.getInteger("maxY") - y0 - 16;
        if (room >= 0) {
            RoyalBarracks.markCleared(world, ax, az, y0, h, room);
            RoyalAscent.lightBar(world, ax, az, y0, room, Integer.MIN_VALUE, Integer.MIN_VALUE);
            if (room == 0) for (Object actor : world.playerEntities) {
                EntityPlayer player = (EntityPlayer) actor;
                if (contains(id, player.posX, player.posY, player.posZ))
                    player.addChatMessage(new ChatComponentTranslation("encounter.return.hint"));
            }
        } else {
            int cx = (ax + 9) >> 4;
            for (int cz = (az - 3) >> 4; cz <= (az + 3) >> 4; cz++)
                if (world.blockExists(ax + 9, y0, cz << 4)) RoyalThroneCourt.openVault(world, ax, az, y0, h, cx, cz);
        }
    }

    // Unloaded doors catch up on load. Generated slices call this again after the geometry is complete.
    void refreshSlice(World world, int cx, int cz) {
        for (Map.Entry<String, NBTTagCompound> entry : records.entrySet()) {
            String id = entry.getKey();
            NBTTagCompound record = entry.getValue();
            if (layoutVersion(id) != CURRENT_LAYOUT || !record.hasKey("bounds") || (deaths(id) == 0 && !kingDead(id)))
                continue;
            NBTTagCompound bounds = record.getCompoundTag("bounds");
            int ax = bounds.getInteger("x"), az = bounds.getInteger("z"), y0 = bounds.getInteger("minY");
            if (Math.abs((cx << 4) + 8 - ax) > 168 || Math.abs((cz << 4) + 8 - az) > 168) continue;
            int h = bounds.getInteger("maxY") - y0 - 16;
            if (kingDead(id)) RoyalThroneCourt.openVault(world, ax, az, y0, h, cx, cz);
            for (int room = 0; room < 8; room++) {
                if (!platformCleared(id, room)) continue;
                RoyalBarracks.markCleared(world, ax, az, y0, h, room, cx, cz);
                RoyalAscent.lightBar(world, ax, az, y0, room, cx, cz);
            }
        }
    }

    public void readFromNBT(NBTTagCompound n) {
        records.clear();
        NBTTagList l = n.getTagList("encounters", 10);
        for (int i = 0; i < l.tagCount(); i++) {
            NBTTagCompound e = l.getCompoundTagAt(i);
            NBTTagCompound saved = e.getCompoundTag("record");
            saved.setInteger(
                "layoutVersion",
                saved.hasKey("layoutVersion") ? Math.max(2, Math.min(CURRENT_LAYOUT, saved.getInteger("layoutVersion")))
                    : 3);
            records.put(e.getString("id"), saved);
        }
    }

    public void writeToNBT(NBTTagCompound n) {
        NBTTagList l = new NBTTagList();
        for (Map.Entry<String, NBTTagCompound> e : records.entrySet()) {
            NBTTagCompound a = new NBTTagCompound();
            a.setString("id", e.getKey());
            a.setTag("record", e.getValue());
            l.appendTag(a);
        }
        n.setTag("encounters", l);
    }
}
