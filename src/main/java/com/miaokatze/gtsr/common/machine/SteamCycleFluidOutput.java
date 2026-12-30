// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import java.util.function.Consumer;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

/** Retains the undelivered portion of one already-completed generation cycle. */
final class SteamCycleFluidOutput {

    private FluidStack pending;

    boolean hasPending() {
        return pending != null;
    }

    void complete(FluidStack result, Consumer<FluidStack> eject) {
        pending = result.copy();
        flush(eject);
    }

    boolean flush(Consumer<FluidStack> eject) {
        if (pending != null) {
            eject.accept(pending);
            if (pending.amount <= 0) pending = null;
        }
        return pending == null;
    }

    void save(NBTTagCompound nbt) {
        if (pending != null) nbt.setTag("gtsrCompletedCycleFluid", pending.writeToNBT(new NBTTagCompound()));
        else nbt.removeTag("gtsrCompletedCycleFluid");
    }

    void load(NBTTagCompound nbt) {
        pending = FluidStack.loadFluidStackFromNBT(nbt.getCompoundTag("gtsrCompletedCycleFluid"));
        if (pending != null && pending.amount <= 0) pending = null;
    }
}
