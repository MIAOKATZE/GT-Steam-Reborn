// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SummonVoices;

/** The mother's roster is authoritative. An unloaded actor still occupies its own slot and shield share. */
final class HiveChoir {

    final EntityOldEcho hive;
    final SummonVoices voices = new SummonVoices();
    private final Map<UUID, Seat> brood = new LinkedHashMap<>();
    private int workers, guards, singers, song;
    private boolean reconnect;
    long time;

    private static final class Seat {

        final EchoKind kind;
        EntityOldEcho actor;
        boolean egg, singing;
        long blessing;

        Seat(EchoKind kind, boolean egg) {
            this.kind = kind;
            this.egg = egg;
        }
    }

    HiveChoir(EntityOldEcho hive) {
        this.hive = hive;
    }

    void tick() {
        time++;
        if (brood.isEmpty()) return;
        if (reconnect) {
            reconnect = false;
            rebind();
        }
        if (time % 20 == 0) reconcile(true);
    }

    private void rebind() {
        for (EntityOldEcho actor : HiveBrood.nearby(hive)) {
            if (actor.brood == null || !actor.isEntityAlive() || !actor.isSummonedBy(hive)) continue;
            actor.rejoinHive(hive);
            Seat seat = seatFor(actor);
            if (seat != null) seat.actor = actor;
        }
    }

    /** Some transfers write isDead directly. Native chunk unloading never does. */
    private void reconcile(boolean recall) {
        boolean checked = false;
        Iterator<Seat> it = brood.values()
            .iterator();
        while (it.hasNext()) {
            Seat seat = it.next();
            if (seat.actor == null) continue;
            if (seat.actor.isDead && !checked) {
                rebind(); // A loaded successor with the same UUID wins over the old Java object.
                checked = true;
            }
            if (seat.actor.isDead) {
                it.remove();
                vacate(seat);
            } else if (recall && loaded(seat)) seat.actor.brood.recall(hive);
        }
    }

    int count() {
        return brood.size();
    }

    int count(EchoKind kind) {
        if (kind == EchoKind.DR18) return workers;
        if (kind == EchoKind.DR09) return guards;
        int n = 0;
        for (Seat seat : brood.values()) if (seat.kind == kind) n++;
        return n;
    }

    boolean protectedHive() {
        return singers != 0;
    }

    int alive() {
        int n = 0;
        for (Seat seat : brood.values()) if (!seat.egg) n++;
        return n;
    }

    boolean available(EchoKind kind) {
        if (protectedHive()) return false;
        return switch (kind) {
            case DR18 -> workers < HiveClock.BEES;
            case DR09 -> guards < 4;
            default -> true;
        };
    }

    private void change(EchoKind kind, int delta) {
        if (kind == EchoKind.DR18) workers += delta;
        if (kind == EchoKind.DR09) guards += delta;
    }

    void register(EntityOldEcho child) {
        Seat seat = new Seat(child.getKind(), HiveBrood.egg(child));
        seat.actor = child;
        brood.put(child.getUniqueID(), seat);
        change(seat.kind, 1);
    }

    /** A reloaded actor may die before its first tick. Both paths must reject a still-loaded twin. */
    private Seat seatFor(EntityOldEcho child) {
        Seat seat = brood.get(child.getUniqueID());
        if (seat == null || seat.kind != child.getKind()
            || !child.isSummonedBy(hive)
            || child.worldObj != hive.worldObj
            || child.battleOwner() != hive) return null;
        return seat.actor != child && loaded(seat) ? null : seat;
    }

    boolean attach(EntityOldEcho child) {
        Seat seat = seatFor(child);
        if (seat == null) return false;
        seat.actor = child;
        HiveBrood.bind(child, hive);
        child.brood.sync(seat.singing, (int) Math.max(0, seat.blessing - time));
        if (!seat.egg && HiveBrood.egg(child)) child.brood.hatch();
        return true;
    }

    private boolean loaded(Seat seat) {
        EntityOldEcho child = seat.actor;
        return child != null && child.isEntityAlive() && hive.worldObj.getEntityByID(child.getEntityId()) == child;
    }

    void hatch(EntityOldEcho child) {
        Seat seat = brood.get(child.getUniqueID());
        if (seat != null && seat.actor == child) seat.egg = false;
    }

    void died(EntityOldEcho child) {
        Seat seat = seatFor(child);
        if (seat != null) release(child.getUniqueID(), seat);
    }

    void lost(UUID child, String kind) {
        Seat seat = brood.get(child);
        if (seat != null && seat.kind.code.equals(kind) && !loaded(seat)) release(child, seat);
    }

    private void release(UUID id, Seat seat) {
        brood.remove(id);
        vacate(seat);
    }

    private void vacate(Seat seat) {
        change(seat.kind, -1);
        if (!seat.singing) return;
        hive.setBroodState(--singers);
        if (singers == 0) {
            CombatEffects.send(hive, song, 2, 0, 3, center(), HiveClock.CHORUS, 0);
            song = 0;
        }
    }

    CombatGeometry center() {
        return new CombatGeometry(CombatGeometry.POINT, hive.posX, hive.posY, hive.posZ, hive.posX, hive.posZ, 5, 0);
    }

    /** This snapshot excludes unhatched eggs and cannot recruit later hatchlings. */
    boolean grant(boolean chorus, int sequence) {
        int n = 0;
        for (Seat seat : brood.values()) {
            if (seat.egg) continue;
            if (chorus) seat.singing = true;
            else seat.blessing = time + HiveClock.BLESSING;
            if (loaded(seat)) seat.actor.brood.sync(chorus, (int) Math.max(0, seat.blessing - time));
            n++;
        }
        if (chorus && n != 0) {
            song = sequence;
            singers = n;
            hive.setBroodState(n);
        }
        return n != 0;
    }

    void clear() {
        Iterator<Seat> it = brood.values()
            .iterator();
        while (it.hasNext()) {
            Seat seat = it.next();
            it.remove(); // setDead() may synchronously notify this roster.
            if (loaded(seat)) seat.actor.setDead();
        }
        workers = guards = singers = song = 0;
        hive.setBroodState(0);
    }

    void write(NBTTagCompound n) {
        n.setLong("hiveTime", time);
        if (brood.isEmpty()) return;
        reconcile(false);
        NBTTagList list = new NBTTagList();
        for (Map.Entry<UUID, Seat> item : brood.entrySet()) {
            UUID id = item.getKey();
            Seat seat = item.getValue();
            NBTTagCompound tag = new NBTTagCompound();
            tag.setLong("m", id.getMostSignificantBits());
            tag.setLong("l", id.getLeastSignificantBits());
            tag.setString("k", seat.kind.code);
            if (seat.egg) tag.setBoolean("egg", true);
            if (seat.singing) tag.setBoolean("song", true);
            if (seat.blessing > time) tag.setInteger("gift", (int) (seat.blessing - time));
            list.appendTag(tag);
        }
        n.setTag("hiveSeats", list);
        if (singers != 0) n.setInteger("hiveChorus", song);
    }

    void read(NBTTagCompound n) {
        clear();
        reconnect = true;
        time = Math.max(0, Math.min(Long.MAX_VALUE / 2, n.getLong("hiveTime")));
        NBTTagList list = n.getTagList("hiveSeats", 10);
        // More than all legal cohorts, including every live egg and jellyfish before their natural retirement.
        for (int i = 0; i < Math.min(256, list.tagCount()); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            UUID id = new UUID(tag.getLong("m"), tag.getLong("l"));
            if (brood.containsKey(id) || id.getLeastSignificantBits() == 0 && id.getMostSignificantBits() == 0)
                continue;
            EchoKind kind = switch (tag.getString("k")) {
                case "dr-18" -> workers < HiveClock.BEES ? EchoKind.DR18 : null;
                case "dr-09" -> guards < 4 ? EchoKind.DR09 : null;
                case "dr-14" -> EchoKind.DR14;
                case "dr-04" -> EchoKind.DR04;
                default -> null;
            };
            if (kind == null) continue;
            Seat seat = new Seat(kind, kind == EchoKind.DR04 && tag.getBoolean("egg"));
            seat.blessing = time + Math.max(0, Math.min(HiveClock.BLESSING, tag.getInteger("gift")));
            seat.singing = !seat.egg && tag.getBoolean("song");
            if (seat.singing) singers++;
            brood.put(id, seat);
            change(kind, 1);
        }
        song = Math.max(0, Math.min(31999999, n.getInteger("hiveChorus")));
        hive.setBroodState(singers);
    }
}
