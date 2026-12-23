# DisplayCustom GGUI

[更改记录](CHANGELOG.md)

![DisplayCustom GGUI 实机截图，展示 Minecraft 内的空间模型选择窗体和调试按钮](docs/ggui-demo.png)

将 `display-custom-ggui-0.0.2.jar` 放进 Paper 26.3（Java 25）的 `plugins/`。升级时替换旧的 GGUI JAR。首次启动会在 `plugins/DisplayCustomGGUI/panels/` 生成三个示例。升级已有窗体目录时，可以复制 [widgets.yml](src/main/resources/panels/widgets.yml) 或 [desktop.yml](src/main/resources/panels/desktop.yml)，再用 `/dc-ggui reload` 加载。

全部 15 种控件、YAML 字段、Java API 和事件详见 [控件与 API 完整参考](REFERENCE.md)。

## 打开与操作

- 管理员在游戏内执行 `/dc-ggui open default`，把 `default` 替换成窗体的文件名。
- 同一玩家可同时打开不同 ID 的窗体。可以在空旷处先执行 `/dc-ggui open default`，再执行 `/dc-ggui open desktop`。新窗体会寻找附近空位，准星操作优先作用于最近命中的面板。再次打开同一 ID 时替换该窗体，其他窗体继续保留。
- 管理员或控制台执行 `/dc-ggui reload`，重新读取 `config.yml` 和 `panels/`，包括外观、命令和物品绑定。出现配置错误时会报告原因并继续使用当前配置。重载成功后会关闭文件定义的活动窗体，API 注册的活动窗体继续使用，物品格内容继续保存在玩家数据中。
- 窗体可定义自己的 `open-command` 和 `open-item`。示例窗体用 `/control-panel`。右键满足物品条件时打开窗体，原操作被拦截，物品保留。定义 `permission` 可同时限制这两个入口。
- 其他插件可调用 `GguiService.open(player, panelId)`。
- `GguiService.openAt(player, panelId, anchor)` 使用调用方指定的初始坐标和朝向打开窗体。玩家可在六格内操作，并用标题栏拖动窗体。
- 对准标题栏左键抓起，转动视角拖动。拖动时窗体跟随准星并面向玩家。再左键放下，右键取消移动。点击右上角 × 或超出该窗体的操作范围会关闭该窗体。普通窗体的范围为四格，`openAt` 窗体的范围为六格。死亡、离线和切换世界会关闭该玩家的全部窗体。

对着空中右键时，手中需要有物品，原版客户端才会发送交互。原版协议用同一种热栏槽位变更表示滚轮和数字键，准星在滑块或列表上时，两者都会调节控件。

## 管理员调试

- `/dc-ggui debug panelIDTag` 切换本人窗体顶部的 ID 标签。
- `/dc-ggui debug panelInfo` 切换本人窗体旁的 `#` 按钮。左键点 `#` 查看面板信息并进入检查模式。选「返回面板点选」可直接点击控件，也可以从对话框的列表选中隐藏控件。
- 检查时可调整控件文字、悬停提示、当前值、可见、启用、位置和尺寸。修改只应用于这次打开。再次点 `#` 并选「退出检查模式」，即可恢复正常控件操作。

两个开关都需要 `displaycustom.ggui.admin`，默认关闭。开关对当前会话有效，退出服务器后重置。

## 自定义窗体

在 `plugins/DisplayCustomGGUI/panels/` 新建 `settings.yml`，执行 `/dc-ggui reload` 后即可用 `settings` 作为窗体 ID。

```yaml
title: '%player_name% 的设置'
width: 1.8
height: 1.2
distance: 1.9
open-command: my-settings
open-item:
  material: PAPER
  item-model: mypack:settings
# permission: myserver.settings
controls:
  enabled:
    type: checkbox
    x: 0
    y: 0.15
    width: 1.65
    height: 0.16
    text: 接收提示
    value: true
  volume:
    type: slider
    x: 0
    y: -0.12
    text: '音量 {value}%'
    value: 50
    step: 5
```

`controls` 下的键是控件名称，供标签页关联和插件事件使用。`x`、`y` 是控件中心相对窗体中心的位置，以方块为单位，向右、向上为正。顶部 0.20 格留给标题栏。控件的默认宽度为窗体宽度减 0.10 格，默认高度为 0.16 格。每个窗体可定义 1 至 24 个控件。`visible` 和 `enabled` 分别控制初始可见和可操作状态，默认为 `true`。

| `type` | 控件 | 可配字段及操作 |
| --- | --- | --- |
| `label` | 标签 | `text` 显示文字 |
| `button` | 按钮 | 左键可执行 `command`，使用玩家身份及权限执行，填写不带斜杠的命令 |
| `checkbox` | 复选框 | `value` 设置默认状态。左键切换，右键清除 |
| `radio` | 单选按钮 | `group` 指定互斥组，`value` 设置默认选中项 |
| `slider` | 滑块 | `value` 为 0–100。左键定位，滚轮按 `step` 调整，右键恢复默认值 |
| `progress` | 进度条 | `value` 接受 0–100 的数字或返回数字的 PAPI 占位符 |
| `list` | 列表选择器 | `options` 定义可选项，`value` 为从 0 开始的默认索引。单击两端或滚轮切换 |
| `textbox` | 文本框 | `value` 为初始文字，`max-length` 设置输入上限。点击打开原版键盘输入对话框 |
| `dropdown` | 下拉框 | `options` 定义选项，`value` 为默认索引。点击展开，滚轮浏览 |
| `tabs` | 标签页 | `options` 定义标签名称，`value` 为默认页索引。子控件用 `tab: {control: pages, index: 0}` 绑定到名为 `pages` 的标签页条 |
| `prompt` | 提示窗口 | `text` 为标题，`message` 为内容。点击打开原版提示对话框 |
| `item-grid` | 物品格 | `rows`、`columns`、`slots` 设置行、列和实际格数。左键用主手和格子交换整叠物品 |
| `up-down` | 数值微调 | `min`、`max`、`step` 和 `value` 均为整数。点击两端或用滚轮调整，右键恢复初始值 |
| `group-box` | 分组框 | `text` 是标题。用坐标把相关控件放在边框内 |
| `status-bar` | 状态栏 | `text` 显示状态，通常放在窗体底部，可用 API 更新文字 |

`{value}` 可在控件文字中显示文本框、复选框、单选按钮、滑块、数值微调、进度条、列表和下拉框的当前值。任意控件可配置 `tooltip`，准星停留约半秒时显示提示。窗体标题、控件文字、选项、提示消息及进度值支持 PlaceholderAPI。安装对应的扩展后，文字和进度每秒刷新。未安装 PAPI 时，占位符按原文字显示。

物品格支持 1–6 行、1–9 列，每个窗体最多配置 54 格。`slots` 默认为行数乘列数，可设置更少的格子。主手有物品且目标为空时放入，主手为空时取出，双方都有物品时交换。物品按玩家、窗体 ID、控件 ID 和格子索引保存在玩家数据里。减少格数会暂时隐藏超出的格子，恢复原格数后可再次取出。其他控件值在重新打开时恢复初始值。

`open-command` 与其他插件命令冲突时会跳过该绑定。对 `open-item` 只填写 `material` 会匹配该材质的全部物品，也可加 `item-model` 匹配指定模型。指定物品模型的绑定优先于仅指定材质的绑定。

默认用原版混凝土绘制。可在 `config.yml` 或单个窗体文件的 `skin` 中指定部件物品模型键，键名见默认 `config.yml`。窗体设置优先。模型以物品原点为中心，正面朝 +Z，宽高为一个方块。

## Windows 控件对应关系

[desktop.yml](src/main/resources/panels/desktop.yml) 把当前全部组件放进一个窗体，包含「表单」「数值」「物品格」三个标签页及共用的工具栏、状态栏和操作提示。执行 `/dc-ggui open desktop` 打开。这些组件的操作参照 [Microsoft Win32 控件库](https://learn.microsoft.com/windows/win32/controls/individual-control-info) 和 [Windows 控件设计指南](https://learn.microsoft.com/windows/win32/uxguide/controls)。

工具栏可用一排按钮组成。分层树视图、带列标题的 ListView 和分页表格也可用展示实体绘制，交互可采用展开箭头、行选择和滚轮分页。文本框目前通过游戏的原版输入对话框接收键盘输入。

## 构建与插件 API

使用 JDK 25，在本插件的 `pom.xml` 所在目录执行 `mvn package`。成品在 `target/`。

其他插件可以使用 `io.github.displaycustom:display-custom-ggui:0.0.2` 作为 `provided` 依赖，并在自己的 `plugin.yml` 声明 `depend: [DisplayCustomGGUI]`。本地开发可先在本插件目录运行 `mvn install`。API 在服务端主线程调用。自定义控件注册和动态添加示例见 [第三方控件指南](CUSTOM_CONTROLS.md)。

```java
import io.github.displaycustom.ggui.api.GguiService;

GguiService ggui = getServer().getServicesManager().load(GguiService.class);
if (ggui != null) {
    ggui.open(player, "settings");
}
```

`panelIds()` 返回已加载的窗体 ID，`close(player)` 关闭窗体。`control(player, id)` 读取活动窗体中的命名控件，`updateControl(player, id, new GguiService.ControlUpdate(text, visible, enabled, value))` 修改其属性。更新参数为 `null` 时保留原属性。列表、下拉框和标签页的值使用从 0 开始的索引。进度条通过 API 修改值后，本次打开期间采用该值。

`GguiControlEvent` 提供窗体 ID、控件 ID、输入类型和新值。文本框提交和提示窗口确认使用 `SUBMIT`，物品格交换返回格子索引，列表、下拉框和标签页变化返回选项文字。程序更新属性时不会触发玩家输入事件。

### 注册外部插件的窗体

```java
import io.github.displaycustom.ggui.api.GguiControlEvent;
import io.github.displaycustom.ggui.api.GguiService;
import io.github.displaycustom.ggui.api.PanelBuilder;
import io.github.displaycustom.ggui.api.PanelRegistration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExamplePlugin extends JavaPlugin implements Listener {
    private GguiService ggui;
    private PanelRegistration menu;

    @Override
    public void onEnable() {
        ggui = getServer().getServicesManager().load(GguiService.class);
        if (ggui == null) throw new IllegalStateException("DisplayCustomGGUI is unavailable");
        menu = ggui.register(this, new PanelBuilder("menu", "示例菜单")
            .size(1.6, .8)
            .control("caption", PanelBuilder.Type.LABEL, 0, .08, 1.4, .14, c -> c.text("请选择"))
            .control("confirm", PanelBuilder.Type.BUTTON, 0, -.14, 1.4, .16, c -> c.text("确认")));
        getServer().getPluginManager().registerEvents(this, this);
    }

    public boolean showMenu(Player player) {
        return ggui.open(player, menu.id());
    }

    @EventHandler
    public void onClick(GguiControlEvent event) {
        if (!event.getPanelId().equals(menu.id()) || !event.getControlId().equals("confirm")
            || event.getInput() != GguiControlEvent.Input.LEFT) return;
        ggui.updateControl(event.getPlayer(), "caption",
            new GguiService.ControlUpdate("已确认", null, null, null));
    }
}
```

- `register(owner, name, section)` 也可接收 Bukkit `ConfigurationSection`，字段与窗体 YAML 相同。返回的 ID 带插件命名空间，例如 `exampleplugin:menu`。命令和物品绑定同样适用。重复注册、冲突或配置错误会抛出异常。
- `PanelRegistration.update(section)` 替换同一 ID 的定义并关闭旧实例，`close()` 注销窗体。所属插件禁用时自动注销，`/dc-ggui reload` 会保留这些注册。
- `activePanel(player)` 查询玩家当前打开的窗体。`itemAt(player, controlId, index)` 读取物品格的物品副本。
- `GguiPanelEvent` 通知窗体打开或关闭。可通过 `isOpening()` 区分，通过 `getCloseReason()` 获取关闭原因。
