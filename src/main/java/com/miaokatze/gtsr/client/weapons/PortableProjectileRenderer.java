// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.client.weapons.outpost.CurvedAimTrajectoryRenderer;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;

/** GT-Outpost ProjectileObjRenderer velocity-facing nose (+Z), MiaoKatze, originally AGPL-3.0-or-later. */
final class PortableProjectileRenderer extends Render {

    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        EntityWeaponProjectile projectile = (EntityWeaponProjectile) entity;
        WeaponKind kind = projectile.kind();
        Vec3 visual = visualPoint(projectile, partial);
        double physicalX = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partial;
        double physicalY = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partial;
        double physicalZ = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partial;
        x += visual.xCoord - physicalX;
        y += visual.yCoord - physicalY;
        z += visual.zCoord - physicalZ;
        if (kind == WeaponKind.SINGULARITY) {
            if (entity.isDead || FieldMesh.eyeDistanceSquared(x, y, z) >= 112 * 112) return;
            try (GlScope scope = new GlScope()) {
                FieldMesh mesh = new FieldMesh(x, y, z);
                boolean charged = projectile.mode() == WeaponMode.ALTERNATE;
                int tint = PortableSingularityRenderer.color(projectile.critical());
                double distance = mesh.distance();
                double visible = FieldMesh.clamp((distance - .18) / .8) * FieldMesh.attenuation(distance, 112);
                if (visible <= 0) return;
                int steps = FieldMesh.low() || distance > 44 ? 3 : charged ? 8 : 6;
                mesh.begin(true);
                for (int i = 1; i <= steps; i++) {
                    float age = i * (charged ? 2.2F : 1.6F) / steps;
                    if (age > projectile.flightAge() - 1 + partial) break;
                    Vec3 tail = visualPoint(projectile, partial - age);
                    double power = visible * (1 - i / (steps + 1D));
                    mesh.halo(
                        tail.xCoord - visual.xCoord,
                        tail.yCoord - visual.yCoord,
                        tail.zCoord - visual.zCoord,
                        0,
                        (charged ? .135 : .092) * power,
                        charged && i == 1 ? 0xFFBC7D : tint,
                        .36 * power,
                        0,
                        6);
                }
                mesh.draw();
                PortableSingularityRenderer.drawCore(
                    mesh,
                    projectile.flightAge() + partial,
                    charged ? .127 : .086,
                    .47,
                    projectile.critical(),
                    charged,
                    true,
                    visible);
            }
            return;
        }
        String key = kind == WeaponKind.LM12 ? "bullet" : "bullet_he";
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(x, y, z);
            Vec3 before = visualPoint(projectile, Math.max(0, partial - .01F));
            Vec3 after = visualPoint(projectile, partial + .01F);
            double vx = after.xCoord - before.xCoord, vy = after.yCoord - before.yCoord,
                vz = after.zCoord - before.zCoord;
            double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
            // Same as GTO's visual velocity channel: mathematical yaw and positive-up pitch.
            float heading = speed > 1e-6 ? (float) Math.toDegrees(Math.atan2(vx, vz)) : -entity.rotationYaw;
            float elevation = speed > 1e-6 ? (float) Math.toDegrees(Math.asin(vy / speed)) : -entity.rotationPitch;
            GL11.glRotatef(heading, 0, 1, 0);
            GL11.glRotatef(-elevation, 1, 0, 0);
            float scale = projectile.fragment() ? .12F
                : kind == WeaponKind.LM12 ? .13F : kind == WeaponKind.T20 ? .27F : .36F;
            GL11.glScalef(scale, scale, scale);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_NORMALIZE);
            GL11.glColor4f(1, 1, 1, 1);
            PortableWeaponRenderer.bind(key);
            PortableWeaponRenderer.part(key, "all");
        }
    }

    static Vec3 visualPoint(EntityWeaponProjectile projectile, float partial) {
        Vec3 origin = projectile.visualOrigin(), direction = projectile.visualDirection();
        if (origin == null || direction == null)
            return Vec3.createVectorHelper(projectile.posX, projectile.posY, projectile.posZ);
        double age = Math.max(0, projectile.flightAge() - 1 + partial);
        Vec3 point = CurvedAimTrajectoryRenderer
            .point(origin, direction, projectile.kind(), age, projectile.fragment(), projectile.mode());
        return WeaponView.flight(projectile, age, point);
    }

    protected ResourceLocation getEntityTexture(Entity entity) {
        return new ResourceLocation("gtsr", "textures/weapons/bullet.png");
    }
}
