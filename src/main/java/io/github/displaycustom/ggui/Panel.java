package io.github.displaycustom.ggui;

import io.github.displaycustom.ggui.Form.Box;
import io.github.displaycustom.ggui.Form.Control;
import io.github.displaycustom.ggui.Form.Type;
import io.github.displaycustom.ggui.GguiPlugin.DebugOption;
import io.github.displaycustom.ggui.api.GguiControlEvent;
import io.github.displaycustom.ggui.api.CustomControlType;
import io.github.displaycustom.ggui.api.GguiControlEvent.Input;
import io.github.displaycustom.ggui.api.GguiPanelEvent.CloseReason;
import io.github.displaycustom.ggui.api.GguiService.ControlState;
import io.github.displaycustom.ggui.api.GguiService.ControlUpdate;
import io.github.displaycustom.ggui.api.GguiService.PanelView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class Panel {
    static final double REACH = 4;
    private static final double ANCHORED_REACH = 6;
    private static final double TEXT_DEPTH = .058;
    private static final double THICKNESS = .012;
    private static final Display.Brightness BRIGHT = new Display.Brightness(15, 15);
    private static final Display.Brightness DIM = new Display.Brightness(11, 11);

    enum Surface {
        BODY(Material.BLACK_CONCRETE), TITLE(Material.BLUE_CONCRETE), CONTROL(Material.GRAY_CONCRETE),
        ACCENT(Material.CYAN_CONCRETE), MUTED(Material.LIGHT_GRAY_CONCRETE), DANGER(Material.RED_CONCRETE);

        final Material material;
        Surface(Material material) { this.material = material; }
    }

    record Hit(double x, double y, double distance) {}
    private record Drag(Hit grabbed, Location before) {}
    record Axes(Vector right, Vector up, Vector front) {
        static Axes at(Location location) {
            double yaw = Math.toRadians(location.getYaw());
            Vector right = new Vector(Math.cos(yaw), 0, Math.sin(yaw));
            Vector front = location.getDirection();
            return new Axes(right, front.clone().crossProduct(right), front);
        }
    }

    private final GguiPlugin plugin;
    private final Player player;
    private final Form form;
    private final List<Display> entities = new ArrayList<>();
    private final List<Widget> widgets = new ArrayList<>();
    private final Map<String, Widget> components = new HashMap<>();
    private final Box body;
    private final Box titleBox;
    private final Box closeBox;
    private final Box infoBox;
    private final TextDisplay titleText;
    private TextDisplay debugTag;
    private Display debugButton;
    private TextDisplay debugCaption;
    private boolean inspecting;
    private Location center;
    private Drag drag;
    private Widget hovered;
    private Widget lastLeft;
    private Widget tooltipOwner;
    private TextDisplay tooltip;
    private long tooltipSince;
    private Dropdown dropdown;
    private long dialogToken;
    private boolean closed;
    private final double reach;
    boolean announced;
    private long lastLeftTick = Long.MIN_VALUE / 2;

    static Panel open(GguiPlugin plugin, Player player, Form form, Iterable<Panel> existing) {
        Location center = PanelPlacement.find(player.getEyeLocation(), form, existing);
        return center == null ? null : new Panel(plugin, player, form, center, REACH);
    }

    static Panel openAt(GguiPlugin plugin, Player player, Form form, Location anchor) {
        anchor.checkFinite();
        if (anchor.getWorld() != player.getWorld() || !anchor.isChunkLoaded()
                || player.getEyeLocation().distanceSquared(anchor) > ANCHORED_REACH * ANCHORED_REACH) return null;
        return new Panel(plugin, player, form, anchor.clone(), ANCHORED_REACH);
    }

    PanelPlacement.ScreenBox screenBox(Location eye) {
        return PanelPlacement.project(eye, center, form.width() + .25, form.height());
    }

    private Panel(GguiPlugin plugin, Player player, Form form, Location center, double reach) {
        this.plugin = plugin;
        this.player = player;
        this.form = form;
        this.center = center;
        this.reach = reach;
        double titleY = (form.height() - Form.HEADER) / 2;
        body = new Box(0, 0, form.width(), form.height());
        titleBox = new Box(-.105, titleY, form.width() - .25, .16);
        closeBox = new Box(form.width() / 2 - .12, titleY, .19, .16);
        infoBox = new Box(form.width() / 2 + .115, titleY, .17, .17);
        try {
            tile(body, Surface.BODY, 0);
            tile(titleBox, Surface.TITLE, .014);
            tile(closeBox, Surface.DANGER, .014);
            titleText = label(titleBox);
            label(closeBox).text(Component.text("×"));
            for (Control control : form.controls()) {
                Widget widget = new Widget(control, control.box(), null);
                widgets.add(widget);
                components.put(control.id(), widget);
            }
            refresh();
            refreshDebug();
        } catch (RuntimeException error) {
            remove();
            throw error;
        }
    }

    private final class Widget {
        final Control control;
        final Box box;
        final Display background;
        final TextDisplay text;
        final Display fill;
        final ItemSlots storage;
        final ItemDisplay customIcon;
        final List<Display> parts;
        final List<SlotIcon> slots = new ArrayList<>();
        final List<TextDisplay> tabs = new ArrayList<>();
        boolean visible = true;
        boolean requestedVisible;
        boolean enabled;
        boolean progressOverride;
        boolean customHasIcon;
        boolean customErrorLogged;
        String caption;
        String hint;
        String textValue;
        int value;

        Widget(Control control, Box box, ItemSlots previousStorage) {
            this.control = control;
            this.box = box;
            requestedVisible = control.visible();
            enabled = control.enabled();
            caption = control.text();
            hint = control.tooltip();
            int first = entities.size();
            background = switch (control.type()) {
                case LABEL, GROUP_BOX, ITEM_GRID, TABS -> null;
                case STATUS_BAR -> tile(box, Surface.TITLE, .014);
                case CUSTOM -> tile(box, centeredIcon() ? Surface.TITLE : Surface.CONTROL, .014);
                default -> tile(box, Surface.CONTROL, .014);
            };
            if (background != null && interactive()) background.setBrightness(DIM);
            textValue = control.value();
            value = switch (control.type()) {
                case CHECKBOX, RADIO -> Boolean.parseBoolean(control.value()) ? 1 : 0;
                case SLIDER, PROGRESS -> number(control.value(), 100);
                case LIST, DROPDOWN, TABS -> number(control.value(), control.options().size() - 1);
                case UP_DOWN -> Integer.parseInt(control.value());
                default -> 0;
            };
            if (control.type() == Type.ITEM_GRID) {
                fill = null;
                text = null;
                storage = previousStorage == null
                    ? new ItemSlots(plugin, player, form.id(), control.id(), control.grid().slots()) : previousStorage;
                for (int i = 0; i < control.grid().slots(); i++) {
                    slots.add(new SlotIcon(control.grid().cell(box, i)));
                    refreshSlot(i);
                }
            } else if (control.type() == Type.TABS) {
                fill = null;
                text = null;
                storage = null;
                double width = box.width() / control.options().size();
                for (int i = 0; i < control.options().size(); i++) {
                    Box tab = new Box(box.x() - box.width() / 2 + (i + .5) * width, box.y(), width * .96, box.height());
                    tile(tab, Surface.TITLE, .014);
                    tabs.add(label(tab));
                }
            } else if (control.type() == Type.SLIDER || control.type() == Type.PROGRESS) {
                storage = null;
                tile(track(box), Surface.MUTED, .028);
                fill = tile(track(box), Surface.ACCENT, .042);
                text = label(new Box(box.x(), box.y() + box.height() * .14, box.width(), box.height() * .70));
            } else {
                storage = null;
                fill = null;
                if (control.type() == Type.GROUP_BOX) {
                    outline(box);
                    text = label(new Box(box.x(), box.y() + box.height() / 2 - .043, box.width() * .9, .075));
                } else if (control.type() == Type.UP_DOWN) {
                    double edge = spinnerEdge(box);
                    label(new Box(box.x() - (box.width() - edge) / 2, box.y(), edge, box.height())).text(Component.text("−"));
                    label(new Box(box.x() + (box.width() - edge) / 2, box.y(), edge, box.height())).text(Component.text("+"));
                    text = label(new Box(box.x(), box.y(), box.width() - edge * 2, box.height()));
                } else if (centeredIcon()) {
                    text = label(new Box(box.x() + box.width() * .24, box.y() - box.height() * .29,
                        box.width() * .42, box.height() * .29));
                } else {
                    text = label(box);
                }
            }
            if (control.type() == Type.CUSTOM) {
                customIcon = display(ItemDisplay.class, entity -> {
                    double size = customIconSize();
                    entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                    double x = centeredIcon() ? box.x() : box.x() - box.width() / 2 + size * .75;
                    entity.setTransformation(transform(x, box.y(),
                        .05, size, size, .02));
                });
            } else {
                customIcon = null;
            }
            parts = List.copyOf(entities.subList(first, entities.size()));
        }

        boolean interactive() {
            return switch (control.type()) {
                case LABEL, PROGRESS, GROUP_BOX, STATUS_BAR -> false;
                case CUSTOM -> plugin.customType(control.customType()) != null;
                default -> true;
            };
        }

        boolean enabledOnPage() {
            Form.Page page = control.page();
            return enabled && (page == null || components.get(page.control()).enabled);
        }

        void refresh() {
            Type type = control.type();
            if (type == Type.CUSTOM) {
                renderCustom();
                return;
            }
            if (type == Type.ITEM_GRID) {
                for (SlotIcon slot : slots) slot.background.setBrightness(enabledOnPage() ? BRIGHT : DIM);
                return;
            }
            if (type == Type.TABS) {
                for (int i = 0; i < tabs.size(); i++) {
                    String option = plugin.expand(player, control.options().get(i));
                    setText(tabs.get(i), i == value ? "● " + option : option,
                        !enabledOnPage() ? NamedTextColor.GRAY : i == value ? NamedTextColor.AQUA : NamedTextColor.WHITE);
                }
                return;
            }
            if (type == Type.PROGRESS && !progressOverride && control.value().contains("%")) {
                value = number(plugin.expand(player, control.value()), 100);
            }
            if (fill != null) {
                Box track = track(box);
                double width = Math.max(.0001, track.width() * value / 100);
                positionTile(fill, new Box(track.x() - (track.width() - width) / 2, track.y(), width, track.height()), .042);
            }
            String valueText = switch (type) {
                case CHECKBOX, RADIO -> Boolean.toString(value != 0);
                case LIST, DROPDOWN -> plugin.expand(player, control.options().get(value));
                case TEXTBOX -> textValue;
                case SLIDER, PROGRESS, UP_DOWN -> Integer.toString(value);
                default -> "";
            };
            String template = plugin.expand(player, caption);
            String caption = template.replace("{value}", valueText);
            caption = switch (type) {
                case CHECKBOX -> (value == 0 ? "[ ]  " : "[✓]  ") + caption;
                case RADIO -> (value == 0 ? "( )  " : "(●)  ") + caption;
                case LIST -> "‹  " + (caption.isEmpty() ? valueText : caption) + "  ›";
                case DROPDOWN -> (template.contains("{value}") ? caption : (caption.isEmpty() ? "" : caption + "  ") + valueText) + "  ▾";
                case TEXTBOX -> template.contains("{value}") ? caption : (caption.isEmpty() ? "" : caption + "  ") + textValue;
                case UP_DOWN -> template.contains("{value}") ? caption : (caption.isEmpty() ? "" : caption + "  ") + valueText;
                default -> caption;
            };
            boolean active = hovered == this || (value != 0 && (type == Type.RADIO || type == Type.CHECKBOX));
            setText(text, caption, !enabledOnPage() ? NamedTextColor.GRAY : active ? NamedTextColor.AQUA : NamedTextColor.WHITE);
        }

        void input(Input input, Hit hit, int wheel) {
            if (!enabledOnPage()) return;
            boolean right = input == Input.RIGHT;
            int old = value;
            switch (control.type()) {
                case CUSTOM -> {
                    inputCustom(input, hit, wheel);
                    return;
                }
                case BUTTON -> {}
                case CHECKBOX -> value = right ? 0 : 1 - value;
                case RADIO -> {
                    if (right) value = 0;
                    else selectRadio();
                }
                case SLIDER -> {
                    Box track = track(box);
                    if (wheel != 0) value = Math.clamp(value + wheel * control.step(), 0, 100);
                    else if (right) value = number(control.value(), 100);
                    else value = (int) Math.round(100 * Math.clamp((hit.x - track.x()) / track.width() + .5, 0, 1));
                }
                case LIST -> {
                    int delta = wheel != 0 ? wheel : right || hit.x < box.x() ? -1 : 1;
                    value = Math.floorMod(value + delta, control.options().size());
                }
                case UP_DOWN -> {
                    double edgeFromCenter = box.width() / 2 - spinnerEdge(box);
                    double x = hit.x - box.x();
                    if (right) value = Integer.parseInt(control.value());
                    else if (wheel != 0) value = control.range().adjust(value, wheel);
                    else if (Math.abs(x) >= edgeFromCenter) value = control.range().adjust(value, x < 0 ? -1 : 1);
                }
                case TEXTBOX -> {
                    if (input == Input.LEFT) editText(this);
                    return;
                }
                case PROMPT -> {
                    if (input == Input.LEFT) showPrompt(this);
                    return;
                }
                case DROPDOWN -> {
                    if (input == Input.LEFT) {
                        dropdown = new Dropdown(this);
                        dropdown.show();
                    }
                    return;
                }
                case TABS -> {
                    if (right) return;
                    value = Math.clamp((int) ((hit.x - box.x() + box.width() / 2) / box.width()
                        * control.options().size()), 0, control.options().size() - 1);
                }
                case ITEM_GRID -> {
                    int slot = control.grid().slotAt(box, hit.x, hit.y);
                    if (input == Input.LEFT && slot >= 0 && storage.exchange(slot)) {
                        refreshSlot(slot);
                        emit(Input.LEFT, Integer.toString(slot));
                    }
                    return;
                }
                default -> { return; }
            }
            refreshAll();
            if (control.type() != Type.BUTTON && old == value) return;
            String eventValue = switch (control.type()) {
                case CHECKBOX, RADIO -> Boolean.toString(value != 0);
                case LIST, TABS -> plugin.expand(player, control.options().get(value));
                case SLIDER, UP_DOWN -> Integer.toString(value);
                default -> "";
            };
            emit(input, eventValue);
            if (control.type() == Type.BUTTON && input == Input.LEFT && !control.command().isEmpty()) {
                player.performCommand(control.command());
            }
        }

        void emit(Input input, String value) {
            plugin.getServer().getPluginManager().callEvent(new GguiControlEvent(player, form.id(), control.id(), input, value));
        }

        private void selectRadio() {
            for (Widget widget : widgets) {
                if (widget.control.type() == Type.RADIO && widget.control.group().equals(control.group())) {
                    widget.value = widget == this ? 1 : 0;
                }
            }
        }

        String stateValue() {
            return switch (control.type()) {
                case CHECKBOX, RADIO -> Boolean.toString(value != 0);
                case SLIDER, PROGRESS, LIST, DROPDOWN, TABS, UP_DOWN -> Integer.toString(value);
                case TEXTBOX, CUSTOM -> textValue;
                default -> null;
            };
        }

        boolean acceptsValue(String next) {
            return switch (control.type()) {
                case CHECKBOX, RADIO -> next.equalsIgnoreCase("true") || next.equalsIgnoreCase("false");
                case SLIDER, PROGRESS -> integerWithin(next, 0, 100);
                case LIST, DROPDOWN, TABS -> integerWithin(next, 0, control.options().size() - 1);
                case UP_DOWN -> integerWithin(next, control.range().min(), control.range().max());
                case TEXTBOX -> next.length() <= control.maxLength() && next.chars().noneMatch(Character::isISOControl);
                case CUSTOM -> {
                    CustomControlType type = plugin.customType(control.customType());
                    if (type == null) yield false;
                    try { yield type.acceptsValue(context(), next); }
                    catch (RuntimeException error) {
                        logCustomError(error);
                        yield false;
                    }
                }
                default -> false;
            };
        }

        boolean updateValue(String next) {
            if (!acceptsValue(next)) return false;
            switch (control.type()) {
                case CHECKBOX, RADIO -> {
                    if (Boolean.parseBoolean(next) && control.type() == Type.RADIO) selectRadio();
                    else value = Boolean.parseBoolean(next) ? 1 : 0;
                }
                case SLIDER, PROGRESS, LIST, DROPDOWN, TABS, UP_DOWN -> {
                    value = Integer.parseInt(next);
                    progressOverride = control.type() == Type.PROGRESS;
                }
                case TEXTBOX, CUSTOM -> textValue = next;
                default -> { return false; }
            }
            return true;
        }

        private double customIconSize() {
            if (centeredIcon()) return Math.min(box.width(), box.height()) * .72;
            return Math.min(box.width() * .24, box.height() * .75);
        }

        private boolean centeredIcon() {
            return control.type() == Type.CUSTOM && "center".equals(control.data().get("icon-position"));
        }

        private CustomControlType.Context context() {
            return new CustomControlType.Context(player, form.id(), control.id(), plugin.expand(player, caption),
                textValue, hovered == this, enabledOnPage(), control.data());
        }

        private void renderCustom() {
            var type = plugin.customType(control.customType());
            CustomControlType.Appearance appearance;
            if (type == null) {
                appearance = new CustomControlType.Appearance(Component.text("控件不可用", NamedTextColor.RED), null);
            } else {
                try {
                    appearance = java.util.Objects.requireNonNull(type.render(context()));
                    customErrorLogged = false;
                } catch (RuntimeException error) {
                    logCustomError(error);
                    appearance = new CustomControlType.Appearance(Component.text("控件渲染失败", NamedTextColor.RED), null);
                }
            }
            if (closed || components.get(control.id()) != this) return;
            var icon = appearance.icon();
            boolean present = icon != null && !icon.isEmpty();
            if (present != customHasIcon && !centeredIcon()) {
                double inset = present ? customIconSize() * 1.5 : 0;
                positionLabel(text, new Box(box.x() + inset / 2, box.y(), box.width() - inset, box.height()), TEXT_DEPTH);
                customHasIcon = present;
            }
            var stack = present ? icon : ItemStack.empty();
            if (!stack.equals(customIcon.getItemStack())) customIcon.setItemStack(stack);
            if (!appearance.text().equals(text.text())) text.text(appearance.text());
        }

        private void inputCustom(Input input, Hit hit, int wheel) {
            var type = plugin.customType(control.customType());
            if (type == null) return;
            double x = Math.clamp((hit.x - box.x()) / box.width() + .5, 0, 1);
            double y = Math.clamp((hit.y - box.y()) / box.height() + .5, 0, 1);
            try {
                String next = type.onInput(context(), new CustomControlType.Pointer(input, x, y, wheel));
                if (closed || components.get(control.id()) != this) return;
                if (next != null && !next.equals(textValue)) updateValue(next);
                if (closed || components.get(control.id()) != this) return;
                refresh();
                if (!closed && components.get(control.id()) == this) emit(input, textValue);
            } catch (RuntimeException error) {
                logCustomError(error);
            }
        }

        private boolean scrollsCustom() {
            var type = plugin.customType(control.customType());
            if (type == null) return false;
            try { return type.acceptsScroll(); }
            catch (RuntimeException error) {
                logCustomError(error);
                return false;
            }
        }

        private void logCustomError(RuntimeException error) {
            if (customErrorLogged) return;
            customErrorLogged = true;
            plugin.getLogger().warning("自定义控件 " + control.customType() + " 在 " + form.id() + "/" + control.id()
                + " 中执行失败 " + error);
        }

        void setVisible(boolean next) {
            if (visible == next) return;
            visible = next;
            for (Display part : parts) {
                if (visible) player.showEntity(plugin, part);
                else player.hideEntity(plugin, part);
            }
        }

        void refreshSlot(int slot) {
            var icon = slots.get(slot);
            ItemStack stack = storage.item(slot);
            icon.item.setItemStack(stack == null ? ItemStack.empty() : stack);
            String caption = storage.unreadable(slot) ? "!" : stack != null && stack.getAmount() > 1
                ? Integer.toString(stack.getAmount()) : "";
            setText(icon.amount, caption, storage.unreadable(slot) ? NamedTextColor.RED : NamedTextColor.WHITE);
        }
    }

    private static boolean integerWithin(String text, int min, int max) {
        try {
            int value = Integer.parseInt(text);
            return value >= min && value <= max;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static double spinnerEdge(Box box) {
        return Math.min(.21, box.width() * .24);
    }

    private void outline(Box box) {
        double line = .012;
        double dx = (box.width() - line) / 2;
        double dy = (box.height() - line) / 2;
        tile(new Box(box.x(), box.y() + dy, box.width(), line), Surface.MUTED, .010);
        tile(new Box(box.x(), box.y() - dy, box.width(), line), Surface.MUTED, .010);
        tile(new Box(box.x() - dx, box.y(), line, box.height() - 2 * line), Surface.MUTED, .010);
        tile(new Box(box.x() + dx, box.y(), line, box.height() - 2 * line), Surface.MUTED, .010);
    }

    private final class SlotIcon {
        final Display background;
        final ItemDisplay item;
        final TextDisplay amount;

        SlotIcon(Box box) {
            background = tile(box, Surface.CONTROL, .014);
            double size = Math.min(box.width(), box.height()) * .72;
            item = display(ItemDisplay.class, entity -> {
                entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                entity.setTransformation(transform(box.x(), box.y(), .053, size, size, .018));
            });
            amount = label(new Box(box.x() + box.width() * .25, box.y() - box.height() * .26,
                box.width() * .48, Math.min(box.height() * .33, box.width() * .4)), .076);
        }
    }

    private final class Dropdown {
        private static final double ROW_HEIGHT = .135;
        private final Widget owner;
        private final int visibleRows;
        private final double topY;
        private final List<Display> parts = new ArrayList<>();
        private final List<Box> rows = new ArrayList<>();
        private final List<TextDisplay> captions = new ArrayList<>();
        private int start;

        Dropdown(Widget owner) {
            this.owner = owner;
            Box box = owner.box;
            double contentTop = form.height() / 2 - Form.HEADER;
            double contentBottom = -form.height() / 2;
            double belowTop = box.y() - box.height() / 2;
            double aboveBottom = box.y() + box.height() / 2;
            int below = (int) ((belowTop - contentBottom) / ROW_HEIGHT);
            int above = (int) ((contentTop - aboveBottom) / ROW_HEIGHT);
            visibleRows = Math.min(Math.min(5, owner.control.options().size()), Math.max(1, Math.max(above, below)));
            if (below >= visibleRows) topY = belowTop;
            else if (above >= visibleRows) topY = aboveBottom + visibleRows * ROW_HEIGHT;
            else topY = contentTop;
            start = Math.clamp(owner.value, 0, owner.control.options().size() - visibleRows);
        }

        void show() {
            int first = entities.size();
            Box box = owner.box;
            for (int i = 0; i < visibleRows; i++) {
                Box row = new Box(box.x(), topY - (i + .5) * ROW_HEIGHT, box.width(), ROW_HEIGHT);
                tile(row, Surface.TITLE, .105);
                rows.add(row);
                captions.add(label(row, .13));
            }
            parts.addAll(entities.subList(first, entities.size()));
            refresh();
        }

        void refresh() {
            var options = owner.control.options();
            for (int i = 0; i < rows.size(); i++) {
                int index = start + i;
                String option = plugin.expand(player, options.get(index));
                if (i == 0 && start > 0) option = "↑ " + option;
                if (i == rows.size() - 1 && start + rows.size() < options.size()) option = option + " ↓";
                setText(captions.get(i), option, index == owner.value ? NamedTextColor.AQUA : NamedTextColor.WHITE);
            }
        }

        void scroll(int delta) {
            start = Math.clamp(start + delta, 0, owner.control.options().size() - visibleRows);
            refresh();
        }

        int selection(Hit hit) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).contains(hit.x, hit.y)) return start + i;
            }
            return -1;
        }

        void remove() {
            parts.forEach(Display::remove);
            entities.removeAll(parts);
        }
    }

    private void editText(Widget widget) {
        long token = ++dialogToken;
        String title = plugin.expand(player, widget.caption).replace("{value}", "").trim();
        ControlDialogs.edit(player, title.isEmpty() ? "编辑文本" : title, widget.textValue, widget.control.maxLength(),
            value -> submit(token, () -> {
                if (!widget.visible || !widget.enabledOnPage() || !widget.updateValue(value)) return;
                widget.refresh();
                widget.emit(Input.SUBMIT, value);
            }));
    }

    private void showPrompt(Widget widget) {
        long token = ++dialogToken;
        String title = plugin.expand(player, widget.caption);
        String message = plugin.expand(player, widget.control.message());
        ControlDialogs.notice(player, title, message, () -> submit(token, () -> {
            if (widget.visible && widget.enabledOnPage()) widget.emit(Input.SUBMIT, "");
        }));
    }

    private void submit(long token, Runnable action) {
        if (!plugin.isEnabled()) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!closed && token == dialogToken && player.isOnline()) action.run();
        });
    }

    private static int number(String value, int max) {
        try {
            return (int) Math.round(Math.clamp(Double.parseDouble(value.trim()), 0, max));
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private static Box track(Box box) {
        return new Box(box.x(), box.y() - box.height() * .29, box.width() * .88, box.height() * .11);
    }

    private <T extends Display> T display(Class<T> type, Consumer<T> setup) {
        T entity = center.getWorld().spawn(center, type, display -> {
            display.setPersistent(false);
            display.setVisibleByDefault(false);
            display.setInvulnerable(true);
            display.setBrightness(BRIGHT);
            display.setBillboard(Display.Billboard.FIXED);
            display.setTeleportDuration(1);
            setup.accept(display);
        });
        entities.add(entity);
        player.showEntity(plugin, entity);
        return entity;
    }

    private Display tile(Box box, Surface surface, double depth) {
        var model = form.skin().get(surface);
        if (model == null) {
            return display(BlockDisplay.class, entity -> {
                entity.setBlock(surface.material.createBlockData());
                positionTile(entity, box, depth);
            });
        }
        var item = new ItemStack(surface.material);
        item.editMeta(meta -> meta.setItemModel(model));
        return display(ItemDisplay.class, entity -> {
            entity.setItemStack(item);
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            positionTile(entity, box, depth);
        });
    }

    private static void positionTile(Display tile, Box box, double depth) {
        double x = box.x();
        double y = box.y();
        if (tile instanceof BlockDisplay) {
            x -= box.width() / 2;
            y -= box.height() / 2;
            depth -= THICKNESS / 2;
        }
        tile.setTransformation(transform(x, y, depth, box.width(), box.height(), THICKNESS));
    }

    private TextDisplay label(Box box) {
        return label(box, TEXT_DEPTH);
    }

    private TextDisplay label(Box box, double depth) {
        return display(TextDisplay.class, entity -> {
            entity.setDefaultBackground(false);
            entity.setBackgroundColor(Color.fromARGB(0));
            entity.setShadowed(true);
            positionLabel(entity, box, depth);
        });
    }

    private static void positionLabel(TextDisplay entity, Box box, double depth) {
        double scale = Math.min(.38, box.height() * 2.5);
        entity.setLineWidth((int) (box.width() * .93 / (.025 * scale)));
        entity.setTransformation(transform(box.x(), box.y() - .1 * scale, depth, scale, scale, scale));
    }

    private static void setText(TextDisplay display, String text, NamedTextColor color) {
        String clean = text.replace('\n', ' ').replace('\r', ' ');
        int remaining = display.getLineWidth() - 6;
        int end = 0;
        while (end < clean.length() && remaining >= 0) {
            int character = clean.codePointAt(end);
            remaining -= character < 128 ? 6 : 10;
            if (remaining < 0) break;
            end += Character.charCount(character);
        }
        Component component = Component.text(end < clean.length() ? clean.substring(0, end) + "…" : clean, color);
        if (!component.equals(display.text())) display.text(component);
    }

    private static Transformation transform(double x, double y, double z, double sx, double sy, double sz) {
        return new Transformation(new Vector3f((float) x, (float) y, (float) z),
            new Quaternionf(), new Vector3f((float) sx, (float) sy, (float) sz), new Quaternionf());
    }

    private static boolean blocked(Location eye, Vector direction, double distance) {
        return eye.getWorld().rayTraceBlocks(eye, direction, distance, FluidCollisionMode.NEVER, true) != null;
    }

    Hit hit(Location eye) {
        if (!eye.getWorld().equals(center.getWorld())) return null;
        Vector direction = eye.getDirection();
        Axes axes = Axes.at(center);
        double incidence = direction.dot(axes.front);
        if (incidence >= -.001) return null;
        Vector toCenter = center.toVector().subtract(eye.toVector());
        double distance = toCenter.dot(axes.front) / incidence;
        if (distance <= .12 || distance > reach) return null;
        Vector hit = direction.clone().multiply(distance).subtract(toCenter);
        double x = hit.dot(axes.right);
        double y = hit.dot(axes.up);
        if (!capturesPointer() && !body.contains(x, y)
            && !(infoBox.contains(x, y) && plugin.debugEnabled(player, DebugOption.INFO))) return null;
        return blocked(eye, direction, Math.max(.01, distance - TEXT_DEPTH)) ? null : new Hit(x, y, distance);
    }

    boolean capturesPointer() {
        return drag != null || dropdown != null;
    }

    void releasePointer() {
        if (drag != null) {
            drag = null;
            setText(titleText, plugin.expand(player, form.title()), NamedTextColor.WHITE);
        }
        if (dropdown != null) {
            dropdown.remove();
            dropdown = null;
        }
        lastLeft = null;
    }

    private Widget at(Hit hit, boolean includePassive) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            Widget widget = widgets.get(i);
            if (widget.visible && (includePassive || widget.interactive()) && widget.box.contains(hit.x, hit.y)) return widget;
        }
        return null;
    }

    void click(Hit hit, boolean left, long tick) {
        boolean debug = plugin.debugEnabled(player, DebugOption.INFO);
        boolean info = debug && hit != null && infoBox.contains(hit.x, hit.y);
        if (info && drag == null) {
            if (left) inspectPanel();
            return;
        }
        if (dropdown != null) {
            Dropdown menu = dropdown;
            dropdown = null;
            menu.remove();
            lastLeft = null;
            int selected = left && hit != null ? menu.selection(hit) : -1;
            if (selected >= 0 && menu.owner.value != selected) {
                menu.owner.value = selected;
                menu.owner.refresh();
                menu.owner.emit(Input.LEFT, plugin.expand(player, menu.owner.control.options().get(selected)));
            }
            return;
        }
        if (drag != null) {
            if (left) moveWhileDragging();
            else move(drag.before);
            drag = null;
            lastLeft = null;
            refresh();
            return;
        }
        if (closeBox.contains(hit.x, hit.y)) {
            plugin.closePanel(this, CloseReason.CLOSE_BUTTON);
            return;
        }
        if (titleBox.contains(hit.x, hit.y) && left) {
            drag = new Drag(hit, center.clone());
            lastLeft = null;
            refresh();
            return;
        }
        if (debug && inspecting) {
            Widget widget = at(hit, true);
            if (left && widget != null) inspectControl(widget.control.id());
            return;
        }
        Widget widget = at(hit, false);
        boolean doubleLeft = left && widget != null && lastLeft == widget && tick - lastLeftTick <= 6;
        lastLeft = left && !doubleLeft ? widget : null;
        lastLeftTick = tick;
        if (widget != null) widget.input(left ? (doubleLeft ? Input.DOUBLE_LEFT : Input.LEFT) : Input.RIGHT, hit, 0);
    }

    boolean acceptsScroll(Hit hit) {
        if (drag != null || hit == null) return false;
        if (dropdown != null || (inspecting && plugin.debugEnabled(player, DebugOption.INFO))) return body.contains(hit.x, hit.y);
        Widget widget = at(hit, false);
        if (widget == null || !widget.enabledOnPage()) return false;
        Type type = widget.control.type();
        return type == Type.SLIDER || type == Type.LIST || type == Type.UP_DOWN || (type == Type.CUSTOM && widget.scrollsCustom());
    }

    void scroll(Hit hit, int delta) {
        if (dropdown != null) dropdown.scroll(delta);
        else if (!inspecting || !plugin.debugEnabled(player, DebugOption.INFO)) {
            Widget widget = at(hit, false);
            if (widget != null) widget.input(Input.WHEEL, hit, delta);
        }
    }

    private static Location face(Location target, Location eye) {
        return target.setDirection(eye.toVector().subtract(target.toVector()));
    }

    private void moveWhileDragging() {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        Hit grabbed = drag.grabbed;
        double distance = Math.max(grabbed.distance, Math.hypot(Math.hypot(grabbed.x, grabbed.y), .65));
        if (blocked(eye, direction, distance)) {
            if (center.distanceSquared(eye) > .01) move(face(center.clone(), eye));
            return;
        }
        move(draggedCenter(eye, grabbed.x, grabbed.y, distance));
    }

    static Location draggedCenter(Location eye, double grabX, double grabY, double distance) {
        Location target = eye.clone().add(eye.getDirection().multiply(distance));
        Location next = face(target.clone(), eye);
        // Preserve the point under the cursor while updating the plane to face the player's eye.
        for (int i = 0; i < 8; i++) {
            Axes axes = Axes.at(next);
            next = face(target.clone().subtract(axes.right.multiply(grabX)).subtract(axes.up.multiply(grabY)), eye);
        }
        return next;
    }

    private void move(Location next) {
        if (next.equals(center) || !next.isChunkLoaded()) return;
        center = next;
        for (Display entity : entities) entity.teleport(next);
    }

    void refresh() {
        setText(titleText, drag == null ? plugin.expand(player, form.title()) : "左键放下 / 右键取消", NamedTextColor.WHITE);
        refreshAll();
    }

    void refreshDebug() {
        if (closed) return;
        boolean tag = plugin.debugEnabled(player, DebugOption.ID_TAG);
        if (tag && debugTag == null) {
            double width = Math.max(form.width(), form.id().length() * .035 + .14);
            debugTag = label(new Box(0, form.height() / 2 + .083, width, .08), .12);
            debugTag.text(Component.text(form.id(), NamedTextColor.YELLOW));
        } else if (!tag && debugTag != null) {
            discard(debugTag);
            debugTag = null;
        }
        boolean info = plugin.debugEnabled(player, DebugOption.INFO);
        if (info && debugButton == null) {
            debugButton = tile(infoBox, Surface.ACCENT, .014);
            debugCaption = label(infoBox);
            debugCaption.text(Component.text("#", NamedTextColor.WHITE));
        } else if (!info && debugButton != null) {
            discard(debugButton);
            discard(debugCaption);
            debugButton = null;
            debugCaption = null;
            leaveInspection();
        }
    }

    private void discard(Display entity) {
        entity.remove();
        entities.remove(entity);
    }

    private void inspectPanel() {
        if (dropdown != null) {
            dropdown.remove();
            dropdown = null;
        }
        inspecting = true;
        lastLeft = null;
        if (debugCaption != null) debugCaption.text(Component.text("#", NamedTextColor.YELLOW));
        long token = ++dialogToken;
        String details = String.format(Locale.ROOT,
            "标题：%s%n来源：%s%n尺寸：%.2f × %.2f 格%n位置：%s (%.2f, %.2f, %.2f)%n"
                + "控件：%d%n权限：%s%n打开命令：%s%n右键物品：%s%n%n"
                + "返回面板后可左键点选控件，也可从下方列表检查隐藏控件。",
            plugin.expand(player, form.title()), form.id().contains(":") ? "插件 API" : "YAML 文件",
            form.width(), form.height(), center.getWorld().getName(), center.getX(), center.getY(), center.getZ(),
            widgets.size(), form.permission().isEmpty() ? "无" : form.permission(),
            form.command().isEmpty() ? "无" : "/" + form.command(),
            form.item() == null ? "无" : form.item().material().name()
                + (form.item().model() == null ? "" : " · " + form.item().model()));
        var entries = widgets.stream().map(widget ->
            new PanelInspector.Entry(widget.control.id(), state(widget).type(), widget.visible)).toList();
        PanelInspector.panel(player, id(), details, entries, control -> submitInspection(token, () -> inspectControl(control)),
            () -> submitInspection(token, this::leaveInspection));
    }

    private void leaveInspection() {
        if (!inspecting) return;
        inspecting = false;
        lastLeft = null;
        dialogToken++;
        if (debugCaption != null) debugCaption.text(Component.text("#", NamedTextColor.WHITE));
    }

    private void submitInspection(long token, Runnable callback) {
        submit(token, () -> {
            if (inspecting && plugin.debugEnabled(player, DebugOption.INFO)) callback.run();
        });
    }

    private void inspectControl(String id) {
        Widget widget = components.get(id);
        if (widget == null) return;
        var control = widget.control;
        var details = new StringBuilder("修改只应用到当前打开的面板。\n");
        if (control.page() != null) details.append("标签页：").append(control.page().control()).append(" / ").append(control.page().index()).append('\n');
        if (!control.options().isEmpty()) details.append("选项（索引从 0 开始）：").append(String.join("、", control.options())).append('\n');
        if (!control.command().isBlank()) details.append("玩家命令：/").append(control.command()).append('\n');
        if (control.type() == Type.RADIO) details.append("互斥组：").append(control.group()).append('\n');
        if (control.type() == Type.SLIDER) details.append("范围：0–100，步进 ").append(control.step()).append('\n');
        if (control.type() == Type.TEXTBOX) details.append("最大输入长度：").append(control.maxLength()).append('\n');
        if (control.grid() != null) details.append("物品格：").append(control.grid().rows()).append(" 行 × ")
            .append(control.grid().columns()).append(" 列，启用 ").append(control.grid().slots()).append(" 格\n");
        if (control.range() != null) details.append("范围：").append(control.range().min()).append(" 至 ")
            .append(control.range().max()).append("，步进 ").append(control.range().step()).append('\n');
        long token = ++dialogToken;
        PanelInspector.control(player, id, state(widget), widget.box, widget.hint, details.toString(), edit ->
            submitInspection(token, () -> {
                String error = applyInspection(id, edit);
                player.sendMessage(Component.text(error == null ? "已更新控件 " + id + "。" : error,
                    error == null ? NamedTextColor.GREEN : NamedTextColor.RED));
            }));
    }

    private String applyInspection(String id, PanelInspector.Edit edit) {
        Widget widget = components.get(id);
        if (widget == null || edit == null) return "无法读取控件属性，请检查输入。";
        Box box = edit.box() == null ? widget.box : edit.box();
        if (!Form.fits(box, form.width(), form.height())) return "控件位置或尺寸超出面板内容区。";
        var grid = widget.control.grid();
        if (grid != null && (box.width() / grid.columns() < .09 || box.height() / grid.rows() < .09)) {
            return "调整后物品格的单格尺寸过小。";
        }
        boolean updateValue = edit.value() != null && !edit.value().equals(widget.stateValue());
        if (updateValue && !widget.acceptsValue(edit.value())) return "当前值不符合该控件的类型或范围。";
        if (!box.equals(widget.box)) {
            int first = entities.size();
            Widget replacement;
            try {
                replacement = new Widget(widget.control, box, widget.storage);
            } catch (RuntimeException failure) {
                List.copyOf(entities.subList(first, entities.size())).forEach(this::discard);
                plugin.getLogger().warning("调整控件布局失败 " + form.id() + "/" + id + " " + failure.getMessage());
                return "无法更新控件布局。";
            }
            replacement.value = widget.value;
            replacement.textValue = widget.textValue;
            replacement.progressOverride = widget.progressOverride;
            replacement.caption = widget.caption;
            replacement.hint = widget.hint;
            replacement.requestedVisible = widget.requestedVisible;
            replacement.enabled = widget.enabled;
            widgets.set(widgets.indexOf(widget), replacement);
            components.put(id, replacement);
            if (hovered == widget) hovered = null;
            if (lastLeft == widget) lastLeft = null;
            widget.parts.forEach(this::discard);
            widget = replacement;
        }
        if (updateValue) widget.updateValue(edit.value());
        if (edit.text() != null) widget.caption = edit.text();
        if (edit.tooltip() != null) widget.hint = edit.tooltip();
        if (edit.visible() != null) widget.requestedVisible = edit.visible();
        if (edit.enabled() != null) widget.enabled = edit.enabled();
        refreshAll();
        return null;
    }

    private void refreshAll() {
        for (Widget widget : List.copyOf(widgets)) {
            if (closed || components.get(widget.control.id()) != widget) continue;
            Form.Page page = widget.control.page();
            Widget tabs = page == null ? null : components.get(page.control());
            widget.setVisible(widget.requestedVisible && (tabs == null || (tabs.requestedVisible && tabs.value == page.index())));
            if (widget.visible) widget.refresh();
        }
        if (dropdown != null) {
            if (dropdown.owner.visible && dropdown.owner.enabledOnPage()) dropdown.refresh();
            else {
                dropdown.remove();
                dropdown = null;
            }
        }
    }

    private void updateTooltip(Hit hit, long tick) {
        Widget target = null;
        if (hit != null && drag == null && dropdown == null && !inspecting) {
            for (int i = widgets.size() - 1; i >= 0; i--) {
                Widget widget = widgets.get(i);
                if (widget.visible && widget.box.contains(hit.x, hit.y)) {
                    if (!widget.hint.isBlank()) target = widget;
                    if (target != null || widget.control.type() != Type.GROUP_BOX) break;
                }
            }
        }
        if (target != tooltipOwner) {
            if (tooltip != null) {
                tooltip.remove();
                entities.remove(tooltip);
                tooltip = null;
            }
            tooltipOwner = target;
            tooltipSince = tick;
        }
        if (target == null || tick - tooltipSince < 10) return;
        boolean appeared = tooltip == null;
        if (appeared) {
            Box anchor = target.box;
            double height = .116;
            double below = anchor.y() - anchor.height() / 2 - height * .60;
            double y = below - height / 2 >= -form.height() / 2 ? below
                : anchor.y() + anchor.height() / 2 + height * .60;
            y = Math.clamp(y, -form.height() / 2 + height / 2, form.height() / 2 - height / 2);
            tooltip = label(new Box(0, y, form.width() - .12, height), .144);
            tooltip.setBackgroundColor(Color.fromARGB(0xe018202b));
        }
        if (appeared || tick % 20 == 0) {
            setText(tooltip, plugin.expand(player, target.hint), NamedTextColor.WHITE);
        }
    }

    Optional<ControlState> control(String id) {
        Widget widget = components.get(id);
        if (widget == null) return Optional.empty();
        return Optional.of(state(widget));
    }

    private static ControlState state(Widget widget) {
        return new ControlState(widget.control.typeId(), widget.caption, widget.requestedVisible, widget.enabled, widget.stateValue());
    }

    String id() {
        return form.id();
    }

    void addControl(String id, ConfigurationSection definition) {
        if (components.containsKey(id)) throw new IllegalArgumentException("Duplicate control " + id);
        Control control = Form.readControl(id, definition, form.width(), form.height());
        var definitions = new ArrayList<>(widgets.stream().map(widget -> widget.control).toList());
        definitions.add(control);
        Form.validateControls(definitions);
        int first = entities.size();
        Widget widget;
        try {
            widget = new Widget(control, control.box(), null);
        } catch (RuntimeException error) {
            List.copyOf(entities.subList(first, entities.size())).forEach(this::discard);
            throw error;
        }
        widgets.add(widget);
        components.put(id, widget);
        if (control.type() == Type.RADIO && widget.value != 0) widget.selectRadio();
        refreshAll();
    }

    boolean removeControl(String id) {
        Widget widget = components.get(id);
        if (widget == null) return false;
        Form.validateControls(widgets.stream().filter(other -> other != widget).map(other -> other.control).toList());
        components.remove(id);
        widgets.remove(widget);
        if (dropdown != null && dropdown.owner == widget) {
            dropdown.remove();
            dropdown = null;
        }
        if (hovered == widget) hovered = null;
        if (lastLeft == widget) lastLeft = null;
        dialogToken++;
        widget.parts.forEach(this::discard);
        refreshAll();
        return true;
    }

    Player player() {
        return player;
    }

    Optional<ItemStack> itemAt(String id, int slot) {
        Widget widget = components.get(id);
        if (widget == null || widget.storage == null || slot < 0 || slot >= widget.slots.size()) return Optional.empty();
        ItemStack item = widget.storage.item(slot);
        return item == null || item.isEmpty() ? Optional.empty() : Optional.of(item.clone());
    }

    boolean updateControl(String id, ControlUpdate update) {
        if (!applyUpdate(id, update)) return false;
        refreshAll();
        return true;
    }

    void updateControls(Map<String, ControlUpdate> updates) {
        boolean changed = false;
        for (var entry : updates.entrySet()) changed |= applyUpdate(entry.getKey(), entry.getValue());
        if (changed) refreshAll();
    }

    PanelView view() {
        return new PanelView(center, hovered == null ? null : hovered.control.id());
    }

    private boolean applyUpdate(String id, ControlUpdate update) {
        Widget widget = components.get(id);
        if (widget == null || (update.value() != null && !widget.updateValue(update.value()))) return false;
        if (closed || components.get(id) != widget) return false;
        if (update.text() != null) widget.caption = update.text();
        if (update.visible() != null) widget.requestedVisible = update.visible();
        if (update.enabled() != null) widget.enabled = update.enabled();
        return true;
    }

    boolean tick(long tick) {
        if (!player.isOnline() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR
            || !center.getWorld().equals(player.getWorld()) || player.getEyeLocation().distanceSquared(center) > reach * reach
            || entities.stream().anyMatch(entity -> !entity.isValid())) return false;
        if (drag != null) moveWhileDragging();
        refreshDebug();
        if (tick % 20 == 0) refresh();
        return true;
    }

    void updateHover(Hit hit, long tick) {
        if (closed) return;
        Widget next = hit == null || drag != null || dropdown != null ? null : at(hit, inspecting);
        if (next != null && !next.enabledOnPage()) next = null;
        if (next != hovered) {
            Widget previous = hovered;
            hovered = next;
            if (previous != null) {
                if (previous.background != null) previous.background.setBrightness(DIM);
                if (previous.visible) previous.refresh();
            }
            if (next != null) {
                if (next.background != null) next.background.setBrightness(BRIGHT);
                next.refresh();
            }
        }
        updateTooltip(hit, tick);
    }

    void remove() {
        closed = true;
        entities.forEach(Display::remove);
        entities.clear();
    }
}
