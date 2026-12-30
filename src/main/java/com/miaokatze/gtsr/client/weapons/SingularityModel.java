// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.entity.player.EntityPlayer;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;

/** Project 1017. The two moving vanes frame a lateral event horizon around the suspended core. */
final class SingularityModel {

    private SingularityModel() {}

    static void draw(EntityPlayer player, float partial) {
        Snapshot state = PortableWeaponClient.snapshot(player);
        float power = PortableWeaponClient.corePower(player, partial);
        float age = PortableWeaponClient.shotAge(player, partial);
        float impulse = 1 - WeaponMotion.ease(age / 16);
        boolean critical = state != null && state.ammoType == 1;
        float cycle = player == null ? 0 : PortableWeaponClient.modelTime(player, partial) % 360;
        // The support hand stays on the insulated rail. Only the pressure jacket travels.
        part("body");
        part("barrel");
        double gap = .042 * power + .021 * impulse;
        double slide = .083 * power * power - .056 * impulse;
        vane("crown", gap, slide);
        vane("keel", -gap, slide);
        float angle = 175 * power * power + (power > 0 ? cycle * 3 : 0) - 28 * impulse;
        orbit("horizon", angle, 1);
        if (state == null || power > 0) {
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
            try {
                if (power > .2F) GL11.glDisable(GL11.GL_LIGHTING);
                orbit("voidcore", 0, state == null ? 1 : .55F + .45F * power);
                if (critical) orbit("critical", -2 * angle, 1);
            } finally {
                GL11.glPopAttrib();
            }
        }
    }

    private static void vane(String group, double gap, double slide) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(0, gap, slide);
            part(group);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void orbit(String group, float angle, float scale) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(0, .076875F, -.74F);
            GL11.glRotatef(angle, 1, 0, 0);
            GL11.glScalef(1, scale, scale);
            GL11.glTranslatef(0, -.076875F, .74F);
            part(group);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void part(String group) {
        PortableWeaponRenderer.part(WeaponKind.SINGULARITY.modelKey, group);
    }
}
