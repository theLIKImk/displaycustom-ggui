package io.github.displaycustom.ggui.api;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** Notifies listeners of a button click or a change to a control's value. */
public final class GguiControlEvent extends PlayerEvent {
    public enum Input { LEFT, DOUBLE_LEFT, RIGHT, WHEEL, SUBMIT }

    private static final HandlerList HANDLERS = new HandlerList();
    private final String panelId;
    private final String controlId;
    private final Input input;
    private final String value;

    public GguiControlEvent(Player player, String panelId, String controlId, Input input, String value) {
        super(player);
        this.panelId = panelId;
        this.controlId = controlId;
        this.input = input;
        this.value = value;
    }

    public String getPanelId() { return panelId; }
    public String getControlId() { return controlId; }
    public Input getInput() { return input; }
    public String getValue() { return value; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
