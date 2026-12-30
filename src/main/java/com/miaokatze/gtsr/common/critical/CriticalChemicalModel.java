// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.MAX_MULTIPLIER;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.IGNITION;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.MEAD;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.NAQUADAH;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.NEFARIOUS;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.RICH;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.SPREAD;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.STABLE;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.STEPS;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.bell;

import java.util.Arrays;
import java.util.Comparator;

import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Recipe;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Result;
import com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.Fuel;
import com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.Oxidizer;
import com.miaokatze.gtsr.common.critical.CriticalChemicalProfiles.Trait;

/** One deterministic calculation for terminal previews, NEI examples and frozen server payments. */
final class CriticalChemicalModel {

    private static final double[] EARLY = bell(18, 10), CENTRAL = bell(50, 9.5), LATE = bell(82, 10);
    private static final double[] COS = new double[STEPS], SIN = new double[STEPS];
    private static final double EPSILON = 1e-12;

    static {
        for (int i = 0; i < STEPS; i++) {
            double angle = 2 * Math.PI * i / STEPS;
            COS[i] = StrictMath.cos(angle);
            SIN[i] = StrictMath.sin(angle);
        }
    }

    private final Recipe recipe;
    private final Oxidizer oxidizer;
    private final Result result;
    private final Fuel[] fuels;
    private final Integer[] order;
    private final double[] heat;
    private double[] curve = new double[STEPS + 1];
    private double centre, width, amplitude, headroom, transfer, oxygenCost, promoterCost, swap;

    static Result calculate(Recipe recipe, long[] prices, int[] spectra) {
        if (recipe == null || !recipe.valid()
            || prices.length != recipe.parts.length
            || spectra.length != prices.length) return null;
        for (int i = 0; i < prices.length; i++) if (prices[i] <= 0 || spectra[i] < 0 || spectra[i] > 2) return null;
        return new CriticalChemicalModel(recipe, prices, spectra).result;
    }

    private CriticalChemicalModel(Recipe recipe, long[] prices, int[] spectra) {
        this.recipe = recipe;
        oxidizer = CriticalChemicalProfiles.OXIDIZERS.get(recipe.oxidizer);
        centre = oxidizer.centre;
        width = oxidizer.width;
        amplitude = oxidizer.amplitude;
        headroom = oxidizer.headroom;
        result = new Result(recipe, oxidizer.target);
        fuels = new Fuel[prices.length];
        order = new Integer[prices.length];
        heat = new double[prices.length];
        int volume = 0, divisor = 0;
        for (int i = 0; i < prices.length; i++) {
            order[i] = i;
            fuels[i] = CriticalChemicalProfiles.profile(recipe.fuels[i], spectra[i]);
            heat[i] = (double) prices[i] * recipe.parts[i];
            volume += recipe.parts[i];
            divisor = gcd(divisor, recipe.parts[i]);
        }
        // Canonical summation order also makes a tie in the UU effect independent of row order.
        Arrays.sort(
            order,
            Comparator.<Integer>comparingInt(i -> fuels[i].order)
                .thenComparing(i -> recipe.fuels[i]));
        double total = 0;
        for (int i : order) total += heat[i];
        for (int i : order) {
            Fuel fuel = fuels[i];
            result.shares[i] = heat[i] / total;
            for (int k = 0; k < result.m.length; k++) result.m[k] += fuel.stats[k] * heat[i];
            for (int k = 0; k <= STEPS; k++) curve[k] += fuel.pulse[k] * fuel.strength * result.shares[i];
        }
        for (int k = 0; k < result.m.length; k++) result.m[k] /= total;
        effects();
        distributeHeadroom();
        score();
        result.perLitre = result.score * total / volume;
        // Smallest exact fuel batch, with each auxiliary rounded up independently.
        int n = prices.length;
        for (int i = 0; i < n; i++) result.ratio[i] = recipe.parts[i] / divisor;
        result.ratio[n] = (volume / divisor * recipe.oxy + 99) / 100;
        result.ratio[n + 1] = (volume / divisor * recipe.pro + 99) / 100;
        if (recipe.dose > 0) result.ratio[n + 2] = (volume / divisor * recipe.dose + 99) / 100;
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    private double share(String id) {
        for (int i : order) if (id.equals(recipe.fuels[i])) return result.shares[i];
        return 0;
    }

    private double lesserShare(Trait trait) {
        double partner = 0;
        for (String id : trait.partners) partner = Math.max(partner, share(id));
        return Math.min(share(trait.anchor), partner);
    }

    private double link(Trait trait) {
        return Math.min(1, lesserShare(trait) / .10);
    }

    private void effects() {
        double pair = .48 * lesserShare(NEFARIOUS);
        if (pair > 0) {
            Fuel gas = CriticalChemicalProfiles.FUELS.get(NEFARIOUS.anchor);
            Fuel oil = CriticalChemicalProfiles.FUELS.get(NEFARIOUS.partners[0]);
            double weight = .62 * 2 + .007 * (gas.stats[2] + oil.stats[2]);
            for (int k = 0; k <= STEPS; k++)
                curve[k] += pair * (weight * CENTRAL[k] - gas.pulse[k] * gas.strength - oil.pulse[k] * oil.strength);
        }
        swap = Math.min(1, share(NAQUADAH.anchor) / .20);
        double spread = link(SPREAD), ignition = link(IGNITION), rich = link(RICH), stable = link(STABLE);
        centre += 3 * rich - 3 * ignition + 2 * swap;
        width += 3 * spread - 3 * stable + 12 * pair;
        double effect = recipe.dose / 5D;
        switch (recipe.special) {
            case "cryotheum" -> {
                smear(.82 * effect, -7, -5, -3, -1, 1, 3, 5, 7);
                width += 4 * effect;
                headroom += .035 * effect;
                promoterCost = .28 * effect;
            }
            case "pyrotheum" -> {
                double ash = effect * result.m[5] / 100;
                for (int k = 0; k <= STEPS; k++) curve[k] += .24 * ash * LATE[k];
                centre += 3 * effect;
                oxygenCost = .32 * ash;
                promoterCost = -.45 * ash;
            }
            case "endergoo" -> {
                centre -= 4 * effect;
                for (int k = 0; k < STEPS / 2; k++) {
                    double shift = curve[k] * .5 * effect;
                    curve[k] -= shift;
                    curve[STEPS - k] += shift;
                }
            }
            case "dimensionallyshiftedsuperfluid" -> {
                width += 3 * effect;
                smear(.88 * effect, -10, 10);
            }
            case "ic2uumatter" -> {
                width -= 2 * effect;
                Integer[] ranked = order.clone();
                Arrays.sort(
                    ranked,
                    Comparator.<Integer>comparingDouble(i -> -heat[i])
                        .thenComparing(i -> recipe.fuels[i]));
                int from = ranked[1], to = ranked[0];
                String id = recipe.fuels[from];
                double left = result.shares[from] - (CriticalChemicalProfiles.TRAITS.get(id) == NEFARIOUS ? pair : 0);
                double amount = .8 * effect * left * fuels[from].strength;
                for (int k = 0; k <= STEPS; k++) curve[k] += amount * (fuels[to].pulse[k] - fuels[from].pulse[k]);
            }
            case "potion.dragonblood" -> {
                transfer = .10 * effect;
                amplitude += .06 * effect;
            }
            case "fire_water" -> {
                for (int k = 1; k <= STEPS; k++) {
                    double shift = .55 * effect * curve[k];
                    curve[k] -= shift;
                    curve[Math.max(0, k - 6)] += shift;
                }
                centre -= 5 * effect;
            }
            case "ender_distillation" -> {
                promoterCost = -.35 * effect;
                oxygenCost = .22 * effect;
                centre += 4 * effect;
            }
            case "soulinfusedmedium" -> {
                concentrate(CENTRAL, .35 * effect);
                width -= 4 * effect;
            }
        }
        double slow = Math.min(1, share(MEAD.anchor) / .10);
        if (slow > 0) {
            smear(.30 * slow, 2, 4);
            centre += 2 * slow;
            promoterCost -= .12 * slow;
        }
        if (spread > 0) smear(.24 * spread, -4, 4);
        promoterCost -= .22 * ignition;
        oxygenCost -= .18 * rich;
        headroom += .028 * stable;
        // Shape changes need a canonical order. Alternative partners activate a single effect at most once.
        for (int i : order) {
            String id = recipe.fuels[i];
            Trait blend = CriticalChemicalProfiles.TRAITS.get(id);
            if (blend == null || blend.heat == null || !blend.anchor.equals(id)) continue;
            double strength = link(blend);
            if (strength > 0) apply(blend, strength);
        }
    }

    private void apply(Trait pair, double strength) {
        switch (pair.heat) {
            case EARLY -> concentrate(EARLY, .12 * strength);
            case MIDDLE -> concentrate(CENTRAL, .12 * strength);
            case LATE -> concentrate(LATE, .12 * strength);
            case SOFTEN -> smear(.28 * strength, -3, -1, 1, 3);
            case SPLIT -> smear(.24 * strength, -7, 7);
        }
        switch (pair.bias) {
            case LEFT -> centre -= 2.5 * strength;
            case RIGHT -> centre += 2.5 * strength;
            case WIDEN -> width += 2.5 * strength;
            case NARROW -> width -= 2.5 * strength;
            case RAISE -> amplitude += .065 * strength;
            case LOWER -> amplitude -= .065 * strength;
            case SAVE_O -> {
                oxygenCost -= .10 * strength;
                promoterCost += .12 * strength;
            }
            case SAVE_P -> {
                promoterCost -= .12 * strength;
                oxygenCost += .10 * strength;
            }
            case RESIST -> {
                headroom += .015 * strength;
                oxygenCost += .10 * strength;
            }
        }
    }

    private void concentrate(double[] peak, double amount) {
        double area = 0;
        for (double value : curve) area += value;
        for (int k = 0; k <= STEPS; k++) curve[k] += amount * (area / curve.length * peak[k] - curve[k]);
    }

    /** Reflect the tails to conserve the integral of the heat profile. */
    private void smear(double amount, int... offsets) {
        double[] spread = new double[curve.length];
        for (int i = 0; i <= STEPS; i++) spread[i] = curve[i] * (1 - amount);
        for (int i = 0; i <= STEPS; i++) {
            for (int d : offsets) {
                int j = Math.abs(i + d);
                spread[j > STEPS ? 2 * STEPS - j : j] += curve[i] * (amount / offsets.length);
            }
        }
        curve = spread;
    }

    private void distributeHeadroom() {
        double excess = 0, available = 0;
        for (int i : order) {
            result.caps[i] = .1 + .002 * fuels[i].stats[3] + headroom;
            double risk = result.shares[i] - result.caps[i];
            if (risk > 0) excess += risk;
            else available += Math.min(-risk, result.shares[i]);
        }
        // A trace fuel cannot donate more spare capacity than its own heat share.
        double moved = Math.min(transfer, Math.min(available, excess));
        result.over = excess - moved;
        if (moved <= 0) return;
        for (int i : order) {
            double risk = result.shares[i] - result.caps[i];
            result.caps[i] += risk > 0 ? moved * risk / excess : -moved * Math.min(-risk, result.shares[i]) / available;
        }
    }

    private static int need(double value, int[] band) {
        int dose = Math.max(1, Math.min(91, (int) Math.round(1e-10 + value)));
        band[0] = (975 * dose + 999) / 1000;
        band[1] = 1025 * dose / 1000;
        return dose;
    }

    private void score() {
        double[] m = result.m;
        double oxygen = 9 + .41 * m[4] + .12 * m[2] + .1 * m[5];
        double promoter = 2 + .115 * m[5]
            + .045 * (100 - m[0])
            + .04 * (100 - m[3])
            + .02 * Math.max(m[2] - 60, 0)
            + .025 * (m[1] - 50);
        result.qo = need(oxygen * (1 - .2 * swap) * (1 + oxygenCost) / oxidizer.strength, result.bandO);
        result.qp = need(promoter * (1 + .32 * swap) * (1 + promoterCost) * oxidizer.promoter, result.bandP);
        double u = (double) recipe.oxy / result.qo - 1, v = (double) recipe.pro / result.qp - 1;
        double scale = 1 + .24 * StrictMath.tanh(2 * u) + .045 * StrictMath.tanh(2 * v);
        double shift = 4.5 * StrictMath.tanh(1.5 * v) * STEPS / 100;
        double c = 50 + .20 * (50 - m[0]) + .12 * (m[5] - 40) + 6 * StrictMath.tanh(2 * u);
        double w = 33 + .23 * (m[1] - 45) + .12 * (m[3] - 70) + 4 * StrictMath.tanh(2 * v);
        double a = 1 + .003 * (m[2] + m[4] - 100) + .52 * StrictMath.tanh(1.8 * v);
        double loss = 0;
        for (int i = 0; i <= STEPS; i++) {
            double t = Math.max(0, Math.min(STEPS, i + shift));
            int k = (int) t;
            result.values[i] = (curve[k] + (t - k) * (curve[Math.min(k + 1, STEPS)] - curve[k])) * scale;
            loss += Math.abs(result.values[i] - result.target[i]);
        }
        result.dev = loss / oxidizer.area;
        ellipse(c, w, a, result.promoterX, result.promoter);
        ellipse(centre, width, amplitude, result.idealPromoterX, result.idealPromoter);
        double idealX = 50 + .9 * (centre - 50), idealY = 50 + 23 * (amplitude - 1);
        double distance = 0, radius = 0;
        for (int i = 0; i < STEPS; i++) {
            distance += StrictMath
                .hypot(result.promoterX[i] - result.idealPromoterX[i], result.promoter[i] - result.idealPromoter[i]);
            radius += StrictMath.hypot(result.idealPromoterX[i] - idealX, result.idealPromoter[i] - idealY);
        }
        result.promoterDev = distance / radius;
        double err = Math.max(0, result.dev - .05), errP = Math.max(0, result.promoterDev - .04);
        double lackO = Math.max(0, Math.abs(u) - .025), lackP = Math.max(0, Math.abs(v) - .025);
        result.perfect = err <= EPSILON && errP <= EPSILON
            && result.over <= EPSILON
            && lackO <= EPSILON
            && lackP <= EPSILON;
        double penalty = square(err / .032) + square(errP / .035)
            + square(result.over / .04)
            + square(lackO / .06)
            + square(lackP / .08);
        result.score = result.perfect ? MAX_MULTIPLIER
            : Math.min(MAX_MULTIPLIER - .1, 1 + (MAX_MULTIPLIER - 1) / (1 + penalty));
    }

    private static void ellipse(double centre, double width, double amplitude, double[] x, double[] y) {
        double cx = 50 + .9 * (centre - 50), cy = 50 + 23 * (amplitude - 1);
        double rx = Math.min(.8 * width, Math.min(cx, 100 - cx) - 3);
        double slope = .52 + .007 * (width - 33);
        double space = Math.min(cy, 100 - cy) - 3;
        double ry = Math.min(7 + 10 * amplitude, Math.sqrt(Math.max(1, square(space) - square(slope * rx))));
        for (int i = 0; i < STEPS; i++) {
            double dx = rx * COS[i];
            x[i] = cx + dx;
            y[i] = cy + slope * dx + ry * SIN[i];
        }
        x[STEPS] = x[0];
        y[STEPS] = y[0];
    }

    private static double square(double value) {
        return value * value;
    }
}
