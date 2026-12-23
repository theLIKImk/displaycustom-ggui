package io.github.displaycustom.ggui.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;

/** Builds a definition using the same properties as a YAML panel. */
public final class PanelBuilder {
    public enum Type {
        LABEL, BUTTON, CHECKBOX, RADIO, SLIDER, PROGRESS, LIST, TEXTBOX, DROPDOWN, TABS, PROMPT, ITEM_GRID,
        UP_DOWN, GROUP_BOX, STATUS_BAR
    }

    public enum Surface { BODY, TITLE, CONTROL, ACCENT, MUTED, DANGER }

    private final String name;
    private final Map<String, Object> properties = new LinkedHashMap<>();
    private final Map<String, ControlBuilder> controls = new LinkedHashMap<>();

    public PanelBuilder(String name, String title) {
        this.name = Objects.requireNonNull(name);
        properties.put("title", Objects.requireNonNull(title));
    }

    public String name() { return name; }

    public PanelBuilder size(double width, double height) {
        properties.put("width", width);
        properties.put("height", height);
        return this;
    }

    public PanelBuilder distance(double distance) {
        properties.put("distance", distance);
        return this;
    }

    public PanelBuilder permission(String permission) {
        properties.put("permission", Objects.requireNonNull(permission));
        return this;
    }

    public PanelBuilder openCommand(String command) {
        properties.put("open-command", Objects.requireNonNull(command));
        return this;
    }

    public PanelBuilder openItem(Material material, NamespacedKey model) {
        properties.put("open-item.material", material.name());
        if (model == null) properties.remove("open-item.item-model");
        else properties.put("open-item.item-model", model.toString());
        return this;
    }

    public PanelBuilder skin(Surface surface, NamespacedKey model) {
        properties.put("skin." + surface.name().toLowerCase(Locale.ROOT), model == null ? "" : model.toString());
        return this;
    }

    public PanelBuilder control(String name, Type type, double x, double y, double width, double height,
                                Consumer<ControlBuilder> configure) {
        return control(name, definition(type, x, y, width, height, configure));
    }

    public PanelBuilder control(String name, NamespacedKey type, double x, double y, double width, double height,
                                Consumer<ControlBuilder> configure) {
        return control(name, definition(type, x, y, width, height, configure));
    }

    private PanelBuilder control(String name, ControlBuilder control) {
        if (name == null || !name.matches("[a-z0-9][a-z0-9_-]{0,47}")) throw new IllegalArgumentException("Invalid control name");
        if (controls.containsKey(name)) throw new IllegalArgumentException("Duplicate control " + name);
        controls.put(name, control);
        return this;
    }

    public static ControlBuilder definition(Type type, double x, double y, double width, double height,
                                            Consumer<ControlBuilder> configure) {
        return definition(type.name().toLowerCase(Locale.ROOT).replace('_', '-'), x, y, width, height, configure);
    }

    public static ControlBuilder definition(NamespacedKey type, double x, double y, double width, double height,
                                            Consumer<ControlBuilder> configure) {
        return definition(type.toString(), x, y, width, height, configure);
    }

    private static ControlBuilder definition(String type, double x, double y, double width, double height,
                                             Consumer<ControlBuilder> configure) {
        var control = new ControlBuilder();
        control.property("type", type).property("x", x).property("y", y).property("width", width).property("height", height);
        configure.accept(control);
        return control;
    }

    /** Returns an independent configuration section. GGUI validates it when registering or updating. */
    public ConfigurationSection build() {
        var result = new MemoryConfiguration();
        properties.forEach(result::set);
        var root = result.createSection("controls");
        for (var entry : controls.entrySet()) {
            var section = root.createSection(entry.getKey());
            entry.getValue().properties.forEach(section::set);
        }
        return result;
    }

    public static final class ControlBuilder {
        private final Map<String, Object> properties = new LinkedHashMap<>();

        private ControlBuilder() {}

        /** Sets any scalar or list property supported by the YAML format. */
        public ControlBuilder property(String key, Object value) {
            if (value == null) properties.remove(key);
            else if (value instanceof List<?> list) properties.put(key, List.copyOf(list));
            else if (value instanceof String || value instanceof Number || value instanceof Boolean) properties.put(key, value);
            else throw new IllegalArgumentException("Unsupported control property: " + key);
            return this;
        }

        public ControlBuilder text(String text) { return property("text", text); }
        public ControlBuilder tooltip(String tooltip) { return property("tooltip", tooltip); }
        public ControlBuilder value(String value) { return property("value", value); }
        public ControlBuilder options(String... options) { return property("options", List.of(options)); }
        public ControlBuilder command(String command) { return property("command", command); }
        public ControlBuilder data(String key, String value) { return property("data." + key, value); }

        public ConfigurationSection build() {
            var result = new MemoryConfiguration();
            properties.forEach(result::set);
            return result;
        }

        public ControlBuilder page(String tabBar, int index) {
            return property("tab.control", tabBar).property("tab.index", index);
        }

        public ControlBuilder grid(int rows, int columns, int slots) {
            return property("rows", rows).property("columns", columns).property("slots", slots);
        }
    }
}
