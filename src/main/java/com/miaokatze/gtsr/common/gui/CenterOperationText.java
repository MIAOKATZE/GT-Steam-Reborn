// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.util.Locale;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidRegistry;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.miaokatze.gtsr.common.machine.orecenter.IdleReason;

/** Common labels and header status pill formatting for the synchronized server totals shown by center interfaces. */
final class CenterOperationText {

    static final int ROWS = 14;
    private static final String[] BOOSTS = { "speed", "parallel", "yield", "secondary" };

    /** Color-coded header status pill describing operational state / IdleReason. */
    static final class StatusPill {

        static final int GREEN_BG = 0xFF1F4732, GREEN_BORDER = 0xFF55B87B, GREEN_TEXT = 0xFFD5F5E1;
        static final int AMBER_BG = 0xFF4F3B1B, AMBER_BORDER = 0xFFE0A94B, AMBER_TEXT = 0xFFFFE7BA;
        static final int RED_BG = 0xFF5A2226, RED_BORDER = 0xFFD95B5B, RED_TEXT = 0xFFFFD4D4;

        final String label;
        final String tooltip;
        final int bgColor;
        final int borderColor;
        final int textColor;

        StatusPill(String label, String tooltip, int bgColor, int borderColor, int textColor) {
            this.label = label;
            this.tooltip = tooltip;
            this.bgColor = bgColor;
            this.borderColor = borderColor;
            this.textColor = textColor;
        }
    }

    private CenterOperationText() {}

    static String moduleName(String key) {
        String translation = "gtsr.ore_center.graph.assembly.short." + key;
        return StatCollector.canTranslate(translation) ? StatCollector.translateToLocal(translation) : key;
    }

    private static String diagnosticDetail(NBTTagCompound state) {
        String detail = state.getString("IdleDetail");
        return "MISSING_MODULE_FOR_STEP".equals(state.getString("IdleReason")) ? moduleName(detail) : detail;
    }

    static StatusPill statusPill(NBTTagCompound state) {
        if (state == null || state.hasNoTags()) {
            return new StatusPill(
                local("pill.loading"),
                local("pill.sync"),
                StatusPill.AMBER_BG,
                StatusPill.AMBER_BORDER,
                StatusPill.AMBER_TEXT);
        }
        int sectors = Integer.bitCount(state.getInteger("Sectors"));
        if (state.getInteger("PortLimit") > 0 && state.getInteger("Ports") > state.getInteger("PortLimit")) {
            String msg = local("native.port_limit", state.getInteger("Ports"), state.getInteger("PortLimit"));
            return new StatusPill(
                local("pill.ports"),
                msg,
                StatusPill.RED_BG,
                StatusPill.RED_BORDER,
                StatusPill.RED_TEXT);
        }
        if (state.getBoolean("CheckingFormation")) {
            return new StatusPill(
                local("pill.check"),
                local("native.rechecking"),
                StatusPill.AMBER_BG,
                StatusPill.AMBER_BORDER,
                StatusPill.AMBER_TEXT);
        }
        if (!state.getBoolean("Formed")) {
            String msg = local(sectors == 0 ? "native.unformed" : "native.ports");
            return new StatusPill(
                local("pill.unformed"),
                msg,
                StatusPill.RED_BG,
                StatusPill.RED_BORDER,
                StatusPill.RED_TEXT);
        }
        if (state.getBoolean("PaymentFault")) {
            String stage = CenterGraphGui.faultSummary(state);
            String faultId = state.hasKey("FaultId") ? state.getString("FaultId") : "";
            String prefix = faultId.length() >= 8 ? faultId.substring(0, 8) : faultId;
            String detail = prefix.isEmpty() ? stage : stage + " #" + prefix;
            return new StatusPill(
                local("pill.fault", stage),
                local("pill.quarantined", detail),
                StatusPill.RED_BG,
                StatusPill.RED_BORDER,
                StatusPill.RED_TEXT);
        }
        String idleReason = state.hasKey("IdleReason") ? state.getString("IdleReason") : "";
        String idleReasonKey = state.hasKey("IdleReasonKey") ? state.getString("IdleReasonKey") : "";
        String idleDetail = diagnosticDetail(state);
        long idleRequiredEut = state.hasKey("IdleRequiredEut") ? state.getLong("IdleRequiredEut") : 0L;
        long idleAvailableEut = state.hasKey("IdleAvailableEut") ? state.getLong("IdleAvailableEut") : 0L;
        if (!idleReason.isEmpty() && !"NONE".equalsIgnoreCase(idleReason) && !"RUNNING".equalsIgnoreCase(idleReason)) {
            return pillForIdleReason(idleReason, idleReasonKey, idleDetail, idleRequiredEut, idleAvailableEut);
        }
        if (state.getBoolean("Active")) {
            String detail = state.getInteger("Duration") > 0
                ? local(
                    "pill.running") + " (" + state.getInteger("Elapsed") + "/" + state.getInteger("Duration") + " t)"
                : local("pill.running");
            return new StatusPill(
                local("pill.running"),
                detail,
                StatusPill.GREEN_BG,
                StatusPill.GREEN_BORDER,
                StatusPill.GREEN_TEXT);
        }
        if (state.getInteger("Installed") <= 0) {
            return new StatusPill(
                local("pill.no_modules"),
                local("pill.install"),
                StatusPill.AMBER_BG,
                StatusPill.AMBER_BORDER,
                StatusPill.AMBER_TEXT);
        }
        if (state.getInteger("Graphs") <= 0) {
            return new StatusPill(
                local("pill.no_chains"),
                local("pill.add"),
                StatusPill.AMBER_BG,
                StatusPill.AMBER_BORDER,
                StatusPill.AMBER_TEXT);
        }
        return new StatusPill(
            local("pill.idle"),
            local("pill.wait"),
            StatusPill.AMBER_BG,
            StatusPill.AMBER_BORDER,
            StatusPill.AMBER_TEXT);
    }

    private static StatusPill pillForIdleReason(String rawReason, String reasonKey, String detail, long requiredEut,
        long availableEut) {
        IdleReason parsed = IdleReason.fromName(rawReason);
        String resolvedKey = !reasonKey.isEmpty() ? reasonKey : parsed.translationKey;
        String translated = StatCollector.canTranslate(resolvedKey) ? StatCollector.translateToLocal(resolvedKey)
            : tryLocal(
                "idle_reason." + rawReason.trim()
                    .toLowerCase(Locale.ROOT));
        String label = translated != null ? translated : humanizeIdleReason(rawReason);
        String tip = !detail.isEmpty() ? label + " (" + detail + ")" : label;
        if (requiredEut > 0L && detail.isEmpty()) {
            tip = label + " (" + format(requiredEut) + " EU/t > " + format(availableEut) + " EU/t)";
        }
        return parsed.isError()
            ? new StatusPill(label, tip, StatusPill.RED_BG, StatusPill.RED_BORDER, StatusPill.RED_TEXT)
            : new StatusPill(label, tip, StatusPill.AMBER_BG, StatusPill.AMBER_BORDER, StatusPill.AMBER_TEXT);
    }

    private static String humanizeIdleReason(String raw) {
        String[] parts = raw.replace('-', '_')
            .split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) sb.append(
                part.substring(1)
                    .toLowerCase(Locale.ROOT));
        }
        return sb.length() == 0 ? local("pill.idle") : sb.toString();
    }

    private static String tryLocal(String suffix) {
        String full = "gtsr.ore_center.status." + suffix;
        return StatCollector.canTranslate(full) ? StatCollector.translateToLocal(full) : null;
    }

    static String line(NBTTagCompound state, int index) {
        return line(state, index, false);
    }

    static String nativeLine(NBTTagCompound state, int index) {
        return line(state, index, true) + EnumChatFormatting.RESET;
    }

    static String nativeDiagnosticLine(NBTTagCompound state) {
        if (state == null || state.hasNoTags()) {
            return EnumChatFormatting.YELLOW + local("native.diagnostic", EnumChatFormatting.WHITE + "...")
                + EnumChatFormatting.RESET;
        }
        if (state.getBoolean("PaymentFault")) {
            String stage = CenterGraphGui.faultSummary(state);
            String faultId = state.hasKey("FaultId") ? state.getString("FaultId") : "";
            String prefix = faultId.length() >= 8 ? faultId.substring(0, 8) : faultId;
            String detail = prefix.isEmpty() ? stage : stage + " #" + prefix;
            return EnumChatFormatting.YELLOW + local("native.diagnostic", EnumChatFormatting.RED + detail)
                + EnumChatFormatting.RESET;
        }
        String rawReason = state.hasKey("IdleReason") ? state.getString("IdleReason") : "";
        String reasonKey = state.hasKey("IdleReasonKey") ? state.getString("IdleReasonKey") : "";
        String detail = diagnosticDetail(state);
        long requiredEut = state.hasKey("IdleRequiredEut") ? state.getLong("IdleRequiredEut") : 0L;
        long availableEut = state.hasKey("IdleAvailableEut") ? state.getLong("IdleAvailableEut") : 0L;
        if (rawReason.isEmpty()) {
            StatusPill pill = statusPill(state);
            EnumChatFormatting color = pill.bgColor == StatusPill.GREEN_BG ? EnumChatFormatting.GREEN
                : pill.bgColor == StatusPill.RED_BG ? EnumChatFormatting.RED : EnumChatFormatting.YELLOW;
            return EnumChatFormatting.YELLOW + local("native.diagnostic", color + pill.label)
                + EnumChatFormatting.RESET;
        }
        IdleReason parsed = IdleReason.fromName(rawReason);
        String resolvedKey = !reasonKey.isEmpty() ? reasonKey : parsed.translationKey;
        String translated = StatCollector.canTranslate(resolvedKey) ? StatCollector.translateToLocal(resolvedKey)
            : tryLocal(
                "idle_reason." + rawReason.trim()
                    .toLowerCase(Locale.ROOT));
        String label = translated != null ? translated : humanizeIdleReason(rawReason);
        if (detail.isEmpty() && requiredEut > 0L) {
            detail = format(requiredEut) + " EU/t > " + format(availableEut) + " EU/t";
        }
        EnumChatFormatting color = parsed == IdleReason.RUNNING ? EnumChatFormatting.GREEN
            : parsed.isError() ? EnumChatFormatting.RED : EnumChatFormatting.YELLOW;
        if (!detail.isEmpty() && parsed != IdleReason.RUNNING) {
            return EnumChatFormatting.YELLOW
                + local("native.diagnostic_detail", color + label, EnumChatFormatting.WHITE + detail)
                + EnumChatFormatting.RESET;
        }
        return EnumChatFormatting.YELLOW + local("native.diagnostic", color + label) + EnumChatFormatting.RESET;
    }

    private static String line(NBTTagCompound state, int index, boolean nativeGui) {
        int duration = state.getInteger("Duration");
        long steamUnits = steamUnits(state), energy = state.getLong("Energy");
        int tier = state.getInteger("Tier");
        int sectors = Integer.bitCount(state.getInteger("Sectors"));
        String tierName = tier >= 0 && tier < 6
            ? StatCollector.translateToLocal("gtsr.ore_center.graph.terminal.tier." + tier)
            : "–";
        String white = nativeGui ? EnumChatFormatting.WHITE.toString() : "";
        String yellow = nativeGui ? EnumChatFormatting.YELLOW.toString() : "";
        return switch (index) {
            case 0 -> nativeGui
                ? yellow + local(
                    "native.structure",
                    structureState(state, sectors),
                    EnumChatFormatting.GOLD + tierName,
                    white + sectors)
                : local("overview", tierName, sectors, state.getInteger("Installed"), state.getInteger("Graphs"));
            case 1 -> nativeGui
                ? yellow + local("native.modules", white + state.getInteger("Installed"), state.getInteger("Graphs"))
                : local("progress", state.getInteger("Elapsed"), duration, format(state.getLong("Power")));
            case 2 -> yellow + local(
                "steam",
                white + format(peak(state, "SteamPeak", steamUnits)),
                format(steamUnits),
                (nativeGui ? EnumChatFormatting.AQUA.toString() : "") + fluidName(state.getString("SteamFluid")));
            case 3 -> yellow + local(
                "energy",
                white + format(duration > 0 ? peak(state, "EnergyPeak", energy) : 0),
                format(state.getLong("Power")));
            case 8 -> yellow + local(
                "capacity",
                white + (state.getInteger("TotalParallel") == 0 ? "—" : format(state.getInteger("TotalParallel"))),
                state.getInteger("TotalParallel") == 0 ? "—" : format(state.getInteger("PowerParallel")),
                format(state.getInteger("UsedParallel")));
            case 9 -> yellow + local(
                "weighted",
                white + String.format(Locale.ROOT, "%.6f", state.getDouble("WeightedTicks")),
                format(state.getInteger("BatchModifier")));
            case 10 -> !state.getBoolean("BillBreakdownKnown") ? local("legacy_bill")
                : yellow + local(
                    "processing",
                    white + format(state.getLong("ProcessingEnergy")),
                    format(state.getLong("ProcessingSteam")));
            case 11 -> !state.getBoolean("BillBreakdownKnown") ? local("legacy_bill")
                : yellow + local(
                    "maintenance",
                    white + format(state.getLong("MaintenanceEnergy")),
                    format(state.getLong("MaintenanceSteam")));
            case 12 -> yellow + local(
                state.getBoolean("Batched") ? "batch_window" : "ordinary_window",
                white + format(duration),
                format(state.getInteger("BatchCapacity")));
            case 13 -> yellow + local(
                "batch_doses",
                white + format(state.getInteger("BatchRoots")),
                format(state.getInteger("BatchRounds")));
            default -> {
                int boost = index - 4;
                NBTTagCompound cost = state.getTagList("BoostCosts", 10)
                    .getCompoundTagAt(boost);
                String fluid = fluidName(cost.getString("FluidName"));
                int amount = cost.getInteger("Amount");
                int rounds = state.getInteger("BatchRounds");
                String line = yellow + local(
                    BOOSTS[boost],
                    (nativeGui ? EnumChatFormatting.AQUA.toString() : "") + fluid,
                    white + format(amount));
                yield rounds > 0 && amount > 0 ? line + local("charged_rounds", format(rounds)) : line;
            }
        };
    }

    private static String structureState(NBTTagCompound state, int sectors) {
        if (state.getInteger("PortLimit") > 0 && state.getInteger("Ports") > state.getInteger("PortLimit"))
            return EnumChatFormatting.RED
                + local("native.port_limit", state.getInteger("Ports"), state.getInteger("PortLimit"));
        if (state.getBoolean("CheckingFormation")) return EnumChatFormatting.YELLOW + local("native.rechecking");
        if (state.getBoolean("Formed")) return EnumChatFormatting.GREEN + local("native.formed");
        return EnumChatFormatting.RED + local(sectors == 0 ? "native.unformed" : "native.ports");
    }

    private static String fluidName(String id) {
        var fluid = FluidRegistry.getFluidStack(id, 1);
        return fluid == null ? "-" : fluid.getLocalizedName();
    }

    static long steamUnits(NBTTagCompound state) {
        return state.hasKey("SteamUnits") ? state.getLong("SteamUnits")
            : ceilDivide(state.getLong("Steam"), Math.max(1, state.getInteger("SteamDensity")));
    }

    static long peak(NBTTagCompound state, String key, long total) {
        int duration = state.getInteger("Duration");
        return state.hasKey(key) ? state.getLong(key) : duration <= 0 ? 0 : ceilDivide(total, duration);
    }

    static long ceilDivide(long total, long divisor) {
        return total / divisor + (total % divisor == 0 ? 0 : 1);
    }

    private static String format(long value) {
        return NumberFormatUtil.formatNumber(value);
    }

    private static String local(String key, Object... args) {
        return StatCollector.translateToLocalFormatted("gtsr.ore_center.status." + key, args);
    }
}
