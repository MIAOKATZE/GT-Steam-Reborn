// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtsr.common.critical.CriticalStructureMonitor;

import gregtech.api.enums.StructureErrorId;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.structure.error.StructureError;

/** Count actual native hatch instances across all machine roles, including energy. */
final class CenterPortLimitFixture {

    @SuppressWarnings("unchecked")
    static void run() throws Exception {
        var world = world();
        var machine = center(world);
        machine.mInputBusses.add(bind(new MTEHatchInputBus("port_limit_input", 1, new String[0], null), world));
        machine.mInputHatches.add(bind(new MTEHatchInput("port_limit_fluid_in", 1, new String[0], null), world));
        ((List<MTEHatchOutputBus>) get(machine, "mOutputBusses"))
            .add(bind(new MTEHatchOutputBus("port_limit_output", 1, new String[0], null), world));
        ((List<MTEHatchOutput>) get(machine, "mOutputHatches"))
            .add(bind(new MTEHatchOutput("port_limit_fluid_out", 1, new String[0], null), world));
        for (int i = 0; i < 60; i++) machine.mEnergyHatches
            .add(bind(new MTEHatchEnergy("port_limit_energy_" + i, 1, new String[0], null), world));
        var ready = com.miaokatze.gtsr.ContractSupport.method(MTEMineralIntegrationCenter.class, "hasRequiredPorts");
        var count = com.miaokatze.gtsr.ContractSupport.method(MTEMineralIntegrationCenter.class, "portCount");
        List<StructureError> errors = new ArrayList<>();
        check((Integer) count.invoke(machine) == 64 && (Boolean) ready.invoke(machine), "64 native ports are accepted");
        machine.checkPortLimit(errors);
        check(errors.isEmpty(), "64 ports leave the native structure error list empty");
        machine.mEnergyHatches.add(bind(new MTEHatchEnergy("port_limit_extra", 1, new String[0], null), world));
        check(
            (Integer) count.invoke(machine) == 65 && !(Boolean) ready.invoke(machine),
            "65 ports reject formation/payment");
        machine.checkPortLimit(errors);
        check(
            errors.size() == 1 && errors.get(0)
                .getId() == StructureErrorId.TRANSLATABLE_ERROR,
            "65 ports report the exact native structure error");
        var status = machine.operationStatus();
        check(
            status.getInteger("Ports") == 65 && status.getInteger("PortLimit") == 64,
            "GUI receives exact port-limit evidence");
        machine.mEnergyHatches.remove(60);
        check((Boolean) ready.invoke(machine), "removing excess port restores the native prerequisite gate");
        verifyFormedProjection(machine);
        result.put("centerPortLimit", "64 accepted, 65 rejected; aggregate includes native input/output/energy ports");
        CenterClaims.unload(world);
    }

    private static void verifyFormedProjection(MTEMineralIntegrationCenter machine) throws Exception {
        CenterStructure structure = (CenterStructure) get(machine, "structure");
        set(machine, "mMachine", true);
        set(structure, "formedSectors", 1);
        set(structure, "geometryDirty", false);
        set(structure, "hatchesDirty", false);
        set(structure, "attachClaims", false);
        CriticalStructureMonitor[] sectors = (CriticalStructureMonitor[]) get(structure, "sectors");
        // The recovery fixture starts a recheck. Projection requires a completed validation.
        var complete = com.miaokatze.gtsr.ContractSupport
            .method(CriticalStructureMonitor.class, "primeConstruction", int.class);
        complete.invoke(
            get(structure, "tower"),
            CenterStructure.optionalShape("tower-3")
                .count());
        complete.invoke(
            sectors[0],
            CenterStructure.optionalShape("sector-0")
                .count());
        check(
            structure.projectionRevision(machine.getBaseMetaTileEntity()) >= 0,
            "formed fixture has current structure proof with no pending validation");
        List<String> pieces = new ArrayList<>();
        var proof = machine.visitFormedStructure((name, anchor) -> pieces.add(name));
        check(
            proof != null && proof.getInteger("main") == 6 && pieces.contains("tower-3"),
            "formed legacy tungsten tower advertises construction tier six and retains its native piece name");
        int selected = MTEMineralIntegrationCenter.selectedTier(new ItemStack(Items.stick, proof.getInteger("main")));
        check(pieces.contains("tower-" + selected), "exported main channel rebuilds the same raw tower");
        result.put("centerProjectionMainChannel", "tungsten native tower-3 exports and reselects construction tier 6");
    }

    private static <T extends MTEHatch> T bind(T hatch, SparseWorld world) {
        var tile = new BaseMetaTileEntity();
        tile.setWorldObj(world);
        tile.yCoord = 80;
        hatch.setBaseMetaTileEntity(tile);
        check(hatch.isValid(), "port limit fixture binds an actual native hatch");
        return hatch;
    }
}
