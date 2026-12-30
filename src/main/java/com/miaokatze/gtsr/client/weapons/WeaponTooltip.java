// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
            WeaponHud.modeLabel(kind, mode),
            kind.capacity);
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
                    row.add(number(shot.radiationDamage(mode) * rate));
                    if (columns.size() == 6) {
                        row.add(number(shot.radiationDamage(mode)));
                        row.add(number(rate));
                    }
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
                    int interval = kind == WeaponKind.LM12
                        ? WeaponMode.lm12Interval(WeaponMode.lm12SpinLimit(mode), mode)
                        : WeaponMode.interval(kind, mode);
                    row.add(number(20D / interval));
                    row.add(number(WeaponEnchantments.penetration(kind, stack)));
                    if (kind == WeaponKind.QLZ04) row.add(Integer.toString(WeaponMode.capacity(kind, mode)));
                    if (columns.size() > row.size()) {
                        row.add(switch (kind) {
                            case LM12 -> seconds(WeaponMode.lm12SpinStart(mode) / WeaponMode.SPIN_STEP);
                            case T20, QLZ04 -> kind == WeaponKind.QLZ04 && mode == WeaponMode.ALTERNATE ? "—"
                                : number(EntityWeaponProjectile.blastRadius(kind, mode));
                            default -> throw new IllegalArgumentException(kind.name());
                        });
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
