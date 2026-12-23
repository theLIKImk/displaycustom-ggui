package io.github.displaycustom.ggui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

record Form(String id, String title, String permission, String command, ItemBinding item,
            double width, double height, double distance, Map<Panel.Surface, NamespacedKey> skin,
            List<Control> controls) {
    static final double HEADER = .20;
    private static final String ID = "[a-z0-9][a-z0-9_-]{0,47}";

    enum Type {
        LABEL, BUTTON, CHECKBOX, RADIO, SLIDER, PROGRESS, LIST, TEXTBOX, DROPDOWN, TABS, PROMPT, ITEM_GRID,
        UP_DOWN, GROUP_BOX, STATUS_BAR, CUSTOM
    }

    record Control(String id, Type type, Box box, String text, String group, String value,
                   int step, List<String> options, String command, Page page, Grid grid, int maxLength, String message,
                   boolean visible, boolean enabled, Range range, String tooltip, NamespacedKey customType,
                   Map<String, String> data) {
        String typeId() {
            return customType == null ? type.name().toLowerCase(Locale.ROOT).replace('_', '-') : customType.toString();
        }
    }

    record Range(int min, int max, int step) {
        int adjust(int value, int direction) {
            return (int) Math.clamp(value + (long) direction * step, min, max);
        }
    }

    record Page(String control, int index) {}

    record Grid(int rows, int columns, int slots) {
        Box cell(Box area, int slot) {
            double width = area.width / columns;
            double height = area.height / rows;
            return new Box(area.x - area.width / 2 + (slot % columns + .5) * width,
                area.y + area.height / 2 - (slot / columns + .5) * height, width * .91, height * .91);
        }

        int slotAt(Box area, double x, double y) {
            for (int slot = 0; slot < slots; slot++) {
                if (cell(area, slot).contains(x, y)) return slot;
            }
            return -1;
        }
    }

    record Box(double x, double y, double width, double height) {
        boolean contains(double px, double py) {
            return Math.abs(px - x) <= width / 2 && Math.abs(py - y) <= height / 2;
        }
    }

    record ItemBinding(Material material, NamespacedKey model) {
        boolean matches(ItemStack stack) {
            if (stack == null || stack.getType() != material) return false;
            if (model == null) return true;
            var meta = stack.getItemMeta();
            return meta != null && model.equals(meta.getItemModel());
        }
    }

    static Form load(String id, ConfigurationSection yaml, Map<Panel.Surface, NamespacedKey> defaultSkin) {
        requireId(id, "窗体");
        return read(id, yaml, defaultSkin);
    }

    static Form runtime(NamespacedKey key, ConfigurationSection yaml, Map<Panel.Surface, NamespacedKey> defaultSkin) {
        requireId(key.getKey(), "窗体");
        return read(key.toString(), yaml, defaultSkin);
    }

    private static Form read(String id, ConfigurationSection yaml, Map<Panel.Surface, NamespacedKey> defaultSkin) {
        double width = dimension(yaml, "width", 1.8, .75, 2.4);
        double height = dimension(yaml, "height", 1.2, .55, 1.8);
        double distance = dimension(yaml, "distance", 1.9, 1.4, 2.8);
        String command = yaml.getString("open-command", "").trim().toLowerCase(Locale.ROOT);
        if (!command.isEmpty()) {
            requireId(command, "open-command");
            if (Set.of("ggui", "dc-ggui").contains(command)) throw new IllegalArgumentException("命令已保留 " + command);
        }
        ItemBinding item = null;
        var itemSection = yaml.getConfigurationSection("open-item");
        if (itemSection != null) {
            Material material = Material.matchMaterial(itemSection.getString("material", ""));
            if (material == null) {
                throw new IllegalArgumentException("open-item.material 必须是有效物品");
            }
            item = new ItemBinding(material, modelKey(itemSection.getString("item-model", "")));
        } else if (yaml.contains("open-item")) {
            throw new IllegalArgumentException("open-item 必须包含 material");
        }

        var controls = new ArrayList<Control>();
        var section = yaml.getConfigurationSection("controls");
        if (section == null || section.getKeys(false).isEmpty() || section.getKeys(false).size() > 24) {
            throw new IllegalArgumentException("controls 需要 1 至 24 个控件");
        }
        for (String key : section.getKeys(false)) {
            var config = section.getConfigurationSection(key);
            if (config == null) throw new IllegalArgumentException("控件配置无效 " + key);
            controls.add(readControl(key, config, width, height));
        }
        validateControls(controls);
        return new Form(id, yaml.getString("title", id), yaml.getString("permission", "").trim(), command, item,
            width, height, distance, readSkin(yaml, defaultSkin), List.copyOf(controls));
    }

    static Control readControl(String key, ConfigurationSection config, double width, double height) {
        requireId(key, "控件");
        String typeId = config.getString("type", "");
        NamespacedKey custom = null;
        Type type;
        if (typeId.contains(":")) {
            custom = NamespacedKey.fromString(typeId);
            if (custom == null) throw new IllegalArgumentException("自定义控件类型无效 " + typeId);
            type = Type.CUSTOM;
        } else {
            try {
                type = Type.valueOf(typeId.toUpperCase(Locale.ROOT).replace('-', '_'));
                if (type == Type.CUSTOM) throw new IllegalArgumentException();
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("控件类型无效 " + key);
            }
        }
        var box = new Box(config.getDouble("x"), config.getDouble("y"),
            dimension(config, "width", width - .1, .12, width),
            dimension(config, "height", .16, .08, height));
        if (!fits(box, width, height)) {
            throw new IllegalArgumentException("控件越过窗体内容区 " + key);
        }
        String group = config.getString("group", "default");
        Range range = type == Type.UP_DOWN ? readRange(config, key) : null;
        String value = config.getString("value", range == null ? defaultValue(type) : Integer.toString(range.min));
        if (range != null) {
            try {
                int initial = Integer.parseInt(value.trim());
                if (initial < range.min || initial > range.max) throw new NumberFormatException();
                value = Integer.toString(initial);
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("数值微调控件的 value 必须是范围内的整数 " + key);
            }
        }
        List<String> options = config.getStringList("options");
        int optionLimit = type == Type.TABS ? 8 : 20;
        if ((type == Type.LIST || type == Type.DROPDOWN || type == Type.TABS)
            && (options.isEmpty() || options.size() > optionLimit)) {
            throw new IllegalArgumentException("控件需要 1 至 " + optionLimit + " 个 options " + key);
        }
        Page page = null;
        if (config.contains("tab")) {
            var tab = config.getConfigurationSection("tab");
            if (tab == null || !tab.isInt("index") || type == Type.TABS) {
                throw new IllegalArgumentException("tab 需要 control 和整数 index，标签页条本身不能嵌套 " + key);
            }
            page = new Page(tab.getString("control", ""), tab.getInt("index"));
        }
        Grid grid = type == Type.ITEM_GRID ? readGrid(config, box, key) : null;
        int maxLength = config.getInt("max-length", 80);
        if (type == Type.TEXTBOX && (maxLength < 1 || maxLength > 256 || value.length() > maxLength)) {
            throw new IllegalArgumentException("文本框 max-length 必须介于 1 和 256，且能容纳默认值 " + key);
        }
        return new Control(key, type, box, config.getString("text", ""), group, value,
            Math.clamp(config.getInt("step", 5), 1, 100), List.copyOf(options), config.getString("command", "").trim(),
            page, grid, maxLength, config.getString("message", ""),
            config.getBoolean("visible", true), config.getBoolean("enabled", true), range,
            config.getString("tooltip", ""), custom, custom == null ? Map.of() : readData(config));
    }

    private static Map<String, String> readData(ConfigurationSection config) {
        if (!config.contains("data")) return Map.of();
        ConfigurationSection section = config.getConfigurationSection("data");
        if (section == null) throw new IllegalArgumentException("控件 data 必须是键值映射");
        var result = new java.util.LinkedHashMap<String, String>();
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            if (!(value instanceof String || value instanceof Boolean || value instanceof Number)) {
                throw new IllegalArgumentException("控件 data 只支持字符串、数字和布尔值 " + key);
            }
            result.put(key, value.toString());
        }
        return Map.copyOf(result);
    }

    static boolean fits(Box box, double width, double height) {
        return Double.isFinite(box.x) && Double.isFinite(box.y)
            && box.width >= .12 && box.height >= .08
            && Math.abs(box.x) + box.width / 2 <= width / 2
            && box.y + box.height / 2 <= height / 2 - HEADER
            && box.y - box.height / 2 >= -height / 2;
    }

    private static Range readRange(ConfigurationSection config, String id) {
        for (String field : List.of("min", "max", "step")) {
            if (config.contains(field) && !config.isInt(field)) {
                throw new IllegalArgumentException("数值微调控件需要整数 " + field + " " + id);
            }
        }
        var range = new Range(config.getInt("min", 0), config.getInt("max", 100), config.getInt("step", 1));
        if (range.min > range.max || range.step < 1) {
            throw new IllegalArgumentException("数值微调控件的范围或步长无效 " + id);
        }
        return range;
    }

    private static String defaultValue(Type type) {
        return switch (type) {
            case CHECKBOX, RADIO -> "false";
            case SLIDER, PROGRESS, LIST, DROPDOWN, TABS -> "0";
            default -> "";
        };
    }

    private static Grid readGrid(ConfigurationSection config, Box box, String id) {
        int rows = config.getInt("rows", 1);
        int columns = config.getInt("columns", 3);
        if (rows < 1 || rows > 6 || columns < 1 || columns > 9
            || box.width / columns < .09 || box.height / rows < .09) {
            throw new IllegalArgumentException("物品格行列或单格尺寸无效 " + id);
        }
        int slots = config.getInt("slots", rows * columns);
        if (slots < 1 || slots > rows * columns) throw new IllegalArgumentException("物品格数量超出行列容量 " + id);
        return new Grid(rows, columns, slots);
    }

    static void validateControls(List<Control> controls) {
        if (controls.size() > 24) throw new IllegalArgumentException("每个窗体最多支持 24 个控件");
        Map<String, Integer> tabs = new java.util.HashMap<>();
        var groups = new HashSet<String>();
        for (Control control : controls) {
            if (control.type == Type.TABS) tabs.put(control.id, control.options.size());
            if (control.type == Type.RADIO && Boolean.parseBoolean(control.value) && !groups.add(control.group)) {
                throw new IllegalArgumentException("同组只能有一个默认选中项 " + control.group);
            }
        }
        for (Control control : controls) {
            Page page = control.page;
            if (page != null && (page.index < 0 || page.index >= tabs.getOrDefault(page.control, 0))) {
                throw new IllegalArgumentException("找不到对应的标签页 " + control.id);
            }
        }
        if (controls.stream().filter(control -> control.grid != null).mapToInt(control -> control.grid.slots).sum() > 54) {
            throw new IllegalArgumentException("每个窗体最多可配置 54 个物品格");
        }
    }

    private static double dimension(ConfigurationSection section, String key, double fallback, double min, double max) {
        double value = section.getDouble(key, fallback);
        if (!Double.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException(key + " 需要在 " + min + " 到 " + max + " 之间");
        }
        return value;
    }

    private static void requireId(String value, String description) {
        if (!value.matches(ID)) throw new IllegalArgumentException(description + " ID 无效 " + value);
    }

    static Map<Panel.Surface, NamespacedKey> readSkin(ConfigurationSection yaml,
                                                     Map<Panel.Surface, NamespacedKey> defaults) {
        var skin = new EnumMap<Panel.Surface, NamespacedKey>(Panel.Surface.class);
        skin.putAll(defaults);
        for (var surface : Panel.Surface.values()) {
            String path = "skin." + surface.name().toLowerCase(Locale.ROOT);
            if (!yaml.contains(path)) continue;
            NamespacedKey key = modelKey(yaml.getString(path, ""));
            if (key == null) skin.remove(surface);
            else skin.put(surface, key);
        }
        return Map.copyOf(skin);
    }

    private static NamespacedKey modelKey(String value) {
        if (value.isBlank()) return null;
        NamespacedKey key = NamespacedKey.fromString(value.trim());
        if (key == null) throw new IllegalArgumentException("物品模型键无效 " + value);
        return key;
    }
}
