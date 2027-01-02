// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;

import cpw.mods.fml.common.eventhandler.EventPriority;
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

    // Cache the sight trace for this draw. Skin and armour retain their own vanilla geometry.
    private static EntityPlayer drawing;
    private static WeaponView carried;

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void setup(RenderPlayerEvent.Pre event) {
        drawing = null;
        carried = null;
        EntityPlayer player = event.entityPlayer;
        if (event.isCanceled() || player.isPlayerSleeping()) return;
        WeaponKind kind = PortableWeapons.kind(player.getHeldItem());
        if (kind == null) return;
        carried = WeaponView.carried(player, kind, event.partialRenderTick, true);
        drawing = player;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void thirdPerson(RenderPlayerEvent.Post event) {
        drawing = null;
        carried = null;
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
        WeaponView pose = drawing == p ? carried : WeaponView.carried(p, kind, partial, true);
        // The model's head angle already includes RendererLivingEntity's mount and body-yaw correction.
        double yaw = Math.toRadians(
            p.prevRotationYawHead
                + MathHelper.wrapAngleTo180_float(p.rotationYawHead - p.prevRotationYawHead) * partial)
            - model.bipedHead.rotateAngleY;
        aimArm(model.bipedRightArm, p, pose, partial, right, yaw);
        aimArm(model.bipedLeftArm, p, pose, partial, leftHand(p, kind, partial), yaw);
        model.aimedBow = false;
    }

    static Vec3 leftHand(EntityPlayer p, WeaponKind kind, float partial) {
        if (kind == WeaponKind.SINGULARITY)
            return WeaponMotion.singleHand(PortableWeaponClient.remoteProgress(p, partial));
        if (kind == WeaponKind.CONTAINMENT) return WeaponMotion.cellHand(ContainmentModel.cellAge(p, partial));
        Snapshot state = PortableWeaponClient.snapshot(p);
        return WeaponMotion.feedHand(kind, state, PortableWeaponClient.reloadProgress(p, partial));
    }

    private static void aimArm(ModelRenderer arm, EntityPlayer p, WeaponView pose, float partial, Vec3 local,
        double yaw) {
        Vec3 hand = pose.point(local);
        double x = hand.xCoord - (p.prevPosX + (p.posX - p.prevPosX) * partial);
        double z = hand.zCoord - (p.prevPosZ + (p.posZ - p.prevPosZ) * partial);
        double feet = p.prevPosY + (p.posY - p.prevPosY) * partial - p.yOffset;
        // RenderPlayer lowers non-SP crouching players before RendererLivingEntity establishes its model origin.
        // ModelBiped's body lean is not a parent transform of either arm.
        if (p.isSneaking() && !(p instanceof EntityPlayerSP)) feet -= .125;
        // RenderPlayer scales the complete biped by 15/16 before the model's 1.5078125 lift.
        double pixels = 16 / .9375;
        double dx = (x * Math.cos(yaw) + z * Math.sin(yaw)) * pixels - arm.rotationPointX;
        double dz = (x * Math.sin(yaw) - z * Math.cos(yaw)) * pixels - arm.rotationPointZ;
        double dy = (feet - hand.yCoord) * pixels + 1.5078125 * 16 - arm.rotationPointY;
        // ModelRenderer applies Rz * Ry * Rx; with Ry=0 its +Y axis becomes
        // (-cos(X)*sin(Z), cos(X)*cos(Z), sin(X)). Solve that order exactly.
        arm.rotateAngleX = (float) Math.atan2(dz, Math.sqrt(dx * dx + dy * dy));
        arm.rotateAngleY = 0;
        arm.rotateAngleZ = (float) Math.atan2(-dx, dy);
    }

    // ModelRenderer compiles one fixed 4 x 12 x 4 box. The hand is at the origin, the sleeve extends along -Y.
    private static ModelRenderer arm(boolean left, boolean modern) {
        ModelRenderer arm = new ModelRenderer(new ModelBase() {}, left && modern ? 32 : 40, left && modern ? 48 : 16);
        arm.setTextureSize(64, modern ? 64 : 32);
        arm.mirror = left && !modern;
        arm.addBox(-2, -12, -2, 4, 12, 4);
        return arm;
    }

    private static final ModelRenderer[] CLASSIC = { arm(false, false), arm(true, false) };
    private static final ModelRenderer[] MODERN = { arm(false, true), arm(true, true) };

    static void renderArms(AbstractClientPlayer p, WeaponKind kind, float partial) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(p.getLocationSkin());
        boolean modern = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH)
            == GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        ModelRenderer[] arms = modern ? MODERN : CLASSIC;
        renderArm(arms[0], WeaponMotion.RIGHT, WeaponPose.localGrip());
        renderArm(arms[1], WeaponMotion.LEFT, leftHand(p, kind, partial));
    }

    private static void renderArm(ModelRenderer arm, WeaponMotion.Arm pose, Vec3 contact) {
        GL11.glPushMatrix();
        try {
            PortableWeaponRenderer.multiply(pose.x, pose.y, pose.z, 1, pose.end(contact));
            arm.render(WeaponMotion.Arm.PIXEL);
        } finally {
            GL11.glPopMatrix();
        }
    }
}
