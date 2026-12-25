// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

/** One model basis for the mesh, both hands and local effects. Never used by collision or aiming. */
public final class WeaponView {

    private static final double YAW = Math.toRadians(6), PITCH = Math.toRadians(5);
    private static final double CY = Math.cos(YAW), SY = Math.sin(YAW), CP = Math.cos(PITCH), SP = Math.sin(PITCH);

    final Vec3 origin, right, up, forward;
    final double scale;

    private WeaponView(WeaponPose.Physical pose) {
        origin = pose.origin;
        right = pose.right;
        up = pose.up;
        forward = pose.forward;
        scale = WeaponPose.SCALE;
    }

    // Hip framing keeps the front post and the top of the hand clear of the crosshair at 70 degrees.
    WeaponView(Vec3 eye, Vec3 r, Vec3 u, Vec3 f, float reach) {
        scale = .465;
        Vec3 offset = basis(r, u, f, .235, -.265 + .06 * reach, .46 + .168 * reach);
        origin = eye.addVector(offset.xCoord, offset.yCoord, offset.zCoord);
        // Roll the receiver out to expose the left-hand feed, leaving the bore direction unchanged.
        double roll = Math.toRadians(13 * reach), c = Math.cos(roll), s = Math.sin(roll);
        right = basis(r, u, f, CY * c, SP * SY * c - CP * s, CP * SY * c + SP * s);
        up = basis(r, u, f, CY * s, SP * SY * s + CP * c, CP * SY * s - SP * c);
        forward = basis(r, u, f, -SY, SP * CY, CP * CY);
    }

    private static Vec3 basis(Vec3 r, Vec3 u, Vec3 f, double x, double y, double depth) {
        return Vec3.createVectorHelper(
            r.xCoord * x + u.xCoord * y + f.xCoord * depth,
            r.yCoord * x + u.yCoord * y + f.yCoord * depth,
            r.zCoord * x + u.zCoord * y + f.zCoord * depth);
    }

    static boolean local(EntityPlayer player) {
        Minecraft mc = Minecraft.getMinecraft();
        return player != null && player == mc.thePlayer
            && mc.renderViewEntity == player
            && mc.gameSettings.thirdPersonView == 0;
    }

    static WeaponView held(EntityPlayer player, WeaponKind kind, float partial) {
        if (!local(player)) return new WeaponView(WeaponPose.physical(player, kind, partial));
        return new WeaponView(
            WeaponPose.eye(player, partial),
            WeaponPose.right(player, partial),
            WeaponPose.up(player, partial),
            WeaponPose.forward(player, partial),
            kind == WeaponKind.SINGULARITY ? 0
                : WeaponMotion.reach(PortableWeaponClient.reloadProgress(player, partial)));
    }

    Vec3 point(Vec3 local) {
        Vec3 offset = basis(right, up, forward, local.xCoord, local.yCoord, -local.zCoord);
        return origin.addVector(offset.xCoord * scale, offset.yCoord * scale, offset.zCoord * scale);
    }

    Vec3 muzzle(WeaponKind kind) {
        return point(WeaponPose.localMuzzle(kind));
    }

    // Effects and projectile spawn data carry the exact same launch doubles. Freeze the offset at firing,
    // so turning or walking after firing cannot steer a slow spark. Never infer ownership from proximity.
    private static final Deque<Launch> RECENT = new ArrayDeque<>();

    private static final class Launch {

        final WeaponKind kind;
        final Vec3 world, view;

        Launch(WeaponKind kind, Vec3 world, Vec3 view) {
            this.kind = kind;
            this.world = world;
            this.view = view;
        }
    }

    static void reset() {
        RECENT.clear();
    }

    static void remember(WeaponKind kind, Vec3 world, Vec3 view) {
        if (RECENT.size() == 8) RECENT.removeLast();
        RECENT.addFirst(new Launch(kind, world, view));
    }

    static Vec3 flight(EntityWeaponProjectile projectile, double age, Vec3 point) {
        if (age >= 4 || projectile.fragment() || RECENT.isEmpty() || !local(Minecraft.getMinecraft().thePlayer))
            return point;
        for (Launch launch : RECENT) {
            if (launch.kind == projectile.kind() && launch.world.squareDistanceTo(projectile.visualOrigin()) == 0)
                return flight(point, launch.world, launch.view, launch.kind, projectile.mode(), age);
        }
        return point;
    }

    /** The first visible segment meets the real path at tick one, or after 1.8 blocks for slow sparks. */
    public static Vec3 flight(Vec3 point, Vec3 world, Vec3 view, WeaponKind kind, int mode, double age) {
        double weight = 1 - age * Math.min(1, WeaponMode.projectileSpeed(kind, mode) / 1.8);
        if (weight <= 0) return point;
        return point.addVector(
            (view.xCoord - world.xCoord) * weight,
            (view.yCoord - world.yCoord) * weight,
            (view.zCoord - world.zCoord) * weight);
    }

    public static Vec3 previewMuzzle(EntityPlayer player, WeaponKind kind, float partial, Vec3 world) {
        return local(player) ? held(player, kind, partial).muzzle(kind) : world;
    }
}
