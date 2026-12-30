// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.blocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity.SingularityType;

/** Visual-only v4 interpretation. Old ranges are expanded once and unknown tags survive the round trip. */
@Desugar
public record SingularityVisual(SingularityType type, Form form, Pattern pattern, Color tint, Color accent,
    float radius, float horizon, float spin, float seed, float refraction, float activity, float idle, float warmup,
    float tremor, boolean vertical, List<Module> modules, float absorption, float extent) {

    public enum Form {
        LENS,
        STAR,
        PULSAR,
        WELL
    }

    public enum Pattern {
        AUTO,
        BANDS,
        CONTOURS,
        FILAMENT,
        CELLS,
        FRACTURE
    }

    public enum Path {
        STRAIGHT,
        CURVED,
        SCATTER,
        SPIRAL,
        MIXED
    }

    public enum Trigger {
        FREE,
        WAVE,
        ARCS
    }

    public enum Kind {

        FOCUS("focus", 5.2F, 2),
        ORBITS("orbits", 3.6F, 2.35F),
        CORONA("corona", 2.8F, 2.2F),
        DISK("disk", 4.2F, 2.6F),
        POLES("poles", 6.7F, 3.1F),
        INFALL("infall", 6.2F, 3.4F),
        VEIL("veil", 4.6F, 2.85F),
        EJECTA("ejecta", 5.8F, 3.25F),
        WAVE("gravityWave", 7.1F, 1),
        ARCS("arcs", 5.4F, 1),
        RADIATION("radiation", 6.6F, 1),
        TRANSFER("transfer", 3, 1),
        ABSORPTION("blockAbsorption", 0, 1);

        private final String id;
        private final float defaultReach, oldGain;

        Kind(String id, float defaultReach, float oldGain) {
            this.id = id;
            this.defaultReach = defaultReach;
            this.oldGain = oldGain;
        }

        private static Kind parse(String id) {
            for (Kind kind : values()) if (kind.id.equals(id)) return kind;
            return null;
        }
    }

    @Desugar
    public record Color(float red, float green, float blue) {}

    @Desugar
    public record Module(Kind kind, float reach, float strength, float period, float tilt, int count, float seed,
        float mount, Path path, Trigger trigger, float flightSpeed, String bus, boolean emit) {}

    private static final float[][] HORIZON = { { .76F, .58F, .73F, 1F }, { .65F, .42F, .55F, .88F },
        { 1.03F, .84F, .96F, 1.22F } };

    static NBTTagCompound normalize(NBTTagCompound visual) {
        NBTTagCompound result = (NBTTagCompound) visual.copy();
        int version = result.getInteger("version");
        if (version >= 4) return result;
        NBTTagCompound core = result.getCompoundTag("core");
        if (version <= 1 && core.hasKey("radius", 99)) core.setDouble("radius", core.getDouble("radius") * .45);
        result.setTag("core", core);
        NBTTagList modules = result.getTagList("modules", 10);
        int wave = waveIndex(modules, "gravityWave");
        if (wave < 0) wave = waveIndex(modules, "horizon");
        if (wave < 0) wave = waveIndex(modules, "jets");
        NBTTagList expanded = new NBTTagList();
        for (int i = 0; i < modules.tagCount(); i++) {
            NBTTagCompound module = modules.getCompoundTagAt(i);
            String id = module.getString("kind");
            if (i == wave) {
                module.setString("kind", "gravityWave");
            } else if (id.equals("gravityWave") || id.equals("horizon") || id.equals("jets")) {
                continue;
            } else if (id.equals("radiation") && module.getString("trigger")
                .equals("horizon")) {
                    module.setString("trigger", "gravityWave");
                } else {
                    Kind kind = Kind.parse(id);
                    if (version > 0 && version < 3 && kind != null && kind.oldGain != 1) {
                        float reach = bounded(module, "reach", .25F, 16, 3);
                        if (kind == Kind.FOCUS) module.setFloat("mount", reach);
                        module.setDouble("reach", Math.round(1000.0 * reach * kind.oldGain) / 1000.0);
                    }
                }
            expanded.appendTag(module);
        }
        result.setTag("modules", expanded);
        result.setInteger("version", 4);
        return result;
    }

    private static int waveIndex(NBTTagList modules, String name) {
        for (int i = 0; i < modules.tagCount(); i++) if (name.equals(
            modules.getCompoundTagAt(i)
                .getString("kind")))
            return i;
        return -1;
    }

    static SingularityVisual read(TileRunawaySingularity tile, NBTTagCompound saved, SingularityPreset fallback) {
        NBTTagCompound visual = saved == null ? fallback.visual() : saved;
        NBTTagCompound core = visual.getCompoundTag("core");
        SingularityType type = tile.getType();
        Form form = enumValue(Form.values(), core.getString("form"), switch (type) {
            case NATURAL -> Form.STAR;
            case STABLE -> Form.LENS;
            case RUNAWAY -> Form.PULSAR;
        });
        float[] rgb = tile.getColorRGB();
        Color nativeDye = new Color(rgb[0], rgb[1], rgb[2]);
        boolean steam = tile.getManagedSeat() == SingularityPreset.ENTANGLER_CORONA
            || tile.getManagedSeat() == SingularityPreset.COMPRESSOR_LOCK;
        Color tint = saved == null || steam ? nativeDye : color(core.getString("tint"), nativeDye);
        Color accent = color(core.getString("accent"), nativeDye);
        float glow = (float) (tile.getFxRadius() * .2);
        float compactRadius = Math.min(.6264F, Math.min(.45F * glow, .45F * (.31F + .129F * glow)));
        float radius = bounded(core, "radius", .06F, .72F, compactRadius);
        // Workbench mode passes adjust only the core diameter. Exterior reaches stay authored in blocks.
        if (tile.getManagedSeat() == SingularityPreset.AGGREGATE_INTAKE)
            radius = Math.min(.72F, radius * (float) Math.sqrt(tile.getFxRadius() / 10));
        float refraction = bounded(visual, "refraction", 0, 1, switch (type) {
            case STABLE -> .18F;
            case NATURAL -> .51F;
            case RUNAWAY -> .91F;
        });
        float extent = radius * (refraction > 0 ? opticalReach(type) : 2.12F);
        float absorption = switch (type) {
            case STABLE -> 0;
            case NATURAL -> .48F;
            case RUNAWAY -> .58F;
        };
        List<Module> modules = new ArrayList<>();
        NBTTagList tags = visual.getTagList("modules", 10);
        for (int i = 0; i < Math.min(32, tags.tagCount()); i++) {
            NBTTagCompound tag = tags.getCompoundTagAt(i);
            Kind kind = Kind.parse(tag.getString("kind"));
            if (kind == null) continue;
            if (kind == Kind.ABSORPTION) {
                absorption = tag.hasKey("enabled") && !tag.getBoolean("enabled") ? 0
                    : bounded(tag, "strength", 0, 1, absorption);
                continue;
            }
            float reach = bounded(tag, "reach", .25F, 64, kind.defaultReach);
            float strength = bounded(tag, "strength", 0, 1.5F, .8F);
            if (strength <= 0) continue;
            extent = Math.max(extent, reach);
            modules.add(
                new Module(
                    kind,
                    reach,
                    strength,
                    bounded(tag, "period", .4F, 60, 5),
                    bounded(tag, "tilt", -1.55F, 1.55F, 0),
                    Math.round(bounded(tag, "count", 1, 96, 8)),
                    bounded(tag, "seed", 0, 65535, 0),
                    bounded(tag, "mount", .25F, 32, Math.min(reach, 32)),
                    enumValue(Path.values(), tag.getString("path"), Path.MIXED),
                    switch (tag.getString("trigger")) {
                    case "gravityWave" -> Trigger.WAVE;
                    case "arcs" -> Trigger.ARCS;
                    default -> Trigger.FREE;
                    },
                    bounded(tag, "flightSpeed", .5F, 4, 2),
                    tag.getString("bus"),
                    tag.getString("end")
                        .equals("emit")));
        }
        return new SingularityVisual(
            type,
            form,
            enumValue(Pattern.values(), core.getString("pattern"), Pattern.AUTO),
            tint,
            accent,
            radius,
            bounded(core, "horizon", .10F, 1.5F, HORIZON[type.ordinal()][form.ordinal()]),
            bounded(core, "spin", 0, 5, .56F),
            bounded(core, "seed", 0, 65535, 0),
            refraction,
            bounded(
                visual,
                "activity",
                0,
                1,
                type == SingularityType.NATURAL ? .57F : type == SingularityType.RUNAWAY ? .91F : .27F),
            bounded(visual, "idle", 0, 1, .44F),
            bounded(visual, "warmup", 0, 60, 0),
            bounded(visual, "tremor", 0, 1, type == SingularityType.RUNAWAY ? .72F : 0),
            visual.getString("axis")
                .equals("vertical"),
            Collections.unmodifiableList(modules),
            absorption,
            extent);
    }

    public static float opticalReach(SingularityType type) {
        return switch (type) {
            case STABLE -> 4.5F;
            case NATURAL -> 5.6F;
            case RUNAWAY -> 7.8F;
        };
    }

    public Module first(Kind kind) {
        for (Module module : modules) if (module.kind == kind) return module;
        return null;
    }

    private static float bounded(NBTTagCompound tag, String key, float min, float max, float fallback) {
        double value = tag.hasKey(key, 99) ? tag.getDouble(key) : fallback;
        return Double.isFinite(value) ? (float) Math.min(max, Math.max(min, value)) : fallback;
    }

    private static <T extends Enum<T>> T enumValue(T[] values, String id, T fallback) {
        for (T value : values) if (value.name()
            .equalsIgnoreCase(id)) return value;
        return fallback;
    }

    private static Color color(String value, Color fallback) {
        if (value.length() == 7 && value.charAt(0) == '#') {
            try {
                int rgb = Integer.parseInt(value.substring(1), 16);
                return new Color((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        if (!TileRunawaySingularity.isValidColor(value)) return fallback;
        float[] rgb = TileRunawaySingularity.colorRGB(value);
        return new Color(rgb[0], rgb[1], rgb[2]);
    }
}
