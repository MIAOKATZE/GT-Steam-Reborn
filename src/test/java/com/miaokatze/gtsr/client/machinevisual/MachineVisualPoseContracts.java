// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.machinevisual;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualSpace;

/** Posing after orientation must agree with orienting the animated asset, even for mirrored installations. */
public final class MachineVisualPoseContracts {

    private static final String ASSETS = "/assets/gtsr/";
    private static final String REVIEWED = ASSETS + "machinevisual/reviewed/";
    // The float rotation uses cosFromSin near quarter turns. Bound its error at a four-block lever arm.
    private static final double TOLERANCE = 1e-3;
    private static int groups;

    private static void validate(String resource) {
        MachineVisualDefinition definition = MachineVisualDefinition.decorative(resource);
        groups += definition.groups.size();
        Matrix4f pose = new Matrix4f();
        for (ExtendedFacing facing : ExtendedFacing.values()) {
            MachineVisualClearance.Plan plan = new MachineVisualClearance.Plan(definition, facing);
            for (int i = 0; i < definition.groups.size(); i++) {
                MachineVisualDefinition.Group group = definition.groups.get(i);
                double[] point = MachineVisualSpace
                    .transform(facing, group.pivotX + 1, group.pivotY + 2, group.pivotZ + 3);
                long period = group.periodMs;
                for (long time : new long[] { -1, 0, period / 4, period / 2, period, period * 2 + 1 }) {
                    pose.translation(7.5F, -10.25F, 13F);
                    MachineVisualRenderer.applyPose(pose, plan, i, group, time);
                    Vector3f actual = pose
                        .transformPosition((float) point[0], (float) point[1], (float) point[2], new Vector3f());
                    double value = group.sample(time), c = Math.cos(value), s = Math.sin(value);
                    double x = 1, y = 2, z = 3;
                    switch (group.kind) {
                        case "rotate_y" -> {
                            x = c + 3 * s;
                            z = 3 * c - s;
                        }
                        case "rotate_z" -> {
                            x = c - 2 * s;
                            y = 2 * c + s;
                        }
                        case "translate" -> {
                            if (group.axis.equals("x")) x += value;
                            if (group.axis.equals("y")) y += value;
                            if (group.axis.equals("z")) z += value;
                        }
                        default -> throw new AssertionError(group.kind);
                    }
                    double[] expected = MachineVisualSpace
                        .transform(facing, group.pivotX + x, group.pivotY + y, group.pivotZ + z);
                    check(
                        Math.abs(actual.x - 7.5 - expected[0]) < TOLERANCE
                            && Math.abs(actual.y + 10.25 - expected[1]) < TOLERANCE
                            && Math.abs(actual.z - 13 - expected[2]) < TOLERANCE,
                        group.id + " pose " + facing + " at " + time);
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
            MachineVisualPoseContracts.class.getResourceAsStream(REVIEWED + "index.json"),
            StandardCharsets.UTF_8)) {
            for (JsonElement item : new JsonParser().parse(reader)
                .getAsJsonArray()) validate(REVIEWED + item.getAsString() + ".json");
        }
        validate(ASSETS + "isotope/motion.json");
        validate(ASSETS + "orecenter/crown-motion.json");
        check(groups == 42, "every installed structure motion group was exercised");
        System.out.println("PASS MachineVisualPose contracts: " + checks());
    }
}
