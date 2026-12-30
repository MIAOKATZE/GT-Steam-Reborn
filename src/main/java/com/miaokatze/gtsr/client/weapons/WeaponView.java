// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.client.encounter.GravityView;
import com.miaokatze.gtsr.client.encounter.GripInterpolation;
import com.miaokatze.gtsr.client.weapons.outpost.EntityVisualCasing;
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
    private final Turn turn;

    private WeaponView(WeaponPose.Physical pose, EntityPlayer player, float partial) {
        turn = null;
        origin = GravityView.weaponOrigin(player, pose.origin, partial, false);
        right = pose.right;
        up = pose.up;
        forward = pose.forward;
        scale = WeaponPose.SCALE;
    }

    // Hip framing keeps the front post and the top of the hand clear of the crosshair at 70 degrees.
    WeaponView(Vec3 eye, Vec3 r, Vec3 u, Vec3 f, float reach) {
        turn = null;
        scale = .465;
        Vec3 offset = basis(r, u, f, .235, -.265 + .014 * reach, .46);
        origin = eye.addVector(offset.xCoord, offset.yCoord, offset.zCoord);
        // Keep the stock planted. The feed clears the receiver on the left, below the sight.
        double roll = Math.toRadians(7 * reach), c = Math.cos(roll), s = Math.sin(roll);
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

    static boolean displayed(EntityPlayer player) {
        return local(player) || GravityView.posing(player) || GravityView.bracing(player);
    }

    static WeaponView held(EntityPlayer player, WeaponKind kind, float partial) {
        boolean first = local(player);
        WeaponView rest = first
            ? new WeaponView(
                GravityView.weaponOrigin(player, WeaponPose.eye(player, partial), partial, true),
                WeaponPose.right(player, partial),
                WeaponPose.up(player, partial),
                WeaponPose.forward(player, partial),
                kind == WeaponKind.SINGULARITY ? .27F * PortableWeaponClient.corePower(player, partial)
                    : WeaponMotion.reach(PortableWeaponClient.reloadProgress(player, partial)))
            : new WeaponView(WeaponPose.physical(player, kind, partial), player, partial);
        if (first && kind == WeaponKind.CONTAINMENT) {
            float age = ContainmentModel.cellAge(player, partial);
            if (age < 16) rest = new WeaponView(rest, WeaponMotion.cellReach(age));
        }
        return GravityView.posing(player) ? new WeaponView(rest, player, partial, first) : rest;
    }

    // Expose the side carrier below the sight. The barrel tip stays fixed through the entire paid beam.
    WeaponView(WeaponView rest, float service) {
        scale = rest.scale;
        turn = null;
        double tilt = Math.toRadians(service), roll = Math.toRadians(7 * service);
        double c = Math.cos(tilt), s = Math.sin(tilt);
        forward = basis(rest.right, rest.up, rest.forward, 0, -s, c);
        right = basis(rest.right, rest.up, rest.forward, Math.cos(roll), -c * Math.sin(roll), -s * Math.sin(roll));
        up = basis(rest.right, rest.up, rest.forward, Math.sin(roll), c * Math.cos(roll), s * Math.cos(roll));
        Vec3 tip = WeaponPose.localMuzzle(WeaponKind.CONTAINMENT);
        Vec3 back = basis(right, up, forward, -tip.xCoord * scale, -tip.yCoord * scale, tip.zCoord * scale);
        origin = rest.point(tip)
            .addVector(back.xCoord, back.yCoord, back.zCoord);
    }

    private static final class Turn {

        private final Vec3 axis;
        private final double sin, cos;

        Turn(Vec3 axis, double angle) {
            this.axis = axis;
            sin = Math.sin(angle);
            cos = Math.cos(angle);
        }

        Vec3 rotate(Vec3 v) {
            return basis(v, axis.crossProduct(v), axis, cos, sin, (1 - cos) * axis.dotProduct(v));
        }
    }

    // First person counters world roll about the sight line. F5 and observers inherit RenderPlayer's body pivot.
    private WeaponView(WeaponView rest, EntityPlayer p, float partial, boolean first) {
        Vec3 pivot = WeaponPose.eye(p, partial);
        Vec3 axis;
        if (first) axis = WeaponPose.forward(p, partial);
        else {
            double yaw = Math.toRadians(WeaponPose.yaw(p, partial));
            axis = Vec3.createVectorHelper(-Math.sin(yaw), 0, Math.cos(yaw));
            pivot.yCoord = p.prevPosY + (p.posY - p.prevPosY) * partial - p.yOffset + p.height * .5;
            if (p.isSneaking() && !(p instanceof EntityPlayerSP)) pivot.yCoord -= .125;
        }
        float degrees = GravityView.weaponRoll(p, partial, first);
        turn = new Turn(axis, Math.toRadians(degrees));
        // The first-frame flash is placed before renderWorld temporarily restores the same camera sample.
        Vec3 from = p == Minecraft.getMinecraft().thePlayer ? GripInterpolation.previous(Minecraft.getMinecraft())
            : null;
        double drop = first ? GravityView.eyeDescent(p, degrees) : 0;
        Vec3 offset = turn.rotate(pivot.subtract(rest.origin));
        origin = pivot.addVector(
            offset.xCoord + ((from == null ? p.lastTickPosX : from.xCoord) - p.prevPosX) * (1 - partial),
            offset.yCoord + ((from == null ? p.lastTickPosY : from.yCoord) - p.prevPosY) * (1 - partial) - drop,
            offset.zCoord + ((from == null ? p.lastTickPosZ : from.zCoord) - p.prevPosZ) * (1 - partial));
        right = turn.rotate(rest.right);
        up = turn.rotate(rest.up);
        forward = turn.rotate(rest.forward);
        scale = rest.scale;
    }

    /** Rotate the random port clearance and initial impulse once. Gravity takes over after ejection. */
    void eject(EntityVisualCasing casing, Vec3 port) {
        if (turn == null) return;
        Vec3 offset = turn.rotate(Vec3.createVectorHelper(casing.posX - port.xCoord, 0, casing.posZ - port.zCoord));
        casing.setPosition(port.xCoord + offset.xCoord, port.yCoord + offset.yCoord, port.zCoord + offset.zCoord);
        casing.prevPosX = casing.posX;
        casing.prevPosY = casing.posY;
        casing.prevPosZ = casing.posZ;
        Vec3 velocity = turn.rotate(Vec3.createVectorHelper(casing.motionX, casing.motionY, casing.motionZ));
        casing.motionX = velocity.xCoord;
        casing.motionY = velocity.yCoord;
        casing.motionZ = velocity.zCoord;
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
        final boolean first;

        Launch(WeaponKind kind, Vec3 world, Vec3 view, boolean first) {
            this.kind = kind;
            this.world = world;
            this.view = view;
            this.first = first;
        }
    }

    static void reset() {
        RECENT.clear();
    }

    static void remember(WeaponKind kind, Vec3 world, Vec3 view, boolean first) {
        if (RECENT.size() == 8) RECENT.removeLast();
        RECENT.addFirst(new Launch(kind, world, view, first));
    }

    static Vec3 flight(EntityWeaponProjectile projectile, double age, Vec3 point) {
        if (age >= 4 || projectile.fragment() || RECENT.isEmpty()) return point;
        for (Launch launch : RECENT) {
            if (launch.kind == projectile.kind() && launch.world.squareDistanceTo(projectile.visualOrigin()) == 0) {
                if (launch.first && !local(Minecraft.getMinecraft().thePlayer)) return point;
                return flight(point, launch.world, launch.view, launch.kind, projectile.mode(), age);
            }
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
        return displayed(player) ? held(player, kind, partial).muzzle(kind) : world;
    }
}
