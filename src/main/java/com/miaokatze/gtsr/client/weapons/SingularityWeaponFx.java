// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.miaokatzecore.client.fx.VoxelGeometry;

final class SingularityWeaponFx {

    /** Charge and remote crush. The only reload visual is the actual cartridge in SingularityModel. */
    static void renderState(World world, float partial) {
        for (Object object : world.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (PortableWeapons.kind(p.getHeldItem()) != WeaponKind.SINGULARITY) continue;
            if (!p.isEntityAlive() || FieldMesh.eyeDistanceSquared(
                p.posX - RenderManager.renderPosX,
                p.posY - RenderManager.renderPosY,
                p.posZ - RenderManager.renderPosZ) > 48 * 48) continue;
            float remote = PortableWeaponClient.remoteProgress(p, partial);
            float charge = PortableWeaponClient.chargeProgress(p, partial);
            if (charge <= 0 && remote <= 0) continue;
            try (GlScope scope = new GlScope()) {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glDepthMask(false);
                GL11.glTranslated(-RenderManager.renderPosX, -RenderManager.renderPosY, -RenderManager.renderPosZ);
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                Snapshot snapshot = PortableWeaponClient.snapshot(p);
                boolean critical = snapshot != null && snapshot.ammoType == 1;
                double time = p.ticksExisted + (double) partial;
                if (charge > 0) chargeStreams(p, partial, time, critical, charge);
                if (remote <= 0) continue;
                Vec3 hand = PortableWeaponPlayerPose.leftHand(p, WeaponKind.SINGULARITY, partial);
                stateCubes(
                    WeaponView.held(p, WeaponKind.SINGULARITY, partial)
                        .point(hand),
                    time,
                    snapshot != null && snapshot.remoteAmmoType == 1,
                    remote);
            }
        }
    }

    private static void chargeStreams(EntityPlayer player, float partial, double time, boolean critical,
        float progress) {
        WeaponView pose = WeaponView.held(player, WeaponKind.SINGULARITY, partial);
        Vec3 center = pose.muzzle(WeaponKind.SINGULARITY);
        // The bright tips converge at the physical bore, with their dim wakes ahead of the gun.
        int arms = FieldMesh.low() ? 2 : 3;
        GL11.glBegin(GL11.GL_LINES);
        try {
            for (int i = 0; i < arms; i++) {
                for (int k = 0; k < 6; k++) {
                    for (int j = 0; j < 2; j++) {
                        double t = (k + j) / 6D;
                        double a = i * FieldMesh.TAU / arms + time * .18 - 1.8 * t * t;
                        double radius = (.15 + .05 * progress) * (1 - .83 * t);
                        double r = radius * Math.cos(a), u = radius * Math.sin(a), f = .32 * (1 - t);
                        GL11.glColor4d(critical ? .75 : .46, critical ? .38 : .85, 1, (.2 + .7 * progress) * t);
                        GL11.glVertex3d(
                            center.xCoord + pose.right.xCoord * r + pose.up.xCoord * u + pose.forward.xCoord * f,
                            center.yCoord + pose.right.yCoord * r + pose.up.yCoord * u + pose.forward.yCoord * f,
                            center.zCoord + pose.right.zCoord * r + pose.up.zCoord * u + pose.forward.zCoord * f);
                    }
                }
            }
        } finally {
            GL11.glEnd();
        }
        GL11.glColor4d(.03, .015, .05, .86);
        VoxelGeometry.box(center.xCoord, center.yCoord, center.zCoord, .019 + .026 * progress);
    }

    private static void stateCubes(Vec3 center, double time, boolean critical, float progress) {
        double radius = .24 * (1 - progress) + .05;
        for (int cell = 0; cell < 4; cell++) {
            double a = time * .25 + cell * Math.PI / 2;
            double x = center.xCoord + Math.cos(a) * radius;
            double y = center.yCoord + Math.sin(a * 1.5) * radius * .5;
            double z = center.zCoord + Math.sin(a) * radius;
            cube(Vec3.createVectorHelper(x, y, z), critical, .05);
        }
    }

    private static void color(boolean critical) {
        GL11.glColor4f(critical ? .72F : 1, critical ? .3F : 1, 1, .4F);
    }

    private static void cube(Vec3 center, boolean critical, double halfSize) {
        color(critical);
        VoxelGeometry.box(center.xCoord, center.yCoord, center.zCoord, halfSize);
    }
}
