// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;

import com.miaokatze.gtsr.common.critical.CriticalGTRecipes.ChemicalFuel;

import gregtech.api.util.GTUtility;

/** Terminal drafts, catalogue and server configuration. Only registry names and whole shares cross the wire. */
public final class CriticalChemicalBlends {

    public static final String PROMOTER = "combustionpromotor";
    public static final int SLOTS = 3;
    public static final int MAX_MULTIPLIER = 1000;
    private static final String SETTINGS = "chemicalBlends";
    private static volatile Catalog catalog;

    private CriticalChemicalBlends() {}

    public static final class Recipe {

        public final String[] fuels;
        public final int[] parts;
        public final String oxidizer, special;
        public final int oxy, pro, dose;

        public Recipe(String[] fuels, int[] parts, String oxidizer, int oxy, int pro, String special, int dose) {
            this.fuels = fuels == null ? new String[0] : fuels.clone();
            this.parts = parts == null ? new int[0] : parts.clone();
            this.oxidizer = oxidizer;
            this.oxy = oxy;
            this.pro = pro;
            this.special = special == null ? "" : special;
            this.dose = dose;
        }

        public boolean valid() {
            if (fuels.length < 2 || fuels.length > 7
                || parts.length != fuels.length
                || !CriticalChemicalProfiles.OXIDIZERS.containsKey(oxidizer)
                || oxy < 1
                || oxy > 99
                || pro < 1
                || pro > 99) return false;
            if (special.isEmpty() ? dose != 0
                : dose < 1 || dose > 5 || !CriticalChemicalProfiles.SPECIALS.contains(special)) return false;
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < fuels.length; i++) {
                String id = fuels[i];
                if (id == null || id.isEmpty()
                    || id.length() > 256
                    || !seen.add(id)
                    || CriticalChemicalProfiles.auxiliary(id)
                    || parts[i] < 1
                    || parts[i] > 99) return false;
            }
            return true;
        }

        public String[] inputs() {
            int n = fuels.length;
            String[] result = Arrays.copyOf(fuels, n + (special.isEmpty() ? 2 : 3));
            result[n] = oxidizer;
            result[n + 1] = PROMOTER;
            if (!special.isEmpty()) result[n + 2] = special;
            return result;
        }
    }

    /** Detached calculation. The example uses the smallest exact fuel batch and whole litres of auxiliaries. */
    public static final class Result {

        public double score, perLitre, dev, over, promoterDev;
        public boolean perfect;
        public int qo, qp;
        public final double[] shares, caps, m = new double[6];
        public final double[] values = new double[41], target;
        /** Closed outlines in 0..100 chart coordinates. Point 40 repeats point 0 for drawing only. */
        public final double[] promoterX = new double[41], promoter = new double[41];
        public final double[] idealPromoterX = new double[41], idealPromoter = new double[41];
        public final int[] bandO = new int[2], bandP = new int[2], ratio;

        Result(Recipe recipe, double[] target) {
            this.target = target.clone();
            shares = new double[recipe.fuels.length];
            caps = new double[shares.length];
            ratio = new int[recipe.inputs().length];
        }

        public BigInteger generatedEU(BigInteger heat) {
            return new BigDecimal(heat).multiply(BigDecimal.valueOf(score))
                .toBigInteger();
        }
    }

    static final class Catalog {

        final Map<String, ChemicalFuel> prices = new LinkedHashMap<>();
        final Set<GTUtility.FluidId> identities = new HashSet<>();
        final List<String> names, oxidizers, specials;

        Catalog(List<ChemicalFuel> nativeFuels) {
            Map<String, ChemicalFuel> registered = new TreeMap<>();
            for (ChemicalFuel fuel : nativeFuels) {
                String id = fuel.fluid.getFluid()
                    .getName();
                if (fuel.euPerL.signum() <= 0 || CriticalChemicalProfiles.auxiliary(id)) continue;
                identities.add(GTUtility.FluidId.create(fuel.fluid));
                // Presets store registry names. Prefer a plain stack, otherwise keep the first native tagged recipe.
                ChemicalFuel previous = registered.get(id);
                if (previous == null || (previous.fluid.tag != null && fuel.fluid.tag == null))
                    registered.put(id, fuel);
            }
            // Keep the reviewed order stable; additional GT fuels follow in registry-name order.
            for (String id : CriticalChemicalProfiles.FUELS.keySet())
                if (registered.containsKey(id)) prices.put(id, registered.remove(id));
            prices.putAll(registered);
            names = Collections.unmodifiableList(new ArrayList<>(prices.keySet()));
            oxidizers = available(CriticalChemicalProfiles.OXIDIZERS.keySet());
            specials = available(CriticalChemicalProfiles.SPECIALS);
        }

        private static List<String> available(Iterable<String> ids) {
            List<String> result = new ArrayList<>();
            for (String id : ids) if (FluidRegistry.getFluid(id) != null) result.add(id);
            return Collections.unmodifiableList(result);
        }

        boolean supports(Recipe recipe) {
            return recipe != null && recipe.valid()
                && FluidRegistry.getFluid(PROMOTER) != null
                && oxidizers.contains(recipe.oxidizer)
                && (recipe.special.isEmpty() || specials.contains(recipe.special))
                && prices.keySet()
                    .containsAll(Arrays.asList(recipe.fuels));
        }
    }

    static synchronized Catalog install(List<ChemicalFuel> fuels) {
        catalog = new Catalog(fuels);
        return catalog;
    }

    static Catalog catalog() {
        Catalog found = catalog;
        if (found != null) return found;
        synchronized (CriticalChemicalBlends.class) {
            if (catalog == null) install(CriticalGTRecipes.chemicalFuels());
            return catalog;
        }
    }

    public static List<String> fuels() {
        return catalog().names;
    }

    public static List<String> oxidizers() {
        return catalog().oxidizers;
    }

    public static List<String> specials() {
        return catalog().specials;
    }

    /** Translation suffix for built-in fuel traits. Other fuels have no special pairing. */
    public static String trait(String id) {
        CriticalChemicalProfiles.Trait trait = CriticalChemicalProfiles.TRAITS.get(id);
        return trait == null ? null : trait.key;
    }

    public static boolean pairsWith(String a, String b) {
        CriticalChemicalProfiles.Trait trait = CriticalChemicalProfiles.TRAITS.get(a);
        return trait != null && trait.pairs(a, b);
    }

    public static int[] stats(String id) {
        ChemicalFuel fuel = catalog().prices.get(id);
        return CriticalChemicalProfiles.profile(id, fuel == null ? 0 : fuel.spectrum).stats.clone();
    }

    public static BigInteger price(String id) {
        ChemicalFuel fuel = catalog().prices.get(id);
        return fuel == null ? BigInteger.ZERO : fuel.euPerL;
    }

    public static String kind(String id) {
        ChemicalFuel fuel = catalog().prices.get(id);
        return fuel == null ? "" : fuel.spectrum == 1 ? "gas" : fuel.spectrum == 2 ? "rocket" : "oil";
    }

    public static Result evaluate(Recipe recipe) {
        Catalog current = catalog();
        if (!current.supports(recipe)) return null;
        return evaluate(recipe, current.prices);
    }

    /** Publish the three terminal presets using the same native fuel map and rounding rules as the server. */
    public static List<CompoundRecipe> examples(List<ChemicalFuel> nativeFuels) {
        Catalog current = install(nativeFuels);
        List<CompoundRecipe> examples = new ArrayList<>();
        for (int slot = 0; slot < SLOTS; slot++) {
            Recipe recipe = defaults(slot);
            if (!current.supports(recipe)) continue;
            Result result = evaluate(recipe, current.prices);
            if (result == null) continue;
            String[] ids = recipe.inputs();
            CompoundRecipe.Component[] components = new CompoundRecipe.Component[ids.length];
            for (int i = 0; i < ids.length; i++) {
                ChemicalFuel fuel = current.prices.get(ids[i]);
                if (fuel == null) fuel = new ChemicalFuel(FluidRegistry.getFluidStack(ids[i], 1), BigInteger.ZERO, -1);
                components[i] = new CompoundRecipe.Component(fuel, result.ratio[i]);
            }
            examples.add(new CompoundRecipe("blend." + slot, result, components));
        }
        return examples;
    }

    static Result evaluate(Recipe recipe, Map<String, ChemicalFuel> prices) {
        long[] eu = new long[recipe.fuels.length];
        int[] spectra = new int[eu.length];
        for (int i = 0; i < eu.length; i++) {
            ChemicalFuel fuel = prices.get(recipe.fuels[i]);
            if (fuel == null) return null;
            eu[i] = fuel.euPerL.longValueExact();
            spectra[i] = fuel.spectrum;
        }
        return CriticalChemicalModel.calculate(recipe, eu, spectra);
    }

    public static Recipe defaults(int slot) {
        return switch (slot) {
            case 0 -> new Recipe(
                new String[] { "methane", "phenol", "naphthenicacid", "benzene" },
                new int[] { 10, 3, 12, 5 },
                "oxygen",
                42,
                9,
                "",
                0);
            case 1 -> new Recipe(
                new String[] { "liquid_light_fuel", "cyclopentadiene", "liquid_toluene", "gasoline", "octane" },
                new int[] { 4, 15, 7, 3, 26 },
                "ozone",
                35,
                11,
                "dimensionallyshiftedsuperfluid",
                5);
            case 2 -> new Recipe(
                new String[] { "nefariousgas", "nefariousoil", "naquadah gas", "jet fuel no.3", "ethanol gasoline",
                    "butanol" },
                new int[] { 4, 15, 5, 4, 9, 15 },
                "oxygen",
                38,
                12,
                "",
                0);
            default -> null;
        };
    }

    public static NBTTagCompound write(Recipe recipe) {
        NBTTagCompound tag = new NBTTagCompound();
        if (recipe == null || !recipe.valid()) return tag;
        NBTTagList fluids = new NBTTagList();
        for (int i = 0; i < recipe.fuels.length; i++) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("id", recipe.fuels[i]);
            row.setInteger("parts", recipe.parts[i]);
            fluids.appendTag(row);
        }
        tag.setTag("fuels", fluids);
        tag.setString("oxidizer", recipe.oxidizer);
        tag.setInteger("oxy", recipe.oxy);
        tag.setInteger("pro", recipe.pro);
        tag.setString("special", recipe.special);
        tag.setInteger("dose", recipe.dose);
        return tag;
    }

    public static Recipe read(NBTTagCompound tag) {
        if (tag == null || !tag.hasKey("fuels", 9)
            || !tag.hasKey("oxy", 3)
            || !tag.hasKey("pro", 3)
            || !tag.hasKey("special", 8)
            || !tag.hasKey("dose", 3)) return null;
        NBTTagList rows = tag.getTagList("fuels", 10);
        int count = rows.tagCount();
        if (count < 2 || count > 7) return null;
        String[] fuels = new String[count];
        int[] parts = new int[count];
        for (int i = 0; i < count; i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            if (!row.hasKey("parts", 3)) return null;
            fuels[i] = row.getString("id");
            parts[i] = row.getInteger("parts");
        }
        Recipe recipe = new Recipe(
            fuels,
            parts,
            tag.getString("oxidizer"),
            tag.getInteger("oxy"),
            tag.getInteger("pro"),
            tag.getString("special"),
            tag.getInteger("dose"));
        return recipe.valid() ? recipe : null;
    }

    public static long revision(CriticalMachineState state) {
        return state.mutableEnergyRuntimeData()
            .getCompoundTag(SETTINGS)
            .getLong("revision");
    }

    public static int active(CriticalMachineState state) {
        return state.mutableEnergyRuntimeData()
            .getCompoundTag(SETTINGS)
            .getInteger("active");
    }

    public static Recipe preset(CriticalMachineState state, int slot) {
        if (slot < 0 || slot >= SLOTS) return null;
        NBTTagCompound settings = state.mutableEnergyRuntimeData()
            .getCompoundTag(SETTINGS);
        String key = "slot" + slot;
        return settings.hasKey(key) ? read(settings.getCompoundTag(key)) : defaults(slot);
    }

    /** The terminal authenticates the operator with state.canUse(player) before submitting. */
    public static boolean save(CriticalMachineState state, int slot, Recipe recipe) {
        if (state.worldObj == null || state.worldObj.isRemote
            || state.getMachineKind() != CriticalMachineKind.BATTERY
            || slot < 0
            || slot >= SLOTS
            || !catalog().supports(recipe)) return false;
        NBTTagCompound runtime = state.mutableEnergyRuntimeData();
        NBTTagCompound settings = runtime.getCompoundTag(SETTINGS);
        settings.setTag("slot" + slot, write(recipe));
        settings.setInteger("active", slot);
        settings.setLong("revision", settings.getLong("revision") + 1L);
        runtime.setTag(SETTINGS, settings);
        state.markDirty();
        return true;
    }

    public static boolean select(CriticalMachineState state, int slot) {
        return save(state, slot, preset(state, slot));
    }
}
