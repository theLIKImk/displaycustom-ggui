package io.github.displaycustom.ggui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PanelConfigTest {
    private YamlConfiguration resource(String path) throws Exception {
        try (var input = getClass().getResourceAsStream(path)) {
            assertNotNull(input);
            var yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            return yaml;
        }
    }

    @Test
    void defaultFileLoadsAllControlTypesAndNoLegacyLauncher() throws Exception {
        var form = Form.load("default", resource("/panels/default.yml"), Map.of());
        assertEquals(7, form.controls().stream().map(Form.Control::type).distinct().count());
        assertEquals("control-panel", form.command());
        assertNull(form.item());
        var plugin = resource("/plugin.yml");
        assertEquals(java.util.Set.of("dc-ggui"), plugin.getConfigurationSection("commands").getKeys(false));
        assertEquals("displaycustom.ggui.admin", plugin.getString("commands.dc-ggui.permission"));
        assertEquals(java.util.List.of("PlaceholderAPI"), plugin.getStringList("softdepend"));
    }

    @Test
    void itemBindingIsExplicitAndOutOfBoundsControlsAreRejected() throws Exception {
        var yaml = resource("/panels/default.yml");
        yaml.set("open-item.material", "PAPER");
        yaml.set("open-item.item-model", "example:settings");
        var form = Form.load("settings", yaml, Map.of());
        assertEquals(Material.PAPER, form.item().material());
        assertEquals(new NamespacedKey("example", "settings"), form.item().model());
        yaml.set("controls.welcome.y", 10);
        assertThrows(IllegalArgumentException.class, () -> Form.load("settings", yaml, Map.of()));
    }

    @Test
    void draggingKeepsPanelFacingTheEyeAndGrabNearCrosshair() {
        for (float yaw : new float[]{0, 60, 178, -95}) {
            for (float pitch : new float[]{0, 37, -42}) {
                var eye = new Location(null, 5, 65, -8, yaw, pitch);
                var center = Panel.draggedCenter(eye, -.56, .50, 1.9);
                var axes = Panel.Axes.at(center);
                var toEye = eye.toVector().subtract(center.toVector()).normalize();
                assertEquals(1, axes.front().dot(toEye), 1e-7);
                var grabbed = center.toVector().add(axes.right().multiply(-.56)).add(axes.up().multiply(.50));
                var targeted = eye.clone().add(eye.getDirection().multiply(1.9)).toVector();
                assertEquals(0, grabbed.distance(targeted), .003);
            }
        }
    }

    @Test
    void advancedSampleResolvesTabPagesAndOnlyConfiguredGridCells() throws Exception {
        var yaml = resource("/panels/widgets.yml");
        var form = Form.load("widgets", yaml, Map.of());
        assertEquals(java.util.Set.of(Form.Type.TABS, Form.Type.TEXTBOX, Form.Type.DROPDOWN, Form.Type.PROMPT,
                Form.Type.LABEL, Form.Type.ITEM_GRID),
            form.controls().stream().map(Form.Control::type).collect(java.util.stream.Collectors.toSet()));
        var control = form.controls().stream().filter(c -> c.id().equals("player-items")).findFirst().orElseThrow();
        assertEquals(new Form.Page("pages", 1), control.page());
        var grid = control.grid();
        assertEquals(8, grid.slots());
        assertEquals(2, grid.rows());
        assertEquals(5, grid.columns());
        for (int slot = 0; slot < grid.slots(); slot++) {
            var cell = grid.cell(control.box(), slot);
            assertEquals(slot, grid.slotAt(control.box(), cell.x(), cell.y()));
        }
        var unused = grid.cell(control.box(), 8);
        assertEquals(-1, grid.slotAt(control.box(), unused.x(), unused.y()));

        yaml.set("controls.player-items.slots", 11);
        assertThrows(IllegalArgumentException.class, () -> Form.load("widgets", yaml, Map.of()));
        yaml.set("controls.player-items.slots", 8);
        yaml.set("controls.player-items.tab.index", 2);
        assertThrows(IllegalArgumentException.class, () -> Form.load("widgets", yaml, Map.of()));
    }

    @Test
    void desktopSampleProvidesClampedIntegerStep() throws Exception {
        var yaml = resource("/panels/desktop.yml");
        var form = Form.load("desktop", yaml, Map.of());
        var control = form.controls().stream().filter(c -> c.type() == Form.Type.UP_DOWN).findFirst().orElseThrow();
        assertEquals(12, control.range().adjust(10, 1));
        assertEquals(-10, control.range().adjust(-9, -1));
        assertEquals(50, control.range().adjust(49, Integer.MAX_VALUE));
        assertFalse(control.tooltip().isBlank());
        yaml.set("controls.amount.step", 0);
        assertThrows(IllegalArgumentException.class, () -> Form.load("desktop", yaml, Map.of()));
    }

    @Test
    void desktopSampleIncludesEveryControlAndEveryPageHasContent() throws Exception {
        var form = Form.load("desktop", resource("/panels/desktop.yml"), Map.of());
        var types = form.controls().stream().map(Form.Control::type).collect(java.util.stream.Collectors.toSet());
        assertEquals(java.util.EnumSet.complementOf(java.util.EnumSet.of(Form.Type.CUSTOM)), types);
        var tabs = form.controls().stream().filter(c -> c.type() == Form.Type.TABS).findFirst().orElseThrow();
        for (int i = 0; i < tabs.options().size(); i++) {
            var page = new Form.Page(tabs.id(), i);
            assertTrue(form.controls().stream().anyMatch(c -> page.equals(c.page())), "Empty page " + i);
        }
        assertTrue(form.controls().stream().anyMatch(c -> !c.tooltip().isBlank()));
        var storage = form.controls().stream().filter(c -> c.type() == Form.Type.ITEM_GRID).findFirst().orElseThrow();
        assertEquals(new Form.Grid(2, 5, 8), storage.grid());
    }

    @Test
    void inspectorLayoutSharesTheYamlContentBounds() {
        var layout = PanelInspector.parseLayout(" -.20 ", ".10", "1.0", ".15");
        assertEquals(new Form.Box(-.2, .1, 1.0, .15), layout);
        assertTrue(Form.fits(layout, 1.8, 1.2));
        assertFalse(Form.fits(PanelInspector.parseLayout("0", ".4", "1", ".2"), 1.8, 1.2));
        assertFalse(Form.fits(PanelInspector.parseLayout("NaN", "0", "1", ".15"), 1.8, 1.2));
        assertFalse(Form.fits(PanelInspector.parseLayout("0", "0", "Infinity", ".15"), 1.8, 1.2));
        assertFalse(Form.fits(PanelInspector.parseLayout("0", "0", ".01", ".15"), 1.8, 1.2));
        assertNull(PanelInspector.parseLayout("0", "0", "invalid", ".15"));
    }

    @Test
    void placementDistinguishesPanelsSideBySideFromPanelsOnTheSameSightline() {
        var eye = new Location(null, 0, 0, 0);
        var first = new Location(null, 0, 0, 1.9, 180, 0);
        var behindFirst = new Location(null, 0, 0, 2.7, 180, 0);
        var beside = new Location(null, 2.3, 0, 1.9);
        beside.setDirection(eye.toVector().subtract(beside.toVector()));
        var behindEye = new Location(null, 0, 0, -1.9);
        var firstBox = PanelPlacement.project(eye, first, 2.05, 1.1);
        assertNotNull(firstBox);
        assertTrue(firstBox.overlaps(PanelPlacement.project(eye, behindFirst, 2.05, 1.1)));
        assertFalse(firstBox.overlaps(PanelPlacement.project(eye, beside, 2.05, 1.1)));
        assertNull(PanelPlacement.project(eye, behindEye, 2.05, 1.1));
    }

    @Test
    void reloadReadsNewSnapshotAndReportsTheInvalidFile(@TempDir Path folder) throws Exception {
        Files.writeString(folder.resolve("config.yml"), "{}");
        Path directory = Files.createDirectory(folder.resolve("panels"));
        Path window = directory.resolve("desktop.yml");
        var desktop = resource("/panels/desktop.yml");
        desktop.save(window.toFile());
        var original = GguiPlugin.readForms(folder.toFile(), true, warning -> fail(warning)).panels();
        assertEquals("常见窗体控件", original.get("desktop").title());
        desktop.set("title", "修改后的窗体");
        desktop.set("open-command", "desktop-test");
        desktop.save(window.toFile());
        var updated = GguiPlugin.readForms(folder.toFile(), true, warning -> fail(warning)).panels();
        assertEquals("desktop-test", updated.get("desktop").command());
        assertEquals("修改后的窗体", updated.get("desktop").title());
        Files.writeString(directory.resolve("broken.yml"), "controls: [");
        var failure = assertThrows(java.io.IOException.class,
            () -> GguiPlugin.readForms(folder.toFile(), true, warning -> fail(warning)));
        assertTrue(failure.getMessage().contains("broken.yml"));
        assertEquals("常见窗体控件", original.get("desktop").title());
    }
}
