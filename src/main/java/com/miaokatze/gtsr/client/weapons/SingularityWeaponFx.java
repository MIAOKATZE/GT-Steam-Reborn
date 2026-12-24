// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

final class SingularityWeaponFx {

    /** Draw the charge, reload and remote crush directly, without spawning particle entities. */
    static void renderState(World world, float partial) {
        for (Object object : world.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (PortableWeapons.kind(p.getHeldItem()) != WeaponKind.SINGULARITY) continue;
            float reload = PortableWeaponClient.reloadProgress(p, partial);
            float remote = PortableWeaponClient.remoteProgress(p, partial);
            float charge = PortableWeaponClient.chargeProgress(p, partial);
            if (charge <= 0 && (reload <= .2F || reload >= .75F) && remote <= 0) continue;
            try (GlScope scope = new GlScope()) {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glDepthMask(false);
                GL11.glTranslated(
                    -net.minecraft.client.renderer.entity.RenderManager.renderPosX,
                    -net.minecraft.client.renderer.entity.RenderManager.renderPosY,
                    -net.minecraft.client.renderer.entity.RenderManager.renderPosZ);
                Minecraft mc = Minecraft.getMinecraft();
                if (p == mc.thePlayer && mc.gameSettings.thirdPersonView == 0) GL11.glDisable(GL11.GL_DEPTH_TEST);
                else GL11.glEnable(GL11.GL_DEPTH_TEST);
                Snapshot snapshot = PortableWeaponClient.snapshot(p);
                boolean critical = snapshot != null && snapshot.ammoType == 1;
                double time = p.ticksExisted + (double) partial;
                if (charge > 0) chargeCubes(p, partial, time, critical, charge);
                if (reload > .2F && reload < .75F) reloadCubes(p, partial, time, critical, reload);
                if (remote <= 0) continue;
                Vec3 hand = PortableWeaponPlayerPose.leftHand(p, WeaponKind.SINGULARITY, partial);
                stateCubes(
                    PortableWeaponRenderer.viewPoint(
                        p,
                        partial,
                        WeaponPose.modelPoint(p, partial, hand.xCoord, hand.yCoord, hand.zCoord)),
                    time,
                    snapshot != null && snapshot.remoteAmmoType == 1,
                    remote);
            }
        }
    }

    private static void chargeCubes(EntityPlayer player, float partial, double time, boolean critical, float progress) {
        Vec3 center = WeaponPose.muzzle(player, WeaponKind.SINGULARITY, partial);
        WeaponPose.Physical pose = WeaponPose.physical(player, WeaponKind.SINGULARITY, partial);
        for (int cell = 0; cell < 8; cell++) {
            double a = time * .12 + 8 * progress * progress + cell * Math.PI / 4;
            double radius = .12 + .10 * progress, depth = Math.sin(a * 1.7) * .1;
            cube(
                center.addVector(
                    pose.right.xCoord * Math.cos(a) * radius + pose.up.xCoord * Math.sin(a) * radius
                        + pose.forward.xCoord * depth,
                    pose.right.yCoord * Math.cos(a) * radius + pose.up.yCoord * Math.sin(a) * radius
                        + pose.forward.yCoord * depth,
                    pose.right.zCoord * Math.cos(a) * radius + pose.up.zCoord * Math.sin(a) * radius
                        + pose.forward.zCoord * depth),
                critical,
                .025);
        }
        color(critical);
        GL11.glBegin(GL11.GL_LINES);
        for (int arc = 0; arc < 3; arc++) {
            double a = time * .7 + arc * Math.PI * 2 / 3;
            Vec3 previous = center;
            for (int segment = 1; segment <= 5; segment++) {
                double radius = segment * .035, jitter = Math.sin(time * 2.3 + segment * 7 + arc) * .035 * progress;
                Vec3 next = center.addVector(Math.cos(a) * radius, jitter + segment * .012, Math.sin(a) * radius);
                GL11.glVertex3d(previous.xCoord, previous.yCoord, previous.zCoord);
                GL11.glVertex3d(next.xCoord, next.yCoord, next.zCoord);
                previous = next;
            }
        }
        GL11.glEnd();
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

    /** Deterministic inward paths: four tiny cubes travel from ahead of the muzzle into its bore. */
    static Vec3 reloadCubeCenter(EntityPlayer p, float partial, double travel, int cell) {
        Vec3 muzzle = PortableWeaponRenderer.reloadMuzzle(p, partial);
        WeaponPose.Physical pose = WeaponPose.physical(p, WeaponKind.SINGULARITY, partial);
        double radius = .09 * (1 - travel), angle = cell * Math.PI / 2, depth = .24 * (1 - travel) - .025 * travel;
        return muzzle.addVector(
            pose.forward.xCoord * depth + pose.right.xCoord * Math.cos(angle) * radius
                + pose.up.xCoord * Math.sin(angle) * radius,
            pose.forward.yCoord * depth + pose.right.yCoord * Math.cos(angle) * radius
                + pose.up.yCoord * Math.sin(angle) * radius,
            pose.forward.zCoord * depth + pose.right.zCoord * Math.cos(angle) * radius
                + pose.up.zCoord * Math.sin(angle) * radius);
    }

    private static void reloadCubes(EntityPlayer p, float partial, double time, boolean critical, float progress) {
        for (int cell = 0; cell < 4; cell++) {
            double travel = (time * .12 + cell * .25) % 1;
            cube(reloadCubeCenter(p, partial, travel, cell), critical, .025);
        }
    }

    private static void color(boolean critical) {
        GL11.glColor4f(critical ? .72F : 1, critical ? .3F : 1, 1, .4F);
    }

    private static void cube(Vec3 center, boolean critical, double halfSize) {
        color(critical);
        GL11.glBegin(GL11.GL_QUADS);
        for (int face = 0; face < 6; face++) {
            int axis = face / 2, sign = face % 2 == 0 ? -1 : 1;
            for (int corner = 0; corner < 4; corner++) {
                double u = corner == 0 || corner == 3 ? -halfSize : halfSize, v = corner < 2 ? -halfSize : halfSize;
                GL11.glVertex3d(
                    center.xCoord + (axis == 0 ? sign * halfSize : u),
                    center.yCoord + (axis == 1 ? sign * halfSize : axis == 0 ? u : v),
                    center.zCoord + (axis == 2 ? sign * halfSize : v));
            }
        }
        GL11.glEnd();
    }
}
