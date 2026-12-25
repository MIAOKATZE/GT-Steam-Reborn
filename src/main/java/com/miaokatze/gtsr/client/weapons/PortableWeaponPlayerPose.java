// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import java.nio.DoubleBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Public Forge subscriber; physical gun placement does not inherit vanilla use/equip animation. */
public final class PortableWeaponPlayerPose {

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        MinecraftForge.EVENT_BUS.register(new PortableWeaponPlayerPose());
    }

    @SubscribeEvent
    public void firstPerson(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.gameSettings.thirdPersonView != 0
            || mc.renderViewEntity != mc.thePlayer
            || mc.thePlayer.isPlayerSleeping()) return;
        WeaponKind kind = PortableWeapons.kind(mc.thePlayer.getHeldItem());
        if (kind != null && !WorldCameraHooks.hideHand())
            PortableWeaponRenderer.renderHeld(mc.thePlayer, kind, event.partialTicks, true);
    }

    @SubscribeEvent
    public void thirdPerson(RenderPlayerEvent.Post event) {
        EntityPlayer player = event.entityPlayer;
        if (player.isInvisible() || player.isPlayerSleeping()) return;
        WeaponKind kind = PortableWeapons.kind(player.getHeldItem());
        if (kind != null) PortableWeaponRenderer.renderHeld(player, kind, event.partialRenderTick, false);
    }

    /** Called after every native setRotationAngles; vanilla resets models before the next entity. */
    public static void apply(ModelBiped model, Entity entity) {
        if (!(entity instanceof EntityPlayer)) return;
        EntityPlayer p = (EntityPlayer) entity;
        WeaponKind kind = PortableWeapons.kind(p.getHeldItem());
        if (kind == null) return;
        float partial = PortableWeaponClient.renderPartialTicks();
        Vec3 right = WeaponPose.localGrip();
        if (kind == WeaponKind.SINGULARITY) {
            Vec3 offset = WeaponPose.singularityReloadBody(PortableWeaponClient.reloadProgress(p, partial));
            right = right.addVector(offset.xCoord, offset.yCoord, offset.zCoord);
        }
        WeaponPose.Physical pose = WeaponPose.physical(p, kind, partial);
        aimArm(model.bipedRightArm, p, pose, partial, right);
        if (leftActive(p, kind, partial)) aimArm(model.bipedLeftArm, p, pose, partial, leftHand(p, kind, partial));
        model.aimedBow = false;
    }

    private static boolean leftActive(EntityPlayer p, WeaponKind kind, float partial) {
        if (kind == WeaponKind.SINGULARITY) return PortableWeaponClient.remoteProgress(p, partial) > 0;
        return kind != WeaponKind.CONTAINMENT || ContainmentModel.cellAge(p, partial) < 15;
    }

    static Vec3 leftHand(EntityPlayer p, WeaponKind kind, float partial) {
        if (kind == WeaponKind.SINGULARITY)
            return WeaponPose.remoteHand(PortableWeaponClient.remoteProgress(p, partial));
        if (kind == WeaponKind.CONTAINMENT) {
            float age = ContainmentModel.cellAge(p, partial);
            float reach = WeaponMotion.ease(age / 2) - WeaponMotion.ease((age - 12) / 3);
            Vec3 travel = ContainmentModel.cellOffset(ContainmentModel.cellTravel(age));
            return travel.addVector(-1.05 + .755 * reach, -.20 + .15 * reach, .50 - .343 * reach);
        }
        Snapshot state = PortableWeaponClient.snapshot(p);
        return WeaponMotion.feedHand(
            kind,
            state != null && state.mode == WeaponMode.DRUM,
            PortableWeaponClient.reloadProgress(p, partial));
    }

    private static void aimArm(ModelRenderer arm, EntityPlayer p, WeaponPose.Physical pose, float partial, Vec3 local) {
        Vec3 hand = pose.modelPoint(local.xCoord, local.yCoord, local.zCoord);
        double yaw = Math.toRadians(WeaponPose.yaw(p, partial));
        double x = hand.xCoord - (p.prevPosX + (p.posX - p.prevPosX) * partial);
        double z = hand.zCoord - (p.prevPosZ + (p.posZ - p.prevPosZ) * partial);
        double feet = p.prevPosY + (p.posY - p.prevPosY) * partial - p.yOffset;
        // RenderPlayer lowers non-SP crouching players before RendererLivingEntity establishes its model origin.
        // ModelBiped's body lean is not a parent transform of either arm.
        if (p.isSneaking() && !(p instanceof EntityPlayerSP)) feet -= .125;
        double dx = (x * Math.cos(yaw) + z * Math.sin(yaw)) * 16 - arm.rotationPointX;
        double dz = (x * Math.sin(yaw) - z * Math.cos(yaw)) * 16 - arm.rotationPointZ;
        double dy = (feet + 1.5078125 - hand.yCoord) * 16 - arm.rotationPointY;
        // ModelRenderer applies Rz * Ry * Rx; with Ry=0 its +Y axis becomes
        // (-cos(X)*sin(Z), cos(X)*cos(Z), sin(X)). Solve that order exactly.
        arm.rotateAngleX = (float) Math.atan2(dz, Math.sqrt(dx * dx + dy * dy));
        arm.rotateAngleY = 0;
        arm.rotateAngleZ = (float) Math.atan2(-dx, dy);
    }

    /** Two native skin segments per arm, with a distinct elbow and moving support/loading hand. */
    static void renderArms(AbstractClientPlayer p, WeaponKind kind, float partial, WeaponView view) {
        try (GlScope scope = new GlScope()) {
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(p.getLocationSkin());
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_NORMALIZE);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glTranslated(-RenderManager.renderPosX, -RenderManager.renderPosY, -RenderManager.renderPosZ);
            Vec3 r = view.right;
            Vec3 grip = WeaponPose.localGrip(), support = leftHand(p, kind, partial);
            if (kind == WeaponKind.SINGULARITY) {
                Vec3 offset = WeaponPose.singularityReloadBody(PortableWeaponClient.reloadProgress(p, partial));
                grip = grip.addVector(offset.xCoord, offset.yCoord, offset.zCoord);
            }
            boolean modern = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH)
                == GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            boolean supporting = leftActive(p, kind, partial);
            for (int side = 0; side < (supporting ? 2 : 1); side++) {
                Vec3 shoulder = view.point(Vec3.createVectorHelper(side == 0 ? .46 : -1.28, -.10, .98));
                Vec3 hand = view.point(side == 0 ? grip : support);
                Vec3 elbow = view.point(
                    side == 0 ? Vec3.createVectorHelper(.58, -.04, .395)
                        : Vec3.createVectorHelper(
                            support.xCoord * .5 - .83,
                            support.yCoord - .24,
                            kind == WeaponKind.SINGULARITY ? .6 : Math.min(.60, support.zCoord + .43)));
                segment(shoulder, elbow, side != 0, false, modern, r);
                segment(elbow, hand, side != 0, true, modern, r);
            }
        }
    }

    private static void segment(Vec3 from, Vec3 to, boolean left, boolean lower, boolean modern, Vec3 reference) {
        // Minecraft 1.7 Vec3.subtract returns argument minus receiver.
        Vec3 direction = from.subtract(to);
        double length = direction.lengthVector();
        if (length < 1e-5) return;
        Vec3 y = direction.normalize();
        Vec3 z = reference.crossProduct(y)
            .normalize();
        Vec3 x = y.crossProduct(z)
            .normalize();
        DoubleBuffer matrix = BufferUtils.createDoubleBuffer(16);
        matrix
            .put(
                new double[] { x.xCoord, x.yCoord, x.zCoord, 0, y.xCoord, y.yCoord, y.zCoord, 0, z.xCoord, z.yCoord,
                    z.zCoord, 0, from.xCoord, from.yCoord, from.zCoord, 1 })
            .flip();
        GL11.glPushMatrix();
        try {
            GL11.glMultMatrix(matrix);
            GL11.glScaled(.0375, length / 6, .0375);
            skinSegment(left, lower, modern);
        } finally {
            GL11.glPopMatrix();
        }
    }

    /** The side UVs retain the original 12-pixel arm layout; splitting geometry does not repack its net. */
    private static void skinSegment(boolean left, boolean lower, boolean modern) {
        int u = left && modern ? 32 : 40, v = left && modern ? 48 : 16;
        float height = modern ? 64 : 32;
        int y = v + 4 + (lower ? 6 : 0);
        boolean mirror = left && !modern;
        GL11.glBegin(GL11.GL_QUADS);
        skinFace(
            new double[][] { { -2, 0, -2 }, { -2, 6, -2 }, { 2, 6, -2 }, { 2, 0, -2 } },
            u + 4,
            y,
            u + 8,
            y + 6,
            height,
            mirror);
        skinFace(
            new double[][] { { 2, 0, 2 }, { 2, 6, 2 }, { -2, 6, 2 }, { -2, 0, 2 } },
            u + 12,
            y,
            u + 16,
            y + 6,
            height,
            mirror);
        skinFace(
            new double[][] { { -2, 0, 2 }, { -2, 6, 2 }, { -2, 6, -2 }, { -2, 0, -2 } },
            u,
            y,
            u + 4,
            y + 6,
            height,
            mirror);
        skinFace(
            new double[][] { { 2, 0, -2 }, { 2, 6, -2 }, { 2, 6, 2 }, { 2, 0, 2 } },
            u + 8,
            y,
            u + 12,
            y + 6,
            height,
            mirror);
        skinFace(
            new double[][] { { -2, 0, 2 }, { -2, 0, -2 }, { 2, 0, -2 }, { 2, 0, 2 } },
            u + 4,
            v,
            u + 8,
            v + 4,
            height,
            mirror);
        skinFace(
            new double[][] { { -2, 6, -2 }, { -2, 6, 2 }, { 2, 6, 2 }, { 2, 6, -2 } },
            u + 8,
            v + 4,
            u + 12,
            v,
            height,
            mirror);
        GL11.glEnd();
    }

    private static void skinFace(double[][] vertices, float u0, float v0, float u1, float v1, float h, boolean mirror) {
        double ax = vertices[1][0] - vertices[0][0], ay = vertices[1][1] - vertices[0][1],
            az = vertices[1][2] - vertices[0][2];
        double bx = vertices[2][0] - vertices[0][0], by = vertices[2][1] - vertices[0][1],
            bz = vertices[2][2] - vertices[0][2];
        double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        GL11.glNormal3d((mirror ? -nx : nx) / length, ny / length, nz / length);
        float[][] uv = { { u0, v0 }, { u0, v1 }, { u1, v1 }, { u1, v0 } };
        for (int i = 0; i < 4; i++) {
            GL11.glTexCoord2f(uv[i][0] / 64, uv[i][1] / h);
            GL11.glVertex3d(mirror ? -vertices[i][0] : vertices[i][0], vertices[i][1], vertices[i][2]);
        }
    }

}
