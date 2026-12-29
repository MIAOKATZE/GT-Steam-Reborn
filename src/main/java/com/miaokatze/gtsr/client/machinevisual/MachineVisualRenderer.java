// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.machinevisual;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;

/** GT's own atlas/ISBRH draws the original full blocks; only the display matrix moves. */
public final class MachineVisualRenderer {

    private MachineVisualRenderer() {}

    public static void render(MachineVisualHost host, double x, double y, double z, float partialTick) {
        if (!com.miaokatze.gtsr.client.render.ClientRenderFrame.primary()) return;
        MachineVisualClient.observe(host, 0);
        MachineVisualClient.Entry entry = MachineVisualClient.entry(host);
        if (entry == null) return;
        if (entry.facing != host.visualFacing()) {
            MachineVisualVisibility.remove(entry);
            return;
        }
        if (entry.retired) return;
        int pass = Math.max(0, MinecraftForgeClient.getRenderPass());
        long frame = MachineVisualClient.renderFrame();
        if ((pass == 1 ? entry.translucentFrame : entry.lastRenderFrame) == frame) return;
        renderLayer(entry, x, y, z, partialTick, pass);
        if (pass == 1) entry.translucentFrame = frame;
        else entry.lastRenderFrame = frame;
    }

    static void finishTranslucent(MachineVisualClient.Entry entry, float partialTick) {
        net.minecraft.entity.Entity view = Minecraft.getMinecraft().renderViewEntity;
        if (view == null || entry.retired || view.worldObj != entry.world) return;
        double x = entry.originX - (view.lastTickPosX + (view.posX - view.lastTickPosX) * partialTick);
        double y = entry.originY - (view.lastTickPosY + (view.posY - view.lastTickPosY) * partialTick);
        double z = entry.originZ - (view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * partialTick);
        renderLayer(entry, x, y, z, partialTick, 1);
        entry.translucentFrame = MachineVisualClient.renderFrame();
    }

    static void bind(MachineVisualClient.Entry entry, int index, MachineVisualVisibility.CellEntry[] cells) {
        MachineVisualVisibility.CellEntry[] old = entry.boundCells[index];
        if (old != null) {
            int i = 0;
            while (i < cells.length && cells[i].block == old[i].block && cells[i].metadata == old[i].metadata) i++;
            if (i == cells.length && (entry.pendingMask & 1 << index) != 0) return;
        }
        entry.boundCells[index] = cells;
        entry.meshRevisions[index]++;
        int layers = 0;
        if (entry.definition.groups.get(index).mesh != null) layers = 1;
        else for (MachineVisualVisibility.CellEntry cell : cells) {
            if (cell.block.canRenderInPass(0)) layers |= 1;
            if (cell.block.canRenderInPass(1)) layers |= 2;
        }
        entry.layers[index] = layers;
        entry.translucentMask &= ~(1 << index);
        if ((layers & 2) != 0) entry.translucentMask |= 1 << index;
    }

    static boolean prepared(MachineVisualClient.Entry entry, int index, MachineVisualVisibility.CellEntry[] binding) {
        int layers = entry.layers[index];
        return entry.meshCache != null && layers != 0
            && binding == entry.boundCells[index]
            && entry.meshCache.complete(
                index,
                entry.meshRevisions[index],
                layers,
                Minecraft.getMinecraft().gameSettings.ambientOcclusion);
    }

    private static void renderLayer(MachineVisualClient.Entry entry, double x, double y, double z, float partialTick,
        int pass) {
        MachineVisualHost host = entry.host;
        MachineVisualClient.renderCalls++;
        int ready = MachineVisualVisibility.ready(entry);
        int draw = entry.mask | entry.restoringMask;
        if ((draw | entry.pendingMask) == 0) {
            clearMesh(entry);
            return;
        }
        boolean animating = host.hasReviewedRotor()
            || MachineVisualClient.decorating(MachineVisualClient.isFresh(host), entry.snapshot);
        long decorativeTime = animating ? MachineVisualClient.decorativeTime(entry, partialTick) : 0;
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_LIGHTING_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_TEXTURE_BIT
                | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        MachineVisualVisibility.beginProxy();
        try {
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
            GL11.glTranslated(x + .5, y + .5, z + .5);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            boolean transparentPass = pass == 1;
            GL11.glDepthMask(!transparentPass);
            if (transparentPass) {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            } else GL11.glDisable(GL11.GL_BLEND);
            GL11.glColor4f(1, 1, 1, 1);
            if (entry.meshCache == null) entry.meshCache = new MachineVisualMeshCache();
            entry.meshCache.begin(pass, Minecraft.getMinecraft().gameSettings.ambientOcclusion);
            for (int index = 0; index < entry.definition.groups.size(); index++) {
                int bit = 1 << index;
                if (((draw | entry.pendingMask) & bit) == 0 || (entry.layers[index] & (1 << pass)) == 0) continue;
                MachineVisualDefinition.Group group = entry.definition.groups.get(index);
                MachineVisualClearance.GroupGeometry geometry = entry.geometry.groups[index];
                MachineVisualVisibility.CellEntry[] binding = entry.boundCells[index];
                long revision = entry.meshRevisions[index];
                if (((entry.pendingMask | entry.mask) & bit) != 0 && (entry.failedMask & bit) == 0
                    && entry.meshCache.needsCapture(index, revision)) {
                    try {
                        MachineVisualMeshCache.Result result = entry.meshCache
                            .prepare(index, revision, entry.world, light -> {
                                if (group.mesh != null) ReviewedRotorRenderer.draw(entry, group, binding, light);
                                else drawGroup(entry, binding, pass, light);
                            });
                        if (result == MachineVisualMeshCache.Result.BUILT) MachineVisualClient.motionMeshCompiles++;
                        if (result == MachineVisualMeshCache.Result.DEFERRED) MachineVisualClient.motionMeshDeferred++;
                        if (result == MachineVisualMeshCache.Result.EMPTY) {
                            MachineVisualClient.motionMeshEmpty++;
                            entry.failedMask |= bit;
                        }
                    } catch (RuntimeException failure) {
                        entry.failedMask |= bit;
                        MachineVisualClient.motionMeshFailures++;
                        com.miaokatze.gtsr.main.GTSteamReborn.LOG
                            .error("Restoring native blocks after failed capture of {}", group.id, failure);
                    }
                }
                if ((draw & bit) == 0) continue;
                if ((ready & bit) == 0 || !prepared(entry, index, binding)) {
                    // Partial installation, retirement or reload: only replace cells already absent from terrain.
                    GL11.glDisable(GL11.GL_CULL_FACE);
                    drawGroup(entry, binding, pass, null);
                    continue;
                }
                GL11.glPushMatrix();
                try {
                    if (animating) {
                        double value = group.sample(decorativeTime);
                        if (group.kind.startsWith("rotate_")) {
                            double[] pivot = geometry.pivot, axis = geometry.axis;
                            GL11.glTranslated(pivot[0], pivot[1], pivot[2]);
                            GL11.glRotated(
                                Math.toDegrees(value) * entry.geometry.handedness,
                                axis[0],
                                axis[1],
                                axis[2]);
                            GL11.glTranslated(-pivot[0], -pivot[1], -pivot[2]);
                        } else {
                            GL11.glTranslated(
                                geometry.axis[0] * value,
                                geometry.axis[1] * value,
                                geometry.axis[2] * value);
                        }
                    }
                    boolean meshReady = group.mesh != null;
                    if (entry.definition.id.startsWith("reviewed_") && !meshReady) GL11.glEnable(GL11.GL_CULL_FACE);
                    else GL11.glDisable(GL11.GL_CULL_FACE);
                    if (entry.meshCache.replay(index, revision)) MachineVisualClient.motionMeshReplays++;
                } finally {
                    GL11.glPopMatrix();
                }
            }
        } finally {
            MachineVisualVisibility.endProxy();
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    static void clearMesh(MachineVisualClient.Entry entry) {
        if (entry.meshCache != null) {
            MachineVisualMeshCache owned = entry.meshCache;
            entry.meshCache = null;
            owned.clear();
        }
    }

    private static void drawGroup(MachineVisualClient.Entry entry, MachineVisualVisibility.CellEntry[] binding,
        int pass, MachineVisualRenderAccess light) {
        RenderBlocks blocks = new NativeGroupBlocks(entry, binding, light);
        blocks.renderAllFaces = true;
        Tessellator tessellator = Tessellator.instance;
        boolean batch = false;
        try {
            for (MachineVisualVisibility.CellEntry cell : binding) {
                int px = cell.x, py = cell.y, pz = cell.z;
                if (light == null && (!cell.uploaded || !cell.uploadedHidden)) continue;
                Block block = cell.block;
                if (!block.canRenderInPass(pass)) continue;
                if (!batch) {
                    tessellator.startDrawingQuads();
                    tessellator.setTranslation(
                        -entry.tile.getXCoord() - .5,
                        -entry.tile.getYCoord() - .5,
                        -entry.tile.getZCoord() - .5);
                    batch = true;
                }
                if (light != null) light.movingBlock(px, py, pz);
                blocks.renderBlockByRenderType(block, px, py, pz);
                MachineVisualClient.renderedCubes++;
            }
            if (batch) MachineVisualClient.recordSubmission(tessellator.draw(), false);
        } finally {
            tessellator.setTranslation(0, 0, 0);
        }
    }

    /** Same-group face omission from StructureVBO, retaining native world positions and ISBRH materials. */
    private static final class NativeGroupBlocks extends RenderBlocks {

        private final java.util.Map<String, MachineVisualVisibility.CellEntry> solids = new java.util.HashMap<>();
        private final boolean reviewed;

        NativeGroupBlocks(MachineVisualClient.Entry entry, MachineVisualVisibility.CellEntry[] binding,
            MachineVisualRenderAccess light) {
            super(light == null ? entry.world : light);
            reviewed = entry.definition.id.startsWith("reviewed_");
            for (MachineVisualVisibility.CellEntry cell : binding)
                if (light != null || cell.uploaded && cell.uploadedHidden) solids.put(cell.key, cell);
        }

        private boolean covered(Block block, double x, double y, double z, int dx, int dy, int dz) {
            int bx = (int) x, by = (int) y, bz = (int) z;
            MachineVisualVisibility.CellEntry other = solids.get((bx + dx) + ":" + (by + dy) + ":" + (bz + dz));
            return other != null && (other.block.isOpaqueCube() || reviewed && other.block == block
                && block.getMaterial() == net.minecraft.block.material.Material.glass
                && other.metadata == blockAccess.getBlockMetadata(bx, by, bz));
        }

        @Override
        public void renderFaceYNeg(Block block, double x, double y, double z, IIcon icon) {
            if (renderMinY > 0 || !covered(block, x, y, z, 0, -1, 0)) super.renderFaceYNeg(block, x, y, z, icon);
        }

        @Override
        public void renderFaceYPos(Block block, double x, double y, double z, IIcon icon) {
            if (renderMaxY < 1 || !covered(block, x, y, z, 0, 1, 0)) super.renderFaceYPos(block, x, y, z, icon);
        }

        @Override
        public void renderFaceZNeg(Block block, double x, double y, double z, IIcon icon) {
            if (renderMinZ > 0 || !covered(block, x, y, z, 0, 0, -1)) super.renderFaceZNeg(block, x, y, z, icon);
        }

        @Override
        public void renderFaceZPos(Block block, double x, double y, double z, IIcon icon) {
            if (renderMaxZ < 1 || !covered(block, x, y, z, 0, 0, 1)) super.renderFaceZPos(block, x, y, z, icon);
        }

        @Override
        public void renderFaceXNeg(Block block, double x, double y, double z, IIcon icon) {
            if (renderMinX > 0 || !covered(block, x, y, z, -1, 0, 0)) super.renderFaceXNeg(block, x, y, z, icon);
        }

        @Override
        public void renderFaceXPos(Block block, double x, double y, double z, IIcon icon) {
            if (renderMaxX < 1 || !covered(block, x, y, z, 1, 0, 0)) super.renderFaceXPos(block, x, y, z, icon);
        }
    }

}
