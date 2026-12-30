// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

public enum WeaponKind {

    LM12(0, "lm12", 6, 5, 1, 500, 15, 0, 62),
    T20(1, "t20", 32, 8, 8, 160, 12, .005, 70),
    QLZ04(2, "qlz04", 60, 16, 12, 60, 3, .035, 44),
    SINGULARITY(3, "singularity", 0, 0, 60, 1, .45, .00315, 0),
    CONTAINMENT(4, "containment", 96, 25, 80, 1, 4, 0, 0);

    public final int id, interval, capacity, reloadTicks;
    public final String modelKey;
    public final float damage, armorPenetration;
    public final double projectileSpeed, gravity;

    WeaponKind(int id, String key, float damage, float penetration, int interval, int capacity, double speed,
        double gravity, int reload) {
        this.id = id;
        this.modelKey = key;
        this.damage = damage;
        armorPenetration = penetration;
        this.interval = interval;
        this.capacity = capacity;
        projectileSpeed = speed;
        this.gravity = gravity;
        reloadTicks = reload;
    }

    public static WeaponKind fromId(int id) {
        return id >= 0 && id < values().length ? values()[id] : null;
    }
}
