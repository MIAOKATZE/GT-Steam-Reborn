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
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.Effect;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

/** A continuous beam survives one missed four-tick refresh. Only the muzzle follows the player's pose. */
final class ContainmentBeam {

    static final int INTERVAL = WeaponMode.interval(WeaponKind.CONTAINMENT, WeaponMode.ALTERNATE);
    final EntityPlayer player;
    final boolean continuous;
    int age;
    private Vec3 origin, previous, end;

    ContainmentBeam(EntityPlayer player, Effect shot) {
        this.player = player;
        continuous = shot.mode == WeaponMode.ALTERNATE;
        refresh(shot);
    }

    void refresh(Effect shot) {
        origin = Vec3.createVectorHelper(shot.x, shot.y, shot.z);
        Vec3 next = Vec3.createVectorHelper(shot.ejectX, shot.ejectY, shot.ejectZ);
        // A sudden change in hit depth, e.g. entering cover, should never leave a long segment through a wall.
        previous = end == null || end.squareDistanceTo(next) > 144 ? next : endpoint(1);
        end = next;
        age = -1;
    }

    private Vec3 endpoint(float partial) {
        double t = clamp((age + partial) / 2);
        return previous.addVector(
            (end.xCoord - previous.xCoord) * t,
            (end.yCoord - previous.yCoord) * t,
            (end.zCoord - previous.zCoord) * t);
    }

    double strength(float partial) {
        return continuous ? clamp((2 * INTERVAL + 1 - age - partial) / 4) : clamp(1 - (age + partial) / 6);
    }

    void render(float partial) {
        Vec3 muzzle = player == null ? origin
            : PortableWeaponRenderer
                .viewPoint(player, partial, WeaponPose.muzzle(player, WeaponKind.CONTAINMENT, partial));
        Vec3 target = endpoint(partial);
        double dx = target.xCoord - muzzle.xCoord, dy = target.yCoord - muzzle.yCoord,
            dz = target.zCoord - muzzle.zCoord;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < .01) return;
        double power = strength(partial), time = (player == null ? age : player.ticksExisted) + partial;
        try (GlScope scope = new GlScope()) {
            FieldMesh mesh = new FieldMesh(
                muzzle.xCoord - RenderManager.renderPosX,
                muzzle.yCoord - RenderManager.renderPosY,
                muzzle.zCoord - RenderManager.renderPosZ);
            GL11.glPushMatrix();
            try {
                GL11.glRotated(Math.toDegrees(Math.atan2(dx, dz)), 0, 1, 0);
                GL11.glRotated(-Math.toDegrees(Math.asin(dy / length)), 1, 0, 0);
                shaft(mesh, length, time, power, continuous);
            } finally {
                GL11.glPopMatrix();
            }
            mesh.begin(true);
            mesh.flare(0, 0, 0, .32, MINT, .65 * power);
            mesh.flare(dx, dy, dz, continuous ? .78 : 1.6, MINT, power);
            mesh.halo(dx, dy, dz, .28, .38, ICE, .55 * power, 0, 24);
            mesh.draw();
        }
    }

    static void shaft(FieldMesh mesh, double length, double time, double power, boolean continuous) {
        double radius = (continuous ? .12 : .21) * (.83 + .17 * power);
        mesh.begin(false);
        planes(mesh, length, radius, 0x006C62, .48 * power, false);
        mesh.draw();
        mesh.begin(true);
        planes(mesh, length, radius * 2.6, TEAL, .24 * power, true);
        planes(mesh, length, radius * .54, ICE, .77 * power, false);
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
