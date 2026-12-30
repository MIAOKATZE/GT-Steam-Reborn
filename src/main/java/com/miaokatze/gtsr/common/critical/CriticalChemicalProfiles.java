// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fixed game balance profiles. Fuel identity, availability and EU/L come from the native GT maps. */
final class CriticalChemicalProfiles {

    private CriticalChemicalProfiles() {}

    static final List<String> SPECIALS = Collections.unmodifiableList(
        Arrays.asList(
            "cryotheum",
            "pyrotheum",
            "endergoo",
            "dimensionallyshiftedsuperfluid",
            "ic2uumatter",
            "potion.dragonblood",
            "fire_water",
            "ender_distillation",
            "soulinfusedmedium"));
    static final Map<String, Fuel> FUELS = new LinkedHashMap<>();
    static final Map<String, Oxidizer> OXIDIZERS = new LinkedHashMap<>();
    static final Map<String, Trait> TRAITS = new LinkedHashMap<>();
    static final Trait NEFARIOUS = trait("evil", "nefariousgas", "nefariousoil");
    static final Trait MEAD = trait("mead", "short.mead");
    static final Trait NAQUADAH = trait("naq", "naquadah gas");
    static final Trait SPREAD = trait("b", "fluid.rocketfuelmixb", "liquid_heavy_fuel");
    static final Trait IGNITION = trait("d", "fluid.rocketfuelmixd", "hydrogen");
    static final Trait RICH = trait("c", "fluid.rocketfuelmixc", "methanol");
    static final Trait STABLE = trait("a", "fluid.rocketfuelmixa", "highoctanegasoline");

    static {
        // Volatility, persistence, intensity, knock resistance, oxygen demand, coking.
        fuel("hydrogen", 100, 6, 50, 4, 77, 1);
        fuel("biomass", 17, 88, 1, 84, 1, 74);
        fuel("ic2biogas", 84, 55, 21, 69, 8, 7);
        fuel("creosote", 10, 27, 50, 71, 61, 94);
        fuel("fuel", 44, 64, 67, 53, 48, 54);
        fuel("bioethanol", 66, 55, 27, 93, 19, 13);
        fuel("fishoil", 7, 30, 23, 79, 25, 77);
        fuel("oil", 29, 81, 37, 43, 53, 79);
        fuel("seedoil", 25, 76, 19, 74, 20, 65);
        fuel("woodgas", 90, 35, 17, 61, 11, 19);
        fuel("benzene", 61, 36, 64, 90, 64, 53);
        fuel("methane", 95, 27, 39, 91, 45, 6);
        fuel("liquid_extra_heavy_oil", 1, 100, 80, 24, 97, 100);
        fuel("liquid_heavy_oil", 7, 64, 64, 44, 86, 92);
        fuel("liquid_light_oil", 40, 62, 29, 65, 35, 50);
        fuel("liquid_medium_oil", 23, 85, 46, 47, 66, 81);
        fuel("gas_gas", 87, 29, 46, 41, 30, 22);
        fuel("liquid_heavy_fuel", 13, 69, 82, 37, 82, 76);
        fuel("liquid_light_fuel", 53, 53, 50, 58, 41, 37);
        fuel("liquid_lpg", 79, 40, 54, 60, 53, 15);
        fuel("liquid_naphtha", 66, 30, 36, 63, 39, 39);
        fuel("gas_natural_gas", 91, 49, 30, 77, 31, 10);
        fuel("gas_sulfuricgas", 77, 42, 60, 33, 69, 56);
        fuel("liquid_sulfuricheavy_fuel", 6, 91, 93, 14, 95, 98);
        fuel("liquid_sufluriclight_fuel", 49, 60, 73, 29, 66, 70);
        fuel("liquid_sulfuricnaphtha", 58, 43, 62, 43, 55, 66);
        fuel("biodiesel", 26, 78, 41, 76, 35, 33);
        fuel("butadiene", 69, 22, 74, 37, 59, 47);
        fuel("butane", 72, 51, 44, 79, 39, 19);
        fuel("butene", 75, 23, 60, 50, 47, 31);
        fuel("carbonmonoxide", 97, 66, 9, 86, 4, 4);
        fuel("ethane", 89, 19, 42, 71, 35, 13);
        fuel("ethylene", 86, 14, 64, 35, 51, 27);
        fuel("glycerol", 15, 93, 17, 97, 12, 44);
        fuel("methanol", 80, 47, 23, 98, 14, 5);
        fuel("phenol", 34, 69, 56, 74, 43, 64);
        fuel("propane", 83, 38, 47, 82, 43, 16);
        fuel("propene", 81, 18, 69, 47, 57, 30);
        fuel("liquid_toluene", 47, 35, 57, 100, 62, 60);
        fuel("nitrofuel", 38, 38, 87, 21, 61, 42);
        fuel("highoctanegasoline", 63, 25, 76, 98, 82, 46);
        fuel("gasoline", 59, 45, 62, 63, 57, 36);
        fuel("octane", 51, 40, 52, 86, 48, 40);
        fuel("nefariousgas", 99, 1, 100, 1, 90, 32);
        fuel("nefariousoil", 4, 16, 96, 12, 100, 91);
        fuel("naphthenicacid", 13, 45, 37, 88, 33, 69);
        fuel("fluid.rocketfuelmixb", 33, 58, 87, 33, 80, 56);
        fuel("fluid.rocketfuelmixd", 89, 12, 95, 12, 57, 11);
        fuel("fluid.rocketfuelmixc", 73, 8, 98, 24, 69, 21);
        fuel("fluid.rocketfuelmixa", 55, 3, 100, 8, 73, 18);
        fuel("rocket_fuel", 70, 32, 77, 46, 69, 42);
        fuel("nitrobenzene", 42, 23, 90, 31, 73, 58);
        fuel("fluid.coalgas", 78, 56, 32, 57, 23, 48);
        fuel("butanol", 45, 71, 34, 86, 27, 25);
        fuel("ether", 93, 10, 71, 19, 43, 9);
        fuel("ethanol gasoline", 64, 53, 52, 82, 38, 23);
        fuel("cyclopentadiene", 60, 15, 80, 31, 71, 62);
        fuel("jet fuel a", 31, 73, 82, 66, 85, 52);
        fuel("jet fuel no.3", 19, 47, 85, 53, 78, 46);
        fuel("naquadah gas", 94, 78, 91, 16, 100, 29);
        fuel("short.mead", 42, 76, 12, 92, 14, 57);

        pair("naturalgas", Heat.SOFTEN, Bias.WIDEN, "methane", "gas_natural_gas");
        pair("lightoil", Heat.LATE, Bias.LEFT, "naphthenicacid", "liquid_light_oil");
        pair("biomass", Heat.EARLY, Bias.SAVE_O, "biodiesel", "biomass");
        pair("fishseed", Heat.MIDDLE, Bias.RAISE, "fishoil", "seedoil");
        pair("cetane", Heat.SPLIT, Bias.RESIST, "octane", "nitrofuel");
        pair("butadiene", Heat.LATE, Bias.RIGHT, "ethane", "butadiene");
        pair("creosote", Heat.MIDDLE, Bias.SAVE_P, "phenol", "creosote");
        pair("aromatics", Heat.SPLIT, Bias.NARROW, "liquid_toluene", "benzene");
        pair("gasoline", Heat.SOFTEN, Bias.LEFT, "gasoline", "butane");
        pair("jetthree", Heat.EARLY, Bias.RAISE, "jet fuel no.3", "liquid_light_fuel");
        pair("jeta", Heat.SOFTEN, Bias.SAVE_O, "jet fuel a", "rocket_fuel");
        pair("ether", Heat.LATE, Bias.LOWER, "ethanol gasoline", "ether");
        pair("butanol", Heat.SPLIT, Bias.RIGHT, "butanol", "cyclopentadiene");
        pair("ethanol", Heat.MIDDLE, Bias.NARROW, "bioethanol", "ethylene");
        pair("woodgas", Heat.LATE, Bias.SAVE_P, "fluid.coalgas", "woodgas");
        pair("diesel", Heat.EARLY, Bias.WIDEN, "fuel", "gas_gas");
        pair("lpg", Heat.MIDDLE, Bias.RESIST, "propane", "liquid_lpg");
        pair(
            "sulfur",
            Heat.SOFTEN,
            Bias.LOWER,
            "gas_sulfuricgas",
            "liquid_sulfuricheavy_fuel",
            "liquid_sufluriclight_fuel");
        pair("naphtha", Heat.SPLIT, Bias.SAVE_P, "liquid_sulfuricnaphtha", "liquid_naphtha");
        pair("raw", Heat.EARLY, Bias.LEFT, "liquid_extra_heavy_oil", "liquid_medium_oil");
        pair("oil", Heat.MIDDLE, Bias.WIDEN, "oil", "liquid_heavy_oil");
        pair("biogas", Heat.LATE, Bias.NARROW, "ic2biogas", "carbonmonoxide");
        pair("glycerol", Heat.EARLY, Bias.SAVE_P, "glycerol", "butene");
        pair("nitro", Heat.SOFTEN, Bias.RAISE, "propene", "nitrobenzene");

        // Strength, promoter factor, extra headroom, promoter ellipse, then target peaks (centre, width, weight).
        oxidizer("oxygen", 1, 1, 0, 50, 34, 1, 19, 9, 0.275, 48, 11.5, 0.445, 77, 11, 0.285);
        oxidizer("ozone", 1.27, 1.12, -0.015, 49, 33, 1.02, 22, 8.5, 0.39, 47, 13, 0.21, 73, 11, 0.43);
        oxidizer("liquidoxygen", 1.48, 1.23, 0.018, 52, 34, 1.04, 19, 9, 0.19, 48, 13, 0.3, 75, 11.5, 0.56);
        oxidizer("nitricacid", 0.91, 0.78, -0.012, 50, 35, .98, 18, 9, 0.21, 39, 10, 0.26, 60, 10, 0.27, 81, 9, 0.22);
        oxidizer("fluid.nitrogentetroxide", 1.38, 1.09, 0.012, 52, 32, 1.06, 18, 8, 0.18, 50, 11, 0.6, 79, 10, 0.29);
        oxidizer("fluid.hydrogenperoxide", 1.09, 0.74, -0.005, 46, 33, .97, 21, 10, 0.51, 49, 12, 0.3, 78, 11, 0.18);
        oxidizer("nitrogendioxide", 1.14, 0.87, 0.01, 51, 32, 1, 18, 8.7, 0.285, 48, 10, 0.355, 77, 10.4, 0.37);

    }

    // Unprofiled GT fuels inherit their native class's rounded mean profile, never its energy value.
    private static final Fuel[] FALLBACK = { new Fuel(Integer.MAX_VALUE, 34, 58, 54, 61, 52, 56),
        new Fuel(Integer.MAX_VALUE, 76, 35, 54, 55, 50, 32), new Fuel(Integer.MAX_VALUE, 63, 20, 95, 19, 70, 27) };

    static Fuel profile(String id, int spectrum) {
        return FUELS.getOrDefault(id, FALLBACK[spectrum]);
    }

    static boolean auxiliary(String id) {
        return CriticalChemicalBlends.PROMOTER.equals(id) || OXIDIZERS.containsKey(id) || SPECIALS.contains(id);
    }

    private static void fuel(String id, int... stats) {
        FUELS.put(id, new Fuel(FUELS.size(), stats));
    }

    // These traits have bespoke effects that precede ordinary pair transformations.
    private static Trait trait(String key, String anchor, String... partners) {
        return pair(key, null, null, anchor, partners);
    }

    private static Trait pair(String key, Heat heat, Bias bias, String anchor, String... partners) {
        Trait trait = new Trait(key, heat, bias, anchor, partners);
        TRAITS.put(anchor, trait);
        for (String partner : partners) TRAITS.put(partner, trait);
        return trait;
    }

    enum Heat {
        EARLY,
        MIDDLE,
        LATE,
        SOFTEN,
        SPLIT
    }

    enum Bias {
        LEFT,
        RIGHT,
        WIDEN,
        NARROW,
        RAISE,
        LOWER,
        SAVE_O,
        SAVE_P,
        RESIST
    }

    static final class Trait {

        final String key, anchor;
        final Heat heat;
        final Bias bias;
        final String[] partners;

        Trait(String key, Heat heat, Bias bias, String anchor, String[] partners) {
            this.key = key;
            this.heat = heat;
            this.bias = bias;
            this.anchor = anchor;
            this.partners = partners;
        }

        boolean pairs(String a, String b) {
            if (!anchor.equals(a) && !anchor.equals(b)) return false;
            String other = anchor.equals(a) ? b : a;
            for (String partner : partners) if (partner.equals(other)) return true;
            return false;
        }
    }

    private static void oxidizer(String id, double strength, double promoter, double headroom, double centre,
        double width, double amplitude, double... peaks) {
        OXIDIZERS.put(id, new Oxidizer(strength, promoter, headroom, centre, width, amplitude, peaks));
    }

    static final int STEPS = 40;

    static double[] bell(double centre, double width) {
        double[] result = new double[STEPS + 1];
        double area = 0;
        for (int i = 0; i <= STEPS; i++) {
            double distance = (100D * i / STEPS - centre) / width;
            area += result[i] = StrictMath.exp(-.5 * distance * distance);
        }
        for (int i = 0; i <= STEPS; i++) result[i] *= result.length / area;
        return result;
    }

    static final class Fuel {

        final int order;
        final int[] stats;
        final double[] pulse;
        final double strength;

        Fuel(int order, int... stats) {
            this.order = order;
            this.stats = stats;
            pulse = bell(86 - .72 * stats[0], 5.2 + .142 * stats[1]);
            strength = .62 + .007 * stats[2];
        }
    }

    static final class Oxidizer {

        final double strength, promoter, headroom, area, centre, width, amplitude;
        final double[] target = new double[STEPS + 1];

        Oxidizer(double strength, double promoter, double headroom, double centre, double width, double amplitude,
            double[] peaks) {
            this.strength = strength;
            this.promoter = promoter;
            this.headroom = headroom;
            this.centre = centre;
            this.width = width;
            this.amplitude = amplitude;
            for (int i = 0; i < peaks.length; i += 3) {
                double[] peak = bell(peaks[i], peaks[i + 1]);
                for (int k = 0; k <= STEPS; k++) target[k] += peak[k] * peaks[i + 2];
            }
            double sum = 0;
            for (double value : target) sum += value;
            area = sum;
        }
    }
}
