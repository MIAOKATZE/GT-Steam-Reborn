// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.miaokatzecore.client.render.SolidMesh;

/** Project 1017. The two moving vanes frame a lateral event horizon around the suspended core. */
final class SingularityModel {

    private SingularityModel() {}

    /** Shared with the left palm. Clear the lower rail before sliding one cartridge into its seat. */
    static Vec3 intakeOffset(float reload) {
        double reach = smooth((reload - .12F) / .30F), seat = smooth((reload - .42F) / .2F);
        return Vec3.createVectorHelper(-.47 + .15 * reach + .32 * seat, -.21 * (1 - reach), .49 * (1 - reach));
    }

    private static double smooth(double value) {
        double t = FieldMesh.clamp(value);
        return t * t * (3 - 2 * t);
    }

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
            boolean loading = reload >= .12F;
            boolean critical = state != null && state.ammoType == 1;
            double gap = .016 * charge + body.zCoord * (loading && critical ? .15 : .10) + .021 * impulse;
            double slide = body.zCoord * .14 - .044 * charge + .046 * impulse;
            vane("crown", gap, slide);
            vane("keel", -gap, slide);

            float intake = loading && reload < .75F ? (float) Math.sin((reload - .12) * Math.PI / .63) : 0;
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
            try {
                float angle = 120 * charge * charge + 35 * intake - 18 * impulse;
                orbit("horizon", angle, 1);
                if (loading || loaded || state == null) {
                    GL11.glPushMatrix();
                    try {
                        if (loading) {
                            Vec3 shift = intakeOffset(reload);
                            GL11.glTranslated(shift.xCoord, shift.yCoord, shift.zCoord);
                            // The authored voidcore is just two caps at x = +/- .135, normally joined by the receiver.
                            if (reload < .62F) sleeve();
                        }
                        orbit("voidcore", 0, 1 - .12F * charge);
                        if (critical) {
                            if (charge > 0 || intake > 0) GL11.glDisable(GL11.GL_LIGHTING);
                            orbit("critical", -2 * angle, 1);
                        }
                    } finally {
                        GL11.glPopMatrix();
                    }
                }
            } finally {
                GL11.glPopAttrib();
            }
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void sleeve() {
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glTranslated(0, .076875, -.74);
            GL11.glRotated(90, 0, 1, 0);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            SolidMesh.ring(0, .078, .1347, -.1347, 0x26323C, 1);
        } finally {
            GL11.glPopAttrib();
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
