// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.world.MinecraftException;
import net.minecraft.world.chunk.storage.AnvilSaveHandler;

/** Migrate only the registered dimension, before Forge opens any of its persistent state. */
final class ProsperitySave {

    private ProsperitySave() {}

    static void prepare(AnvilSaveHandler save, int id) {
        if (id <= 1) throw new IllegalArgumentException("Invalid Prosperity dimension " + id);
        try {
            Path folder = save.getWorldDirectory()
                .toPath()
                .toRealPath()
                .resolve("DIM" + id);
            if (Files.notExists(folder, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(folder);
            checkDirectory(folder);
            Path marker = folder.resolve("gtsr-prosperity-v" + WorldProviderProsperityRuins.SAVE_GENERATION);
            if (Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return;
            if (!Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid marker " + marker);

            save.checkSessionLock();
            List<Path> stale = new ArrayList<>();
            Path region = folder.resolve("region");
            Path data = folder.resolve("data");
            Path gregtech = folder.resolve("gregtech");
            for (Path dir : new Path[] { region, data, gregtech }) {
                if (!Files.notExists(dir, LinkOption.NOFOLLOW_LINKS)) checkDirectory(dir);
            }
            // No recursive deletion. Leave other files and the shared Overworld map storage alone.
            collect(stale, region, "r[.]-?[0-9]+[.]-?[0-9]+[.]mca");
            collect(stale, gregtech, "(Pollution|UO)[.]-?[0-9]+[.]-?[0-9]+[.]dat([.]tmp)?");
            collect(stale, folder, "forcedchunks[.]dat");
            collect(stale, data, ".+[.]dat");
            for (Path file : stale) Files.delete(file);
            Files.createFile(marker);
        } catch (IOException | MinecraftException e) {
            throw new IllegalStateException(
                "Cannot prepare Prosperity DIM" + id + " in " + save.getWorldDirectory(),
                e);
        }
    }

    private static void checkDirectory(Path dir) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) || !dir.equals(dir.toRealPath())) {
            throw new IOException("Unexpected dimension path " + dir);
        }
    }

    private static void collect(List<Path> stale, Path dir, String pattern) throws IOException {
        if (Files.notExists(dir, LinkOption.NOFOLLOW_LINKS)) return;
        Pattern names = Pattern.compile(pattern);
        try (var files = Files.newDirectoryStream(dir)) {
            for (Path file : files) {
                if (!names.matcher(
                    file.getFileName()
                        .toString())
                    .matches()) continue;
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unexpected " + file);
                stale.add(file);
            }
        }
    }
}
