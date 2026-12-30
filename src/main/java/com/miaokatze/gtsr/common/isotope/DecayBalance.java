// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import java.math.BigDecimal;
import java.math.BigInteger;

/** One independently metered parent and its output buffer. Counts are items or millibuckets. */
public final class DecayBalance {

    private static final int BITS = 192;
    private static final BigInteger SCALE = BigInteger.ONE.shiftLeft(BITS);
    private static final BigInteger MASK = SCALE.subtract(BigInteger.ONE);
    private static final BigInteger LN2 = new BigInteger("b17217f7d1cf79abc9e3b39803f2f6af40f343267298b62d", 16);

    private final int inputUnit, outputUnit;
    private final double halfLife;
    private long stock, output;
    private BigInteger carry = BigInteger.ZERO;
    private int cachedRate;
    private BigInteger fraction;

    public DecayBalance(double halfLife, boolean fluid, boolean fluidProduct) {
        if (!Double.isFinite(halfLife) || halfLife <= 0) throw new IllegalArgumentException("halfLife");
        this.halfLife = halfLife;
        inputUnit = fluid ? 1000 : 1;
        outputUnit = fluidProduct ? 1000 : 1;
    }

    public long stock() {
        return stock;
    }

    public long output() {
        return output;
    }

    public double progress() {
        return Math.scalb(carry.doubleValue(), -BITS);
    }

    public byte[] credit() {
        return carry.toByteArray();
    }

    public void restore(long stock, long output, byte[] bytes) {
        if (stock < 0 || output < 0 || bytes.length > 25) throw new IllegalArgumentException("balance");
        BigInteger credit = new BigInteger(1, bytes);
        if (credit.bitLength() > BITS) throw new IllegalArgumentException("credit");
        this.stock = stock;
        this.output = output;
        carry = credit;
    }

    public void deposit(long amount) {
        if (amount < 0 || amount > Long.MAX_VALUE - stock) throw new IllegalArgumentException("deposit");
        stock += amount;
    }

    public void withdraw(long amount, boolean product) {
        if (amount < 0 || amount > (product ? output : stock)) throw new IllegalArgumentException("withdraw");
        if (product) output -= amount;
        else {
            stock -= amount;
            if (!available()) carry = BigInteger.ZERO;
        }
    }

    public int speed(boolean critical) {
        if (stock == 0) return 0;
        long units = 1 + (stock - 1) / inputUnit;
        int doublings = 63 - Long.numberOfLeadingZeros(units);
        return (16 + 4 * doublings) * (critical ? 4 : 1);
    }

    // Split 2^(-rate/H) into 2^-k / exp(x), 0 <= x < ln(2). Positive Taylor terms
    // avoid cancellation, and fixed-point arithmetic keeps every inventory bit.
    private BigInteger ratio(int rate) {
        if (cachedRate == rate) return fraction;
        BigDecimal h = BigDecimal.valueOf(halfLife);
        if (h.scale() < 0) h = h.setScale(0);
        BigInteger[] quotient = BigDecimal.valueOf(rate)
            .scaleByPowerOfTen(h.scale())
            .toBigIntegerExact()
            .divideAndRemainder(h.unscaledValue());
        BigInteger result = MASK;
        if (quotient[0].compareTo(BigInteger.valueOf(BITS)) < 0) {
            BigInteger x = LN2.multiply(quotient[1])
                .divide(h.unscaledValue());
            BigInteger sum = SCALE, term = SCALE;
            for (int i = 1; term.signum() != 0; i++) {
                term = term.multiply(x)
                    .shiftRight(BITS)
                    .divide(BigInteger.valueOf(i));
                sum = sum.add(term);
            }
            BigInteger divisor = sum.shiftLeft(quotient[0].intValue());
            result = MASK.subtract(
                SCALE.shiftLeft(BITS)
                    .subtract(BigInteger.ONE)
                    .divide(divisor));
        }
        cachedRate = rate;
        fraction = result;
        return result;
    }

    public boolean available() {
        return stock >= inputUnit;
    }

    /** Simulate or commit one second. Never consume partial buckets or credit a blocked output. */
    public boolean step(boolean critical, boolean commit) {
        if (!available()) return false;
        long room = (Long.MAX_VALUE - output) / outputUnit;
        if (room == 0) return false;
        long units = stock / inputUnit;
        if (!commit && room >= units) return true;
        BigInteger total = ratio(speed(critical)).multiply(BigInteger.valueOf(units))
            .add(carry);
        long decays = total.shiftRight(BITS)
            .longValueExact();
        if (decays > room) return false;
        if (commit) {
            stock -= decays * inputUnit;
            output += decays * outputUnit;
            carry = decays == units ? BigInteger.ZERO : total.and(MASK);
        }
        return true;
    }
}
