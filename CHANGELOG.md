# DisplayCustomGGUI 更改记录

## 0.0.2 · 未来熔炉 1.1.1 集成

- 新增 `GguiService.openAt(Player, String, Location)`。调用方可以指定窗体打开时的世界坐标和朝向。玩家可在六格内操作窗体，左键点击标题栏抓起窗体，再左键点击放下，拖动时右键取消。
- 自定义控件可设置 `data.icon-position: center`。图标居中显示，控件返回的文字显示在右下角。未来熔炉用这个布局显示物品及堆叠数量。
- 未来熔炉的熔炼和燃料进度均使用 GGUI 的标准 `PROGRESS` 控件，百分比写在控件自带的标签中。
- FutureFurnace 负责多炉会话、相邻窗体初始错层、炉体高亮和燃料计时，并把每座炉的状态传给 GGUI。

部署 FutureFurnace 1.1.1 时，可使用 `display-custom-ggui-0.0.2.jar` 获得 `openAt` 接口与居中图标布局。

## 0.0.1 · 首次公开发布

- 发布支持多面板、YAML 配置、15 种内置控件和第三方控件扩展的基础版本。
