// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.gtsr.common.critical.CriticalConfiguration;
import com.miaokatze.gtsr.common.critical.CriticalEnergyRuntime;
import com.miaokatze.gtsr.common.critical.CriticalGTRecipes;
import com.miaokatze.gtsr.common.critical.CriticalGeometry;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.critical.CriticalRenderAnchors;
import com.miaokatze.gtsr.common.critical.CriticalRuntime;
import com.miaokatze.gtsr.common.critical.CriticalSolarIrradiation;
import com.miaokatze.gtsr.common.critical.CriticalSolarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalStructures;
import com.miaokatze.gtsr.common.critical.CriticalTier;
import com.miaokatze.gtsr.common.critical.CriticalWorldData;
import com.miaokatze.gtsr.common.critical.recipe.RecipeMatch;
import com.miaokatze.gtsr.common.debug.MachineDebugRegistry;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.mojang.authlib.GameProfile;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Mods;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTRecipe;
import gregtech.common.misc.WirelessNetworkManager;
import gregtech.common.misc.spaceprojects.SpaceProjectManager;
import gtnhintergalactic.config.IGConfig;

/** Live loom journal and real hatch IO. The task never writes formation, READY, or journal progress. */
public final class TestLabCriticalTask implements TestLabTask {

    private enum Phase {
        FROZEN,
        LOOM,
        TRACK,
        CONSTRUCT,
        WATCH,
        OBSTRUCT,
        RESTORE,
        PREPARE,
        RECHECK,
        RUN
    }

    private static final int PORT_RECHECK_TIMEOUT_TICKS = 2400;
    private static final String FROZEN_REASON = "维护冻结";

    private final String key;
    private final CriticalMachineKind kind;
    private final boolean loomOnly;
    private MTECriticalMachine machine;
    private CriticalMachineState state;
    private IGregTechTileEntity tile;
    private FakePlayer player;
    private TestLabStructure loom;
    private Phase phase;
    private List<CriticalGeometry.Voxel> tracked;
    private int trackingCursor, phaseStarted;
    private boolean sawBatch;
    private MTEHatchInput fluidInput;
    private MTEHatchOutput fluidOutput;
    private MTEHatchInputBus itemInput;
    private MTEHatchOutputBus itemOutput;
    private RecipeMatch expectedRecipe;
    private ItemStack[] initialItems;
    private FluidStack[] initialFluids;
    private FluidStack sourceFluid, targetFluid;
    private long suppliedFluid, consumedFluid, expectedFluid;
    private long initialEnergy;
    private BigInteger wirelessBefore, expectedWireless;
    private String production = "";
    private Map<String, Double> leasedSolarFactors;
    private String solarFactorKey;
    private boolean originalSolarFactorPresent;
    private Double originalSolarFactorEntry;
    private String solarEnvironment = "";
    private final List<MTEHatchInput> reactionInputs = new ArrayList<>();
    private final List<FluidStack> reactionStock = new ArrayList<>();
    private MTEHatchInput stellarFuel, isolatedDeuterium;
    private static final int STELLAR_LIMIT = 6144;
    private MTEHatchOutput stellarPlasma, ironPlasma;
    private GTRecipe fusionRecipe, ironRecipe;
    private final List<ItemStack> irradiationProducts = new ArrayList<>();
    private int chemicalFuelCount;
    private int foundationPhases, constructionStages, sustainTicks;
    private long watchRevision, watchRounds;
    private com.miaokatze.gtsr.common.critical.CriticalStructureMonitor monitor;
    private CriticalGeometry.Voxel testPort;
    private int adjacentX, adjacentY, adjacentZ;

    private void startWatch(WorldServer world) throws Exception {
        Field field = CriticalMachineState.class.getDeclaredField("structureMonitor");
        field.setAccessible(true);
        monitor = (com.miaokatze.gtsr.common.critical.CriticalStructureMonitor) field.get(state);
        watchRevision = state.portRevision();
        watchRounds = monitor.getCompletedRounds();
        testPort = state.getResourceHatchPorts()
            .stream()
            .filter(CriticalStructures::isOptionalWorkPort)
            .findFirst()
            .orElseThrow(IllegalStateException::new);
        for (ForgeDirection dir : ForgeDirection.VALID_DIRECTIONS) {
            adjacentX = tile.getXCoord() + dir.offsetX;
            adjacentY = tile.getYCoord() + dir.offsetY;
            adjacentZ = tile.getZCoord() + dir.offsetZ;
            if (!world.isAirBlock(adjacentX, adjacentY, adjacentZ)) continue;
            TestLabFixtures.track(world, adjacentX, adjacentY, adjacentZ);
            return;
        }
        throw new IllegalStateException("No adjacent test position");
    }

    private void perturb(WorldServer world, int tick) {
        switch (tick % 40) {
            case 1:
                world.setBlock(adjacentX, adjacentY, adjacentZ, net.minecraft.init.Blocks.stone);
                break;
            case 11:
            case 31:
                world.setBlockToAir(adjacentX, adjacentY, adjacentZ);
                break;
            case 21:
                TestLabFixtures.machine(
                    world,
                    adjacentX,
                    adjacentY,
                    adjacentZ,
                    ItemList.Hatch_Input_IV.get(1)
                        .getItemDamage());
                break;
            default:
                return;
        }
        gregtech.api.GregTechAPI.causeMachineUpdate(world, adjacentX, adjacentY, adjacentZ);
        ((gregtech.api.metatileentity.BaseMetaTileEntity) tile).onMachineBlockUpdate();
    }

    private long suppliedEnergy, lastStoredEnergy;

    public TestLabCriticalTask(String kind) {
        this.key = kind.toLowerCase(Locale.ROOT);
        loomOnly = "loom".equals(key);
        this.kind = loomOnly ? CriticalMachineKind.SUN : CriticalMachineKind.valueOf(key.toUpperCase(Locale.ROOT));
    }

    @Override
    public String id() {
        return "critical_" + key;
    }

    @Override
    public String displayName() {
        if (frozenCase()) return "临界" + key + "冻结配置与旧档施工拒绝";
        return "临界" + key + "真实织机与最小功能";
    }

    @Override
    public int timeoutTicks() {
        return 24000;
    }

    @Override
    public void start(WorldServer world, int x, int y, int z) throws Exception {
        if (!loomOnly && !implemented() && !frozenCase()) return;
        TestLabFixtures.attach(world);
        tile = TestLabFixtures.machine(world, x + 80, y + 4, z + 80, CriticalRuntime.getLoomMetaId());
        machine = (MTECriticalMachine) tile.getMetaTileEntity();
        state = machine.getCriticalState();
        player = FakePlayerFactory.get(world, new GameProfile(TestLabFixtures.OWNER, "[GTSR Test Lab]"));
        player.capabilities.isCreativeMode = true;
        player.isDead = false;
        // The fake is never added to playerEntities; permission checks still use its real proximity and UUID.
        player.setPosition(tile.getXCoord() + .5, tile.getYCoord() + .5, tile.getZCoord() - 2.5);
        if (frozenCase()) {
            phase = Phase.FROZEN;
            return;
        }
        if (!state.configure(player, CriticalTier.T3, kind, 8, 0, 0))
            throw new IllegalStateException("Test owner/configuration rejected");
        MachineDebugRegistry.Adapter debug = MachineDebugRegistry.findFamily("construction");
        if (debug == null || !debug.supports(machine) || !debug.canUse(machine, player))
            throw new IllegalStateException("Construction debug adapter unavailable to test owner");
        debug.apply(machine, player, new int[] { 1, 1, 1, 0 }, false);
        if (state.getConstructionDebugRequirements() != 3 || state.getConstructionDebugSpeed() != 0
            || !state.getConstructionDebugIgnoreEnergy())
            throw new IllegalStateException("Construction debug not applied");
        // The large legacy construction fixtures still need the internal accelerated clock.
        if (!state.applyConstructionDebug(player, 3, 3, true))
            throw new IllegalStateException("Test construction acceleration rejected");
        state.setEnabled(player, false);
        loom = new TestLabStructure(world, machine, CriticalRuntime.getLoomControllerStack());
        // Journal-generated blocks and controllers must also survive a server restart in the reset manifest.
        tracked = new ArrayList<>(CriticalStructures.voxels(state));
        tracked.addAll(CriticalGeometry.optionalWorkPorts(state));
        TestLabFixtures.track(
            world,
            CriticalRenderAnchors.getX(state),
            CriticalRenderAnchors.getY(state),
            CriticalRenderAnchors.getZ(state));
        phase = Phase.LOOM;
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) throws Exception {
        if (frozenCase()) return verifyFrozen();
        if (!loomOnly && !implemented())
            return result(TestLabReport.Status.UNSUPPORTED, "本真实施工测试尚无该种类的专用生产fixture，未施工；不代表生产后端未实现");
        switch (phase) {
            case LOOM:
                if (!loom.buildTick()) return null;
                if (!machine.forceLoomStructureCheck()) return result(TestLabReport.Status.FAIL, "手搭织机校验失败");
                phase = Phase.TRACK;
                return null;
            case TRACK:
                for (int budget = 0; budget < 256 && trackingCursor < tracked.size(); budget++, trackingCursor++) {
                    CriticalGeometry.Voxel v = tracked.get(trackingCursor);
                    TestLabFixtures.track(world, state.blockWorldX(v), state.blockWorldY(v.y), state.blockWorldZ(v));
                }
                if (trackingCursor < tracked.size()) return null;
                phase = Phase.CONSTRUCT;
                phaseStarted = elapsedTicks;
                return null;
            case CONSTRUCT:
                foundationPhases |= 1 << state.getFoundationPhase();
                constructionStages |= 1 << state.getStage();
                // FakePlayer is intentionally offline. Retry the public request while its normal chunk/clearance
                // windows settle, because the machine's automatic retry only searches online playerEntities.
                if (state.getState() == 0 && !state.startConstruction(player)) {
                    String reason = state.getStatus();
                    // Chunk windows and the sparse clearance scan are resumable. A concrete
                    // foreign block, denied permission, or overlapping region needs a report,
                    // not thousands of repeated scans that hide the original obstruction.
                    if (!reason.contains("等待") && !reason.startsWith("首次施工占位检查 "))
                        return result(TestLabReport.Status.FAIL, "正常施工请求受阻：" + reason);
                }
                if (state.getState() != 2 || !state.isStructureValidated()) {
                    if (elapsedTicks - phaseStarted > 18000) return result(TestLabReport.Status.FAIL, "正常施工未完成");
                    return null;
                }
                state.setEnabled(player, false);
                if (!pairedMain(world)) return result(TestLabReport.Status.FAIL, "自然施工未生成同账本的目标控制器");
                // A cured foundation survives fixture regeneration and is legitimately reusable.
                // Keep its observed phase mask as evidence; require all six new body/equipment stages.
                if ((constructionStages & 1008) != 1008) return result(TestLabReport.Status.FAIL, "未观察到六个主体设备阶段");
                startWatch(world);
                phaseStarted = elapsedTicks;
                phase = Phase.WATCH;
                return null;
            case WATCH:
                int watchTicks = elapsedTicks - phaseStarted;
                perturb(world, watchTicks);
                if (state.portRevision() != watchRevision || !state.isStructureValidated()
                    || monitor.getLastChecks() != 0
                    || monitor.getCompletedRounds() != watchRounds)
                    return result(TestLabReport.Status.FAIL, "相邻方块导致织机或主体复核 tick=" + watchTicks);
                if (watchTicks < (loomOnly ? 1200 : 80)) return null;
                if (loomOnly) {
                    world.setBlock(
                        state.blockWorldX(testPort),
                        state.blockWorldY(testPort.y),
                        state.blockWorldZ(testPort),
                        net.minecraft.init.Blocks.stone);
                    phase = Phase.OBSTRUCT;
                    phaseStarted = elapsedTicks;
                } else phase = Phase.PREPARE;
                return null;
            case OBSTRUCT:
                if (elapsedTicks - phaseStarted < 2) return null;
                if (state.isStructureValidated() || !state.hasKnownStructureDamage())
                    return result(TestLabReport.Status.FAIL, "未发现工作仓口堵塞");
                world.setBlockToAir(
                    state.blockWorldX(testPort),
                    state.blockWorldY(testPort.y),
                    state.blockWorldZ(testPort));
                phaseStarted = elapsedTicks;
                phase = Phase.RESTORE;
                return null;
            case RESTORE:
                if (elapsedTicks - phaseStarted < 2) return null;
                if (!state.isStructureValidated() || state.hasKnownStructureDamage()
                    || monitor.getCompletedRounds() != watchRounds)
                    return result(TestLabReport.Status.FAIL, "工作仓口未局部恢复");
                return result(TestLabReport.Status.PASS, "手搭、施工、配对、1200 tick 相邻更新零扫描、堵塞及局部恢复通过");
            case PREPARE:
                TestLabReport.Result prepared = prepare(world);
                if (prepared != null) return prepared;
                phase = Phase.RECHECK;
                phaseStarted = elapsedTicks;
                return null;
            case RECHECK:
                // The new ports must be verified before production.
                if (state.hasKnownStructureDamage()) return result(TestLabReport.Status.FAIL, "装仓后确认结构损坏");
                if (!state.isStructureValidated()) {
                    if (elapsedTicks - phaseStarted >= PORT_RECHECK_TIMEOUT_TICKS)
                        return result(TestLabReport.Status.FAIL, "装仓后整机结构复核超时");
                    return null;
                }
                if (monitor.getCompletedRounds() != watchRounds)
                    return result(TestLabReport.Status.FAIL, "读档或装仓后的复核次数异常");
                if (!state.setEnabled(player, true)) return result(TestLabReport.Status.FAIL, "结构复核后未能启用生产");
                production += " structureRecheckTicks=" + (elapsedTicks - phaseStarted);
                phase = Phase.RUN;
                phaseStarted = elapsedTicks;
                return null;
            case RUN:
                if (elapsedTicks - phaseStarted <= 80) perturb(world, elapsedTicks - phaseStarted);
                if (monitor.getCompletedRounds() != watchRounds) return result(TestLabReport.Status.FAIL, "装仓或生产触发全扫");
                if (!state.isStructureValidated()) return result(TestLabReport.Status.FAIL, "生产期真实结构失效");
                if (kind == CriticalMachineKind.SUN) {
                    if (state.runtimeSnapshot()
                        .stellar()
                        .getBoolean("sustainPaidThisTick")) sustainTicks++;
                    long stored = tile.getStoredEU();
                    suppliedEnergy += lastStoredEnergy - stored;
                    machine.setEUVar(state.energyCapacity());
                    lastStoredEnergy = tile.getStoredEU();
                }
                if (!sawBatch && state.getBatchProgress() > 0 && state.getBatchDuration() == 400) {
                    if (kind == CriticalMachineKind.SUN && !state.getBatchId()
                        .isEmpty()) {
                        // Change the next limit while both native reactions are already paid.
                        if (state.getStellarParallel() != STELLAR_LIMIT || !state.setStellarParallelLimit(player, 17)
                            || state.getStellarParallelLimit() != 17
                            || state.getStellarParallel() != STELLAR_LIMIT)
                            return result(TestLabReport.Status.FAIL, "已扣料聚变批次的并行数被改写");
                    } else if (kind == CriticalMachineKind.SOLAR && !state.setSolarProduct(player, 6))
                        return result(TestLabReport.Status.FAIL, "锅炉运行时不能切换下批产物");
                }
                sawBatch |= state.getBatchDuration() == 400 && state.getBatchProgress() > 0
                    && (kind != CriticalMachineKind.SUN || !state.getBatchId()
                        .isEmpty());
                if (kind == CriticalMachineKind.SUN && sawBatch
                    && state.getBatchId()
                        .isEmpty())
                    return verifyStellar();
                if (kind == CriticalMachineKind.BATTERY && sawBatch
                    && !state.runtimeSnapshot()
                        .energy()
                        .getBoolean("funded"))
                    return verifyChemical();
                if (expectedRecipe != null) {
                    if (sawBatch && state.getBatchId()
                        .isEmpty()) return verifyRecipe();
                } else if ((kind == CriticalMachineKind.SOLAR || kind == CriticalMachineKind.TURBINE) && sawBatch
                    && !state.runtimeSnapshot()
                        .energy()
                        .getBoolean("funded"))
                    return verifyFluids();
                if (elapsedTicks - phaseStarted > 1100) return result(TestLabReport.Status.FAIL, "最小生产批次未交付");
                return null;
            default:
                throw new IllegalStateException("Unknown test phase");
        }
    }

    private boolean pairedMain(WorldServer world) {
        TileEntity partner = world
            .getTileEntity(state.blockWorldX(56, 35), state.blockWorldY(4), state.blockWorldZ(56, 35));
        return partner instanceof IGregTechTileEntity
            && ((IGregTechTileEntity) partner).getMetaTileEntity() instanceof MTECriticalMachine
            && ((MTECriticalMachine) ((IGregTechTileEntity) partner).getMetaTileEntity()).getPresetKind() == kind
            && ((MTECriticalMachine) ((IGregTechTileEntity) partner).getMetaTileEntity()).getCriticalState() == state;
    }

    private boolean implemented() {
        return kind == CriticalMachineKind.SOLAR || kind == CriticalMachineKind.TURBINE
            || kind == CriticalMachineKind.BATTERY
            || kind == CriticalMachineKind.SUN;
    }

    private boolean frozenCase() {
        return !loomOnly && (kind == CriticalMachineKind.PROCESSING || kind == CriticalMachineKind.ENTANGLER
            || kind == CriticalMachineKind.DIMENSION
            || kind == CriticalMachineKind.ASSEMBLY
            || kind == CriticalMachineKind.ACCELERATOR);
    }

    private TestLabReport.Result verifyFrozen() {
        if (kind.isReleased() || phase != Phase.FROZEN || machine.getCriticalState() != state)
            return result(TestLabReport.Status.FAIL, "freeze contract or live controller changed");
        // A positive control on the same loom rules out an absent player, invalid owner or obsolete layout.
        if (!state.configure(player, CriticalTier.T3, CriticalMachineKind.SOLAR, 8, 0, 0))
            return result(TestLabReport.Status.FAIL, "released control configuration rejected");
        NBTTagCompound control = new NBTTagCompound();
        state.writeToNBT(control);
        try {
            if (state.getStatus()
                .contains(FROZEN_REASON) || state.configure(player, CriticalTier.T3, kind, 8, 0, 0)
                || state.getConfiguration().kind != CriticalMachineKind.SOLAR
                || !state.getStatus()
                    .contains(FROZEN_REASON))
                return result(TestLabReport.Status.FAIL, "frozen configuration was not rejected atomically");
            NBTTagCompound saved = (NBTTagCompound) control.copy();
            saved.setTag("config", new CriticalConfiguration(CriticalTier.T3, kind, 8, 0, 0).write());
            state.readFromNBT(saved);
            if (state.getConfiguration().kind != kind || state.getStatus()
                .contains(FROZEN_REASON)
                || state.startConstruction(player)
                || !state.getStatus()
                    .contains(FROZEN_REASON)
                || state.getState() != 0
                || !state.canRemove()
                || state.getConstructionPlaced() != 0
                || !state.getJobId()
                    .isEmpty()
                || !state.getBatchId()
                    .isEmpty())
                return result(
                    TestLabReport.Status.FAIL,
                    "frozen legacy configuration not retained or construction started");
        } finally {
            state.readFromNBT(control);
        }
        if (state.getConfiguration().kind != CriticalMachineKind.SOLAR || state.getState() != 0)
            return result(TestLabReport.Status.FAIL, "control configuration was not restored");
        return result(
            TestLabReport.Status.PASS,
            "scope=frozen_guard control=accepted configure=rejected legacy=retained construction=rejected production=NOT_APPLICABLE");
    }

    static final class SolarBatch {

        static final int MODE = 5;
        static final CriticalSolarPolicy.Entry COOLANT = CriticalSolarPolicy.COOLANTS.get(0);
        static final CriticalSolarPolicy.Entry EXCITER = CriticalSolarPolicy.EXCITERS.get(0);
        final long output, water;
        final int coolant, exciter;

        SolarBatch(long stock, double factor) {
            BigInteger heat = CriticalSolarPolicy
                .batchWaterHalfHeat(BigInteger.valueOf(stock), factor, COOLANT, EXCITER, MODE);
            output = CriticalSolarPolicy.steamLitres(heat, MODE)
                .longValueExact();
            water = CriticalSolarPolicy.batchWaterLitres(heat, MODE)
                .longValueExact();
            BigInteger work = heat.multiply(BigInteger.TEN);
            coolant = CriticalSolarPolicy.costLitres(COOLANT, work)
                .intValueExact();
            exciter = CriticalSolarPolicy.costLitres(EXCITER, work)
                .intValueExact();
        }
    }

    private TestLabReport.Result prepare(WorldServer world) throws Exception {
        if (kind == CriticalMachineKind.BATTERY) return prepareChemical();
        if (kind == CriticalMachineKind.SUN) return prepareStellar();
        if (kind == CriticalMachineKind.PROCESSING || kind == CriticalMachineKind.ASSEMBLY) {
            itemInput = (MTEHatchInputBus) install(ItemList.Hatch_Input_Bus_IV).getMetaTileEntity();
            itemOutput = (MTEHatchOutputBus) install(ItemList.Hatch_Output_Bus_IV).getMetaTileEntity();
            install(ItemList.Hatch_Energy_IV);
            machine.forceLoomStructureCheck();
            return prepareRecipe();
        }
        fluidInput = (MTEHatchInput) install(ItemList.Hatch_Input_IV).getMetaTileEntity();
        fluidOutput = (MTEHatchOutput) install(ItemList.Hatch_Output_IV).getMetaTileEntity();
        MTEHatchInput solarCoolant = null, solarExciter = null;
        if (kind == CriticalMachineKind.SOLAR) {
            // ZPM is the first single hatch that can pay 800,000 L in one 400-tick batch.
            solarCoolant = (MTEHatchInput) install(ItemList.Hatch_Input_ZPM).getMetaTileEntity();
            solarExciter = (MTEHatchInput) install(ItemList.Hatch_Input_ZPM).getMetaTileEntity();
            itemOutput = (MTEHatchOutputBus) install(ItemList.Hatch_Output_Bus_IV).getMetaTileEntity();
            for (GTRecipe reaction : CriticalSolarIrradiation.recipes()) {
                for (FluidStack fluid : reaction.mFluidInputs) if (CriticalSolarIrradiation.heatable(fluid))
                    return result(TestLabReport.Status.FAIL, "加热工质被登记为辐照原料");
                if (irradiationProducts.size() == 2 || reaction.mInputs.length != 1
                    || reaction.mOutputs.length != 1
                    || reaction.mFluidInputs.length > 0
                    || reaction.mFluidOutputs.length > 0) continue;
                MTEHatchInputBus bus = (MTEHatchInputBus) install(ItemList.Hatch_Input_Bus_IV).getMetaTileEntity();
                ItemStack source = reaction.mInputs[0].copy();
                source.stackSize = irradiationProducts.isEmpty() ? 3 : 5;
                bus.setInventorySlotContents(bus.getCircuitSlot() == 0 ? 1 : 0, source);
                ItemStack product = reaction.mOutputs[0].copy();
                product.stackSize *= source.stackSize;
                irradiationProducts.add(product);
            }
            if (irradiationProducts.size() != 2) return result(TestLabReport.Status.BLOCKED, "缺少两种已注册的辐照原料");
        }
        machine.forceLoomStructureCheck();
        sourceFluid = kind == CriticalMachineKind.SOLAR ? GTModHandler.getDistilledWater(100)
            : GTModHandler.getSteam(1600);
        targetFluid = kind == CriticalMachineKind.SOLAR ? CriticalEnergyRuntime.steam(SolarBatch.MODE)
            : GTModHandler.getDistilledWater(1);
        if (sourceFluid == null || targetFluid == null) return result(TestLabReport.Status.BLOCKED, "所需GT流体未注册");
        suppliedFluid = fluidInput.fill(ForgeDirection.UNKNOWN, sourceFluid.copy(), true);
        if (suppliedFluid != sourceFluid.amount) return result(TestLabReport.Status.FAIL, "真实输入仓拒绝最小流体");
        if (kind == CriticalMachineKind.SOLAR) {
            leaseSolarFactor(world);
            SolarBatch batch = new SolarBatch(suppliedFluid, CriticalEnergyRuntime.dimensionFactor(world));
            expectedFluid = batch.output;
            consumedFluid = batch.water;
            if (consumedFluid <= 0 || consumedFluid > suppliedFluid)
                return result(TestLabReport.Status.BLOCKED, "最小锅炉样例不能完整支付工作流体");
            FluidStack coolantInput = CriticalEnergyRuntime.solarCoolant(SolarBatch.COOLANT)
                .copy();
            coolantInput.amount = batch.coolant;
            FluidStack exciterInput = CriticalEnergyRuntime.solarExciter(SolarBatch.EXCITER)
                .copy();
            exciterInput.amount = batch.exciter;
            if (solarCoolant.fill(ForgeDirection.UNKNOWN, coolantInput.copy(), true) != coolantInput.amount
                || solarExciter.fill(ForgeDirection.UNKNOWN, exciterInput.copy(), true) != exciterInput.amount)
                return result(TestLabReport.Status.FAIL, "真实输入仓拒绝冷却剂或激活剂");
            reactionInputs.add(solarCoolant);
            reactionStock.add(coolantInput);
            reactionInputs.add(solarExciter);
            reactionStock.add(exciterInput);
            if (state.setSolarProduct(player, -1) || state.setSolarProduct(player, 8))
                return result(TestLabReport.Status.FAIL, "锅炉接受了越界产物");
            for (int product = 0; product <= 7; product++)
                if (!state.setSolarProduct(player, product) || state.getSolarProduct() != product)
                    return result(TestLabReport.Status.FAIL, "锅炉无法选择产物 " + product);
            if (!state.setSolarProduct(player, SolarBatch.MODE)) return result(TestLabReport.Status.FAIL, "锅炉无法设置目标蒸汽");
            NBTTagCompound fixture = new NBTTagCompound();
            state.writeToNBT(fixture);
            state.readFromNBT(fixture);
            if (state.getSolarProduct() != SolarBatch.MODE) return result(TestLabReport.Status.FAIL, "读档后锅炉产物设置丢失");
            // A persisted journal must prove the entire layout once. No other phase may do so.
            if (state.isStructureValidated()) throw new IllegalStateException("Unverified reload was trusted");
            watchRounds++;
        } else {
            // Refuse even a test UUID that somebody has explicitly joined to a different team.
            if (!TestLabFixtures.OWNER.equals(SpaceProjectManager.getLeader(TestLabFixtures.OWNER)))
                return result(TestLabReport.Status.BLOCKED, "测试UUID已加入其他无线团队，拒绝触碰其账户");
            prepareWireless();
            expectedWireless = BigInteger.valueOf(suppliedFluid)
                .divide(BigInteger.valueOf(2));
            consumedFluid = suppliedFluid;
            expectedFluid = suppliedFluid / 160;
        }
        production = "source=" + sourceFluid.getFluid()
            .getName()
            + " supplied="
            + suppliedFluid
            + " expectedConsumed="
            + consumedFluid
            + " target="
            + targetFluid.getFluid()
                .getName()
            + " expectedOutput="
            + expectedFluid;
        return null;
    }

    private void prepareWireless() {
        if (!TestLabFixtures.OWNER.equals(SpaceProjectManager.getLeader(TestLabFixtures.OWNER)))
            throw new IllegalStateException("测试UUID已加入其他无线团队");
        WirelessNetworkManager.strongCheckOrAddUser(TestLabFixtures.OWNER);
        wirelessBefore = WirelessNetworkManager.getUserEU(TestLabFixtures.OWNER);
    }

    static BigInteger wirelessRollback(BigInteger before, BigInteger current, BigInteger expected) {
        if (current.equals(before)) return BigInteger.ZERO;
        if (expected == null || expected.signum() <= 0 || !current.equals(before.add(expected)))
            throw new IllegalStateException("Unexpected wireless balance, refusing to debit");
        return expected.negate();
    }

    private void restoreWireless() {
        if (wirelessBefore == null) return;
        UUID owner = TestLabFixtures.OWNER;
        if (!owner.equals(SpaceProjectManager.getLeader(owner)))
            throw new IllegalStateException("Wireless fixture team changed");
        BigInteger current = WirelessNetworkManager.getUserEU(owner);
        BigInteger rollback = wirelessRollback(wirelessBefore, current, expectedWireless);
        if (rollback.signum() != 0) {
            if (!WirelessNetworkManager.addEUToGlobalEnergyMap(owner, rollback)
                || !wirelessBefore.equals(WirelessNetworkManager.getUserEU(owner)))
                throw new IllegalStateException("Wireless fixture rollback failed");
        }
        wirelessBefore = null;
        production += " wirelessRestored=true";
    }

    private TestLabReport.Result prepareChemical() throws Exception {
        for (int slot = 0; slot < CriticalChemicalBlends.SLOTS; slot++) {
            if (CriticalChemicalBlends.evaluate(CriticalChemicalBlends.defaults(slot)) == null)
                return result(TestLabReport.Status.FAIL, "化学预设缺少原生流体或热值 " + slot);
        }
        if (!CriticalChemicalBlends.pairsWith("phenol", "creosote")
            || !CriticalChemicalBlends.pairsWith("methane", "gas_natural_gas"))
            return result(TestLabReport.Status.FAIL, "原生燃料搭配词条缺失");
        // Two fuel pairs, short mead and a fictional additive. Each auxiliary has surplus stock.
        CriticalChemicalBlends.Recipe recipe = new CriticalChemicalBlends.Recipe(
            new String[] { "methane", "gas_natural_gas", "phenol", "creosote", "short.mead" },
            new int[] { 7, 11, 4, 35, 70 },
            "oxygen",
            42,
            9,
            "cryotheum",
            3);
        CriticalChemicalBlends.Result estimate = CriticalChemicalBlends.evaluate(recipe);
        if (estimate == null || !CriticalChemicalBlends.save(state, 0, recipe))
            return result(TestLabReport.Status.FAIL, "自定义搭配不可用");
        String[] inputs = recipe.inputs();
        chemicalFuelCount = recipe.fuels.length;
        BigInteger heat = BigInteger.ZERO;
        for (int i = 0; i < inputs.length; i++) {
            int litres = estimate.ratio[i];
            if (i < chemicalFuelCount) heat = heat.add(
                CriticalChemicalBlends.price(inputs[i])
                    .multiply(BigInteger.valueOf(litres)));
            else litres += 3;
            FluidStack stock = FluidRegistry.getFluidStack(inputs[i], litres);
            MTEHatchInput hatch = (MTEHatchInput) install(ItemList.Hatch_Input_IV).getMetaTileEntity();
            if (hatch.fill(ForgeDirection.UNKNOWN, stock.copy(), true) != litres)
                return result(TestLabReport.Status.FAIL, "化学测试仓拒绝流体 " + inputs[i]);
            reactionInputs.add(hatch);
            reactionStock.add(stock);
        }
        machine.forceLoomStructureCheck();
        prepareWireless();
        expectedWireless = estimate.generatedEU(heat);
        List<String> fuels = CriticalChemicalBlends.fuels();
        List<String> withoutTraits = new ArrayList<>();
        for (String id : fuels) if (CriticalChemicalBlends.trait(id) == null) withoutTraits.add(id);
        production = String.format(
            Locale.ROOT,
            "fuels=%d withoutTraits=%s oxidizers=%d specials=%d pairs=2 mead=true special=cryotheum multiplier=%.4f expectedEU=%s",
            fuels.size(),
            withoutTraits,
            CriticalChemicalBlends.oxidizers()
                .size(),
            CriticalChemicalBlends.specials()
                .size(),
            estimate.score,
            expectedWireless);
        return null;
    }

    private TestLabReport.Result verifyChemical() {
        state.setEnabled(player, false);
        for (int i = 0; i < reactionInputs.size(); i++) {
            int expected = i < chemicalFuelCount ? 0 : 3;
            if (amount(
                reactionInputs.get(i)
                    .getTankInfo(ForgeDirection.UNKNOWN),
                reactionStock.get(i)) != expected) return result(TestLabReport.Status.FAIL, "化学燃料或辅料扣除量不符 " + i);
        }
        BigInteger delta = WirelessNetworkManager.getUserEU(TestLabFixtures.OWNER)
            .subtract(wirelessBefore);
        if (!delta.equals(expectedWireless)) return result(TestLabReport.Status.FAIL, "化学无线增量不符 actual=" + delta);
        return result(TestLabReport.Status.PASS, "蜂蜜酒与两组燃料搭配实扣、三种辅料各余 3 L、400 tick 无线发电通过");
    }

    private TestLabReport.Result prepareStellar() throws Exception {
        FluidStack helium3 = Materials.Helium3.getGas(1);
        FluidStack plasma = Materials.Helium.getPlasma(1);
        for (GTRecipe candidate : RecipeMaps.fusionRecipes.getAllRecipes()) {
            if (!CriticalGTRecipes.supportedFusion(candidate) || candidate.mFluidInputs.length != 2
                || candidate.mFluidOutputs.length != 1
                || !deterministic(candidate)) continue;
            // #213: the earlier helium recipe must not see the nitrogen group's deuterium.
            if (Materials.Nitrogen.getPlasma(1)
                .isFluidEqual(candidate.mFluidOutputs[0])
                && candidate.isRecipeInputEqual(
                    false,
                    new FluidStack[] { Materials.Beryllium.getMolten(16), Materials.Deuterium.getGas(375) },
                    new ItemStack[0]))
                fusionRecipe = candidate;
            if (Materials.Iron.getPlasma(1)
                .isFluidEqual(candidate.mFluidOutputs[0])
                && candidate.isRecipeInputEqual(
                    false,
                    new FluidStack[] { Materials.Silicon.getMolten(16), Materials.Magnesium.getMolten(16) },
                    new ItemStack[0]))
                ironRecipe = candidate;
        }
        if (fusionRecipe == null || ironRecipe == null) return result(TestLabReport.Status.BLOCKED, "未找到原生氮和铁等离子体聚变配方");
        if (state.getStellarParallelLimit() != CriticalStellarPolicy.MAX_PARALLEL
            || state.setStellarParallelLimit(player, 0)
            || state.setStellarParallelLimit(player, 65_537)
            || !state.setStellarParallelLimit(player, STELLAR_LIMIT))
            return result(TestLabReport.Status.FAIL, "聚变并行上限校验失败");
        // Put an insufficient amount first, so a global funding pass would debit the wrong hatch.
        isolatedDeuterium = (MTEHatchInput) install(ItemList.Hatch_Input_MAX).getMetaTileEntity();
        isolatedDeuterium.getBaseMetaTileEntity()
            .setColorization((byte) 0);
        if (isolatedDeuterium.fill(ForgeDirection.UNKNOWN, Materials.Deuterium.getGas(1), true) != 1)
            return result(TestLabReport.Status.FAIL, "隔离仓拒绝氘");
        // Supply one spare set per reaction to prove that a single shared limit controls both colours.
        for (GTRecipe reaction : new GTRecipe[] { fusionRecipe, ironRecipe }) {
            for (FluidStack source : reaction.mFluidInputs) {
                MTEHatchInput hatch = (MTEHatchInput) install(ItemList.Hatch_Input_MAX).getMetaTileEntity();
                hatch.getBaseMetaTileEntity()
                    .setColorization((byte) (reaction == fusionRecipe ? 15 : 14));
                FluidStack stock = source.copy();
                stock.amount = Math.multiplyExact(source.amount, STELLAR_LIMIT / 2 + 1);
                if (hatch.fill(ForgeDirection.UNKNOWN, stock.copy(), true) != stock.amount)
                    return result(TestLabReport.Status.FAIL, "聚变测试仓拒绝原料");
                reactionInputs.add(hatch);
                reactionStock.add(source.copy());
            }
        }
        stellarFuel = (MTEHatchInput) install(ItemList.Hatch_Input_MAX).getMetaTileEntity();
        stellarFuel.getBaseMetaTileEntity()
            .setColorization((byte) 0);
        helium3.amount = (int) CriticalStellarPolicy.IGNITION_HELIUM3_L + 100_000;
        if (stellarFuel.fill(ForgeDirection.UNKNOWN, helium3, true) != helium3.amount)
            return result(TestLabReport.Status.FAIL, "点火氦三不能完整装入真实输入仓");
        fluidOutput = (MTEHatchOutput) install(ItemList.Hatch_Output_MAX).getMetaTileEntity();
        stellarPlasma = (MTEHatchOutput) install(ItemList.Hatch_Output_MAX).getMetaTileEntity();
        ironPlasma = (MTEHatchOutput) install(ItemList.Hatch_Output_MAX).getMetaTileEntity();
        // Bind each native output tank to one real output; no output is inserted by the fixture.
        fluidOutput.setLockedFluid(fusionRecipe.mFluidOutputs[0].getFluid());
        fluidOutput.lockFluid(true);
        stellarPlasma.setLockedFluid(plasma.getFluid());
        stellarPlasma.lockFluid(true);
        ironPlasma.setLockedFluid(ironRecipe.mFluidOutputs[0].getFluid());
        ironPlasma.lockFluid(true);
        machine.forceLoomStructureCheck();
        NBTTagCompound fixture = new NBTTagCompound();
        state.writeToNBT(fixture);
        state.readFromNBT(fixture);
        if (state.getStellarParallelLimit() != STELLAR_LIMIT || state.isStructureValidated())
            return result(TestLabReport.Status.FAIL, "聚变读档未保留上限或跳过了结构复核");
        watchRounds++;
        machine.setEUVar(state.energyCapacity());
        lastStoredEnergy = tile.getStoredEU();
        production = "nativeFusion=" + fusionRecipe.mFluidInputs[0].getFluid()
            .getName()
            + "+"
            + fusionRecipe.mFluidInputs[1].getFluid()
                .getName()
            + " nativeTicks="
            + fusionRecipe.mDuration
            + " ironTicks="
            + ironRecipe.mDuration
            + " sharedParallel="
            + STELLAR_LIMIT;
        return null;
    }

    private TestLabReport.Result verifyStellar() {
        if (!state.shutdownStellar(player)) return result(TestLabReport.Status.FAIL, "人工恒星正常停机被拒绝");
        if (state.getStellarParallel() != 0 || state.getStellarParallelLimit() != 17)
            return result(TestLabReport.Status.FAIL, "聚变结束后当前并行或下批上限不符");
        int count = STELLAR_LIMIT / 2;
        long raw = CriticalStellarPolicy.runEuPerTick(fusionRecipe.mEUt, fusionRecipe.mDuration, count)
            + CriticalStellarPolicy.runEuPerTick(ironRecipe.mEUt, ironRecipe.mDuration, count);
        long perTick = CriticalStellarPolicy.discountedEuPerTick(raw, STELLAR_LIMIT);
        long expectedEu = CriticalStellarPolicy.IGNITION_EU + sustainTicks * CriticalStellarPolicy.SUSTAIN_EUT
            + 400 * perTick;
        if (suppliedEnergy != expectedEu) return result(
            TestLabReport.Status.FAIL,
            "点火/维持/聚变真实EU差额不符 actual=" + suppliedEnergy + " expected=" + expectedEu);
        for (int i = 0; i < reactionInputs.size(); i++) if (amount(
            reactionInputs.get(i)
                .getTankInfo(ForgeDirection.UNKNOWN),
            reactionStock.get(i)) != reactionStock.get(i).amount)
            return result(TestLabReport.Status.FAIL, "共享并行或分仓聚变输入扣料不符");
        if (amount(isolatedDeuterium.getTankInfo(ForgeDirection.UNKNOWN), Materials.Deuterium.getGas(1)) != 1)
            return result(TestLabReport.Status.FAIL, "聚变扣走了异色仓里的氘");
        FluidStack product = fusionRecipe.mFluidOutputs[0];
        FluidStack iron = ironRecipe.mFluidOutputs[0];
        if (amount(fluidOutput.getTankInfo(ForgeDirection.UNKNOWN), product) != (long) count * product.amount
            || amount(ironPlasma.getTankInfo(ForgeDirection.UNKNOWN), iron) != (long) count * iron.amount)
            return result(TestLabReport.Status.FAIL, "两种聚变产物未按共享并行交付");
        long fuel = CriticalStellarPolicy.IGNITION_HELIUM3_L
            + sustainTicks * CriticalStellarPolicy.SUSTAIN_HELIUM3_L_PER_TICK;
        if (amount(stellarFuel.getTankInfo(ForgeDirection.UNKNOWN), Materials.Helium3.getGas(1))
            != CriticalStellarPolicy.IGNITION_HELIUM3_L + 100_000 - fuel)
            return result(TestLabReport.Status.FAIL, "点火/维持氦三扣料不符");
        if (amount(stellarPlasma.getTankInfo(ForgeDirection.UNKNOWN), Materials.Helium.getPlasma(1)) != fuel / 2)
            return result(TestLabReport.Status.FAIL, "额外氦等离子体交付不符");
        return result(
            TestLabReport.Status.PASS,
            "真实400tick点火→维持→双配方聚变、EU/氦三扣除与三种产物通过；EU=" + suppliedEnergy
                + " sustainTicks="
                + sustainTicks
                + "; "
                + production);
    }

    /**
     * The native default is zero for unknown dimensions. Lease only this lab's lookup key; never
     * change the default, the persisted config, another dimension, or the production resolver.
     */
    @SuppressWarnings("unchecked")
    private void leaseSolarFactor(WorldServer world) throws ReflectiveOperationException {
        TestLabFixtures.attach(world);
        double original = CriticalEnergyRuntime.dimensionFactor(world);
        if (!Mods.GalacticraftCore.isModLoaded()) {
            solarEnvironment = "solarFactor original=" + original + " test=" + original + " lease=not_required";
            return;
        }
        solarFactorKey = String.valueOf(world.provider.dimensionId);
        // getPowerFactor lazily initializes its private cache. There is no public per-key setter in
        // GT183/205 IGConfig; retain this map identity and restore exactly the one borrowed key.
        IGConfig.dysonSwarm.getPowerFactor(solarFactorKey);
        Field cache = IGConfig.dysonSwarm.getClass()
            .getDeclaredField("cachedPowerFactors");
        cache.setAccessible(true);
        leasedSolarFactors = (Map<String, Double>) cache.get(IGConfig.dysonSwarm);
        originalSolarFactorPresent = leasedSolarFactors.containsKey(solarFactorKey);
        originalSolarFactorEntry = leasedSolarFactors.get(solarFactorKey);
        leasedSolarFactors.put(solarFactorKey, 1D);
        double actual = CriticalEnergyRuntime.dimensionFactor(world);
        solarEnvironment = "solarFactor original=" + original
            + " test="
            + actual
            + " scope=lab_dimension_key:"
            + solarFactorKey
            + " restore=on_task_stop";
        if (actual != 1D) throw new IllegalStateException("Native solar resolver did not observe the lab factor lease");
    }

    private void restoreSolarFactor() {
        if (leasedSolarFactors == null) return;
        if (originalSolarFactorPresent) leasedSolarFactors.put(solarFactorKey, originalSolarFactorEntry);
        else leasedSolarFactors.remove(solarFactorKey);
        leasedSolarFactors = null;
        solarEnvironment += " restored=true";
    }

    private IGregTechTileEntity install(ItemList item) throws Exception {
        // After commissioning, the manual loom is fabrication-only. Production reads the canonical
        // main controller's optional chamber row, so never put recipe stock in a loom hatch.
        WorldServer world = (WorldServer) tile.getWorld();
        for (CriticalGeometry.Voxel port : state.getResourceHatchPorts()) {
            int x = state.blockWorldX(port), y = state.blockWorldY(port.y), z = state.blockWorldZ(port);
            if (!CriticalStructures.isOptionalWorkPort(port) || !world.isAirBlock(x, y, z)) continue;
            IGregTechTileEntity hatch = TestLabFixtures.machine(
                world,
                x,
                y,
                z,
                item.get(1)
                    .getItemDamage());
            if (!state.isStandardHatch(port))
                throw new IllegalStateException("Canonical work port rejected " + item.name());
            return hatch;
        }
        throw new IllegalStateException("No empty canonical work port accepts " + item.name());
    }

    private TestLabReport.Result prepareRecipe() {
        RecipeMap<?> map = kind == CriticalMachineKind.ASSEMBLY ? RecipeMaps.assemblerRecipes
            : RecipeMaps.maceratorRecipes;
        if (!state.selectProcessingMode(player, map.unlocalizedName))
            return result(TestLabReport.Status.BLOCKED, "真实RecipeMap模式不可选：" + map.unlocalizedName);
        GTRecipe selected = null;
        // Deliberately bounded discovery over registered native recipes; no synthetic recipe is registered.
        int inspected = 0;
        for (GTRecipe candidate : map.getAllRecipes()) {
            if (++inspected > 20000) break;
            if (minimalRecipe(candidate)) {
                selected = candidate;
                break;
            }
        }
        if (selected == null)
            return result(TestLabReport.Status.BLOCKED, "原生RecipeMap没有确定性、无流体的最小配方：" + map.unlocalizedName);
        int slot = 0;
        for (ItemStack input : selected.mInputs) if (input != null) {
            while (slot == itemInput.getCircuitSlot()) slot++;
            ItemStack stock = input.copy();
            stock.stackSize = Math.max(1, stock.stackSize);
            itemInput.setInventorySlotContents(slot++, stock);
        }
        initialItems = machine.criticalRecipeItemsSnapshot();
        initialFluids = machine.criticalPhysicalFluidsSnapshot();
        // Seed only this test controller's actual EU buffer; construction ignoreEnergy never bypasses recipe EU.
        machine.setEUVar(10_000_000L);
        initialEnergy = tile.getStoredEU();
        expectedRecipe = CriticalGTRecipes.match(state, machine);
        if (expectedRecipe == null || expectedRecipe.itemOutputs.length == 0 || expectedRecipe.durationTicks != 400)
            return result(TestLabReport.Status.FAIL, "真实仓口原生配方匹配失败");
        // Ambiguous chance recipes cannot provide a stable oracle; reject such an input fixture before execution.
        java.util.Iterator<GTRecipe> matches = map.findRecipeQuery()
            .items(initialItems)
            .fluids(initialFluids)
            .voltage(machine.criticalRecipeVoltage())
            .findAll()
            .iterator();
        while (matches.hasNext())
            if (!deterministic(matches.next())) return result(TestLabReport.Status.BLOCKED, "原生输入命中概率配方，无法给出确定性最小断言");
        production = "map=" + map.unlocalizedName
            + " duration="
            + expectedRecipe.durationTicks
            + " EUt="
            + expectedRecipe.euPerTick
            + " input="
            + describe(expectedRecipe.itemInputs)
            + " expectedOutput="
            + describe(expectedRecipe.itemOutputs);
        return null;
    }

    private static boolean minimalRecipe(GTRecipe recipe) {
        if (!recipe.mEnabled || recipe.mFakeRecipe
            || recipe.mEUt <= 0
            || recipe.mEUt > 8192
            || recipe.mInputs.length > 8
            || recipe.mOutputs.length == 0
            || recipe.mOutputs.length > 4
            || recipe.mFluidInputs.length != 0
            || recipe.mFluidOutputs.length != 0
            || !deterministic(recipe)) return false;
        boolean consumed = false, produced = false;
        for (ItemStack stack : recipe.mInputs) if (stack != null) {
            if (stack.stackSize < 0 || stack.stackSize > Math.min(64, stack.getMaxStackSize())) return false;
            consumed |= stack.stackSize > 0;
        }
        for (ItemStack stack : recipe.mOutputs) if (stack != null && stack.stackSize > 0) produced = true;
        return consumed && produced;
    }

    private static boolean deterministic(GTRecipe recipe) {
        for (int i = 0; i < recipe.mOutputs.length; i++) if (recipe.getOutputChance(i) != 10000) return false;
        for (int i = 0; i < recipe.mFluidOutputs.length; i++) if (recipe.getFluidOutputChance(i) != 10000) return false;
        for (int i = 0; i < recipe.mInputs.length; i++) if (recipe.getInputChance(i) != 10000) return false;
        return true;
    }

    private TestLabReport.Result verifyRecipe() {
        state.setEnabled(player, false);
        ItemStack[] remaining = machine.criticalRecipeItemsSnapshot();
        for (ItemStack cost : initialItems)
            if (count(initialItems, cost) - count(remaining, cost) != count(expectedRecipe.itemInputs, cost))
                return result(TestLabReport.Status.FAIL, "原生配方真实输入扣除不符");
        ItemStack[] outputs = new ItemStack[itemOutput.getSizeInventory()];
        for (int i = 0; i < outputs.length; i++) outputs[i] = itemOutput.getStackInSlot(i);
        for (ItemStack output : expectedRecipe.itemOutputs)
            if (count(outputs, output) != count(expectedRecipe.itemOutputs, output))
                return result(TestLabReport.Status.FAIL, "原生配方真实输出不符 actual=" + describe(outputs));
        for (ItemStack output : outputs)
            if (output != null && count(outputs, output) != count(expectedRecipe.itemOutputs, output))
                return result(TestLabReport.Status.FAIL, "原生配方产生额外输出 actual=" + describe(outputs));
        long energySpent = initialEnergy - tile.getStoredEU();
        if (energySpent != expectedRecipe.euPerTick * 400L)
            return result(TestLabReport.Status.FAIL, "400tick真实EU差额不符 actual=" + energySpent);
        return result(TestLabReport.Status.PASS, "原生RecipeMap真实扣料、400tick交付、真实输出和EU差额通过；" + production);
    }

    private TestLabReport.Result verifyFluids() {
        state.setEnabled(player, false);
        long remaining = amount(fluidInput.getTankInfo(ForgeDirection.UNKNOWN), sourceFluid);
        long output = amount(fluidOutput.getTankInfo(ForgeDirection.UNKNOWN), targetFluid);
        long actualConsumed = suppliedFluid - remaining;
        production += " actualConsumed=" + actualConsumed + " actualOutput=" + output;
        if (actualConsumed != consumedFluid || output != expectedFluid) return result(
            TestLabReport.Status.FAIL,
            "真实流体差额不符 remaining=" + remaining + " output=" + output + "; " + production);
        if (kind == CriticalMachineKind.SOLAR) {
            NBTTagCompound energy = state.runtimeSnapshot()
                .energy();
            if (state.getSolarProduct() != 6 || energy.getBoolean("solarBatchSaltMode")
                || !Long.toString(suppliedFluid)
                    .equals(energy.getString("solarStock"))
                || !Long.toString(expectedFluid)
                    .equals(energy.getString("solarOutput"))
                || energy.getInteger("solarBatchSteamMode") != SolarBatch.MODE
                || !Long.toString(consumedFluid)
                    .equals(energy.getString("solarWater"))
                || !Integer.toString(reactionStock.get(0).amount)
                    .equals(energy.getString("solarCoolantLitres"))
                || !Integer.toString(reactionStock.get(1).amount)
                    .equals(energy.getString("solarExciterLitres")))
                return result(TestLabReport.Status.FAIL, "锅炉账本与实仓不符");
            ItemStack[] delivered = new ItemStack[itemOutput.getSizeInventory()];
            for (int i = 0; i < delivered.length; i++) delivered[i] = itemOutput.getStackInSlot(i);
            for (ItemStack product : irradiationProducts) if (count(delivered, product) != product.stackSize)
                return result(TestLabReport.Status.FAIL, "锅炉未同步交付两条总线的辐照产物");
            if (machine.criticalPhysicalItemsSnapshot().length != 0)
                return result(TestLabReport.Status.FAIL, "锅炉辐照输入有残留");
            for (int i = 0; i < reactionInputs.size(); i++) {
                FluidStack stock = reactionStock.get(i);
                long left = amount(
                    reactionInputs.get(i)
                        .getTankInfo(ForgeDirection.UNKNOWN),
                    stock);
                production += " " + stock.getFluid()
                    .getName() + "Consumed=" + (stock.amount - left);
                if (left != 0) return result(TestLabReport.Status.FAIL, "锅炉介质未完整扣除");
            }
        }
        if (kind == CriticalMachineKind.TURBINE) {
            BigInteger delta = WirelessNetworkManager.getUserEU(TestLabFixtures.OWNER)
                .subtract(wirelessBefore);
            if (!delta.equals(expectedWireless)) return result(
                TestLabReport.Status.FAIL,
                "专属测试无线账户增量不符 actual=" + delta + " expected=" + expectedWireless);
            production += " wirelessDelta=" + delta;
        }
        return result(TestLabReport.Status.PASS, "真实仓口400tick批次输入/输出差额通过；" + production);
    }

    private static long amount(FluidTankInfo[] tanks, FluidStack type) {
        long result = 0;
        for (FluidTankInfo tank : tanks)
            if (tank != null && tank.fluid != null && tank.fluid.isFluidEqual(type)) result += tank.fluid.amount;
        return result;
    }

    private static long count(ItemStack[] items, ItemStack type) {
        if (type == null) return 0;
        long result = 0;
        for (ItemStack stack : items)
            if (stack != null && stack.isItemEqual(type) && ItemStack.areItemStackTagsEqual(stack, type))
                result += stack.stackSize;
        return result;
    }

    private static String describe(ItemStack[] items) {
        StringBuilder result = new StringBuilder();
        for (ItemStack stack : items) if (stack != null) result.append(stack.stackSize)
            .append('x')
            .append(stack.getUnlocalizedName())
            .append(':')
            .append(stack.getItemDamage())
            .append(';');
        return result.toString();
    }

    private TestLabReport.Result result(TestLabReport.Status status, String message) {
        if (status == TestLabReport.Status.PASS) restoreWireless();
        if (leasedSolarFactors != null) {
            try {
                state.setEnabled(player, false);
            } finally {
                // Capture successful restoration in the completed report, before runtime calls stop.
                restoreSolarFactor();
            }
        }
        return new TestLabReport.Result(
            status,
            message + "; " + diagnostics() + (production.isEmpty() ? "" : "; fixture=" + production));
    }

    private String diagnostics() {
        if (state == null) return "phase=" + phase;
        return "phase=" + phase
            + " kind="
            + kind.key
            + " tier="
            + state.getTier()
            + " journalState="
            + state.getState()
            + " validated="
            + state.isStructureValidated()
            + " loom="
            + machine.isLoomGeometryValid()
            + " stage="
            + state.getStage()
            + " fullSweeps="
            + (monitor == null ? -1 : monitor.getCompletedRounds())
            + " observedFoundationPhases="
            + foundationPhases
            + " observedConstructionStages="
            + constructionStages
            + " cursor="
            + state.getCursor()
            + " placed="
            + state.getConstructionPlaced()
            + " structureId="
            + state.getStructureId()
            + " jobId="
            + state.getJobId()
            + " status="
            + state.getStatus()
            + " structureChunksLoaded="
            + state.areStructureChunksLoaded()
            + " "
            + (loom == null ? "" : loom.describe())
            + (solarEnvironment.isEmpty() ? "" : "; " + solarEnvironment);
    }

    @Override
    public String debug(WorldServer world) {
        // Physical jobs freeze tens of thousands of receipts. Expanding the entire host NBT here
        // makes a periodic progress report quadratic in ledger size and stalls the server tick.
        return diagnostics() + "; "
            + production
            + "; energy="
            + (tile == null ? 0 : tile.getStoredEU())
            + "; batch="
            + (state == null ? "" : state.getBatchId());
    }

    @Override
    public void stop(WorldServer world) {
        try {
            if (state == null) return;
            if (kind == CriticalMachineKind.SUN) state.shutdownStellar(player);
            state.setEnabled(player, false);
            CriticalWorldData.get(world)
                .releaseNight(state.getStructureId());
            // Keep the journal/region as inspectable evidence. Explicit fixture regeneration releases it before
            // removal.
        } finally {
            try {
                restoreWireless();
            } finally {
                restoreSolarFactor();
            }
        }
    }
}
