// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.lore;

import net.minecraft.client.Minecraft;
import net.minecraft.network.INetHandler;

import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtsr.client.gui.mui2.lore.ProsperityNavigatorScreen;
import com.miaokatze.gtsr.client.network.ClientRecipientIdentity;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.NavigatorNetwork;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class NavigatorClient {

    private NavigatorClient() {}

    public static void receive(final NavigatorNetwork.Result result, INetHandler source) {
        final ClientRecipientIdentity.Audience audience = ClientRecipientIdentity
            .capture(source, result.dimension, result.player);
        if (audience == null) return;
        final Minecraft mc = Minecraft.getMinecraft();
        mc.func_152344_a(new Runnable() {

            @Override
            public void run() {
                if (!audience.current() || !NavigatorNetwork.holdsCompass(mc.thePlayer)) return;
                if (result.status == 0) {
                    ProsperityNavigatorScreen.open();
                } else if (ModularScreen.getCurrent() instanceof ProsperityNavigatorScreen navigator)
                    navigator.receive(result);
            }
        });
    }
}
