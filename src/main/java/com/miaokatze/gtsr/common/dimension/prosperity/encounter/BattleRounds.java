// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

/** Keep just the active footprints and deferred resets. Chunk unloading alone never ends an encounter. */
public final class BattleRounds extends WorldSavedData {

    private static final String KEY = "gtsr.battleRounds";
    private final Map<UUID, Round> rounds = new LinkedHashMap<>();
    // Pending owners can stay unloaded indefinitely. Look them up only when an entity returns.
    private final Map<UUID, Round> pending = new HashMap<>();

    private static final class Round {

        final Battlefield area;
        final int serial;
        int entity = -1;
        Map<UUID, String> losses;

        Round(Battlefield area, int serial) {
            this.area = area;
            this.serial = serial;
        }
    }

    /** The UUID index already belongs to the attached battle. A missing body never forces a chunk load. */
    public static EntityOldEcho queen(World world, UUID id) {
        if (world.perWorldStorage == null || id == null) return null;
        Round round = get(world).rounds.get(id);
        if (round == null || round.entity < 0) return null;
        Entity actor = world.getEntityByID(round.entity);
        return actor instanceof EntityOldEcho echo && id.equals(echo.getUniqueID()) ? echo : null;
    }

    /** Persist only confirmed deaths while the owning chunk sleeps. An abandoned round discards its whole ledger. */
    public static void lost(World world, UUID id, int serial, EntityOldEcho child) {
        if (world.perWorldStorage == null || id == null || world.isRemote) return;
        BattleRounds data = get(world);
        Round round = data.rounds.get(id);
        if (round == null || round.serial != serial || queen(world, id) != null) return;
        if (round.losses == null) round.losses = new HashMap<>();
        if (round.losses.size() < 256 && round.losses.putIfAbsent(child.getUniqueID(), child.getKind().code) == null)
            data.markDirty();
    }

    public BattleRounds(String key) {
        super(key);
    }

    /** Vanilla target AI tests life, not collision. Forge notifies after either target field has changed. */
    public static void rejectIdleTarget(EntityLivingBase actor, EntityLivingBase target) {
        if (!BossCombatEffects.isBoss(target) || target.worldObj.isRemote
            || !target.isEntityAlive()
            || target.canBeCollidedWith()) return;
        forget(actor, target);
    }

    /** Existing targets fire no new event when the last challenger leaves. Never load a chunk to find them. */
    private static void abandon(EntityEncounterBase boss) {
        boss.abandonRound();
        if (!boss.isEntityAlive() || !BossCombatEffects.isBoss(boss)) return;
        for (Object actor : boss.worldObj.loadedEntityList.toArray()) {
            if (actor instanceof EntityLivingBase living) forget(living, boss);
        }
    }

    private static void forget(EntityLivingBase actor, EntityLivingBase target) {
        if (actor instanceof EntityLiving mob && mob.getAttackTarget() == target) mob.setAttackTarget(null);
        if (actor.getAITarget() == target) actor.setRevengeTarget(null);
        if (actor instanceof EntityCreature creature && creature.getEntityToAttack() == target)
            creature.setTarget(null);
    }

    private static BattleRounds get(World world) {
        BattleRounds data = (BattleRounds) world.perWorldStorage.loadData(BattleRounds.class, KEY);
        if (data == null) {
            data = new BattleRounds(KEY);
            world.perWorldStorage.setData(KEY, data);
        }
        return data;
    }

    static boolean attach(EntityEncounterBase owner) {
        BattleRounds data = get(owner.worldObj);
        UUID id = owner.getUniqueID();
        Round deferred = data.pending.remove(id);
        if (deferred != null && deferred.serial == owner.battleRound()) {
            data.markDirty();
            abandon(owner);
            return false;
        }
        Round round = data.rounds.get(id);
        if (round != null && round.serial == owner.battleRound()
            && round.losses != null
            && owner instanceof EntityOldEcho hive) {
            round.losses.forEach(hive::loseBroodSeat);
            round.losses = null;
            data.markDirty();
        }
        if (round == null || round.serial != owner.battleRound() || round.area != owner.battlefield) {
            round = new Round(owner.battlefield, owner.battleRound());
            data.rounds.put(id, round);
            data.markDirty();
        }
        round.entity = owner.getEntityId();
        return true;
    }

    /** Run once after all actors have moved and death/loot has resolved, including on the last player's logout. */
    public static void finish(World world) {
        BattleRounds data = get(world);
        if (data.rounds.isEmpty()) return;
        Iterator<Map.Entry<UUID, Round>> it = data.rounds.entrySet()
            .iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Round> entry = it.next();
            Round round = entry.getValue();
            Entity e = round.entity < 0 ? null : world.getEntityByID(round.entity);
            EntityEncounterBase boss = e instanceof EntityEncounterBase && entry.getKey()
                .equals(e.getUniqueID()) ? (EntityEncounterBase) e : null;
            if (boss != null && (!boss.isEntityAlive() || boss.battleRound() != round.serial)) {
                it.remove();
            } else if (round.area.occupied(world, boss)) continue;
            else if (boss == null) {
                round.losses = null;
                data.pending.put(entry.getKey(), round);
                it.remove();
            } else {
                it.remove();
                abandon(boss);
            }
            data.markDirty();
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound n) {
        rounds.clear();
        pending.clear();
        NBTTagList list = n.getTagList("rounds", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound item = list.getCompoundTagAt(i);
            Battlefield area = Battlefield.read(item);
            if (area == null) continue;
            Round round = new Round(area, Math.max(0, item.getInteger("serial")));
            UUID id = new UUID(item.getLong("most"), item.getLong("least"));
            boolean deferred = item.getBoolean("pending");
            if (!deferred && item.hasKey("losses")) {
                NBTTagList losses = item.getTagList("losses", 10);
                round.losses = new HashMap<>();
                for (int j = 0; j < Math.min(256, losses.tagCount()); j++) {
                    NBTTagCompound entry = losses.getCompoundTagAt(j);
                    round.losses.put(new UUID(entry.getLong("m"), entry.getLong("l")), entry.getString("k"));
                }
            }
            (deferred ? pending : rounds).put(id, round);
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound n) {
        NBTTagList list = new NBTTagList();
        append(list, rounds, false);
        append(list, pending, true);
        n.setTag("rounds", list);
    }

    private static void append(NBTTagList list, Map<UUID, Round> entries, boolean deferred) {
        for (Map.Entry<UUID, Round> e : entries.entrySet()) {
            Round round = e.getValue();
            NBTTagCompound item = round.area.save();
            item.setLong(
                "most",
                e.getKey()
                    .getMostSignificantBits());
            item.setLong(
                "least",
                e.getKey()
                    .getLeastSignificantBits());
            item.setInteger("serial", round.serial);
            item.setBoolean("pending", deferred);
            if (!deferred && round.losses != null) {
                NBTTagList losses = new NBTTagList();
                round.losses.forEach((id, kind) -> {
                    NBTTagCompound child = new NBTTagCompound();
                    child.setLong("m", id.getMostSignificantBits());
                    child.setLong("l", id.getLeastSignificantBits());
                    child.setString("k", kind);
                    losses.appendTag(child);
                });
                item.setTag("losses", losses);
            }
            list.appendTag(item);
        }
    }
}
