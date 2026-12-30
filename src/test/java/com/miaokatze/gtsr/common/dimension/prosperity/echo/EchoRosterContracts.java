// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreSources;

/** Pure Java admission/asset contract; real entity NBT migration is checked separately in a native world. */
public final class EchoRosterContracts {

    private EchoRosterContracts() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args.length > 2) throw new IllegalArgumentException("Unexpected resource roots");
        Path resources = Paths.get(args[0]);
        Path sources = args.length == 2 ? Paths.get(args[1], "assets/gtsr/liminal") : null;
        String[] wireCodes = { "dr-01", "dr-03", "dr-05", "dr-07", "dr-10", "dr-11", "dr-12", "dr-15", "dr-20", "di-02",
            "di-05", "di-08", "di-10", "di-13", "dc-02", "dc-08", "do-01", "di-01", "di-03", "di-04", "di-06", "di-07",
            "di-09", "di-11", "di-12", "di-14", "di-15", "do-02", "dr-02", "dr-04", "dr-06", "dr-08", "dr-09", "dr-13",
            "dr-14", "dr-16", "dr-17", "dr-18", "dr-19" };
        String[][] retired = { { "dr-02", "dr-04" }, { "dr-05", "dr-04" }, { "dr-06", "dr-04" }, { "dr-07", "dr-04" },
            { "dr-08", "dr-04" }, { "dr-10", "dr-09" }, { "dr-13", "dr-14" }, { "dr-16", "dr-04" },
            { "dr-19", "dr-20" }, { "di-03", "di-12" }, { "di-06", "di-11" }, { "di-09", "di-04" },
            { "di-14", "di-11" }, { "di-15", "di-04" } };
        String[] olderDiTargets = { "di-04", "di-04", "di-05", "di-12", "di-08", "di-10", "di-11", "di-13", "di-04",
            "di-12" };
        Map<String, String> expected = new LinkedHashMap<>();
        for (String[] pair : retired) expected.put(pair[0], pair[1]);
        check(EchoKind.values().length == wireCodes.length, "Released wire table length");
        Set<String> active = new LinkedHashSet<>();
        int retiredCount = 0;
        for (int i = 0; i < wireCodes.length; i++) {
            EchoKind raw = EchoKind.values()[i], canonical = raw.canonical();
            check(raw.ordinal() == i && raw.code.equals(wireCodes[i]), "Released wire slot " + i);
            String target = expected.containsKey(raw.code) ? expected.get(raw.code) : raw.code;
            check(canonical.code.equals(target), "Canonical map " + raw.code);
            check(canonical.canonical() == canonical && !canonical.isRetired(), "No alias chain/cycle " + raw.code);
            check(EchoKind.byCode(raw.code) == canonical, "Code admission " + raw.code);
            check(EchoKind.byCode(raw.code.toUpperCase(java.util.Locale.ROOT)) == canonical, "Case admission");
            check(EchoKind.byWireId(i) == canonical, "Wire admission " + raw.code);
            check(raw.isRetired() == expected.containsKey(raw.code), "Retirement marker");
            if (raw.isRetired()) {
                retiredCount++;
                check(
                    raw.code.substring(0, 2)
                        .equals(canonical.code.substring(0, 2)),
                    "DR/DI category retained");
                check(
                    LoreSources.bossRelic(raw)
                        .isEmpty()
                        && LoreSources.bossRelic(canonical)
                            .isEmpty(),
                    "Retirement cannot introduce a witness reward");
            }
            active.add(canonical.code);
        }
        check(retiredCount == 14, "Fourteen retired identities");
        check(count(active, "dr-") == 11 && count(active, "di-") == 10, "35 to 21 minor roster");
        check(EchoKind.byWireId(-1) == EchoKind.DR01 && EchoKind.byWireId(39) == EchoKind.DR01, "Bad wire fallback");
        for (int i = 0; i < olderDiTargets.length; i++)
            check(EchoKind.byCode("di-" + (16 + i)).code.equals(olderDiTargets[i]), "Earlier DI alias " + i);
        try {
            EchoKind.byCode("dr-99");
            throw new AssertionError("Unknown species was accepted");
        } catch (IllegalArgumentException expectedFailure) {
            com.miaokatze.gtsr.ContractSupport.recordCheck();
        }
        String[] bosses = { "di-02", "di-05", "di-08", "di-10", "di-13", "dc-02", "dc-08" };
        String[] relics = { "patina_seal", "webbed_shuttle", "cracked_sighting_lens", "bridge_pass", "resonant_clapper",
            "foundry_heart_fragment", "hive_memory_knot" };
        for (int i = 0; i < bosses.length; i++) {
            EchoKind boss = EchoKind.byCode(bosses[i]);
            check(boss.code.equals(bosses[i]) && !boss.isRetired(), "Witness boss stays active");
            check(
                LoreSources.bossRelic(boss)
                    .equals(relics[i]),
                "Witness identity unchanged");
        }
        for (String required : Arrays
            .asList("dr-01", "dr-12", "dr-20", "dr-04", "dr-14", "dr-18", "dr-09", "di-07", "do-01", "do-02"))
            check(active.contains(required), "Night/summon/story consumer " + required);
        Set<String> models = lines(resources.resolve("assets/gtsr/liminal/active-models.txt"));
        active.add("dc-10");
        check(models.size() == 26 && models.equals(active), "Exact active model closure");
        for (String code : models) {
            Path base = resources.resolve("assets/gtsr/liminal/" + code);
            if (sources != null) check(
                Files.isRegularFile(sources.resolve(code + "/models/" + code + ".obj")),
                "Source mesh retained " + code);
            check(Files.isRegularFile(base.resolve("models/rig_animation.json")), "Active rig " + code);
            check(Files.isRegularFile(base.resolve("textures/model/" + code + ".png")), "Active PNG " + code);
        }
        for (String[] pair : retired) {
            Path base = resources.resolve("assets/gtsr/liminal/" + pair[0]);
            if (sources != null) check(
                Files.isRegularFile(sources.resolve(pair[0] + "/models/" + pair[0] + ".obj")),
                "Retired source stays authored");
            check(
                Files.isRegularFile(base.resolve("textures/model/" + pair[0] + ".png")),
                "Retired PNG remains intact");
        }
        verifyBossHud(resources.resolve("assets/gtsr"));
        String sounds = text(resources.resolve("assets/gtsr/sounds.json"));
        Set<String> inactive = lines(resources.resolve("assets/gtsr/sounds/inactive-sounds.txt"));
        Set<String> expectedInactive = new HashSet<>();
        expectedInactive.add("assets/gtsr/sounds/combat/king_throne_lift_1.ogg");
        for (String event : Arrays.asList("attack", "death", "hurt", "idle"))
            expectedInactive.add("assets/gtsr/sounds/combat/creature_" + event + ".ogg");
        for (String[] pair : retired) for (String event : Arrays.asList("attack", "death", "hurt", "idle")) {
            String key = "entity." + pair[0] + "." + event;
            Pattern alias = Pattern.compile(
                "\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*\\{[^}]*?\\\"name\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"",
                Pattern.DOTALL);
            Matcher found = alias.matcher(sounds);
            check(found.find(), "Retired event key remains " + key);
            check(
                found.group(1)
                    .equals("gtsr:combat/entity_" + pair[1] + "_" + event),
                "Sound event alias " + key);
            expectedInactive.add("assets/gtsr/sounds/combat/entity_" + pair[0] + "_" + event + ".ogg");
        }
        check(inactive.equals(expectedInactive), "Exact inactive OGG paths");
        Set<String> referenced = new HashSet<>();
        // Sound payloads may be shorthand strings or objects with a name field.
        Matcher names = Pattern.compile("\\\"((?:gtsr:)?(?:combat|music|weapons)/[^\\\"]+)\\\"")
            .matcher(sounds);
        while (names.find()) referenced.add(
            "assets/gtsr/sounds/" + names.group(1)
                .replaceFirst("^gtsr:", "") + ".ogg");
        Set<String> bank = new HashSet<>();
        try (var paths = Files.walk(resources.resolve("assets/gtsr/sounds"))) {
            paths.filter(Files::isRegularFile)
                .filter(
                    path -> path.toString()
                        .endsWith(".ogg"))
                .forEach(
                    path -> bank.add(
                        resources.relativize(path)
                            .toString()
                            .replace('\\', '/')));
        }
        bank.removeAll(inactive);
        check(referenced.equals(bank), "Active sound payload closure");
        for (String code : active) {
            if (code.startsWith("di-") || code.startsWith("dr-")) {
                check(sounds.contains("\"entity." + code + ".impact\""), "Contact event " + code);
                check(
                    referenced.contains("assets/gtsr/sounds/combat/entity_" + code + "_impact.ogg"),
                    "Contact asset " + code);
            }
        }
        for (String key : Arrays.asList("colossus.birth", "hive.birth", "entity.do-01.impact", "entity.do-02.impact")) {
            check(
                sounds.contains("\"" + key + "\"")
                    && referenced.contains("assets/gtsr/sounds/combat/" + key.replace('.', '_') + ".ogg"),
                "Missing boss contact or awakening " + key);
        }
        for (String name : referenced) {
            check(!inactive.contains(name), "No event consumes retired OGG " + name);
            check(Files.isRegularFile(resources.resolve(name)), "Referenced OGG exists " + name);
        }
        for (String name : inactive) check(Files.isRegularFile(resources.resolve(name)), "Retired author OGG retained");
        System.out.println(
            "ECHO_ROSTER PASS checks=" + checks()
                + " wireSlots=39 activeMinor=21 models=26 retiredEventAliases=56 sharedEvents=5 ogg="
                + referenced.size());
    }

    private static void verifyFrame(Path root, Set<Integer> silhouettes, String code) throws IOException {
        String frame = "dc-10".equals(code) ? "silent_king_frame" : code + "_boss_frame";
        java.awt.image.BufferedImage image = ImageIO.read(
            root.resolve("textures/gui/" + frame + ".png")
                .toFile());
        check(image.getWidth() == 256 && image.getHeight() == 40, "HUD dimensions " + code);
        int[] alpha = image.getAlphaRaster()
            .getPixels(0, 0, 256, 40, (int[]) null);
        check(silhouettes.add(Arrays.hashCode(alpha)), "Distinct HUD silhouette " + code);
        if (code.startsWith("di-")) {
            for (int y = 12; y <= 22; y++)
                for (int x = 33; x < 223; x++) check(alpha[256 * y + x] == 0, "Covered health rail " + code);
        }
    }

    private static void verifyBossHud(Path root) throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        Set<Integer> silhouettes = new HashSet<>();
        for (String status : Arrays.asList(
            "throne",
            "guard",
            "steps",
            "foundry.0",
            "foundry.1",
            "foundry.2",
            "foundry.3",
            "hive.0",
            "hive.1",
            "hive.2",
            "reviving",
            "recovering",
            "cleared",
            "shift",
            "shield",
            "armor",
            "brood",
            "white",
            "reverse",
            "anchored",
            "singularity",
            "convulsion",
            "resistance",
            "scar",
            "danger.1",
            "danger.2",
            "danger.3",
            "fist",
            "shoulder",
            "beam",
            "sac",
            "split",
            "gaze_turn",
            "shards",
            "aperture",
            "rim",
            "rift",
            "blades",
            "slam",
            "vent",
            "landing",
            "cable",
            "fate",
            "missing",
            "ridge",
            "incoming",
            "still",
            "last")) keys.add("echo.bar." + status);
        for (String cue : Arrays.asList(
            "crush",
            "star",
            "impact",
            "outward",
            "pull",
            "orbit",
            "tilt",
            "throne",
            "fall",
            "landed",
            "seals",
            "verdict",
            "slope",
            "stairs",
            "nails",
            "wake")) keys.add("echo.bar.king." + cue);
        for (String code : Arrays.asList("dc-02", "dc-08", "dc-10", "do-02", "do-01")) {
            verifyFrame(root, silhouettes, code);
            keys.add("echo.name." + code);
            int group = code.equals("dc-10") ? SceneBossSignal.KING : TechniqueSlots.kind(EchoKind.byCode(code));
            for (int i = 1; i <= TechniqueSlots.capacity(group); i++) {
                if (TechniqueSlots.playable(group, i)) keys.add("echo.skill." + code + "." + i);
            }
        }
        for (String cue : Arrays.asList("any", "dart", "bow", "bolt")) keys.add("echo.bar.court." + cue);
        keys.add("gtsr.court.gun_quick");
        keys.add("gtsr.court.gun_stasis");
        keys.add("gtsr.fiction.apparition");
        for (EchoKind kind : EchoKind.values()) {
            if (kind.isRetired() || !kind.code.startsWith("di-")) continue;
            verifyFrame(root, silhouettes, kind.code);
            keys.add("echo.name." + kind.code);
            int skills = AuthoredEchoAbilities.profile(kind)
                .getAsJsonArray("skills")
                .size();
            for (int i = 1; i <= skills; i++) keys.add("echo.skill." + kind.code + "." + i);
        }
        for (String relic : FictionCinematic.REQUIRED) {
            keys.add("gtsr.fiction.trace." + relic);
            keys.add("item.prosperity." + relic + ".name");
        }
        for (String key : Arrays.asList("summon", "blocked", "active", "started"))
            keys.add("gtsr.causal_observer." + key);
        for (String locale : Arrays.asList("zh_CN", "en_US")) {
            Set<String> pending = new LinkedHashSet<>(keys);
            for (String line : Files.readAllLines(root.resolve("lang/" + locale + ".lang"), StandardCharsets.UTF_8)) {
                int split = line.indexOf('=');
                if (split < 0) continue;
                String key = line.substring(0, split);
                if (key.startsWith("echo.bar.") || key.startsWith("echo.warning."))
                    check(keys.contains(key), "Obsolete boss guidance " + key);
                if (keys.contains(key)) check(
                    pending.remove(key) && !line.substring(split + 1)
                        .trim()
                        .isEmpty(),
                    "Empty or duplicated " + locale + "/" + key);
            }
            check(pending.isEmpty(), "Missing HUD lines " + locale + " " + pending);
        }
    }

    private static long count(Set<String> codes, String prefix) {
        long count = 0;
        for (String code : codes) if (code.startsWith(prefix)) count++;
        return count;
    }

    private static Set<String> lines(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        Set<String> result = new LinkedHashSet<>();
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            check(result.add(line), "Duplicate manifest entry " + line);
        }
        return result;
    }

    private static String text(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

}
