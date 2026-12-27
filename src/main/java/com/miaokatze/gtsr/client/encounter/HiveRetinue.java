// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.echo.HiveScene;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveBrood;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

/** Eggs occupy the same hittable volume as the resting DR04. The guard carries the original jointed shield. */
final class HiveRetinue {

    private static final ResourceLocation ARMOR = new ResourceLocation("gtsr", "dynamic/hive_armor");
    private static final Quaterniond REST = new Quaterniond();
    private static final double TAU = 2 * Math.PI;

    private HiveRetinue() {}

    static boolean render(EntityOldEcho echo, RigAsset asset, float partial) {
        if (!HiveBrood.member(echo)) return false;
        boolean alive = echo.isEntityAlive(), guard = echo.getKind() == EchoKind.DR09;
        boolean moving = HiveBrood.rooted(echo);
        double age = HiveBrood.age(echo) + partial;
        if (HiveBrood.egg(echo)) {
            if (alive) {
                double heat = contraction(age);
                HiveScene.offer(echo, heat);
                shell(age, false, heat);
            }
            return true;
        }
        boolean launch = moving && echo.getKind() == EchoKind.DR18;
        boolean charged = HiveBrood.enhanced(echo) || HiveBrood.blessed(echo);
        if (alive && (charged || moving && !guard || echo.getKind() == EchoKind.DR04 && age < 12))
            HiveScene.offer(echo, 0);
        if (alive && (moving || charged || guard)) RigAsset.light(echo.getBrightnessForRender(partial), true);
        // Render the opaque actor first. Only the front of a glowing seam should cover its armor.
        boolean lit = alive && charged;
        boolean local = lit && (moving || echo.getKind() == EchoKind.DR04 && age < 15);
        if (local) GL11.glPushMatrix();
        try {
            String clip = echo.getVisualClip();
            double tick = echo.getVisualTicks(partial);
            if (alive && moving) {
                clip = "walk";
                // DR09's 19-frame gait has low points at frames 1 and 10.5. Each planted foot drives one tile beat.
                tick = guard ? 1 + age * 19 / 16 : age * 1.62;
                double scale = guard ? .93 + .07 * HiveClock.smooth(age / 6) : .39 + .61 * HiveClock.smooth(age / 8);
                GL11.glScaled(scale, scale, scale);
                if (launch) {
                    double curve = Math.sin(Math.PI * HiveClock.clamp(age / 30));
                    GL11.glRotated(curve * ((echo.getEntityId() & 1) == 0 ? 17 : -17), 0, 0, 1);
                    GL11.glRotated(-11 * curve, 1, 0, 0);
                }
            } else if (alive && echo.getKind() == EchoKind.DR04 && age < 15) {
                shell(age, true, 0);
                double scale = .39 + .61 * HiveClock.smooth(age / 12);
                GL11.glScaled(scale, scale, scale);
                clip = "walk";
                tick = age;
            }
            if (guard) {
                float yaw = BossRigMotion.facing(echo.prevRenderYawOffset, echo.renderYawOffset, partial);
                BossPose pose = BossPose.of(echo, asset.code, clip, tick, echo.getSkillId(), yaw, partial);
                pose.guard = alive ? moving ? HiveClock.smooth((age - 31) / 9) : 1 : 0;
                asset.render(clip, tick, echo.getDeathAlpha(partial), -1, armor(asset.texture), pose);
            } else {
                asset.render(clip, tick, echo.getDeathAlpha(partial));
            }
        } finally {
            if (local) GL11.glPopMatrix();
        }
        if (lit) halo(echo, partial);
        return true;
    }

    static void brace(String name, Matrix4d out, double hold) {
        if ("arm_l".equals(name) || "shield".equals(name)) {
            // Preserve the current stride up to the handoff. Both bones settle together as the shield comes up.
            if (hold >= 1) out.identity();
            else {
                Quaterniond swing = out.getNormalizedRotation(new Quaterniond())
                    .slerp(REST, hold);
                double run = 1 - hold;
                out.translation(out.m30() * run, out.m31() * run, out.m32() * run)
                    .rotate(swing);
            }
        }
        switch (name) {
            case "arm_l" -> out.rotateX(.314 * hold)
                .rotateZ(-.436 * hold);
            case "shield" -> out.rotateZ(.436 * hold)
                .rotateX(-.314 * hold)
                .translate(-.31 * hold, -.34 * hold, -.03 * hold);
            case "sword" -> out.rotateX(.56 * hold);
            case "helmet" -> out.rotateX(-.12 * hold);
        }
    }

    /** Generate from the active resource pack once. Reloading that pack asks the manager to recolor it again. */
    private static ResourceLocation armor(ResourceLocation original) {
        TextureManager manager = Minecraft.getMinecraft()
            .getTextureManager();
        if (manager.getTexture(ARMOR) == null && !manager.loadTexture(ARMOR, new AbstractTexture() {

            @Override
            public void loadTexture(IResourceManager resources) throws IOException {
                try (InputStream stream = resources.getResource(original)
                    .getInputStream()) {
                    BufferedImage atlas = ImageIO.read(stream);
                    if (atlas == null) throw new IOException("Missing guard armor surface");
                    for (int y = 0; y < atlas.getHeight(); y++)
                        for (int x = 0; x < atlas.getWidth(); x++) atlas.setRGB(x, y, plate(atlas.getRGB(x, y)));
                    TextureUtil.uploadTextureImageAllocate(getGlTextureId(), atlas, false, false);
                }
            }
        })) return original;
        return ARMOR;
    }

    static int plate(int color) {
        int r = color >>> 16 & 255, g = color >>> 8 & 255, b = color & 255;
        int value = (r * 26 + g * 63 + b * 11) / 100;
        boolean brass = r > b + 16 && r > g || value > 207;
        int red = brass ? 48 + value : 4 + value * 3 / 5;
        int green = brass ? 25 + value * 4 / 5 : 13 + value * 6 / 5;
        int blue = brass ? 8 + value * 2 / 5 : 10 + value;
        return color & 0xff000000 | Math.min(255, red) << 16 | Math.min(255, green) << 8 | Math.min(255, blue);
    }

    private static void begin() {
        begin(false);
    }

    private static void begin(boolean light) {
        FineRuneRenderer.unlit();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        if (light) GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glBegin(GL11.GL_TRIANGLES);
    }

    private static void vertex(double a, double radius, double y, int color, double alpha) {
        GL11.glColor4d((color >> 16 & 255) / 255., (color >> 8 & 255) / 255., (color & 255) / 255., alpha);
        GL11.glVertex3d(radius * Math.sin(a), y, radius * Math.cos(a));
    }

    private static void scale(double a, double b, double radius, double y, double top, double peak, int color,
        double opacity) {
        vertex(a, radius, y, color, opacity);
        vertex(b, radius, y, color, opacity);
        vertex((a + b) * .5, top, peak, 0xffde96, opacity * .67);
    }

    /** Four quickening contractions in the last two seconds. Use the tracked epoch even on a late join. */
    static double contraction(double age) {
        double left = Math.max(0, HiveClock.INCUBATION - age);
        if (left >= 40) return 0;
        double beat = .5 + .5 * Math.cos(left * (.83 - .005 * left));
        return HiveClock.smooth((40 - left) / 31) * (.19 + .81 * beat * beat);
    }

    private static void shell(double age, boolean opening, double heat) {
        double readiness = opening ? 1 : HiveClock.smooth((age - 80) / 120);
        double lift = opening ? HiveClock.smooth(age / 9) : 0;
        double pulse = .5 + .5 * Math.sin(age * (.15 + .12 * readiness));
        double opacity = opening ? HiveClock.clamp(1 - age / 14) : 1;
        double radius = .36 + .015 * pulse + .13 * lift + .039 * heat;
        double apex = .55 + .03 * pulse - .53 * lift + .086 * heat;
        try (GlScope scope = new GlScope()) {
            begin();
            try {
                for (int i = 0; i < 9; i++) {
                    double a = i * TAU / 9, b = a + TAU / 9;
                    double gap = .009 + readiness * .046 + lift * .093 + heat * .05;
                    double cap = .024 + .59 * lift + .046 * heat;
                    scale(a + gap, b - gap, radius, .2, cap, apex, i % 2 == 0 ? 0x216450 : 0x305548, opacity);
                    scale(a + gap, b - gap, radius, .2, .21, .01, 0x183834, .98 * opacity);
                    double glow = (.44 + readiness * .37 + pulse * .18) * opacity;
                    vertex(a - gap, radius + .003, .205, 0xedde82, glow);
                    vertex(a + gap, radius + .003, .205, 0xadde85, glow);
                    vertex(a + .33, cap, apex, 0xffed9c, glow);
                    scale(a, b, .23, .18, .09, .46 - .39 * lift, 0xc6cf61, glow * .63);
                    if (heat > 0) scale(a, b, .316, .17, .065, apex, 0xff8531, heat * opacity);
                }
                if (heat > 0) {
                    double growth = HiveClock.smooth((age + 40 - HiveClock.INCUBATION) / 32);
                    double light = (.53 + .47 * heat) * growth;
                    double shoulder = .21 + (apex - .2) * .53, waist = .21 + (apex - .2) * .34;
                    for (int i = 0; i < 3; i++) {
                        double a = TAU * i / 3 + .33;
                        // A fork runs down three separated scales, so it remains visible from either side of the egg.
                        crack(a, .08, apex, a - .18, radius * .53, shoulder, light);
                        crack(
                            a - .18,
                            radius * .53,
                            shoulder,
                            a + .15,
                            radius * .72,
                            waist,
                            light * HiveClock.smooth((growth - .14) * 3));
                        crack(
                            a + .15,
                            radius * .72,
                            waist,
                            a - .1,
                            radius,
                            .2,
                            light * HiveClock.smooth((growth - .4) * 2));
                        crack(
                            a - .18,
                            radius * .53,
                            shoulder,
                            a - .48,
                            radius * .81,
                            .21 + (apex - .2) * .25,
                            light * HiveClock.smooth((growth - .65) * 3));
                    }
                }
            } finally {
                GL11.glEnd();
            }
        }
    }

    private static void crack(double a, double r, double y, double b, double end, double h, double light) {
        if (light <= .01) return;
        double width = .012 + .013 * light;
        vertex(a - width / r, r, y, 0xffcd59, light);
        vertex(a + width / r, r, y, 0xfffbdc, light);
        vertex(b - width / end, end, h, 0xff9234, light);
        vertex(a + width / r, r, y, 0xfffbdc, light);
        vertex(b + width / end, end, h, 0xfffbdc, light);
        vertex(b - width / end, end, h, 0xff9234, light);
    }

    /** Charged actors retain the physical collar. Flight and abdomen light share the world batch. */
    private static void halo(EntityOldEcho unit, float partial) {
        Minecraft mc = Minecraft.getMinecraft();
        double d = mc.renderViewEntity == null ? 64 : unit.getDistanceSqToEntity(mc.renderViewEntity);
        if (d <= .72 || d > 48 * 48) return;
        boolean low = d > 28 * 28 || mc.gameSettings.particleSetting == 2;
        boolean chorus = HiveBrood.enhanced(unit);
        double light = HiveClock.smooth((d - .72) / 6);
        double phase = (unit.ticksExisted + partial) * (chorus ? .26 : .12);
        double y = unit.height * .62;
        try (GlScope scope = new GlScope()) {
            float yaw = BossRigMotion.facing(unit.prevRenderYawOffset, unit.renderYawOffset, partial);
            GL11.glRotatef(yaw - 180, 0, 1, 0);
            begin(true);
            try {
                double r = Math.max(.7, unit.width * .75);
                int count = low ? 4 : 6;
                for (int i = 0; i < count; i++) {
                    double a = phase + i * TAU / count, b = a + .85 * TAU / count;
                    double h = y + .09 * Math.cos(2 * a - phase * 3);
                    scale(a, b, r, h, r * .93, h + .136, chorus ? 0x73fcca : 0xffb135, light * .68);
                    if (!low) scale(a, a + .24, r, h + .105, r * .93, h + .29, 0xffeb9a, light * .65);
                }
                thread(unit, y, partial, chorus, low, light);
            } finally {
                GL11.glEnd();
            }
        }
    }

    /** A gold wave descends to each recipient several times. A choir sends sparse jade replies upward. */
    private static void thread(EntityOldEcho unit, double chest, float partial, boolean chorus, boolean low,
        double light) {
        EntityOldEcho queen = HiveBrood.source(unit);
        if (queen == null || (chorus ? queen.hiveVoiceMask() == 0 : queen.getSkillId() != 5)) return;
        int offset = unit.getEntityId() & 7;
        double age = chorus ? (queen.ticksExisted + 13 * offset) % 103 : queen.getSkillTicks() - 40;
        if (age < 0 || age >= (chorus ? 22 : HiveClock.BLESSING)) return;
        double dx = queen.lastTickPosX - unit.lastTickPosX, dz = queen.lastTickPosZ - unit.lastTickPosZ;
        dx += partial * (queen.posX - unit.posX - dx);
        dz += partial * (queen.posZ - unit.posZ - dz);
        double height = queen.posY + (chorus ? 8.7 : 10.2) - unit.posY - chest;
        double length = Math.max(.1, Math.hypot(dx, dz));
        double sx = dz / length, sz = -dx / length;
        double q = age + partial;
        double opacity = light * (chorus ? Math.sin(q * Math.PI / 22)
            : HiveClock.smooth((q + 1) / 4) * HiveClock.smooth((HiveClock.BLESSING - q) / 12));
        double head = chorus ? q / 22 : 1 - ((q + offset) % 36) / 36;
        int parts = low ? 6 : 12;
        for (int i = 0; i < parts; i++) {
            double u = (double) i / parts, v = (double) (i + 1) / parts;
            double glint = Math.max(0, 1 - 5.2 * Math.abs((u + v) * .5 - head));
            if (chorus && glint == 0) continue;
            double y = chest + u * height + 7 * u * (1 - u);
            double y1 = chest + v * height + 7 * v * (1 - v);
            double w = .043 + .126 * glint;
            GL11.glColor4d(chorus ? .27 : 1, .75, chorus ? .79 : .14, (.39 + .51 * glint) * opacity);
            GL11.glVertex3d(dx * u - sx * w, y, dz * u - sz * w);
            GL11.glVertex3d(dx * u + sx * w, y, dz * u + sz * w);
            GL11.glVertex3d(dx * v + sx * w, y1, dz * v + sz * w);
            GL11.glColor4d(chorus ? .56 : 1, .93, chorus ? .87 : .36, (.26 + .66 * glint) * opacity);
            GL11.glVertex3d(dx * v + sx * w, y1, dz * v + sz * w);
            GL11.glVertex3d(dx * v - sx * w, y1, dz * v - sz * w);
            GL11.glVertex3d(dx * u - sx * w, y, dz * u - sz * w);
        }
    }

    /** After the ground front has gone, a few grains decelerate and fall. They follow the closing shutter pose. */
    private static void settling(double age) {
        int count = Minecraft.getMinecraft().gameSettings.particleSetting == 2 ? 18 : 42;
        for (int i = 0; i < count; i++) {
            double u = HiveClock.clamp((age - 3 - i % 5) / 14);
            double light = .91 * HiveClock.smooth(u * 4) * HiveClock.smooth((1 - u) * 3);
            if (light == 0) continue;
            double a = TAU * i / count + .18 * Math.sin(i * 4.6 + u * 2);
            double r = 1.77 + (1 + i * 5 % 17 * .29) * u * (2 - u);
            double h = .15 + (1 - u) * (.48 + i % 7 * .09) + .35 * Math.sin(u * Math.PI);
            double w = .084 / r;
            scale(a - w, a + w, r, h, r + .06, h + .12, 0xffd461, light);
            scale(a - w, a + w, r, h, r - .33 * (1 - u), h - .12, 0xff942e, light);
        }
    }

    static void veil(EntityOldEcho queen, float partial) {
        if (!queen.isEntityAlive()) return;
        HiveScene.offer(queen, 0);
        boolean chorus = queen.hiveVoiceMask() > 0;
        double age = queen.getSkillId() == 3 ? queen.getSkillTicks() + partial - HiveClock.contact(3, 0) : -1;
        boolean grains = age > 3 && age < 21;
        if (!chorus && !grains) return;
        double time = queen.ticksExisted + partial;
        try (GlScope scope = new GlScope()) {
            begin();
            try {
                if (grains) settling(age);
                if (!chorus) return;
                for (int i = 0; i < 18; i++) {
                    double a = i * TAU / 18 + time * .004, b = a + TAU / 18, mid = .5 * (a + b);
                    double pulse = .5 + .5 * Math.cos(a * 3 - time * .14);
                    double radius = 6.2 + .17 * pulse, height = 6.5 + .75 * pulse;
                    // The fine seams still mark the shield when the surface lights pass behind the hive.
                    for (int sign = -1; sign <= 1; sign += 2) {
                        double edge = sign == -1 ? a : b;
                        vertex(edge, radius, height, 0x92eccb, .51);
                        vertex(edge - .009 * sign, radius, height, 0x67efda, .44);
                        vertex(mid, 4.73, 1.1, 0x53bb92, .19);
                        vertex(edge, radius, height, 0x92eccb, .46);
                        vertex(edge - .009 * sign, radius, height, 0xffebab, .38);
                        vertex(mid, 4.18, 13.2, 0x53bb92, .22);
                    }
                }
            } finally {
                GL11.glEnd();
            }
        }
    }
}
