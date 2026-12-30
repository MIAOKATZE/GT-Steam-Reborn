// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.miaokatze.gtsr.common.machine.MTESingularityFluidInputCompartment;
import com.miaokatze.gtsr.common.machine.MTESingularitySteamCompartment;
import com.miaokatze.gtsr.common.machine.MTESingularitySteamOutputCompartment;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.BlockCasings2;
import gregtech.common.blocks.BlockCasings3;
import gregtech.common.blocks.BlockCasings4;

/**
 * Verifies GTSR fluid handlers against EnderIO 2.10.56's relaxed
 * {@code AbstractLiquidConduit.canConnectToExternal} predicate
 * ({@code mte != null && (mte.getCapacity() > 0 || gte.isSteampowered())}).
 *
 * <p>
 * Distinguishes visual conduit connection, simulated fluid queries ({@code doFill=false}/{@code doDrain=false}
 * must not mutate state), and real directional transfer across allowed/disallowed faces, right/wrong steam grades,
 * non-steam fluids, empty/full tanks, draining, and controls ({@link MTESteamInputHatchGeneric},
 * {@link MTEWaterCacheNode}, {@link MTESingularityFluidInputCompartment}, {@link MTERemoteWorkerNode}).
 */
public final class EnderIOLiquidConduitCompatContracts {

    private static final ForgeDirection FRONT = ForgeDirection.NORTH;
    private static final ForgeDirection SIDE = ForgeDirection.SOUTH;
    private static final ForgeDirection[] REAL_FACES = { ForgeDirection.DOWN, ForgeDirection.UP, ForgeDirection.NORTH,
        ForgeDirection.SOUTH, ForgeDirection.WEST, ForgeDirection.EAST };

    private static int checks;

    private EnderIOLiquidConduitCompatContracts() {}

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(EnderIOLiquidConduitCompatContracts.class, args))
            return;
        java.lang.reflect.Method setup = com.miaokatze.gtsr.ContractSupport
            .method(com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts.class, "bootstrapGt");
        setup.invoke(null);
        if (GregTechAPI.sBlockCasings1 == null) {
            GregTechAPI.sBlockCasings1 = com.miaokatze.gtsr.ContractSupport.allocate(BlockCasings1.class);
        }
        if (GregTechAPI.sBlockCasings2 == null) {
            GregTechAPI.sBlockCasings2 = com.miaokatze.gtsr.ContractSupport.allocate(BlockCasings2.class);
        }
        if (GregTechAPI.sBlockCasings3 == null) {
            GregTechAPI.sBlockCasings3 = com.miaokatze.gtsr.ContractSupport.allocate(BlockCasings3.class);
        }
        if (GregTechAPI.sBlockCasings4 == null) {
            GregTechAPI.sBlockCasings4 = com.miaokatze.gtsr.ContractSupport.allocate(BlockCasings4.class);
        }
        Fluid steam = ensureFluid("steam");
        Fluid shSteam = ensureFluid("ic2superheatedsteam");
        Fluid scSteam = ensureFluid("supercriticalsteam");
        Fluid denseSteam = ensureFluid("densesteam");
        Fluid denseScSteam = ensureFluid("densesupercriticalsteam");
        Fluid distilled = ensureFluid("ic2distilledwater");
        Fluid water = ensureFluid("water");
        Fluid oil = ensureFluid("oil");
        if (Materials.Steam.mGas == null) Materials.Steam.mGas = steam;
        if (Materials.Water.mFluid == null) Materials.Water.mFluid = water;

        verifyPressureSteamInput(steam, shSteam, scSteam, denseSteam, water, oil);
        verifyHighPressureSteamInput(steam, scSteam, denseScSteam, water, oil);
        verifyOverpressureTurbineInput(steam, scSteam, denseScSteam, water, oil);
        verifyOutputAndCoolingHatches(steam, shSteam, scSteam, distilled, water, oil);
        verifySingularityCompartments(steam, water, oil);
        verifyFilteredCacheNodes(steam, scSteam, water, oil);
        verifyGenericSteamInputControl(steam, water, oil);
        verifyRemoteWorkerControl(steam, water);

        System.out.println(
            "PASS EnderIO 2.10.56 liquid conduit compatibility: " + checks + " checks; isolated BaseMetaTileEntity");
    }

    /** Exact predicate from EnderIO 2.10.56 AbstractLiquidConduit.canConnectToExternal. */
    private static boolean enderIoCanConnectToExternal(IGregTechTileEntity gte) {
        IMetaTileEntity mte = gte.getMetaTileEntity();
        return mte != null && (mte.getCapacity() > 0 || gte.isSteampowered());
    }

    private static BaseMetaTileEntity bind(MetaTileEntity mte) {
        BaseMetaTileEntity tile = new BaseMetaTileEntity();
        tile.mTickTimer = 10L;
        tile.setMetaTileEntity(mte);
        mte.setBaseMetaTileEntity(tile);
        try {
            Field facing = BaseMetaTileEntity.class.getDeclaredField("mFacing");
            facing.setAccessible(true);
            facing.set(tile, FRONT);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to set BaseMetaTileEntity.mFacing", e);
        }
        return tile;
    }

    private static Fluid ensureFluid(String name) {
        Fluid existing = FluidRegistry.getFluid(name);
        if (existing != null) return existing;
        Fluid created = new Fluid(name);
        FluidRegistry.registerFluid(created);
        return FluidRegistry.getFluid(name);
    }

    private static void verifyPressureSteamInput(Fluid steam, Fluid shSteam, Fluid scSteam, Fluid denseSteam,
        Fluid water, Fluid oil) {
        MTEHatchPressureSteamInput hatch = new MTEHatchPressureSteamInput("pressure_in", 1, new String[0], null);
        BaseMetaTileEntity tile = bind(hatch);
        check(enderIoCanConnectToExternal(tile), "pressure steam input visually connects to EnderIO conduit");

        int cap = hatch.getCapacity();
        check(cap > 0, "pressure steam input has positive capacity");

        // Wrong steam grades & non-steam rejected on both FRONT and SIDE
        for (ForgeDirection face : new ForgeDirection[] { FRONT, SIDE }) {
            for (Fluid bad : new Fluid[] { scSteam, denseSteam, water, oil }) {
                check(!tile.canFill(face, bad), "pressure input rejects canFill for " + bad.getName() + " on " + face);
                check(
                    tile.fill(face, new FluidStack(bad, 1000), false) == 0,
                    "pressure input simulate rejects " + bad.getName() + " on " + face);
                check(
                    tile.fill(face, new FluidStack(bad, 1000), true) == 0,
                    "pressure input real fill rejects " + bad.getName() + " on " + face);
            }
        }
        check(hatch.getFluidAmount() == 0, "rejected fluids leave pressure input empty");
        check(tile.drain(FRONT, 1000, false) == null, "empty pressure input simulate drain returns null");
        check(tile.drain(FRONT, 1000, true) == null, "empty pressure input real drain returns null");

        // Right steam: simulate does not mutate, real fill fills to capacity
        check(tile.canFill(FRONT, steam), "pressure input accepts canFill for steam on FRONT");
        check(tile.canFill(SIDE, steam), "pressure input inherits GT5u multi-face fluid input on SIDE");
        check(tile.canFill(FRONT, shSteam), "pressure input accepts canFill for superheated steam");
        check(tile.fill(FRONT, new FluidStack(steam, 1000), false) == 1000, "pressure input simulate reports 1000");
        check(hatch.getFluidAmount() == 0, "pressure input simulate=false does not mutate tank");
        check(tile.fill(FRONT, new FluidStack(steam, 1000), true) == 1000, "pressure input real fill accepts 1000");
        check(hatch.getFluidAmount() == 1000, "pressure input tank holds 1000 after real fill");

        // Tank info reflects current fill and capacity
        FluidTankInfo[] info = tile.getTankInfo(FRONT);
        check(
            info != null && info.length == 1 && info[0].capacity == cap && info[0].fluid.amount == 1000,
            "pressure input getTankInfo reports accurate fluid and capacity");

        // Fill to full and verify overflow rejection
        int remaining = cap - 1000;
        check(tile.fill(FRONT, new FluidStack(steam, remaining + 5000), false) == remaining, "simulate caps at full");
        check(hatch.getFluidAmount() == 1000, "simulate near-full does not mutate");
        check(tile.fill(FRONT, new FluidStack(steam, remaining + 5000), true) == remaining, "real fill caps at full");
        check(hatch.getFluidAmount() == cap, "tank is full");
        check(tile.fill(FRONT, new FluidStack(steam, 1000), true) == 0, "full tank rejects further fill");

        // GT5u MTEHatchInput allows draining stored fluid; simulate does not mutate
        check(tile.canDrain(FRONT, steam), "pressure input canDrain stored steam");
        FluidStack simDrain = tile.drain(FRONT, 500, false);
        check(simDrain != null && simDrain.amount == 500 && hatch.getFluidAmount() == cap, "sim drain no mutation");
        FluidStack realDrain = tile.drain(FRONT, 500, true);
        check(realDrain != null && realDrain.amount == 500 && hatch.getFluidAmount() == cap - 500, "real drain works");
    }

    private static void verifyHighPressureSteamInput(Fluid steam, Fluid scSteam, Fluid denseScSteam, Fluid water,
        Fluid oil) throws Exception {
        Constructor<MTEHatchHighPressureSteamInput> ctor = MTEHatchHighPressureSteamInput.class
            .getDeclaredConstructor(String.class, int.class, String[].class, ITexture[][][].class);
        ctor.setAccessible(true);
        MTEHatchHighPressureSteamInput hatch = ctor.newInstance("hp_in", 4, new String[0], null);
        BaseMetaTileEntity tile = bind(hatch);
        check(enderIoCanConnectToExternal(tile), "high-pressure input visually connects to EnderIO conduit");

        // Accepts all 6 steam grades including supercritical and dense supercritical
        check(tile.canFill(FRONT, steam), "hp input accepts steam");
        check(tile.canFill(FRONT, scSteam), "hp input accepts supercritical steam");
        check(tile.canFill(FRONT, denseScSteam), "hp input accepts dense supercritical steam");
        check(tile.canFill(SIDE, denseScSteam), "hp input accepts dense supercritical steam on SIDE");

        // Rejects non-steam
        for (Fluid bad : new Fluid[] { water, oil }) {
            check(!tile.canFill(FRONT, bad), "hp input rejects " + bad.getName());
            check(tile.fill(FRONT, new FluidStack(bad, 500), true) == 0, "hp input fill rejects " + bad.getName());
        }

        // Simulate then real fill
        check(tile.fill(FRONT, new FluidStack(denseScSteam, 2000), false) == 2000, "hp input simulate reports 2000");
        check(hatch.getFluidAmount() == 0, "hp input simulate does not mutate");
        check(tile.fill(FRONT, new FluidStack(denseScSteam, 2000), true) == 2000, "hp input real fill accepts 2000");
        check(hatch.getFluidAmount() == 2000, "hp input tank holds 2000");
        FluidStack sim = tile.drain(FRONT, 500, false);
        check(sim != null && sim.amount == 500 && hatch.getFluidAmount() == 2000, "hp input sim drain no mutation");
    }

    private static void verifyOverpressureTurbineInput(Fluid steam, Fluid scSteam, Fluid denseScSteam, Fluid water,
        Fluid oil) {
        MTEOverpressureTurbineInputHatch hatch = new MTEOverpressureTurbineInputHatch("op_in", 4, new String[0], null);
        BaseMetaTileEntity tile = bind(hatch);
        check(enderIoCanConnectToExternal(tile), "overpressure turbine input visually connects to EnderIO conduit");
        check(tile.canFill(FRONT, scSteam), "overpressure input accepts supercritical steam");
        check(tile.canFill(FRONT, denseScSteam), "overpressure input accepts dense supercritical steam");
        check(!tile.canFill(FRONT, water) && !tile.canFill(FRONT, oil), "overpressure input rejects non-steam");
        check(!tile.canFill(SIDE, water), "overpressure input rejects non-steam on SIDE");
        check(tile.fill(FRONT, new FluidStack(scSteam, 500), false) == 500, "overpressure simulate reports 500");
        check(hatch.getFluidAmount() == 0, "overpressure simulate does not mutate");
        check(tile.fill(FRONT, new FluidStack(scSteam, 500), true) == 500, "overpressure real fill accepts 500");
        check(hatch.getFluidAmount() == 500, "overpressure tank holds 500");
        FluidStack sim = tile.drain(FRONT, 200, false);
        check(sim != null && sim.amount == 200 && hatch.getFluidAmount() == 500, "overpressure sim drain no mutation");
    }

    private static void verifyOutputAndCoolingHatches(Fluid steam, Fluid shSteam, Fluid scSteam, Fluid distilled,
        Fluid water, Fluid oil) {
        // 1. MTESteamOutputHatch
        MTESteamOutputHatch out = new MTESteamOutputHatch("steam_out", 1, new String[0], null);
        BaseMetaTileEntity outTile = bind(out);
        check(enderIoCanConnectToExternal(outTile), "steam output hatch visually connects");
        for (ForgeDirection face : REAL_FACES) {
            check(!outTile.canFill(face, steam), "steam output rejects external canFill on " + face);
            check(outTile.fill(face, new FluidStack(steam, 1000), true) == 0, "steam output rejects fill on " + face);
            check(outTile.fill(face, new FluidStack(oil, 1000), true) == 0, "steam output rejects oil fill on " + face);
        }
        check(outTile.drain(FRONT, 500, true) == null, "empty steam output drains null");
        // Internal UNKNOWN fill works for steam and rejects non-steam
        check(outTile.fill(ForgeDirection.UNKNOWN, new FluidStack(oil, 500), true) == 0, "steam output rejects oil");
        check(outTile.fill(ForgeDirection.UNKNOWN, new FluidStack(steam, 1000), true) == 1000, "internal steam fill");
        check(outTile.canDrain(FRONT, steam), "steam output allows canDrain on FRONT");
        check(outTile.canDrain(SIDE, steam), "steam output inherits GT5u multi-face drain on SIDE");
        FluidStack sim = outTile.drain(FRONT, 400, false);
        check(sim != null && sim.amount == 400 && out.getFluidAmount() == 1000, "simulate drain does not mutate");
        FluidStack real = outTile.drain(FRONT, 400, true);
        check(real != null && real.amount == 400 && out.getFluidAmount() == 600, "real drain decrements tank");

        // 2. MTEPressureSteamOutputHatch
        MTEPressureSteamOutputHatch pOut = new MTEPressureSteamOutputHatch("p_out", 2, new String[0], null);
        BaseMetaTileEntity pTile = bind(pOut);
        check(enderIoCanConnectToExternal(pTile), "pressure steam output visually connects");
        check(pTile.fill(FRONT, new FluidStack(scSteam, 1000), true) == 0, "pressure output rejects external fill");
        check(pTile.fill(ForgeDirection.UNKNOWN, new FluidStack(shSteam, 800), true) == 800, "internal pressure fill");
        FluidStack pSim = pTile.drain(FRONT, 300, false);
        check(pSim != null && pSim.amount == 300 && pOut.getFluidAmount() == 800, "pressure output simulate drain");
        FluidStack pReal = pTile.drain(FRONT, 300, true);
        check(pReal != null && pReal.amount == 300 && pOut.getFluidAmount() == 500, "pressure output real drain");

        // 3. MTESteamCoolingHatch
        MTESteamCoolingHatch cool = new MTESteamCoolingHatch("cool_out", 1, new String[0], null);
        BaseMetaTileEntity cTile = bind(cool);
        check(enderIoCanConnectToExternal(cTile), "cooling hatch visually connects");
        check(cTile.fill(FRONT, new FluidStack(distilled, 500), true) == 0, "cooling hatch rejects external fill");
        check(cTile.fill(ForgeDirection.UNKNOWN, new FluidStack(water, 500), true) == 0, "cooling rejects plain water");
        check(cTile.fill(ForgeDirection.UNKNOWN, new FluidStack(distilled, 500), true) == 500, "cooling accepts dw");
        FluidStack cSim = cTile.drain(FRONT, 200, false);
        check(cSim != null && cSim.amount == 200 && cool.getFluidAmount() == 500, "cooling simulate drain");
        FluidStack cReal = cTile.drain(FRONT, 200, true);
        check(cReal != null && cReal.amount == 200 && cool.getFluidAmount() == 300, "cooling real drain");
    }

    private static void verifySingularityCompartments(Fluid steam, Fluid water, Fluid oil) {
        MTESingularitySteamCompartment sIn = new MTESingularitySteamCompartment("s_in", 4, new String[0], null);
        MTESingularityFluidInputCompartment fIn = new MTESingularityFluidInputCompartment(
            "f_in",
            4,
            new String[0],
            null);
        MTESingularitySteamOutputCompartment sOut = new MTESingularitySteamOutputCompartment(
            "s_out",
            4,
            new String[0],
            null);

        for (MetaTileEntity comp : new MetaTileEntity[] { sIn, fIn, sOut }) {
            BaseMetaTileEntity tile = bind(comp);
            check(enderIoCanConnectToExternal(tile), comp.mName + " visually connects (capacity > 0)");
            for (ForgeDirection face : REAL_FACES) {
                check(!tile.canFill(face, steam), comp.mName + " blocks external canFill on " + face);
                check(tile.fill(face, new FluidStack(steam, 1000), true) == 0, comp.mName + " blocks fill on " + face);
                check(tile.fill(face, new FluidStack(oil, 1000), true) == 0, comp.mName + " blocks oil on " + face);
                check(!tile.canDrain(face, steam), comp.mName + " blocks external canDrain on " + face);
                check(tile.drain(face, 1000, true) == null, comp.mName + " blocks drain on " + face);
            }
        }
        // Verify internal UNKNOWN access still works and fluid control accepts water/oil internally
        BaseMetaTileEntity sInTile = (BaseMetaTileEntity) sIn.getBaseMetaTileEntity();
        check(sInTile.fill(ForgeDirection.UNKNOWN, new FluidStack(oil, 100), true) == 0, "steam comp rejects oil");
        check(sInTile.fill(ForgeDirection.UNKNOWN, new FluidStack(steam, 100), true) == 100, "steam comp internal");
        BaseMetaTileEntity fInTile = (BaseMetaTileEntity) fIn.getBaseMetaTileEntity();
        check(fInTile.fill(ForgeDirection.UNKNOWN, new FluidStack(water, 100), true) == 100, "fluid comp control");
    }

    private static void verifyFilteredCacheNodes(Fluid steam, Fluid scSteam, Fluid water, Fluid oil) {
        // MTESteamCacheNode (extends MTEDigitalTankBase): FRONT is output-only by default, SIDE is allowed input
        MTESteamCacheNode sCache = new MTESteamCacheNode("s_cache", 1, new String[0], null);
        BaseMetaTileEntity sTile = bind(sCache);
        check(enderIoCanConnectToExternal(sTile), "steam cache visually connects");
        check(!sTile.canFill(FRONT, steam), "steam cache rejects canFill on disallowed FRONT (output) face");
        check(sTile.fill(FRONT, new FluidStack(steam, 1000), true) == 0, "steam cache rejects fill on FRONT face");
        check(sTile.canFill(SIDE, steam), "steam cache accepts steam on allowed SIDE face");
        check(!sTile.canFill(SIDE, scSteam), "steam cache rejects supercritical steam");
        check(!sTile.canFill(SIDE, water) && !sTile.canFill(SIDE, oil), "steam cache rejects non-steam");
        check(sTile.fill(SIDE, new FluidStack(scSteam, 500), true) == 0, "steam cache fill rejects wrong steam");
        check(sTile.fill(SIDE, new FluidStack(steam, 1000), false) == 1000, "steam cache simulate fill");
        check(sCache.getFluidAmount() == 0, "steam cache simulate does not mutate");
        check(sTile.fill(SIDE, new FluidStack(steam, 1000), true) == 1000, "steam cache real fill");
        FluidStack sDrained = sTile.drain(FRONT, 400, false);
        check(sDrained != null && sDrained.amount == 400 && sCache.getFluidAmount() == 1000, "steam cache sim drain");
        FluidStack sReal = sTile.drain(FRONT, 400, true);
        check(sReal != null && sReal.amount == 400 && sCache.getFluidAmount() == 600, "steam cache real drain");

        // MTEWaterCacheNode (control: allows other fluids; FRONT disallowed for input, SIDE allowed)
        MTEWaterCacheNode wCache = new MTEWaterCacheNode("w_cache", 1, new String[0], null);
        BaseMetaTileEntity wTile = bind(wCache);
        check(enderIoCanConnectToExternal(wTile), "water cache control visually connects");
        check(!wTile.canFill(FRONT, water), "water cache control rejects input on FRONT (output) face");
        check(wTile.canFill(SIDE, water) && wTile.canFill(SIDE, oil), "water cache control accepts arbitrary fluids");
        check(wTile.fill(SIDE, new FluidStack(oil, 750), false) == 750, "water cache simulate oil");
        check(wCache.getFluidAmount() == 0, "water cache simulate does not mutate");
        check(wTile.fill(SIDE, new FluidStack(oil, 750), true) == 750, "water cache real oil fill");
        FluidStack wReal = wTile.drain(FRONT, 250, true);
        check(wReal != null && wReal.amount == 250 && wCache.getFluidAmount() == 500, "water cache real drain");
    }

    private static void verifyGenericSteamInputControl(Fluid steam, Fluid water, Fluid oil) {
        MTESteamInputHatchGeneric gen = new MTESteamInputHatchGeneric("gen_in", 1, new String[0], null);
        BaseMetaTileEntity tile = bind(gen);
        check(enderIoCanConnectToExternal(tile), "generic input control visually connects");
        check(tile.canFill(FRONT, oil) && tile.canFill(FRONT, water), "generic input control accepts non-steam");
        check(tile.canFill(SIDE, oil), "generic input control inherits GT5u multi-face fluid input");
        check(tile.fill(FRONT, new FluidStack(oil, 600), false) == 600, "generic input simulate oil");
        check(gen.getFluidAmount() == 0, "generic input simulate does not mutate");
        check(tile.fill(FRONT, new FluidStack(oil, 600), true) == 600, "generic input real oil fill");
        check(gen.getFluidAmount() == 600, "generic input tank holds 600 oil");
        check(tile.fill(FRONT, new FluidStack(steam, 100), true) == 0, "generic input rejects mixing steam into oil");
    }

    private static void verifyRemoteWorkerControl(Fluid steam, Fluid water) {
        MTERemoteWorkerNode worker = new MTERemoteWorkerNode("worker_ctrl", 1) {

            @Override
            public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
                return null;
            }

            @Override
            public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side,
                ForgeDirection aFacing, int colorIndex, boolean aActive, boolean redstoneLevel) {
                return new ITexture[0];
            }

            @Override
            public String[] getDescription() {
                return new String[0];
            }

            @Override
            public void doWork(IGregTechTileEntity aBaseMetaTileEntity) {}

            @Override
            public String getNodeType() {
                return "test";
            }
        };
        BaseMetaTileEntity tile = bind(worker);
        check(!enderIoCanConnectToExternal(tile), "MTERemoteWorkerNode control must NOT connect to EnderIO conduit");
        for (ForgeDirection face : REAL_FACES) {
            check(!tile.canFill(face, steam) && !tile.canFill(face, water), "worker rejects canFill on " + face);
            check(tile.fill(face, new FluidStack(steam, 1000), true) == 0, "worker rejects fill on " + face);
            check(!tile.canDrain(face, steam), "worker rejects canDrain on " + face);
            check(tile.drain(face, 1000, true) == null, "worker rejects drain on " + face);
        }
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
