package io.github.displaycustom.ggui;

import io.github.displaycustom.ggui.Form.Box;
import io.github.displaycustom.ggui.api.GguiService.ControlState;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

final class PanelInspector {
    private PanelInspector() {}

    record Entry(String id, String type, boolean shown) {}
    record Edit(String text, String tooltip, String value, Boolean visible, Boolean enabled, Box box) {}

    static void panel(Player player, String id, String details, List<Entry> entries,
                      Consumer<String> select, Runnable exit) {
        var actions = new ArrayList<ActionButton>();
        for (Entry entry : entries) {
            String caption = entry.id + " · " + entry.type + (entry.shown ? "" : " · 隐藏");
            actions.add(action(player, caption, ignored -> select.accept(entry.id)));
        }
        actions.add(action(player, "退出检查模式", ignored -> exit.run()));
        var base = DialogBase.builder(Component.text("面板 " + id)).canCloseWithEscape(true)
            .body(List.of(DialogBody.plainMessage(Component.text(details), 300))).build();
        var resume = ActionButton.builder(Component.text("返回面板点选")).build();
        ControlDialogs.show(player, base, DialogType.multiAction(actions, resume, 2));
    }

    static void control(Player player, String id, ControlState state, Box box, String tooltip,
                        String details, Consumer<Edit> accept) {
        var inputs = new ArrayList<DialogInput>();
        inputs.add(text("caption", "显示文字", state.text()));
        inputs.add(text("tooltip", "悬停提示", tooltip));
        if (state.value() != null) inputs.add(text("current", "当前值", state.value()));
        inputs.add(DialogInput.bool("visible", Component.text("可见")).initial(state.visible()).build());
        inputs.add(DialogInput.bool("enabled", Component.text("启用")).initial(state.enabled()).build());
        inputs.add(text("x", "中心 X", Double.toString(box.x())));
        inputs.add(text("y", "中心 Y", Double.toString(box.y())));
        inputs.add(text("width", "宽度", Double.toString(box.width())));
        inputs.add(text("height", "高度", Double.toString(box.height())));
        var save = action(player, "应用到当前面板", result -> {
            String caption = result.getText("caption");
            String hint = result.getText("tooltip");
            String value = state.value() == null ? null : result.getText("current");
            Boolean visible = result.getBoolean("visible");
            Boolean enabled = result.getBoolean("enabled");
            Box layout = parseLayout(result.getText("x"), result.getText("y"), result.getText("width"), result.getText("height"));
            if (caption == null || hint == null || (state.value() != null && value == null)
                || visible == null || enabled == null || layout == null) {
                accept.accept(null);
                return;
            }
            accept.accept(new Edit(caption.equals(state.text()) ? null : caption, hint.equals(tooltip) ? null : hint,
                java.util.Objects.equals(value, state.value()) ? null : value, visible == state.visible() ? null : visible,
                enabled == state.enabled() ? null : enabled, layout.equals(box) ? null : layout));
        });
        var base = DialogBase.builder(Component.text(id + " · " + state.type())).canCloseWithEscape(true)
            .body(List.of(DialogBody.plainMessage(Component.text(details), 300))).inputs(inputs).build();
        ControlDialogs.show(player, base, DialogType.confirmation(save, ActionButton.builder(Component.text("取消")).build()));
    }

    static Box parseLayout(String x, String y, String width, String height) {
        if (x == null || y == null || width == null || height == null) return null;
        try {
            return new Box(Double.parseDouble(x.trim()), Double.parseDouble(y.trim()),
                Double.parseDouble(width.trim()), Double.parseDouble(height.trim()));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static DialogInput text(String key, String label, String initial) {
        return DialogInput.text(key, Component.text(label)).width(270)
            .initial(initial).maxLength(Math.max(1024, initial.length())).build();
    }

    private static ActionButton action(Player player, String caption, Consumer<DialogResponseView> callback) {
        return ControlDialogs.button(caption, (result, audience) -> {
            if (audience instanceof Player submitter && submitter.getUniqueId().equals(player.getUniqueId())) callback.accept(result);
        });
    }
}
