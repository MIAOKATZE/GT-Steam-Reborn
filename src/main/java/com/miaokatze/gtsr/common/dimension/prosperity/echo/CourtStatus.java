// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import com.google.common.collect.MapMaker;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;

/** C5 and C13 outlive their cast, but belong to the original player object and battlefield round. */
final class CourtStatus {

    private static final Map<EntityPlayer, Subject> ACTIVE = new MapMaker().weakKeys()
        .weakValues()
        .makeMap();
    private final List<Subject> subjects = new ArrayList<>();

    private static final class Subject {

        final CourtStatus controller;
        final EntityPlayer player;
        int heat, weight, previousLeft;
        PotionEffect slowed, previous;

        Subject(CourtStatus controller, EntityPlayer player) {
            this.controller = controller;
            this.player = player;
        }

        void burden() {
            PotionEffect prior = player.getActivePotionEffect(Potion.moveSlowdown);
            if (prior != null && (prior.getAmplifier() > 1
                || prior.getAmplifier() == 1 && prior.getDuration() >= CourtClock.WEIGHT_TICKS)) return;
            if (prior != slowed || prior != null && prior.getDuration() > weight + 1) {
                previous = prior;
                previousLeft = prior == null ? 0 : prior.getDuration();
                if (prior != null) player.removePotionEffect(Potion.moveSlowdown.id);
            }
            weight = CourtClock.WEIGHT_TICKS;
            // Vanilla may tick this player later in the same world tick. Leave one tick of headroom.
            // The encounter owns expiry at +400 in either entity order, even when durations are merged.
            player.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, weight + 1, 1, true));
            // Reapplication merges into the existing vanilla object; the argument is not necessarily installed.
            slowed = player.getActivePotionEffect(Potion.moveSlowdown);
            if (slowed == null) weight = 0;
        }

        /** Never strip a replacement, a stronger effect or a refresh applied by another source. */
        void lift() {
            if (slowed == null) return;
            PotionEffect active = player.getActivePotionEffect(Potion.moveSlowdown);
            boolean mayRestore = active != null || weight == 0;
            if (active == slowed && active.getAmplifier() == 1 && active.getDuration() <= weight + 1) {
                player.removePotionEffect(Potion.moveSlowdown.id);
                active = null;
            }
            if (mayRestore && active == null && previous != null && previousLeft > 0 && player.isEntityAlive()) {
                PotionEffect restore = new PotionEffect(
                    previous.getPotionID(),
                    previousLeft,
                    previous.getAmplifier(),
                    previous.getIsAmbient());
                restore.setCurativeItems(previous.getCurativeItems());
                player.addPotionEffect(restore);
            }
            weight = 0;
            slowed = previous = null;
        }

        void end() {
            ACTIVE.remove(player, this);
            heat = 0;
            lift();
        }

        void advance(EntityOldEcho owner) {
            if (!CourtCombat.targetable(owner, player) || !CourtStasis.listed(player)) {
                end();
                return;
            }
            if (previousLeft > 0) previousLeft--;
            if (weight > 0) {
                if (--weight == 0) lift();
                else if (player.getActivePotionEffect(Potion.moveSlowdown) != slowed) {
                    // A cure or an external replacement has already ended this effect.
                    weight = 0;
                    slowed = previous = null;
                }
            }
            if (heat > 0 && --heat % CourtClock.INTERVAL == 0) {
                int pulse = CourtClock.PULSES - heat / CourtClock.INTERVAL;
                BossCombatEffects.pulse(
                    owner,
                    player,
                    BossCombatEffects.indirectMagic(owner),
                    CourtClock.TICK_DAMAGE,
                    pulse == 4 || pulse == 8 ? 2 : 0);
            }
        }
    }

    static void leave(EntityPlayer player) {
        if (ACTIVE.isEmpty()) return;
        Subject s = ACTIVE.get(player);
        if (s != null) s.end();
    }

    void start(EntityOldEcho owner, int skill) {
        for (Object object : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (!CourtCombat.targetable(owner, p)) continue;
            Subject s = ACTIVE.get(p);
            if (s == null || s.controller != this) {
                if (s != null) s.end();
                s = new Subject(this, p);
                subjects.add(s);
                ACTIVE.put(p, s);
            }
            if (skill == CourtClock.BOIL) s.heat = CourtClock.PULSES * CourtClock.INTERVAL;
            else s.burden();
        }
    }

    int remaining(EntityPlayer player, int skill) {
        Subject s = ACTIVE.get(player);
        if (s == null || s.controller != this) return 0;
        return skill == CourtClock.BOIL ? s.heat : s.weight;
    }

    void advance(EntityOldEcho owner) {
        for (int i = subjects.size() - 1; i >= 0; --i) {
            Subject s = subjects.get(i);
            s.advance(owner);
            if (subjects.isEmpty()) return; // A damage callback may have retired the whole encounter.
            if (s.heat == 0 && s.weight == 0) {
                ACTIVE.remove(s.player, s);
                subjects.remove(i);
            }
        }
    }

    void clear() {
        for (Subject s : subjects) s.end();
        subjects.clear();
    }
}
