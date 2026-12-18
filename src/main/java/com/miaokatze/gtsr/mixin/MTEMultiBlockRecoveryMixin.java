// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.mixin;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machine.recovery.IGtsrStructureRecovery;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.structure.error.PositionedStructureError;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;

@Mixin(value = MTEMultiBlockBase.class, remap = false)
public abstract class MTEMultiBlockRecoveryMixin implements IGtsrStructureRecovery {

    @Unique
    private final GtsrStructureRecovery.State gtsr$recovery = GtsrStructureRecovery
        .createState((MTEMultiBlockBase) (Object) this);

    @Override
    public GtsrStructureRecovery.State gtsr$getStructureRecovery() {
        return gtsr$recovery;
    }

    @Inject(method = "loadNBTData", at = @At("RETURN"))
    private void gtsr$loadRecovery(NBTTagCompound nbt, CallbackInfo ci) {
        if (gtsr$recovery != null) gtsr$recovery.load((MTEMultiBlockBase) (Object) this, nbt);
    }

    @Inject(method = "saveNBTData", at = @At("RETURN"))
    private void gtsr$saveRecovery(NBTTagCompound nbt, CallbackInfo ci) {
        if (gtsr$recovery != null) gtsr$recovery.save((MTEMultiBlockBase) (Object) this, nbt);
    }

    @WrapMethod(method = "checkStructure")
    private boolean gtsr$observeFireboxStructure(boolean force, IGregTechTileEntity tile, Operation<Boolean> original) {
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        if (!(self instanceof FireboxEffects.Host) || !tile.isServerSide() || (!force && !self.mStructureChanged)) {
            return original.call(force, tile);
        }
        return FireboxEffects.check(self, tile, force, () -> original.call(force, tile));
    }

    @Inject(method = { "onRemoval", "onUnload" }, at = @At("HEAD"))
    private void gtsr$removeFireboxes(CallbackInfo ci) {
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        if (self instanceof FireboxEffects.Host) FireboxEffects.remove(self.getBaseMetaTileEntity());
    }

    @WrapOperation(
        method = "checkStructure",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/metatileentity/implementations/MTEMultiBlockBase;checkMachine(Lgregtech/api/interfaces/tileentity/IGregTechTileEntity;Lnet/minecraft/item/ItemStack;Ljava/util/List;)V"))
    private void gtsr$unknownIsNotFormed(MTEMultiBlockBase machine, IGregTechTileEntity tile, ItemStack stack,
        List<StructureError> errors, Operation<Void> original) {
        if (gtsr$recovery == null) {
            original.call(machine, tile, stack, errors);
            return;
        }
        gtsr$recovery.unknown = false;
        gtsr$recovery.checkErrors = errors;
        try {
            original.call(machine, tile, stack, errors);
        } finally {
            gtsr$recovery.checkErrors = null;
        }
        if (gtsr$recovery.unknown) {
            if (errors.stream()
                .anyMatch(PositionedStructureError.class::isInstance)) {
                GtsrStructureRecovery.confirmedDamage(machine);
            }
            if (!errors.contains(StructureErrorRegistry.BLOCK_NOT_LOADED))
                errors.add(StructureErrorRegistry.BLOCK_NOT_LOADED);
            if (machine.mUpdate <= 0) machine.mUpdate = 20;
        } else if (!errors.isEmpty()) {
            GtsrStructureRecovery.confirmedDamage(machine);
        } else {
            if (gtsr$recovery.active) machine.mStartUpCheck = -1;
            gtsr$recovery.active = false;
            gtsr$recovery.phase = GtsrStructureRecovery.State.VERIFIED;
        }
    }

    @Inject(method = "stopMachine(Lgregtech/api/util/shutdown/ShutDownReason;)V", at = @At("HEAD"), cancellable = true)
    private void gtsr$pauseUnknownStructure(ShutDownReason reason, CallbackInfo ci) {
        if (reason != ShutDownReasonRegistry.STRUCTURE_INCOMPLETE || gtsr$recovery == null) return;
        GtsrStructureRecovery.State recovery = gtsr$recovery;
        if (!recovery.unknown || recovery.phase == GtsrStructureRecovery.State.DAMAGED) return;
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        // Only paid work is retained after expiry; native efficiency loses its reload protection.
        if (!(recovery.active && self.mStartUpCheck >= 0)) self.mEfficiency = 0;
        IGregTechTileEntity tile = self.getBaseMetaTileEntity();
        if (tile != null) tile.setActive(false);
        ci.cancel();
    }

    @Inject(method = "onPostTick", at = @At("RETURN"))
    private void gtsr$finishTick(IGregTechTileEntity tile, long tick, CallbackInfo ci) {
        if (gtsr$recovery == null || !tile.isServerSide()) return;
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        GtsrStructureRecovery.State recovery = gtsr$recovery;
        if (self.mStartUpCheck < 0 && recovery.active) {
            recovery.active = false;
            recovery.phase = GtsrStructureRecovery.State.EXPIRED;
        }
        if ((recovery.active && self.mStartUpCheck >= 0)
            || (recovery.unknown && recovery.phase != GtsrStructureRecovery.State.DAMAGED)) {
            tile.setActive(false);
        }
    }
}
