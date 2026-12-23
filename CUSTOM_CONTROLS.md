# 第三方控件

第三方插件可以注册新的控件类型，也可以向玩家已打开的窗体添加内置控件或自定义控件。依赖 `io.github.displaycustom:display-custom-ggui:0.0.2` 并在 `plugin.yml` 设置 `depend: [DisplayCustomGGUI]`。服务与回调都在 Paper 主线程运行。[API 总参考](REFERENCE.md)

## 注册控件类型

假设扩展插件在自己的 `plugin.yml` 中命名为 `Example`，下面会注册 `example:counter`。

```java
import io.github.displaycustom.ggui.api.CustomControlType;
import io.github.displaycustom.ggui.api.GguiService;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class Example extends JavaPlugin {
    @Override
    public void onEnable() {
        GguiService ggui = Objects.requireNonNull(getServer().getServicesManager().load(GguiService.class));
        ggui.registerControlType(this, "counter", new CustomControlType() {
            @Override
            public Appearance render(Context context) {
                String caption = context.text().replace("{value}", context.value());
                return new Appearance(Component.text(caption,
                    context.hovered() ? NamedTextColor.AQUA : NamedTextColor.WHITE), new ItemStack(Material.COMPASS));
            }

            @Override
            public boolean acceptsScroll() {
                return true;
            }

            @Override
            public boolean acceptsValue(Context context, String next) {
                int value = number(next, -1);
                return value >= 0 && value <= 9999;
            }

            @Override
            public String onInput(Context context, Pointer pointer) {
                int value = number(context.value(), 0);
                int step = Math.clamp(number(context.data().get("step"), 1), 1, 100);
                return switch (pointer.input()) {
                    case LEFT, DOUBLE_LEFT -> Integer.toString(Math.clamp(value + step, 0, 9999));
                    case RIGHT -> "0";
                    case WHEEL -> Integer.toString(Math.clamp(value + pointer.wheelDelta() * step, 0, 9999));
                    default -> null;
                };
            }
        });
    }

    private static int number(String text, int fallback) {
        if (text == null) return fallback;
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException error) {
            return fallback;
        }
    }
}
```

`registerControlType(owner, name, type)` 返回 `ControlTypeRegistration`。用 `id()` 获取 `NamespacedKey`，用 `isRegistered()` 查询状态，用 `close()` 注销。重名注册会抛出异常。所属插件禁用时自动注销。用 `customControlTypes()` 查询当前注册的自定义类型。

- `Context` 提供玩家、窗体 ID、控件 ID、PAPI 解析后的配置文字、当前字符串值、悬停及有效启用状态、不可变 `data` 映射。多个玩家各自拥有当前值。
- `render(context)` 返回控件文字和可选物品图标，GGUI 负责显示、移动与清理。渲染可能在每秒刷新、属性变化或指针进入及离开时执行。建议保持渲染和校验无副作用。
- `onInput(context, pointer)` 接收左键、双击、右键和已启用的滚轮。局部坐标从控件左下角起，范围为 0–1。返回新值，或返回 `null` 保留当前值。交互之后可通过 `GguiControlEvent` 读取最终值。
- `acceptsValue(context, next)` 检查输入回调、检查器和 API 设置的新值。初始值直接来自配置，扩展应能够安全处理空值或无效初始字符串。
- `acceptsScroll()` 默认返回 `false`。开启后，原版热栏数字键和滚轮的槽位变更都会被当作滚轮输入。

窗体文件允许在扩展加载前声明自定义类型。提供者缺失时，控件显示「控件不可用」，窗体的其他控件可照常使用。API 注册和类型注册会保留到所属插件禁用或明确注销。

## 在 YAML 或 Java 窗体中使用

```yaml
controls:
  counter:
    type: 'example:counter'
    x: 0
    y: 0
    width: 1.4
    height: 0.16
    text: '计数 {value}'
    value: '0'
    data:
      step: '2'
```

`data` 支持字符串、数字和布尔值，控件回调以字符串读取。自定义控件也可使用普通的 `tooltip`、`visible`、`enabled` 和 `tab` 等布局字段。

设置 `data.icon-position: center`（Java 中使用 `.data("icon-position", "center")`）会将图标居中，控件返回的文字显示在右下角。该布局适合在物品图标旁标注堆叠数量。

```java
NamespacedKey counterType = new NamespacedKey("example", "counter");
var menu = new PanelBuilder("menu", "扩展示例")
    .control("counter", counterType, 0, .13, 1.4, .16,
        c -> c.text("计数 {value}").value("0").data("step", "2"));
PanelRegistration registration = ggui.register(this, menu);
ggui.open(player, registration.id());
```

## 向当前打开的窗体添加控件

```java
var definition = PanelBuilder.definition(counterType, 0, -.18, 1.4, .16,
    c -> c.text("临时计数 {value}").value("0")).build();
ggui.addControl(player, registration.id(), "extra-counter", definition);

ggui.removeControl(player, registration.id(), "extra-counter");
```

同样可用 `PanelBuilder.definition(PanelBuilder.Type.BUTTON, ...)` 动态添加内置控件，或传入具有同样字段的 Bukkit `ConfigurationSection`。新增与移除只修改指定的打开实例。找不到实例时返回 `false`，重复 ID、越界、违反布局限制，或移除仍被引用的标签条时会抛出 `IllegalArgumentException`。动态移除物品格保留已经存入的物品，使用相同窗体与控件 ID 重新添加可恢复访问。
