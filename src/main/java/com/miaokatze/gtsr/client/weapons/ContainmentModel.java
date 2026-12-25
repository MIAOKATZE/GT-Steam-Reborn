// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.miaokatzecore.client.render.MatrixAttributeScope;

/** Project 1225. Only the shutters move off axis. The muzzle stays fixed in both modes. */
final class ContainmentModel {

    private static final String[] WINGS = { "wing0", "wing1", "wing2", "wing3" };

    private ContainmentModel() {}

    static void draw(EntityPlayer player, float partial, float reload, int mode) {
        Snapshot state = PortableWeaponClient.snapshot(player);
        boolean beam = mode == WeaponMode.ALTERNATE;
        float time = player == null ? 0 : player.ticksExisted + partial;
        float aperture = beam ? 0 : 4;
        if (beam && state != null && state.chargeTicks > 0) {
            aperture = 3 + (float) Math.sin(time * .48);
        } else if (!beam && state != null && state.shotSerial > 0) {
            float age = PortableWeaponClient.shotAge(player, partial);
            if (age > 0 && age < 16) aperture += 9 * (float) Math.sin(age * Math.PI / 16);
        }

        part("body");
        GL11.glPushMatrix();
        try {
            if (reload > 0) {
                Vec3 offset = WeaponPose.reloadOffset(WeaponKind.CONTAINMENT, WeaponMotion.transfer(reload));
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
            GL11.glRotatef(time * 2.5F, 0, 0, 1);
            GL11.glTranslatef(0, -.06F, 0);
            part("rotor");
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glTranslatef(0, .06F, .006F * (float) Math.sin(time * .28));
            GL11.glRotatef(-time * 7.5F, 0, 0, 1);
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
