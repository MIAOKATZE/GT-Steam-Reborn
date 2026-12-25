// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;
import com.miaokatze.miaokatzecore.client.render.MatrixAttributeScope;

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

    // As in GTMD's GunObserver, adapt the original sleeves, including both armour layers, only for this draw.
    private final Sleeve[] sleeves = new Sleeve[6];

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void setup(RenderPlayerEvent.Pre event) {
        restore();
        EntityPlayer player = event.entityPlayer;
        if (event.isCanceled() || player.isPlayerSleeping()) return;
        WeaponKind kind = PortableWeapons.kind(player.getHeldItem());
        if (kind == null) return;
        // One physical sight trace for the skin, chest piece and leggings, even over multiple armour passes.
        WeaponPose.Physical pose = WeaponPose.physical(player, kind, event.partialRenderTick);
        guide(event.renderer.modelBipedMain, 0, pose);
        guide(event.renderer.modelArmor, 2, pose);
        guide(event.renderer.modelArmorChestplate, 4, pose);
    }

    private void guide(ModelBiped model, int index, WeaponPose.Physical pose) {
        if (model == null || model.bipedRightArm == null || model.bipedLeftArm == null) return;
        if (sleeves[index] == null) {
            sleeves[index] = new Sleeve(false);
            sleeves[index + 1] = new Sleeve(true);
        }
        sleeves[index].attach(model, pose);
        sleeves[index + 1].attach(model, pose);
    }

    private void restore() {
        for (Sleeve sleeve : sleeves) if (sleeve != null) sleeve.detach();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void thirdPerson(RenderPlayerEvent.Post event) {
        restore();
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
        WeaponPose.Physical pose = model.bipedRightArm instanceof Sleeve sleeve ? sleeve.pose
            : WeaponPose.physical(p, kind, partial);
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
        if (kind == WeaponKind.SINGULARITY) return WeaponMotion.singleHand(
            PortableWeaponClient.reloadProgress(p, partial),
            PortableWeaponClient.remoteProgress(p, partial));
        if (kind == WeaponKind.CONTAINMENT) return WeaponMotion.cellHand(ContainmentModel.cellAge(p, partial));
        Snapshot state = PortableWeaponClient.snapshot(p);
        return WeaponMotion.feedHand(
            kind,
            state != null && state.mode == WeaponMode.DRUM,
            PortableWeaponClient.reloadProgress(p, partial));
    }

    private static void aimArm(ModelRenderer arm, EntityPlayer p, WeaponPose.Physical pose, float partial, Vec3 local,
        double yaw) {
        Vec3 hand = pose.modelPoint(local.xCoord, local.yCoord, local.zCoord);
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
        if (arm instanceof Sleeve sleeve) sleeve.length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        // ModelRenderer applies Rz * Ry * Rx; with Ry=0 its +Y axis becomes
        // (-cos(X)*sin(Z), cos(X)*cos(Z), sin(X)). Solve that order exactly.
        arm.rotateAngleX = (float) Math.atan2(dz, Math.sqrt(dx * dx + dy * dy));
        arm.rotateAngleY = 0;
        arm.rotateAngleZ = (float) Math.atan2(-dx, dy);
    }

    /** Keep the native arm texture, attachment boxes and armour. The last two pixels are the gripping palm. */
    private static final class Sleeve extends ModelRenderer {

        private final boolean left;
        private ModelBiped model;
        private ModelRenderer original;
        private WeaponPose.Physical pose;
        private float length;

        Sleeve(boolean left) {
            super(new ModelBase() {});
            this.left = left;
        }

        void attach(ModelBiped owner, WeaponPose.Physical held) {
            pose = held;
            model = owner;
            original = left ? model.bipedLeftArm : model.bipedRightArm;
            setRotationPoint(original.rotationPointX, original.rotationPointY, original.rotationPointZ);
            showModel = original.showModel;
            isHidden = original.isHidden;
            length = 9;
            if (left) model.bipedLeftArm = this;
            else model.bipedRightArm = this;
        }

        void detach() {
            if (model == null) return;
            if (model.bipedLeftArm == this) model.bipedLeftArm = original;
            if (model.bipedRightArm == this) model.bipedRightArm = original;
            model = null;
            original = null;
            pose = null;
        }

        @Override
        public void postRender(float scale) {
            if (isHidden || !showModel) return;
            GL11.glTranslatef(rotationPointX * scale, rotationPointY * scale, rotationPointZ * scale);
            GL11.glRotatef((float) Math.toDegrees(rotateAngleZ), 0, 0, 1);
            GL11.glRotatef((float) Math.toDegrees(rotateAngleX), 1, 0, 0);
        }

        @Override
        public void render(float scale) {
            if (isHidden || !showModel) return;
            float x = original.rotateAngleX, y = original.rotateAngleY, z = original.rotateAngleZ;
            float px = original.rotationPointX, py = original.rotationPointY, pz = original.rotationPointZ;
            boolean visible = original.showModel, hidden = original.isHidden;
            try (MatrixAttributeScope scope = new MatrixAttributeScope(GL11.GL_ENABLE_BIT)) {
                GL11.glEnable(GL11.GL_NORMALIZE);
                postRender(scale);
                float shift = Math.max(-2, Math.min(2, length - 9));
                GL11.glTranslatef((left ? -1 : 1) * scale, shift * scale, 0);
                GL11.glScalef(1, Math.max(.15F, (length - shift) / 9), 1);
                original.setRotationPoint(0, 0, 0);
                original.rotateAngleX = original.rotateAngleY = original.rotateAngleZ = 0;
                original.showModel = true;
                original.isHidden = false;
                original.render(scale);
            } finally {
                original.setRotationPoint(px, py, pz);
                original.rotateAngleX = x;
                original.rotateAngleY = y;
                original.rotateAngleZ = z;
                original.showModel = visible;
                original.isHidden = hidden;
            }
        }
    }

    /** Split the skin at the elbows and at the right wrist. The fist stays square to the top handle. */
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
            Vec3 shoulder = view.point(Vec3.createVectorHelper(.46, -.10, .98));
            Vec3 elbow = view.point(Vec3.createVectorHelper(.66, .058, .417));
            Vec3 wrist = view.point(WeaponMotion.handleWrist(grip));
            segment(shoulder, elbow, false, 0, 5, .073, modern, r);
            segment(elbow, wrist, false, 5, 4, .058, modern, view.up);
            segment(
                wrist,
                view.point(WeaponMotion.knuckles(grip)),
                false,
                9,
                3,
                view.scale * WeaponMotion.FIST_HALF,
                modern,
                view.up);
            shoulder = view.point(Vec3.createVectorHelper(-1.28, -.10, .98));
            elbow = view.point(
                Vec3.createVectorHelper(
                    support.xCoord * .5 - .83,
                    support.yCoord - .24,
                    Math.min(.60, support.zCoord + .43)));
            segment(shoulder, elbow, true, 0, 6, .075, modern, r);
            segment(elbow, view.point(support), true, 6, 6, .075, modern, r);
        }
    }

    private static void segment(Vec3 from, Vec3 to, boolean left, int row, int rows, double radius, boolean modern,
        Vec3 reference) {
        // Minecraft 1.7 Vec3.subtract returns argument minus receiver.
        Vec3 direction = from.subtract(to);
        double length = direction.lengthVector();
        if (length < 1e-5) return;
        Vec3 y = direction.normalize();
        Vec3 z = reference.crossProduct(y)
            .normalize();
        Vec3 x = y.crossProduct(z)
            .normalize();
        GL11.glPushMatrix();
        try {
            PortableWeaponRenderer.multiply(x, y, z, 1, from);
            double overlap = left && row != 0 ? .0375 : !left && row == 5 ? .012 : 0;
            GL11.glScaled(radius * .5, (length + overlap) / 6, radius * .5);
            skinSegment(left, row, rows, modern);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static final double[][][] SKIN = { { { -2, 0, -2 }, { -2, 6, -2 }, { 2, 6, -2 }, { 2, 0, -2 } },
        { { 2, 0, 2 }, { 2, 6, 2 }, { -2, 6, 2 }, { -2, 0, 2 } },
        { { -2, 0, 2 }, { -2, 6, 2 }, { -2, 6, -2 }, { -2, 0, -2 } },
        { { 2, 0, -2 }, { 2, 6, -2 }, { 2, 6, 2 }, { 2, 0, 2 } },
        { { -2, 0, 2 }, { -2, 0, -2 }, { 2, 0, -2 }, { 2, 0, 2 } },
        { { -2, 6, -2 }, { -2, 6, 2 }, { 2, 6, 2 }, { 2, 6, -2 } } };

    /** The side UVs retain the original 12-pixel arm layout; splitting geometry does not repack its net. */
    private static void skinSegment(boolean left, int row, int rows, boolean modern) {
        int u = left && modern ? 32 : 40, v = left && modern ? 48 : 16;
        float height = modern ? 64 : 32;
        int y = v + 4 + row;
        boolean mirror = left && !modern;
        GL11.glBegin(GL11.GL_QUADS);
        skinFace(SKIN[0], u + 4, y, u + 8, y + rows, height, mirror);
        skinFace(SKIN[1], u + 12, y, u + 16, y + rows, height, mirror);
        skinFace(SKIN[2], u, y, u + 4, y + rows, height, mirror);
        skinFace(SKIN[3], u + 8, y, u + 12, y + rows, height, mirror);
        skinFace(SKIN[4], u + 4, v, u + 8, v + 4, height, mirror);
        skinFace(SKIN[5], u + 8, v + 4, u + 12, v, height, mirror);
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
        for (int i = 0; i < 4; i++) {
            GL11.glTexCoord2f((i < 2 ? u0 : u1) / 64, (i == 1 || i == 2 ? v1 : v0) / h);
            GL11.glVertex3d(mirror ? -vertices[i][0] : vertices[i][0], vertices[i][1], vertices[i][2]);
        }
    }

}
