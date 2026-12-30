// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

/** Fixed player-foot volume. Neither the owner's movement nor a temporary loss of sight moves this boundary. */
final class Battlefield {

    static final int THRONE = 0, LEGACY_COURT = 55;
    final double x, y, z;
    final int radius;

    Battlefield(double x, double y, double z, int radius) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
    }

    static boolean eligible(World world, EntityPlayer player) {
        return player != null && player.worldObj == world
            && !(player instanceof FakePlayer)
            && player.isEntityAlive()
            && !player.capabilities.isCreativeMode
            && !player.capabilities.disableDamage
            // A closed or replaced session can still be listed until the network tick after World END.
            && (!(player instanceof EntityPlayerMP mp) || mp.playerNetServerHandler == null
                || ArenaFlight.connected(mp));
    }

    boolean contains(double px, double py, double pz) {
        double dx = px - x, dz = pz - z, dy = py - y;
        if (radius == LEGACY_COURT) return dx * dx + dz * dz + dy * dy <= LEGACY_COURT * LEGACY_COURT;
        if (!(dy >= -1 && dy <= 5)) return false;
        if (radius != THRONE) return dx * dx + dz * dz <= radius * radius;
        // The sealed rear and the west processional stairs are part of the tree, outside this fight.
        int u = (int) Math.floor(px) - (int) Math.floor(x);
        int v = (int) Math.floor(pz) - (int) Math.floor(z);
        return u >= -32 && u <= 8 && RoyalThroneCourt.onDeck(u, v);
    }

    boolean occupied(World world, EntityEncounterBase owner) {
        for (Object raw : world.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (owner != null ? owner.inBattlefield(p) : eligible(world, p) && contains(p.posX, p.posY, p.posZ))
                return true;
        }
        return false;
    }

    NBTTagCompound save() {
        NBTTagCompound n = new NBTTagCompound();
        n.setDouble("x", x);
        n.setDouble("y", y);
        n.setDouble("z", z);
        n.setInteger("radius", radius);
        return n;
    }

    static Battlefield read(NBTTagCompound n) {
        int radius = n.getInteger("radius");
        double x = n.getDouble("x"), y = n.getDouble("y"), z = n.getDouble("z");
        if (!n.hasKey("radius") || !(Math.abs(x) <= 30000000 && Math.abs(z) <= 30000000 && y >= 0 && y <= 255)
            || radius != THRONE && radius != LEGACY_COURT && radius != 26 && radius != 32 && radius != 36) return null;
        return new Battlefield(x, y, z, radius);
    }
}
