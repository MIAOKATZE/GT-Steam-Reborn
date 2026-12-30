// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin.gtnl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import com.miaokatze.gtsr.api.compat.ISelfManagedSteamMachine;
import com.miaokatze.gtsr.config.Config;

/** Required identity bridge: retains upstream ownership even when optional enhancement is disabled. */
@Pseudo
@Mixin(targets = "com.science.gtnl.common.machine.multiMachineBase.SteamMultiMachineBase", remap = false)
public abstract class GTNLNativeSteamMachineMixin implements ISelfManagedSteamMachine {

    @Override
    public boolean gtsr$allowsCoolingRegistration() {
        return Config.gtnlEnhancement;
    }
}
