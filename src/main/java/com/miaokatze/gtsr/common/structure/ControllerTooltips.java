// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.structure.MachineShape.PieceSummary;
import com.miaokatze.gtsr.common.structure.MachineShape.Summary;

import gregtech.api.casing.Casings;
import gregtech.api.util.MultiblockTooltipBuilder;

/** Shared native structure page and GT deprecation marker for the transition. */
public final class ControllerTooltips {

    private static final String PREFIX = "gtsr.tooltip.transition.";
    private static final String STRUCTURE = PREFIX + "structure.";

    public enum Conversion {
        CONTROLLER,
        CLUSTER,
        MODULE
    }

    private ControllerTooltips() {}

    public static String deprecationText() {
        return StatCollector
            .translateToLocalFormatted("GT5U.MBTT.Deprecated", StatCollector.translateToLocal(PREFIX + "removal"));
    }

    public static String conversionText(Conversion conversion) {
        return StatCollector.translateToLocal(
            PREFIX + "nei."
                + conversion.name()
                    .toLowerCase(Locale.ROOT));
    }

    /** The previous controller retains its original structure section. */
    public static boolean addReviewedStructure(MultiblockTooltipBuilder tooltip, String name,
        ControllerRevision revision) {
        if (!ControllerRevision.isNew(name)) {
            return false;
        }

        Summary summary = MachineShape.of(revision)
            .summary();
        PieceSummary first = summary.minimum();
        PieceSummary last = summary.maximum();
        tooltip.beginVariableStructureBlock(
            first.width(),
            last.width(),
            first.height(),
            last.height(),
            first.depth(),
            last.depth(),
            false);
        tooltip.addController(
            StatCollector.translateToLocalFormatted(
                STRUCTURE + "anchor",
                first.offsets()
                    .a(),
                first.height() - 1
                    - first.offsets()
                        .b(),
                first.offsets()
                    .c()));
        String[] instructions = StatCollector.translateToLocal(
            STRUCTURE + revision.name()
                .toLowerCase(Locale.ROOT))
            .split("[|]");
        tooltip.addStructureInfo(EnumChatFormatting.GRAY + instructions[0]);
        addPorts(tooltip, revision, summary);
        for (String part : new String[] { "pipe", "gear_box", "firebox", "frame" }) {
            if (count(last, part) > 0) {
                tooltip.addCasing(
                    range(first, last, part),
                    StatCollector.translateToLocal("gtsr.tooltip.shared." + part),
                    false);
            }
        }
        addWindows(tooltip, revision, first);
        for (int i = 1; i < instructions.length; i++)
            tooltip.addStructureInfo(EnumChatFormatting.GRAY + instructions[i]);
        int airMin = count(first, "air");
        int airMax = count(last, "air");
        if (airMax > 0) line(tooltip, "air", range(airMin, airMax));
        int seats = count(first, "singularity");
        if (seats > 0) line(tooltip, seats == 1 ? "focus" : "double_focus");
        addSubChannels(tooltip, revision);
        return true;
    }

    private static void addSubChannels(MultiblockTooltipBuilder tooltip, ControllerRevision revision) {
        Set<GTSRStructureChannels> channels = new LinkedHashSet<>();
        for (IChannelDefinition def : MachineShape.of(revision)
            .channels()) {
            GTSRStructureChannels channel = GTSRStructureChannels.forChannel(def.getChannel());
            if (channel != null) channels.add(channel);
        }
        if (revision == ControllerRevision.SINGULARITY_CRUST_STEAM_BORER) {
            channels.add(GTSRStructureChannels.MATERIAL);
        } else if (revision == ControllerRevision.KINETIC_PROCESSING_ARRAY) {
            channels.add(GTSRStructureChannels.CASING);
            channels.add(GTSRStructureChannels.MATERIAL);
            channels.add(GTSRStructureChannels.GLASS);
        } else if (revision == ControllerRevision.MEGA_STEAM_TURBINE_ARRAY) {
            channels.add(GTSRStructureChannels.CASING);
            channels.add(GTSRStructureChannels.MATERIAL);
            channels.add(GTSRStructureChannels.GLASS);
            channels.add(GTSRStructureChannels.LENGTH);
        }
        for (GTSRStructureChannels channel : channels) tooltip.addSubChannelUsage(channel);
    }

    private static void addPorts(MultiblockTooltipBuilder tooltip, ControllerRevision revision, Summary summary) {
        PieceSummary first = summary.minimum();
        PieceSummary last = summary.maximum();
        int firstPorts = count(first, "port");
        int lastPorts = count(last, "port");
        String minimum = range(
            GTSRStructureUtility.minimumCasings(firstPorts),
            GTSRStructureUtility.minimumCasings(lastPorts));
        if (revision == ControllerRevision.STEAM_HUB_ARRAY || revision == ControllerRevision.WATER_HUB_ARRAY) {
            line(tooltip, "hub_slots", range(first, last, "port:A"), range(first, last, "port:C"));
            line(tooltip, "hub_layers", summary.minLength(), summary.maxLength());
            line(tooltip, "retained_casings", minimum);
            return;
        }
        String name = switch (revision) {
            case TCDS_CONTROLLER -> Casings.CleanStainlessSteelMachineCasing.getLocalizedName();
            case SPACETIME_CALIBRATION -> Casings.LuVMachineCasing.getLocalizedName();
            case CRITICAL_SINGULARITY_COMPRESSOR, DENSE_STATE_MANIPULATOR -> Casings.AdvancedRhodiumPlatedPalladiumMachineCasing
                .getLocalizedName();
            case MEGA_STEAM_TURBINE_ARRAY -> StatCollector.translateToLocal(STRUCTURE + "voltage_casing");
            case AMMONIA_PLANT -> StatCollector.translateToLocal(STRUCTURE + "both_casings");
            default -> StatCollector.translateToLocal("gtsr.tooltip.shared.casing");
        };
        String label = switch (revision) {
            case HEAVY_STEAM_TURBINE, KINETIC_PROCESSING_ARRAY -> name;
            case MEGA_STEAM_TURBINE_ARRAY -> StatCollector
                .translateToLocalFormatted(STRUCTURE + "ports_count", name, "1");
            default -> StatCollector.translateToLocalFormatted(STRUCTURE + "ports_count", name, minimum);
        };
        tooltip.addCasing(range(firstPorts, lastPorts), label, false);
        if (revision == ControllerRevision.MEGA_STEAM_TURBINE_ARRAY) {
            line(tooltip, "turbine_rings", summary.minLength(), summary.maxLength());
        }
    }

    private static void addWindows(MultiblockTooltipBuilder tooltip, ControllerRevision revision, PieceSummary piece) {
        if (count(piece, "glass") == 0) return;
        switch (revision) {
            case SINGULARITY_DRILLING_HUB, SINGULARITY_CRUST_STEAM_BORER, STEAM_SINGULARITY_ENTANGLER, TCDS_CONTROLLER -> line(
                tooltip,
                "glass_fixed",
                "EV");
            case MEGA_STEAM_TURBINE_ARRAY -> line(tooltip, "glass_steel");
            case LARGE_SOLAR_OVERPRESSURE_ARRAY, GEAR_STEAM_COMPRESSOR -> line(tooltip, "glass_solar");
            default -> line(tooltip, "glass_tiered");
        }
    }

    private static int count(PieceSummary piece, String role) {
        return piece.counts()
            .getOrDefault(role, 0);
    }

    private static String range(PieceSummary first, PieceSummary last, String role) {
        return range(count(first, role), count(last, role));
    }

    private static String range(int first, int last) {
        return first == last ? Integer.toString(first) : first + "–" + last;
    }

    private static void line(MultiblockTooltipBuilder tooltip, String key, Object... args) {
        tooltip
            .addStructureInfo(EnumChatFormatting.GRAY + StatCollector.translateToLocalFormatted(STRUCTURE + key, args));
    }
}
