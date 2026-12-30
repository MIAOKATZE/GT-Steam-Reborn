// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import com.github.bsideup.jabel.Desugar;

/** Setpoints in tenths of a percent, heat in hundredths of a warmup tick. */
public final class ThermalCycle {

    private ThermalCycle() {}

    @Desugar
    public record Fuel(int ticks, long rated, long flow) {}

    @Desugar
    public record Setting(int capacity, int pressure) {

        public int packed() {
            return capacity * 1001 + pressure;
        }

        public static Setting unpack(int value) {
            return new Setting(value / 1001, value % 1001);
        }

        public static Setting legacy(int mode) {
            return new Setting(mode % 3 * 350, mode >= 3 ? 500 : 0);
        }

        public Setting {
            if (capacity < 0 || capacity > 1000 || pressure < 0 || pressure > 1000)
                throw new IllegalArgumentException("setpoint");
        }

        public double capacityMJ() {
            return (capacity + 100) / 100d;
        }

        public double pressureMPa() {
            return pressure / 50d;
        }

        public Setting withCapacity(double mj) {
            return new Setting((int) Math.round(mj * 100) - 100, pressure);
        }

        public Setting withPressure(double mpa) {
            return new Setting(capacity, (int) Math.round(mpa * 50));
        }

        private double p() {
            return pressure / 1000d;
        }

        public int mode() {
            return (capacity >= 700 ? 2 : capacity >= 350 ? 1 : 0) + (pressure >= 500 ? 3 : 0);
        }

        public int cost() {
            return (1 + 2 * (mode() % 3)) * (mode() >= 3 ? 1000 : 1);
        }

        public double peak() {
            return 1 + (capacity + pressure) / 1000d;
        }

        public double maxHeatMJ() {
            return 1000 * peak();
        }

        public int duration(Fuel f) {
            return (int) (((long) f.ticks * (4000 - capacity - pressure) + 3999) / 4000);
        }

        // Round up once to the first game tick at full temperature.
        public int warmupTicks() {
            return ((1000 + 3 * capacity) * (2000 + pressure) + 4999) / 5000;
        }

        public double warmup() {
            return warmupTicks() / 20d;
        }

        public long coolantUnits(Fuel f) {
            return f.flow() * (2000L + capacity) * (1000L + pressure);
        }

        public double coolant(Fuel f) {
            return coolantUnits(f) / 2000000d;
        }

        public int heat(int heat) {
            return Math.min(warmupTicks() * 100, heat + 100);
        }

        public int cool(int heat) {
            return Math.max(0, heat - warmupTicks());
        }

        public double temperature(int heat) {
            return Math.min(100, heat / (double) warmupTicks());
        }

        public int remap(int elapsed, int oldTicks, Fuel f) {
            int ticks = duration(f);
            return (int) Math.min(ticks - 1, ((long) elapsed * ticks + oldTicks - 1) / oldTicks);
        }

        public double outputFraction(double temperature) {
            double progress = temperature / 100d;
            if (progress >= 1) return 1;
            if (progress <= 0) return 0;
            double fast = Math.log1p(9 * progress) / Math.log(10);
            double slow = Math.expm1(3 * progress) / Math.expm1(3);
            return Math.min(Math.nextDown(1d), fast * (1 - p()) + slow * p());
        }

        public long steamAt(Fuel f, double temperature) {
            long maximum = f.rated() * (1000L + capacity + pressure) / (1000L * cost());
            return (long) Math.floor(maximum * outputFraction(temperature));
        }
    }

}
