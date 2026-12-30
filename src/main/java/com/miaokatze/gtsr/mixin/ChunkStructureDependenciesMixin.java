// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.common.machine.orecenter.CenterClaims;
import com.miaokatze.gtsr.common.structure.MachineUpdates;

/** Observe the actual mutation entry points, including callers that bypass World notification flags. */
@Mixin(Chunk.class)
public abstract class ChunkStructureDependenciesMixin {

    @Shadow
    public World worldObj;
    @Shadow
    public int xPosition;
    @Shadow
    public int zPosition;

    @Inject(method = "func_150807_a", at = @At("RETURN"), require = 1)
    private void gtsr$structureBlock(int x, int y, int z, Block block, int metadata,
        CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) CenterClaims.changed(worldObj, (xPosition << 4) + x, y, (zPosition << 4) + z);
    }

    @Inject(method = "setBlockMetadata", at = @At("RETURN"), require = 1)
    private void gtsr$structureMetadata(int x, int y, int z, int metadata, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) return;
        CenterClaims.changed(worldObj, (xPosition << 4) + x, y, (zPosition << 4) + z);
        MachineUpdates.changed(worldObj, (xPosition << 4) + x, y, (zPosition << 4) + z);
    }

    @Inject(method = "func_150812_a", at = @At("RETURN"), require = 1)
    private void gtsr$structureTile(int x, int y, int z, TileEntity tile, CallbackInfo ci) {
        CenterClaims.tileChanged(worldObj, (xPosition << 4) + x, y, (zPosition << 4) + z);
        MachineUpdates.changed(worldObj, (xPosition << 4) + x, y, (zPosition << 4) + z);
    }

    @Inject(method = "removeTileEntity", at = @At("RETURN"), require = 1)
    private void gtsr$structureTileRemoved(int x, int y, int z, CallbackInfo ci) {
        CenterClaims.tileChanged(worldObj, (xPosition << 4) + x, y, (zPosition << 4) + z);
        MachineUpdates.changed(worldObj, (xPosition << 4) + x, y, (zPosition << 4) + z);
    }
}
