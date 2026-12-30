// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.miaokatzecore.client.render.MatrixAttributeScope;

/** Project 1225. The shield opens about four tangential hinges. The muzzle remains on the physical bore. */
final class ContainmentModel {

    private static final String[] WINGS = { "wing0", "wing1", "wing2", "wing3" };

    private ContainmentModel() {}

    static float cellAge(EntityPlayer player, float partial) {
        return cellAge(PortableWeaponClient.snapshot(player), partial);
    }

    /** Paid cells travel once, never on the intermediate four-tick beam pulses. Negative time is the next tray. */
    static float cellAge(Snapshot state, float partial) {
        if (state == null || state.shotSerial <= 0) return 16;
        boolean beam = state.shotInterval == ContainmentBeam.INTERVAL;
        if (beam && state.beamTicks > 0
            && state.beamTicks <= 12
            && state.reserve > 0
            && state.chargeTicks > 0
            && state.mode == WeaponMode.ALTERNATE) return Math.min(0, partial - state.beamTicks);
        float age = beam ? WeaponController.BEAM_TICKS - state.beamTicks : state.shotAge;
        return Math.max(0, Math.min(16, age + partial));
    }

    static Vec3 spent(float age) {
        double t = Math.max(0, age);
        return Vec3.createVectorHelper(-.095 * t, .09 * t - .027 * t * t, -.054 * t);
    }

    static Vec3 incoming(float age) {
        float fetch = WeaponMotion.ease((age - 3) / 5), seat = WeaponMotion.ease((age - 8) / 4);
        return Vec3
            .createVectorHelper(-.44 * (1 - seat), .094 * (fetch - seat) - .63 * (1 - fetch), .052 * (1 - fetch));
    }

    private static void cell(Vec3 travel, float roll, boolean projection) {
        GL11.glPushMatrix();
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GL11.glTranslated(travel.xCoord, travel.yCoord, travel.zCoord);
            GL11.glTranslatef(-.225F, -.038F, .157F);
            GL11.glRotatef(roll, 0, 0, 1);
            GL11.glTranslatef(.225F, .038F, -.157F);
            if (projection) {
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
                GL11.glDepthMask(false);
                GL11.glColor4f(.28F, .85F, 1F, .42F);
            }
            part("cell");
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    static void draw(EntityPlayer player, float partial, int mode) {
        Snapshot state = PortableWeaponClient.snapshot(player);
        boolean beam = mode == WeaponMode.ALTERNATE;
        float service = cellAge(state, partial);
        float travel = WeaponMotion.cellReach(service);
        float age = PortableWeaponClient.shotAge(player, partial);
        float power = beam && state != null && state.chargeTicks > 0 && state.beamTicks > 0 ? 1
            : (float) FieldMesh.clamp(1 - age / (beam ? 7 : 16));
        float aperture = (beam ? 0 : 3) + (beam ? 4 : 9) * power + 2 * travel;
        part("body");
        if (service < 0) {
            part("cell");
            double lift = WeaponMotion.ease(1 + service / 12);
            cell(Vec3.createVectorHelper(-.44, -1.18 + .55 * lift, .052), -20, true);
        } else if (service < 16) {
            if (state.spentCell && service < 10) cell(spent(service), service * 17, false);
            if (service >= 3) cell(incoming(service), -20 * (1 - WeaponMotion.ease((service - 3) / 5)), false);
        } else if (state == null || state.beamTicks > 0 || state.shotAge < WeaponKind.CONTAINMENT.interval) {
            part("cell");
        } else if (state.reserve > 0) cell(incoming(16), 0, true);
        for (int i = 0; i < WINGS.length; i++) {
            GL11.glPushMatrix();
            try {
                // Each tangential hinge is 15 cm from the axis at Z = -.68.
                float angle = 45 + i * 90;
                GL11.glTranslatef(0, .06F, -.68F);
                GL11.glRotatef(-angle, 0, 0, 1);
                GL11.glTranslatef(0, .15F, 0);
                GL11.glRotatef(aperture, 1, 0, 0);
                GL11.glTranslatef(0, -.15F, 0);
                GL11.glRotatef(angle, 0, 0, 1);
                GL11.glTranslatef(0, -.06F, .68F);
                part(WINGS[i]);
            } finally {
                GL11.glPopMatrix();
            }
        }
        try (MatrixAttributeScope scope = new MatrixAttributeScope(GL11.GL_ENABLE_BIT)) {
            GL11.glTranslatef(0, .06F, 0);
            GL11.glRotatef(32 * travel + 8 * power, 0, 0, 1);
            GL11.glTranslatef(0, -.06F, 0);
            part("rotor");
            if (power > .1F) GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glTranslatef(0, .06F, .018F * power);
            GL11.glRotatef(-56 * travel - 18 * power, 0, 0, 1);
            GL11.glTranslatef(0, -.06F, 0);
            part("core");
        }
    }

    static void drawCell() {
        GL11.glPushMatrix();
        try {
            GL11.glScalef(2.5F, 2.5F, 2.5F);
            GL11.glTranslatef(.225F, .038F, -.157F);
            part("cell");
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void part(String group) {
        PortableWeaponRenderer.part(WeaponKind.CONTAINMENT.modelKey, group);
    }
}
