// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import java.util.List;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureWalker;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.structure.MachineUpdates;

import appeng.me.helpers.IGridProxyable;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.structure.StructureChecker;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;

/** Only machines with deferred validation need to distinguish missing chunks from damaged blocks. */
@Mixin(value = MTEEnhancedMultiBlockBase.class, remap = false)
public abstract class MTEEnhancedRecoveryMixin {

    /** Ask GT to report BLOCK_NOT_LOADED instead of visiting missing coordinates on the initial scan. */
    @ModifyArg(
        method = "checkPiece(Ljava/lang/String;IIILjava/util/List;)Z",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/structure/StructureChecker;<init>(Ljava/lang/Object;ZLjava/util/List;)V"),
        index = 1,
        require = 1)
    private boolean gtsr$allowForcedRead(boolean forced) {
        MTEMultiBlockBase machine = (MTEMultiBlockBase) (Object) this;
        return forced && MachineUpdates.revision(machine, machine.getBaseMetaTileEntity()) == null;
    }

    @WrapOperation(
        method = "checkPiece(Ljava/lang/String;IIILjava/util/List;)Z",
        at = @At(
            value = "INVOKE",
            ordinal = 0,
            target = "Lcom/gtnewhorizon/structurelib/structure/IStructureDefinition;iterate(Ljava/lang/String;Lnet/minecraft/world/World;Lcom/gtnewhorizon/structurelib/alignment/enumerable/ExtendedFacing;IIIIIILcom/gtnewhorizon/structurelib/structure/IStructureWalker;)V"),
        require = 1)
    private void gtsr$loadedStructureOnly(IStructureDefinition definition, String piece, World world,
        ExtendedFacing facing, int x, int y, int z, int a, int b, int c, IStructureWalker walker,
        Operation<Void> original, @Local(argsOnly = true) List<StructureError> errors) {
        MTEMultiBlockBase machine = (MTEMultiBlockBase) (Object) this;
        GtsrStructureRecovery.State recovery = GtsrStructureRecovery.state(machine);
        if (recovery == null || !(walker instanceof StructureChecker<?>checker)) {
            original.call(definition, piece, world, facing, x, y, z, a, b, c, walker);
            return;
        }
        IStructureWalker safeWalker = new IStructureWalker() {

            @Override
            public boolean visit(IStructureElement element, World world, int x, int y, int z, int a, int b, int c) {
                if ((recovery.active || recovery.phase == GtsrStructureRecovery.State.VERIFIED)
                    && world.getBlock(x, y, z) == GregTechAPI.sBlockMachines) {
                    TileEntity tile = world.getTileEntity(x, y, z);
                    Object meta = tile instanceof IGregTechTileEntity gt ? gt.getMetaTileEntity() : null;
                    if (meta == null
                        || meta instanceof IGridProxyable proxy && (proxy.getProxy() == null || !proxy.getProxy()
                            .isReady())) {
                        return blockNotLoaded(element, world, x, y, z, a, b, c);
                    }
                }
                return walker.visit(element, world, x, y, z, a, b, c);
            }

            @Override
            public boolean blockNotLoaded(IStructureElement element, World world, int x, int y, int z, int a, int b,
                int c) {
                // A forced GT checker would read the missing chunk. Fail this piece before the center pass.
                checker.success = false;
                if (errors != null && !errors.contains(StructureErrorRegistry.BLOCK_NOT_LOADED))
                    errors.add(StructureErrorRegistry.BLOCK_NOT_LOADED);
                recovery.unknownPiece(machine, errors);
                return false;
            }
        };
        original.call(definition, piece, world, facing, x, y, z, a, b, c, safeWalker);
    }
}
