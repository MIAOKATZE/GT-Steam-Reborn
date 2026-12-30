// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.critical;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.IIcon;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.critical.CriticalGeometry;
import com.miaokatze.gtsr.common.critical.CriticalGeometry.Voxel;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.critical.CriticalMaterialDefinitions;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation.Layer;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation.Models;
import com.miaokatze.miaokatzecore.client.miaomodel.StructureMesh;

/** Shared dynamic terrain-atlas VBOs; real static structure remains in native chunk rendering. */
final class CriticalMeshCache {

    private final Models<String, List<Mesh>> models = new Models<>(64, CriticalMeshCache::release);

    List<Mesh> get(String slug) {
        return models.getOrLoad(slug, this::compile);
    }

    List<Mesh> getPlugins(CriticalMachineState state) {
        String base = CriticalGeometry.visualBaseSlug(state);
        String key = base + ":plugins:"
            + state.getParallelPlugins()
            + ':'
            + state.getSpeedPlugins()
            + ':'
            + state.getEfficiencyPlugins();
        return models.getOrLoad(key, ignored -> {
            List<Voxel> voxels = CriticalGeometry.physicalPlugins(state);
            return compile(key, voxels, CriticalGeometry.getModel(base).animations, true);
        });
    }

    void clear() {
        models.clear();
    }

    private static void release(List<Mesh> meshes) {
        List<StructureMesh> owned = new ArrayList<>();
        for (Mesh mesh : meshes) {
            if (mesh.albedo != null) owned.add(mesh.albedo);
            if (mesh.emission != null) owned.add(mesh.emission);
            mesh.albedo = mesh.emission = null;
            mesh.source = null;
        }
        if (owned.isEmpty()) return;
        RuntimeException failure = new IllegalStateException("Failed to release critical meshes");
        StructureMesh.rollback(owned, failure);
        if (failure.getSuppressed().length != 0) throw failure;
    }

    private List<Mesh> compile(String slug) {
        CriticalGeometry.Model model = CriticalGeometry.getModel(slug);
        return compile(slug, model.voxels, model.animations, false);
    }

    private List<Mesh> compile(String slug, List<Voxel> voxels, JsonObject animations, boolean plugins) {
        Map<Long, Voxel> occupied = new HashMap<>();
        for (Voxel voxel : voxels) occupied.put(voxel.positionKey(), voxel);
        Map<String, List<Face>> groups = new LinkedHashMap<>();
        for (Voxel voxel : voxels) {
            if (!proxyVoxel(plugins ? voxel.model : slug, voxel)) continue;
            // Controller markers are real GT hosts. Hatch/bus materials are decorative MaterialBlocks;
            // their fixed interface group stays in chunk rendering, never in this moving mesh.
            CriticalMaterialDefinitions.Definition material = CriticalMaterialDefinitions.definition(voxel.material);
            String mode = material.alphaMode;
            for (int side = 0; side < 6; side++) {
                int[] n = CriticalMaterialTextures.NORMALS[side];
                Voxel neighbor = occupied.get(Voxel.positionKey(voxel.x + n[0], voxel.y + n[1], voxel.z + n[2]));
                if (neighbor != null && neighbor.group.equals(voxel.group)
                    && ("opaque".equals(CriticalMaterialDefinitions.definition(neighbor.material).alphaMode)
                        || canonical(neighbor.material).equals(canonical(voxel.material))))
                    continue;
                int mask = mask(voxel, side, occupied, material);
                boolean frozen = animations.has(voxel.group) && animations.getAsJsonObject(voxel.group)
                    .has("materialFramePolicy");
                boolean atlasMaterial = canonical(voxel.material).startsWith("v2_");
                IIcon color = atlasMaterial ? CriticalMaterialTextures.icon(voxel.material, side, mask, false, frozen)
                    : voxel.block.getIcon(side, voxel.metadata);
                IIcon emission = material.emissionStrength > 0
                    ? atlasMaterial ? CriticalMaterialTextures.icon(voxel.material, side, mask, true, frozen)
                        : side < 2 ? null
                            : net.minecraft.client.Minecraft.getMinecraft()
                                .getTextureMapBlocks()
                                .getAtlasSprite("gtsr:critical/" + canonical(voxel.material) + "_emission")
                    : null;
                groups.computeIfAbsent(voxel.group + ':' + mode, ignored -> new ArrayList<>())
                    .add(new Face(voxel, side, color, emission));
            }
        }
        List<Mesh> result = new ArrayList<>();
        for (List<Face> faces : groups.values()) {
            Face first = faces.get(0);
            String mode = CriticalMaterialDefinitions.definition(first.voxel.material).alphaMode;
            String key = (plugins ? first.voxel.model : slug) + ':' + first.voxel.group;
            result.add(
                new Mesh(
                    faces,
                    animations.has(first.voxel.group) ? animations.getAsJsonObject(first.voxel.group)
                        : new JsonObject(),
                    "blend".equals(mode) ? Layer.TRANSLUCENT : "cutout".equals(mode) ? Layer.CUTOUT : Layer.OPAQUE,
                    key));
        }
        // Keep depth-writing layers in draw order. Glass is ordered by camera distance at draw time.
        result.sort(java.util.Comparator.comparingInt(mesh -> mesh.layer == Layer.OPAQUE ? 0 : 1));
        CriticalRenderMetrics.meshCompiles++;
        return result;
    }

    static boolean proxyVoxel(String model, Voxel voxel) {
        // Historical geometry1 plugin models were already standalone paid upgrade displays in v88.
        // Main/base static material zones never become proxy geometry.
        return (model.startsWith("plugin_") || CriticalGeometry.isDynamic(model, voxel.group))
            && !voxel.material.equals("v2_gt_controller")
            && !voxel.material.equals("v2_loom_machine_controller");
    }

    private static StructureMesh compileList(List<Face> faces, boolean emission) {
        if (emission) {
            boolean present = false;
            for (Face face : faces) if (face.emission != null) {
                present = true;
                break;
            }
            if (!present) return null;
        }
        return MiaoStructureAnimation.capture(() -> {
            Tessellator tessellator = Tessellator.instance;
            tessellator.startDrawingQuads();
            for (Face face : faces) {
                IIcon icon = emission ? face.emission : face.color;
                if (icon == null) continue;
                CriticalMaterialRenderer
                    .surface(tessellator, face.voxel.x, face.voxel.y, face.voxel.z, face.side, icon, emission);
            }
            tessellator.draw();
        });
    }

    static int mask(Voxel voxel, int side, Map<Long, Voxel> occupied,
        CriticalMaterialDefinitions.Definition properties) {
        if (!properties.hasCtm()) return 0;
        int allowed = properties.ctmAllowedMask(CriticalMaterialTextures.FACE_NAMES[side]);
        int[] u = CriticalMaterialTextures.U[side], v = CriticalMaterialTextures.V[side],
            n = CriticalMaterialTextures.NORMALS[side];
        int[][] directions = { { -v[0], -v[1], -v[2] }, u, v, { -u[0], -u[1], -u[2] } };
        int mask = 0;
        for (int edge = 0; edge < 4; edge++) {
            int[] d = directions[edge];
            int x = voxel.x + d[0], y = voxel.y + d[1], z = voxel.z + d[2];
            Voxel neighbor = occupied.get(Voxel.positionKey(x, y, z));
            if (neighbor != null && neighbor.group.equals(voxel.group)
                && canonical(neighbor.material).equals(canonical(voxel.material))
                && !occupied.containsKey(Voxel.positionKey(x + n[0], y + n[1], z + n[2]))) mask |= 1 << edge;
        }
        return mask & allowed;
    }

    private static String canonical(String material) {
        return CriticalMaterialDefinitions.canonicalId(material);
    }

    private static double[] center(List<Face> faces) {
        double[] center = new double[3];
        for (Face face : faces) {
            center[0] += face.voxel.x + .5;
            center[1] += face.voxel.y + .5;
            center[2] += face.voxel.z + .5;
        }
        for (int axis = 0; axis < 3; axis++) center[axis] /= faces.size();
        return center;
    }

    private static final class Face {

        final Voxel voxel;
        final int side;
        final IIcon color, emission;

        Face(Voxel voxel, int side, IIcon color, IIcon emission) {
            this.voxel = voxel;
            this.side = side;
            this.color = color;
            this.emission = emission;
        }
    }

    static final class Mesh {

        StructureMesh albedo, emission;
        private List<Face> source;
        final Layer layer;
        final JsonObject animation;
        final String visibilityKey;
        final double[] center;

        Mesh(List<Face> source, JsonObject animation, Layer layer, String visibilityKey) {
            this.source = source;
            this.animation = animation;
            this.layer = layer;
            this.visibilityKey = visibilityKey;
            center = layer == Layer.TRANSLUCENT ? center(source) : null;
        }

        boolean prepare() {
            if (source == null) return albedo != null;
            if (!com.miaokatze.gtsr.client.render.ClientRenderFrame.tryBuild()) return false;
            try {
                return upload();
            } catch (RuntimeException failure) {
                source = null;
                com.miaokatze.gtsr.main.GTSteamReborn.LOG
                    .error("Keeping native blocks for failed critical mesh {}", visibilityKey, failure);
                return false;
            }
        }

        private boolean upload() {
            StructureMesh color = compileList(source, false), glow = null;
            try {
                if (color.empty()) throw new IllegalStateException("Empty critical material layer");
                glow = compileList(source, true);
                if (glow != null && glow.empty()) throw new IllegalStateException("Empty critical emission layer");
                albedo = color;
                emission = glow;
                source = null;
                return true;
            } catch (RuntimeException | Error failure) {
                StructureMesh.rollback(java.util.Arrays.asList(color, glow), failure);
                throw failure;
            }
        }
    }
}
