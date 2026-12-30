// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.commands;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentTranslation;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;

/** Administrator shortcut for the current generated encounter's boss activation condition. */
final class MissionCommand {

    private MissionCommand() {}

    static void execute(ICommandSender sender, String[] args) {
        if (args.length != 1) throw new WrongUsageException("/gtsr mission");
        EntityPlayerMP player = CommandBase.getCommandSenderAsPlayer(sender);
        sender.addChatMessage(new ChatComponentTranslation(RemasterRuntime.completeBossMission(player)));
    }
}
