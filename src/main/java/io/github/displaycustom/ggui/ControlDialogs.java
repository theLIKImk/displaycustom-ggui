package io.github.displaycustom.ggui;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;

final class ControlDialogs {
    private ControlDialogs() {}

    static void edit(Player player, String title, String initial, int maxLength, Consumer<String> accept) {
        var input = DialogInput.text("value", Component.text("文本")).initial(initial).maxLength(maxLength).build();
        var save = button("确定", (result, audience) -> {
            String value = result.getText("value");
            if (audience instanceof Player submitter && submitter.getUniqueId().equals(player.getUniqueId())
                && value != null && value.length() <= maxLength) accept.accept(value);
        });
        var cancel = ActionButton.builder(Component.text("取消")).build();
        show(player, DialogBase.builder(Component.text(title)).canCloseWithEscape(true).inputs(List.of(input)).build(),
            DialogType.confirmation(save, cancel));
    }

    static void notice(Player player, String title, String message, Runnable accept) {
        var base = DialogBase.builder(Component.text(title)).canCloseWithEscape(true)
            .body(List.of(DialogBody.plainMessage(Component.text(message)))).build();
        var ok = button("确定", (result, audience) -> {
            if (audience instanceof Player submitter && submitter.getUniqueId().equals(player.getUniqueId())) accept.run();
        });
        show(player, base, DialogType.notice(ok));
    }

    static ActionButton button(String caption, DialogActionCallback callback) {
        var options = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(5)).build();
        return ActionButton.builder(Component.text(caption)).action(DialogAction.customClick(callback, options)).build();
    }

    static void show(Player player, DialogBase base, DialogType type) {
        player.showDialog(Dialog.create(factory -> factory.empty().base(base).type(type)));
    }
}
