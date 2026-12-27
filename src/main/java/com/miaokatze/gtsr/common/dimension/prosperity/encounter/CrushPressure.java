// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;

/** One warned footprint. Walking out sheds the weight and the accumulated height for this beat. */
final class CrushPressure {

    private final AttributeModifier weight = new AttributeModifier(RoyalCrush.WEIGHT, "Royal pressure", -.375, 2)
        .setSaved(false);
    private final Map<EntityPlayer, Load> loads = new IdentityHashMap<>();

    private static final class Load {

        double peak, lastY = Double.POSITIVE_INFINITY;
        int stalled;
    }

    void press(EntityPlayer player, int elapsed) {
        IAttributeInstance speed = player.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
        if (speed.getModifier(RoyalCrush.WEIGHT) == null) speed.applyModifier(weight);
        Load load = loads.computeIfAbsent(player, ignored -> new Load());
        double height = clearance(player);
        load.peak = Math.max(load.peak, height);
        // S08 resets horizontal momentum too. Let ordinary movement packets carry the descent while it progresses.
        if (height == 0 || player.posY < load.lastY - .05) load.stalled = 0;
        else load.stalled++;
        if (height > 0 && (load.stalled >= 3 || elapsed >= RoyalCrush.LOAD - 3)) {
            lower(player, elapsed == RoyalCrush.LOAD - 1 ? height : Math.min(1.25, height));
            load.stalled = 0;
        }
        load.lastY = player.posY;
    }

    double strike(EntityPlayer player) {
        Load load = loads.get(player);
        double height = clearance(player);
        if (height > 0) lower(player, height);
        return load == null ? height : Math.max(load.peak, height);
    }

    void release(EntityPlayer player) {
        if (loads.remove(player) != null) removeWeight(player);
    }

    void clear() {
        for (EntityPlayer player : loads.keySet()) removeWeight(player);
        loads.clear();
    }

    private void removeWeight(EntityPlayer player) {
        IAttributeInstance speed = player.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
        if (speed.getModifier(RoyalCrush.WEIGHT) == weight) speed.removeModifier(weight);
    }

    // Sweep the whole footprint down to the first support, including partial blocks beneath either foot.
    private static double clearance(EntityPlayer player) {
        if (player.ridingEntity != null) return 0;
        player.fallDistance = 0;
        player.motionY = 0;
        AxisAlignedBB box = player.boundingBox;
        double dy = -8.001;
        for (AxisAlignedBB obstacle : player.worldObj.getCollidingBoundingBoxes(player, box.addCoord(0, dy, 0)))
            dy = obstacle.calculateYOffset(box, dy);
        return dy < -8 || dy >= -1e-6 ? 0 : -dy;
    }

    // Bypass moveEntity's fall callback. The king accounts for this height once at contact.
    private static void lower(EntityPlayer player, double distance) {
        double y = player.posY - distance;
        if (player instanceof EntityPlayerMP server && server.playerNetServerHandler != null)
            server.setPositionAndUpdate(player.posX, y, player.posZ);
        else player.setPosition(player.posX, y, player.posZ);
    }
}
