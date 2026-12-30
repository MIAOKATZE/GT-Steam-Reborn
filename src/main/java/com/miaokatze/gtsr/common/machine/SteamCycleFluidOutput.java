// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
