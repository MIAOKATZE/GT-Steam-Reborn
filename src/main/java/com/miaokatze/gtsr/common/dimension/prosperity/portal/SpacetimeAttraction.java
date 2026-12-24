// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.portal;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeTravel;
import com.miaokatze.gtsr.common.items.HubTerminal;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;

/** Only the front approach captures players. Sneaking or flying always releases them. */
public final class SpacetimeAttraction {

    private static final String COOLDOWN = "gtsrSpacetimeCooldownUntil";
    // A respawned player may reuse the old numeric entity ID.
    private final Map<EntityPlayerMP, Approach> approaches = new IdentityHashMap<>();
    private World attractionWorld;

    private static final class Approach {

        final CoreTransferGate gate = new CoreTransferGate();
        boolean centred, raised, retained;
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
            if (!touching && !inApproach(
                local.xCoord,
                local.yCoord,
                local.zCoord,
                machine.coreLocalZ(),
                approaches.containsKey(player))) continue;
            processed++;
            Approach path = approaches.computeIfAbsent(player, ignored -> new Approach());
            if (touching) {
                path.retained = true;
                steer(player, 0, 0, 0);
                // Revalidate at contact and on actual retries. Never pin or teleport a player who has stepped away.
                path.gate.attempt(
                    now,
                    () -> machine.validatePortalForTravel()
                        && SpacetimeTravel.enterProsperity(player, path.gate.reportFailure(now)),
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
            path.retained = true;
            steer(player, dx, dy, dz);
        }
        approaches.entrySet()
            .removeIf(entry -> {
                if (!entry.getValue().retained) {
                    release(entry.getKey());
                    return true;
                }
                entry.getValue().retained = false;
                return false;
            });
    }

    static boolean inApproach(double x, double y, double z, double centreZ, boolean captured) {
        return Math.abs(x - 23.5) <= 4 && y >= 0 && y <= 26 && z <= 17 && z >= (captured || y >= 13 ? centreZ - .5 : 9);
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
        for (EntityPlayerMP player : approaches.keySet()) release(player);
        approaches.clear();
    }

    private void release(EntityPlayerMP player) {
        if (player.worldObj != attractionWorld || player.isDead) return;
        steer(player, 0, 0, 0);
        cooldown(player);
    }

    private static void cooldown(EntityPlayerMP player) {
        player.getEntityData()
            .setLong(COOLDOWN, player.worldObj.getTotalWorldTime() + 60);
    }
}
