// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.item.ItemStack;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponEnchantments;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponShotEnchantments;
import com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipPage;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipChart;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipTable;

/** Read the hovered gun, even in NEI. Never create a chamber or assign an inventory pack while rendering. */
public final class WeaponTooltip {

    private WeaponTooltip() {}

    public static String header(JsonObject block, ItemStack gun) {
        WeaponKind kind = PortableWeapons.kind(gun);
        int mode = WeaponController.mode(gun, kind);
        String field = block.has("mimic") && WeaponController.usesMimicPack(gun) ? "mimic" : "text";
        return String.format(
            Locale.ROOT,
            block.get(field)
                .getAsString(),
            damage(kind, mode, gun),
            number(WeaponEnchantments.penetration(kind, gun)),
            WeaponHud.modeLabel(kind, mode),
            kind.capacity,
            number(20D / WeaponMode.interval(kind, mode)));
    }

    private static String damage(WeaponKind kind, int mode, ItemStack gun) {
        String hit = number(WeaponEnchantments.damage(kind, mode, gun));
        return kind == WeaponKind.QLZ04 && mode == WeaponMode.ALTERNATE ? hit + " × " + WeaponMode.FRAGMENTS : hit;
    }

    public static void append(NativeTooltipPage page, JsonObject block, ItemStack stack) {
        WeaponKind kind = PortableWeapons.kind(stack);
        if (kind == null) return;
        List<String> columns = new ArrayList<>();
        block.getAsJsonArray("columns")
            .forEach(e -> columns.add(e.getAsString()));
        if ("weapon.blast".equals(
            block.get("binding")
                .getAsString())) {
            blast(page, stack, columns);
            return;
        }
        int active = WeaponController.mode(stack, kind);
        List<List<String>> rows = new ArrayList<>();
        if (kind == WeaponKind.SINGULARITY) {
            cores(page, block, stack, active, columns, rows);
        } else {
            WeaponShotEnchantments shot = kind == WeaponKind.CONTAINMENT ? new WeaponShotEnchantments(stack) : null;
            for (int mode = 0; mode < WeaponMode.count(kind); mode++) {
                String label = WeaponHud.modeLabel(kind, mode);
                List<String> row = new ArrayList<>();
                row.add(active == mode ? "§b" + label + "§r" : label);
                if (kind == WeaponKind.CONTAINMENT) {
                    boolean beam = mode == WeaponMode.ALTERNATE;
                    double rate = 20D / (beam ? WeaponMode.interval(kind, mode) : EntityContainmentField.PERIOD);
                    if (columns.size() == 5) {
                        row.add(number(shot.radiationDamage(mode)));
                        row.add(number(rate));
                    } else row.add(number(shot.radiationDamage(mode) * rate));
                    row.add(
                        seconds(
                            beam ? WeaponController.BEAM_TICKS
                                : shot.extendedTicks(EntityContainmentField.FIELD_TICKS)));
                    row.add(
                        String.format(
                            Locale.ROOT,
                            cell(block, "ranges", mode),
                            number(beam ? EntityContainmentField.RANGE : shot.fieldRadius())));
                } else {
                    row.add(damage(kind, mode, stack));
                    switch (kind) {
                        case LM12 -> {
                            row.add(number(20D / WeaponMode.lm12Interval(WeaponMode.lm12SpinLimit(mode), mode)));
                            if (columns.size() == 5)
                                row.add(seconds(WeaponMode.lm12SpinStart(mode) / WeaponMode.SPIN_STEP));
                            row.add(cell(block, "lock", mode));
                        }
                        case T20 -> {
                            row.add(number(EntityWeaponProjectile.blastRadius(kind, mode)));
                            row.add(cell(block, "fuses", mode));
                        }
                        case QLZ04 -> {
                            row.add(Integer.toString(WeaponMode.capacity(kind, mode)));
                            row.add(number(1200D / WeaponMode.interval(kind, mode)));
                            if (columns.size() == 5) row.add(
                                mode == WeaponMode.ALTERNATE ? "—"
                                    : number(EntityWeaponProjectile.blastRadius(kind, mode)));
                        }
                        default -> throw new IllegalArgumentException(kind.name());
                    }
                }
                rows.add(row);
            }
        }
        TooltipTable table = TooltipTable.of("", columns, rows)
            .withInputIcons();
        for (int i = 0; i < columns.size(); i++) table = table.align(i, TooltipTable.Alignment.LEFT);
        page.block(table);
    }

    private static void cores(NativeTooltipPage page, JsonObject block, ItemStack stack, int mode, List<String> columns,
        List<List<String>> rows) {
        WeaponShotEnchantments shot = new WeaponShotEnchantments(stack);
        boolean unstable = mode == WeaponMode.ALTERNATE;
        boolean detail = columns.size() == 5;
        String charge = seconds(WeaponMode.UNSTABLE_TICKS);
        if (unstable) {
            columns.subList(1, detail ? 3 : 2)
                .clear();
            page.line(
                String.format(
                    Locale.ROOT,
                    block.get("unstable")
                        .getAsString(),
                    charge));
        } else page.line(
            String.format(
                Locale.ROOT,
                block.get("text")
                    .getAsString(),
                seconds(shot.extendedTicks(EntityWeaponSingularity.PULL_TICKS)),
                charge));
        for (int type = 0; type < 2; type++) {
            boolean critical = type == 1;
            List<String> row = new ArrayList<>();
            row.add(cell(block, "cores", type));
            if (!unstable) {
                row.add(number(shot.pullRadius(critical)));
                if (detail) row.add(number(shot.pullDamage(critical)));
            }
            row.add(number(WeaponShotEnchantments.blastRadius(critical, unstable)));
            double physical = shot.blastDamage(critical, false, unstable),
                magic = shot.blastDamage(critical, true, unstable);
            row.add(detail ? number(physical) + " + " + number(magic) : number(physical + magic));
            rows.add(row);
        }
    }

    private static String cell(JsonObject block, String key, int index) {
        return block.getAsJsonArray(key)
            .get(index)
            .getAsString();
    }

    private static void blast(NativeTooltipPage page, ItemStack stack, List<String> captions) {
        WeaponKind kind = WeaponKind.QLZ04;
        double radius = EntityWeaponProjectile.blastRadius(kind, WeaponMode.STANDARD);
        double[] x = { 0, 1, 1.5, radius };
        double[][] y = new double[2][x.length];
        List<String> names = new ArrayList<>(), values = new ArrayList<>();
        for (int row = 0; row < 2; row++) {
            int mode = row == 0 ? WeaponMode.STANDARD : WeaponMode.DRUM;
            float damage = WeaponEnchantments.damage(kind, mode, stack);
            for (int i = 0; i < x.length; i++)
                y[row][i] = EntityWeaponProjectile.blastDamage(kind, damage, x[i] * x[i]);
            names.add(WeaponHud.modeLabel(kind, mode));
            values.add(number(y[row][2]));
        }
        double peak = Math.max(y[0][0], y[1][0]);
        page.block(
            TooltipChart.lines(captions.get(0), captions.get(1), captions.get(2), x, names, y)
                .range(radius, peak)
                .plot(
                    new double[] { 0, 1, radius },
                    new double[] { 0, peak / 2, peak },
                    x[2],
                    values,
                    new int[] { 0xebb371, 0x7ed5c5 }));
    }

    private static String seconds(int ticks) {
        return number(ticks / 20D);
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString();
    }
}
