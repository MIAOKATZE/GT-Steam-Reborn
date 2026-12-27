// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** One hive's live projectiles share cancellation and a two-point sound budget. Damage is per projectile. */
final class HiveSpores {

    private final EntityOldEcho hive;
    private boolean cancelled;
    private int lastBurst = -100, bursts;
    private double burstX, burstY, burstZ;

    HiveSpores(EntityOldEcho hive) {
        this.hive = hive;
    }

    void cancel() {
        cancelled = true;
    }

    boolean active() {
        return !cancelled && hive.isEntityAlive()
            && hive.getPhaseLockTicks() == 0
            && hive.worldObj.getEntityByID(hive.getEntityId()) == hive;
    }

    void fire(int skill, int step, double forwardX, double forwardZ, double tx, double ty, double tz) {
        // The DC-08 launcher face is on local -Z. Rotation is committed at windup, not retargeted on release.
        double mx = hive.posX + forwardX * HiveClock.MOUTH_FORWARD;
        double my = hive.posY + HiveClock.MOUTH_Y;
        double mz = hive.posZ + forwardZ * HiveClock.MOUTH_FORWARD;
        int count = skill == 3 ? 6 + 2 * step : 4;
        boolean released = false;
        for (int i = 0; i < count && active(); i++) {
            double x, z;
            if (skill == 2) {
                x = tx + (i % 2 == 0 ? -1.5 : 1.5);
                z = tz + (i < 2 ? -1.5 : 1.5);
            } else if (skill == 3) {
                double angle = (i + .5 * step) * Math.PI * 2 / count;
                double radius = 4 + step * 4;
                x = hive.posX + Math.cos(angle) * radius;
                z = hive.posZ + Math.sin(angle) * radius;
            } else {
                double ax = i == 0 ? forwardX : i == 1 ? -forwardZ : i == 2 ? -forwardX : forwardZ;
                double az = i == 0 ? forwardZ : i == 1 ? forwardX : i == 2 ? -forwardZ : -forwardX;
                double radius = 5 + step * 5, offset = step % 2 == 0 ? -1.5 : 1.5;
                x = hive.posX + ax * radius - az * offset;
                z = hive.posZ + az * radius + ax * offset;
            }
            if (!hive.worldObj.getChunkProvider()
                .chunkExists(((int) Math.floor(x)) >> 4, ((int) Math.floor(z)) >> 4)) continue;
            double y = skill == 2 ? ty : hive.posY;
            if (EchoCombatProjectile
                .fire(hive, mx, my, mz, x, y + .2, z, 1.05, 8 + hive.getCombatPhase(), 2, 0, 3, this) && !released) {
                released = true;
                hive.worldObj.playSoundEffect(mx, my, mz, "gtsr:hive.release", 2.2F, 1F);
            }
        }
    }

    void burst(double x, double y, double z) {
        int now = hive.ticksExisted;
        if (now - lastBurst >= 3) {
            lastBurst = now;
            bursts = 0;
            burstX = x;
            burstY = y;
            burstZ = z;
        }
        double dx = x - burstX, dy = y - burstY, dz = z - burstZ;
        if (bursts >= 2 || bursts == 1 && dx * dx + dy * dy + dz * dz < 36) return;
        hive.worldObj.playSoundEffect(x, y, z, "gtsr:hive.spore", .66F, bursts == 0 ? 1F : 1.04F);
        bursts++;
    }
}
