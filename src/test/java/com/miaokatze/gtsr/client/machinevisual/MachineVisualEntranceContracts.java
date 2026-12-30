// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.machinevisual;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

/** Real admission policy; the binder supplies one complete group or refuses it without publishing partial cells. */
public final class MachineVisualEntranceContracts {

    public static void main(String[] args) {
        MachineVisualVisibility.Entrance entrance = new MachineVisualVisibility.Entrance();
        int[] reads = { 0 }, valid = { 1 };
        java.util.function.IntPredicate bind = index -> {
            reads[0]++;
            return (valid[0] & 1 << index) != 0;
        };
        check(entrance.filter(3, 0, bind) == 1 && reads[0] == 2, "wrong-material group never enters the hidden mask");
        for (int tick = 0; tick < 200; tick++)
            check(entrance.filter(3, 1, bind) == 1, "steady desired mask preserves accepted group and refusal");
        check(reads[0] == 2, "accepted and refused groups never periodically re-read their members");
        valid[0] = 3;
        check(
            entrance.filter(3, 1, bind) == 1 && reads[0] == 2,
            "world mutation alone does not retry animation admission");
        check(entrance.filter(1, 1, bind) == 1, "withdraw only refused group while the other keeps moving");
        check(
            entrance.filter(3, 1, bind) == 3 && reads[0] == 3,
            "explicit re-entry samples the formerly refused group once");
        check(entrance.filter(0, 3, bind) == 0, "stop revokes groups without another material read");
        check(entrance.filter(3, 0, bind) == 3 && reads[0] == 5, "resume binds current materials once for both groups");
        valid[0] = 0;
        check(entrance.filter(0, 3, bind) == 0, "another stop releases both groups");
        check(
            entrance.filter(3, 0, bind) == 0 && reads[0] == 7,
            "unmatched re-entry cannot claim restoration reservations");
        check(entrance.filter(0, 0, bind) == 0 && reads[0] == 7, "empty/effect-only host never queries materials");
        var original = new MachineVisualVisibility.CellEntry(null, 1, 7, 8, 9, null, 2);
        var replacement = new MachineVisualVisibility.CellEntry(null, 1, 7, 8, 9, null, 2);
        for (long epoch = 1; epoch <= 64; epoch++) {
            var moving = new MachineVisualVisibility.CellDecision(original, true, epoch);
            var resting = new MachineVisualVisibility.CellDecision(original, false, epoch + 1);
            check(!moving.hidden, "an unvisited source defaults to native");
            check(moving.suppress(null, 2), "worker hides a matching source");
            check(!resting.suppress(null, 2), "restoring task keeps native geometry");
            check(moving.suppress(null, 2), "late pass still uses the worker mask");
            moving.install(replacement, null);
            check(
                replacement.uploadedHidden && !replacement.ready(epoch),
                "a same-coordinate, same-epoch rebind inherits actual coverage only");
            moving.install(original, null);
            check(original.ready(epoch) && !original.ready(epoch + 1), "only the exact binding and epoch can move");
            resting.install(original, null);
            check(!original.uploadedHidden && !original.ready(epoch + 1), "installed restoration revokes motion");
            var mismatch = new MachineVisualVisibility.CellDecision(original, true, epoch);
            check(!mismatch.suppress(null, 3), "metadata mismatch remains native");
        }
        System.out.println("PASS MachineVisualEntrance contracts: " + checks());
    }
}
