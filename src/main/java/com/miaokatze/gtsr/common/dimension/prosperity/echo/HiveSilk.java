// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;

/** Ten consecutive contacts tighten a strand. Eight free ticks release it, even after the lane has faded. */
public final class HiveSilk {

    static final UUID ID = UUID.fromString("684094e3-c2e1-4858-8663-5511115c9d3b");
    private final AttributeModifier thread = new AttributeModifier(ID, "Hive silk", -.15, 2).setSaved(false);
    private final Map<EntityPlayer, Knot> knots = new IdentityHashMap<>();

    private static final class Knot {

        int last, count;
        boolean caught;
    }

    private static IAttributeInstance speed(EntityPlayer player) {
        return player.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
    }

    public static boolean caught(EntityPlayer player) {
        return speed(player).getModifier(ID) != null;
    }

    void touch(EntityPlayer player, int tick) {
        Knot knot = knots.computeIfAbsent(player, ignored -> new Knot());
        if (tick == knot.last) return;
        if (tick > knot.last + 1) knot.count = 0;
        knot.last = tick;
        if (++knot.count >= 10 || knot.caught) {
            knot.caught = true;
            IAttributeInstance speed = speed(player);
            if (speed.getModifier(ID) == null) speed.applyModifier(thread);
        }
    }

    void release(EntityOldEcho owner, int tick) {
        Iterator<Map.Entry<EntityPlayer, Knot>> iterator = knots.entrySet()
            .iterator();
        while (iterator.hasNext()) {
            Map.Entry<EntityPlayer, Knot> entry = iterator.next();
            Knot knot = entry.getValue();
            EntityPlayer player = entry.getKey();
            if (owner != null && tick - knot.last < (knot.caught ? 8 : 1)
                && owner.inBattlefield(player)
                && owner.worldObj.playerEntities.contains(player)) continue;
            if (knot.caught && speed(player).getModifier(ID) == thread) speed(player).removeModifier(thread);
            iterator.remove();
        }
    }
}
