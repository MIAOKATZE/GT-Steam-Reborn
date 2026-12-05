// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.tooltip;

import java.util.List;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.cluster.MTEClusterUnitBase;
import com.miaokatze.gtsr.common.machine.cluster.MTESteamMineralLogisticsCluster;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.ControllerTooltips.Conversion;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipPage;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.interfaces.ISecondaryDescribable;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.util.tooltip.TooltipHelper;
import gregtech.common.blocks.ItemMachines;

/** Retains original dynamic text and never writes to the hovered stack or its NBT. */
public final class GTSRTooltipHandler {

    private static boolean registered;

    public static void register() {
        if (registered) return;
        MinecraftForge.EVENT_BUS.register(new GTSRTooltipHandler());
        registered = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onTooltip(ItemTooltipEvent event) {
        var meta = ItemMachines.getMetaTileEntity(event.itemStack);
        if (meta != null && !GTSRTooltipCatalog.ownsMachine(event.itemStack)) return;
        if (meta instanceof MTECriticalMachine machine) {
            String capacity = StatCollector.translateToLocalFormatted(
                "gt.tileentity.eup_store",
                TooltipHelper.euCapacityText(
                    machine.getBaseMetaTileEntity()
                        .getEUCapacity()));
            event.toolTip.removeIf(line -> plain(line).equals(plain(capacity)));
            if (machine.getPresetKind() == CriticalMachineKind.SOLAR) {
                GTSRSolarBoilerTooltip.apply(event.itemStack, event.toolTip);
                return;
            }
        } else if (meta instanceof MTEMegaSteamTurbineArray) {
            GTSRMegaTurbineTooltip.apply(event.itemStack, event.toolTip);
            return;
        }
        if (GTSRReviewedPages.apply(event.itemStack, event.entityPlayer, event.toolTip, meta)) return;
        List<String> keys = GTSRTooltipCatalog.descriptionKeys(event.itemStack);
        if (keys == null) return;
        for (String key : keys) {
            String line = StatCollector.translateToLocal(key);
            if (!containsLine(event.toolTip, line)) event.toolTip.add(EnumChatFormatting.GRAY + line);
        }
        if (meta != null) {
            String name = ControllerRevision.originalName(meta.getMetaName());
            com.miaokatze.miaokatzecore.api.tooltip.MachineTooltipPages.apply(
                event.itemStack,
                event.toolTip,
                "gtsr.compact." + name,
                "gtsr.steam.singularity.entangler".equals(name) ? "gtsr.tooltip.entangler.desc5" : null);
            ensureTransitionWarning(event.toolTip, meta);
        }
        normalizeBrand(event.toolTip, GTSRUtils.getAddedByLine());
    }

    static void addTransitionWarning(NativeTooltipPage page, IMetaTileEntity meta) {
        Conversion conversion = conversion(meta);
        if (conversion == null) return;
        page.warning(ControllerTooltips.deprecationText());
        page.line(ControllerTooltips.conversionText(conversion));
    }

    private static void ensureTransitionWarning(List<String> lines, IMetaTileEntity meta) {
        if (meta instanceof ISecondaryDescribable secondary && secondary.isDisplaySecondaryDescription()) return;
        Conversion conversion = conversion(meta);
        if (conversion == null) return;
        String warning = ControllerTooltips.deprecationText();
        if (containsLine(lines, warning)) return;
        int at = Math.min(1, lines.size());
        lines.add(at, warning);
        lines.add(at + 1, ControllerTooltips.conversionText(conversion));
    }

    private static Conversion conversion(IMetaTileEntity meta) {
        if (meta == null || meta.getBaseMetaTileEntity() == null) return null;
        int id = meta.getBaseMetaTileEntity()
            .getMetaTileID();
        ControllerRevision revision = ControllerRevision.byMeta(id);
        if (revision != null && id == revision.oldId()) return Conversion.CONTROLLER;
        if (meta instanceof MTESteamMineralLogisticsCluster) return Conversion.CLUSTER;
        if (meta instanceof MTEClusterUnitBase<?>) return Conversion.MODULE;
        return null;
    }

    /** Only complete, formatting-free lines are equal; substrings, authors and lore remain untouched. */
    static void normalizeBrand(List<String> lines, String brand) {
        String plain = plain(brand);
        int first = -1;
        for (int index = 0; index < lines.size(); index++) {
            if (!plain.equals(plain(lines.get(index)))) continue;
            if (first < 0) {
                first = index;
                lines.set(index, brand);
            } else {
                lines.remove(index--);
            }
        }
        if (first < 0) lines.add(brand);
    }

    private static boolean containsLine(List<String> lines, String line) {
        String expected = plain(line);
        for (String existing : lines) if (expected.equals(plain(existing))) return true;
        return false;
    }

    private static String plain(String line) {
        return line == null ? "" : EnumChatFormatting.getTextWithoutFormattingCodes(line);
    }
}
