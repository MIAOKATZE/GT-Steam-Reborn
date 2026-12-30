// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machinevisual;

import static com.miaokatze.gtsr.ContractSupport.require;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Exercise the production decoder, signed motion curves and the binary meshes supplied to native GT rendering. */
public final class ReviewedEffectsContract {

    private static final String PATH = "/assets/gtsr/machinevisual/reviewed/";

    private static JsonElement resource(String name) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
            ReviewedEffectsContract.class.getResourceAsStream(PATH + name),
            StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader);
        }
    }

    public static void main(String[] args) throws Exception {
        int rotations = 0, variants = 0;
        Set<String> meshes = new HashSet<>();
        for (JsonElement element : resource("index.json").getAsJsonArray()) {
            String id = element.getAsString();
            MachineVisualDefinition current;
            if ("critical_singularity_compressor".equals(id)) {
                current = MachineVisualDefinition.decorative(PATH + id + ".json");
                require(
                    current.id.equals("reviewed_" + id) && !current.groups.isEmpty(),
                    "Missing reviewed motion " + id);
            } else {
                MachineVisualDefinition old = MachineVisualDefinition.get(id);
                current = old.reviewed();
                require(old != current && old.id.equals(id) && current.id.equals("reviewed_" + id), id);
                require(
                    old.shapeLayers().length > 0 && !current.groups.isEmpty(),
                    "Lost legacy shape or new motion " + id);
            }
            int discs = 0, journals = 0;
            Set<String> occupied = new HashSet<>();
            for (MachineVisualDefinition.Group group : current.groups) {
                for (MachineVisualDefinition.Cell cell : group.members) {
                    require(occupied.add(cell.x + "," + cell.y + "," + cell.z), "Overlapping rigid groups " + id);
                }
                require(
                    Math.abs(group.sample(0)) < 1e-6 && Math.abs(group.sample(group.periodMs)) < 1e-6,
                    "Discontinuous seam " + id);
                if (group.mesh == null) continue;
                if (group.kind.startsWith("rotate")) {
                    discs++;
                    require(Math.abs(Math.abs(group.sample(group.periodMs / 2)) - Math.PI) < 1e-4, id);
                } else {
                    journals++;
                    require(group.travel == 0, "Moving rear bearing " + id);
                }
                meshes.add(group.mesh);
                validateMesh(group);
            }
            if (id.startsWith("mega_")) require(discs == 2 && journals == 2, "Front discs and journals " + id);
            if (id.startsWith("heavy_")) require(discs == 1, "Heavy rotor");
            rotations += discs;
            variants++;
        }
        require(variants == 13 && rotations == 12 && meshes.size() == 14, "Motion export totals");
        MachineVisualDefinition drill = MachineVisualDefinition.get("steam_fluid_drill")
            .reviewed();
        require(
            Math.abs(
                drill.groups.get(0)
                    .sample(850) - .82)
                < 1e-5,
            "Drill contact at 850 ms");
        JsonObject exhaust = resource("exhaust.json").getAsJsonObject();
        require(
            exhaust.entrySet()
                .size() == 17,
            "Exhaust program count");
        JsonObject impact = exhaust.getAsJsonObject("steam-fluid-drill-dev")
            .getAsJsonArray("groups")
            .get(0)
            .getAsJsonObject();
        require(
            impact.getAsJsonArray("phase")
                .get(0)
                .getAsInt() == drill.groups.get(0).periodMs
                && impact.get("scale")
                    .getAsDouble() == 2.55,
            "Drill impact scale and period");
        System.out.println("Verified 12 motion variants, 13 indexed rotor meshes and 14 exhaust programs.");
    }

    private static void validateMesh(MachineVisualDefinition.Group group) throws Exception {
        int vertices = 0;
        try (InputStream raw = ReviewedEffectsContract.class.getResourceAsStream(PATH + group.mesh);
            DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
            while (true) {
                float slot;
                try {
                    slot = in.readFloat();
                } catch (EOFException end) {
                    break;
                }
                require(slot >= 0 && slot < group.meshPalette.length && slot == (int) slot, group.mesh);
                int member = group.meshPalette[(int) slot];
                require(member >= 0 && member < group.members.size(), "Missing installed rotor material");
                for (int axis = 0; axis < 6; axis++) require(Float.isFinite(in.readFloat()), group.mesh);
                vertices++;
            }
        }
        require(vertices > 0 && vertices % 3 == 0, "Incomplete rotor triangle " + group.mesh);
    }
}
