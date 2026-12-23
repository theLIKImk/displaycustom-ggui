package io.github.displaycustom.ggui.api;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** Fired after an active panel opens or closes. A null close reason denotes opening. */
public final class GguiPanelEvent extends PlayerEvent {
    public enum CloseReason {
        API, CLOSE_BUTTON, REPLACED, OUT_OF_REACH, PLAYER_QUIT, WORLD_CHANGED, PLAYER_DIED,
        RELOAD, UPDATED, UNREGISTERED, PLUGIN_DISABLED
    }

    private static final HandlerList HANDLERS = new HandlerList();
    private final String panelId;
    private final CloseReason closeReason;

    public GguiPanelEvent(Player player, String panelId, CloseReason closeReason) {
        super(player);
        this.panelId = panelId;
        this.closeReason = closeReason;
    }

    public String getPanelId() { return panelId; }
    public boolean isOpening() { return closeReason == null; }
    public CloseReason getCloseReason() { return closeReason; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
