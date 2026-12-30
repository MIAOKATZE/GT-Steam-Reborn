// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.machinevisual;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.common.util.ForgeDirection;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.render.ClientRenderFrame;
import com.miaokatze.gtsr.common.critical.CriticalStructureAlignment;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure;
import com.miaokatze.gtsr.common.machinevisual.VirtualStructureFrame;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation.Layer;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelInstance;
import com.miaokatze.miaokatzecore.client.miaomodel.StructureMesh;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import tectech.util.FaceCulledRenderBlocks;
import tectech.util.FaceVisibility;

/** Installed packages are template instances, never world blocks. Only visible cache misses compile geometry. */
final class CenterModuleRenderer implements AutoCloseable {

    private static final MiaoStructureAnimation.Models<String, StructureMesh> CACHE = new MiaoStructureAnimation.Models<>(
        36 * 2,
        StructureMesh::close);
    private static final Map<String, int[]> TEMPLATE_BOUNDS = new HashMap<>();
    private static final Comparator<Part> BACK_TO_FRONT = Comparator.comparingDouble((Part part) -> part.distance)
        .reversed();
    private final List<Part> parts = new ArrayList<>();

    CenterModuleRenderer(VirtualStructureFrame frame) {
        ForgeDirection facing = ForgeDirection.getOrientation(frame.visual.getInteger("facing"));
        int[] types = frame.visual.getIntArray("types"), grades = frame.visual.getIntArray("grades");
        for (int i = 0; i < grades.length; i++)
            if (grades[i] > 0) parts.add(new Part(frame, facing, i, types[i], grades[i]));
    }

    static void clearCache() {
        CACHE.clear();
    }

    void collect(List<Part> visible, ICamera camera, double cx, double cy, double cz) {
        for (Part part : parts) {
            if (!camera.isBoundingBoxInFrustum(part.bounds)) continue;
            part.distance = part.distanceSquared(cx, cy, cz);
            if (part.distance > 512D * 512D) continue;
            part.pose.setTranslation((float) (part.x - cx), (float) (part.y - cy), (float) (part.z - cz));
            visible.add(part);
        }
    }

    static void render(List<Part> visible) {
        // Resolve all item renderers before binding the shader. At most one background capture per frame.
        boolean built = false;
        for (int pass = 0; pass < 2; pass++) for (Part part : visible) {
            ModelInstance<StructureMesh, String> lease = part.meshes[pass];
            if (lease != null && lease.valid()) continue;
            if (lease != null) {
                lease.close();
                part.meshes[pass] = null;
            }
            String key = part.key + ':' + pass;
            if (!CACHE.contains(key)) {
                if (built || !ClientRenderFrame.tryBuild(true)) continue;
                built = true;
            }
            int layer = pass;
            part.meshes[pass] = CACHE.acquire(key, () -> compile(part.template, layer));
        }
        try (MiaoStructureAnimation animation = MiaoStructureAnimation.begin()) {
            for (Part part : visible) part.draw(animation, 0, Layer.OPAQUE);
            visible.sort(BACK_TO_FRONT);
            for (Part part : visible) part.draw(animation, 1, Layer.TRANSLUCENT);
        }
    }

    private static StructureMesh compile(CenterStructure.ModuleTemplate template, int pass) {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            return MiaoStructureAnimation.capture(() -> {
                FaceCulledRenderBlocks renderer = new FaceCulledRenderBlocks(Minecraft.getMinecraft().theWorld);
                renderer.enableAO = false;
                FaceVisibility faces = new FaceVisibility();
                renderer.setFaceVisibility(faces);
                Long2IntOpenHashMap occupied = new Long2IntOpenHashMap(template.count());
                occupied.defaultReturnValue(-1);
                for (int i = 0; i < template.count(); i++)
                    occupied.put(cell(template.x(i), template.y(i), template.z(i)), i);
                Tessellator tess = Tessellator.instance;
                try {
                    for (int i = 0; i < template.count(); i++) {
                        Block block = template.block(i);
                        if (block == Blocks.air || !block.canRenderInPass(pass)) continue;
                        int x = template.x(i), y = template.y(i), z = template.z(i);
                        faces.left = exposed(template, i, occupied.get(cell(x - 1, y, z)));
                        faces.right = exposed(template, i, occupied.get(cell(x + 1, y, z)));
                        faces.bottom = exposed(template, i, occupied.get(cell(x, y - 1, z)));
                        faces.top = exposed(template, i, occupied.get(cell(x, y + 1, z)));
                        faces.back = exposed(template, i, occupied.get(cell(x, y, z - 1)));
                        faces.front = exposed(template, i, occupied.get(cell(x, y, z + 1)));
                        if (faces.isEntireObscured()) continue;
                        tess.setTranslation(x, y, z);
                        // Item renderers may rotate MODELVIEW, which is outside the captured vertex stream.
                        GL11.glPushMatrix();
                        try {
                            renderer.renderBlockAsItem(block, template.meta(i), 1F);
                        } finally {
                            GL11.glPopMatrix();
                        }
                    }
                } finally {
                    tess.setTranslation(0, 0, 0);
                }
            });
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static boolean exposed(CenterStructure.ModuleTemplate template, int index, int other) {
        if (other < 0) return true;
        Block neighbor = template.block(other);
        return !neighbor.isOpaqueCube()
            && (neighbor != template.block(index) || template.meta(other) != template.meta(index));
    }

    private static long cell(int x, int y, int z) {
        return ((x & 65535L) << 32) | ((y & 65535L) << 16) | (z & 65535L);
    }

    // Rotate around the cell centre so rendered cubes and the server's integer cell positions agree.
    static Matrix4f placement(CenterStructure.ModulePlacement slot, ForgeDirection facing) {
        int turns = slot.quarterTurns();
        int ax = turns == 1 || turns == 3 ? 0 : turns == 2 ? -1 : 1;
        int az = turns == 1 ? 1 : turns == 3 ? -1 : 0;
        int xx = CriticalStructureAlignment.rotateX(ax, az, facing);
        int xz = CriticalStructureAlignment.rotateZ(ax, az, facing);
        int zx = -xz, zz = xx;
        float tx = CriticalStructureAlignment.rotateX(slot.offsetX(), slot.offsetZ(), facing) + .5F - .5F * (xx + zx);
        float tz = CriticalStructureAlignment.rotateZ(slot.offsetX(), slot.offsetZ(), facing) + .5F - .5F * (xz + zz);
        return new Matrix4f(xx, 0, xz, 0, 0, 1, 0, 0, zx, 0, zz, 0, tx, slot.offsetY(), tz, 1);
    }

    static final class Part {

        private final String key;
        private final CenterStructure.ModuleTemplate template;
        private final AxisAlignedBB bounds;
        private final Matrix4f pose;
        private final ModelInstance<StructureMesh, String>[] meshes;
        private final double x, y, z;
        private double distance;

        @SuppressWarnings("unchecked")
        Part(VirtualStructureFrame frame, ForgeDirection facing, int slot, int type, int grade) {
            key = slot % 6 + ":" + type + ':' + grade;
            template = CenterStructure.moduleTemplate(slot, type, grade);
            if (template == null) throw new IllegalArgumentException("Missing installed module template " + key);
            meshes = (ModelInstance<StructureMesh, String>[]) new ModelInstance<?, ?>[2];
            int[] box = TEMPLATE_BOUNDS.computeIfAbsent(key, ignored -> {
                int[] result = { Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE,
                    Integer.MIN_VALUE, Integer.MIN_VALUE };
                for (int i = 0; i < template.count(); i++) {
                    result[0] = Math.min(result[0], template.x(i));
                    result[1] = Math.min(result[1], template.y(i));
                    result[2] = Math.min(result[2], template.z(i));
                    result[3] = Math.max(result[3], template.x(i) + 1);
                    result[4] = Math.max(result[4], template.y(i) + 1);
                    result[5] = Math.max(result[5], template.z(i) + 1);
                }
                return result;
            });
            pose = placement(CenterStructure.modulePlacement(slot), facing);
            Vector3f min = new Vector3f(), max = new Vector3f();
            pose.transformAab(box[0], box[1], box[2], box[3], box[4], box[5], min, max);
            // Keep absolute coordinates in double precision until camera subtraction.
            x = (double) frame.x + pose.m30();
            y = (double) frame.y + pose.m31();
            z = (double) frame.z + pose.m32();
            bounds = AxisAlignedBB.getBoundingBox(
                (double) frame.x + min.x,
                (double) frame.y + min.y,
                (double) frame.z + min.z,
                (double) frame.x + max.x,
                (double) frame.y + max.y,
                (double) frame.z + max.z);
        }

        void draw(MiaoStructureAnimation animation, int pass, Layer layer) {
            if (meshes[pass] == null) return;
            StructureMesh mesh = meshes[pass].resource();
            if (!mesh.empty()) animation.render(mesh, pose, layer);
        }

        double distanceSquared(double cx, double cy, double cz) {
            double dx = (bounds.minX + bounds.maxX) * .5 - cx;
            double dy = (bounds.minY + bounds.maxY) * .5 - cy;
            double dz = (bounds.minZ + bounds.maxZ) * .5 - cz;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    @Override
    public void close() {
        for (Part part : parts)
            for (ModelInstance<StructureMesh, String> mesh : part.meshes) if (mesh != null) mesh.close();
    }
}
