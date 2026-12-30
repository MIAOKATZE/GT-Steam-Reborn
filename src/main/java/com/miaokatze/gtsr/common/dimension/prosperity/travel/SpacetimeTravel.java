// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MathHelper;
import net.minecraft.world.Teleporter;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import com.miaokatze.gtsr.common.dimension.framework.DimensionRegistrar;
import com.miaokatze.gtsr.common.dimension.framework.GTSRDimensionDef;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.portal.SpacetimeAttraction;
import com.miaokatze.gtsr.config.Config;

import ic2.api.item.ElectricItem;

/** All target discovery and transfers happen on the server tick thread. Never edits terrain. */
public final class SpacetimeTravel {

    public static final double COST = 320000;
    private static final String GENERATION = "gtsr.prosperityGeneration";
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
    private static final java.util.Set<UUID> TRANSFERRING = new java.util.HashSet<>();

    private static final int[][] LANDING_OFFSETS = landingOffsets();

    private SpacetimeTravel() {}

    private static int[][] landingOffsets() {
        java.util.List<int[]> offsets = new java.util.ArrayList<>();
        for (int dx = -4; dx <= 4; dx++)
            for (int dy = -4; dy <= 4; dy++) for (int dz = -4; dz <= 4; dz++) offsets.add(new int[] { dx, dy, dz });
        offsets.sort(java.util.Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1] + o[2] * o[2]));
        return offsets.toArray(new int[offsets.size()][]);
    }

    public static void init() {
        AnchorIntent.init();
        SpacetimeEffects.init();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(SpacetimeAttraction.LANDING);
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(SpacetimeAttraction.LANDING);
    }

    /** Server-stop hook: deadlines, leases and queued actors must not enter a replacement save. */
    public static void resetServerState() {
        COOLDOWN.clear();
        TRANSFERRING.clear();
        SpacetimeAttraction.LANDING.reset();
        AnchorIntent.resetServerState();
        BeaconNavigationNetwork.resetServerState();
        com.miaokatze.gtsr.common.dimension.prosperity.lore.NavigatorNetwork.resetServerState();
        com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarStory.resetServerState();
        com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarStoryNetwork.resetServerState();
        com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarNavigationSearch.resetServerState();
    }

    private static long now() {
        return MinecraftServer.getServer()
            .worldServerForDimension(0)
            .getTotalWorldTime();
    }

    public static boolean eligible(EntityPlayerMP p) {
        return p != null && !TRANSFERRING.contains(p.getUniqueID())
            && !p.isDead
            && p.getHealth() > 0
            && p.ridingEntity == null
            && p.riddenByEntity == null
            && p.playerNetServerHandler != null
            && p.playerNetServerHandler.netManager.isChannelOpen();
    }

    public static void message(EntityPlayerMP p, String suffix) {
        p.addChatMessage(new ChatComponentTranslation("gtsr.anchor." + suffix));
    }

    /** A player saved in the old dimension has no valid Y coordinate in the regenerated terrain. */
    public static boolean updateArrival(EntityPlayerMP player) {
        NBTTagCompound data = player.getEntityData();
        if (currentGeneration(data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG))) return false;
        if (player.worldObj instanceof WorldServer world && world.provider instanceof WorldProviderProsperityRuins) {
            // An active battle owns the player's landing and must retain its current binding.
            if (FictionTimeline.confined(world)) {
                updateGeneration(data);
                return false;
            }
            double[] point = findProsperityLanding(world, player);
            if (point == null) {
                message(player, "unsafe");
                return false;
            }
            player.playerNetServerHandler
                .setPlayerLocation(point[0], point[1], point[2], player.rotationYaw, player.rotationPitch);
            player.fallDistance = 0;
            player.motionX = player.motionY = player.motionZ = 0;
        }
        return updateGeneration(data);
    }

    static boolean currentGeneration(NBTTagCompound tag) {
        return tag.getInteger(GENERATION) == WorldProviderProsperityRuins.SAVE_GENERATION;
    }

    static boolean updateGeneration(NBTTagCompound data) {
        NBTTagCompound saved = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (currentGeneration(saved)) return false;
        SurveyTarget.clear(data);
        saved.setInteger(GENERATION, WorldProviderProsperityRuins.SAVE_GENERATION);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, saved);
        return true;
    }

    public static void mark(EntityPlayerMP p, ItemStack stack) {
        if (!eligible(p)) return;
        NBTTagCompound root = stack.getTagCompound();
        if (root == null) {
            root = new NBTTagCompound();
            stack.setTagCompound(root);
        }
        NBTTagCompound mark = new NBTTagCompound();
        mark.setInteger("dimension", p.dimension);
        if (p.worldObj.provider instanceof WorldProviderProsperityRuins)
            mark.setInteger(GENERATION, WorldProviderProsperityRuins.SAVE_GENERATION);
        mark.setDouble("x", p.posX);
        mark.setDouble("y", p.posY);
        mark.setDouble("z", p.posZ);
        mark.setFloat("yaw", p.rotationYaw);
        mark.setFloat("pitch", p.rotationPitch);
        mark.setString(
            "author",
            p.getUniqueID()
                .toString());
        root.setTag("gtsrAnchor", mark);
        p.inventoryContainer.detectAndSendChanges();
        message(p, "marked");
    }

    public static boolean recall(EntityPlayerMP p, ItemStack stack) {
        if (!eligible(p)) return false;
        if (FictionTimeline.confined(p.worldObj)) {
            message(p, "confined");
            return false;
        }
        if (!stack.hasTagCompound() || !stack.getTagCompound()
            .hasKey("gtsrAnchor", 10)) {
            message(p, "unmarked");
            return false;
        }
        NBTTagCompound m = stack.getTagCompound()
            .getCompoundTag("gtsrAnchor");
        long tick = now();
        if (COOLDOWN.getOrDefault(p.getUniqueID(), 0L) > tick) {
            message(p, "cooldown");
            return false;
        }
        // Missing or wrong-type numeric tags otherwise silently become an overworld/origin mark.
        if (!m.hasKey("dimension", 3) || !m.hasKey("x", 6)
            || !m.hasKey("y", 6)
            || !m.hasKey("z", 6)
            || !m.hasKey("yaw", 5)
            || !m.hasKey("pitch", 5)) {
            message(p, "unsafe");
            return false;
        }
        double x = m.getDouble("x"), y = m.getDouble("y"), z = m.getDouble("z");
        float yaw = m.getFloat("yaw"), pitch = m.getFloat("pitch");
        if (!Double.isFinite(x) || !Double.isFinite(y)
            || !Double.isFinite(z)
            || Math.abs(x) > 29999980
            || Math.abs(z) > 29999980
            || !Float.isFinite(yaw)
            || !Float.isFinite(pitch)) {
            message(p, "unsafe");
            return false;
        }
        WorldServer destination;
        double[] point;
        try {
            destination = destination(m.getInteger("dimension"));
            if (destination != null && destination.provider instanceof WorldProviderProsperityRuins
                && !currentGeneration(m)) {
                message(p, "old_mark");
                return false;
            }
            point = destination == null ? null : safeLanding(destination, p, x, y, z);
        } catch (RuntimeException failure) {
            // Cold chunk generation and mod collision callbacks can fail before any debit or movement.
            message(p, "failed");
            return false;
        }
        if (point == null) {
            message(p, "unsafe");
            return false;
        }
        if (!eligible(p)) return false;
        com.miaokatze.gtsr.common.items.SpacetimeAnchorBeacon.clampCharge(stack);
        if (ElectricItem.manager.discharge(stack, COST, 3, true, false, true) < COST) {
            message(p, "energy");
            return false;
        }
        // Own vanilla IElectricItem uses IC2's synchronous NBT manager: reserve by simulation, transfer, then commit.
        NBTTagCompound saved = (NBTTagCompound) stack.getTagCompound()
            .copy();
        WorldServer source = (WorldServer) p.worldObj;
        double sx = p.posX, sy = p.posY, sz = p.posZ;
        float oldYaw = p.rotationYaw, oldPitch = p.rotationPitch;
        try {
            move(p, destination, point, yaw, pitch);
            if (p.worldObj != destination || p.getDistanceSq(point[0], point[1], point[2]) > .01)
                throw new IllegalStateException("Transfer did not arrive");
            if (ElectricItem.manager.discharge(stack, COST, 3, true, false, false) < COST)
                throw new IllegalStateException("Charge reservation changed");
        } catch (RuntimeException failure) {
            stack.setTagCompound(saved);
            try {
                move(p, source, new double[] { sx, sy, sz }, oldYaw, oldPitch);
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            message(p, "failed");
            return false;
        }
        COOLDOWN.entrySet()
            .removeIf(e -> e.getValue() <= tick);
        COOLDOWN.put(p.getUniqueID(), tick + 600);
        SpacetimeEffects.burst(source, sx, sy, sz);
        SpacetimeEffects.burst(destination, point[0], point[1], point[2]);
        p.inventoryContainer.detectAndSendChanges();
        message(p, "success");
        return true;
    }

    public static boolean enterProsperity(EntityPlayerMP p) {
        return enterProsperity(p, true);
    }

    public static boolean enterProsperity(EntityPlayerMP p, boolean reportFailure) {
        if (!eligible(p) || Config.prosperityDimId < 0) return false;
        WorldServer w = prosperityDestination();
        if (w == null) {
            if (reportFailure) message(p, "failed");
            return false;
        }
        double[] point;
        try {
            point = findProsperityLanding(w, p);
        } catch (RuntimeException failure) {
            if (reportFailure) message(p, "failed");
            return false;
        }
        if (point == null) {
            if (reportFailure) message(p, "unsafe");
            return false;
        }
        WorldServer source = (WorldServer) p.worldObj;
        double x = p.posX, y = p.posY, z = p.posZ;
        float yaw = p.rotationYaw, pitch = p.rotationPitch;
        try {
            move(p, w, point, yaw, pitch);
            if (p.worldObj != w || p.getDistanceSq(point[0], point[1], point[2]) > .01)
                throw new IllegalStateException("Transfer did not arrive");
        } catch (RuntimeException failure) {
            try {
                move(p, source, new double[] { x, y, z }, yaw, pitch);
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            if (reportFailure) message(p, "failed");
            return false;
        }
        SpacetimeEffects.burst(source, x, y, z);
        SpacetimeEffects.burst(w, point[0], point[1], point[2]);
        return true;
    }

    private static WorldServer prosperityDestination() {
        int id = Config.prosperityDimId;
        GTSRDimensionDef def = DimensionRegistrar.defForDimension(id);
        if (def == null || def.getProviderClass() != WorldProviderProsperityRuins.class || !def.isMasterSwitchEnabled())
            return null;
        WorldServer world = destination(id);
        return WorldProviderProsperityRuins.owns(world) ? world : null;
    }

    /** Server-thread diagnostic entry; initializes only the already registered configured dimension. */
    public static double[] findProsperityLanding() {
        if (Config.prosperityDimId < 0) return null;
        WorldServer world = prosperityDestination();
        return world == null ? null : findProsperityLanding(world, null);
    }

    private static double[] findProsperityLanding(WorldServer world, EntityPlayerMP player) {
        net.minecraft.util.ChunkCoordinates arena = FictionTimeline.arenaSpawn(world);
        if (arena != null) return safeLanding(world, player, arena.posX + .5, arena.posY, arena.posZ + .5);
        java.util.List<int[]> columns = new java.util.ArrayList<>();
        for (int x = -32; x <= 32; x++) for (int z = -32; z <= 32; z++) {
            if (x * x + z * z <= 32 * 32) columns.add(new int[] { x, z });
        }
        // Squared distance of block centers to (0,0); the origin column wins equal-distance ties.
        columns.sort(
            java.util.Comparator
                .<int[]>comparingInt(c -> (2 * c[0] + 1) * (2 * c[0] + 1) + (2 * c[1] + 1) * (2 * c[1] + 1))
                .thenComparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        java.util.Set<Long> loaded = new java.util.HashSet<>();
        for (int[] column : columns) {
            int x = column[0], z = column[1];
            // Load before reading height/collision. Cold generation cannot consume a scan-time deadline.
            // The entity collision query expands its footprint, so include two blocks at chunk edges.
            for (int cx = (x - 2) >> 4; cx <= (x + 2) >> 4; cx++)
                for (int cz = (z - 2) >> 4; cz <= (z + 2) >> 4; cz++) {
                    long key = ((long) cx << 32) ^ (cz & 0xffffffffL);
                    if (loaded.add(key)) world.theChunkProviderServer.loadChunk(cx, cz);
                }
            int height = world.getHeightValue(x, z);
            // A fixed five-height surface window bounds CPU work without descending into caves.
            for (int y = height; y <= height + 2; y++)
                if (surfaceSafe(world, player, x + .5, y, z + .5)) return new double[] { x + .5, y, z + .5 };
            for (int y = height - 1; y >= height - 2; y--)
                if (surfaceSafe(world, player, x + .5, y, z + .5)) return new double[] { x + .5, y, z + .5 };
        }
        return null;
    }

    /** Checks the same exposed surface and safety predicate used by portal discovery; writes no terrain. */
    public static boolean verifyProsperityLanding(WorldServer world, double[] point) {
        return world != null && world.provider.dimensionId == Config.prosperityDimId
            && point != null
            && point.length == 3
            && Double.isFinite(point[0])
            && Double.isFinite(point[1])
            && Double.isFinite(point[2])
            && (point[0] - .5) * (point[0] - .5) + (point[2] - .5) * (point[2] - .5) <= 32 * 32
            && surfaceSafe(world, null, point[0], point[1], point[2]);
    }

    private static boolean surfaceSafe(WorldServer world, EntityPlayerMP player, double x, double y, double z) {
        if (y < 1 || y + 1.8 >= world.getActualHeight()) return false;
        int bx = MathHelper.floor_double(x), by = MathHelper.floor_double(y), bz = MathHelper.floor_double(z);
        Material floor = world.getBlock(bx, by - 1, bz)
            .getMaterial();
        return floor != Material.leaves && floor != Material.wood
            && world.canBlockSeeTheSky(bx, by, bz)
            && safe(world, player, x, y, z);
    }

    private static WorldServer destination(int dim) {
        if (!DimensionManager.isDimensionRegistered(dim)) return null;
        try {
            if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
        } catch (RuntimeException failure) {
            return null;
        }
        return DimensionManager.getWorld(dim);
    }

    /** Use the same collision, lava and headroom checks as anchor travel, without charging or changing an anchor. */
    public static boolean returnToArena(EntityPlayerMP player, WorldServer world, int x, int y, int z, long deadline) {
        if (!FictionTimeline.confined(world) || player.playerNetServerHandler == null || !player.isEntityAlive())
            return false;
        if (player.ridingEntity != null) player.mountEntity(null);
        if (player.riddenByEntity != null) player.riddenByEntity.mountEntity(null);
        if (!eligible(player)) return false;
        double[] landing = safeLanding(world, player, x + .5, y, z + .5, deadline);
        if (landing == null) return false;
        move(player, world, landing, player.rotationYaw, player.rotationPitch);
        return true;
    }

    /** An oath lamp may move a player within the cleared room's floor only, even when the centre is occupied. */
    public static boolean returnToRoom(EntityPlayerMP player, int x, int y, int z, float yaw) {
        if (!eligible(player) || !(player.worldObj instanceof WorldServer world)) return false;
        for (int cx = (x - 4) >> 4; cx <= (x + 4) >> 4; cx++)
            for (int cz = (z - 4) >> 4; cz <= (z + 4) >> 4; cz++) world.theChunkProviderServer.loadChunk(cx, cz);
        if (!world.checkChunksExist(x - 4, y - 1, z - 4, x + 4, y + 2, z + 4)) return false;
        for (int[] offset : LANDING_OFFSETS) {
            if (offset[1] != 0 || Math.abs(offset[0]) > 2 || Math.abs(offset[2]) > 2) continue;
            double px = x + .5 + offset[0], pz = z + .5 + offset[2];
            if (!safe(world, player, px, y, pz)) continue;
            if (!world
                .checkNoEntityCollision(AxisAlignedBB.getBoundingBox(px - .3, y, pz - .3, px + .3, y + 1.8, pz + .3)))
                continue;
            move(player, world, new double[] { px, y, pz }, yaw, 0);
            // Publish this landing to the next player's collision check, even within the same server tick.
            world.updateEntityWithOptionalForce(player, false);
            return true;
        }
        return false;
    }

    static double[] safeLanding(WorldServer w, EntityPlayerMP player, double x, double y, double z) {
        return safeLanding(w, player, x, y, z, System.nanoTime() + 250000000L);
    }

    private static double[] safeLanding(WorldServer w, EntityPlayerMP player, double x, double y, double z,
        long deadline) {
        int bx = MathHelper.floor_double(x), by = MathHelper.floor_double(y), bz = MathHelper.floor_double(z);
        // Include one-block hazard margin; no more than four chunks for this eleven-block footprint.
        for (int cx = (bx - 5) >> 4; cx <= (bx + 5) >> 4; cx++)
            for (int cz = (bz - 5) >> 4; cz <= (bz + 5) >> 4; cz++) {
                w.theChunkProviderServer.loadChunk(cx, cz);
            }
        for (int[] o : LANDING_OFFSETS) {
            if (System.nanoTime() > deadline) return null;
            double px = x + o[0], py = y + o[1], pz = z + o[2];
            if (safe(w, player, px, py, pz)) return new double[] { px, py, pz };
        }
        return null;
    }

    private static boolean safe(WorldServer w, EntityPlayerMP player, double x, double y, double z) {
        if (y < 1 || y + 1.8 >= w.getActualHeight()) return false;
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(x - .3, y, z - .3, x + .3, y + 1.8, z + .3);
        if (hasLandingCollision(w, player, box) || w.isAnyLiquid(box)) return false;
        int bx = MathHelper.floor_double(x), by = MathHelper.floor_double(y), bz = MathHelper.floor_double(z);
        for (int fx = MathHelper.floor_double(x - .3); fx <= MathHelper.floor_double(x + .3); fx++)
            for (int fz = MathHelper.floor_double(z - .3); fz <= MathHelper.floor_double(z + .3); fz++)
                if (!w.getBlock(fx, by - 1, fz)
                    .isSideSolid(w, fx, by - 1, fz, ForgeDirection.UP)) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 2; dy++) for (int dz = -1; dz <= 1; dz++) {
            Block b = w.getBlock(bx + dx, by + dy, bz + dz);
            Material m = b.getMaterial();
            if (m.isLiquid() || m == Material.fire
                || b == Blocks.cactus
                || b == Blocks.web
                || b == Blocks.portal
                || b == Blocks.end_portal) return false;
            String n = b.getUnlocalizedName()
                .toLowerCase(java.util.Locale.ROOT);
            if (n.contains("hazard") || n.contains("toxic") || n.contains("spike")) return false;
        }
        return true;
    }

    private static boolean hasLandingCollision(WorldServer world, EntityPlayerMP player, AxisAlignedBB box) {
        if (player != null) return !world.getCollidingBoundingBoxes(player, box)
            .isEmpty();
        // Vanilla's entity collision loop dereferences the querying entity. Diagnostics have no player.
        java.util.List<AxisAlignedBB> collisions = new java.util.ArrayList<>();
        for (int x = MathHelper.floor_double(box.minX); x <= MathHelper.floor_double(box.maxX); x++)
            for (int z = MathHelper.floor_double(box.minZ); z <= MathHelper.floor_double(box.maxZ); z++)
                for (int y = MathHelper.floor_double(box.minY) - 1; y <= MathHelper.floor_double(box.maxY); y++) {
                    world.getBlock(x, y, z)
                        .addCollisionBoxesToList(world, x, y, z, box, collisions, null);
                    if (!collisions.isEmpty()) return true;
                }
        for (Object candidate : world.getEntitiesWithinAABBExcludingEntity(null, box.expand(.25, .25, .25))) {
            AxisAlignedBB entityBox = ((Entity) candidate).getBoundingBox();
            if (entityBox != null && entityBox.intersectsWith(box)) return true;
        }
        return false;
    }

    private static void move(EntityPlayerMP p, WorldServer w, double[] point, float yaw, float pitch) {
        if (!eligible(p)) throw new IllegalStateException("Player cannot transfer");
        if (!TRANSFERRING.add(p.getUniqueID())) throw new IllegalStateException("Transfer in progress");
        try {
            // Forge's 1.7.10 teleporter skips destination insertion when leaving the End.
            if (p.dimension == 1 && p.dimension != w.provider.dimensionId) {
                if (!gregtech.api.util.GTUtility
                    .moveEntityToDimensionAtCoords(p, w.provider.dimensionId, point[0], point[1], point[2]))
                    throw new IllegalStateException("Failed to leave the End");
            } else if (p.dimension != w.provider.dimensionId) MinecraftServer.getServer()
                .getConfigurationManager()
                .transferPlayerToDimension(p, w.provider.dimensionId, new ExactTeleporter(w, point, yaw, pitch));
            p.playerNetServerHandler.setPlayerLocation(point[0], point[1], point[2], yaw, pitch);
            p.motionX = p.motionY = p.motionZ = 0;
            p.fallDistance = 0;
            SpacetimeAttraction.LANDING.transferred(p);
        } finally {
            TRANSFERRING.remove(p.getUniqueID());
        }
    }

    private static final class ExactTeleporter extends Teleporter {

        final double[] point;
        final float yaw, pitch;

        ExactTeleporter(WorldServer w, double[] p, float y, float t) {
            super(w);
            point = p;
            yaw = y;
            pitch = t;
        }

        @Override
        public void placeInPortal(Entity e, double x, double y, double z, float rotation) {
            e.setLocationAndAngles(point[0], point[1], point[2], yaw, pitch);
        }

        @Override
        public boolean placeInExistingPortal(Entity e, double x, double y, double z, float r) {
            return true;
        }

        @Override
        public boolean makePortal(Entity e) {
            return false;
        }

        @Override
        public void removeStalePortalLocations(long t) {}
    }
}
