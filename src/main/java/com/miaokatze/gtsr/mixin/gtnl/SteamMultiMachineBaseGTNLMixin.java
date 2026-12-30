// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin.gtnl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.api.compat.ICoolingHatchHolder;
import com.miaokatze.gtsr.api.compat.SteamCoolingSupport;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.compat.gtnl.GTNLSteamPayment;

import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

/** Preserves upstream processing results and locks boost mode for the entire recipe. */
@Pseudo
@Mixin(targets = "com.science.gtnl.common.machine.multiMachineBase.SteamMultiMachineBase", remap = false)
public abstract class SteamMultiMachineBaseGTNLMixin {

    @Shadow
    public abstract int depleteInputQuantity(FluidStack request, boolean simulate);

    @Shadow
    public abstract ArrayList<FluidStack> getStoredSteamFluids();

    @Unique
    private final SteamFuelAccount gtsr$steamAccount = new SteamFuelAccount();

    @Unique
    private SteamFuel gtsr$recipeFuel;

    @Inject(method = "getAllSteamStacks()Ljava/util/ArrayList;", at = @At("RETURN"))
    private void gtsr$recognizeAdditionalSteam(CallbackInfoReturnable<ArrayList<FluidStack>> cir) {
        ArrayList<FluidStack> known = cir.getReturnValue();
        for (FluidStack stack : getStoredSteamFluids()) {
            if (SteamFuel.of(stack) != null && known.stream()
                .noneMatch(stack::isFluidEqual)) known.add(stack);
        }
    }

    @Inject(method = "onRunningTick(Lnet/minecraft/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void gtsr$onRunningTickHead(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        MTESteamMultiBlockBase<?> self = (MTESteamMultiBlockBase<?>) (Object) this;
        if (self.lEUt >= 0) {
            cir.setReturnValue(true);
            return;
        }
        if (self.lEUt < -Long.MAX_VALUE / 10000) {
            self.stopMachine(ShutDownReasonRegistry.POWER_LOSS);
            cir.setReturnValue(false);
            return;
        }
        long base = Math.max(1, -self.lEUt * 10000 / Math.max(1000, self.mEfficiency));
        List<GTNLSteamPayment.Fuel> nativeFuels = GTNLSteamPayment.nativeFuels();
        ICoolingHatchHolder cooling = (ICoolingHatchHolder) this;
        int remaining = self.mMaxProgresstime - self.mProgresstime;
        if (remaining <= 0) {
            cir.setReturnValue(false);
            return;
        }

        for (SteamFuel fuel : gtsr$recipeFuel == null ? SteamFuel.PRIORITY
            : Collections.singletonList(gtsr$recipeFuel)) {
            Fluid fluid = fuel.resolveFluid();
            int advance = Math.min(remaining, fuel.speed());
            if (fluid == null || base > Long.MAX_VALUE / advance) continue;
            int divisor = gtsr$energyFactor(nativeFuels, fuel);
            long work = base * advance;
            long amount = gtsr$steamAccount.required(fuel, work, divisor);
            if (amount > Integer.MAX_VALUE) continue;
            long pendingBefore = gtsr$steamAccount.pendingCoolant();
            if (pendingBefore > 0) {
                boolean ready = SteamCoolingSupport.prepareFuelSwitch(cooling, gtsr$steamAccount, fuel, self.mMachine);
                if (gtsr$steamAccount.pendingCoolant() != pendingBefore) {
                    self.getBaseMetaTileEntity()
                        .markDirty();
                }
                if (!ready) {
                    cir.setReturnValue(false);
                    return;
                }
            }
            if (amount > 0) {
                FluidStack request = new FluidStack(fluid, (int) amount);
                if (depleteInputQuantity(request.copy(), true) < amount) continue;
                int paid = depleteInputQuantity(request, false);
                if (paid > 0) {
                    gtsr$recipeFuel = fuel;
                    SteamCoolingSupport.recordFuelPayment(cooling, gtsr$steamAccount, fuel, paid, divisor);
                    self.getBaseMetaTileEntity()
                        .markDirty();
                }
            }
            if (!gtsr$steamAccount
                .spend(fuel, work, divisor, SteamCoolingSupport.hasFuelCoolingReceiver(cooling, fuel))) {
                if (gtsr$recipeFuel != null) break;
                continue;
            }
            self.mProgresstime += advance - 1;
            gtsr$recipeFuel = advance == remaining ? null : fuel;
            SteamCoolingSupport.flushFuelCooling(cooling, gtsr$steamAccount);
            self.getBaseMetaTileEntity()
                .markDirty();
            cir.setReturnValue(true);
            return;
        }
        if (gtsr$recipeFuel == null) {
            long pendingBefore = gtsr$steamAccount.pendingCoolant();
            if (pendingBefore > 0) {
                boolean ready = SteamCoolingSupport.prepareFuelSwitch(cooling, gtsr$steamAccount, null, self.mMachine);
                if (gtsr$steamAccount.pendingCoolant() != pendingBefore) {
                    self.getBaseMetaTileEntity()
                        .markDirty();
                }
                if (!ready) {
                    cir.setReturnValue(false);
                    return;
                }
            }
            // GTNL's own compressed-steam family keeps its existing conversion.
            List<GTNLSteamPayment.Fuel> other = nativeFuels.stream()
                .filter(fuel -> SteamFuel.of(fuel.fluid()) == null)
                .collect(Collectors.toList());
            if (GTNLSteamPayment.pay(other, base, false, this::depleteInputQuantity) != null) {
                gtsr$steamAccount.load(new NBTTagCompound());
                cooling.gtsr$setAccumulatedSteam(0);
                cooling.gtsr$setPendingSuperheatedSteam(0);
                cir.setReturnValue(true);
                return;
            }
        }
        // Keep already consumed recipe inputs and any partially paid steam with this job.
        cir.setReturnValue(false);
    }

    @Unique
    private static int gtsr$energyFactor(List<GTNLSteamPayment.Fuel> nativeFuels, SteamFuel fuel) {
        SteamFuel ordinary = switch (fuel) {
            case DENSE_STEAM -> SteamFuel.STEAM;
            case DENSE_SUPERHEATED -> SteamFuel.SUPERHEATED;
            case DENSE_SUPERCRITICAL -> SteamFuel.SUPERCRITICAL;
            default -> fuel;
        };
        int factor = 1;
        for (GTNLSteamPayment.Fuel candidate : nativeFuels) {
            if (SteamFuel.of(candidate.fluid()) == ordinary) {
                factor = candidate.factor();
                break;
            }
        }
        return Math.multiplyExact(Math.max(1, factor), fuel.billingDivisor());
    }

    @Inject(method = "saveNBTData", at = @At("TAIL"))
    private void gtsr$saveMode(NBTTagCompound nbt, CallbackInfo ci) {
        nbt.setTag("gtsr.gtnlSteamAccount", gtsr$steamAccount.save());
        MTESteamMultiBlockBase<?> self = (MTESteamMultiBlockBase<?>) (Object) this;
        if (gtsr$recipeFuel != null && self.mMaxProgresstime > 0) {
            nbt.setString("gtsr.gtnlRecipeFuel", gtsr$recipeFuel.name());
        } else {
            nbt.removeTag("gtsr.gtnlRecipeFuel");
        }
        nbt.removeTag("gtsr.gtnlBoostedRecipe");
    }

    @Inject(method = "loadNBTData", at = @At("TAIL"))
    private void gtsr$loadMode(NBTTagCompound nbt, CallbackInfo ci) {
        gtsr$steamAccount.load(nbt.getCompoundTag("gtsr.gtnlSteamAccount"));
        gtsr$recipeFuel = SteamFuel.load(nbt.getString("gtsr.gtnlRecipeFuel"));
        if (gtsr$recipeFuel == null && nbt.getBoolean("gtsr.gtnlBoostedRecipe")) {
            gtsr$recipeFuel = SteamFuel.SUPERHEATED;
        }
    }
}
