// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machine.recovery.IGtsrStructureRecovery;
import com.miaokatze.gtsr.common.structure.MachineUpdates;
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

    // Ordinary controllers only remember the last formal GT verdict. Chunk load events wake them.
    @Unique
    private boolean gtsr$waitingForChunk;

    @Override
    public boolean gtsr$isWaitingForChunk() {
        return gtsr$waitingForChunk;
    }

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
        if (force || self.mStructureChanged) MachineUpdates.watch(self, tile);
        if (!(self instanceof FireboxEffects.Host) || !tile.isServerSide() || (!force && !self.mStructureChanged)) {
            return original.call(force, tile);
        }
        return FireboxEffects.check(self, tile, force, () -> original.call(force, tile));
    }

    @Inject(method = { "onRemoval", "onUnload" }, at = @At("HEAD"))
    private void gtsr$removeFireboxes(CallbackInfo ci) {
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        MachineUpdates.forget(self);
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
            gtsr$waitingForChunk = errors.size() == 1 && errors.get(0) == StructureErrorRegistry.BLOCK_NOT_LOADED
                && MachineUpdates.revision(machine, tile) != null;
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
        if (reason != ShutDownReasonRegistry.STRUCTURE_INCOMPLETE) return;
        if (gtsr$waitingForChunk) {
            ci.cancel();
            return;
        }
        if (gtsr$recovery == null) return;
        GtsrStructureRecovery.State recovery = gtsr$recovery;
        if (!recovery.unknown || recovery.phase == GtsrStructureRecovery.State.DAMAGED) return;
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        // Only paid work is retained after expiry; native efficiency loses its reload protection.
        if (!(recovery.active && self.mStartUpCheck >= 0)) self.mEfficiency = 0;
        IGregTechTileEntity tile = self.getBaseMetaTileEntity();
        if (tile != null) tile.setActive(false);
        ci.cancel();
    }

    /** GT keys activity on paid work. Hide suspended work before the tile publishes its activity. */
    @ModifyArg(
        method = "onPostTick",
        at = @At(value = "INVOKE", target = "Lgregtech/api/interfaces/tileentity/IGregTechTileEntity;setActive(Z)V"),
        index = 0,
        require = 1)
    private boolean gtsr$activeUnlessPaused(boolean active) {
        if (gtsr$recovery == null) return active && !gtsr$waitingForChunk;
        MTEMultiBlockBase self = (MTEMultiBlockBase) (Object) this;
        GtsrStructureRecovery.State recovery = gtsr$recovery;
        if (self.mStartUpCheck < 0 && recovery.active) {
            recovery.active = false;
            recovery.phase = GtsrStructureRecovery.State.EXPIRED;
        }
        return active && !recovery.active && !GtsrStructureRecovery.isUnknownStructurePause(self);
    }
}
