// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import static com.miaokatze.gtsr.client.weapons.ContainmentFieldRenderer.ICE;
import static com.miaokatze.gtsr.client.weapons.ContainmentFieldRenderer.MINT;
import static com.miaokatze.gtsr.client.weapons.ContainmentFieldRenderer.TEAL;
import static com.miaokatze.gtsr.client.weapons.FieldMesh.TAU;
import static com.miaokatze.gtsr.client.weapons.FieldMesh.clamp;

import java.util.Arrays;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterHitboxes;
import com.miaokatze.gtsr.common.weapons.Effect;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

/** A continuous beam survives one missed four-tick refresh. Only the muzzle follows the player's pose. */
final class ContainmentBeam {

    static final int INTERVAL = WeaponMode.interval(WeaponKind.CONTAINMENT, WeaponMode.ALTERNATE);
    private static final int TIMEOUT = 2 * INTERVAL + 1;
    private int deadline;
    final EntityPlayer player;
    final boolean continuous;
    private final int slot;
    private final double[] contacts = new double[4];
    private final EntityLivingBase[] refractors = new EntityLivingBase[contacts.length];
    private int count;
    boolean released;
    int age;
    private Vec3 origin, end, tracedFrom, wall;
    private int tracedAge;

    ContainmentBeam(EntityPlayer player, Effect shot) {
        this.player = player;
        slot = player == null ? -1 : player.inventory.currentItem;
        continuous = shot.mode == WeaponMode.ALTERNATE;
        refresh(shot);
    }

    void refresh(Effect shot) {
        origin = Vec3.createVectorHelper(shot.x, shot.y, shot.z);
        // Even a one-block depth change can be a wall. Never blend through it from the old hit.
        end = Vec3.createVectorHelper(shot.ejectX, shot.ejectY, shot.ejectZ);
        age = -1;
        deadline = TIMEOUT;
        released = false;
        tracedFrom = null;
        Arrays.fill(refractors, 0, count, null);
        count = 0;
        if (continuous && player != null && attached() && !FieldMesh.low()) sampleContacts();
    }

    boolean attached() {
        return player == null || player.isEntityAlive() && player.inventory.currentItem == slot
            && PortableWeapons.kind(player.getHeldItem()) == WeaponKind.CONTAINMENT;
    }

    void release() {
        released = true;
        deadline = Math.min(deadline, age + 4);
    }

    /** Only a held, paid local beam may bridge a stalled receipt. The deadline is relative to the last shot. */
    void sustain(int paidTicks) {
        if (!continuous || released || age > INTERVAL) return;
        deadline = Math.max(TIMEOUT, Math.min(4 * INTERVAL + 1, paidTicks + 4));
    }

    // Transient refraction, not a damage receipt. Sample once per server pulse using the server's exact sweep.
    private void sampleContacts() {
        double length2 = origin.squareDistanceTo(end);
        if (length2 < .01) return;
        AxisAlignedBB sweep = AxisAlignedBB
            .getBoundingBox(origin.xCoord, origin.yCoord, origin.zCoord, origin.xCoord, origin.yCoord, origin.zCoord)
            .addCoord(end.xCoord - origin.xCoord, end.yCoord - origin.yCoord, end.zCoord - origin.zCoord)
            .expand(.4, .4, .4);
        int budget = 16;
        for (Object object : player.worldObj
            .getEntitiesWithinAABB(EntityLivingBase.class, EncounterHitboxes.candidates(sweep))) {
            EntityLivingBase target = (EntityLivingBase) object;
            if (target == player || !target.isEntityAlive() || !target.canBeCollidedWith()) continue;
            AxisAlignedBB box = EncounterHitboxes.attackBounds(target);
            if (!box.intersectsWith(sweep) || EntityContainmentField.behind(box, origin, end)) continue;
            if (--budget < 0) break;
            Vec3 hit = EntityWeaponProjectile.proximityIntercept(box, origin, end, .4);
            if (hit == null) continue;
            refractors[count] = target;
            contacts[count++] = Math.sqrt(origin.squareDistanceTo(hit) / length2);
            if (count == contacts.length) break;
        }
    }

    private static Vec3 obstruction(World world, Vec3 start, Vec3 finish) {
        MovingObjectPosition hit = world
            .func_147447_a(start.addVector(0, 0, 0), finish.addVector(0, 0, 0), false, true, false);
        return hit == null ? null : hit.hitVec;
    }

    static boolean stoppedEarly(double lengthSquared) {
        double range = EntityContainmentField.RANGE - .001;
        return lengthSquared < range * range;
    }

    static double contactPosition(double fraction, double fullLength, double visibleLength) {
        double distance = fraction * fullLength;
        return distance > .12 && distance + .12 < visibleLength ? distance / visibleLength : -1;
    }

    double strength(float partial) {
        return continuous ? clamp((deadline - age - partial) / 4) : clamp(1 - (age + partial) / 6);
    }

    void render(float partial) {
        World world = Minecraft.getMinecraft().theWorld;
        if (world == null || !attached() || player != null && player.worldObj != world) return;
        Vec3 muzzle = origin;
        if (player != null && continuous) {
            muzzle = WeaponView.held(player, WeaponKind.CONTAINMENT, partial)
                .muzzle(WeaponKind.CONTAINMENT);
            if (obstruction(world, WeaponPose.eye(player, partial), muzzle) != null) return;
        }
        // A new wall can arrive even with the gun perfectly still. Preserve the authoritative far limit.
        if (tracedFrom == null || tracedAge != age || tracedFrom.squareDistanceTo(muzzle) > 1e-10) {
            tracedFrom = muzzle;
            tracedAge = age;
            wall = obstruction(world, muzzle, end);
        }
        Vec3 target = wall == null ? end : wall;
        double dx = target.xCoord - muzzle.xCoord, dy = target.yCoord - muzzle.yCoord,
            dz = target.zCoord - muzzle.zCoord;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < .01) return;
        double time = player == null ? age + partial : PortableWeaponClient.modelTime(player, partial);
        try (GlScope scope = new GlScope()) {
            FieldMesh mesh = new FieldMesh(
                muzzle.xCoord - RenderManager.renderPosX,
                muzzle.yCoord - RenderManager.renderPosY,
                muzzle.zCoord - RenderManager.renderPosZ);
            double nearest = mesh.segmentDistance(dx, dy, dz);
            double power = strength(partial) * FieldMesh.attenuation(nearest, 96);
            if (power <= 0) return;
            GL11.glPushMatrix();
            try {
                GL11.glRotated(Math.toDegrees(Math.atan2(dx, dz)), 0, 1, 0);
                GL11.glRotated(-Math.toDegrees(Math.asin(dy / length)), 1, 0, 0);
                shaft(mesh, length, time, power, continuous, nearest > 48 || FieldMesh.low());
            } finally {
                GL11.glPopMatrix();
            }
            mesh.begin(true);
            mesh.flare(0, 0, 0, .112, MINT, .37 * power);
            if (count > 0 && !released && age + partial < INTERVAL) {
                double full = Math.sqrt(muzzle.squareDistanceTo(end));
                double pulse = power * clamp(1 - (age + partial) / INTERVAL);
                for (int i = 0; i < count; i++) {
                    EntityLivingBase lens = refractors[i];
                    if (!lens.isEntityAlive() || world.getEntityByID(lens.getEntityId()) != lens) continue;
                    double t = contactPosition(contacts[i], full, length);
                    if (t > 0) mesh.halo(dx * t, dy * t, dz * t, .052, .161, 0xFFE596, .83 * pulse, 0, 8);
                }
            }
            // A beam at its free-space range has no impact surface. A deployed field always has a center.
            if (wall != null || !continuous || stoppedEarly(origin.squareDistanceTo(end))) {
                double near = Math.max(0, 1 - .026 / length);
                double size = Math.min(length * .48, continuous ? .18 : .31);
                mesh.flare(dx * near, dy * near, dz * near, size, MINT, .76 * power);
                mesh.halo(dx * near, dy * near, dz * near, .53 * size, size, ICE, .44 * power, 0, 12);
            }
            mesh.draw();
        }
    }

    private static void shaft(FieldMesh mesh, double length, double time, double power, boolean continuous,
        boolean compact) {
        double radius = Math.min(length * .16, continuous ? .055 : .099) * (.83 + .17 * power);
        mesh.begin(false);
        planes(mesh, length, radius, 0x006C62, .48 * power, false);
        mesh.draw();
        mesh.begin(true);
        if (!compact) planes(mesh, length, radius * 1.76, TEAL, .092 * power, true);
        planes(mesh, length, radius * .47, ICE, .6 * power, false);
        if (!compact && length > .6) {
            int n = (int) Math.min(48, Math.max(6, length));
            for (int i = 0; i <= n; i++) {
                double t = (double) i / n, a = .54 * length * t - time * .65;
                double x = Math.cos(a) * radius, y = Math.sin(a) * radius;
                double strength = power * (.42 + .31 * Math.cos(1.5 * a));
                mesh.edge(i, x, y, t * length, x * 1.37, y * 1.37, t * length, MINT, strength, 0);
            }
        }
        mesh.draw();
    }

    private static void planes(FieldMesh mesh, double length, double radius, int color, double alpha, boolean feather) {
        for (int i = 0; i < (feather ? 6 : 3); i++) {
            double x = radius * Math.cos(i * TAU / 6), y = radius * Math.sin(i * TAU / 6);
            for (int j = 0; j <= 1; j++) {
                mesh.edge(
                    j,
                    feather ? 0 : -x,
                    feather ? 0 : -y,
                    length * j,
                    x,
                    y,
                    length * j,
                    color,
                    alpha,
                    feather ? 0 : alpha);
            }
        }
    }
}
