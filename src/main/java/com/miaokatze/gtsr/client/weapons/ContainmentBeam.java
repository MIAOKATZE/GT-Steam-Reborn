// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static com.miaokatze.gtsr.client.weapons.ContainmentFieldRenderer.ICE;
import static com.miaokatze.gtsr.client.weapons.ContainmentFieldRenderer.MINT;
import static com.miaokatze.gtsr.client.weapons.ContainmentFieldRenderer.TEAL;
import static com.miaokatze.gtsr.client.weapons.FieldMesh.TAU;
import static com.miaokatze.gtsr.client.weapons.FieldMesh.clamp;

import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.Effect;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;

/** A continuous beam survives one missed four-tick refresh. Only the muzzle follows the player's pose. */
final class ContainmentBeam {

    static final int INTERVAL = WeaponMode.interval(WeaponKind.CONTAINMENT, WeaponMode.ALTERNATE);
    final EntityPlayer player;
    final boolean continuous;
    int age;
    private Vec3 origin, end;

    ContainmentBeam(EntityPlayer player, Effect shot) {
        this.player = player;
        continuous = shot.mode == WeaponMode.ALTERNATE;
        refresh(shot);
    }

    void refresh(Effect shot) {
        origin = Vec3.createVectorHelper(shot.x, shot.y, shot.z);
        // Even a one-block depth change can be a wall. Never blend through it from the old hit.
        end = Vec3.createVectorHelper(shot.ejectX, shot.ejectY, shot.ejectZ);
        age = -1;
    }

    Vec3 endpoint(Vec3 muzzle) {
        if (player == null || muzzle.squareDistanceTo(origin) < .0001) return end;
        // The held model can move between pulses. A local trace may shorten but never extend this receipt.
        MovingObjectPosition hit = player.worldObj
            .func_147447_a(muzzle.addVector(0, 0, 0), end.addVector(0, 0, 0), false, true, false);
        return hit == null ? end : hit.hitVec;
    }

    double strength(float partial) {
        return continuous ? clamp((2 * INTERVAL + 1 - age - partial) / 4) : clamp(1 - (age + partial) / 6);
    }

    void render(float partial) {
        Vec3 muzzle = player == null || !continuous ? origin
            : WeaponView.held(player, WeaponKind.CONTAINMENT, partial)
                .muzzle(WeaponKind.CONTAINMENT);
        Vec3 target = endpoint(muzzle);
        double dx = target.xCoord - muzzle.xCoord, dy = target.yCoord - muzzle.yCoord,
            dz = target.zCoord - muzzle.zCoord;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < .01) return;
        double time = (player == null ? age : player.ticksExisted) + partial;
        try (GlScope scope = new GlScope()) {
            FieldMesh mesh = new FieldMesh(
                muzzle.xCoord - RenderManager.renderPosX,
                muzzle.yCoord - RenderManager.renderPosY,
                muzzle.zCoord - RenderManager.renderPosZ);
            double power = strength(partial) * FieldMesh.attenuation(mesh.segmentDistance(dx, dy, dz), 96);
            if (power <= 0) return;
            GL11.glPushMatrix();
            try {
                GL11.glRotated(Math.toDegrees(Math.atan2(dx, dz)), 0, 1, 0);
                GL11.glRotated(-Math.toDegrees(Math.asin(dy / length)), 1, 0, 0);
                shaft(mesh, length, time, power, continuous);
            } finally {
                GL11.glPopMatrix();
            }
            mesh.begin(true);
            mesh.flare(0, 0, 0, .18, MINT, .42 * power);
            // Pull the contact slightly towards the muzzle to keep its center on the visible side.
            double near = Math.max(0, 1 - .035 / length);
            mesh.flare(dx * near, dy * near, dz * near, continuous ? .4 : .8, MINT, .72 * power);
            mesh.halo(dx * near, dy * near, dz * near, .19, .26, ICE, .52 * power, 0, 20);
            mesh.draw();
        }
    }

    static void shaft(FieldMesh mesh, double length, double time, double power, boolean continuous) {
        double radius = (continuous ? .078 : .14) * (.83 + .17 * power);
        mesh.begin(false);
        planes(mesh, length, radius, 0x006C62, .48 * power, false);
        mesh.draw();
        mesh.begin(true);
        planes(mesh, length, radius * 2.1, TEAL, .14 * power, true);
        planes(mesh, length, radius * .47, ICE, .6 * power, false);
        int n = (int) Math.min(96, Math.max(12, length * 2));
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i <= n; i++) {
                double t = (double) i / n;
                double a = k * Math.PI + .65 * length * t - time * .65;
                double x = Math.cos(a) * radius, y = Math.sin(a) * radius;
                double w = 1.25 + .5 * Math.sin(a * 1.8);
                double strength = power * (.47 + .36 * Math.cos(2 * a));
                mesh.edge(i, x * w, y * w, t * length, x * (w + .43), y * (w + .43), t * length, MINT, strength, 0);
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
