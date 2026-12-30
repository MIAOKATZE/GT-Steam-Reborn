// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

/** The severed elbow stops on solid geometry. A pillar inside the cable's radius never catches the head. */
final class FoundrySweep {

    private static final double INNER = FoundryClock.inner(8), OUTER = FoundryClock.outer(8);
    private static final double C = Math.cos(Math.toRadians(FoundryClock.halfArc(8)));
    private static final double S = Math.sin(Math.toRadians(FoundryClock.halfArc(8)));

    private FoundrySweep() {}

    static boolean blocked(World world, CombatGeometry origin, double fx, double fz, int tick) {
        double a = Math.toRadians(FoundryClock.angle(8, tick));
        double dx = fx * Math.cos(a) + fz * Math.sin(a), dz = fz * Math.cos(a) - fx * Math.sin(a);
        // Tangent planes enclose the full arc. Only query columns intersecting the actual annular sector.
        double near = INNER * C, half = OUTER * S;
        double x = origin.x + (near + OUTER) * .5 * dx, z = origin.z + (near + OUTER) * .5 * dz;
        double rx = Math.abs(dx) * (OUTER - near) * .5 + Math.abs(dz) * half;
        double rz = Math.abs(dz) * (OUTER - near) * .5 + Math.abs(dx) * half;
        for (int bx = (int) Math.floor(x - rx); bx <= x + rx; bx++) {
            for (int bz = (int) Math.floor(z - rz); bz <= z + rz; bz++) {
                double x0 = bx - origin.x, z0 = bz - origin.z;
                if (!overlaps(x0, z0, x0 + 1, z0 + 1, dx, dz)) continue;
                if (!world.getChunkProvider()
                    .chunkExists(bx >> 4, bz >> 4)) return true;
                for (int by = (int) Math.floor(origin.y); by < origin.y + 4; by++) {
                    AxisAlignedBB box = world.getBlock(bx, by, bz)
                        .getCollisionBoundingBoxFromPool(world, bx, by, bz);
                    if (box != null && box.maxY > origin.y + .15
                        && box.minY < origin.y + 4
                        && overlaps(
                            box.minX - origin.x,
                            box.minZ - origin.z,
                            box.maxX - origin.x,
                            box.maxZ - origin.z,
                            dx,
                            dz))
                        return true;
                }
            }
        }
        return false;
    }

    private static boolean overlaps(double x0, double z0, double x1, double z1, double dx, double dz) {
        double u = Math.max(x0, Math.min(0, x1)), v = Math.max(z0, Math.min(0, z1));
        if (u * u + v * v > OUTER * OUTER || Math.max(x0 * x0, x1 * x1) + Math.max(z0 * z0, z1 * z1) < INNER * INNER)
            return false;
        // A clipped cell either contains an end ray or touches the sector at a corner or its nearest point.
        return inside(u, v, dx, dz) || inside(x0, z0, dx, dz)
            || inside(x0, z1, dx, dz)
            || inside(x1, z0, dx, dz)
            || inside(x1, z1, dx, dz)
            || ray(x0, z0, x1, z1, dx * C - dz * S, dz * C + dx * S)
            || ray(x0, z0, x1, z1, dx * C + dz * S, dz * C - dx * S);
    }

    private static boolean inside(double x, double z, double dx, double dz) {
        double d2 = x * x + z * z;
        return d2 >= INNER * INNER && d2 <= OUTER * OUTER && Math.abs(x * dz - z * dx) * C <= (x * dx + z * dz) * S;
    }

    private static boolean ray(double x0, double z0, double x1, double z1, double dx, double dz) {
        double start = INNER, end = OUTER;
        if (Math.abs(dx) > 1E-9) {
            start = Math.max(start, (dx < 0 ? x1 : x0) / dx);
            end = Math.min(end, (dx < 0 ? x0 : x1) / dx);
        } else if (x0 > 0 || x1 < 0) return false;
        if (Math.abs(dz) > 1E-9) {
            start = Math.max(start, (dz < 0 ? z1 : z0) / dz);
            end = Math.min(end, (dz < 0 ? z0 : z1) / dz);
        } else if (z0 > 0 || z1 < 0) return false;
        return start <= end;
    }
}
