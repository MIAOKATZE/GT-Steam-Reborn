// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.machinevisual;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.util.IIcon;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.gtsr.client.render.ClientRenderFrame;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelInstance;
import com.miaokatze.miaokatzecore.client.miaomodel.StructureMesh;

/** Authored geometry can be shared before capture. World renderers resolve connected textures at binding. */
final class MotionGroupMesh implements MachineVisualMeshCache.Mesh {

    @Desugar
    private record Skin(String mesh, ExtendedFacing facing, List<IIcon> icons) {}

    private static final MiaoStructureAnimation.Models<Skin, StructureMesh> MODELS = new MiaoStructureAnimation.Models<>(
        128,
        StructureMesh::close);

    private final long atlas = MODELS.generation();
    private final ModelInstance<StructureMesh, Skin> lease;
    private final StructureMesh mesh;

    static void clearModels() {
        MODELS.clear();
    }

    static MachineVisualMeshCache.Result prepare(MachineVisualClient.Entry entry, int index, int pass) {
        MachineVisualDefinition.Group group = entry.definition.groups.get(index);
        Skin key = group.mesh == null ? null : skin(entry, index, group);
        return entry.meshCache.prepare(
            pass,
            index,
            entry.meshRevisions[index],
            key != null && MODELS.contains(key),
            ClientRenderFrame::tryBuild,
            () -> {
                MotionGroupMesh part = new MotionGroupMesh(entry, index, pass, key);
                if (!part.mesh.empty()) return part;
                part.close();
                return null;
            });
    }

    private static Skin skin(MachineVisualClient.Entry entry, int index, MachineVisualDefinition.Group group) {
        List<IIcon> icons = new ArrayList<>(group.meshPalette.length);
        for (int slot : group.meshPalette) {
            MachineVisualVisibility.CellEntry face = entry.boundCells[index][slot];
            icons.add(face.block.getIcon(entry.world, face.x, face.y, face.z, 2));
        }
        return new Skin(group.mesh, entry.facing, Collections.unmodifiableList(icons));
    }

    private MotionGroupMesh(MachineVisualClient.Entry entry, int index, int pass, Skin key) {
        if (key != null) {
            lease = MODELS.acquire(
                key,
                () -> MiaoStructureAnimation
                    .capture(() -> ReviewedRotorRenderer.emit(key.mesh, entry.geometry, key.icons)));
            mesh = lease.resource();
        } else {
            lease = null;
            mesh = MiaoStructureAnimation
                .capture(() -> MachineVisualRenderer.drawGroup(entry, entry.boundCells[index], pass, true));
        }
    }

    @Override
    public boolean valid() {
        return atlas == MODELS.generation() && (lease == null || lease.valid());
    }

    @Override
    public StructureMesh resource() {
        return mesh;
    }

    @Override
    public void close() {
        if (lease == null) mesh.close();
        else lease.close();
    }
}
