// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtsr.common.commands.RuinLocateCommand;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.NavigatorNetwork;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A local directory; lookup admission, budgets and world access remain on the original server protocol. */
@SideOnly(Side.CLIENT)
public final class ProsperityNavigatorScreen extends ModularScreen {

    public static final String PANEL = "prosperity_navigator";
    private static int nextSerial;
    private final Model model;
    private final WorldClient world;
    private final int dimension;
    private boolean closed;

    public ProsperityNavigatorScreen(Model model) {
        super("gtsr", model.buildPanel());
        this.model = model;
        world = Minecraft.getMinecraft().theWorld;
        dimension = Minecraft.getMinecraft().thePlayer == null ? 0 : Minecraft.getMinecraft().thePlayer.dimension;
        pausesGame(false);
    }

    public static void open() {
        ClientGUI.open(new ProsperityNavigatorScreen(new Model()));
    }

    public Model model() {
        return model;
    }

    public void receive(NavigatorNetwork.Result result) {
        if (!closed && ModularScreen.getCurrent() == this) model.receive(result);
    }

    @Override
    public void onClose() {
        closed = true;
        model.pending = false;
        super.onClose();
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != world || mc.thePlayer == null
            || mc.thePlayer.dimension != dimension
            || !NavigatorNetwork.holdsCompass(mc.thePlayer)) {
            model.pending = false;
            close();
            return;
        }
        model.tick(System.currentTimeMillis());
    }

    @Override
    public void onResize(int width, int height) {
        model.layout(getMainPanel(), width, height);
        super.onResize(width, height);
    }

    public static final class Model implements NavigatorLayout.Session {

        private final List<String> ids = RuinLocateCommand.names();
        private String query = "", statusKey = "gtsr.navigator.hint", language = "";
        private int selected = -1, requestSerial, requestedIndex = -1, x, z, distance;
        private long requestedAt;
        private boolean pending;
        private final UiSkin.Context skin = new UiSkin.Context(V8Skins.of(BuiltinSkins.INDUSTRIAL));
        private Runnable refreshDirectory = () -> {};
        private int panelWidth, panelHeight;

        public boolean pending() {
            return pending;
        }

        public int requestSerial() {
            return requestSerial;
        }

        public int requestedIndex() {
            return requestedIndex;
        }

        public int selectedIndex() {
            return selected;
        }

        public String statusKey() {
            return statusKey;
        }

        public String query() {
            return query;
        }

        public void search(String value) {
            if (query.equals(value)) return;
            query = value;
            refreshDirectory.run();
        }

        public void select(int index) {
            if (pending || index < 0 || index >= ids.size() || index == selected) return;
            selected = index;
            statusKey = "gtsr.navigator.hint";
        }

        public void request() {
            if (selected < 0 || pending) return;
            pending = true;
            requestedAt = System.currentTimeMillis();
            requestedIndex = selected;
            nextSerial = nextSerial == Integer.MAX_VALUE ? 1 : nextSerial + 1;
            requestSerial = nextSerial;
            statusKey = "gtsr.navigator.searching";
            NavigatorNetwork.query(requestedIndex, requestSerial);
        }

        public void receive(NavigatorNetwork.Result result) {
            if (!pending || result.serial != requestSerial || result.index != requestedIndex) return;
            pending = false;
            x = result.x;
            z = result.z;
            distance = result.distance;
            statusKey = result.status == 1 ? "gtsr.navigator.coordinates"
                : result.status == 3 ? "gtsr.navigator.cooldown"
                    : result.status == 4 ? "gtsr.navigator.timeout" : "gtsr.navigator.missing";
        }

        public void tick(long now) {
            if (pending && now - requestedAt > 60000) {
                pending = false;
                statusKey = "gtsr.navigator.timeout";
            }
            String currentLanguage = Minecraft.getMinecraft().gameSettings.language;
            if (!language.equals(currentLanguage)) {
                language = currentLanguage;
                refreshDirectory.run();
            }
        }

        public ModularPanel buildPanel() {
            ModularPanel panel = new ModularPanel(PANEL);
            skin.attachPanel(panel);
            panel.background(
                skin.skin()
                    .surfaces()
                    .panelBackground());
            layout(panel, 640, 360);
            return panel;
        }

        private void layout(ModularPanel panel, int width, int height) {
            int w = Math.max(1, Math.min(420, width - 20));
            int h = Math.max(1, Math.min(318, height - 20));
            if (w == panelWidth && h == panelHeight) return;
            panelWidth = w;
            panelHeight = h;
            panel.removeAll();
            panel.size(w, h);
            refreshDirectory = NavigatorLayout.attach(panel, skin, this, w, h);
        }

        @Override
        public List<String> results() {
            String filter = query.trim()
                .toLowerCase(Locale.ROOT);
            return ids.stream()
                .filter(
                    id -> id.contains(filter) || name(id).toLowerCase(Locale.ROOT)
                        .contains(filter))
                .collect(Collectors.toList());
        }

        @Override
        public String name(String id) {
            return RuinLocateCommand.displayName(id);
        }

        @Override
        public boolean isSelected(String id) {
            return selected >= 0 && id.equals(ids.get(selected));
        }

        @Override
        public void select(String id) {
            select(ids.indexOf(id));
        }

        @Override
        public boolean canLocate() {
            return selected >= 0 && !pending;
        }

        @Override
        public void locate() {
            request();
        }

        @Override
        public String status() {
            return "gtsr.navigator.coordinates".equals(statusKey)
                ? StatCollector.translateToLocalFormatted(statusKey, x, z, distance)
                : StatCollector.translateToLocal(statusKey);
        }

        @Override
        public String selectedName() {
            return selected < 0 ? "" : name(ids.get(selected));
        }

        @Override
        public void close() {
            ModularScreen current = ModularScreen.getCurrent();
            if (current != null) current.close();
        }
    }
}
