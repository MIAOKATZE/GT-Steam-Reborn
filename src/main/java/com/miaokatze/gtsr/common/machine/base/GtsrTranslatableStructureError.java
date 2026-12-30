// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import java.io.IOException;

import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.utils.Alignment;

import gregtech.api.enums.StructureErrorId;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.TranslatableText;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

/**
 * Translatable {@link StructureError} compatible with GT5U's {@code TRANSLATABLE_ERROR} wire format
 * without constructing Java 16 record classes unavailable in the 1.7.10 compile environment.
 */
public class GtsrTranslatableStructureError implements StructureError {

    private static final int TEXT_COLOR = 0xFFE0E0E0;

    private final TranslatableText message;

    public GtsrTranslatableStructureError(String langKey) {
        this(TranslatableText.lang(langKey));
    }

    public GtsrTranslatableStructureError(TranslatableText message) {
        this.message = message;
    }

    @Override
    public StructureErrorId getId() {
        return StructureErrorId.TRANSLATABLE_ERROR;
    }

    @Override
    public void serialize(PacketBuffer buffer) throws IOException {
        message.serialize(buffer);
    }

    @Override
    public StructureError deserialize(PacketBuffer buffer) throws IOException {
        return new GtsrTranslatableStructureError(TranslatableText.deserialize(buffer));
    }

    @Override
    public IWidget createWidget(MTEMultiBlockBaseGui<?> gui) {
        return message.toIKey()
            .color(TEXT_COLOR)
            .alignment(Alignment.CenterLeft)
            .asWidget();
    }

    @Override
    public String getDisplayString() {
        return message.translate();
    }

    @Override
    public StructureError copy() {
        return new GtsrTranslatableStructureError(message);
    }
}
