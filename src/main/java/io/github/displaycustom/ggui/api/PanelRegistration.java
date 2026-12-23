package io.github.displaycustom.ggui.api;

import org.bukkit.configuration.ConfigurationSection;

/** A panel owned by the registering plugin. Use it on the Paper server thread. */
public interface PanelRegistration extends AutoCloseable {
    /** The fully qualified panel ID accepted by GguiService.open and reported by events. */
    String id();

    boolean isRegistered();

    /** Replaces the definition under the same ID. A successful update closes its active instances. */
    void update(ConfigurationSection definition);

    /** Unregisters the panel, its bindings, and its active instances. Safe to call repeatedly. */
    @Override
    void close();
}
