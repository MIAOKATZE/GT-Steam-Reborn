// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.List;

/** Lifecycle of one answer sequence. Keep only the first five eligible singers, never fill a vacant slot. */
final class HiveChoir {

    private final EntityOldEcho hive;
    private final EntityOldEcho[] singers = new EntityOldEcho[HiveClock.VOICES];
    private int pending;
    private int sounding;

    HiveChoir(EntityOldEcho hive, List<EntityOldEcho> brood) {
        this.hive = hive;
        int count = 0;
        for (EntityOldEcho child : brood) {
            if (!child.isSummonedBy(hive) || !indexed(child)) continue;
            singers[count++] = child;
            if (count == singers.length) break;
        }
        pending = (1 << count) - 1;
        publish();
    }

    private boolean indexed(EntityOldEcho child) {
        return child.worldObj == hive.worldObj && child.isEntityAlive()
            && hive.worldObj.getEntityByID(child.getEntityId()) == child;
    }

    private void publish() {
        hive.getDataWatcher()
            .updateObject(16, pending);
    }

    EntityOldEcho voice(int slot) {
        return singers[slot - 1];
    }

    /** Called before each scheduled tick and again at contact, never a scan or a replacement. */
    boolean present(int slot) {
        EntityOldEcho child = voice(slot);
        return child != null && indexed(child);
    }

    /** Keep ids unsigned in the upper 29 bits. Do not alias an unrepresentable id to another hive. */
    static int tag(int id, int slot) {
        return (id >>> 29) == 0 ? (id << 3) | slot : 0;
    }

    void prepare(int slot) {
        sounding |= 1 << (slot - 1);
        voice(slot).getDataWatcher()
            .updateObject(16, tag(hive.getEntityId(), slot));
    }

    /** True once if a warning had already appeared. The caller sends stage 2 only on a broken link. */
    boolean retire(int slot) {
        int bit = 1 << (slot - 1);
        if ((pending & bit) == 0) return false;
        boolean shown = (sounding & bit) != 0;
        if (shown) voice(slot).getDataWatcher()
            .updateObject(16, 0);
        singers[slot - 1] = null;
        sounding &= ~bit;
        pending &= ~bit;
        publish();
        return shown;
    }

    void clear() {
        for (int slot = 1; slot <= singers.length; slot++) retire(slot);
    }
}
