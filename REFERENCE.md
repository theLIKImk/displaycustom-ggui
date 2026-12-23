# DisplayCustom GGUI 0.0.2 控件与 API 参考

[安装及 Java 插件示例](README.md) · [包含全部控件的 desktop.yml](src/main/resources/panels/desktop.yml)

## 管理与检查

| 指令 | 行为 |
| --- | --- |
| `/dc-ggui open <窗体ID>` | 以管理员身份打开指定窗体 |
| `/dc-ggui reload` | 重读文件窗体及其绑定。校验失败时继续使用当前配置。成功时关闭原文件窗体实例，保留 API 注册的窗体 |
| `/dc-ggui debug panelIDTag` | 在本人窗体顶部切换完整窗体 ID 标签 |
| `/dc-ggui debug panelInfo` | 在本人窗体右上角旁切换管理员专用 `#` 按钮 |

以上指令要求 `displaycustom.ggui.admin`，默认授予 OP。调试开关对每位在线管理员分别生效，适用于其打开的任意文件或 API 窗体，退出服务器后重置。窗体是个人实例，调试标记随窗体移动。

每位玩家可同时打开多个不同 ID 的窗体。打开时会在准星附近尝试安排空位，点击和可操作的滚轮输入交给准星最近命中的窗体，并将它设为焦点。拖动或展开下拉框时，原窗体会接收后续输入直到操作结束。再次打开同一 ID 只替换对应实例。关闭按钮和超距只关闭对应窗体，死亡、离线与切换世界关闭该玩家的所有窗体。

左键点 `#` 后会看到窗体标题、ID、来源、位置、尺寸、控件数、权限和打开绑定。选择「返回面板点选」，再左键点原来的控件，即可编辑。列表中也可选择隐藏、禁用或在其他标签页的控件。检查模式拦截控件原有的操作，移动标题栏和关闭窗体仍可用。再次点 `#` 并选择「退出检查模式」，或关闭 `panelInfo`，可恢复正常点击。

检查器可编辑文字、悬停提示、可见、启用、位置、尺寸和有值控件的当前值。选项列表、标签页绑定、默认值、按钮命令及物品格行列是在窗体定义中设置的属性。检查器的改动只影响当前打开的实例，不写入 YAML，也不触发用户操作事件。移动或缩放物品格会保留原有格子内容。

## YAML 窗体定义

文件放在 `plugins/DisplayCustomGGUI/panels/`，以 `.yml` 或 `.yaml` 结尾。文件名去掉扩展名即窗体 ID，例如 `settings.yml` 的 ID 是 `settings`。文件 ID、API 注册时用的本地名称和控件 ID 都以小写字母或数字开头，后续可用小写字母、数字、下划线和短横线，最长 48 字符。

| 字段 | 类型与默认值 |
| --- | --- |
| `title` | 窗体标题。默认是窗体 ID，支持 PAPI |
| `width`、`height` | 窗体宽高，单位为格。宽默认 1.8，范围 0.75–2.4。高默认 1.2，范围 0.55–1.8 |
| `distance` | 打开时距玩家眼睛的距离。默认 1.9 格，范围 1.4–2.8 格 |
| `permission` | 打开权限。默认空。生效于配置命令、右键物品和 `GguiService.open`。管理员的 `/dc-ggui open` 可打开任意已加载窗体 |
| `open-command` | 可选的玩家命令，填写不带斜杠的名称。`ggui` 和 `dc-ggui` 为保留名称 |
| `open-item.material` | 可选的右键物品材质，例如 `PAPER`。成功匹配时拦截原右键行为，物品保留 |
| `open-item.item-model` | 可选的物品模型键，例如 `example:panel`。指定模型的绑定优先于仅匹配材质的绑定 |
| `skin` | 可选外观。可设 `body`、`title`、`control`、`accent`、`muted`、`danger` 为资源包物品模型键。留空键可让对应部件使用原版混凝土 |
| `controls` | 以控件 ID 为键的映射，每个窗体 1–24 个控件。保留顺序用于重叠时的点选 |

控件的共同字段如下。

| 字段 | 用法 |
| --- | --- |
| `type` | 必填，见下面的控件表 |
| `x`、`y` | 控件中心相对窗体中心的坐标，向右、向上为正，默认均为 0 |
| `width`、`height` | 控件宽高，默认宽度为窗体宽减 0.1 格，高度为 0.16 格。最小宽 0.12 格、高 0.08 格。坐标和尺寸须落在内容区，顶部 0.20 格留给标题栏 |
| `text` | 显示文字，默认空。适用时可用 `{value}` 显示当前值 |
| `visible`、`enabled` | 初始可见和初始启用状态，默认均为 `true` |
| `tooltip` | 准星停留约半秒时显示的说明，支持 PAPI |
| `tab: {control: pages, index: 0}` | 关联指定 `tabs` 控件及其页索引。索引从 0 开始。省略时控件在任意页可用，标签页条自身不嵌套 |

安装 PlaceholderAPI 及对应扩展后，标题、控件文字、选项、悬停说明、提示消息和进度数据会解析占位符。文本和进度约每秒刷新。按钮命令按配置原样由玩家执行。已提交的文本框内容按玩家输入显示。

## 15 种控件

| YAML 类型 / Java 枚举 | 专用字段示例 | 游戏内操作 | `ControlState.value()` / 事件值 |
| --- | --- | --- | --- |
| `label` / `LABEL` | `text: '玩家 %player_name%'` | 显示文字 | `null` / 无事件 |
| `button` / `BUTTON` | `text: 确认`、`command: help` | 左键执行可选命令，沿用玩家权限。按钮可接收左键、双击和右键事件 | `null` / 空字符串 |
| `checkbox` / `CHECKBOX` | `value: true`，默认 `false` | 左键切换，右键清除 | `"true"` 或 `"false"` / 当前布尔值 |
| `radio` / `RADIO` | `group: mode`、`value: true`。组默认 `default`，值默认 `false` | 左键选中并清除同组其他项，右键取消当前项。同组初始最多一个选中项 | `"true"` 或 `"false"` / 被点选控件的当前布尔值 |
| `slider` / `SLIDER` | `value: 50`、`step: 5`。值默认 0，步长默认 5，步长为 1–100 | 左键按位置改变数值，滚轮按步长调整，右键恢复默认值 | `"0"` 至 `"100"` / 当前数值 |
| `progress` / `PROGRESS` | `value: 68` 或 `value: '%some_progress%'`，默认 0 | 只读显示，数值会限制到 0–100。API 也可更新本次实例的显示值 | 当前数值字符串 / 无事件 |
| `list` / `LIST` | `options: [默认, 精简, 完整]`、`value: 0`。支持 1–20 个选项 | 左键点左右两端、右键或滚轮循环切换 | 从 0 开始的索引 / 选项的显示文字 |
| `textbox` / `TEXTBOX` | `value: 示例`、`max-length: 48`。默认空文本，长度上限默认 80，范围 1–256 | 左键打开原版输入对话框，确认后提交，取消保留原值 | 当前文本 / 提交文本，类型 `SUBMIT` |
| `dropdown` / `DROPDOWN` | `options: [全部, 工具, 食物]`、`value: 0`。支持 1–20 个选项 | 左键展开并点击选项，滚轮浏览，右键或点击外部关闭 | 从 0 开始的索引 / 选项的显示文字 |
| `tabs` / `TABS` | `options: [设置, 物品]`、`value: 0`。支持 1–8 个页签 | 左键切页。其他控件用 `tab` 加入各页 | 从 0 开始的页索引 / 页签显示文字 |
| `prompt` / `PROMPT` | `text: 操作说明`、`message: 点击物品格可存取物品` | 左键显示原版提示窗口，确认触发提交事件 | `null` / 空字符串，类型 `SUBMIT` |
| `item-grid` / `ITEM_GRID` | `rows: 2`、`columns: 5`、`slots: 8`。默认 1 行、3 列，默认使用全部容量 | 左键以主手存入、取出或交换整叠。行数 1–6、列数 1–9，单格宽高至少 0.09 格，每窗体最多 54 格 | `null` / 成功交换的格子索引 |
| `up-down` / `UP_DOWN` | `min: -10`、`max: 50`、`step: 2`、`value: 10`。整数，默认最小 0、最大 100、步长 1、初始为最小值 | 点两端或滚轮微调，右键恢复初始值 | 当前整数 / 当前整数 |
| `group-box` / `GROUP_BOX` | `text: 数值设置`，用其他控件的坐标将它们摆入框内 | 显示分组边框和标题 | `null` / 无事件 |
| `status-bar` / `STATUS_BAR` | `text: '就绪 · %player_name%'` | 显示状态，适合置于底部，也可用 API 更新文字 | `null` / 无事件 |

未指定 `value` 时，列表、下拉框和标签页默认选中索引 0。滚轮由客户端的热栏槽位变更表示，所以在滚轮控件上使用数字键也可能调整其值。物品格索引从左上角 0 开始，先横向、后换行。物品按玩家、窗体 ID、控件 ID 和索引持久化，缩小格数会暂时隐藏超出的格子，恢复格数后可以取回。

## Java API

依赖坐标为 `io.github.displaycustom:display-custom-ggui:0.0.2`，使用 Maven `provided` 或 Gradle `compileOnly`。外部插件的 `plugin.yml` 声明 `depend: [DisplayCustomGGUI]`。所有服务与注册句柄方法从 Paper 主线程调用。API 包是 `io.github.displaycustom.ggui.api`。

```java
GguiService ggui = getServer().getServicesManager().load(GguiService.class);
```

### GguiService

| 方法 | 用法与返回值 |
| --- | --- |
| `open(Player, String panelId)` | 打开窗体并设为焦点。遵守定义的打开权限，玩家状态或空间不适合时返回 `false`。重复打开时，只替换同一 ID 的实例 |
| `openAt(Player, String panelId, Location anchor)` | 按指定的世界坐标、yaw 和 pitch 打开窗体。锚点须位于玩家当前世界的已加载区块内，并在玩家眼睛六格范围内。遵守窗体权限，玩家仍可拖动窗体 |
| `close(Player)` | 关闭焦点窗体。没有焦点窗体时返回 `false` |
| `close(Player, String panelId)` | 只关闭指定窗体，未打开时返回 `false` |
| `closeAll(Player)` | 关闭该玩家的全部窗体，返回关闭数量 |
| `openPanels(Player)` | 返回玩家已打开的窗体 ID，最近聚焦的排在最前 |
| `focus(Player, String panelId)` | 给已打开的窗体设置焦点，保留其位置和状态。未打开时返回 `false` |
| `panelIds()` | 返回当前已加载的文件及 API 窗体 ID 快照 |
| `register(Plugin owner, String name, ConfigurationSection definition)` | 加载与 YAML 相同的定义，返回 `PanelRegistration`。例如 `example:menu`。插件未启用、注册冲突或定义不合法时抛出异常 |
| `register(Plugin owner, PanelBuilder builder)` | 以 Java 构建器定义并注册窗体 |
| `activePanel(Player)` | 焦点窗体 ID，返回 `Optional<String>` |
| `control(Player, String controlId)` | 读取当前实例中的命名控件，返回 `Optional<ControlState>`。也可读取隐藏控件 |
| `updateControl(Player, String controlId, ControlUpdate update)` | 更新当前实例。无该控件或值不合法时返回 `false`。更新过程不触发玩家交互事件 |
| `updateControls(Player, Map<String, ControlUpdate> updates)` | 批量更新，最后统一刷新窗体。不存在的控件或无效的更新会跳过 |
| `view(Player)` | 当前窗体的空间原点和准星下的控件 ID。无窗体时返回空，准星下无控件时 `hoveredControl()` 为 `null` |
| `itemAt(Player, String controlId, int slot)` | 读取物品格的物品副本，返回 `Optional<ItemStack>`。空格、无匹配控件或越界返回空 |
| `registerControlType(Plugin owner, String name, CustomControlType type)` | 注册命名空间控件类型并返回注册句柄。所属插件禁用时自动清理 |
| `customControlTypes()` | 返回当前自定义控件类型的命名空间键快照 |
| `addControl(Player, String panelId, String controlId, ConfigurationSection definition)` | 将内置或自定义控件加入当前打开的指定窗体实例 |
| `removeControl(Player, String panelId, String controlId)` | 从当前窗体实例移除指定控件 |

第三方类型可以用 `type: '插件名:控件名'` 引用，也可用 `PanelBuilder.control` 的 `NamespacedKey` 重载。渲染、交互回调及动态控件示例见 [第三方控件指南](CUSTOM_CONTROLS.md)。

`control`、`updateControl`、`updateControls`、`itemAt` 和 `view` 的原有签名操作当前焦点窗体。后台刷新或处理多个窗体时，可使用下列重载直接指定窗体 ID，调用时不会改变焦点。

| 指定窗体的重载 | 用法 |
| --- | --- |
| `control(Player, String panelId, String controlId)` | 读取该窗体的控件 |
| `updateControl(Player, String panelId, String controlId, ControlUpdate update)` | 更新该窗体的一个控件 |
| `updateControls(Player, String panelId, Map<String, ControlUpdate> updates)` | 批量更新该窗体的控件 |
| `itemAt(Player, String panelId, String controlId, int slot)` | 读取该窗体中指定格子的物品副本 |
| `view(Player, String panelId)` | 读取该窗体的世界位置与当前悬停控件 |

`ControlState(type, text, visible, enabled, value)` 返回类型、显示模板、声明的可见和启用状态，以及当前值。标签页可能使控件当下不可见，即使其自身 `visible` 为 `true`。无标量值控件返回 `null`。

`ControlUpdate(text, visible, enabled, value)` 中每个 `null` 表示保留原属性。数值控件使用十进制整数字符串，复选和单选使用 `"true"` 或 `"false"`，三个选项类控件使用从 0 开始的索引，文本框使用原文本。给进度条更新值会覆盖该实例正在使用的 PAPI 进度源。

`PanelView.origin()` 返回位置副本，包含窗体朝向。调用方可在此原点叠加自有展示实体。调用方负责对实体应用个人可见性，并在拖动、换页或关闭时移动或移除实体。

### 注册句柄

- `id()` 返回完整的命名空间 ID，供 `open`、事件筛选和命令测试使用。
- `isRegistered()` 查询句柄是否仍有效。
- `update(ConfigurationSection)` 替换定义并关闭旧实例，保留窗体 ID 和物品格存储键。
- `close()` 注销、移除绑定并关闭当前实例，可重复调用。所属插件禁用时自动注销。GGUI 文件重载会保留 API 注册。

### PanelBuilder

| 方法 | 用法 |
| --- | --- |
| `new PanelBuilder(name, title)`、`name()` | 创建定义、读取本地名称 |
| `size(width, height)`、`distance(distance)` | 设置窗体尺寸和打开距离 |
| `permission(permission)`、`openCommand(command)` | 设置权限和可选命令 |
| `openItem(material, model)` | 绑定右键物品。模型传 `null` 时只比较材质 |
| `skin(surface, model)` | 设置外观。表面可选 `BODY`、`TITLE`、`CONTROL`、`ACCENT`、`MUTED`、`DANGER`，模型传 `null` 使用原版外观 |
| `control(name, type, x, y, width, height, configure)` | 添加有名称的控件。所有枚举见控件表，最后一个参数配置该控件 |
| `build()` | 生成独立 `ConfigurationSection`，可用于 `register` 或句柄的 `update` |

`ControlBuilder` 可用 `text(String)`、`tooltip(String)`、`value(String)`、`options(String...)`、`command(String)`、`page(String, int)` 和 `grid(int, int, int)`。用 `property(key, value)` 传入 YAML 同名的字符串、数值、布尔或列表字段，例如 `property("step", 5)`、`property("enabled", false)`、`property("max-length", 48)` 或 `property("message", "操作说明")`。值传 `null` 移除该属性。

### 事件

`GguiControlEvent` 提供 `getPlayer()`、`getPanelId()`、`getControlId()`、`getInput()`、`getValue()`。事件值见控件表。输入包括 `LEFT`、`DOUBLE_LEFT`、`RIGHT`、`WHEEL` 和 `SUBMIT`。双击的第一下可先触发普通左键；第二下在支持的控件上报告双击。数值或选择变化类控件在值发生变化时触发，文本确认和提示确认则使用 `SUBMIT`。

`GguiPanelEvent` 提供 `getPlayer()`、`getPanelId()`、`isOpening()` 和 `getCloseReason()`。打开时关闭原因为 `null`。关闭原因有 `API`、`CLOSE_BUTTON`、`REPLACED`、`OUT_OF_REACH`、`PLAYER_QUIT`、`WORLD_CHANGED`、`PLAYER_DIED`、`RELOAD`、`UPDATED`、`UNREGISTERED` 和 `PLUGIN_DISABLED`。

两个事件都可使用 Bukkit 的 `@EventHandler` 监听。完整的注册、打开和更新控件示例见 [README 的 Java 示例](README.md#注册外部插件的窗体)。
