// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2;

import net.minecraft.network.NetHandlerPlayServer;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.miaokatze.gtsr.common.network.ServerPacketAuthority;

/** Common live connection/container gate only; factories retain all local/remote business permissions. */
public final class Mui2SessionGate {

    private Mui2SessionGate() {}

    public static boolean active(SyncHandler<?> session, PosGuiData data, NetHandlerPlayServer connection) {
        return session.isValid() && !session.getSyncManager()
            .isClient()
            && ServerPacketAuthority.isCurrentPlayer(data.getPlayer(), connection)
            && data.getPlayer().openContainer == session.getSyncManager()
                .getContainer();
    }
}
