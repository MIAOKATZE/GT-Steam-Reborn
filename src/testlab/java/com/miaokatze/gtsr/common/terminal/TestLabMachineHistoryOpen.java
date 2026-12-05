// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.terminal;

import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayerMP;

import com.cleanroommc.modularui.factory.GuiManager;

/** Observe the native deferred opener, including a linkage failure, on the Testlab thread. */
public final class TestLabMachineHistoryOpen {

    public static final String PANEL = "machine_terminal_history";

    private TestLabMachineHistoryOpen() {}

    public static void enqueue(EntityPlayerMP player, Consumer<Runnable> observe) {
        MachineHistoryFactory factory = (MachineHistoryFactory) GuiManager.getFactory("gtsr:" + PANEL);
        MachineHistoryFactory.open(player, data -> observe.accept(() -> {
            if (data.entries.isEmpty()) throw new IllegalStateException("No history from native controller opens");
            GuiManager.open(factory, data, player);
        }));
    }
}
