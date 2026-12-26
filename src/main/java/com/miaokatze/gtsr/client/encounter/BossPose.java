// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

/** One articulated pose per live boss. No world, entity, texture or mesh is held by the value. */
final class BossPose {

    private static final Map<Entity, BossPose> POSES = new WeakHashMap<>();
    private final Map<String, Joint> joints = new HashMap<>();
    private final DoubleBuffer buffer = ByteBuffer.allocateDirect(16 * Double.BYTES)
        .order(ByteOrder.nativeOrder())
        .asDoubleBuffer();
    private final Quaterniond rotation = new Quaterniond();
    private final Vector3d position = new Vector3d();
    private final Matrix4d local = new Matrix4d();
    private final Quaterniond target = new Quaterniond();
    private final Vector3d anchor = new Vector3d();
    private int frame;
    private String clip;
    private double last, start, blend, drive, recoil, hurt, fall, turn;
    private boolean changed;
    private float facing;
    private FoundryMotion foundry;
    private HiveMotion hive;
    private ObserverMotion eye;
    private CourtMotion court;
    private BossRigMotion.Throne throne;
    private BossRigMotion.Crush crush;
    private BossRigMotion.Silence silence;
    private BossRigMotion.Meteor meteor;
    private BossRigMotion.Domain domain;
    private BossRigMotion.Command command;

    static BossPose of(EntityLivingBase entity, String code, String clip, double tick, int skill, float facing,
        float partial) {
        BossPose pose = POSES.computeIfAbsent(entity, ignored -> new BossPose());
        double now = entity.ticksExisted + (double) partial;
        // Exposure can begin on contact, while the same cast is still braking or following through.
        if ("dc-02".equals(code) && "exposed".equals(clip)
            && entity instanceof EntityOldEcho echo
            && echo.getSkillId() > 0) clip = BossRigMotion.industrialClip(true, echo.getSkillId());
        int contact = BossRigMotion.contact(code, skill);
        pose.begin(clip, now, tick, contact, facing);
        if (skill == EntitySilentKing.SKILL_THRONE && entity instanceof EntitySilentKing king) {
            pose.sampleThrone(king.getSkillTicks() + (double) partial);
        } else pose.throne = null;
        if (skill == EntitySilentKing.SKILL_ECHO && entity instanceof EntitySilentKing king) {
            pose.sampleCrush(king.getSkillTicks() + (double) partial, king.getCombatPhase());
        } else pose.crush = null;
        if (entity instanceof EntitySilentKing king) pose.sampleKing(king, skill, partial);
        double age = entity.maxHurtTime - entity.hurtTime + partial;
        pose.hurt = entity.hurtTime <= 0 || entity.getHealth() <= 0 ? 0
            : BossRigMotion.smooth(age / 2) * (1 - BossRigMotion.smooth((age - 2) / 7));
        if (code.equals("dc-02") && entity instanceof EntityOldEcho echo) {
            int remaining = echo.foundryExposureTicks();
            if (clip.startsWith("death")) pose.sampleFoundry(-1, tick, 0, -1);
            else if (skill > 0 || remaining > 0) pose.sampleFoundry(
                echo.getSkillId(),
                echo.getSkillTicks() + (double) partial,
                echo.getCombatPhase(),
                remaining > 0 ? FoundryClock.EXPOSED - remaining + partial : -1);
            else pose.foundry = null;
            if (skill >= 8 && skill <= 10 && pose.foundry != null)
                pose.foundry.follow(tick - contact, echo.posX - echo.prevPosX, echo.posZ - echo.prevPosZ, facing);
        } else if (code.equals("dc-08") && entity instanceof EntityOldEcho echo) {
            int remaining = echo.hiveExposureTicks();
            int cast = clip.startsWith("death") ? -1 : remaining > 0 ? echo.getSkillId() : skill;
            pose.sampleHive(
                cast,
                cast > 0 ? echo.getSkillTicks() + (double) partial : tick,
                echo.getCombatPhase(),
                echo.hiveVoiceMask(),
                remaining > 0 ? HiveClock.EXPOSED - remaining + partial : -1);
        } else if (code.equals("do-02") && entity instanceof EntityOldEcho echo && echo.isObserverBattle()) {
            int cast = echo.isExposed() ? echo.getSkillId() : skill;
            pose.sampleObserver(
                cast,
                cast > 0 ? echo.getSkillTicks() + (double) partial : tick,
                echo.getCombatPhase(),
                Math.max(0, echo.getPhaseLockTicks() - partial),
                echo.prevRotationPitch + (echo.rotationPitch - echo.prevRotationPitch) * partial,
                echo.isConvulsing());
            if (cast == ObserverClock.BLADE) {
                CombatGeometry cut = CausalBlade.wound(echo);
                if (cut != null) {
                    double yaw = Math.toRadians(180 - facing);
                    double scale = echo.height / 40.0;
                    double x = cut.x - (echo.lastTickPosX + partial * (echo.posX - echo.lastTickPosX));
                    double y = cut.y - (echo.lastTickPosY + partial * (echo.posY - echo.lastTickPosY));
                    double z = cut.z - (echo.lastTickPosZ + partial * (echo.posZ - echo.lastTickPosZ));
                    pose.eye.draw(
                        echo.getSkillTicks() + (double) partial,
                        (x * Math.cos(yaw) - z * Math.sin(yaw)) / scale,
                        y / scale,
                        (x * Math.sin(yaw) + z * Math.cos(yaw)) / scale,
                        scale);
                }
            }
        } else if (code.equals("do-01") && entity instanceof EntityOldEcho echo && echo.isCourtBattle()) {
            pose.sampleCourt(
                skill,
                skill > 0 ? echo.getSkillTicks() + (double) partial : tick,
                BossRigMotion.formTick(echo.getCombatPhase(), echo.getPhaseLockTicks(), partial));
        }
        return pose;
    }

    void sampleCourt(int skill, double tick, double form) {
        if (court == null) court = new CourtMotion();
        court.sample(clip, skill, tick, form, last);
    }

    void sampleObserver(int skill, double tick, int phase, double phaseLeft, double pitch, boolean confused) {
        if (eye == null) eye = new ObserverMotion();
        eye.sample(clip, skill, tick, phase, phaseLeft, last, facing, pitch, confused);
    }

    void sampleHive(int skill, double tick, int phase, int voices, double exposure) {
        if (hive == null) hive = new HiveMotion();
        hive.sample(clip, skill, tick, phase, voices, exposure);
    }

    float radiance(String code, String bone) {
        if (court != null) return court.light(bone);
        if (eye != null) return eye.light(bone);
        if ("dc-08".equals(code)) return HiveMotion.light(hive, bone);
        return "dc-02".equals(code) ? FoundryMotion.light(foundry, bone) : 1;
    }

    void sampleFoundry(int skill, double tick, int phase, double exposure) {
        if (foundry == null) foundry = new FoundryMotion();
        foundry.sample(skill, tick, phase, exposure);
    }

    private void sampleKing(EntitySilentKing king, int skill, float partial) {
        double tick = king.getSkillTicks() + (double) partial;
        int phase = king.getCombatPhase();
        if (skill == EntitySilentKing.SKILL_PULSE) sampleSilence(tick, phase);
        else silence = null;
        // EncounterEntityRenderer lets an active attack (including the linked seal) take priority.
        if (skill == EntitySilentKing.SKILL_CROWN && king.getMeteorTicks() >= 0)
            sampleMeteor(king.getMeteorTicks() + (double) partial);
        else meteor = null;
        if (skill == EntitySilentKing.SKILL_SHOCK) sampleDomain(tick, phase);
        else domain = null;
        switch (skill) {
            case EntitySilentKing.SKILL_SWEEP, EntitySilentKing.SKILL_SEAL, EntitySilentKing.SKILL_ORBIT, EntitySilentKing.SKILL_EDICT, EntitySilentKing.SKILL_VERDICT -> sampleCommand(
                skill,
                tick,
                phase,
                king.getGravityDirection(),
                skill == EntitySilentKing.SKILL_ORBIT ? RoyalCue.heading(king) : 0,
                skill == EntitySilentKing.SKILL_EDICT ? RoyalCue.side(king) : 0);
            default -> command = null;
        }
    }

    void begin(String name, double now, double time, int contact, float yaw) {
        frame++;
        boolean resume = clip == null || now < last || now - last > 6;
        changed = !resume && !name.equals(clip);
        if (changed) start = now;
        if (resume) start = now - 10;
        clip = name;
        double duration = name.startsWith("death") ? 3 : "idle".equals(name) || "walk".equals(name) ? 7 : 4;
        blend = BossRigMotion.smooth((now - start) / duration);
        drive = contact > 0 ? BossRigMotion.drive(time - contact) : 0;
        recoil = contact > 0 ? BossRigMotion.drive(time - contact - 1.75) : 0;
        fall = name.startsWith("death") ? 1 - BossRigMotion.smooth(time / 21) : 0;
        if (resume) turn = 0;
        else if (now > last) {
            double delta = BossRigMotion.facing(facing, yaw, 1) - facing;
            double velocity = Math.max(-1, Math.min(1, delta / (12 * (now - last))));
            turn += (velocity - turn) * (1 - Math.exp((last - now) * .55));
        }
        facing = yaw;
        last = now;
    }

    /** Rest-relative transforms. Feet, throne, dais and world-space attack geometry stay on their authored clocks. */
    void accent(String code, String bone, Matrix4d out) {
        double pitch = 0, roll = 0;
        switch (code) {
            case "dc-02" -> {
                FoundryMotion.armor(bone, out, hurt);
                return;
            }
            case "dc-10" -> {
                // The waist is the hinge. Nothing pushes the king, his lap or the throne along a world axis.
                switch (bone) {
                    case "spine" -> pitch = 4 * drive + 2 * hurt + 8 * fall;
                    case "head" -> pitch = -6 * recoil + 8 * hurt - 14 * fall;
                    case "sleeve_-1", "sleeve_1" -> {
                        pitch = 5 * drive + 6 * fall;
                        roll = (bone.equals("sleeve_1") ? 1 : -1) * (4 * drive + 6 * fall);
                    }
                    case "palm_-1", "palm_1" -> pitch = -9 * recoil;
                    default -> {
                        return;
                    }
                }
            }
        }
        if (pitch != 0) out.rotateX(Math.toRadians(pitch));
        if (roll != 0) out.rotateZ(Math.toRadians(roll));
    }

    void sampleCrush(double tick, int phase) {
        if (crush == null) crush = new BossRigMotion.Crush();
        crush.sample(tick, phase);
    }

    /** Only the active arm and the king's gaze respond. The fingers are rigidly part of the palm. */
    private void crushPose(RigAsset rig, String name, Matrix4d parentPivot, double form) {
        double reach = crush.reach, load = crush.pressure, snap = crush.snap, settle = crush.settle;
        double turn = crush.turn, sweep = crush.sweep;
        switch (name) {
            case "head" -> local.rotateX(Math.toRadians(-1.5 * reach - 3 * load - 1.25 * settle));
            case "shoulder_-1_0", "shoulder_-1_1", "shoulder_-1_2" -> {
                double raise = .19 * reach - .25 * load - .17 * settle;
                local.translate(-.08 * sweep, raise, -.1 * reach)
                    .rotateZ(Math.toRadians(-8 * reach + 5 * load + 6 * settle - 4 * sweep));
            }
            case "sleeve_-1" -> local.translate(0, .17 * reach - .37 * load - .1 * settle, -.16 * reach - .17 * sweep)
                .rotateY(Math.toRadians(10 * reach - 8 * load - 6 * turn + 20 * sweep))
                .rotateX(Math.toRadians(51 * reach - 17 * load - 7 * snap - 2 * settle))
                .rotateZ(Math.toRadians(-4 * reach));
            case "palm_-1" -> {
                // The forms fan the floating gauntlets apart. Bring this cuff to its socket inside the blend.
                if (form >= 0 && form != BossVitality.SHIFT_TICKS) {
                    rig.transform(local, name, "combat_forms", form);
                    local.invertAffine();
                    rig.transform(local, name, "combat_forms", BossVitality.SHIFT_TICKS);
                }
                // Aim in the seated frame so the final knuckle curl is independent of the falling elbow.
                parentPivot.getNormalizedRotation(rotation)
                    .conjugate()
                    .rotateY(Math.toRadians(-9 * reach + 31 * sweep))
                    .rotateZ(
                        Math.toRadians(75 * crush.edge + 6 * reach - 6 * load + 22 * turn - 31 * sweep - 4 * settle))
                    .rotateX(Math.toRadians(40 * reach - 23 * load - 19 * snap - 8 * settle));
                local.rotate(rotation.normalize());
            }
            case "judgement_-1" -> {
                // Let the pendant clear the armrest before dropping beneath the wrist.
                parentPivot.getNormalizedRotation(rotation)
                    .conjugate()
                    .rotateZ(
                        Math.toRadians(
                            -28 + 12 * reach - 8 * crush.edge - 7 * turn + 11 * sweep + 5 * (snap - settle)));
                local.rotate(rotation.normalize());
            }
        }
    }

    void sampleSilence(double tick, int phase) {
        if (silence == null) silence = new BossRigMotion.Silence();
        silence.sample(tick, phase);
    }

    /** The wrists are seated in throne coordinates, independent of the four floating armor forms. */
    private void cuff(RigAsset rig, String name, double form) {
        if (form < 0 || form == BossVitality.SHIFT_TICKS) return;
        rig.transform(local, name, "combat_forms", form);
        local.invertAffine();
        rig.transform(local, name, "combat_forms", BossVitality.SHIFT_TICKS);
    }

    private void seatedArm(Matrix4d parentPivot, int side, double lift, double forward) {
        parentPivot.getNormalizedRotation(rotation)
            .conjugate();
        anchor.set(side * 2.1, 7.23162741 + lift, -.81448698 - forward)
            .sub(parentPivot.m30(), parentPivot.m31(), parentPivot.m32());
        local.translation(rotation.transform(anchor))
            .rotate(rotation);
    }

    private void silencePose(RigAsset rig, String name, Matrix4d parentPivot, double form, double time) {
        double lift = silence.lift, wrist = silence.wrist, listen = silence.listen;
        double cut = silence.cut, reverse = silence.reverse, close = silence.close;
        switch (name) {
            case "head" -> local.rotateZYX(
                Math.toRadians(16 * listen - 3 * close),
                Math.toRadians(10 * listen - 4 * lift + 6 * cut),
                Math.toRadians(2 * listen - 4 * cut - 3 * close));
            case "spine" -> local.rotateZYX(
                Math.toRadians(1.5 * listen),
                Math.toRadians(-3 * lift + 5 * cut - 4 * reverse),
                Math.toRadians(-2 * cut - 1.5 * close));
            case "shoulder_1_0", "shoulder_1_1", "shoulder_1_2" -> local
                .translate(0, .29 * lift - .34 * cut + .19 * reverse - .22 * close, -.26 * lift)
                .rotateZ(Math.toRadians(12 * lift - 11 * cut + 6 * reverse));
            case "sleeve_-1" -> {
                seatedArm(parentPivot, -1, 0, 0);
                local.rotateX(Math.toRadians(1))
                    .rotateZ(Math.toRadians(-6));
            }
            case "sleeve_1" -> {
                seatedArm(parentPivot, 1, .12 * lift - .21 * cut + .16 * reverse, -.2 * lift);
                local.rotateY(Math.toRadians(4 * lift + 7 * cut - 13 * reverse + 21 * close))
                    .rotateX(Math.toRadians(1 + 64 * lift - 15 * cut + 11 * reverse - 20 * close))
                    .rotateZ(Math.toRadians(6 * (1 - lift)));
            }
            case "palm_-1", "palm_1" -> {
                cuff(rig, name, form);
                if (name.equals("palm_-1")) local.rotateX(Math.toRadians(-10));
                else {
                    // Turn the whole glove edge-on, leaving a strip of air between fingertip and eye.
                    parentPivot.getNormalizedRotation(rotation)
                        .conjugate()
                        .rotateZ(Math.toRadians(6 + 6 * wrist + 62 * cut - 80 * reverse + 86 * close))
                        .rotateY(Math.toRadians(-36 * wrist + 30 * cut + 65 * reverse - 23 * close))
                        .rotateX(Math.toRadians(-9 + 161 * wrist - 25 * cut + 17 * reverse - 14 * close));
                    local.rotate(rotation.normalize());
                }
            }
            case "judgement_1", "judgement_-1" -> {
                double angle = name.equals("judgement_1") ? 16 + 15 * lift - 21 * cut + 14 * reverse : -16;
                local.rotate(
                    parentPivot.getNormalizedRotation(rotation)
                        .conjugate()
                        .rotateZ(Math.toRadians(angle)));
            }
            case "vacuum_ring_0", "vacuum_ring_1" -> rig.transform(local, name, clip, time);
        }
    }

    void sampleMeteor(double tick) {
        if (meteor == null) meteor = new BossRigMotion.Meteor();
        meteor.sample(tick);
    }

    private void meteorPose(RigAsset rig, String name, Matrix4d parentPivot, double form) {
        double reach = meteor.reach, draw = meteor.draw, cast = meteor.cast;
        double gaze = meteor.gaze, fall = meteor.fall, landing = meteor.landing;
        switch (name) {
            case "spine" -> local.rotateZYX(
                Math.toRadians(-2 * reach + 3 * fall),
                Math.toRadians(5 * reach - 6 * gaze),
                Math.toRadians(4 * reach - 5 * gaze - 3 * landing));
            case "head" -> local.rotateZYX(
                Math.toRadians(-3 * reach + 3 * gaze),
                Math.toRadians(7 * reach - 10 * gaze),
                Math.toRadians(18 * reach - 26 * gaze - 3 * landing));
            case "shoulder_-1_0", "shoulder_-1_1", "shoulder_-1_2" -> local
                .translate(0, .39 * reach - .22 * cast - .17 * fall - .21 * landing, -.17 * reach)
                .rotateZ(Math.toRadians(-16 * reach + 9 * cast + 8 * fall));
            case "sleeve_1" -> {
                seatedArm(parentPivot, 1, 0, 0);
                local.rotateX(Math.toRadians(1))
                    .rotateZ(Math.toRadians(6));
            }
            case "sleeve_-1" -> {
                seatedArm(parentPivot, -1, .27 * reach - .13 * cast - .14 * fall, .07 * draw);
                local.rotateY(Math.toRadians(15 * reach - 10 * gaze - 5 * fall))
                    .rotateX(Math.toRadians(1 + 87 * reach + 15 * draw - 20 * cast - 20 * gaze - 62 * fall))
                    .rotateZ(Math.toRadians(-6 * (1 - reach)));
            }
            case "palm_1", "palm_-1" -> {
                cuff(rig, name, form);
                if (name.equals("palm_1")) local.rotateX(Math.toRadians(-10));
                else {
                    parentPivot.getNormalizedRotation(rotation)
                        .conjugate()
                        .rotateZ(Math.toRadians(-6 - 22 * draw + 31 * cast - 9 * fall))
                        .rotateY(Math.toRadians(32 * draw - 28 * cast - 4 * fall))
                        .rotateX(Math.toRadians(-9 + 96 * reach + 81 * draw - 74 * cast - 31 * gaze - 72 * fall));
                    local.rotate(rotation.normalize());
                }
            }
            case "judgement_1", "judgement_-1" -> {
                double angle = name.equals("judgement_1") ? 16 : -16 - 14 * reach + 19 * cast - 5 * fall;
                local.rotate(
                    parentPivot.getNormalizedRotation(rotation)
                        .conjugate()
                        .rotateZ(Math.toRadians(angle)));
            }
        }
    }

    void sampleDomain(double tick, int phase) {
        if (domain == null) domain = new BossRigMotion.Domain();
        domain.sample(tick, phase);
    }

    private void domainPose(RigAsset rig, String name, Matrix4d parentPivot, double form) {
        int side = name.indexOf('-') < 0 ? 1 : -1;
        double rise = domain.rise, sweep = domain.stroke - domain.returnStroke;
        double strike = domain.stroke + domain.returnStroke;
        if (name.equals("spine")) {
            local.rotateZYX(
                Math.toRadians(2.3 * sweep),
                Math.toRadians(-3 * rise + 12 * sweep + 6 * domain.prepare),
                Math.toRadians(5 * rise - 8 * strike));
        } else if (name.equals("head")) {
            local.rotateY(Math.toRadians(-7 * sweep))
                .rotateX(Math.toRadians(3 * rise - 7 * strike));
        } else if (name.startsWith("shoulder_") || name.startsWith("pinion_")) {
            int rank = name.charAt(name.length() - 1) - '0';
            double open = domain.open(rank);
            double flare = name.startsWith("pinion_") ? 13 : 7;
            local.translate(side * .13 * open, .16 * rise - .25 * strike, -.22 * side * sweep)
                .rotateZ(Math.toRadians(side * (flare + 2 * rank) * open));
        } else if (name.startsWith("sleeve_")) {
            seatedArm(parentPivot, side, 0, 0);
            local.rotateX(Math.toRadians(1))
                .rotateZ(Math.toRadians(6 * side));
        } else if (name.startsWith("palm_")) {
            cuff(rig, name, form);
            local.rotateX(Math.toRadians(-10));
        } else if (name.equals("judgement_1") || name.equals("judgement_-1")) {
            local.rotate(
                parentPivot.getNormalizedRotation(rotation)
                    .conjugate()
                    .rotateZ(Math.toRadians(side * 16)));
        }
    }

    void sampleCommand(int skill, double tick, int phase, int direction, double heading, int gap) {
        if (command == null) command = new BossRigMotion.Command();
        command.sample(skill, tick, phase, direction, heading, gap);
    }

    private void commandPose(RigAsset rig, String name, Matrix4d parentPivot, double form) {
        int side = name.indexOf('-') < 0 ? 1 : -1;
        BossRigMotion.Arm arm = side < 0 ? command.left : command.right;
        if (name.equals("spine")) {
            local.rotateZYX(Math.toRadians(command.lean), Math.toRadians(command.twist), Math.toRadians(command.bend));
        } else if (name.equals("head")) {
            local.rotateZYX(Math.toRadians(command.tilt), Math.toRadians(command.gaze), Math.toRadians(command.nod));
        } else if (name.startsWith("shoulder_")) {
            local.translate(0, arm.lift, -.003 * arm.pitch)
                .rotateZ(Math.toRadians(side * (.16 * arm.pitch + 6 * command.mantle)));
        } else if (name.startsWith("sleeve_")) {
            seatedArm(parentPivot, side, arm.lift, 0);
            local.rotateY(Math.toRadians(arm.yaw))
                .rotateX(Math.toRadians(1 + arm.pitch))
                .rotateZ(Math.toRadians(6 * side + arm.roll));
        } else if (name.startsWith("palm_")) {
            cuff(rig, name, form);
            parentPivot.getNormalizedRotation(rotation)
                .conjugate()
                .rotateX(Math.toRadians(1))
                .rotateZ(Math.toRadians(6 * side + arm.palmRoll))
                .rotateY(Math.toRadians(arm.palmYaw))
                .rotateX(Math.toRadians(arm.palmPitch - 10));
            local.rotate(rotation.normalize());
        } else if (name.equals("judgement_1") || name.equals("judgement_-1")) {
            local.rotate(
                parentPivot.getNormalizedRotation(rotation)
                    .conjugate()
                    .rotateZ(Math.toRadians(side * 16)));
        } else if (name.equals("astrolabe_0") || name.equals("astrolabe_1")) {
            local.rotateZ(Math.toRadians(name.endsWith("0") ? command.seal : -command.seal));
        }
    }

    void sampleThrone(double tick) {
        if (throne == null) throne = new BossRigMotion.Throne();
        throne.sample(tick);
    }

    /** The sleeve includes the elbow. Its shoulder stays attached as the palm turns at the child wrist. */
    private void thronePose(RigAsset rig, String name, Matrix4d parentPivot, double form) {
        int side = name.indexOf('-') < 0 ? 1 : -1;
        double arm = throne.arm(side);
        if (name.equals("spine")) {
            local.rotateZYX(
                Math.toRadians(.8 * throne.focus),
                Math.toRadians(-2.1 * throne.focus),
                Math.toRadians(.8 * throne.breath + 1.8 * throne.high - 3.7 * throne.strike));
        } else if (name.equals("head")) {
            local.rotateZYX(
                Math.toRadians(throne.focus),
                Math.toRadians(-4.2 * throne.focus),
                Math.toRadians(-1.1 * throne.breath + 2.2 * throne.high - 4.5 * throne.strike + 3 * hurt));
        } else if (name.startsWith("shoulder_")) {
            double raise = .76 * Math.pow(arm, .8);
            local.translate(0, .29709 * raise, -.0699 * raise)
                .rotateX(Math.toRadians(-1.0155 * raise))
                .rotateZ(Math.toRadians(side * 14.8546 * raise));
        } else if (name.startsWith("sleeve_")) {
            sleeve(parentPivot, side, arm);
        } else if (name.startsWith("palm_")) {
            // Later forms spread the hands apart. Blend this offset inside the action so an interruption
            // returns to the current form without teleporting the wrist away from the elbow.
            if (form > BossVitality.SHIFT_TICKS) {
                rig.transform(local, name, "combat_forms", form);
                local.invertAffine();
                rig.transform(local, name, "combat_forms", BossVitality.SHIFT_TICKS);
            }
            double flip = throne.flip(side);
            double pitch = -58 * arm - 19 * flip - 6 * throne.strike * throne.follow(side);
            rotation.identity()
                .rotateY(Math.toRadians(9 * side * flip))
                .rotateX(Math.toRadians(pitch))
                .rotateZ(Math.toRadians(side * (158 * flip - 4 * arm)));
            // JOML 1.10.8 rotationX writes the cosine to Z. Compose from identity for both the wrist and arm.
            rotation.slerp(
                target.identity()
                    .rotateX(Math.toRadians(-10)),
                throne.planted(side));
            local.rotate(rotation.normalize());
        } else if (name.startsWith("judgement_") && !name.endsWith("__glow")) {
            // The pendant hangs from the moving palm, counter-rotating rather than flipping through the hand.
            double swing = 16 + (11 + 4 * throne.swing) * arm;
            parentPivot.getNormalizedRotation(rotation)
                .conjugate()
                .rotateZ(Math.toRadians(side * swing))
                .rotateX(Math.toRadians(9 * arm));
            local.rotate(rotation.normalize());
        }
    }

    private void sleeve(Matrix4d parentPivot, int side, double arm) {
        rotation.identity()
            .slerp(
                target.identity()
                    .rotateX(Math.toRadians(61.4225))
                    .rotateZ(Math.toRadians(side * 20.808)),
                arm);
        position.set(0, .22719 * arm, 0);
        double planted = throne.planted(side);
        double pin = planted > 0 ? planted : 1 - throne.follow(side);
        if (pin > 0) {
            // Solve the planted arm in the moving chest frame. The same shoulder position and one-degree
            // pitch put either fingertip at Y=3.50, regardless of torso recovery or the current combat form.
            parentPivot.getNormalizedRotation(target)
                .conjugate();
            if (planted > 0) anchor.set(side * 2.1, 7.23162741, -.81448698);
            else anchor.set(side * 2.1, 7.35 + position.y, -.15);
            anchor.sub(parentPivot.m30(), parentPivot.m31(), parentPivot.m32());
            position.lerp(target.transform(anchor), pin);
            if (planted > 0) target.rotateX(Math.toRadians(1))
                .rotateZ(Math.toRadians(6 * side));
            else target.mul(rotation);
            rotation.slerp(target, pin);
        }
        local.translation(position)
            .rotate(rotation.normalize());
    }

    static final class Joint {

        final Matrix4d world = new Matrix4d(), action = new Matrix4d();
        final Quaterniond from = new Quaterniond();
        final Vector3d offset = new Vector3d();
        int sampled = -1;
        boolean mixing;
    }

    void transition(Joint joint, Matrix4d next) {
        if (changed) {
            joint.mixing = joint.sampled == frame - 1;
            joint.action.getNormalizedRotation(joint.from);
            joint.action.getTranslation(joint.offset);
        }
        if (blend >= 1) joint.mixing = false;
        if (joint.mixing) {
            next.getNormalizedRotation(rotation);
            joint.from.slerp(rotation, blend, rotation)
                .normalize();
            next.getTranslation(position);
            joint.offset.lerp(position, blend, position);
            joint.action.translation(position)
                .rotate(rotation);
        } else joint.action.set(next);
        joint.sampled = frame;
    }

    /** Sample a parent only once, even for the hive's many chamber panels and emissive children. */
    private Matrix4d bone(RigAsset rig, String name, double time, double form) {
        Joint joint = joints.computeIfAbsent(name, ignored -> new Joint());
        if (joint.sampled == frame) return joint.world;
        JsonObject group = rig.groups.get(name);
        String parent = RigAsset.text(group, "parent", "");
        if (parent.isEmpty()) joint.world.identity();
        else joint.world.set(bone(rig, parent, time, form));
        JsonArray pivot = group.getAsJsonArray("pivot");
        double x = pivot.get(0)
            .getAsDouble(),
            y = pivot.get(1)
                .getAsDouble(),
            z = pivot.get(2)
                .getAsDouble();
        joint.world.translate(x, y, z);
        local.identity();
        // Retarget the authored wing spread to the long membranes before blending the hinge rotations.
        boolean wing = hive != null && name.startsWith("elytron_") && !name.endsWith("__glow");
        boolean shutter = eye != null && name.startsWith("shutter_");
        if (form >= 0 && !shutter && court == null)
            rig.transform(wing ? local : joint.world, name, "combat_forms", form);
        if (court != null) court.apply(rig, name, clip, time, local, hurt);
        else if (eye != null) eye.apply(rig, name, clip, time, joint.world, local, hurt);
        else if (wing) hive.wing(name, local, hurt);
        else if (hive != null) hive.apply(rig, name, clip, time, local, hurt, turn);
        else if (foundry != null) foundry.apply(rig, name, joint.world, form, local, hurt);
        else if (crush != null) crushPose(rig, name, joint.world, form);
        else if (throne != null || silence != null || meteor != null || domain != null || command != null) {
            if (name.startsWith("crown_") && parent.equals("spine") || name.startsWith("ash_peel_")) {
                // These groups are authored beside the head. Follow its pivot during this gesture only.
                Matrix4d head = bone(rig, "head", time, form);
                joint.world.invertAffine(local)
                    .mul(head)
                    .translate(x, y, z);
                if (form >= 0) rig.transform(local, name, "combat_forms", form);
                if (domain != null && name.startsWith("crown_")) {
                    int tooth = name.charAt(6) - '3';
                    local.rotateZ(Math.toRadians(-3.5 * tooth * domain.open(Math.abs(tooth))));
                }
                if (command != null && name.startsWith("crown_")) local.rotateZ(Math.toRadians(command.crest));
            } else if (command != null) commandPose(rig, name, joint.world, form);
            else if (domain != null) domainPose(rig, name, joint.world, form);
            else if (silence != null) silencePose(rig, name, joint.world, form, time);
            else if (meteor != null) meteorPose(rig, name, joint.world, form);
            else thronePose(rig, name, joint.world, form);
        } else {
            rig.transform(local, name, clip, time);
            accent(rig.code, name, local);
        }
        // The iris traverses the blade plane only with all eight blades parked. Never blend these separately.
        if (shutter || eye != null && name.equals("pupil")) {
            joint.action.set(local);
            joint.sampled = frame;
        } else transition(joint, local);
        return joint.world.mul(joint.action)
            .translate(-x, -y, -z);
    }

    DoubleBuffer matrix(RigAsset rig, String group, double time, double form) {
        return bone(rig, group, time, form).get(buffer);
    }

    static BossPose recent(Entity entity, double partial) {
        BossPose pose = POSES.get(entity);
        return pose != null && Math.abs(entity.ticksExisted + partial - pose.last) < 1 ? pose : null;
    }

    float facing() {
        return facing;
    }

    /** Transform points from the eye rig to world coordinates using the frame actually drawn. */
    public static boolean optic(EntityOldEcho echo, double partial, Vector3d point) {
        BossPose pose = recent(echo, partial);
        if (pose == null) return false;
        Joint pupil = pose.joints.get("pupil");
        if (pupil == null || pupil.sampled != pose.frame) return false;
        pupil.world.transformPosition(point.set(0, 20, -17.5));
        point.mul(echo.height / 40.0)
            .rotateY(Math.toRadians(180 - pose.facing));
        point.add(
            echo.lastTickPosX + partial * (echo.posX - echo.lastTickPosX),
            echo.lastTickPosY + partial * (echo.posY - echo.lastTickPosY),
            echo.lastTickPosZ + partial * (echo.posZ - echo.lastTickPosZ));
        return true;
    }

    Matrix4d core(int kind) {
        Joint joint = joints.get(kind == 0 ? "spine" : kind == 1 ? "furnace" : "will_core");
        return joint != null && joint.sampled == frame ? joint.world : null;
    }

    void attach(int kind, double[] point) {
        Matrix4d transform = core(kind);
        if (transform == null) return;
        transform.transformPosition(position.set(point[0], point[1], point[2]));
        point[0] = position.x;
        point[1] = position.y;
        point[2] = position.z;
    }

    DoubleBuffer matrix(Matrix4d transform) {
        return transform.get(buffer);
    }
}
