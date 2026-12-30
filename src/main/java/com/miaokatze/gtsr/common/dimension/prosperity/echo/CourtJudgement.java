// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionNetwork;

/** Marks belong to one battle, one account and one life. A disconnect is not a respawn. */
final class CourtJudgement {

    // ForgeData survives save/load. Deliberately outside PlayerPersisted so a fresh life gets a fresh key.
    private static final String LIFE = "gtsr.courtLife";
    private final Map<UUID, Mark> marks = new HashMap<>();

    @Desugar
    private record Mark(long life, int hits) {}

    static long life(EntityPlayer player) {
        NBTTagCompound tag = player.getEntityData();
        long value = tag.getLong(LIFE);
        if (value == 0) {
            value = UUID.randomUUID()
                .getMostSignificantBits() | 1;
            tag.setLong(LIFE, value);
        }
        return value;
    }

    static boolean sameLife(EntityPlayer player, long life) {
        return life != 0 && player.getEntityData()
            .getLong(LIFE) == life;
    }

    static void cloneLife(EntityPlayer old, EntityPlayer fresh, boolean died) {
        NBTTagCompound previous = old.getEntityData();
        if (died) fresh.getEntityData()
            .removeTag(LIFE);
        else if (previous.hasKey(LIFE)) fresh.getEntityData()
            .setLong(LIFE, previous.getLong(LIFE));
    }

    int count(EntityPlayer player) {
        // An old player object can still be queried after a respawn. Reading it must not erase the new life.
        Mark mark = marks.get(player.getUniqueID());
        return mark != null && player.isEntityAlive() && sameLife(player, mark.life) ? mark.hits : 0;
    }

    /** Use the native accepted-hit result: zero actual loss to absorption can still be an accepted strike. */
    void strike(EntityOldEcho owner, EntityPlayer player) {
        final int next = count(player) + 1;
        final long life = life(player);
        final int round = owner.battleRound();
        final UUID id = player.getUniqueID();
        DamageSource magic = BossCombatEffects.indirectMagic(owner);
        if (!BossCombatEffects.hitFinal(owner, player, magic, CourtClock.STASIS_DAMAGE)) return;
        if (round != owner.battleRound() || !owner.isEntityAlive()) return;
        if (next == CourtClock.LIMIT) {
            marks.remove(id);
            FictionNetwork.marks(player, CourtClock.LIMIT);
            if (player.isEntityAlive()) {
                DamageSource verdict = new EntityDamageSource("gtsr.verdict", owner).setDamageBypassesArmor()
                    .setDamageIsAbsolute();
                player.setHealth(0);
                player.onDeath(verdict);
            }
        } else {
            if (player.isEntityAlive()) marks.put(id, new Mark(life, next));
            else marks.remove(id);
            FictionNetwork.marks(player, player.isEntityAlive() ? next : 0);
        }
    }

    void clear(EntityOldEcho owner) {
        if (marks.isEmpty()) return;
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (marks.containsKey(player.getUniqueID())) FictionNetwork.marks(player, 0);
        }
        marks.clear();
    }

    void write(NBTTagCompound tag) {
        NBTTagList rows = new NBTTagList();
        marks.forEach((id, mark) -> {
            NBTTagCompound row = new NBTTagCompound();
            row.setLong("most", id.getMostSignificantBits());
            row.setLong("least", id.getLeastSignificantBits());
            row.setLong("life", mark.life);
            row.setInteger("hits", mark.hits);
            rows.appendTag(row);
        });
        tag.setTag("courtSentences", rows);
    }

    void read(NBTTagCompound tag) {
        marks.clear();
        NBTTagList rows = tag.getTagList("courtSentences", 10);
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            int hits = row.getInteger("hits");
            long life = row.getLong("life");
            // Old ordinary damage counters have no life token and are not stasis marks.
            if (life != 0 && hits > 0 && hits < CourtClock.LIMIT)
                marks.put(new UUID(row.getLong("most"), row.getLong("least")), new Mark(life, hits));
        }
    }
}
