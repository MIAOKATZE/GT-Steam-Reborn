// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.nei;

import static com.miaokatze.gtsr.api.recipe.CriticalNEILayout.*;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.MAX_MULTIPLIER;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.gtnhlib.util.numberformatting.options.FormatOptions;
import com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps;
import com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.DisplayInfo;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.critical.CriticalConstructionProgress;
import com.miaokatze.gtsr.common.critical.CriticalEnergyMath;
import com.miaokatze.gtsr.common.critical.CriticalFoundationChunk;
import com.miaokatze.gtsr.common.critical.CriticalSolarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;
import com.miaokatze.gtsr.common.isotope.IsotopeFrontend;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.config.Config;

import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.GuiRecipeButton.UpdateRecipeButtonsEvent;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.GTValues;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.tooltip.TooltipHelper;
import gregtech.nei.GTNEIDefaultHandler;

/** Native slots and labels surround operation-specific, two-dimensional process diagrams. */
@SideOnly(Side.CLIENT)
public final class CriticalNEIShowcase {

    private static final int INK = 0xFFE1E8EB, MUTED = 0xFFADBDC6, GOLD = 0xFFEAC879;
    private static final int EDGE = 0xFF53646F, DARK = 0xFF17212A;
    private static final int WATER = 0xFF75CAD8, HEAT = 0xFFF1AB70, PLASMA = 0xFFD2A4EB;
    private static final int BOILER_WATER = 0xFF63A8EF, BOILER_SALT = 0xFFEB6F65, BOILER_PLASMA = 0xFFFFC94D;
    private static final int[] SPECTRA = { HEAT, WATER, PLASMA };
    private static final DecimalFormat NUMBER = new DecimalFormat(
        "#,##0.####",
        DecimalFormatSymbols.getInstance(Locale.ROOT));

    private CriticalNEIShowcase() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(new CriticalNEIShowcase());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void loomButtons(UpdateRecipeButtonsEvent.Pre event) {
        CriticalLoomButton.addButtons(event);
    }

    public static void background(float x, float y, float width, float height, float partialTicks) {
        background(x, y, HEIGHT, false);
    }

    public static void constructionBackground(float x, float y, float width, float height, float partialTicks) {
        background(x, y, BUILD_HEIGHT, true);
    }

    public static void chemicalBackground(float x, float y, float width, float height, float partialTicks) {
        background(x, y, HEIGHT, true);
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            rect(5, CHEMICAL_DIVIDER_Y, 165, CHEMICAL_DIVIDER_Y + 1, EDGE);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void background(float x, float y, int height, boolean construction) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            rect(0, 0, WIDTH, height, DARK);
            rect(1, 1, WIDTH - 1, height - 1, 0xFF26313A);
            rect(5, 17, 165, 18, EDGE);
            if (!construction) rect(5, 91, 165, 92, EDGE);
        } finally {
            GL11.glPopMatrix();
        }
    }

    public static void draw(GTRecipe recipe) {
        DisplayInfo info = CriticalRecipeMaps.displayInfo(recipe);
        if (info == null) return;
        if (info.construction()) {
            construction(info);
            return;
        }
        String operation = info.operation;
        label(text(operation + ".title"), 8, 6, GOLD);
        label(
            info.plasma != null ? text("plasma.intro")
                : info.solar == null ? text("intro." + operation) : text("solar.intro"),
            8,
            21,
            MUTED);
        boolean chemical = operation.equals("chemical_compound");
        if (!chemical) label(text("output"), OUTPUT_X, 32, MUTED);
        label(text(chemical ? "chemical.inputs" : "input"), INPUT_X, chemical ? 30 : 32, MUTED);
        if (chemical) {
            double multiplier = info.compound.example.score;
            chemical(multiplier);
            chemicalRows(
                CriticalRecipeMaps.formatted(
                    "simple.chemical.efficiency",
                    java.math.BigDecimal.valueOf(multiplier)
                        .setScale(1, java.math.RoundingMode.HALF_UP)
                        .toPlainString()),
                CriticalRecipeMaps.formatted("simple.chemical.input_heat", number(info.inputHeat)),
                CriticalRecipeMaps.formatted("simple.chemical.output_heat", number(info.baseEu)));
        } else if (operation.startsWith("stellar_") || operation.equals("sun")) {
            stellar(operation, new Plot(flow(info, true)));
            if (operation.equals("stellar_ignition")) {
                rows(
                    text("stellar.phase_time"),
                    power(CriticalStellarPolicy.IGNITION_EU / CriticalStellarPolicy.DURATION_TICKS),
                    CriticalRecipeMaps.formatted(
                        "simple.ignition.helium",
                        number(java.math.BigDecimal.valueOf(CriticalStellarPolicy.IGNITION_HELIUM3_L))),
                    text("ignition.once"));
            } else if (operation.equals("stellar_sustain")) {
                rows(
                    text("stellar.phase_time"),
                    power(CriticalStellarPolicy.SUSTAIN_EUT),
                    CriticalRecipeMaps.formatted(
                        "simple.sustain.helium",
                        number(
                            java.math.BigDecimal.valueOf(
                                CriticalStellarPolicy.DURATION_TICKS
                                    * CriticalStellarPolicy.SUSTAIN_HELIUM3_L_PER_TICK))),
                    text("sustain.always"));
            } else {
                rows(
                    text("fusion.time"),
                    power(info.baseEu.longValueExact()),
                    CriticalRecipeMaps.formatted("simple.fusion.discount", fusionDiscount(info)));
            }
        } else if (operation.equals("turbine")) {
            turbine(new Plot(flow(info, true)));
            rows(
                CriticalRecipeMaps.formatted(
                    "simple.turbine.heat_per_l",
                    number(
                        new java.math.BigDecimal(info.baseEu)
                            .divide(java.math.BigDecimal.valueOf(recipe.mFluidInputs[0].amount)))),
                CriticalRecipeMaps.formatted(
                    "simple.turbine.efficiency",
                    CriticalEnergyMath.MIN_EFFICIENCY / 100,
                    CriticalEnergyMath.MAX_EFFICIENCY / 100),
                text("turbine.trend"),
                text("turbine.cycle"),
                text("turbine.condensation"));
        } else if (operation.equals("solar_dust")) {
            irradiation(new Plot(flow(info, false)));
            if (IsotopeRecipes.hasReaction(recipe)) {
                rows(
                    text("irradiation.batch"),
                    IsotopeFrontend.typeLabel(recipe),
                    IsotopeFrontend.formulaLabel(recipe));
            } else {
                rows(
                    text("irradiation.cycle"),
                    text("irradiation.parallel"),
                    text("irradiation.no_energy"),
                    text("irradiation.output"));
            }
        } else {
            boiler(
                info.plasma != null ? BOILER_PLASMA : operation.equals("solar_salt") ? BOILER_SALT : BOILER_WATER,
                new Plot(flow(info, true)));
            if (info.plasma != null) {
                rows(plasmaRows(info.plasma));
            } else if (info.solar != null) rows(solarRows(info.solar));
        }
    }

    public static String[] plasmaRows(com.miaokatze.gtsr.common.critical.CriticalPlasmaCatalog.Entry plasma) {
        java.math.BigInteger output = plasma.batchLitres(
            plasma.halfSaturation.multiply(java.math.BigInteger.valueOf(5)),
            CriticalSolarPolicy.PRIVATE_DIMENSION_FACTOR,
            CriticalSolarPolicy.COOLANTS.get(1),
            CriticalSolarPolicy.EXCITERS.get(1));
        java.math.BigDecimal coefficient = new java.math.BigDecimal(
            CriticalSolarPolicy.baseDenseSupercriticalLitres()
                .multiply(java.math.BigInteger.valueOf(5))
                .divide(java.math.BigInteger.valueOf(2))).multiply(new java.math.BigDecimal(plasma.hotLitres))
                    .divide(new java.math.BigDecimal(plasma.denseSteamLitres), 3, java.math.RoundingMode.HALF_UP);
        return new String[] { text("plasma.formula"),
            CriticalRecipeMaps.formatted("simple.plasma.maximum", plasmaNumber(coefficient)),
            CriticalRecipeMaps
                .formatted("simple.plasma.half", plasmaNumber(new java.math.BigDecimal(plasma.halfSaturation))),
            text("plasma.multiplier"), text("plasma.example"),
            CriticalRecipeMaps.formatted("simple.plasma.output", plasmaNumber(new java.math.BigDecimal(output))),
            CriticalRecipeMaps.formatted(
                "simple.plasma.heat",
                plasmaNumber(
                    new java.math.BigDecimal(plasma.equivalentEU(output)).divide(java.math.BigDecimal.valueOf(20)))) };
    }

    private static String plasmaNumber(java.math.BigDecimal value) {
        for (int power : new int[] { 12, 9, 6 }) {
            java.math.BigDecimal unit = java.math.BigDecimal.TEN.pow(power);
            if (value.compareTo(unit) >= 0) return number(
                value.divide(unit)
                    .setScale(3, java.math.RoundingMode.HALF_UP))
                + (power == 12 ? "T" : power == 9 ? "G" : "M");
        }
        return number(value.setScale(3, java.math.RoundingMode.HALF_UP));
    }

    public static List<String> plasmaTooltip(com.miaokatze.gtsr.common.critical.CriticalPlasmaCatalog.Entry plasma) {
        return java.util.Arrays.asList(
            CriticalRecipeMaps.text("showcase.plasma.variables"),
            CriticalRecipeMaps.text("showcase.solar.heat"),
            CriticalRecipeMaps
                .formatted("showcase.plasma.exact_half", number(new java.math.BigDecimal(plasma.halfSaturation))),
            CriticalRecipeMaps.text("showcase.plasma.exchanger"),
            CriticalRecipeMaps.formatted(
                "showcase.plasma.conversion",
                number(
                    new java.math.BigDecimal(plasma.denseSteamLitres)
                        .divide(new java.math.BigDecimal(plasma.hotLitres)))),
            CriticalRecipeMaps.formatted(
                "showcase.plasma.exact_maximum",
                number(new java.math.BigDecimal(plasma.hotLitres)),
                number(new java.math.BigDecimal(plasma.denseSteamLitres))));
    }

    public static List<String> solarTooltip(CriticalRecipeMaps.SolarDisplay solar) {
        List<String> tip = new java.util.ArrayList<>();
        tip.add(CriticalRecipeMaps.text("showcase.solar.heat"));
        if (solar.mode == CriticalRecipeMaps.SteamMode.SALT) {
            tip.add(CriticalRecipeMaps.text("showcase.solar.salt_supercritical"));
            tip.add(CriticalRecipeMaps.text("showcase.solar.salt_superheated"));
        }
        return tip;
    }

    /** Seven native-font lines: quantities describe the frozen funded batch, never the int slot ratio. */
    public static String[] solarRows(CriticalRecipeMaps.SolarDisplay solar) {
        boolean salt = solar.mode == CriticalRecipeMaps.SteamMode.SALT;
        return new String[] { CriticalRecipeMaps
            .formatted("simple.solar.formula", solarNumber(solar.coefficient), solarNumber(solar.halfSaturationStock)),
            text("solar.variables"), text("solar.multiplier"),
            CriticalRecipeMaps.formatted(
                "simple.solar.example",
                solarNumber(solar.exampleStock),
                number(java.math.BigDecimal.valueOf(solar.multiplier))),
            CriticalRecipeMaps
                .formatted("simple.solar.input." + (salt ? "salt" : "water"), solarNumber(solar.inputLitres)),
            CriticalRecipeMaps.formatted("simple.solar.output", solarNumber(solar.outputLitres)),
            CriticalRecipeMaps.formatted("simple.solar.heat", solarNumber(solar.heatEU)) };
    }

    private static String solarNumber(java.math.BigInteger value) {
        java.math.BigDecimal amount = new java.math.BigDecimal(value);
        java.math.BigDecimal tera = java.math.BigDecimal.valueOf(1_000_000_000_000L);
        java.math.BigDecimal giga = java.math.BigDecimal.valueOf(1_000_000_000L);
        java.math.BigDecimal mega = java.math.BigDecimal.valueOf(1_000_000L);
        if (amount.compareTo(tera) >= 0) return number(amount.divide(tera)) + "T";
        if (amount.compareTo(giga) >= 0) return number(amount.divide(giga)) + "G";
        if (amount.compareTo(mega) >= 0) return number(amount.divide(mega)) + "M";
        return number(amount);
    }

    private static void construction(DisplayInfo info) {
        int group = info.constructionGroup();
        label(text("build.title"), 7, 5, GOLD);
        String target = StatCollector.translateToLocal("gt.blockmachines.gtsr.critical." + info.kind.key + ".name");
        fitted(buildText("target", target), 7, 21, 130, INK);
        right((group + 1) + " / 3", 163, 21, MUTED);
        for (int i = 0; i < 3; i++) {
            int x = 6 + i * 53;
            frame(x, 32, 51, 14, i == group ? GOLD : EDGE);
            if (i == group) rect(x + 1, 33, x + 50, 45, 0xFF5B5140);
            centered(text("build.group." + i), x + 25, 35, i == group ? GOLD : MUTED);
        }
        for (int row = 0; row < 3; row++) {
            int y = buildY(row, false) - 24;
            int steps = info.constructionSteps(row);
            boolean pour = group == 0 && row == 0;
            boolean heat = group == 0 && row == 1;
            boolean cure = group == 0 && row == 2;
            if (row > 0) rect(5, y - 4, 165, y - 3, EDGE);
            String count = pour ? buildText("cells", NUMBER.format(steps))
                : heat ? buildText("time.minutes", steps / 1200)
                    : cure ? buildText("time.hours", CriticalFoundationChunk.CURING_DURATION / 72000)
                        : buildText("steps", NUMBER.format(steps));
            label("0" + (group * 3 + row + 1), 5, y, GOLD);
            int countX = right(count, 163, y, WATER);
            fitted(text("build.row." + group + "." + row), 20, y, countX - 23, INK);
            if (cure) {
                curing(y);
                continue;
            }
            int seconds = CriticalConstructionProgress.STEP_DURATION / 20;
            String rate = pour ? buildText("time.cell", CriticalFoundationChunk.CELL_DURATION / 20)
                : heat ? buildText("rate", NUMBER.format(CriticalFoundationChunk.HEATING_STEAM_PER_TICK))
                    : buildText("time.step", seconds);
            String sum = pour ? buildText("chunks", CriticalRecipeMaps.EXAMPLE_CHUNKS, CriticalFoundationChunk.CELLS)
                : heat ? NUMBER.format(steps) + " tick" : duration(steps * seconds);
            label(text(pour ? "build.cell" : heat ? "build.tick" : "build.unit"), 6, y + 13, MUTED);
            right(rate, 148, y + 13, MUTED);
            label(text("build.total"), 6, y + 13 + BUILD_TOTAL_OFFSET, GOLD);
            right(sum, 148, y + 13 + BUILD_TOTAL_OFFSET, MUTED);
        }
    }

    private static void curing(int y) {
        // Hide the two unused native slot rows. Optional fuel must never become a pattern ingredient.
        rect(2, y + 10, WIDTH - 2, BUILD_HEIGHT - 2, 0xFF26313A);
        GuiContainerManager.drawItem(6, y + 12, GTSRItemList.CriticalSteamEntangledSingularity.get(1));
        fitted(text("build.boost"), 27, y + 13, 122, GOLD);
        fitted(text("build.power"), 27, y + 24, 137, INK);
        rect(6, y + 37, 164, y + 63, 0xFF43342D);
        rect(6, y + 37, 8, y + 63, HEAT);
        fitted(text("build.interval"), 11, y + 40, 151, HEAT);
        fitted(text("build.consume"), 11, y + 51, 151, HEAT);
        fitted(text("build.formula"), 9, y + 68, 153, WATER);
    }

    private static String duration(int seconds) {
        if (seconds < 60) return buildText("seconds", seconds);
        return buildText("duration", seconds / 60, seconds % 60);
    }

    private static String buildText(String key, Object... values) {
        return CriticalRecipeMaps.formatted("simple.build." + key, values);
    }

    private static int right(String value, int right, int y, int color) {
        int x = right - Minecraft.getMinecraft().fontRenderer.getStringWidth(value);
        label(value, x, y, color);
        return x;
    }

    private static void fitted(String value, int x, int y, int available, int color) {
        int width = Minecraft.getMinecraft().fontRenderer.getStringWidth(value);
        if (width <= available) {
            label(value, x, y, color);
            return;
        }
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            GL11.glScalef((float) available / width, 1, 1);
            label(value, 0, 0, color);
        } finally {
            GL11.glPopMatrix();
        }
    }

    /** One heated path, coloured for this recipe's working fluid. */
    private static void boiler(int color, Plot p) {
        p.line(-31, 0, -13, 0, color);
        p.frame(-13, -8, 26, 16, color);
        int phase = phase(20);
        for (int i = 0; i < 4; i++) {
            int level = 4 + (phase + i * 3) % 8;
            p.rect(-9 + i * 5, 6 - level, -6 + i * 5, 6, color);
        }
        p.line(13, 0, 31, 0, color);
        int pulse = phase(14);
        p.rect(15 + pulse, -1, 18 + pulse, 2, color);
        p.input(color);
        p.output(color);
    }

    /** A ratchet rotor drives the power shaft; the lower pipe closes the condensate loop. */
    private static void turbine(Plot p) {
        p.input(HEAT);
        p.line(-31, 0, -31, -5, HEAT);
        p.line(-31, -5, -14, -5, HEAT);
        p.ring(0, -5, 14, EDGE);
        p.ring(0, -5, 11, HEAT);
        int rampTicks = 240;
        double t = phase(rampTicks);
        double ratio = (double) CriticalEnergyMath.MAX_EFFICIENCY / CriticalEnergyMath.MIN_EFFICIENCY;
        double angle = Math.PI / 32 * (t + (ratio - 1) * t * t / (2 * rampTicks));
        for (int i = 0; i < 6; i++) {
            double a = angle + i * Math.PI / 3;
            int x = (int) (Math.cos(a) * 11), y = -5 + (int) (Math.sin(a) * 11);
            p.line(0, -5, x, y, GOLD);
            p.line(x, y, x + (int) (Math.cos(a + 1) * 3), y + (int) (Math.sin(a + 1) * 3), GOLD);
            if (i == 0) p.rect(x - 1, y - 1, x + 2, y + 2, PLASMA);
        }
        p.rect(-2, -7, 3, -2, INK);
        p.line(14, -5, 28, -5, GOLD);
        p.chevron(29, -5, GOLD);
        p.line(31, 0, 31, 15, WATER);
        p.line(31, 15, -29, 15, WATER);
        p.line(-29, 15, -29, 7, WATER);
        p.rect(28 - phase(56), 14, 31 - phase(56), 17, WATER);
        p.output(WATER);
    }

    private static void irradiation(Plot p) {
        p.input(GOLD);
        p.line(-31, 0, -24, 0, GOLD);
        p.ring(-8, 0, 10, GOLD);
        p.rect(-13, -5, -2, 6, HEAT);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            p.line(
                -8 + (int) (Math.cos(a) * 13),
                (int) (Math.sin(a) * 13),
                -8 + (int) (Math.cos(a) * 16),
                (int) (Math.sin(a) * 16),
                GOLD);
        }
        for (int i = 0; i < 3; i++) {
            int x = 11 + (phase(18) + i * 6) % 18;
            p.line(x, -6, x + 3, -9, PLASMA);
            p.line(x, 0, x + 3, 0, GOLD);
            p.line(x, 6, x + 3, 9, PLASMA);
        }
        p.output(GOLD);
        p.frame(23, 18, 6, 6, PLASMA);
        p.rect(12, 23, 15, 26, GOLD);
        p.rect(19, 27, 22, 30, HEAT);
    }

    /** Ignition expands, sustain orbits steadily, fusion feeds three converging streams. */
    private static void stellar(String operation, Plot p) {
        boolean ignition = operation.equals("stellar_ignition"), fusion = operation.equals("sun");
        int radius = ignition ? 6 + phase(28) / 4 : 12;
        p.input(ignition ? HEAT : WATER);
        p.line(-31, 0, -17, 0, ignition ? HEAT : WATER);
        p.ring(0, 0, radius + 3, PLASMA);
        p.ring(0, 0, radius, ignition ? HEAT : GOLD);
        if (fusion) {
            for (int i = 0; i < 3; i++) {
                int y = -14 + i * 14;
                p.line(-31, y, -12, 0, SPECTRA[i]);
                int x = -31 + phase(24) * 19 / 24;
                int py = y - y * (x + 31) / 19;
                p.rect(x, py, x + 3, py + 2, SPECTRA[i]);
            }
        } else {
            double angle = phase(64) * Math.PI / 32;
            for (int i = 0; i < 2; i++) {
                int x = (int) (Math.cos(angle + i * Math.PI) * (radius + 3));
                int y = (int) (Math.sin(angle + i * Math.PI) * (radius + 3));
                p.rect(x - 1, y - 1, x + 2, y + 2, ignition ? HEAT : WATER);
            }
        }
        p.line(16, 0, 31, 0, PLASMA);
        p.output(PLASMA);
        p.rect(-4, -4, 5, 5, HEAT);
        p.rect(-2, -2, 3, 3, GOLD);
        p.rect(0, -1, 2, 2, INK);
    }

    private static void chemical(double multiplier) {
        int x = CHEMICAL_BAR_X;
        centered(text("chemical.bar"), x + CHEMICAL_BAR_WIDTH, 30, MUTED);
        frame(x, CHEMICAL_BAR_Y, CHEMICAL_BAR_WIDTH, CHEMICAL_BAR_HEIGHT, EDGE);
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, CHEMICAL_BAR_Y + CHEMICAL_BAR_HEIGHT - 2, 0);
            GL11.glScalef(1, (float) chemicalFillHeight(multiplier), 1);
            rect(2, -1, CHEMICAL_BAR_WIDTH - 2, 0, GOLD);
        } finally {
            GL11.glPopMatrix();
        }
        label(MAX_MULTIPLIER + "×", x + CHEMICAL_BAR_WIDTH + 4, CHEMICAL_BAR_Y, GOLD);
        label("1×", x + CHEMICAL_BAR_WIDTH + 4, CHEMICAL_BAR_Y + CHEMICAL_BAR_HEIGHT - 9, MUTED);
    }

    public static double chemicalFillHeight(double exampleMultiplier) {
        return (CHEMICAL_BAR_HEIGHT - 4) * exampleMultiplier / MAX_MULTIPLIER;
    }

    private static int phase(int duration) {
        return Config.criticalUiReducedMotion ? duration / 2
            : Math.floorMod(GTNEIDefaultHandler.getDrawTicks(), duration);
    }

    private static void chevron(int x, int y, int color) {
        line(x - 3, y - 3, x, y, color);
        line(x, y, x - 3, y + 3, color);
    }

    private static void frame(int x, int y, int width, int height, int color) {
        rect(x, y, x + width, y + 1, color);
        rect(x, y + height - 1, x + width, y + height, color);
        rect(x, y, x + 1, y + height, color);
        rect(x + width - 1, y, x + width, y + height, color);
    }

    /** Diagram geometry is local to the real native slot gap; labels retain their native 1x font. */
    private static final class Plot {

        private final Flow flow;
        private final int width;

        private Plot(Flow flow) {
            this.flow = flow;
            width = flow.diagramWidth;
        }

        private int x(int offset) {
            return flow.centerX + Math.round(offset * width / 64.0F);
        }

        private int y(int offset) {
            return flow.centerY + offset;
        }

        private void rect(int x1, int y1, int x2, int y2, int color) {
            CriticalNEIShowcase.rect(x(x1), y(y1), x(x2), y(y2), color);
        }

        private void line(int x1, int y1, int x2, int y2, int color) {
            CriticalNEIShowcase.line(x(x1), y(y1), x(x2), y(y2), color);
        }

        private void frame(int x, int y, int width, int height, int color) {
            line(x, y, x + width - 1, y, color);
            line(x, y + height - 1, x + width - 1, y + height - 1, color);
            line(x, y, x, y + height - 1, color);
            line(x + width - 1, y, x + width - 1, y + height - 1, color);
        }

        private void ring(int x, int y, int radius, int color) {
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12, b = (i + 1) * Math.PI / 12;
                line(
                    x + (int) Math.round(Math.cos(a) * radius),
                    y + (int) Math.round(Math.sin(a) * radius),
                    x + (int) Math.round(Math.cos(b) * radius),
                    y + (int) Math.round(Math.sin(b) * radius),
                    color);
            }
        }

        private void chevron(int x, int y, int color) {
            line(x - 3, y - 3, x, y, color);
            line(x, y, x - 3, y + 3, color);
        }

        private void input(int color) {
            CriticalNEIShowcase.line(flow.inputRight + 1, flow.centerY, x(-31), flow.centerY, color);
        }

        private void output(int color) {
            int edge = flow.outputLeft - 3;
            CriticalNEIShowcase.line(x(31), flow.centerY, edge, flow.centerY, color);
            CriticalNEIShowcase.chevron(edge, flow.centerY, color);
        }
    }

    private static void line(int x1, int y1, int x2, int y2, int color) {
        if (x1 == x2 || y1 == y2) {
            rect(Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2) + 1, Math.max(y1, y2) + 1, color);
            return;
        }
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        for (int i = 0; i <= steps; i++) {
            int x = x1 + (steps == 0 ? 0 : (x2 - x1) * i / steps);
            int y = y1 + (steps == 0 ? 0 : (y2 - y1) * i / steps);
            rect(x, y, x + 1, y + 1, color);
        }
    }

    public static String power(long eut) {
        // GT205 TooltipHelper.euRateText style; keep full integers even above its default
        // exponent threshold by passing the native formatter an explicit display option.
        String value = TooltipHelper.EU_VOLT_COLOR
            + NumberFormatUtil.formatNumber(
                eut,
                new FormatOptions().setDecimalPlaces(0)
                    .disableExponentialFormatting())
            + TooltipHelper.TIER_COLOR
            + " EU/t"
            + net.minecraft.util.EnumChatFormatting.GRAY;
        int maximum = gregtech.api.enums.VoltageIndex.MAX;
        int tier = Math.max(1, Math.min(maximum, GTUtility.getTier(eut)));
        long amps = eut <= GTValues.V[maximum] ? 1
            : eut / GTValues.V[maximum] + (eut % GTValues.V[maximum] == 0 ? 0 : 1);
        return value + " ("
            + TooltipHelper.AMP_COLOR
            + NumberFormatUtil.formatNumber(
                amps,
                new FormatOptions().setDecimalPlaces(0)
                    .disableExponentialFormatting())
            + "A "
            + GTUtility.getColoredTierNameFromTier((byte) tier)
            + ")";
    }

    private static String maxAmps(int amps) {
        return TooltipHelper.AMP_COLOR + NumberFormatUtil.formatNumber(
            amps,
            new FormatOptions().setDecimalPlaces(0)
                .disableExponentialFormatting())
            + "A "
            + GTUtility.getColoredTierNameFromTier((byte) gregtech.api.enums.VoltageIndex.MAX)
            + net.minecraft.util.EnumChatFormatting.GRAY;
    }

    public static String fusionDiscount(DisplayInfo info) {
        if (info.nativeEut <= 0) return "0";
        return number(
            java.math.BigDecimal.valueOf(info.nativeEut)
                .subtract(new java.math.BigDecimal(info.baseEu))
                .multiply(java.math.BigDecimal.valueOf(100))
                .divide(java.math.BigDecimal.valueOf(info.nativeEut), 4, java.math.RoundingMode.HALF_UP));
    }

    private static synchronized String number(Number value) {
        return NUMBER.format(value);
    }

    private static void chemicalRows(String... rows) {
        int y = CHEMICAL_TEXT_Y;
        for (int i = 0; i < rows.length; i++) {
            for (String line : Minecraft.getMinecraft().fontRenderer
                .listFormattedStringToWidth(rows[i], CHEMICAL_TEXT_WIDTH)) {
                label(line, 8, y, i == 0 ? GOLD : INK);
                y += 11;
            }
        }
    }

    private static void rows(String... rows) {
        int y = 97;
        var font = Minecraft.getMinecraft().fontRenderer;
        for (int i = 0; i < rows.length; i++) {
            java.util.List<String> lines;
            int suffix = rows[i].lastIndexOf(" (");
            if (rows[i].contains(" EU/t") && suffix >= 0 && font.getStringWidth(rows[i]) > 154) {
                // Keep the complete current/tier suffix together when the paid number needs its own line.
                lines = new java.util.ArrayList<>(font.listFormattedStringToWidth(rows[i].substring(0, suffix), 154));
                lines.add(net.minecraft.util.EnumChatFormatting.GRAY + rows[i].substring(suffix + 1));
            } else lines = font.listFormattedStringToWidth(rows[i], 154);
            for (String line : lines) {
                label(line, 8, y, i == 0 ? GOLD : i == 4 ? MUTED : INK);
                y += 11;
            }
        }
    }

    private static String text(String key) {
        return CriticalRecipeMaps.text("simple." + key);
    }

    private static void centered(String text, int center, int y, int color) {
        label(text, center - Minecraft.getMinecraft().fontRenderer.getStringWidth(text) / 2, y, color);
    }

    private static void label(String text, int x, int y, int color) {
        Minecraft.getMinecraft().fontRenderer.drawString(text, x, y, color);
    }

    private static void rect(int x1, int y1, int x2, int y2, int color) {
        Gui.drawRect(x1, y1, x2, y2, color);
    }
}
