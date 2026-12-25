// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.ContractSupport.check;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;

/** Run the actual world mesh builder without a display, GL context or Minecraft instance. */
public final class BossFieldContracts {

    private BossFieldContracts() {}

    public static void verify() {
        BossFieldMesh mesh = new BossFieldMesh((x, y, z) -> y);
        CombatGeometry[] footprints = { new CombatGeometry(CombatGeometry.CIRCLE, -12, 84, 6, 0, 0, 3, 0),
            new CombatGeometry(CombatGeometry.RING, -12, 84, 6, 0, 0, 16, 12),
            new CombatGeometry(CombatGeometry.LINE, -44, 84, -12, 42, 4, 1.3, 0),
            new CombatGeometry(CombatGeometry.CONE, -12, 84, 6, -6, -8, 17, 0),
            new CombatGeometry(CombatGeometry.POINT, -12, 84, 6, 0, 0, 4, 0),
            new CombatGeometry(CombatGeometry.RING, -12, 84, 6, 0, 0, 46, 15),
            new CombatGeometry(CombatGeometry.CHAIN, -44, 84, -12, 42, 4, 5, 0) };
        for (Style style : Style.values()) for (int skill = 1; skill <= 10; skill++)
            for (CombatGeometry g : footprints) for (int step = 0; step < 8; step++) {
                boolean compact = (step & 1) != 0;
                int stage = step / 4, age = step % 4 < 2 ? 1 : 38;
                mesh.build(style, g, skill, stage, age, 40, compact, 3, 4);
                mesh.flight(2, 94, 6, 44 + age, style == Style.COURT ? 1 : step % 5 + 1);
                check(
                    mesh.fill > 0 && mesh.fill % 6 == 0
                        && mesh.solid > mesh.fill
                        && mesh.solid % 3 == 0
                        && mesh.size > mesh.solid
                        && mesh.size % 3 == 0,
                    "missing floor or cast triangles");
                check(
                    mesh.size <= (compact ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT),
                    "excessive boss vertex budget");
                boolean domain = style == Style.ROYAL && skill == 4 && g.shape == CombatGeometry.CIRCLE;
                for (int i = 0; i < mesh.size; i++) {
                    if (!Double.isFinite(mesh.x[i] + mesh.y[i] + mesh.z[i]) || !Float.isFinite(mesh.alpha[i])
                        || mesh.alpha[i] < 0
                        || mesh.alpha[i] > 1) throw new AssertionError("nonfinite or invalid boss vertex");
                    if (i >= mesh.solid) continue;
                    if ((i < mesh.fill) != (mesh.rgb[i] == style.base))
                        throw new AssertionError("floor material overlaps a boundary or misses warning triangles");
                    double x = mesh.x[i], z = mesh.z[i];
                    if (domain) {
                        double dx = Math.max(0, Math.abs(x - g.x) - 3), dz = Math.max(0, Math.abs(z - g.z) - 4);
                        if (dx * dx + dz * dz > 9.000001) throw new AssertionError("outside body perimeter");
                    } else {
                        // Probe a tiny step toward an interior point to allow floating-point boundary error.
                        double u = g.x, v = g.z;
                        if (g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN
                            || g.shape == CombatGeometry.CONE) {
                            u += (g.tx - g.x) * .5;
                            v += (g.tz - g.z) * .5;
                        }
                        if (!g.contains(x + (u - x) * 1e-7, g.y, z + (v - z) * 1e-7))
                            throw new AssertionError("outside locked geometry " + g.shape);
                    }
                    if (g.inner > 0) {
                        int j = i % 3 == 2 ? i - 2 : i + 1;
                        double dx = (x + mesh.x[j]) / 2 - g.x, dz = (z + mesh.z[j]) / 2 - g.z;
                        if (Math.hypot(dx, dz) < g.inner - 1e-6) throw new AssertionError("tinted inner refuge");
                    }
                }
            }
        // An incoming spore must leave the reticle and floor readable all the way through contact.
        float last = 0;
        for (int step = 0; step <= 28; step++) {
            mesh.build(Style.HIVE, footprints[4], 1, 0, 40, 40, true, 0, 0);
            int footprint = mesh.size;
            mesh.eye(-12 + step * .25, 84.45, 6);
            mesh.flight(2, 94, 6, 40, 0);
            float opacity = mesh.size == footprint ? 0 : mesh.alpha[footprint + 2];
            check(mesh.size >= footprint && opacity >= last, "fading spore changed the floor or reversed opacity");
            check(step > 4 || opacity == 0, "near spore covers the camera");
            check(step < 20 || Math.abs(opacity - .67F) < .001F, "distant spore vanished");
            last = opacity;
        }
        // Summoned echoes also produce bursts, including directly above the camera.
        mesh.eye(0, 70, 0);
        for (int axis = 0; axis < 3; axis++) {
            double previous = 0;
            for (int i = 0; i <= 56; i++) {
                double d = .125 * i;
                double gain = mesh.airVisibility(axis == 0 ? d : 0, 70 + (axis == 1 ? d : 0), axis == 2 ? d : 0, 1.15);
                check(gain >= previous && gain <= 1, "squad impact fade is discontinuous");
                check(d > 1.25 || gain == 0, "close impact obscures reticle");
                check(d < 5 || gain == 1, "distant squad impact faded out");
                previous = gain;
            }
        }
        mesh.build(Style.COURT, footprints[2], 4, 0, 12, 52, false, 2, 2);
        int fixed = mesh.size;
        mesh.flight(2, 94, 6, 0, 0);
        check(mesh.size == fixed, "stationary strike has tracking brackets");
        mesh.flight(2, 94, 6, 0, 1);
        check(mesh.size > fixed, "moving strike lacks tracking brackets");
        mesh.build(Style.MIRROR, footprints[4], 7, 0, 12, 29, false, 2, 2);
        int rewind = mesh.size;
        mesh.build(Style.MIRROR, footprints[4], 8, 0, 12, 29, false, 2, 2);
        check(mesh.size > rewind, "forecast missing its second hand");
        mesh.build(Style.MIRROR, footprints[2], 2, 1, 12, 12, false, 2, 2);
        check(mesh.size == 0 && mesh.fill == 0 && mesh.solid == 0, "impact lingers beyond its server duration");
    }
}
