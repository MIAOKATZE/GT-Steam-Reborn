// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.api.recipe;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.critical.CompoundRecipe;
import com.miaokatze.gtsr.common.critical.CriticalEnergyMath;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalPlasmaCatalog;
import com.miaokatze.gtsr.common.critical.CriticalSolarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;

import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.recipe.RecipeMapBuilder;
import gregtech.api.util.GTRecipe;

/** Read-only NEI catalogues. Every entry is fake; custom runtimes never execute these maps. */
public final class CriticalRecipeMaps {

    public static final int EXAMPLE_CHUNKS = 64;
    private static final int ITEM_COLUMNS = CriticalNEILayout.BUILD_ITEM_COLUMNS;
    private static final int FLUID_COLUMNS = CriticalNEILayout.BUILD_FLUID_COLUMNS;
    private static final int LINES = 6;
    private static final EnumMap<CriticalMachineKind, RecipeMap<RecipeMapBackend>> MAPS = new EnumMap<>(
        CriticalMachineKind.class);
    private static final List<DisplayInfo> DISPLAY_INFO = new ArrayList<>();
    public static final RecipeMap<RecipeMapBackend> construction = displayBuilder("gtsr.recipe.critical.loom")
        .maxIO(LINES * ITEM_COLUMNS, 1, LINES * FLUID_COLUMNS, 0)
        .neiItemInputsGetter(CriticalRecipeMaps::constructionItems)
        .neiFluidInputsGetter(CriticalRecipeMaps::constructionFluids)
        .frontend((ui, nei) -> new CriticalRecipeFrontend(ui, nei, true))
        .build();
    public static final RecipeMap<RecipeMapBackend> stellarIrradiation = displayBuilder(
        "gtsr.recipe.stellar_irradiation").maxIO(2, 2, 1, 1)
            .frontend(CriticalRecipeFrontend::new)
            .build();

    public static final RecipeMap<RecipeMapBackend> stellarLifecycle = displayBuilder("gtsr.recipe.stellar_lifecycle")
        .maxIO(0, 0, 1, 1)
        .frontend(CriticalRecipeFrontend::new)
        .build();

    static {
        for (CriticalMachineKind kind : CriticalMachineKind.releasedValues()) MAPS.put(kind, create(kind));
    }

    private CriticalRecipeMaps() {}

    /** The loom indexes construction, while frozen controllers still have no processing catalogue. */
    public static RecipeMap<RecipeMapBackend> forKind(CriticalMachineKind kind) {
        return kind == null ? construction : MAPS.get(kind);
    }

    public static void addDisplayRecipe(CriticalMachineKind kind, GTRecipe recipe, String operation,
        BigInteger baseEu) {
        addDisplayRecipe(kind, recipe, operation, baseEu, -1);
    }

    public static void addDisplayRecipe(CriticalMachineKind kind, GTRecipe recipe, String operation, BigInteger baseEu,
        int spectrum) {
        RecipeMap<RecipeMapBackend> map = operation.equals("solar_dust") ? stellarIrradiation
            : operation.startsWith("stellar_") ? stellarLifecycle : forKind(kind);
        register(map, recipe, new DisplayInfo(map, kind, operation, baseEu, spectrum, 0, 1));
    }

    public static void addChemicalRecipe(GTRecipe recipe, CompoundRecipe compound, BigInteger inputHeat,
        BigInteger outputHeat) {
        RecipeMap<RecipeMapBackend> map = forKind(CriticalMachineKind.BATTERY);
        DisplayInfo info = new DisplayInfo(map, CriticalMachineKind.BATTERY, "chemical_compound", outputHeat, -1, 0, 1);
        info.compound = compound;
        info.inputHeat = inputHeat;
        register(map, recipe, info);
    }

    /** Native int slots are conversion ratios; the immutable profile carries a real funded batch. */
    public static void addSolarDisplayRecipe(GTRecipe recipe, BigInteger sampleEquivalentEU, SteamMode mode) {
        RecipeMap<RecipeMapBackend> map = forKind(CriticalMachineKind.SOLAR);
        SolarDisplay solar = new SolarDisplay(mode);
        register(
            map,
            recipe,
            new DisplayInfo(
                map,
                CriticalMachineKind.SOLAR,
                mode == SteamMode.SALT ? "solar_salt" : "solar_water",
                sampleEquivalentEU,
                -1,
                0,
                1,
                solar));
    }

    public static void addPlasmaDisplayRecipe(GTRecipe recipe, CriticalPlasmaCatalog.Entry plasma) {
        RecipeMap<RecipeMapBackend> map = forKind(CriticalMachineKind.SOLAR);
        DisplayInfo info = new DisplayInfo(map, CriticalMachineKind.SOLAR, "solar_plasma", BigInteger.ZERO, -1, 0, 1);
        info.plasma = plasma;
        register(map, recipe, info);
    }

    public static void addFusionRecipe(GTRecipe recipe, long nativeEut, int nativeTicks) {
        RecipeMap<RecipeMapBackend> map = forKind(CriticalMachineKind.SUN);
        DisplayInfo info = new DisplayInfo(
            map,
            CriticalMachineKind.SUN,
            "sun",
            BigInteger.valueOf(
                CriticalStellarPolicy
                    .discountedEuPerTick(CriticalStellarPolicy.runEuPerTick(nativeEut, nativeTicks, 1), 1)),
            -1,
            0,
            1);
        info.nativeEut = nativeEut;
        info.nativeTicks = nativeTicks;
        register(map, recipe, info);
    }

    /** One page per major phase; native slot indices preserve each of the three paid rows. */
    public static void addConstruction(GTRecipe recipe, CriticalMachineKind kind, int group, ItemStack[][] items,
        FluidStack[][] fluids) {
        addConstruction(recipe, kind, group, items, fluids, new int[] { 1, 1, 1 });
    }

    public static void addConstruction(GTRecipe recipe, CriticalMachineKind kind, int group, ItemStack[][] items,
        FluidStack[][] fluids, int[] steps) {
        DisplayInfo info = new DisplayInfo(construction, kind, "build_" + group, BigInteger.ZERO, -1, 0, 1);
        info.constructionItems = new ItemStack[LINES * ITEM_COLUMNS];
        info.constructionFluids = new FluidStack[LINES * FLUID_COLUMNS];
        if (items.length != 3 || fluids.length != 3 || steps.length != 3)
            throw new IllegalArgumentException("Three construction rows required");
        for (int row = 0; row < 3; row++) {
            if (steps[row] < 1) throw new IllegalArgumentException("Positive construction step count required");
            info.constructionSteps[row] = steps[row];
            if (items[row].length > ITEM_COLUMNS || fluids[row].length > FLUID_COLUMNS)
                throw new IllegalArgumentException(
                    "Construction row exceeds six items / two fluids: " + kind + "/" + group + "/" + row);
            // Freeze both lines together. Only the unit bill is indexed as a GT recipe ingredient.
            for (int line = 2 * row; line <= 2 * row + 1; line++) {
                int factor = line % 2 == 0 ? 1 : steps[row];
                for (int i = 0; i < items[row].length; i++) {
                    ItemStack item = items[row][i].copy();
                    item.stackSize = Math.multiplyExact(item.stackSize, factor);
                    info.constructionItems[line * ITEM_COLUMNS + i] = item;
                }
                for (int i = 0; i < fluids[row].length; i++) {
                    FluidStack fluid = fluids[row][i].copy();
                    fluid.amount = Math.multiplyExact(fluid.amount, factor);
                    info.constructionFluids[line * FLUID_COLUMNS + i] = fluid;
                }
            }
        }
        register(construction, recipe, info);
    }

    public static ItemStack[] constructionItems(GTRecipe recipe) {
        DisplayInfo info = displayInfo(recipe);
        return info == null || info.constructionItems == null ? recipe.mInputs : info.constructionItems;
    }

    public static FluidStack[] constructionFluids(GTRecipe recipe) {
        DisplayInfo info = displayInfo(recipe);
        return info == null || info.constructionFluids == null ? recipe.mFluidInputs : info.constructionFluids;
    }

    private static void register(RecipeMap<RecipeMapBackend> map, GTRecipe recipe, DisplayInfo info) {
        if (map == null) throw new IllegalArgumentException("No released critical catalogue: " + info.kind);
        recipe.mSpecialValue = DISPLAY_INFO.size();
        DISPLAY_INFO.add(info);
        recipe.mHidden = false;
        recipe.mFakeRecipe = true;
        // No native voltage filter: all power and timing below belong to the real runtime.
        recipe.mEUt = 0;
        recipe.setRecipeCategory(map.getDefaultRecipeCategory());
        map.getBackend()
            .compileRecipe(recipe);
    }

    public static DisplayInfo displayInfo(GTRecipe recipe) {
        int index = recipe.mSpecialValue;
        return index < 0 || index >= DISPLAY_INFO.size() ? null : DISPLAY_INFO.get(index);
    }

    private static RecipeMapBuilder<RecipeMapBackend> displayBuilder(String name) {
        return displayBuilder(name, false);
    }

    private static RecipeMapBuilder<RecipeMapBackend> displayBuilder(String name, boolean chemical) {
        boolean loom = "gtsr.recipe.critical.loom".equals(name);
        return RecipeMapBuilder.of(name)
            .minInputs(0, 0)
            .dontUseProgressBar()
            .neiRecipeComparator(java.util.Comparator.comparingInt(recipe -> recipe.mSpecialValue))
            .neiTransferRect(
                (chemical ? CriticalNEILayout.CHEMICAL_BAR_X : CriticalNEILayout.ARROW_X) + CriticalNEILayout.WINDOW_X,
                (chemical ? CriticalNEILayout.CHEMICAL_BAR_Y : CriticalNEILayout.ITEM_Y + 3)
                    + CriticalNEILayout.WINDOW_Y,
                chemical ? CriticalNEILayout.CHEMICAL_BAR_WIDTH
                    : CriticalNEILayout.ARROW_WIDTH
                        - ("gtsr.recipe.stellar_irradiation".equals(name) ? CriticalNEILayout.PITCH : 0),
                chemical ? CriticalNEILayout.CHEMICAL_BAR_HEIGHT : 37)
            .neiRecipeBackgroundSize(
                CriticalNEILayout.WIDTH,
                loom ? CriticalNEILayout.BUILD_HEIGHT : CriticalNEILayout.HEIGHT)
            .neiRecipeBackgroundOffset(CriticalNEILayout.WINDOW_X, CriticalNEILayout.WINDOW_Y)
            .neiHandlerInfo(
                builder -> builder.setHeight(loom ? CriticalNEILayout.BUILD_HEIGHT : 180)
                    .setMaxRecipesPerPage(1));
    }

    private static RecipeMap<RecipeMapBackend> create(CriticalMachineKind kind) {
        return displayBuilder("gtsr.recipe.critical." + kind.key, kind == CriticalMachineKind.BATTERY)
            .maxIO(
                0,
                0,
                kind == CriticalMachineKind.BATTERY ? 9 : kind == CriticalMachineKind.SUN ? 3 : 1,
                kind == CriticalMachineKind.BATTERY ? 0 : 1)
            .frontend((ui, nei) -> new CriticalRecipeFrontend(ui, nei, false, kind == CriticalMachineKind.BATTERY))
            .build();
    }

    public static String text(String key) {
        return StatCollector.translateToLocal("gtsr.critical.nei." + key);
    }

    public static String formatted(String key, Object... values) {
        return StatCollector.translateToLocalFormatted("gtsr.critical.nei." + key, values);
    }

    public enum SteamMode {

        NORMAL(0),
        SUPERHEATED(1),
        SUPERCRITICAL(2),
        DENSE_NORMAL(3),
        DENSE_SUPERHEATED(4),
        DENSE_SUPERCRITICAL(5),
        SALT(-1);

        public final int index;

        SteamMode(int index) {
            this.index = index;
        }
    }

    /** Frozen once during catalogue registration, using the same pure policy as production. */
    public static final class SolarDisplay {

        public final SteamMode mode;
        public final BigInteger coefficient, halfSaturationStock, exampleStock, inputLitres, outputLitres, heatEU;
        public final double multiplier;

        private SolarDisplay(SteamMode mode) {
            this.mode = mode;
            halfSaturationStock = CriticalSolarPolicy.stockHalfSaturationLitres();
            var coolant = CriticalSolarPolicy.COOLANTS.get(1);
            var exciter = CriticalSolarPolicy.EXCITERS.get(1);
            double dimension = CriticalSolarPolicy.PRIVATE_DIMENSION_FACTOR;
            multiplier = dimension * coolant.multiplier * exciter.multiplier;
            boolean salt = mode == SteamMode.SALT;
            BigInteger base = salt ? CriticalSolarPolicy.baseHotSaltLitres()
                : CriticalSolarPolicy.baseDenseSupercriticalLitres();
            BigInteger halfHeatPerDenseL = CriticalEnergyMath.steamHeatPerL(SteamMode.DENSE_SUPERCRITICAL.index);
            coefficient = salt ? base
                : base.multiply(halfHeatPerDenseL)
                    .divide(CriticalEnergyMath.steamHeatPerL(mode.index));
            // Water cards use a common stock that funds every doubled steam form.
            exampleStock = halfSaturationStock.multiply(BigInteger.valueOf(salt ? 5 : 10));
            if (salt) {
                outputLitres = CriticalSolarPolicy.batchHotSaltLitres(exampleStock, dimension, coolant, exciter);
                inputLitres = outputLitres;
                heatEU = outputLitres.multiply(BigInteger.valueOf(CriticalSolarPolicy.HOT_SALT_SUPERHEATED_LITRES))
                    .multiply(CriticalEnergyMath.steamHeatPerL(SteamMode.SUPERCRITICAL.index))
                    .divide(BigInteger.valueOf(2));
            } else {
                BigInteger halfHeat = CriticalSolarPolicy
                    .batchWaterHalfHeat(exampleStock, dimension, coolant, exciter, mode.index);
                outputLitres = CriticalSolarPolicy.steamLitres(halfHeat, mode.index);
                inputLitres = CriticalSolarPolicy.batchWaterLitres(halfHeat, mode.index);
                heatEU = halfHeat.divide(BigInteger.valueOf(2));
            }
            if (inputLitres.compareTo(exampleStock) > 0)
                throw new IllegalArgumentException("Unfunded solar catalogue example: " + mode);
        }
    }

    public static final class DisplayInfo {

        public final RecipeMap<?> recipeMap;
        public final CriticalMachineKind kind;
        public final String operation;
        public final BigInteger baseEu;
        public final int spectrum, page, pages;
        public final SolarDisplay solar;
        public CriticalPlasmaCatalog.Entry plasma;
        private ItemStack[] constructionItems;
        private FluidStack[] constructionFluids;
        private final int[] constructionSteps = { 1, 1, 1 };
        public CompoundRecipe compound;
        public BigInteger inputHeat = BigInteger.ZERO;
        public long nativeEut;
        public int nativeTicks;

        private DisplayInfo(RecipeMap<?> recipeMap, CriticalMachineKind kind, String operation, BigInteger baseEu,
            int spectrum, int page, int pages) {
            this(recipeMap, kind, operation, baseEu, spectrum, page, pages, null);
        }

        private DisplayInfo(RecipeMap<?> recipeMap, CriticalMachineKind kind, String operation, BigInteger baseEu,
            int spectrum, int page, int pages, SolarDisplay solar) {
            this.recipeMap = recipeMap;
            this.kind = kind;
            this.operation = operation;
            this.baseEu = baseEu;
            this.spectrum = spectrum;
            this.page = page;
            this.pages = pages;
            this.solar = solar;
        }

        public boolean construction() {
            return operation.startsWith("build_");
        }

        public int constructionStage() {
            return construction() ? Integer.parseInt(operation.substring(6)) : -1;
        }

        /** Three major phases map directly to the three construction pages. */
        public int constructionGroup() {
            return constructionStage();
        }

        public ItemStack[] constructionItemRow(int row, boolean total) {
            int start = (row * 2 + (total ? 1 : 0)) * ITEM_COLUMNS;
            return java.util.Arrays.stream(constructionItems, start, start + ITEM_COLUMNS)
                .filter(java.util.Objects::nonNull)
                .map(ItemStack::copy)
                .toArray(ItemStack[]::new);
        }

        public FluidStack[] constructionFluidRow(int row, boolean total) {
            int start = (row * 2 + (total ? 1 : 0)) * FLUID_COLUMNS;
            return java.util.Arrays.stream(constructionFluids, start, start + FLUID_COLUMNS)
                .filter(java.util.Objects::nonNull)
                .map(FluidStack::copy)
                .toArray(FluidStack[]::new);
        }

        public int constructionSteps(int row) {
            return constructionSteps[row];
        }
    }
}
