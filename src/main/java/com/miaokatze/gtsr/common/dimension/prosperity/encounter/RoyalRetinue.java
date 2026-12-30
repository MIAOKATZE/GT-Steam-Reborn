// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;

/** The death mask belongs to a battle, not the list of currently loaded entities or the native barracks. */
final class RoyalRetinue {

    static final long ALL = (1L << RoyalTechniques.SEATS) - 1;
    // West court depth -8..32 and transverse offset -34..34. A coprime stride visits every column.
    private static final int DEPTH = 41, COLUMNS = DEPTH * 69, PROBES = 192;
    final SummonVoices voices = new SummonVoices();
    private final Map<UUID, Integer> roster = new HashMap<>();
    private final EntityResidualOathguard[] guards = new EntityResidualOathguard[RoyalTechniques.SEATS];
    private final UUID[] owners = new UUID[RoyalTechniques.SEATS];
    private final float[] savedHealth = new float[RoyalTechniques.SEATS];
    private final int[] chunkX = new int[RoyalTechniques.SEATS], chunkZ = new int[RoyalTechniques.SEATS];
    private final byte[] missing = new byte[RoyalTechniques.SEATS];
    private int reserveCursor, probes;
    private long fallen;
    // 0 = kneeling, 1 = first IV cast, 2 = awake (even after the last death).
    private int decree;

    int remaining() {
        return RoyalTechniques.SEATS - Long.bitCount(fallen);
    }

    boolean sealed() {
        return decree != 0 && fallen != ALL;
    }

    boolean called() {
        return decree != 0;
    }

    boolean awake() {
        return decree == 2;
    }

    boolean owns(UUID id) {
        return roster.containsKey(id);
    }

    /** A copied UUID must not spend the live actor's seat, including before its first AI tick. */
    boolean accepts(EntityResidualOathguard guard) {
        Integer seat = roster.get(guard.getUniqueID());
        if (seat == null || seat != guard.royalSeat()) return false;
        EntityResidualOathguard current = guards[seat];
        if (current == guard) return true;
        World world = guard.worldObj;
        if (current != null && world.getEntityByID(current.getEntityId()) == current
            || world.getEntityByID(guard.getEntityId()) != guard) return false;
        remember(guard, seat);
        return true;
    }

    boolean died(UUID id) {
        if (!awake()) return false;
        Integer seat = roster.remove(id);
        if (seat == null) return false;
        fallen |= 1L << seat;
        guards[seat] = null;
        owners[seat] = null;
        return true;
    }

    void call(EntitySilentKing king) {
        decree = 1;
        maintain(king, null);
    }

    void awaken(EntitySilentKing king, EntityPlayer target) {
        decree = 2;
        maintain(king, target);
    }

    private void remember(EntityResidualOathguard guard, int seat) {
        guards[seat] = guard;
        savedHealth[seat] = guard.getHealth();
        // Never record a foreign destination as a chunk the court has to wait for.
        boolean local = guard.onDeck();
        chunkX[seat] = (int) Math.floor(local ? guard.posX : guard.anchorX) >> 4;
        chunkZ[seat] = (int) Math.floor(local ? guard.posZ : guard.anchorZ) >> 4;
        missing[seat] = 0;
    }

    /** Rebind persisted bodies before filling a genuinely vacant seat. Never load a chunk for a repair. */
    void maintain(EntitySilentKing king, EntityPlayer target) {
        if (fallen == ALL) return;
        // Shared by the entire roster, once per maintenance pass (normally every 40 ticks).
        probes = PROBES;
        World world = king.worldObj;
        boolean lookup = false;
        for (int seat = 0; seat < guards.length; ++seat) {
            if (owners[seat] == null) continue;
            EntityResidualOathguard g = guards[seat];
            if (g != null && g.isEntityAlive() && world.getEntityByID(g.getEntityId()) == g) {
                g.recall(king);
                continue;
            }
            if (g != null) remember(g, seat);
            guards[seat] = null;
            lookup = true;
        }
        if (lookup) for (Object e : world.loadedEntityList) {
            if (!(e instanceof EntityResidualOathguard g) || !g.isKingSummon(king.getUniqueID()) || !g.isEntityAlive())
                continue;
            if (accepts(g)) g.recall(king);
        }
        for (int seat = 0; seat < guards.length; ++seat) {
            if ((fallen & 1L << seat) != 0) continue;
            EntityResidualOathguard g = guards[seat];
            if (g == null) {
                // During chunk delivery the owner and body can arrive tens of ticks apart. A lost body is
                // re-seated with its prior health, never credited as a death. Its old UUID is retired.
                if (owners[seat] != null && (!world.getChunkProvider()
                    .chunkExists(chunkX[seat], chunkZ[seat]) || missing[seat] < 4 && ++missing[seat] < 4)) continue;
                g = seat(king, seat);
            }
            if (g != null && awake() && g.isKingSummonDormant()) g.activateKingSummon(target);
        }
    }

    private EntityResidualOathguard seat(EntitySilentKing king, int seat) {
        World w = king.worldObj;
        double heading = Math.toRadians(king.getHomeYaw() + 90), dx = Math.cos(heading), dz = Math.sin(heading);
        // The two original aisles are level. The inner fallbacks cover older trees and obstructed saves.
        for (int attempt = 0; attempt < 8 || probes > 0; ++attempt) {
            double side, depth;
            if (attempt < 4) {
                side = RoyalTechniques.seatX(seat);
                side += Math.signum(side) * switch (attempt) {
                    case 1 -> 4.4;
                    case 2 -> -4.4;
                    case 3 -> -8.8;
                    default -> 0;
                };
                depth = RoyalTechniques.seatZ(seat);
            } else if (attempt < 8) {
                side = (seat % 2 == 0 ? -1 : 1) * (4 + (seat / 13 + attempt - 4) * 2.1);
                depth = 4 + (seat % 13) * 1.8;
            } else {
                probes--;
                reserveCursor = (reserveCursor + 97) % COLUMNS;
                side = reserveCursor / DEPTH - 34;
                depth = reserveCursor % DEPTH - 8;
            }
            double x = king.posX + dx * depth + dz * side;
            double z = king.posZ + dz * depth - dx * side;
            if (!king.battlefieldContains(x, king.posY, z)
                || !EchoCombatProjectile.loaded(w, x - .61, z - .61, x + .61, z + .61)) continue;
            double y = king.guardSurface(x, z);
            if (y < 0 || !king.battlefieldContains(x, y, z)) continue;
            AxisAlignedBB body = AxisAlignedBB.getBoundingBox(x - .6, y + .01, z - .6, x + .6, y + 2.5, z + .6);
            if (!w.getCollidingBoundingBoxes(king, body)
                .isEmpty() || w.isAnyLiquid(body) || !w.checkNoEntityCollision(body)) continue;
            EntityResidualOathguard guard = new EntityResidualOathguard(w);
            guard.initialize(king.getEncounterId(), -1, x, y, z);
            guard.setHomeYaw((float) Math.toDegrees(Math.atan2(x - king.posX, king.posZ - z)));
            guard.takeSeat(king, seat);
            if (savedHealth[seat] > 0) guard.restoreSeatHealth(savedHealth[seat]);
            if (!w.spawnEntityInWorld(guard)) return null;
            if (owners[seat] != null) roster.remove(owners[seat]);
            owners[seat] = guard.getUniqueID();
            roster.put(owners[seat], seat);
            remember(guard, seat);
            return guard;
        }
        return null;
    }

    void dismiss(EntitySilentKing king) {
        for (Object e : king.worldObj.loadedEntityList) {
            if (e instanceof EntityResidualOathguard g && g.isKingSummon(king.getUniqueID())) g.setDead();
        }
        clear();
    }

    private void clear() {
        roster.clear();
        Arrays.fill(guards, null);
        Arrays.fill(owners, null);
        Arrays.fill(savedHealth, 0);
        Arrays.fill(missing, (byte) 0);
        reserveCursor = probes = 0;
        decree = 0;
        fallen = 0;
    }

    void save(NBTTagCompound n) {
        n.setInteger("royalDecree", decree);
        n.setLong("royalDeadSeats", fallen);
        NBTTagList seats = new NBTTagList();
        for (int i = 0; i < guards.length; ++i) {
            if (owners[i] == null) continue;
            if (guards[i] != null) remember(guards[i], i);
            NBTTagCompound entry = new NBTTagCompound();
            entry.setInteger("seat", i);
            entry.setString("body", owners[i].toString());
            entry.setFloat("hp", savedHealth[i]);
            entry.setInteger("chunkX", chunkX[i]);
            entry.setInteger("chunkZ", chunkZ[i]);
            seats.appendTag(entry);
        }
        n.setTag("royalSeats", seats);
    }

    void read(NBTTagCompound n, int phase) {
        clear();
        // A save in the salute resumes with the same awakened roster, never a second decree or a silent shield.
        if (phase == 4 && n.getInteger("royalDecree") > 0) {
            decree = 2;
            fallen = n.getLong("royalDeadSeats") & ALL;
        }
        NBTTagList seats = n.getTagList("royalSeats", 10);
        for (int i = 0; i < Math.min(seats.tagCount(), guards.length); ++i) {
            NBTTagCompound entry = seats.getCompoundTagAt(i);
            int seat = entry.getInteger("seat");
            if (seat < 0 || seat >= guards.length || owners[seat] != null || (fallen & 1L << seat) != 0) continue;
            try {
                UUID id = UUID.fromString(entry.getString("body"));
                if (roster.putIfAbsent(id, seat) != null) continue;
                owners[seat] = id;
                savedHealth[seat] = entry.getFloat("hp");
                chunkX[seat] = entry.getInteger("chunkX");
                chunkZ[seat] = entry.getInteger("chunkZ");
            } catch (IllegalArgumentException ignored) {
                // Invalid identity leaves a vacant seat, not a credited death.
            }
        }
    }
}
