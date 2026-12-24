// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.util.Vec3;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSpawn;

/** Server-only cast timelines. A resolved strike uses the exact area sent at windup. */
final class AuthoredEchoAbilities {

    private static final Map<String, JsonObject> PROFILES = new HashMap<>();
    private final EntityOldEcho owner;
    private final List<Step> steps = new ArrayList<>();
    private EchoKind boundKind;
    private JsonObject boundProfile;
    private double targetX, targetY, targetZ, originX, originY, originZ;
    private int serial, impact = Integer.MAX_VALUE;

    AuthoredEchoAbilities(EntityOldEcho owner) {
        this.owner = owner;
    }

    static JsonObject profile(EchoKind kind) {
        kind = kind.canonical();
        if (kind.isHeavy() || kind.isRitual()) return null;
        synchronized (PROFILES) {
            JsonObject p = PROFILES.get(kind.code);
            if (p != null) return p;
            String path = "/assets/gtsr/liminal/" + kind.code + "/code/behavior.json";
            try (InputStream stream = AuthoredEchoAbilities.class.getResourceAsStream(path)) {
                if (stream == null) throw new IllegalStateException("Missing echo profile " + path);
                p = new JsonParser().parse(new InputStreamReader(stream, "UTF-8"))
                    .getAsJsonObject();
                PROFILES.put(kind.code, p);
                return p;
            } catch (Exception failure) {
                throw new IllegalStateException(path, failure);
            }
        }
    }

    static double number(JsonObject p, String key, double fallback) {
        return p.has(key) ? p.get(key)
            .getAsDouble() : fallback;
    }

    static String text(JsonObject p, String key, String fallback) {
        return p.has(key) ? p.get(key)
            .getAsString() : fallback;
    }

    private JsonObject currentProfile() {
        EchoKind kind = owner.getKind();
        if (boundKind != kind) {
            boundProfile = profile(kind);
            boundKind = kind;
        }
        return boundProfile;
    }

    JsonObject skill(int index) {
        JsonArray skills = currentProfile().getAsJsonArray("skills");
        return skills.get(Math.max(0, Math.min(skills.size() - 1, index - 1)))
            .getAsJsonObject();
    }

    double range(int index) {
        return number(skill(index), "range", 3);
    }

    String clip(int index) {
        return text(skill(index), "clip", "attack");
    }

    int duration(int index) {
        return (int) number(skill(index), "duration", 40);
    }

    int cooldown(int index) {
        return (int) number(skill(index), "cooldown", 80);
    }

    int spawnDuration() {
        return (int) number(currentProfile().getAsJsonObject("spawn"), "duration", 40);
    }

    private static final class Step {

        final JsonObject event;
        final CombatGeometry area;
        final int id, at, warnAt;
        final String type;

        Step(JsonObject event, CombatGeometry area, int id) {
            this.event = event;
            this.area = area;
            this.id = id;
            at = (int) number(event, "at", 0);
            type = text(event, "type", "");
            warnAt = "pull".equals(type) || "summon".equals(type) ? -1 : (int) number(event, "warn_at", 0);
        }
    }

    // All stages of a cast use one serial and the same immutable ground marks, even if the caster is pushed.
    void begin(EntityPlayer target, int index, EntityOldEcho patient) {
        cancel();
        originX = owner.posX;
        originY = owner.posY;
        originZ = owner.posZ;
        targetX = target.posX;
        targetY = target.posY;
        targetZ = target.posZ;
        if (patient != null) {
            targetX = patient.posX;
            targetY = patient.posY;
            targetZ = patient.posZ;
        }
        serial = serial >= 50000000 ? 1 : serial + 1;
        owner.getNavigator()
            .clearPathEntity();
        owner.motionX = owner.motionZ = 0;
        if (owner.getKind()
            .flies()) owner.motionY = 0;
        owner.worldObj
            .playSoundEffect(originX, originY, originZ, "gtsr:entity." + owner.getKind().code + ".attack", .8F, .95F);
        for (JsonElement element : skill(index).getAsJsonArray("events")) {
            JsonObject e = element.getAsJsonObject();
            String type = text(e, "type", "");
            if ("vfx".equals(type)) continue;
            CombatGeometry g = patient == null ? geometry(e, originX, originZ, targetX, targetY, targetZ)
                : new CombatGeometry(CombatGeometry.CHAIN, originX, targetY, originZ, targetX, targetZ, .18, 0);
            Step step = new Step(e, g, serial * 32 + steps.size());
            steps.add(step);
            if (step.warnAt >= 0) impact = Math.min(impact, step.at);
            if (step.warnAt == 0) warn(step);
        }
    }

    private void warn(Step step) {
        CombatEffects.send(owner, step.id, 0, step.at - step.warnAt, palette(), step.area);
    }

    private int palette() {
        return owner.getKind() == EchoKind.DR12 ? 2 : owner.getKind() == EchoKind.DR11 ? 3 : 1;
    }

    static CombatGeometry geometry(JsonObject e, double x, double z, double tx, double y, double tz) {
        double dx = tx - x, dz = tz - z, distance = Math.sqrt(dx * dx + dz * dz);
        double ux = distance < .001 ? 0 : dx / distance, uz = distance < .001 ? 1 : dz / distance;
        double r = number(e, "radius", 1);
        String shape = text(e, "shape", "circle");
        boolean target = "target".equals(text(e, "anchor", "self"));
        if ("cross".equals(shape)) {
            double half = number(e, "length", 10) / 2;
            return new CombatGeometry(
                CombatGeometry.LINE,
                tx - uz * half,
                y,
                tz + ux * half,
                tx + uz * half,
                tz - ux * half,
                r,
                0);
        }
        if ("cone".equals(shape)) {
            double angle = Math.toRadians(number(e, "turn", 0));
            double ax = ux * Math.cos(angle) - uz * Math.sin(angle), az = uz * Math.cos(angle) + ux * Math.sin(angle);
            return new CombatGeometry(CombatGeometry.CONE, x, y, z, x + ax, z + az, r, 0);
        }
        if ("line".equals(shape) || (!target && "projectile".equals(text(e, "type", "")))) {
            double len = number(e, "length", Math.max(1, distance)), side = number(e, "side", 0);
            return new CombatGeometry(
                CombatGeometry.LINE,
                x,
                y,
                z,
                x + ux * len - uz * side,
                z + uz * len + ux * side,
                r,
                0);
        }
        return new CombatGeometry(
            "ring".equals(shape) ? CombatGeometry.RING : CombatGeometry.CIRCLE,
            target ? tx : x,
            y,
            target ? tz : z,
            0,
            0,
            r,
            number(e, "inner", 0));
    }

    void tickSkill(int ticks) {
        owner.getLookHelper()
            .setLookPosition(targetX, targetY + 1, targetZ, 40, 30);
        travel(ticks);
        // A reactive hit (for example Thorns) can kill this caster and cancel the remaining steps in-place.
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            if (ticks == step.warnAt) warn(step);
            if (ticks < step.at) continue;
            if ("pull".equals(step.type)) {
                if (ticks < step.at + number(step.event, "duration", 1)) affectPlayers(step, true);
            } else if (ticks == step.at) {
                if ("summon".equals(step.type)) {
                    summon(step.event);
                    continue;
                }
                if (step.area.shape == CombatGeometry.CHAIN) {
                    if (!owner.squad.finishHeal()) CombatEffects.send(owner, step.id, 2, 0, palette(), step.area);
                    else CombatEffects.send(owner, step.id, 1, 12, palette(), step.area);
                    continue;
                }
                CombatEffects.send(owner, step.id, 1, 8, palette(), step.area);
                if ("projectile".equals(step.type)) launch(step);
                else affectPlayers(step, false);
            }
        }
    }

    // Keep movement swept by native collision. Reaching a wall short of the marker forfeits the strike.
    private void travel(int ticks) {
        EchoKind kind = owner.getKind();
        boolean bee = kind == EchoKind.DR18, ray = kind == EchoKind.DI12;
        if (!bee && !ray && kind != EchoKind.DI04) return;
        int start = bee ? 10 : ray ? 9 : 12;
        if (ticks < start) return;
        boolean retreat = bee && ticks > 16 || ray && ticks > 46;
        if (!retreat && ticks > (bee ? 16 : ray ? 18 : 28)) return;
        double x = retreat ? originX : targetX, z = retreat ? originZ : targetZ;
        double dx = x - owner.posX, dz = z - owner.posZ;
        double dy = retreat ? originY - owner.posY : targetY + .55 - owner.posY;
        if (!kind.flies()) {
            if (ticks == start && owner.onGround) owner.motionY = .39;
            dy = 0;
        }
        double speed = retreat ? .45 : bee || ray ? .9 : .52;
        double factor = speed / Math.max(speed, Math.sqrt(dx * dx + dy * dy + dz * dz));
        double mx = dx * factor, my = dy * factor, mz = dz * factor;
        if (!owner.loadedDroneStep(mx, mz)) return;
        // A block placed during the warning can already overlap a wide body's edge. Vanilla then allows
        // motion out of the overlap in either direction. The center must still stay on this side of the wall.
        double y = owner.posY + owner.height * .5;
        Vec3 from = Vec3.createVectorHelper(owner.posX, y, owner.posZ);
        Vec3 to = Vec3.createVectorHelper(owner.posX + mx, y + my, owner.posZ + mz);
        if (owner.worldObj.rayTraceBlocks(from, to) == null) owner.moveEntity(mx, my, mz);
    }

    boolean blocks(net.minecraft.entity.Entity attacker) {
        if (attacker == null || steps.isEmpty() || owner.getSkillTicks() >= impact) return false;
        CombatGeometry g = steps.get(0).area;
        return (attacker.posX - owner.posX) * (g.tx - g.x) + (attacker.posZ - owner.posZ) * (g.tz - g.z) > 0;
    }

    boolean conflicts(int index, AuthoredEchoAbilities other) {
        int elapsed = other.owner.getSkillTicks();
        for (JsonElement element : skill(index).getAsJsonArray("events")) {
            JsonObject event = element.getAsJsonObject();
            if ("vfx".equals(text(event, "type", ""))) continue;
            int at = elapsed + (int) number(event, "at", 0);
            for (Step step : other.steps) if (Math.abs(step.at - at) < 9) return true;
        }
        return false;
    }

    void cancel() {
        if (!steps.isEmpty() && owner.worldObj != null && !owner.worldObj.isRemote) {
            for (Step step : steps) {
                if (step.warnAt < 0 || owner.getSkillTicks() < step.warnAt || owner.getSkillTicks() >= step.at)
                    continue;
                CombatEffects.send(owner, step.id, 2, 0, palette(), step.area);
            }
        }
        steps.clear();
        impact = Integer.MAX_VALUE;
    }

    private void affectPlayers(Step step, boolean pull) {
        CombatGeometry g = step.area;
        EchoKind kind = owner.getKind();
        if ((kind == EchoKind.DR18 || kind == EchoKind.DI04 || kind == EchoKind.DI12)
            && owner.getDistanceSq(targetX, targetY, targetZ) > (kind == EchoKind.DR18 ? 2.25 : 6.25)) return;
        for (Object object : owner.worldObj.playerEntities) {
            if (!owner.isEntityAlive()) return;
            EntityPlayer p = (EntityPlayer) object;
            if (!p.isEntityAlive() || p.capabilities.disableDamage
                || p.capabilities.isCreativeMode
                || Math.abs(p.posY - g.y) > 2
                || !g.contains(p.posX, p.posY, p.posZ)
                || !owner.canEntityBeSeen(p)) continue;
            JsonObject event = step.event;
            if (pull) {
                double dx = g.x - p.posX, dz = g.z - p.posZ;
                double force = number(event, "strength", .08) / Math.max(1, Math.sqrt(dx * dx + dz * dz));
                if (p.motionX * p.motionX + p.motionZ * p.motionZ < .16) {
                    p.addVelocity(dx * force, 0, dz * force);
                    p.velocityChanged = true;
                }
                continue;
            }
            if (!p.attackEntityFrom(DamageSource.causeMobDamage(owner), (float) number(event, "amount", 0))) continue;
            String effect = text(event, "effect", "");
            if ("ignite".equals(effect)) p.setFire(2);
            if ("slowness".equals(effect) || "weakness".equals(effect)) {
                Potion potion = "weakness".equals(effect) ? Potion.weakness : Potion.moveSlowdown;
                p.addPotionEffect(new PotionEffect(potion.id, (int) number(event, "duration", 20), 0));
            }
            boolean spin = "spin".equals(effect);
            double force = number(event, "knockback", spin ? .42 : 0);
            if (force > 0) {
                double dx = p.posX - owner.posX, dz = p.posZ - owner.posZ;
                force /= Math.max(.1, Math.sqrt(dx * dx + dz * dz));
                p.addVelocity((spin ? -dz : dx) * force, .12, (spin ? dx : dz) * force);
                p.velocityChanged = true;
            }
            if (kind == EchoKind.DR15) owner.squad.rally(p);
        }
    }

    private void summon(JsonObject e) {
        if (owner.isSummonedEcho() || owner.summonsRemaining() <= 0) return;
        int count = Math.min(4, (int) number(e, "count", 1));
        for (int i = 0; i < count && owner.summonsRemaining() > 0; i++) {
            double angle = i * Math.PI * 2 / count + Math.atan2(targetZ - originZ, targetX - originX);
            double radius = number(e, "radius", 3);
            double x = originX + Math.cos(angle) * radius, z = originZ + Math.sin(angle) * radius;
            double y = CombatGeometry.groundY(owner.worldObj, x, originY + 2, z);
            EntityOldEcho child = new EntityOldEcho(owner.worldObj);
            child.initializeEcho(EchoKind.byCode(text(e, "entity", "dr-04")), "", x, y, z, false);
            child.markSummoned(owner, Math.min(400, (int) number(e, "lifetime", 400)));
            if (!RemasterSpawn.safe(owner.worldObj, child, true) || !owner.canEntityBeSeen(child)) continue;
            if (owner.worldObj.spawnEntityInWorld(child)) owner.consumeSummon();
        }
    }

    private void launch(Step step) {
        CombatGeometry g = step.area;
        double y = originY + Math.min(owner.height * .65, 2);
        double x = g.shape == CombatGeometry.LINE ? g.tx : targetX;
        double z = g.shape == CombatGeometry.LINE ? g.tz : targetZ;
        double speed = number(step.event, "speed", .65), gravity = number(step.event, "gravity", 0);
        double aimY = targetY + (gravity > 0 ? -.04 : .5);
        double dx = x - originX, dz = z - originZ, dy = aimY - y;
        // Native bolts apply gravity after each full flight step.
        double flight = Math.sqrt(dx * dx + dz * dz + dy * dy) / speed;
        EchoCombatProjectile.fire(
            owner,
            originX,
            y,
            originZ,
            x,
            aimY + gravity * flight * (flight - 1) / 2,
            z,
            speed,
            (float) number(step.event, "amount", 3),
            g.radius,
            gravity,
            palette());
    }

    void write(net.minecraft.nbt.NBTTagCompound n) {
        n.setInteger("authoredCastSerial", serial);
    }

    void read(net.minecraft.nbt.NBTTagCompound n) {
        serial = Math.max(0, Math.min(50000000, n.getInteger("authoredCastSerial")));
    }
}
