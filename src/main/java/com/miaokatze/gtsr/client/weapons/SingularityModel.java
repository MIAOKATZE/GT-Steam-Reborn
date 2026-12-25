// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

/** Project 1017. The two moving vanes frame a lateral event horizon around the suspended core. */
final class SingularityModel {

    private SingularityModel() {}

    static void draw(EntityPlayer player, float partial, float reload) {
        Snapshot state = PortableWeaponClient.snapshot(player);
        float charge = PortableWeaponClient.chargeProgress(player, partial);
        float age = PortableWeaponClient.shotAge(player, partial);
        float impulse = (float) FieldMesh.clamp(1 - age / 7);
        boolean loaded = state != null && state.magazine > 0;
        GL11.glPushMatrix();
        try {
            // Match the moving right hand and the muzzle used by SingularityWeaponFx.
            Vec3 body = WeaponPose.singularityReloadBody(reload);
            GL11.glTranslated(body.xCoord, body.yCoord, body.zCoord);
            part("body");
            Vec3 barrel = WeaponPose.singularityReloadBarrel(reload);
            GL11.glTranslated(barrel.xCoord, barrel.yCoord, barrel.zCoord);
            part("barrel");

            // The rails separate for intake, clamp under load, then spring back against the stops.
            double gap = .016 * charge + body.zCoord * .10 + .021 * impulse;
            double slide = body.zCoord * .14 - .044 * charge + .046 * impulse;
            vane("crown", gap, slide);
            vane("keel", -gap, slide);

            float intake = reload > .2F && reload < .75F ? (float) Math.sin((reload - .2) * Math.PI / .55) : 0;
            float size = 1 - .12F * charge - .27F * intake;
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
            try {
                orbit("voidcore", 0, size);
                if (charge > 0 || intake > 0 || impulse > 0) GL11.glDisable(GL11.GL_LIGHTING);
                float angle = 120 * charge * charge + 35 * intake - 18 * impulse;
                orbit("horizon", angle, 1);
                if (state != null && state.ammoType == 1 && (loaded || intake > 0 || impulse > 0))
                    orbit("critical", -2 * angle, 1);
            } finally {
                GL11.glPopAttrib();
            }
        } finally {
            GL11.glPopMatrix();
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
