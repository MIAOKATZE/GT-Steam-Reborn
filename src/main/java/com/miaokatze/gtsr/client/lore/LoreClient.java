// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.lore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.network.INetHandler;

import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtsr.client.gui.mui2.lore.ProsperityJournalScreen;
import com.miaokatze.gtsr.client.network.ClientRecipientIdentity;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreNetwork;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class LoreClient {

    private LoreClient() {}

    public static void receiveTitle(final LoreNetwork.StructureTitle title, INetHandler source) {
        final ClientRecipientIdentity.Audience audience = ClientRecipientIdentity
            .capture(source, title.dimension, title.player);
        if (audience == null) return;
        final Minecraft mc = Minecraft.getMinecraft();
        final WorldClient world = mc.theWorld;
        mc.func_152344_a(new Runnable() {

            @Override
            public void run() {
                if (!audience.current()) return;
                StructureTitleOverlay.show(world, title.key);
            }
        });
    }

    public static void receive(final LoreNetwork.Snapshot snapshot, INetHandler source) {
        final ClientRecipientIdentity.Audience audience = ClientRecipientIdentity
            .capture(source, snapshot.dimension, snapshot.player);
        if (audience == null) return;
        final Minecraft mc = Minecraft.getMinecraft();
        mc.func_152344_a(new Runnable() {

            @Override
            public void run() {
                if (!audience.current()) return;
                if (snapshot.open) {
                    if (mc.thePlayer.getHeldItem() == null || mc.thePlayer.getHeldItem()
                        .getItem() != LoreRegistry.journal) return;
                    ProsperityJournalScreen.open(snapshot);
                } else if (ModularScreen.getCurrent() instanceof ProsperityJournalScreen journal) {
                    journal.receive(snapshot);
                }
            }
        });
    }
}
