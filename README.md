# Tetra 调色改进（tetra_tint）

![模组图标](resources/icon.png)

为 Minecraft Forge 1.20.1 + Tetra 6.x 的模块化物品提供可配置的动态调色机制：**灰度模板 + 材料颜色 + 调色规则**共同生成贴图，并允许其他模组通过公开 API 接入模板、颜色与调色规则。

- 模组 ID：`tetra_tint`
- 当前版本：`1.20.1-1.0.0`
- 作者：`baimor`
- 适配环境：Minecraft 1.20.1 / Forge 47.x / Tetra 6.x / mutil 6.x（客户端模组）
- 仓库地址：https://github.com/Baimor111/Tetra-Tint

## 下载与安装

### 下载模组

- **[点击前往 Releases 下载 `tetra_tint-1.20.1-1.0.0.jar`](https://github.com/Baimor111/Tetra-Tint/releases/latest)**
- 也可以从 Actions 构建产物或本仓库 README 的说明了解构建方式自行构建。

安装步骤：

1. 将 `tetra_tint-1.20.1-1.0.0.jar` 放入整合包的 `mods` 目录。
2. 确保已安装 Forge 1.20.1（47.x）、Tetra 6.x 与 mutil 6.x。
3. **不要同时保留旧名称 `tetra_tint-1.0.0.jar`**，两个文件的 `modId` 相同会导致启动冲突。
4. 首次启动后会自动生成 `config/tetra_tint/` 下的配置、模板与规则目录。

### 下载源码

- 在 GitHub 仓库页面点击 **Code → Download ZIP**；
- 或使用 Git：`git clone https://github.com/Baimor111/Tetra-Tint.git`。

## 功能说明

### 接管范围

模组启动时读取 `config/tetra_tint/takeover.json`（不存在则自动生成默认配置）。只有命中规则的部件层才会被本模组接管；默认接管以下四类槽位：

- `sword/blade`（剑刃）
- `double/head_left`（双头工具左头）
- `double/head_right`（双头工具右头）
- `single/head`（单头工具头部）

规则类型（可以同时配置多条）：

| type | 含义 | 示例 |
| --- | --- | --- |
| `slot` | 按 Tetra 槽位接管 | `{ "type": "slot", "slot": "sword/blade" }` |
| `part` | 按具体模块路径接管 | `{ "type": "part", "part": "sword/basic_blade" }` |
| `item` | 按物品接管，可指定 `parts` 或 `"*"` 全部部件 | `{ "type": "item", "item": "tetra:modular_sword", "parts": ["sword/basic_blade"] }` |
| `all` | 接管全部部件 | `{ "type": "all" }` |

匹配优先级：`item + 具体部件`（4）> `item + 全部部件`（3）> `part` / `slot`（2）> `all`（1）。更具体的规则不会被宽泛规则覆盖。

默认 `takeover.json`：

```json
{
  "enabled": true,
  "rules": [
    { "type": "slot", "slot": "sword/blade" },
    { "type": "slot", "slot": "double/head_left" },
    { "type": "slot", "slot": "double/head_right" },
    { "type": "slot", "slot": "single/head" }
  ]
}
```

修改配置后重启游戏生效。

### 贴图生成流程

被接管的部件层按以下顺序解析**灰度模板**、**材料颜色**和**调色规则**：

#### 1. 灰度模板（Template）

1. 其他模组通过 `TemplateProvider` 接口提供的模板；
2. `config/tetra_tint/templates/<namespace>/<partId>.png` 手动放置的模板（例如 `tetra` 命名空间的 `sword/basic_blade` 对应 `config/tetra_tint/templates/tetra/sword/basic_blade.png`）；
3. 该部件原本的 Tetra `metal` 灰度图；
4. 如果仍不存在，则从当前已染色的原始 sprite 反推灰度图。

#### 2. 材料颜色（Color）

1. 其他模组通过 `ColorProvider` 提供的 `0xRRGGBB` 颜色；
2. 材料的 texture tint；
3. 材料的 glyph tint；
4. 如果 texture tint 为白色，直接使用白色；
5. `free_tetra` 的反射自动配色（未安装时跳过）；
6. 原始 sprite 的平均颜色；
7. 最终回退为 `#D8D8D8`。

#### 3. 调色规则（Palette Rule）

1. 其他模组通过 `RuleProvider` 提供的规则；
2. 自动匹配内置规则、数据包规则或配置目录规则：按 `priority` 从高到低，匹配材料 key / 材料分类 / 通配规则，并结合颜色 HSV 条件；
3. 找不到匹配时回退到内置 `metal` 规则。

内置规则：

| 规则 ID | 优先级 | 匹配对象 |
| --- | ---: | --- |
| `netherite` | 160 | 材料 key 为 `netherite` |
| `dark_metal` | 140 | 分类 `metal` 的深色金属颜色条件 |
| `warm_metal` | 130 | 分类 `metal`，色相 38–76 且饱和度 ≥ 0.30 |
| `metal` | 100 | 分类 `metal` |
| `gem` | 100 | 分类 `gem` |
| `wood` | 100 | 分类 `wood` |
| `stone` | 100 | 分类 `stone`（`bone` 兼容匹配） |
| `skin` | 100 | 分类 `skin` |
| `scale` | 100 | 分类 `scale` |

渲染时，被接管层与未接管层会按 Tetra 层顺序合成到同一张动态贴图，并通过单个渲染通道绘制，避免加工台预览中握把与工具头部因拆分成多个渲染批次产生层级错乱。

## 配置说明

配置目录：`config/tetra_tint/`

```text
config/tetra_tint/
├─ takeover.json              # 接管范围规则
├─ templates/                 # 手动放置的灰度模板
│  └─ <namespace>/<part>.png
└─ rules/                     # 手动添加的调色规则
   └─ <name>.json
```

### 调色规则 JSON

规则文件可放入：

- 配置目录：`config/tetra_tint/rules/<name>.json`
- 数据包：`data/<namespace>/tetra_tint/rules/<name>.json`

字段说明（完整内置示例见 `resources/assets/tetra_tint/rules/`）：

```json
{
  "id": "my_metal",
  "priority": 120,
  "match": {
    "categories": ["metal"],
    "materials": ["ruby"],
    "hueMin": 0.0,
    "hueMax": 360.0,
    "saturationMin": 0.0,
    "saturationMax": 1.0,
    "valueMin": 0.0,
    "valueMax": 1.0
  },
  "anchors": [24, 68, 107, 150, 190, 216, 255],
  "saturationRange": [0.0, 0.85],
  "saturationScale": 1.0,
  "neutralThreshold": 0.08,
  "valueRange": {
    "inputScale": 1.0,
    "inputOffset": 0.0,
    "min": 0.50,
    "max": 0.93,
    "reference": 0.8471
  },
  "levels": [
    { "value": 0.094, "saturation": 1.12 },
    { "value": 0.267, "saturation": 1.10 },
    { "value": 0.420, "saturation": 1.06 },
    { "value": 0.588, "saturation": 1.03 },
    { "value": 0.745, "saturation": 1.00 },
    { "value": 0.847, "saturation": 0.72 },
    { "value": 1.000, "saturation": 0.35 }
  ]
}
```

- `levels` 需要 7 档，每档可设置 `value`（明度）、`saturation`（饱和度倍率）、`hueOffset`（色相偏移，0–360 度制）以及可选的 `hueClamp: [min, max]`。
- 模板灰度会被量化到最近的 `anchors` 档位，再填入对应的调色板档位。
- 颜色条件与 `priority` 用于区分同一材料分类下的不同风格（例如普通金属、暖色金属、深色金属）。

## 给其他模组的接入接口

引入 `tetra_tint`（可选依赖）后，可使用 `com.tetratint.api.TetraTintAPI`：

```java
import com.tetratint.api.TetraTintAPI;
import com.tetratint.api.TintContext;

// 提供灰度模板（返回资源位置；找不到时返回 null 由后续来源接管）
TetraTintAPI.registerTemplateProvider(context ->
        new ResourceLocation("mymod", "tetra_tint/templates/ruby_blade"));

// 提供材料颜色（0xRRGGBB；返回 null 继续回退）
TetraTintAPI.registerColorProvider(context ->
        "ruby".equals(context.getMaterialKey()) ? 0xE0115F : null);

// 提供调色规则（返回 null 继续回退）
TetraTintAPI.registerRuleProvider(context ->
        "ruby".equals(context.getMaterialKey()) ? TetraTintAPI.getPresetRule("gem") : null);
```

- Provider 按注册顺序查询；返回 `null` 会继续走后续 Provider 与内置回退链；Provider 抛出运行时异常时会被跳过。
- 提供对应的 `unregisterTemplateProvider` / `unregisterColorProvider` / `unregisterRuleProvider` 以注销。
- 可通过 `TetraTintAPI.getPresetRule(String id)` 获取内置、数据包或配置规则，通过 `TetraTintAPI.getAllRules()` 查看全部规则。
- `TintContext` 可读取：`getStack()`、`getItemId()`、`getPartId()`、`getSlot()`、`getMaterialKey()`、`getMaterialCategory()`、`getOriginalTexture()`、`getMaterialTextureLocation()`、`getTextureType()`、`getOriginalTint()`、`getMaterialTextureTint()`、`getMaterialGlyphTint()`。
- 公开查询方法 `TetraTintAPI.findTemplate(context)`、`findColor(context)`、`findRule(context)` 可供其他模组复用本模组的解析结果。

> 目前公开接口范围以上述 Provider 接口、规则查询和只读上下文为主；尚未实现程序化接管规则、全局规则注册或内存模板图片注入等扩展 API。

## 从源码构建

### 环境要求

- Windows + PowerShell 7
- JDK 17（`javac` / `jar`）
- 本地已安装 Forge 1.20.1-47.4.29 的库文件
- 本地已有 `tetra-1.20.1-6.17.1.jar` 与 `mutil-1.20.1-6.3.0.jar`

### 构建步骤

1. 按自己的环境修改 `build.ps1` 顶部的 `$lib`、`$modsDir`、`$javac`、`$jarExe` 路径。
2. 在项目根目录运行：

```powershell
pwsh ./build.ps1
```

3. 产物输出到 `build/tetra_tint-1.20.1-1.0.0.jar`。
4. 将产物复制到整合包的 `mods` 目录即可。

当前 `build.ps1` 中的路径默认指向作者本机环境，仅供构建参考；如果你使用标准 Forge MDK/Gradle 工程，也可以把 `src/` 与 `resources/` 接入自己的构建流程（编译目标为 Java 17）。

## 仓库结构

```text
tetra_tint/
├─ build.ps1                  # 轻量 javac + jar 构建脚本
├─ README.md
├─ resources/
│  ├─ META-INF/mods.toml      # 模组元数据与依赖
│  ├─ icon.png                # 模组图标
│  ├─ pack.mcmeta
│  ├─ tetra_tint.mixins.json
│  └─ assets/tetra_tint/rules/# 9 个内置调色规则
└─ src/com/tetratint/
   ├─ TetraTintMod.java       # 模组入口与资源重载
   ├─ TetraTintClient.java    # 客户端事件注册
   ├─ api/                    # 公开 API 与 PaletteRule
   ├─ config/                 # takeover.json 接管范围配置
   ├─ duck/                   # 模型附加数据接口
   ├─ mixin/                  # Tetra 模型构建 Mixin
   └─ render/                 # 模板/颜色/规则解析与动态贴图渲染
```

## 说明与限制

- 本仓库目前未附开源许可证，代码默认“保留所有权利（All Rights Reserved）”；如需复用或二次分发源码，请先与作者联系。
- 修改 `takeover.json` 或调色规则后建议重启游戏以重新加载。
- 本模组只接管命中配置规则的部件层；未被接管的部件保持 Tetra 原版行为。