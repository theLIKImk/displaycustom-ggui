package io.github.displaycustom.ggui.api;

import java.util.Set;
import java.util.Optional;
import java.util.Map;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Bukkit service for configured spatial panels. Call on Paper's primary thread. */
public interface GguiService {
    /** Runtime properties. Value is null for stateless controls. Selectors use a zero-based index. */
    record ControlState(String type, String text, boolean visible, boolean enabled, String value) {}

    /** Changes properties on the current form. A null property leaves the current value alone. */
    record ControlUpdate(String text, Boolean visible, Boolean enabled, String value) {}

    /** The display origin and hovered control of the player's current form. */
    record PanelView(Location origin, String hoveredControl) {
        public PanelView { origin = origin.clone(); }
        @Override public Location origin() { return origin.clone(); }
    }

    /** Opens the named panel in available space, replacing only a prior instance of the same ID. */
    boolean open(Player player, String panelId);

    /** Opens a panel at the supplied initial world position and rotation. */
    boolean openAt(Player player, String panelId, Location anchor);

    /** Closes the player's current panel. */
    boolean close(Player player);

    /** Closes only the specified open panel. */
    boolean close(Player player, String panelId);

    /** Closes all panels currently open for the player and returns the number closed. */
    int closeAll(Player player);

    /** Returns the player's open panel IDs in focus order, most recent first. */
    List<String> openPanels(Player player);

    /** Focuses an existing panel without opening it again. */
    boolean focus(Player player, String panelId);

    /** Returns a snapshot of loaded panel IDs. */
    Set<String> panelIds();

    /** Registers a runtime definition under the owner plugin's namespace. */
    PanelRegistration register(Plugin owner, String name, ConfigurationSection definition);

    /** Builds and registers a runtime definition. */
    default PanelRegistration register(Plugin owner, PanelBuilder builder) {
        return register(owner, builder.name(), builder.build());
    }

    /** Returns the active panel ID, if any. */
    Optional<String> activePanel(Player player);

    /** Returns a defensive copy of a stored item in the player's current panel, if present. */
    Optional<ItemStack> itemAt(Player player, String controlId, int slot);

    Optional<ItemStack> itemAt(Player player, String panelId, String controlId, int slot);

    /** Reads a named control in the player's active form. */
    Optional<ControlState> control(Player player, String controlId);

    Optional<ControlState> control(Player player, String panelId, String controlId);

    /** Updates the control without dispatching a user-input event. Invalid values leave the control unchanged. */
    boolean updateControl(Player player, String controlId, ControlUpdate update);

    boolean updateControl(Player player, String panelId, String controlId, ControlUpdate update);

    /** Updates several controls with one visual refresh. */
    void updateControls(Player player, Map<String, ControlUpdate> updates);

    void updateControls(Player player, String panelId, Map<String, ControlUpdate> updates);

    /** Reads the current form position and the control under the player's crosshair. */
    Optional<PanelView> view(Player player);

    Optional<PanelView> view(Player player, String panelId);

    /** Registers a custom control type in the owner's namespace. */
    ControlTypeRegistration registerControlType(Plugin owner, String name, CustomControlType type);

    /** Returns a snapshot of the registered custom type keys. */
    Set<NamespacedKey> customControlTypes();

    /** Adds a YAML-compatible control definition to one open panel instance. */
    boolean addControl(Player player, String panelId, String controlId, ConfigurationSection definition);

    /** Removes a control from one open panel instance. */
    boolean removeControl(Player player, String panelId, String controlId);
}
