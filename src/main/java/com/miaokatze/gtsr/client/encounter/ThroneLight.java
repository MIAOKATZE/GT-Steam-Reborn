// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelBox;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.entity.player.EntityPlayer;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

import gregtech.mixin.interfaces.accessors.TesselatorAccessor;

/** A single backlight batch under the real skin, before armour, capes and item renderers. */
final class ThroneLight {

    private static final int GOLD = 0xFFD48C, VIOLET = 0xC1AAFF;
    private static final int[] BOX = { 0, 2, 3, 1, 4, 5, 7, 6, 0, 4, 6, 2, 1, 3, 7, 5, 0, 1, 5, 4, 2, 6, 7, 3 };
    private final double x, z;
    private final boolean lit;
    private final Matrix4d basis = new Matrix4d();
    private final Vector3d point = new Vector3d();
    private double previous, current, age, turn, opacity, width, fall;
    private boolean armed, released, fine;

    ThroneLight(EntityPlayer p, boolean lit) {
        x = p.serverPosX / 32D;
        z = p.serverPosZ / 32D;
        previous = current = p.serverPosY / 32D;
        this.lit = lit;
    }

    void sample(EntityPlayer p) {
        previous = current;
        current = p.serverPosY / 32D;
        // A tracker can deliver two steps together. A single trailing tick bridges that gap.
        double drop = p instanceof EntityOtherPlayerMP ? previous - current : p.lastTickPosY - p.posY;
        fall = age >= RoyalGravity.INVERTED && drop <= RoyalGravity.HEIGHT + .25
            ? Math.max(unit(drop / 1.3), Math.max(0, fall - .55))
            : 0;
    }

    void prepare(EntityPlayer p, double age, float degrees, boolean released) {
        this.age = age;
        this.released = released;
        turn = Math.toRadians(degrees);
        Minecraft mc = Minecraft.getMinecraft();
        armed = lit && age > 0
            && age < RoyalGravity.HOLD + 5
            && !p.isInvisible()
            && !(mc.currentScreen instanceof GuiContainer)
            && (mc.renderViewEntity != p || mc.gameSettings.thirdPersonView != 0);
    }

    /**
     * Other players normally take three ticks to reach a received point. Follow only confirmed descent
     * in the original column. No extrapolation through ceilings, no delay after contact, no entity mutation.
     */
    double descent(EntityPlayer p, float partial) {
        if (!(p instanceof EntityOtherPlayerMP) || age < RoyalGravity.INVERTED
            || age > RoyalGravity.HOLD + 7
            || p.ridingEntity != null
            || p.isDead
            || p.worldObj.getEntityByID(p.getEntityId()) != p
            || Math.abs(p.serverPosX / 32D - x) > .35
            || Math.abs(p.serverPosZ / 32D - z) > .35
            || Math.abs(p.posX - x) > .5
            || Math.abs(p.posZ - z) > .5) return 0;
        double rendered = p.lastTickPosY + (p.posY - p.lastTickPosY) * partial;
        double target = p.serverPosY / 32D;
        if (target >= rendered || rendered - target > RoyalGravity.HEIGHT + .25) return 0;
        if (!released && age < RoyalGravity.HOLD && previous > target && current == target)
            target += (previous - target) * (1 - partial);
        return Math.min(0, target - rendered);
    }

    void underlay(EntityPlayer p, ModelBiped model, int crowd) {
        if (!armed || model.isChild
            || !(RenderManager.instance.getEntityRenderObject(p) instanceof RenderPlayer renderer)
            || renderer.modelBipedMain != model) return;
        // The same model may be visited again for hurt tint or enchantment. Only draw before the base pass.
        armed = false;
        double dx = p.posX - RenderManager.renderPosX - ActiveRenderInfo.objectX;
        double dy = p.posY - p.yOffset + p.height * .5 - RenderManager.renderPosY - ActiveRenderInfo.objectY;
        double dz = p.posZ - RenderManager.renderPosZ - ActiveRenderInfo.objectZ;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= 1.6 || distance >= 40
            || SingularityShaderCompat.isRenderingShadowPass()
            || SingularityShaderCompat.isShaderPackInUse(
                GLContext.getCapabilities().OpenGL20 ? GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) : 0))
            return;
        Tessellator b = Tessellator.instance;
        if (b instanceof TesselatorAccessor accessor && accessor.gt5u$isDrawing()) return;
        int detail = Minecraft.getMinecraft().gameSettings.particleSetting;
        fine = detail == 0 && distance < 23 && crowd <= 4;
        // The first glint marks the catch. The second follows measured descent, including early releases.
        double flare = Math.max(Math.sin(Math.PI * unit(age / RoyalGravity.APEX)), fall);
        width = (.28 + .48 * unit(distance / 15)) * (1 + .39 * flare);
        opacity = unit((distance - 1.6) / 2) * unit((40 - distance) / 9)
            * unit(age / 5)
            * unit((RoyalGravity.HOLD + 5 - age) / 5)
            * (.87 + .26 * flare);
        try (GlScope ignored = new GlScope()) {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glCullFace(GL11.GL_BACK);
            GL11.glDepthMask(false);
            GL11.glScaled(.0625, .0625, .0625);
            b.startDrawingQuads();
            b.setBrightness(0xF000F0);
            double coat = p.getCurrentArmor(2) != null ? 1 : 0;
            double boot = p.getCurrentArmor(0) != null ? 1 : p.getCurrentArmor(1) != null ? .5 : 0;
            limb(b, model.bipedHead, p.getCurrentArmor(3) != null ? 1 : .16, GOLD);
            limb(b, model.bipedBody, coat, GOLD);
            limb(b, model.bipedLeftArm, coat, VIOLET);
            limb(b, model.bipedRightArm, coat, GOLD);
            limb(b, model.bipedLeftLeg, boot, VIOLET);
            limb(b, model.bipedRightLeg, boot, VIOLET);
            if (detail < 2 && crowd <= 6 && distance < 26 && (fall > 0 || age < RoyalGravity.HOLD && !released))
                fragments(b, p);
            b.draw();
        }
    }

    private void limb(Tessellator b, ModelRenderer part, double armour, int colour) {
        if (part == null || !part.showModel || part.isHidden || part.cubeList == null || part.cubeList.isEmpty())
            return;
        Object first = part.cubeList.get(0);
        if (!(first instanceof ModelBox box)) return;
        basis
            .translation(
                part.rotationPointX + 16 * part.offsetX,
                part.rotationPointY + 16 * part.offsetY,
                part.rotationPointZ + 16 * part.offsetZ)
            .rotateZYX(part.rotateAngleZ, part.rotateAngleY, part.rotateAngleX);
        // The skin and worn armour cover the interior. Depth writes are off so nothing cuts into them.
        for (int pass = 0; pass <= (fine ? 1 : 0); pass++) {
            double r = armour + width * (1 + pass * 1.6);
            b.setColorRGBA_I(colour, (int) ((pass == 0 ? 145 : 33) * opacity));
            box(b, box.posX1 - r, box.posY1 - r, box.posZ1 - r, box.posX2 + r, box.posY2 + r, box.posZ2 + r);
        }
    }

    private void fragments(Tessellator b, EntityPlayer p) {
        // Undo only the body's inversion. The fragments rise vertically while the limbs turn behind them.
        double fade = Math.max(fall, unit((RoyalGravity.HOLD - age) / 1.5));
        // Lift two interleaved streams of flecks. As gravity reverses, their helix tightens before the drop.
        double turnOver = unit(age / RoyalGravity.INVERTED);
        double coil = Math.sin(Math.PI * turnOver);
        for (int i = 0; i < (fine ? 16 : 6); i++) {
            double phase = age * .027 + i * .381966 + (p.getEntityId() & 15) * .053;
            phase -= Math.floor(phase);
            double a = i * Math.PI + phase * 4.8 + age * .036 + turnOver * Math.PI;
            double r = 13 + (i % 3) * 2 + 6 * coil - 2 * fall;
            basis.translation(0, 8.75, 0)
                .rotateZ(turn)
                .translate(Math.cos(a) * r, (1 - 2 * phase) * 21, Math.sin(a) * r);
            int colour = (i & 1) == 0 ? GOLD : VIOLET;
            double alpha = Math.min(1, opacity * fade * Math.sin(phase * Math.PI));
            if (fall > 0 && i % 3 != 1) {
                double trail = (9 + i % 4 * 4) * fall;
                box(b, -.26, -trail, -.26, .26, 0, .26, colour, (int) (170 * alpha * fall));
            }
            basis.rotateZYX(a + age * .07, a, .6);
            double size = .48 + (i % 3) * .16;
            b.setColorRGBA_I(colour, (int) (224 * alpha));
            box(b, -size, -size, -size, size, size, size);
        }
    }

    private void box(Tessellator b, double x1, double y1, double z1, double x2, double y2, double z2) {
        box(b, x1, y1, z1, x2, y2, z2, 0, 0);
    }

    private void box(Tessellator b, double x1, double y1, double z1, double x2, double y2, double z2, int colour,
        int tail) {
        for (int i : BOX) {
            if (colour != 0) b.setColorRGBA_I(colour, (i & 2) == 0 ? 0 : tail);
            point.set((i & 1) == 0 ? x1 : x2, (i & 2) == 0 ? y1 : y2, (i & 4) == 0 ? z1 : z2);
            basis.transformPosition(point);
            b.addVertex(point.x, point.y, point.z);
        }
    }

    private static double unit(double v) {
        return Math.min(1, Math.max(0, v));
    }
}
