// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;

final class SingularityWeaponFx {

    static final ChargeShader CHARGE = new ChargeShader();

    /** Auto-raise, unstable draw and the remote hand impulse use the same view as the weapon. */
    static void renderState(World world, float partial) {
        for (Object object : world.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (PortableWeapons.kind(p.getHeldItem()) != WeaponKind.SINGULARITY) continue;
            if (!p.isEntityAlive() || FieldMesh.eyeDistanceSquared(
                p.posX - RenderManager.renderPosX,
                p.posY - RenderManager.renderPosY,
                p.posZ - RenderManager.renderPosZ) > 48 * 48) continue;
            float remote = PortableWeaponClient.remoteProgress(p, partial);
            float charge = PortableWeaponClient.corePower(p, partial);
            if (charge <= 0 && (remote <= .11F || remote >= .28F)) continue;
            try (GlScope scope = new GlScope()) {
                WeaponView pose = WeaponView.held(p, WeaponKind.SINGULARITY, partial);
                Snapshot snapshot = PortableWeaponClient.snapshot(p);
                if (charge > 0) {
                    chargeStreams(
                        pose,
                        PortableWeaponClient.modelTime(p, partial),
                        snapshot != null && snapshot.ammoType == 1,
                        charge);
                } else {
                    Vec3 hand = PortableWeaponPlayerPose.leftHand(p, WeaponKind.SINGULARITY, partial);
                    Vec3 focus = pose.point(hand.addVector(.07, .21, -.025));
                    // A miniature of the projectile pinches shut at the same tenth tick as the distant core opens.
                    double open = FieldMesh.clamp((remote - .11) / .055);
                    double pinch = FieldMesh.clamp((remote - .17) / .065);
                    double radius = (.008 + .016 * open * (1 - pinch)) * pose.scale / .465;
                    double alpha = open * FieldMesh.clamp((.28 - remote) / .08);
                    horizon(
                        at(focus),
                        remote * 64 + pinch * 16,
                        radius,
                        snapshot != null && snapshot.remoteAmmoType == 1,
                        alpha);
                }
            }
        }
    }

    private static FieldMesh at(Vec3 center) {
        return new FieldMesh(
            center.xCoord - RenderManager.renderPosX,
            center.yCoord - RenderManager.renderPosY,
            center.zCoord - RenderManager.renderPosZ);
    }

    private static void horizon(FieldMesh mesh, double time, double radius, boolean critical, double alpha) {
        double opacity = alpha * FieldMesh.clamp((mesh.distance() - .14) * 5);
        PortableSingularityRenderer.drawCore(mesh, time, radius, radius * 4, critical, false, true, opacity);
    }

    private static void chargeStreams(WeaponView pose, double time, boolean critical, float progress) {
        // The core must clear the front shroud in the hip view. Only move the field, never the shot.
        double lead = .23 + .12 * progress;
        Vec3 tip = pose.muzzle(WeaponKind.SINGULARITY);
        FieldMesh mesh = at(
            tip.addVector(lead * pose.forward.xCoord, lead * pose.forward.yCoord, lead * pose.forward.zCoord));
        if (mesh.distance() < .24) return;
        int arms = FieldMesh.low() ? 2 : 3;
        int tint = PortableSingularityRenderer.color(critical);
        double radius = .016 + .032 * progress;
        // Thin tapered wakes curl into the bore. Their inner ends land on the growing horizon.
        mesh.begin(true);
        for (int i = 0; i < arms; i++) {
            for (int k = 0; k <= 12; k++) {
                double t = k / 12D;
                double a = i * FieldMesh.TAU / arms + time * .18 - 2.64 * t * t;
                double c = Math.cos(a), s = Math.sin(a);
                double r = radius + (.073 + .057 * progress) * Math.sin(Math.PI * (1 - t) * .80);
                double f = -lead * (1 - t);
                double dx = pose.right.xCoord * c + pose.up.xCoord * s;
                double dy = pose.right.yCoord * c + pose.up.yCoord * s;
                double dz = pose.right.zCoord * c + pose.up.zCoord * s;
                double x = r * dx + f * pose.forward.xCoord;
                double y = r * dy + f * pose.forward.yCoord;
                double z = r * dz + f * pose.forward.zCoord;
                double w = .004 + .010 * t;
                mesh.edge(
                    k,
                    x,
                    y,
                    z,
                    x + w * dx,
                    y + w * dy,
                    z + w * dz,
                    tint,
                    (.23 + .67 * progress) * (.4 + .6 * t),
                    0);
            }
        }
        mesh.draw();
        if (!CHARGE.draw(radius * 5.1, time / 20, progress, critical))
            horizon(mesh, time, radius, critical, .45 + .5 * progress);
    }
}
