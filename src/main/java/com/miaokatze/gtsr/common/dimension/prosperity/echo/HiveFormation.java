// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.List;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

/** One draw per cast. Preserve the chosen points through landings and late tracking. */
final class HiveFormation {

    // Left half of each row in half-blocks. The right half mirrors in reverse order.
    private static final int[][] RANKS = { { 28, 20, 24, 26, 20, 30, 14, 34, 8, 36, 3, 38 },
        { 30, 10, 26, 16, 22, 20, 16, 24, 10, 28, 4, 30 }, { 28, 0, 24, 6, 20, 10, 16, 14, 10, 18, 4, 22 },
        { 28, -10, 24, -4, 20, 0, 16, 4, 12, 10, 8, 14 } };
    private final EntityOldEcho owner;
    private final int skill;
    private final EchoKind kind;
    private final double dx, dz;
    private final List<EntityLivingBase> neighbors;
    final CombatGeometry[] sites;
    private int random;

    HiveFormation(EntityOldEcho owner, int skill, double dx, double dz, int seed) {
        this.owner = owner;
        this.skill = skill;
        this.dx = dx;
        this.dz = dz;
        kind = kind(skill);
        sites = new CombatGeometry[switch (skill) {
            case 1 -> 8;
            case 7 -> 15;
            case 8 -> 10;
            case 11 -> 4;
            default -> HiveClock.BEES;
        }];
        random = (seed + 1) * 0x9e3779b9 ^ skill * 0x741521f9;
        neighbors = owner.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, owner.boundingBox.expand(32, 4, 32));
        if (skill == 12) ranks();
        else if (skill == 11) guards();
        else lots();
    }

    static EchoKind kind(int skill) {
        return switch (skill) {
            case 7 -> EchoKind.DR04;
            case 8 -> EchoKind.DR14;
            case 11 -> EchoKind.DR09;
            default -> EchoKind.DR18;
        };
    }

    static int row(int skill, int index) {
        if (skill == 1) return index % 2;
        int lane = index % 12;
        return (index / 12 + Math.min(lane, 11 - lane)) % 3;
    }

    private double draw() {
        random = 1664525 * random + 1013904223;
        return (random >>> 8) / 16777216.;
    }

    private double jitter() {
        return Math.round((draw() - .5) * 9) / 10.;
    }

    private void lots() {
        int[] grid = new int[28];
        int n = 0;
        for (int i = 0; i < grid.length; i++) if (i != 12) grid[n++] = i;
        for (int i = 0; i < sites.length; i++) {
            int selected = (int) (draw() * n), point = grid[selected];
            System.arraycopy(grid, selected + 1, grid, selected, --n - selected);
            double x = -12 + 4 * (point / 4) + jitter(), z = 6 + 4 * (point % 4) + jitter();
            place(i, x, z, x < 0 ? -1 : 1, i % 3);
        }
    }

    private void guards() {
        for (int i = 0; i < 4; i++) {
            int side = i < 2 ? -1 : 1;
            boolean inner = i % 2 == 0;
            int x = inner ? 3 + (int) (draw() * 4) : 9 + (int) (draw() * 5);
            int z = inner ? 9 + (int) (draw() * 6) : 6 + (int) (draw() * 9);
            place(i, side * x, z, side, i % 2);
        }
    }

    private void ranks() {
        for (int i = 0; i < sites.length; i++) {
            int[] row = RANKS[i / 12];
            int side = i % 12 < 6 ? -1 : 1;
            int lane = Math.min(i % 12, 11 - i % 12);
            place(i, side * row[2 * lane] * .5, row[2 * lane + 1] * .5, side, lane);
        }
    }

    private void place(int index, double x, double z, int side, int lane) {
        // Search by increasing radius, never by repeatedly drawing until one fits.
        // A saved factory has narrower galleries than the generated floor. Ring eight reaches its open dais
        // even from the outer grid corners. Missing chunks still reject a candidate without loading it.
        for (int ring = 0; ring <= 8; ring++) {
            for (int i = 0; i < Math.max(1, 6 * ring); i++) {
                double angle = ring == 0 ? 0 : i * Math.PI / (3 * ring);
                double across = x + Math.sin(angle) * ring * 1.5, along = z + Math.cos(angle) * ring * 1.5;
                if (skill == 11 && side * across < 2) continue;
                double px = owner.posX + dz * across + dx * along;
                double pz = owner.posZ - dx * across + dz * along;
                if (occupied(index, px, pz)) continue;
                double py = floor(owner, kind, px, pz);
                if (Double.isNaN(py)) continue;
                double gate = side * (skill == 11 ? 4.21 + lane * 1.58 : 2.95);
                double ahead = skill == 11 ? 3 : 1;
                if (kind == EchoKind.DR18) {
                    // DC08's actual lamp radii, plus the open panel's outward stroke.
                    double reach = 6.06 - row(skill, index) * 1.16;
                    int port = skill == 1 ? (index / 2) % 2 == 0 ? -1 : 1 : side;
                    gate = port * reach * .8660254;
                    ahead = (skill == 12 && lane < 3 ? -.5 : .5) * reach;
                }
                double tx = owner.posX + gate * dz + ahead * dx;
                double tz = owner.posZ - gate * dx + ahead * dz;
                if (skill == 11 && !march(tx, tz, px, pz)) continue;
                if (kind == EchoKind.DR18 && !EchoCombatProjectile.loaded(owner.worldObj, tx, tz, px, pz)) continue;
                double radius = skill == 11 ? 2.1 : kind == EchoKind.DR18 ? 1 : 1.35;
                sites[index] = new CombatGeometry(CombatGeometry.POINT, px, py, pz, tx, tz, radius, 0);
                return;
            }
        }
    }

    private boolean occupied(int count, double x, double z) {
        double spacing = skill == 12 ? 1.15 : 3;
        for (int i = 0; i < count; i++) {
            CombatGeometry other = sites[i];
            if (other == null) continue;
            double ax = other.x - x, az = other.z - z;
            if (ax * ax + az * az < spacing * spacing - 1E-8) return true;
        }
        for (EntityLivingBase body : neighbors) {
            if (!body.isEntityAlive()) continue;
            double margin = .1 + (body.width + kind.width) * .5;
            if (skill == 8 && body instanceof EntityPlayer) margin = Math.max(margin, 1.4);
            if (Math.abs(body.posX - x) < margin && Math.abs(body.posZ - z) < margin) return true;
        }
        return false;
    }

    private boolean march(double x, double z, double ex, double ez) {
        int steps = (int) Math.ceil(Math.hypot(ex - x, ez - z) * 2);
        for (int i = 0; i < steps; i++) {
            double t = (double) i / steps;
            double y = floor(owner, kind, x + (ex - x) * t, z + (ez - z) * t);
            if (!(Math.abs(y - owner.posY) < .55)) return false;
        }
        return true;
    }

    /** Keep the whole hitbox on loaded paving. Never sample a neighboring chunk before checking it. */
    static double floor(EntityOldEcho owner, EchoKind kind, double x, double z) {
        World world = owner.worldObj;
        double w = kind.width * .5;
        if (owner.hasBattlefield() && !owner.battlefieldContains(x, owner.battlefieldY(), z)
            || !EchoCombatProjectile.loaded(world, x - w, z - w, x + w, z + w)) return Double.NaN;
        double y = CombatGeometry.groundY(world, x, owner.posY + 2, z);
        if (Math.abs(y - owner.posY) > 1 || y < 1
            || y > 252
            || owner.hasBattlefield() && !owner.battlefieldContains(x, y, z)) return Double.NaN;
        int base = (int) Math.floor(y - .001);
        double height = kind.flies() ? 2.6 : kind.height;
        for (int bx = (int) Math.floor(x - w); bx <= Math.floor(x + w); bx++) {
            for (int bz = (int) Math.floor(z - w); bz <= Math.floor(z + w); bz++) {
                AxisAlignedBB support = world.getBlock(bx, base, bz)
                    .getCollisionBoundingBoxFromPool(world, bx, base, bz);
                if (support == null || Math.abs(support.maxY - y) > .1) return Double.NaN;
                for (int by = base + 1; by < y + height; by++) {
                    AxisAlignedBB box = world.getBlock(bx, by, bz)
                        .getCollisionBoundingBoxFromPool(world, bx, by, bz);
                    if (box != null && box.maxY > y && box.minY < y + height || world.getBlock(bx, by, bz)
                        .getMaterial()
                        .isLiquid()) return Double.NaN;
                }
            }
        }
        return y;
    }
}
