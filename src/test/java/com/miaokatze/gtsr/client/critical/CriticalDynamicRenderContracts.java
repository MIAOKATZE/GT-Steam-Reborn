// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.client.critical;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.ContractSupport.construct;
import static com.miaokatze.gtsr.ContractSupport.get;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import com.google.gson.JsonObject;
import com.gtnewhorizon.gtnhlib.client.renderer.vao.IVertexArrayObject;
import com.gtnewhorizon.gtnhlib.client.renderer.vbo.IVertexBuffer;
import com.miaokatze.gtsr.client.render.ClientMesh;
import com.miaokatze.gtsr.common.critical.CriticalGeometry;
import com.miaokatze.gtsr.common.critical.CriticalGeometry.Model;
import com.miaokatze.gtsr.common.critical.CriticalGeometry.Voxel;
import com.miaokatze.gtsr.common.critical.CriticalLoomProxyVisibility;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.critical.CriticalRenderAnchors;
import com.miaokatze.gtsr.common.critical.CriticalTier;
import com.miaokatze.gtsr.common.critical.TileEntityCriticalRenderAnchor;

/** Real group admission and lazy mesh lifecycle against a sparse world; no renderer bootstrap or GL context. */
public final class CriticalDynamicRenderContracts {

    private static final Block BLOCK = new Block(Material.iron) {};
    private static final Block OTHER = new Block(Material.iron) {};

    private static final class State extends CriticalMachineState {

        @Override
        public int getGeometryVersion() {
            return 2;
        }

        @Override
        public int getV2LayoutRevision() {
            return 30;
        }

        @Override
        public CriticalMachineKind getMachineKind() {
            return CriticalMachineKind.SUN;
        }

        @Override
        public CriticalTier getTier() {
            return CriticalTier.T3;
        }

        @Override
        public int getState() {
            return 2;
        }

        @Override
        public String getStructureId() {
            return "physical-render-contract";
        }

        @Override
        public boolean hasPhysicalPlugins() {
            return false;
        }

        @Override
        public boolean isStructureValidated() {
            return true;
        }

        @Override
        public ForgeDirection getStructureFacing() {
            return ForgeDirection.NORTH;
        }

        @Override
        public double getMeshOriginX() {
            return 0;
        }

        @Override
        public double getMeshOriginZ() {
            return 0;
        }

        @Override
        public int getOriginY() {
            return 0;
        }

        @Override
        public int blockWorldX(int x, int z) {
            return x;
        }

        @Override
        public int blockWorldZ(int x, int z) {
            return z;
        }
    }

    private static final class Cell {

        Block block;
        int metadata;

        Cell(Block block, int metadata) {
            this.block = block;
            this.metadata = metadata;
        }
    }

    private static final class SparseWorld extends com.miaokatze.gtsr.BaseSparseWorld {

        Map<Long, Cell> cells;
        Map<Long, TileEntity> tiles;
        boolean loaded;
        int reads;
        long tick;
        int redraws;

        @Override
        public void markBlockRangeForRenderUpdate(int x, int y, int z, int X, int Y, int Z) {
            redraws++;
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            reads++;
            Cell cell = cells.get(Voxel.positionKey(x, y, z));
            return cell == null ? OTHER : cell.block;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            reads++;
            Cell cell = cells.get(Voxel.positionKey(x, y, z));
            return cell == null ? 0 : cell.metadata;
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return loaded;
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tiles.get(Voxel.positionKey(x, y, z));
        }

        @Override
        public long getTotalWorldTime() {
            return tick;
        }
    }

    private static final class Vao implements IVertexArrayObject {

        int deleted;
        final boolean fail;

        Vao(boolean fail) {
            this.fail = fail;
        }

        public void bind() {
            throw new AssertionError("CPU contract attempted a draw");
        }

        public void unbind() {}

        public void draw() {
            throw new AssertionError("CPU contract attempted a draw");
        }

        public void draw(int first, int count) {
            draw();
        }

        public void draw(int mode, int first, int count) {
            draw();
        }

        public IVertexBuffer getVBO() {
            return null;
        }

        public void delete() {
            check(++deleted == 1, "owned buffer is deleted once");
            if (fail) throw new IllegalStateException("driver deletion failure");
        }
    }

    private static Voxel voxel(int x, String group, String model) throws Exception {
        Constructor<Voxel> constructor = Voxel.class.getDeclaredConstructor(
            int.class,
            int.class,
            int.class,
            Block.class,
            int.class,
            String.class,
            String.class,
            String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(x, 0, 0, BLOCK, 4, "alloy_frame", group, model);
    }

    private static Model model(List<Voxel> voxels, JsonObject animations) throws Exception {
        Constructor<Model> constructor = Model.class
            .getDeclaredConstructor(List.class, JsonObject.class, JsonObject.class);
        constructor.setAccessible(true);
        return constructor.newInstance(voxels, animations, new JsonObject());
    }

    private static ClientMesh resource(Vao vao) throws Exception {
        return construct(ClientMesh.class, new Class<?>[] { IVertexArrayObject.class }, vao);
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SparseWorld world = allocate(SparseWorld.class);
        world.cells = new HashMap<>();
        world.tiles = new HashMap<>();
        world.loaded = true;
        State state = new State();
        state.worldObj = world;
        String main = CriticalGeometry.visualMachineSlug(state), base = CriticalGeometry.visualBaseSlug(state),
            loom = CriticalGeometry.visualLoomSlug(state);
        Map<String, Model> models = (Map<String, Model>) get(CriticalGeometry.class, "MODELS");
        Map<String, Model> previous = new HashMap<>();
        for (String key : new String[] { main, base, loom }) previous.put(key, models.get(key));
        JsonObject animations = new JsonObject();
        animations.add("moving", new JsonObject());
        JsonObject staticZone = new JsonObject();
        staticZone.addProperty("kind", "static-material-zone");
        animations.add("zone", staticZone);
        List<Voxel> voxels = new ArrayList<>();
        voxels.add(voxel(0, "moving", main));
        voxels.add(voxel(16, "moving", main));
        voxels.add(voxel(2, "zone", main));
        voxels.add(voxel(3, "fixed", main));
        try {
            models.put(main, model(voxels, animations));
            models.put(base, model(new ArrayList<>(), new JsonObject()));
            models.put(loom, model(new ArrayList<>(), new JsonObject()));
            CriticalGroupVisibility admission = new CriticalGroupVisibility(state);
            String group = main + ":moving";
            check(
                admission.update(state)
                    .isEmpty(),
                "absent paid structure does not authorize proxy drawing");
            for (Voxel voxel : voxels) world.cells.put(voxel.positionKey(), new Cell(BLOCK, 0));
            world.tick++;
            check(
                admission.update(state)
                    .contains(group),
                "complete real block/meta group is admitted");
            int sampled = world.reads;
            admission.update(state);
            check(world.reads == sampled, "multiple passes reuse one tick's physical admission");
            world.cells.get(
                voxels.get(1)
                    .positionKey()).metadata = 1;
            world.tick++;
            check(
                !admission.update(state)
                    .contains(group),
                "one metadata mismatch revokes the entire group");
            world.cells.get(
                voxels.get(1)
                    .positionKey()).metadata = 0;
            world.cells.get(
                voxels.get(1)
                    .positionKey()).block = OTHER;
            world.tick++;
            check(
                !admission.update(state)
                    .contains(group),
                "foreign block never authorizes matching appearance");
            world.cells.get(
                voxels.get(1)
                    .positionKey()).block = BLOCK;
            world.tick++;
            check(
                admission.update(state)
                    .contains(group),
                "repaired real group can be admitted again");
            world.loaded = false;
            world.tick++;
            sampled = world.reads;
            check(
                !admission.update(state)
                    .contains(group) && world.reads == sampled,
                "unloaded cells revoke authorization without reading or loading their blocks");
            world.loaded = true;

            TileEntityCriticalRenderAnchor anchor = new TileEntityCriticalRenderAnchor();
            anchor.setWorldObj(world);
            check(!CriticalControllerRenderer.worldAnchor(anchor), "a synthetic anchor has no TESR authority");
            world.tiles.put(Voxel.positionKey(0, 0, 0), anchor);
            check(CriticalControllerRenderer.worldAnchor(anchor), "the actual world anchor authorizes TESR dispatch");
            world.tiles.clear();
            check(!CriticalControllerRenderer.worldAnchor(anchor), "removal immediately revokes anchor authority");

            world.isRemote = true;
            com.miaokatze.gtsr.ContractSupport.set(anchor, "visual", state);
            ((net.minecraft.nbt.NBTTagCompound) get(anchor, "descriptor")).setBoolean("loomVisible", true);
            anchor.xCoord = CriticalRenderAnchors.getX(state);
            anchor.yCoord = CriticalRenderAnchors.getY(state);
            anchor.zCoord = CriticalRenderAnchors.getZ(state);
            CriticalLoomProxyVisibility.refresh(anchor);
            java.util.Set<String> requested = java.util.Collections.singleton(group);
            CriticalLoomProxyVisibility.publishVisibleGroups(anchor, requested);
            java.util.Set<Long> dirty = new java.util.HashSet<>();
            for (Long key; (key = CriticalLoomProxyVisibility.pollRebuild(world)) != null;)
                check(dirty.add(key), "one promotion per section transition");
            check(dirty.size() == 2, "also promote the out-of-view half");
            Object left = new Object(), right = new Object();
            var firstBuild = CriticalLoomProxyVisibility.capture(world, 0, 0, 0);
            var delayed = CriticalLoomProxyVisibility.capture(world, 16, 0, 0);
            check(
                CriticalLoomProxyVisibility.ready(anchor)
                    .isEmpty(),
                "requests never prove installation");
            int beforeStatic = world.redraws;
            for (int i = 0; i < 3; i++) CriticalLoomProxyVisibility.installedStatic(world, left, 0, 0, 0);
            check(world.redraws == beforeStatic + 1, "empty native sections cannot trigger a rebuild loop");
            int beforeCancel = world.redraws;
            CriticalLoomProxyVisibility.cancelled(CriticalLoomProxyVisibility.capture(world, 0, 0, 0));
            check(
                world.redraws == beforeCancel + 1 && CriticalLoomProxyVisibility.ready(anchor)
                    .isEmpty(),
                "cancelled work requeues without granting ownership");
            check(!CriticalLoomProxyVisibility.suppress(world, 0, 0, 0, BLOCK, 0), "untracked tasks stay native");
            CriticalLoomProxyVisibility.beginBuild(firstBuild);
            check(!CriticalLoomProxyVisibility.suppress(world, 0, 0, 0, BLOCK, 1), "metadata must match");
            check(CriticalLoomProxyVisibility.suppress(world, 0, 0, 0, BLOCK, 0), "worker hides frozen cell");
            CriticalLoomProxyVisibility.endBuild();
            CriticalLoomProxyVisibility.installed(firstBuild, left);
            check(
                CriticalLoomProxyVisibility.ready(anchor)
                    .isEmpty(),
                "partial installation stays static");
            check(
                CriticalLoomProxyVisibility.fallback(world, 1, box -> true)
                    .size() == 1,
                "only installed cell is covered");
            CriticalLoomProxyVisibility.publishVisibleGroups(anchor, java.util.Collections.emptySet());
            CriticalLoomProxyVisibility.beginBuild(delayed);
            check(CriticalLoomProxyVisibility.suppress(world, 16, 0, 0, BLOCK, 0), "deferred worker retains mask");
            CriticalLoomProxyVisibility.endBuild();
            CriticalLoomProxyVisibility.publishVisibleGroups(anchor, requested);
            CriticalLoomProxyVisibility.installed(delayed, right);
            check(
                CriticalLoomProxyVisibility.ready(anchor)
                    .isEmpty(),
                "old installs cannot authorize new mask");
            for (int x : new int[] { 0, 16 }) {
                var build = CriticalLoomProxyVisibility.capture(world, x, 0, 0);
                CriticalLoomProxyVisibility.beginBuild(build);
                check(CriticalLoomProxyVisibility.suppress(world, x, 0, 0, BLOCK, 0), "new mask hides cell");
                CriticalLoomProxyVisibility.endBuild();
                CriticalLoomProxyVisibility.installed(build, x == 0 ? left : right);
            }
            check(
                CriticalLoomProxyVisibility.ready(anchor)
                    .equals(requested),
                "complete current mask can move");
            CriticalLoomProxyVisibility.drawn(anchor, requested, 2);
            check(
                CriticalLoomProxyVisibility.fallback(world, 2, box -> true)
                    .isEmpty(),
                "drawn group has no duplicate");
            CriticalLoomProxyVisibility.remove(anchor);
            check(
                CriticalLoomProxyVisibility.fallback(world, 3, box -> true)
                    .size() == 2,
                "exit keeps both installed cells");
            CriticalLoomProxyVisibility.disposed(world, left);
            CriticalLoomProxyVisibility.installedStatic(world, right, 16, 0, 0);
            check(
                CriticalLoomProxyVisibility.fallback(world, 3, box -> true)
                    .isEmpty(),
                "actual restoration retires proxies");
            CriticalLoomProxyVisibility.unload(world);
            CriticalLoomProxyVisibility.installed(delayed, right);
            check(!CriticalLoomProxyVisibility.hasOwners(), "late installs cannot revive an unloaded world");

            CriticalMeshCache cache = new CriticalMeshCache();
            List<CriticalMeshCache.Mesh> first = cache.get(main);
            check(
                first.size() == 1 && first.get(0).visibilityKey.equals(group),
                "only the original dynamic group enters proxy meshes; both static categories stay in chunks");
            check(first == cache.get(main), "same model shares the immutable CPU mesh and eventual GPU upload");
            java.util.Set<String> cold = new java.util.HashSet<>();
            CriticalControllerRenderer.prepareGroups(first, requested, new java.util.HashSet<>(), cold, false);
            check(
                cold.contains(group) && com.miaokatze.gtsr.client.render.ClientRenderFrame.tryBuild(),
                "secondary views never start a cold capture");
            while (com.miaokatze.gtsr.client.render.ClientRenderFrame.tryBuild()) {}
            java.util.Set<String> pending = new java.util.HashSet<>();
            CriticalControllerRenderer
                .prepareGroups(first, java.util.Collections.singleton(group), new java.util.HashSet<>(), pending, true);
            check(
                pending.contains(group) && first.get(0).albedo == null,
                "deferred upload does not authorize hiding real source cells");
            Vao albedo = new Vao(true), emission = new Vao(false);
            first.get(0).albedo = resource(albedo);
            first.get(0).emission = resource(emission);
            try {
                cache.clear();
                throw new AssertionError("driver cleanup failure swallowed");
            } catch (IllegalStateException expected) {
                check(
                    albedo.deleted == 1 && emission.deleted == 1,
                    "cache release attempts all buffers after a failure");
            }
            cache.clear();
            check(cache.get(main) != first, "reload discards model ownership before failed driver deletion");
            cache.clear();
        } finally {
            for (Map.Entry<String, Model> entry : previous.entrySet()) {
                if (entry.getValue() == null) models.remove(entry.getKey());
                else models.put(entry.getKey(), entry.getValue());
            }
        }
        System.out.println("PASS critical physical dynamic render contracts: " + checks());
        com.miaokatze.gtsr.client.render.ClientMeshContracts.main(args);
    }
}
