// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.portal;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingFallEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeTravel;
import com.miaokatze.gtsr.common.items.HubTerminal;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Only the front approach captures players. Sneaking or flying always releases them. */
public final class SpacetimeAttraction {

    private static final String COOLDOWN = "gtsrSpacetimeCooldownUntil";
    // A respawned player may reuse the old numeric entity ID.
    private final Map<EntityPlayerMP, Approach> approaches = new IdentityHashMap<>();
    private World attractionWorld;

    private static final class Approach {

        final CoreTransferGate gate = new CoreTransferGate();
        final double entryY;
        boolean centred, raised, retained;

        Approach(double entryY) {
            this.entryY = entryY;
        }
    }

    public void tick(MTESpacetimeCalibration machine, Vec3 centre) {
        if (!machine.isPortalActive()) {
            releaseAll();
            return;
        }
        attractionWorld = machine.getBaseMetaTileEntity()
            .getWorld();
        long now = attractionWorld.getTotalWorldTime();
        // Do not enumerate mobs, item stacks or XP orbs. The result is a snapshot, safe across dimension transfers.
        @SuppressWarnings("unchecked")
        List<EntityPlayerMP> nearby = attractionWorld.getEntitiesWithinAABB(
            EntityPlayerMP.class,
            AxisAlignedBB.getBoundingBox(
                centre.xCoord - 16,
                centre.yCoord - 26,
                centre.zCoord - 16,
                centre.xCoord + 16,
                centre.yCoord + 3,
                centre.zCoord + 16));
        if (nearby.isEmpty()) {
            releaseAll();
            return;
        }
        AxisAlignedBB core = AxisAlignedBB.getBoundingBox(
            centre.xCoord - .55,
            centre.yCoord - .55,
            centre.zCoord - .55,
            centre.xCoord + .55,
            centre.yCoord + .55,
            centre.zCoord + .55);
        int processed = 0;
        for (EntityPlayerMP player : nearby) {
            if (processed >= 64) break;
            if (player instanceof FakePlayer || player.worldObj != attractionWorld
                || player.isSneaking()
                || player.capabilities.isFlying
                || player.openContainer != player.inventoryContainer
                || player.getHeldItem() != null && player.getHeldItem()
                    .getItem() instanceof HubTerminal
                || !SpacetimeTravel.eligible(player)
                || player.getEntityData()
                    .getLong(COOLDOWN) > now)
                continue;
            Vec3 local = machine.worldToLocal(player.posX, player.posY, player.posZ);
            boolean touching = player.boundingBox.intersectsWith(core);
            Approach path = approaches.get(player);
            if (!inApproach(local.xCoord, local.yCoord, local.zCoord, machine.coreLocalZ(), path != null)) continue;
            processed++;
            if (path == null) path = new Approach(player.posY);
            if (touching) {
                path.retained = true;
                steer(player, 0, 0, 0);
                // Revalidate at contact and on actual retries. Never pin or teleport a player who has stepped away.
                CoreTransferGate gate = path.gate;
                gate.attempt(
                    now,
                    () -> machine.validatePortalForTravel()
                        && SpacetimeTravel.enterProsperity(player, gate.reportFailure(now)),
                    () -> {
                        cooldown(player);
                        approaches.remove(player);
                    });
                if (!machine.isPortalActive()) return;
                continue;
            }
            // First clear the projecting lip of the base, then arc inward over it towards the centre.
            path.centred |= Math.hypot(local.xCoord - 23.5, local.zCoord - 13) < .45;
            path.raised |= local.yCoord >= 13;
            double height = path.raised ? 24 : path.centred ? 13.5 : local.yCoord;
            Vec3 target = machine.localToWorld(23.5, height, path.raised ? machine.coreLocalZ() : 13);
            double dx = target.xCoord - player.posX, dz = target.zCoord - player.posZ;
            double scale = .34 / Math.max(.8, Math.hypot(dx, dz));
            dx *= scale;
            dz *= scale;
            double dy = Math.max(-.32, Math.min(.42, (target.yCoord - player.posY) * .5));
            if (!attractionWorld.getCollidingBoundingBoxes(player, player.boundingBox.addCoord(dx, dy, dz))
                .isEmpty()) continue;
            approaches.putIfAbsent(player, path);
            path.retained = true;
            steer(player, dx, dy, dz);
        }
        approaches.entrySet()
            .removeIf(entry -> {
                if (!entry.getValue().retained) {
                    release(entry.getKey(), entry.getValue());
                    return true;
                }
                entry.getValue().retained = false;
                return false;
            });
    }

    static boolean inApproach(double x, double y, double z, double centreZ, boolean captured) {
        // Direct side/rear contact and a pass over the core never acquire a lease.
        return Math.abs(x - 23.5) <= 4 && y >= 0 && y <= 26 && z <= 17 && z >= (captured ? centreZ - .5 : 9);
    }

    private static void steer(EntityPlayerMP player, double dx, double dy, double dz) {
        player.motionX = dx;
        player.motionY = dy;
        player.motionZ = dz;
        player.fallDistance = 0;
        player.velocityChanged = true;
    }

    public void releaseAll() {
        if (approaches.isEmpty()) return;
        approaches.forEach(this::release);
        approaches.clear();
    }

    private void release(EntityPlayerMP player, Approach path) {
        if (player.worldObj != attractionWorld || player.isDead) return;
        steer(player, 0, 0, 0);
        cooldown(player);
        double lift = player.posY - path.entryY;
        if (lift > 0 && !player.onGround && !player.capabilities.isFlying && SpacetimeTravel.eligible(player))
            LANDING.pending.put(player, new Descent(player.dimension, player.ticksExisted, player.posY, lift));
    }

    public static final Landing LANDING = new Landing();

    static final class Descent {

        private final int dimension, start;
        private final float lift;
        private double lowest;

        Descent(int dimension, int start, double y, double height) {
            this.dimension = dimension;
            this.start = start;
            lowest = y;
            lift = (float) Math.min(26, height);
        }

        boolean follows(int world, int tick, double y) {
            // Allow one final upward movement packet from the pull, never carry over through a fresh ascent.
            lowest = Math.min(lowest, y);
            return dimension == world && tick - start < 60 && y <= lowest + .75;
        }

        boolean expired(EntityPlayerMP player) {
            return !follows(player.dimension, player.ticksExisted, player.posY) || !SpacetimeTravel.eligible(player)
                || player.capabilities.isFlying
                || player.isOnLadder()
                || player.worldObj.isAnyLiquid(player.boundingBox);
        }

        float remaining(float distance) {
            return Math.max(0, distance - lift);
        }
    }

    /** Refund only height gained from this ascent, once, on the same player's immediate descent. */
    public static final class Landing {

        private final Map<EntityPlayerMP, Descent> pending = new IdentityHashMap<>();

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void land(LivingFallEvent event) {
            if (!(event.entity instanceof EntityPlayerMP player)) return;
            Descent drop = pending.remove(player);
            if (drop != null && !drop.expired(player)) event.distance = drop.remaining(event.distance);
        }

        @SubscribeEvent
        public void expire(TickEvent.ServerTickEvent event) {
            if (event.phase != TickEvent.Phase.END || pending.isEmpty()) return;
            pending.entrySet()
                .removeIf(
                    e -> e.getKey().onGround || e.getValue()
                        .expired(e.getKey()));
        }

        public void transferred(EntityPlayerMP player) {
            pending.remove(player);
        }

        public void reset() {
            pending.clear();
        }
    }

    private static void cooldown(EntityPlayerMP player) {
        player.getEntityData()
            .setLong(COOLDOWN, player.worldObj.getTotalWorldTime() + 60);
    }
}
