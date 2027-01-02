// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.client.encounter.GravityView;
import com.miaokatze.gtsr.client.encounter.GripInterpolation;
import com.miaokatze.gtsr.client.weapons.outpost.EntityVisualCasing;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

/** One model basis for the mesh, both hands and local effects. Never used by collision or aiming. */
public final class WeaponView {

    final Vec3 origin, right, up, forward;
    final double scale;
    private final Turn turn;

    private WeaponView(WeaponPose.Physical pose, Vec3 socket) {
        turn = null;
        origin = socket;
        right = pose.right;
        up = pose.up;
        forward = pose.forward;
        scale = WeaponPose.SCALE;
    }

    @Desugar
    private record Hold(double side, double height, double depth, double cant, double stroke) {}

    private static final Hold LM12 = new Hold(.212, -.247, .555, 8, .036);
    private static final Hold T20 = new Hold(.200, -.246, .570, 10, .126);
    private static final Hold QLZ04 = new Hold(.186, -.248, .515, 4, .090);
    private static final Hold SINGULARITY = new Hold(.220, -.258, .525, 2, .108);
    private static final Hold CONTAINMENT = new Hold(.209, -.252, .535, 3, .052);

    private static Hold hold(WeaponKind kind) {
        return switch (kind) {
            case LM12 -> LM12;
            case T20 -> T20;
            case QLZ04 -> QLZ04;
            case SINGULARITY -> SINGULARITY;
            case CONTAINMENT -> CONTAINMENT;
        };
    }

    // The handle is above the bore. Bring the gun inboard and cant the handle clear of the sight when focusing.
    WeaponView(Vec3 eye, Vec3 r, Vec3 u, Vec3 f, WeaponKind kind, float reach, float focus) {
        turn = null;
        scale = .465;
        Hold h = hold(kind);
        double aim = focus * (1 - reach);
        Vec3 offset = basis(
            r,
            u,
            f,
            h.side + (.085 - h.side) * aim,
            h.height + (-.224 - h.height) * aim + .014 * reach,
            h.depth + .054 * aim);
        origin = eye.addVector(offset.xCoord, offset.yCoord, offset.zCoord);
        double yaw = Math.toRadians(6 - 3 * aim), pitch = Math.toRadians(5 - aim);
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        // At a steeper cant the T20 loader sweeps across the reticle while releasing the old box.
        double roll = Math.toRadians(h.cant + (12 - h.cant) * aim + Math.min(7, 14 - h.cant) * reach);
        double c = Math.cos(roll), s = Math.sin(roll);
        right = basis(r, u, f, cy * c, sp * sy * c - cp * s, cp * sy * c + sp * s);
        up = basis(r, u, f, cy * s, sp * sy * s + cp * c, cp * sy * s - sp * c);
        forward = basis(r, u, f, -sy, sp * cy, cp * cy);
    }

    // Rotate about the grip, then let the whole assembly slide back along the original bore.
    WeaponView(WeaponView rest, WeaponKind kind, float recoil) {
        turn = null;
        scale = rest.scale;
        double stroke = recoil * hold(kind).stroke;
        double angle = Math.toRadians(31 * stroke), c = Math.cos(angle), s = Math.sin(angle);
        right = rest.right;
        up = basis(right, rest.up, rest.forward, 0, c, -s);
        forward = basis(right, rest.up, rest.forward, 0, s, c);
        Vec3 grip = WeaponPose.localGrip(), pivot = rest.point(grip);
        Vec3 back = basis(right, up, forward, -grip.xCoord, -grip.yCoord, grip.zCoord);
        origin = pivot.addVector(
            (back.xCoord - stroke * rest.forward.xCoord) * scale,
            (back.yCoord - stroke * rest.forward.yCoord) * scale,
            (back.zCoord - stroke * rest.forward.zCoord) * scale);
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

    private static WeaponView kick(WeaponView rest, EntityPlayer player, WeaponKind kind, float partial) {
        float amount = PortableWeaponClient.heldRecoil(player, partial);
        return amount > 0 ? new WeaponView(rest, kind, amount) : rest;
    }

    // Sleeves already inherit the player's gravity transform. Apply that correction only to the separate gun pass.
    static WeaponView carried(EntityPlayer player, WeaponKind kind, float partial, boolean sleeves) {
        WeaponPose.Physical pose = WeaponPose.physical(player, kind, partial);
        Vec3 origin = sleeves ? pose.origin : GravityView.weaponOrigin(player, pose.origin, partial, false);
        return kick(new WeaponView(pose, origin), player, kind, partial);
    }

    static WeaponView held(EntityPlayer player, WeaponKind kind, float partial) {
        boolean first = local(player);
        WeaponView rest = first
            ? new WeaponView(
                GravityView.weaponOrigin(player, WeaponPose.eye(player, partial), partial, true),
                WeaponPose.right(player, partial),
                WeaponPose.up(player, partial),
                WeaponPose.forward(player, partial),
                kind,
                kind == WeaponKind.SINGULARITY ? .27F * PortableWeaponClient.corePower(player, partial)
                    : WeaponMotion.reach(PortableWeaponClient.reloadProgress(player, partial)),
                PortableWeaponClient.focusProgress())
            : carried(player, kind, partial, false);
        if (first && kind == WeaponKind.CONTAINMENT) {
            float age = ContainmentModel.cellAge(player, partial);
            if (age < 16) rest = new WeaponView(rest, WeaponMotion.cellReach(age));
        }
        if (first) rest = kick(rest, player, kind, partial);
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
