package io.github.displaycustom.ggui.api;

import org.bukkit.NamespacedKey;

/** Handle owned by the plugin that registered a custom control type. */
public interface ControlTypeRegistration extends AutoCloseable {
    NamespacedKey id();
    boolean isRegistered();
    @Override void close();
}
