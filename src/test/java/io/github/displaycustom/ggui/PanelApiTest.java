package io.github.displaycustom.ggui;

import static org.junit.jupiter.api.Assertions.*;

import io.github.displaycustom.ggui.api.PanelBuilder;
import io.github.displaycustom.ggui.api.PanelBuilder.Type;
import io.github.displaycustom.ggui.api.GguiService.PanelView;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.bukkit.NamespacedKey;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

class PanelApiTest {
    @Test
    void panelViewCannotMutateTheRuntimeAnchor() {
        var location = new Location(null, 1, 2, 3, 40, 5);
        var view = new PanelView(location, "preview-0");
        location.setX(20);
        view.origin().setY(30);
        assertEquals(1, view.origin().getX());
        assertEquals(2, view.origin().getY());
        assertEquals("preview-0", view.hoveredControl());
    }

    @Test
    void builderProducesAReusableRuntimeDefinitionWithTabAndGridControls() {
        var builder = new PanelBuilder("menu", "玩家菜单")
            .size(1.8, 1.2)
            .permission("example.menu")
            .skin(PanelBuilder.Surface.TITLE, new NamespacedKey("example", "menu_title"))
            .control("pages", Type.TABS, 0, .30, 1.6, .14, c -> c.options("设置", "物品"))
            .control("status", Type.LABEL, 0, .02, 1.6, .14, c -> c.text("就绪").page("pages", 0))
            .control("items", Type.ITEM_GRID, 0, -.08, 1.6, .40, c -> c.grid(2, 4, 6).page("pages", 1));
        var snapshot = builder.build();
        snapshot.set("title", "修改后的独立配置");
        var form = Form.runtime(new NamespacedKey("example", builder.name()), builder.build(), Map.of());
        assertEquals("example:menu", form.id());
        assertEquals("玩家菜单", form.title());
        assertEquals("example.menu", form.permission());
        assertEquals(new NamespacedKey("example", "menu_title"), form.skin().get(Panel.Surface.TITLE));
        assertEquals(new Form.Page("pages", 1), form.controls().get(2).page());
        assertEquals(new Form.Grid(2, 4, 6), form.controls().get(2).grid());
        assertEquals(EnumSet.complementOf(EnumSet.of(Form.Type.CUSTOM)).stream().map(Enum::name).collect(Collectors.toSet()),
            EnumSet.allOf(Type.class).stream().map(Enum::name).collect(Collectors.toSet()));
    }

    @Test
    void runtimeDefinitionsValidateCollidingBindingsAndIgnoreTheirOwnPreviousDefinition() {
        var builder = new PanelBuilder("menu", "菜单").openCommand("example-menu")
            .control("status", Type.LABEL, 0, 0, 1.4, .15, c -> c.text("就绪"));
        var first = Form.runtime(new NamespacedKey("example", "menu"), builder.build(), Map.of());
        var other = Form.runtime(new NamespacedKey("other", "menu"), builder.build(), Map.of());
        assertThrows(IllegalArgumentException.class, () -> GguiPlugin.validateBindings(other, List.of(first)));
        assertDoesNotThrow(() -> GguiPlugin.validateBindings(first, List.of(first)));
        assertThrows(IllegalArgumentException.class, () -> Form.runtime(new NamespacedKey("example", "bad/path"), builder.build(), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> builder.control("status", Type.BUTTON, 0, 0, 1, .15, c -> {}));
    }

    @Test
    void customTypesCanBeDeclaredBeforeTheProviderIsEnabled() {
        var type = new NamespacedKey("example", "counter");
        var builder = new PanelBuilder("controls", "扩展控件")
            .control("counter", type, 0, 0, 1.4, .15,
                c -> c.text("计数 {value}").value("7").data("prefix", "累计"));
        var form = Form.load("custom-controls", builder.build(), Map.of());
        var control = form.controls().getFirst();
        assertEquals(Form.Type.CUSTOM, control.type());
        assertEquals(type, control.customType());
        assertEquals("example:counter", control.typeId());
        assertEquals("7", control.value());
        assertEquals(Map.of("prefix", "累计"), control.data());
        assertThrows(UnsupportedOperationException.class, () -> control.data().put("prefix", "其他"));
    }

    @Test
    void looseDefinitionsUseTheSameLayoutAndTabValidationAsAFile() {
        var section = PanelBuilder.definition(new NamespacedKey("example", "counter"), 0, 0, 1.4, .15,
            c -> c.page("tabs", 0).property("data.increment", 2)).build();
        var counter = Form.readControl("counter", section, 1.8, 1.2);
        assertEquals("2", counter.data().get("increment"));
        assertThrows(IllegalArgumentException.class, () -> Form.validateControls(List.of(counter)));

        var tabSection = PanelBuilder.definition(Type.TABS, 0, .25, 1.4, .15, c -> c.options("第一页")).build();
        var tabs = Form.readControl("tabs", tabSection, 1.8, 1.2);
        assertDoesNotThrow(() -> Form.validateControls(List.of(tabs, counter)));
        section.set("type", "custom");
        assertThrows(IllegalArgumentException.class, () -> Form.readControl("counter", section, 1.8, 1.2));
    }
}
