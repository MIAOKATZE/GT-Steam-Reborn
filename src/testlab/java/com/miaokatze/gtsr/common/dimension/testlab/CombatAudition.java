// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;

/** Record two native sound windows. Only mission completion and player attack strength are assisted. */
final class CombatAudition {

    private static final int ROOM = 7;
    private final transient RaidArena site;
    private transient Entity target;
    private transient int chunks = -1;
    private transient volatile int speaker = -1;
    private final boolean foundry;
    private String mission;
    private int birth = -1, awake = -1, shift = -1, swing = -1, struck = -1;
    private float beforeHit, afterHit;

    CombatAudition(boolean foundry) {
        this.site = new RaidArena();
        this.foundry = foundry;
    }

    CombatAudition(RaidArena court) {
        site = court;
        foundry = false;
        chunks = 0;
    }

    int[] start(WorldServer world, Map<String, Object> report) {
        if (chunks < 0) {
            site.locate(world, foundry ? RaidArena.Arena.FOUNDRY : RaidArena.Arena.KING);
            chunks = 0;
        }
        if (!site.prepare(report)) return null;
        int[] a = site.anchor();
        if (foundry) return new int[] { a[0] - 2, a[1], a[2] - 9 };
        int[] dims = ForgottenLakeEncounterStructure.encounterDimensions(world, a[0], a[2]);
        int[] room = ForgottenLakeEncounterStructure.platform(a[0], a[2], dims[0], dims[1], ROOM);
        if (chunks < 16) {
            RaidServer.load(world, (room[0] >> 4) + chunks % 4 - 1, (room[2] >> 4) + chunks / 4 - 1);
            chunks++;
            return null;
        }
        // Stand inside the eighth barracks, facing the first shield. The diagonal entrance
        // looks into a standard bearer's plinth if the listener is displaced to the east.
        int[] listener = ForgottenLakeEncounterStructure.guardPosition(a[0], a[2], dims[0], dims[1], ROOM, 0);
        listener[2] += 3;
        return listener;
    }

    void sample(EntityPlayerMP actor, WorldServer world, int tick) {
        if (foundry) foundry(actor, world, tick);
        else guard(actor, world, tick);
        if (target != null) speaker = target.getEntityId();
    }

    private void foundry(EntityPlayerMP actor, WorldServer world, int tick) {
        if (target == null) {
            RemasterRuntime.BossStatus status = RemasterRuntime.bossStatus(world, site.owner());
            if (status != null && world.getEntityByID(status.entityId) instanceof EntityOldEcho body
                && "dc-02".equals(status.bossCode)
                && site.owner()
                    .equals(body.getEncounterId()))
                target = body;
        }
        if (tick == 36) {
            require(target != null && !actor.capabilities.disableDamage, "No dormant foundry or protected actor");
            mission = RemasterRuntime.completeBossMission(actor);
        }
        if (!(target instanceof EntityOldEcho body)) return;
        if (body.getRevivalTicks() == 18 && birth < 0) birth = tick;
        if (body.getIndustrialBossStage() == 2 && awake < 0) {
            awake = tick;
            require(tick - birth == 190 && body.getHealth() == body.getMaxHealth(), "Incomplete revival");
        }
        if (awake >= 0 && tick == awake + 9) {
            beforeHit = body.getHealth();
            body.attackEntityFrom(DamageSource.causePlayerDamage(actor), 100000F);
            afterHit = body.getHealth();
            require(
                afterHit == BossVitality.floor(1, body.getMaxHealth())
                    && body.getPhaseLockTicks() == BossVitality.SHIFT_TICKS,
                "Missing native phase transition");
            shift = tick;
        }
        if (tick == 319)
            require(birth >= 0 && shift > awake && body.getPhaseLockTicks() == 0, "Incomplete phase sound window");
    }

    private void guard(EntityPlayerMP actor, WorldServer world, int tick) {
        if (target == null) {
            double best = 3.15 * 3.15;
            for (Object object : world.loadedEntityList) {
                if (!(object instanceof EntityResidualOathguard guard) || !guard.isEntityAlive()
                    || !site.owner()
                        .equals(guard.getEncounterId())
                    || guard.getPlatformId() != ROOM
                    || !actor.canEntityBeSeen(guard)) continue;
                double dist = actor.getDistanceSqToEntity(guard);
                if (dist < best) {
                    target = guard;
                    best = dist;
                }
            }
        }
        if (tick == 30) {
            require(!actor.capabilities.disableDamage && !actor.capabilities.isCreativeMode, "Protected listener");
            require(target != null && target.isEntityAlive(), "No living platform guard in reach");
            require(actor.canEntityBeSeen(target), "Lost sight of the guard");
            require(actor.getDistanceSqToEntity(target) <= 3.15 * 3.15, "Guard moved out of reach");
            require(target.attackEntityFrom(DamageSource.causePlayerDamage(actor), 3F), "Could not alert the guard");
        }
        if (target instanceof EntityResidualOathguard guard && tick > 30) {
            int age = guard.getVisualPhaseTicks();
            if (age == 0 && swing < 0) swing = tick;
            if (swing >= 0 && struck < 0 && age == EntityResidualOathguard.WINDUP) struck = tick;
        }
        if (tick == 149) {
            require(swing >= 0 && struck - swing == EntityResidualOathguard.WINDUP, "No guard strike");
            System.out.println("ROYAL SENTRY " + speaker + " swing=" + swing + " struck=" + struck);
        }
    }

    int aim(EntityPlayer player) {
        Entity body = player.worldObj.getEntityByID(speaker);
        if (body == null) return 0;
        double dx = body.posX - player.posX, dz = body.posZ - player.posZ;
        double dy = body.boundingBox.minY + body.height * .55 - player.boundingBox.minY - 1.62;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        player.rotationYaw += MathHelper
            .clamp_float(MathHelper.wrapAngleTo180_float(yaw - player.rotationYaw), -14, 14);
        player.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        return 0;
    }
}
