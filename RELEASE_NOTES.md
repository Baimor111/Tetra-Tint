# 调色改进 1.20.1-1.2.8

- 产物文件：`palette_tint-1.20.1-1.2.8.jar`
- 这是 1.2.x 系列的正式版，已移除测试专用的调色测试物品、测试创造标签及调试抓取命令。
- 修正普通物品读取原版 `ItemColors` 的反射路径，皮革头盔等原版染色物品可正常取色与重染色。
- 调整 `skin` 与 `scale` 内置规则：`valueRange.reference` 设为 1.0，最后两层高光降为 `0.800/0.88` 与 `0.860/0.80`，解决皮肤与鳞片高光过亮问题。
- 保持 1.2.0–1.2.4 的全部功能：模板预处理预设/动态 Resolver、普通物品接管与规则绑定、公开 API 与 `/palettetint reload`。
- 许可证改为 All Rights Reserved + 整合包有限许可：允许将从官方 CurseForge 项目页或官方 GitHub 仓库/Releases 获取的未修改模组 jar 放入免费整合包并发布；此前旧版本仍按其原 MIT 许可分发。

# 调色改进 1.20.1-1.1.0

- 产物文件：`palette_tint-1.20.1-1.1.0.jar`
- 新模组 ID：`palette_tint`；保留 Tetra 适配与 Tetra/Mutil 必需依赖。
- 配置目录迁移至 `config/palette_tint/`，首次启动自动复制旧 `config/tetra_tint/`。
- 物品规则 NBT 迁移为 `palette_tint:rule`，并兼容读取旧键 `tetra_tint:palette_rule`。
- 新增 `/palettetint` 指令，保留 `/tetratint` 别名。
- 新增普通物品接管规则、物品级规则绑定、`PaletteTintAPI` 入口与通用物品动态模型路径。
- 安装前必须移除旧 `tetra_tint-*.jar`，避免新旧 modId 同时加载。

# Tetra 调色改进 1.20.1-1.0.0

- 产物文件：`tetra_tint-1.20.1-1.0.0.jar`
- 作者：`baimor`
- 适配：Minecraft 1.20.1 / Forge 47.x / Tetra 6.x / mutil 6.x

## 更新内容

- 模组文件名与内部版本号更新为 `1.20.1-1.0.0`。
- 作者署名更新为 `baimor`。
- 默认接管四类槽位：`sword/blade`、`double/head_left`、`double/head_right`、`single/head`。
- 加工台预览改为单贴图、单渲染通道，修复握把与工具头部层级错乱。
- 支持灰度图、材料颜色、调色规则三层解析，并开放 `TemplateProvider`、`ColorProvider`、`RuleProvider` 接口。
- 模组图标已更新。