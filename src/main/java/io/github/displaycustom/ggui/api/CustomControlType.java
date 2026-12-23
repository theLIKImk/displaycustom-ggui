package io.github.displaycustom.ggui.api;

import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** A namespaced control rendered inside GGUI. Callbacks run on the Paper primary thread. */
public interface CustomControlType {
    /** Current instance state. Configuration data and player state can differ between instances. */
    record Context(Player player, String panelId, String controlId, String text, String value,
                   boolean hovered, boolean enabled, Map<String, String> data) {
        public Context { data = Map.copyOf(data); }
    }

    /** Pointer coordinates range from zero to one, measured from the bottom left. */
    record Pointer(GguiControlEvent.Input input, double x, double y, int wheelDelta) {}

    /** Appearance inside the control's bounds. A null icon reserves no space in the text area. */
    record Appearance(Component text, ItemStack icon) {
        public Appearance {
            if (text == null) text = Component.empty();
            if (icon != null) icon = icon.clone();
        }
        @Override public ItemStack icon() { return icon == null ? null : icon.clone(); }
    }

    /** Returns the current visual content. Called on refresh, including hover and value changes. */
    default Appearance render(Context context) {
        return new Appearance(Component.text(context.text().replace("{value}", context.value())), null);
    }

    /** Whether this type should capture the wheel while the crosshair is over it. */
    default boolean acceptsScroll() { return false; }

    /** Validates interactive and programmatic value changes. */
    default boolean acceptsValue(Context context, String next) { return true; }

    /** Handles a pointer event. Return a new value, or null to retain the current value. */
    default String onInput(Context context, Pointer pointer) { return null; }
}
