// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

public class Snapshot {

    public int dimension, entityId, kind, magazine, reserve, reloadTicks, reloadDuration, shotSerial;
    public int ammoType, remoteAmmoType, remoteTicks;
    public int mode, chargeTicks, drawTicks, chargeDuration, beamTicks;
    public int shotInterval, shotCooldown, shotAge;
    public float heat, spin;
    public boolean focusing, overheated, hit, inFlight, alternateAmmo, swappingFeed, spentCell;
}
