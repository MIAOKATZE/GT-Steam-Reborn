// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

/** Server and client use the same trajectory. Only the disk or swept needle can inflict damage. */
final class HiveSpores {

    private HiveSpores() {}

    /** Sweep one locked arc segment. The disk, never the projectile, owns the only damage event. */
    static boolean clear(EntityOldEcho hive, CombatGeometry g, int beat, int tick) {
        double u = HiveClock.flight(beat, tick);
        if (u <= 0) return true;
        double v = HiveClock.flight(beat, tick - 1);
        double dx = g.x - g.tx, dz = g.z - g.tz;
        double x = g.tx + dx * u, z = g.tz + dz * u;
        if (hive.hasBattlefield() && !hive.battlefieldContains(x, hive.battlefieldY(), z)) return false;
        return EchoCombatProjectile.loaded(hive.worldObj, g.tx + dx * v, g.tz + dz * v, x, z)
            && hive.worldObj.rayTraceBlocks(
                Vec3.createVectorHelper(g.tx + dx * v, g.y + HiveClock.height(beat, v), g.tz + dz * v),
                Vec3.createVectorHelper(x, g.y + HiveClock.height(beat, u), z)) == null;
    }

    static boolean reaches(EntityOldEcho hive, CombatGeometry g, EntityPlayer player) {
        return EchoCombatProjectile.loaded(hive.worldObj, g.x, g.z, player.posX, player.posZ)
            && hive.worldObj.rayTraceBlocks(
                Vec3.createVectorHelper(g.x, g.y + .42, g.z),
                Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ)) == null;
    }

    static boolean clear(EntityOldEcho owner, CombatGeometry g, int skill, int beat, int age) {
        if (skill == HiveClock.SPORE) return clear(owner, g, beat, age + HiveClock.contact(skill, beat));
        int launch = skill == 4 ? -31 : skill == 14 ? -33 : -8;
        if (age < launch) return true;
        int before = Math.max(launch, age - 1);
        double x0, z0, x, z;
        if (skill == 13) {
            x0 = HiveClock.needle(g.x, g.tx, owner.posX, before);
            z0 = HiveClock.needle(g.z, g.tz, owner.posZ, before);
            x = HiveClock.needle(g.x, g.tx, owner.posX, age);
            z = HiveClock.needle(g.z, g.tz, owner.posZ, age);
        } else {
            double v = HiveClock.travel(skill, before), u = HiveClock.travel(skill, age);
            double dx = g.x - g.tx, dz = g.z - g.tz;
            x0 = g.tx + dx * v;
            z0 = g.tz + dz * v;
            x = g.tx + dx * u;
            z = g.tz + dz * u;
        }
        if (owner.hasBattlefield() && !owner.battlefieldContains(x, owner.battlefieldY(), z)) return false;
        return EchoCombatProjectile.loaded(owner.worldObj, x0, z0, x, z) && owner.worldObj.rayTraceBlocks(
            Vec3.createVectorHelper(x0, g.y + HiveClock.altitude(skill, before), z0),
            Vec3.createVectorHelper(x, g.y + HiveClock.altitude(skill, age), z)) == null;
    }
}
