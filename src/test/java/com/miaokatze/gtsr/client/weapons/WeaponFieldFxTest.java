// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.weapons.Effect;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponMode;

class WeaponFieldFxTest {

    @Test
    void oneTrayCyclePerCellIncludingTheTwelveTickPreposition() {
        Snapshot state = new Snapshot();
        state.shotInterval = 4;
        state.shotSerial = 1;
        state.mode = WeaponMode.ALTERNATE;
        state.reserve = 1;
        state.chargeTicks = 1;
        for (int t = 0; t < 120; t++) {
            state.beamTicks = 120 - t;
            state.shotAge = t % 4;
            assertEquals(t >= 108 ? t - 120 : Math.min(16, t), ContainmentModel.cellAge(state, 0), 1e-6);
        }
        state.chargeTicks = 0;
        assertEquals(16, ContainmentModel.cellAge(state, 0), 1e-6);
        state.chargeTicks = 1;
        state.reserve = 0;
        assertEquals(16, ContainmentModel.cellAge(state, 0), 1e-6);
        for (int i = 30; i < 100; i++) {
            float age = i / 10f;
            assertTrue(
                ContainmentModel.spent(age)
                    .squareDistanceTo(ContainmentModel.incoming(age)) > .09);
        }
        assertEquals(
            0,
            ContainmentModel.incoming(12)
                .lengthVector(),
            1e-6);
    }

    @Test
    void debrisAcceleratesInwardAndStopsAtTheBlackCenter() {
        for (double radius : new double[] { .086, .127, .56, .82 }) {
            double reach = radius < .2 ? .47 : 12;
            double previous = PortableSingularityRenderer.debrisRadius(radius, reach, 0);
            assertTrue(previous < reach);
            double speed = 0;
            for (int i = 1; i <= 100; i++) {
                double r = PortableSingularityRenderer.debrisRadius(radius, reach, i / 100D);
                assertTrue(previous - r > speed);
                speed = previous - r;
                previous = r;
            }
            assertEquals(radius, previous, 1e-9);
        }
    }

    @Test
    void theFloorMarkIsTheActualSphericalSliceAndDisappearsBeyondEitherPole() {
        for (int r = 16; r <= 32; r++) {
            for (double y = -r - 1; y <= r + 1; y += .125) {
                double edge = ContainmentFieldRenderer.groundRadius(r, y);
                if (Math.abs(y) >= r) assertEquals(0, edge, 1e-9);
                else assertEquals(r * r, edge * edge + y * y, 1e-9);
            }
        }
    }

    @Test
    void aNewWallMustHideFurtherContactsWithoutRescalingTheVisibleOnes() {
        double range = EntityContainmentField.RANGE;
        assertFalse(ContainmentBeam.stoppedEarly(range * range - 1e-6));
        assertTrue(ContainmentBeam.stoppedEarly((range - .01) * (range - .01)));
        for (int i = 1; i < 100; i++) {
            double fraction = i / 100D;
            double visible = ContainmentBeam.contactPosition(fraction, range, range / 2);
            if (i >= 50) assertEquals(-1, visible, 1e-9);
            else assertEquals(range * fraction, range / 2 * visible, 1e-9);
        }
    }

    @Test
    void aPaidLocalBeamCoversTheObserved546msReceiptGapWithoutExtendingItself() {
        Effect receipt = new Effect();
        receipt.mode = WeaponMode.ALTERNATE;
        ContainmentBeam beam = new ContainmentBeam(null, receipt);
        for (beam.age = 0; beam.age <= 17; beam.age++) {
            beam.sustain(84);
            if (beam.age < 12) assertEquals(1, beam.strength(.99F), 1e-9);
            if (beam.age == 17) assertEquals(0, beam.strength(0), 1e-9);
        }
        beam.refresh(receipt);
        beam.sustain(80);
        beam.age = 1;
        beam.release();
        beam.sustain(79);
        beam.age = 5;
        assertEquals(0, beam.strength(0), 1e-9);
        beam.refresh(receipt);
        beam.sustain(2);
        beam.age = 2 * ContainmentBeam.INTERVAL + 1;
        assertEquals(0, beam.strength(0), 1e-9);
    }

    @Test
    void anUntrackedShooterCanLoseOneReceiptButCannotLeaveAPermanentBeam() {
        Effect receipt = new Effect();
        receipt.mode = WeaponMode.ALTERNATE;
        receipt.ejectZ = EntityContainmentField.RANGE;
        ContainmentBeam beam = new ContainmentBeam(null, receipt);
        beam.age = ContainmentBeam.INTERVAL;
        assertEquals(1, beam.strength(0), 1e-9);
        beam.age = 2 * ContainmentBeam.INTERVAL + 1;
        assertEquals(0, beam.strength(0), 1e-9);
        beam.refresh(receipt);
        beam.release();
        assertTrue(beam.released);
        for (int i = 0; i < 4; i++) {
            beam.release();
            beam.age++;
        }
        assertEquals(0, beam.strength(0), 1e-9);
        beam.refresh(receipt);
        assertFalse(beam.released);
        assertEquals(1, beam.strength(0), 1e-9);
    }
}
