// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.machinevisual;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.MinecraftForgeClient;

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.TessellatorManager;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation.Layer;
import com.miaokatze.miaokatzecore.client.render.GlScope;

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
        renderOnce(entry, x, y, z, partialTick, Math.max(0, MinecraftForgeClient.getRenderPass()));
    }

    static void finishLayers(MachineVisualClient.Entry entry, double x, double y, double z, float partialTick,
        boolean opaque, boolean translucent) {
        if (opaque) renderOnce(entry, x, y, z, partialTick, 0);
        if (translucent) renderOnce(entry, x, y, z, partialTick, 1);
    }

    private static void renderOnce(MachineVisualClient.Entry entry, double x, double y, double z, float partialTick,
        int pass) {
        long frame = MachineVisualClient.renderFrame();
        if ((pass == 1 ? entry.translucentFrame : entry.lastRenderFrame) == frame) return;
        renderLayer(entry, x, y, z, partialTick, pass);
        if (pass == 1) entry.translucentFrame = frame;
        else entry.lastRenderFrame = frame;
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

    static boolean prepared(MachineVisualClient.Entry entry, int index) {
        return entry.meshCache != null
            && entry.meshCache.complete(index, entry.meshRevisions[index], entry.layers[index]);
    }

    private static void renderLayer(MachineVisualClient.Entry entry, double x, double y, double z, float partialTick,
        int pass) {
        MachineVisualClient.renderCalls++;
        int draw = entry.mask | entry.restoringMask;
        if ((draw | entry.pendingMask) == 0) {
            clearMesh(entry);
            return;
        }
        if (entry.meshCache == null) entry.meshCache = new MachineVisualMeshCache();
        MachineVisualMeshCache cache = entry.meshCache;
        int ready = MachineVisualVisibility.ready(entry);
        int replay = 0, restore = 0;
        // Finish native capture and any partial terrain restoration before drawing the batch.
        for (int groups = draw | entry.pendingMask; groups != 0; groups &= groups - 1) {
            int index = Integer.numberOfTrailingZeros(groups), bit = 1 << index;
            if ((entry.layers[index] & (1 << pass)) == 0) continue;
            if (((entry.pendingMask | entry.mask) & bit) != 0 && (entry.failedMask & bit) == 0
                && cache.get(pass, index, entry.meshRevisions[index]) == null) prepare(entry, index, pass);
            if ((draw & bit) == 0) continue;
            if ((ready & bit) != 0 && prepared(entry, index)) replay |= bit;
            else restore |= bit;
        }
        if (restore != 0) restoreBlocks(entry, restore, pass, x, y, z, partialTick);
        if (replay == 0) return;
        boolean animating = entry.host.hasReviewedRotor()
            || MachineVisualClient.decorating(MachineVisualClient.isFresh(entry.host), entry.snapshot);
        long time = animating ? MachineVisualClient.decorativeTime(entry, partialTick) : 0;
        Layer layer = pass == 1 ? Layer.TRANSLUCENT : Layer.OPAQUE;
        try (MiaoStructureAnimation animation = MiaoStructureAnimation.begin()) {
            for (; replay != 0; replay &= replay - 1) {
                int index = Integer.numberOfTrailingZeros(replay);
                Matrix4f pose = cache.pose.translation((float) (x + .5), (float) (y + .5), (float) (z + .5));
                if (animating) applyPose(pose, entry.geometry, index, entry.definition.groups.get(index), time);
                animation.render(
                    cache.get(pass, index, entry.meshRevisions[index])
                        .resource(),
                    pose,
                    layer);
                MachineVisualClient.motionMeshReplays++;
            }
        }
    }

    static void applyPose(Matrix4f pose, MachineVisualClearance.Plan plan, int index,
        MachineVisualDefinition.Group group, long time) {
        MachineVisualClearance.GroupGeometry geometry = plan.groups[index];
        double value = group.sample(time);
        if (group.kind.startsWith("rotate_"))
            MiaoStructureAnimation.rotate(pose, geometry.pivot, geometry.axis, value * plan.handedness);
        else MiaoStructureAnimation.translate(pose, geometry.axis, value);
    }

    private static void prepare(MachineVisualClient.Entry entry, int index, int pass) {
        MachineVisualVisibility.beginProxy();
        try (GlScope ignored = new GlScope()) {
            MachineVisualMeshCache.Result result = MotionGroupMesh.prepare(entry, index, pass);
            if (result == MachineVisualMeshCache.Result.BUILT) MachineVisualClient.motionMeshCompiles++;
            if (result == MachineVisualMeshCache.Result.DEFERRED) MachineVisualClient.motionMeshDeferred++;
            if (result == MachineVisualMeshCache.Result.EMPTY) {
                MachineVisualClient.motionMeshEmpty++;
                entry.failedMask |= 1 << index;
            }
        } catch (RuntimeException failure) {
            entry.failedMask |= 1 << index;
            MachineVisualClient.motionMeshFailures++;
            com.miaokatze.gtsr.main.GTSteamReborn.LOG.error(
                "Restoring native blocks after failed capture of {}",
                entry.definition.groups.get(index).id,
                failure);
        } finally {
            MachineVisualVisibility.endProxy();
        }
    }

    /** Partial installation, retirement or reload. Cover only cells already absent from terrain. */
    private static void restoreBlocks(MachineVisualClient.Entry entry, int groups, int pass, double x, double y,
        double z, float partialTick) {
        MachineVisualVisibility.beginProxy();
        try (GlScope ignored = new GlScope()) {
            Minecraft mc = Minecraft.getMinecraft();
            mc.entityRenderer.enableLightmap(partialTick);
            mc.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
            GL11.glTranslated(x + .5, y + .5, z + .5);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glDepthMask(pass != 1);
            if (pass == 1) {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            } else GL11.glDisable(GL11.GL_BLEND);
            GL11.glColor4f(1, 1, 1, 1);
            for (; groups != 0; groups &= groups - 1)
                drawGroup(entry, entry.boundCells[Integer.numberOfTrailingZeros(groups)], pass, false);
        } finally {
            MachineVisualVisibility.endProxy();
        }
    }

    static void clearMesh(MachineVisualClient.Entry entry) {
        if (entry.meshCache != null) {
            MachineVisualMeshCache owned = entry.meshCache;
            entry.meshCache = null;
            owned.clear();
        }
    }

    static void drawGroup(MachineVisualClient.Entry entry, MachineVisualVisibility.CellEntry[] binding, int pass,
        boolean capturing) {
        RenderBlocks blocks = new NativeGroupBlocks(entry, binding, capturing);
        blocks.renderAllFaces = true;
        Tessellator tessellator = Tessellator.instance;
        boolean batch = false;
        try {
            for (MachineVisualVisibility.CellEntry cell : binding) {
                int px = cell.x, py = cell.y, pz = cell.z;
                if (!capturing && (!cell.uploaded || !cell.uploadedHidden)) continue;
                Block block = cell.block;
                if (!block.canRenderInPass(pass)) continue;
                if (!batch) {
                    tessellator.startDrawingQuads();
                    batch = true;
                    tessellator.setTranslation(
                        -entry.tile.getXCoord() - .5,
                        -entry.tile.getYCoord() - .5,
                        -entry.tile.getZCoord() - .5);
                }
                blocks.renderBlockByRenderType(block, px, py, pz);
                MachineVisualClient.renderedCubes++;
            }
            if (batch) MachineVisualClient.recordSubmission(tessellator.draw(), false);
        } catch (RuntimeException | Error failure) {
            if (batch && !capturing) TessellatorManager.discardTessellator(tessellator);
            throw failure;
        } finally {
            if (batch) tessellator.setTranslation(0, 0, 0);
        }
    }

    /** Same-group face omission from StructureVBO, retaining native world positions and ISBRH materials. */
    private static final class NativeGroupBlocks extends RenderBlocks {

        private final java.util.Map<String, MachineVisualVisibility.CellEntry> solids = new java.util.HashMap<>();

        NativeGroupBlocks(MachineVisualClient.Entry entry, MachineVisualVisibility.CellEntry[] binding,
            boolean capturing) {
            // Keep GT connected textures. No world light enters a captured mesh.
            super(capturing ? new gregtech.api.util.GTRenderingWorld() {

                @Override
                public int getLightBrightnessForSkyBlocks(int x, int y, int z, int minimum) {
                    return 0xF000F0;
                }
            } : entry.world);
            for (MachineVisualVisibility.CellEntry cell : binding)
                if (capturing || cell.uploaded && cell.uploadedHidden) solids.put(cell.key, cell);
        }

        private boolean covered(Block block, double x, double y, double z, int dx, int dy, int dz) {
            int bx = (int) x, by = (int) y, bz = (int) z;
            MachineVisualVisibility.CellEntry other = solids.get((bx + dx) + ":" + (by + dy) + ":" + (bz + dz));
            return other != null && (other.block.isOpaqueCube()
                || other.block == block && block.getMaterial() == net.minecraft.block.material.Material.glass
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
