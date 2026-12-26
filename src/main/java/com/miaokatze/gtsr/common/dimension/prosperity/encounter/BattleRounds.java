// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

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

        Round(Battlefield area, int serial) {
            this.area = area;
            this.serial = serial;
        }
    }

    public BattleRounds(String key) {
        super(key);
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
            owner.abandonRound();
            return false;
        }
        Round round = data.rounds.get(id);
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
                data.pending.put(entry.getKey(), round);
                it.remove();
            } else {
                it.remove();
                boss.abandonRound();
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
            (item.getBoolean("pending") ? pending : rounds).put(id, round);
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
            list.appendTag(item);
        }
    }
}
