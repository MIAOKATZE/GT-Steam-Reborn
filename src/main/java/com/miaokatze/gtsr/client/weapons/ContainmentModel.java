// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.miaokatzecore.client.render.MatrixAttributeScope;

/** Project 1225. The shield opens about four tangential hinges. The muzzle remains on the physical bore. */
final class ContainmentModel {

    private static final String[] WINGS = { "wing0", "wing1", "wing2", "wing3" };

    private ContainmentModel() {}

    static float cellAge(EntityPlayer player, float partial) {
        return cellAge(PortableWeaponClient.snapshot(player), partial);
    }

    /** A pulse refreshes shotAge every four ticks. Only the start of a paid window cycles the carrier. */
    static float cellAge(Snapshot state, float partial) {
        if (state == null || state.shotSerial <= 0) return 15;
        boolean beam = state.shotInterval == ContainmentBeam.INTERVAL;
        float age = beam ? WeaponController.BEAM_TICKS - state.beamTicks : state.shotAge;
        return Math.max(0, Math.min(15, age + partial));
    }

    static float cellTravel(float age) {
        float t = Math.max(0, Math.min(1, Math.min(age / 4, (12 - age) / 5)));
        return t * t * (3 - 2 * t);
    }

    static Vec3 cellOffset(float travel) {
        return Vec3.createVectorHelper(-.245 * travel, -.055 * travel, 0);
    }

    static void draw(EntityPlayer player, float partial, float reload, int mode) {
        Snapshot state = PortableWeaponClient.snapshot(player);
        boolean beam = mode == WeaponMode.ALTERNATE;
        float travel = cellTravel(cellAge(state, partial));
        float age = PortableWeaponClient.shotAge(player, partial);
        float power = beam && state != null && state.chargeTicks > 0 && state.beamTicks > 0 ? 1
            : (float) FieldMesh.clamp(1 - age / (beam ? 7 : 16));
        float aperture = (beam ? 0 : 3) + (beam ? 4 : 9) * power + 2 * travel;

        part("body");
        GL11.glPushMatrix();
        try {
            if (reload > 0 || travel > 0) {
                Vec3 offset = reload > 0
                    ? WeaponPose.reloadOffset(WeaponKind.CONTAINMENT, WeaponMotion.transfer(reload))
                    : cellOffset(travel);
                GL11.glTranslated(offset.xCoord, offset.yCoord, offset.zCoord);
            }
            part("cell");
        } finally {
            GL11.glPopMatrix();
        }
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
