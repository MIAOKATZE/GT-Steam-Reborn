// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtsr.common.machine.MTEKineticProcessingArray;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.util.GTRecipe;

/** Two real batches in the existing ordinary-bus fixture; no manual processing or machine ticks. */
final class TestLabKineticArrayProbe {

    private final MTEKineticProcessingArray machine;
    private final IGregTechTileEntity controller;
    private final List<IGregTechTileEntity> ports;
    private final GTRecipe recipe;
    private final List<Map<String, Object>> rounds = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private IGregTechTileEntity energy;
    private int requested = 4, observedParallel, duration, completionTick = -1;
    private long energySpent, steamBefore;
    private boolean started;

    TestLabKineticArrayProbe(MTEKineticProcessingArray machine, IGregTechTileEntity controller,
        List<IGregTechTileEntity> ports, GTRecipe recipe) {
        this.machine = machine;
        this.controller = controller;
        this.ports = ports;
        this.recipe = recipe;
        int energyHatches = 0;
        for (IGregTechTileEntity port : ports) if (port.getMetaTileEntity() instanceof MTEHatchEnergy) {
            energy = port;
            energyHatches++;
        }
        if (energyHatches != 1) throw new IllegalStateException("KPA requires exactly one bound native energy hatch");
        long budget = machine.getMaxInputVoltage() * machine.getMaxInputAmps();
        if (budget < Math.abs((long) recipe.mEUt) * 4)
            throw new IllegalStateException("KPA high-power control needs four raw recipe EU/t budgets: " + budget);
        evidence.put("inputPath", "ordinary native input bus; one LV furnace in controller slot");
        evidence.put("energyHatchMetaId", energy.getMetaTileID());
        evidence.put("nativeInputVoltage", machine.getMaxInputVoltage());
        evidence.put("nativeInputAmperage", machine.getMaxInputAmps());
        evidence.put("nativeInputPower", budget);
        evidence.put("rawRecipeEUt", recipe.mEUt);
        evidence.put("materialTier", machine.mMaterialTier);
        evidence.put("scope", "server natural ticks and production GUI source field; client rendering not exercised");
        evidence.put("rounds", rounds);
        beginRound();
    }

    private void beginRound() {
        machine.setAlwaysMaxParallel(false);
        machine.setPowerPanelMaxParallel(requested);
        ((BaseMetaTileEntity) energy).setStoredEU(energy.getEUCapacity());
        energySpent = 0;
        steamBefore = steamReplenished();
        observedParallel = duration = 0;
        started = false;
        completionTick = -1;
        controller.enableWorking();
    }

    TestLabReport.Result tick(int elapsedTicks) {
        long drained = energy.getEUCapacity() - energy.getStoredEU();
        if (drained < 0) return result(false, "Native energy inventory exceeded capacity");
        energySpent += drained;
        ((BaseMetaTileEntity) energy).setStoredEU(energy.getEUCapacity());
        if (!started && machine.mMaxProgresstime > 0) {
            started = true;
            observedParallel = machine.mParallelCount;
            duration = machine.mMaxProgresstime;
            // The native work switch prevents a second batch, while the current paid batch finishes normally.
            controller.disableWorking();
            if (machine.getMaxParallelRecipes() < 4 || machine.getTrueParallel() != requested
                || observedParallel != requested
                || countItems(true) != inputCount(4 - requested))
                return result(false, "First real batch violated rated/panel/GUI/input parallel contract");
        }
        if (started && machine.mMaxProgresstime == 0 && completionTick < 0) completionTick = elapsedTicks;
        if (completionTick < 0 || elapsedTicks - completionTick < 2) return null;
        long steamSpent = steamReplenished() - steamBefore;
        long output = countItems(false);
        long expectedOutput = 0;
        for (ItemStack item : recipe.mOutputs) if (item != null) expectedOutput += (long) item.stackSize * requested;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("panelLimit", requested);
        row.put("ratedParallel", machine.getMaxParallelRecipes());
        row.put("effectiveParallel", machine.getTrueParallel());
        row.put("productionGuiParallel", observedParallel);
        row.put("inputItems", inputCount(4));
        row.put("remainingInputItems", countItems(true));
        row.put("outputItems", output);
        row.put("expectedOutputItems", expectedOutput);
        row.put("nativeDurationTicks", duration);
        row.put("actualEnergyHatchEU", energySpent);
        row.put("actualPressureSteamLiters", steamSpent);
        row.put("steamLitersPerEU", machine.getSteamConsumptionRate());
        rounds.add(row);
        if (observedParallel != requested || countItems(true) != inputCount(4 - requested)
            || output != expectedOutput
            || energySpent <= 0
            || steamSpent != energySpent * machine.getSteamConsumptionRate())
            return result(false, "Real input/output/EU/steam ledger mismatch");
        if (requested == 1)
            return result(true, "Ordinary bus actual four-parallel batch and native panel-one control passed");
        for (IGregTechTileEntity port : ports) {
            if (port.getMetaTileEntity() instanceof MTEHatchOutputBus) {
                IInventory inventory = (IInventory) port;
                for (int slot = 0; slot < inventory.getSizeInventory(); slot++) {
                    ItemStack stack = inventory.getStackInSlot(slot);
                    if (stack != null) inventory.decrStackSize(slot, stack.stackSize);
                }
            }
            if (port.getMetaTileEntity() instanceof MTEHatchInputBus) {
                IInventory inventory = (IInventory) port;
                int slot = 0;
                for (ItemStack input : recipe.mInputs) if (input != null) {
                    ItemStack copy = input.copy();
                    copy.stackSize *= 4;
                    inventory.setInventorySlotContents(slot++, copy);
                }
            }
        }
        requested = 1;
        beginRound();
        return null;
    }

    private long inputCount(int parallel) {
        long count = 0;
        for (ItemStack input : recipe.mInputs) if (input != null) count += (long) input.stackSize * parallel;
        return count;
    }

    private long steamReplenished() {
        long total = 0;
        for (IGregTechTileEntity port : ports) total += TestLabSupply.replenished(port);
        return total;
    }

    private long countItems(boolean input) {
        long count = 0;
        for (IGregTechTileEntity port : ports) {
            if (input ? !(port.getMetaTileEntity() instanceof MTEHatchInputBus)
                : !(port.getMetaTileEntity() instanceof MTEHatchOutputBus)) continue;
            IInventory inventory = (IInventory) port;
            for (int slot = 0; slot < inventory.getSizeInventory(); slot++) {
                ItemStack item = inventory.getStackInSlot(slot);
                if (item != null) count += item.stackSize;
            }
        }
        return count;
    }

    private TestLabReport.Result result(boolean pass, String detail) {
        evidence.put("lastObservedParallel", observedParallel);
        evidence.put("lastRemainingInput", countItems(true));
        evidence.put("lastOutput", countItems(false));
        return new TestLabReport.Result(pass ? TestLabReport.Status.PASS : TestLabReport.Status.FAIL, detail, evidence);
    }
}
