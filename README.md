# 调色改进（palette_tint）

![模组图标](resources/icon.png)

为 Minecraft Forge 1.20.1 提供可配置的动态调色机制：**灰度模板 + 材料颜色 + 调色规则**共同生成贴图；同时保留 Tetra 6.x 模块化物品适配，并支持普通物品规则绑定与公开 API 接入。

- 模组 ID：`palette_tint`
- 当前版本：`1.20.1-1.2.8`
- 作者：`baimor`
- 许可证：保留所有版权；允许按 LICENSE 条款将本模组放入免费整合包并发布
- 适配环境：Minecraft 1.20.1 / Forge 47.x / Tetra 6.x / mutil 6.x（客户端模组）
- 仓库地址：https://github.com/Baimor111/Tetra-Tint

## 下载与安装

### 下载模组

- **[点击前往 Releases 下载 `palette_tint-1.20.1-1.2.8.jar`](https://github.com/Baimor111/Tetra-Tint/releases/latest)**
- 也可以按下方“从源码构建”的说明自行编译。

安装步骤：

1. 将 `palette_tint-1.20.1-1.2.8.jar` 放入整合包的 `mods` 目录。
2. 确保已安装 Forge 1.20.1（47.x）、Tetra 6.x 与 mutil 6.x。
3. 首次启动后会自动生成 `config/palette_tint/` 下的配置、模板与规则目录。
4. 从 1.0.x 升级时，若 `config/palette_tint/` 不存在，会自动复制旧 `config/tetra_tint/` 中的配置、模板和规则；旧目录保留不删除。旧物品 NBT `tetra_tint:palette_rule` 仍可读取，写入新值时迁移为 `palette_tint:rule`。
5. 因模组 ID 已变更，安装 1.1.0 前需移除旧的 `tetra_tint-*.jar`，避免两个模组同时加载。

### 指令

管理员指令根节点为 `/palettetint`，并保留 `/tetratint` 别名：

```mcfunction
/palettetint rule get
/palettetint rule set <ruleId>
/palettetint rule clear
/palettetint binding set <itemId> <ruleId>
/palettetint binding clear <itemId>
/palettetint binding list
/palettetint processor list
/palettetint reload
```

### 下载源码

- 在 GitHub 仓库页面点击 **Code → Download ZIP**；
- 或使用 Git：`git clone https://github.com/Baimor111/Tetra-Tint.git`。

## 功能说明

### 接管范围

模组启动时读取 `config/palette_tint/takeover.json`（不存在则自动生成默认配置）。只有命中规则的部件层才会被本模组接管；默认接管以下四类槽位：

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

实际渲染短路顺序为：**接管范围 → 颜色 → 质感规则 → 灰度模板**。任一步骤判定不满足时，普通物品保留原模型；Tetra 未命中的层保留原渲染，已命中但模板不可用的层按原有回退路径处理。

下列内容分别说明灰度模板、颜色和调色规则的内部来源。

#### 1. 灰度模板（Template）

1. 其他模组通过内存 `TemplateImageProvider` 提供的模板图片；
2. 其他模组通过 `TemplateProvider` 提供的模板资源位置；
3. `config/palette_tint/templates/` 下手动放置的模板；
4. Tetra 部件原本的 `metal` 灰度图（普通物品跳过此来源）；
5. 如果仍不存在，则读取当前已染色原始 sprite，并通过预处理链反推灰度图。

所有来源得到原始像素后，都会经过模板处理器，再进入 PaletteRule 染色。处理器选择顺序为：外部模组注册的图片/上下文 Resolver → `assignments` → `defaults` → 按原贴图像素自动判断 → 来源兜底。自动判断较保守：明显的 Alpha 渐变蒙版使用 `alpha_gray`，低对比度亮度图使用 `luminance_normalized`，其余使用 `luminance`；`derived` 来源在无法判断时兜底为 `luminance_normalized`。已有配置中显式写出的处理器不会被自动判断覆盖；需要启用自动选择时填写 `"auto"`。

#### 2. 材料颜色（Color）

Tetra 部件按以下顺序取色：

1. 其他模组通过 `ColorProvider` 提供的 `0xRRGGBB` 颜色；
2. 材料的 texture tint；
3. 材料的 glyph tint；
4. 如果 texture tint 为白色，直接使用白色；
5. 原始 sprite 的加权平均颜色；
6. 最终回退为 `#D8D8D8`。

普通物品使用更严格的顺序：

1. 其他模组通过 `ColorProvider` 提供的颜色；
2. quad 的 `tintindex` 对应的原版 `ItemColors` 颜色。

如果两者都不存在，本模组不会改写该普通物品模型，而是保留原版渲染。原版默认的白色 tint 视为“没有有效染色信息”；但 `ColorProvider` 显式返回白色时仍按接口结果使用。不同 `tintindex` 或不同颜色的 quad 会分组生成，避免互相覆盖。

#### 3. 调色规则（Palette Rule）

Tetra 物品按以下顺序查找：

1. 其他模组通过 `RuleProvider` 提供的规则；
2. 物品 NBT、`ItemRuleResolver`、运行时绑定或 `item_rules.json` 绑定的规则 ID；
3. 自动匹配内置规则、数据包规则或配置目录规则：按 `priority` 从高到低，匹配材料 key / 材料分类 / 通配规则，并结合颜色 HSV 条件；
4. 找不到匹配时回退到内置 `metal` 规则。

普通物品不使用材料分类自动匹配，顺序固定为：

1. `RuleProvider` 动态返回的规则；
2. 物品 NBT、`ItemRuleResolver`、运行时绑定或 `item_rules.json` 绑定的规则 ID。

两者都没有时，即使 `takeover.json` 命中物品选择器，也不会改写该普通物品模型。绑定的规则 ID 不存在时同样跳过并记录警告。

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

渲染时，被接管层与未接管层会按 Tetra 层顺序合成到同一张动态贴图，并通过单个渲染通道绘制。

## 配置说明

配置目录：`config/palette_tint/`

```text
config/palette_tint/
├─ takeover.json              # 接管范围规则
├─ item_rules.json            # 物品与调色规则绑定
├─ template_processing.json   # 灰度图预处理预设与分配规则
├─ templates/                 # 手动放置的灰度模板
│  └─ <namespace>/<part>.png
└─ rules/                     # 手动添加的调色规则
   └─ <name>.json
```

### 调色规则 JSON

规则文件可放入：

- 配置目录：`config/palette_tint/rules/<name>.json`
- 数据包：`data/<namespace>/palette_tint/rules/<name>.json`

字段说明（完整内置示例见 `resources/assets/palette_tint/rules/`）：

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

### 模板预处理 JSON

`template_processing.json` 用于把彩色贴图、Alpha 蒙版、单通道贴图或反推贴图统一转换为灰度模板。处理器选择顺序为：API 动态 Resolver（可读取原始像素）→ `assignments` → `defaults` → 自动判断 → 来源兜底；单个处理器异常时会回退到 `luminance`，不会中断模型烘焙。`"auto"` 表示按原始像素选择内置规则。

```json
{
  "version": 2,
  "defaults": {
    "memory": "auto",
    "provider": "auto",
    "file": "auto",
    "metal": "auto",
    "derived": "auto"
  },
  "presets": {
    "red_then_invert": {
      "steps": [
        { "op": "channel", "source": "red" },
        { "op": "levels", "inputBlack": 16, "inputWhite": 232 },
        { "op": "gamma", "value": 0.9 },
        { "op": "clamp", "min": 0, "max": 255 }
      ]
    }
  },
  "assignments": [
    {
      "processor": "invert_luminance",
      "priority": 10,
      "when": {
        "sources": ["derived"],
        "items": ["minecraft:example_item"],
        "tags": ["minecraft:example_tag"],
        "namespaces": ["examplemod"],
        "tetraItems": ["tetra:modular_sword"],
        "tetraSlots": ["sword/blade"],
        "textures": ["tetra:item/module/sword/blade/example"]
      }
    }
  ]
}
```

内置选择器：`auto`。内置预设：`luminance`、`luminance_normalized`、`invert_luminance`、`alpha_gray`、`red_channel`、`green_channel`、`blue_channel`。

`steps` 按顺序执行，支持：

| `op` | 参数 | 作用 |
| --- | --- | --- |
| `channel` | `source`: `luminance`/`red`/`green`/`blue`/`alpha` | 从原始彩色像素提取通道 |
| `invert` | 无 | 灰度反相 |
| `normalize` | 无 | 按非透明像素的最小/最大亮度拉伸到 0–255 |
| `levels` | `inputBlack`, `inputWhite` | 输入色阶拉伸 |
| `gamma` | `value` | Gamma 校正，`value > 0` |
| `clamp` | `min`, `max` | 限制灰度范围 |
| `threshold` | `value` | 二值化阈值 |

`assignments.when` 中每个已填写的选择类别之间是 AND，数组内部是 OR；可只写 `sources`、`items`、`tags`、`namespaces`、`tetraItems`、`tetraParts`、`tetraSlots`、`textures` 或 `allItems: true`。`priority` 越大越优先；同优先级按配置顺序和选择器具体程度决定。修改后执行 `/palettetint reload` 或重新进入世界。

## 给其他模组的接入接口

引入 `palette_tint`（可选依赖）后，可使用 `com.palettetint.api.PaletteTintAPI`：

```java
import com.palettetint.api.PaletteTintAPI;
import com.palettetint.api.TintContext;

// 提供灰度模板（返回资源位置；找不到时返回 null 由后续来源接管）
PaletteTintAPI.registerTemplateProvider(context ->
        new ResourceLocation("mymod", "palette_tint/templates/ruby_blade"));

// 提供材料颜色（0xRRGGBB；返回 null 继续回退）
PaletteTintAPI.registerColorProvider(context ->
        "ruby".equals(context.getMaterialKey()) ? 0xE0115F : null);

// 提供调色规则（返回 null 继续回退）
PaletteTintAPI.registerRuleProvider(context ->
        "ruby".equals(context.getMaterialKey()) ? PaletteTintAPI.getPresetRule("gem") : null);

// 注册代码侧模板处理器；输入是原始 ARGB 模板，返回值应为灰度 ARGB
PaletteTintAPI.registerTemplateProcessor("mymod/ruby_mask", (image, context, source) -> {
    int[] pixels = image.pixels.clone();
    // 自定义像素转换；也可返回新的 TemplateImage(width, height, pixels)
    return new com.palettetint.render.TemplateImage(image.width, image.height, pixels);
});

// 按物品、部件、来源动态选择 template_processing.json 或代码注册的处理器 id
PaletteTintAPI.registerTemplateProcessorResolver((context, source) ->
        "ruby".equals(context.getMaterialKey()) ? "mymod/ruby_mask" : null);

// 需要分析原始贴图像素时，使用图片感知 Resolver；返回 null 继续后续选择
PaletteTintAPI.registerTemplateImageProcessorResolver((image, context, source) ->
        "derived".equals(source) ? "luminance_normalized" : null);
```

- Provider 按注册顺序查询；返回 `null` 会继续走后续 Provider 与内置回退链；Provider 抛出运行时异常时会被跳过。
- 提供对应的 `unregisterTemplateProvider` / `unregisterColorProvider` / `unregisterRuleProvider` 以注销。
- 可通过 `PaletteTintAPI.getPresetRule(String id)` 获取内置、数据包或配置规则，通过 `PaletteTintAPI.getAllRules()` 查看全部规则。
- `TintContext` 可读取：`getStack()`、`getItemId()`、`getPartId()`、`getSlot()`、`getMaterialKey()`、`getMaterialCategory()`、`getOriginalTexture()`、`getMaterialTextureLocation()`、`getTextureType()`、`getOriginalTint()`、`getMaterialTextureTint()`、`getMaterialGlyphTint()`。
- 公开查询方法 `PaletteTintAPI.findTemplate(context)`、`findColor(context)`、`findRule(context)` 可供其他模组复用本模组的解析结果。
- 模板预处理接口包括 `registerTemplateProcessor`、`unregisterTemplateProcessor`、`registerTemplateProcessorResolver`、`unregisterTemplateProcessorResolver`、`registerTemplateImageProcessorResolver`、`unregisterTemplateImageProcessorResolver` 和 `getTemplateProcessorIds()`。

> 1.2.8 修正普通物品读取原版 `ItemColors` 时的反射链（`Minecraft -> ItemRenderer -> ItemColors`），并收敛 `skin`、`scale` 两条内置规则的高光：将 `valueRange.reference` 调整为 1.0，最后两层分别改为 `0.800/0.88` 与 `0.860/0.80`（数值为 value/saturation），避免浅色和鳞片高光区域过曝。1.2.4 模板预处理新增 `auto` 原图保守自动选择和图片感知 `TemplateImageProcessorResolver`；外部 Resolver 与配置手动 assignments/defaults 优先于自动判断，旧配置中显式指定的处理器保持不变。1.2.3 统一渲染解析顺序为接管范围、颜色、质感规则、灰度模板；普通物品不再在模型包装阶段提前查询规则绑定，而是在实际烘焙时按该顺序短路判断。1.2.2 取消普通物品的自动 PaletteRule 匹配兜底：普通物品只接受 `RuleProvider` 或物品绑定规则 ID；Tetra 物品的绑定、自动匹配与 `metal` 回退保持不变。1.2.1 调整普通物品取色门槛：优先使用 `ColorProvider`，其次读取原版 `ItemColors` tint；两者都没有时不改写普通物品模型，并按 tint 颜色分组。1.2.0 新增 `template_processing.json` 预处理预设、按来源/物品/Tetra 部件分配处理器、代码侧 `TemplateProcessor` 与动态 Resolver；`derived` 反推来源也使用同一流水线。1.1.0 已开放物品 NBT 规则读写、动态物品规则解析器、物品绑定、程序化接管规则、运行时 PaletteRule 注册、内存模板图片 Provider 与统一缓存刷新接口。Java 根包为 `com.palettetint`，不保留旧 `com.tetratint` 包兼容层。

## 从源码构建

### 环境要求

- Windows + PowerShell 7
- JDK 17（`javac` / `jar`）
- 本地已安装 Forge 1.20.1-47.4.32 的库文件
- 本地已有 `tetra-1.20.1-6.17.1.jar` 与 `mutil-1.20.1-6.3.0.jar`

### 构建步骤

1. 按自己的环境修改 `build.ps1` 顶部的 `$lib`、`$modsDir`、`$javac`、`$jarExe` 路径。
2. 在项目根目录运行：

```powershell
pwsh ./build.ps1
```

3. 产物输出到 `build/palette_tint-1.20.1-1.2.8.jar`。
4. 将产物复制到整合包的 `mods` 目录即可。

当前 `build.ps1` 中的路径默认指向作者本机环境，仅供构建参考；如果你使用标准 Forge MDK/Gradle 工程，也可以把 `src/` 与 `resources/` 接入自己的构建流程（编译目标为 Java 17）。

## 仓库结构

```text
palette_tint/
├─ build.ps1                  # 轻量 javac + jar 构建脚本
├─ README.md
├─ LICENSE                    # 保留所有版权 + 免费整合包有限许可
├─ resources/
│  ├─ META-INF/mods.toml      # 模组元数据与依赖
│  ├─ icon.png                # 模组图标
│  ├─ pack.mcmeta
│  ├─ palette_tint.mixins.json
│  └─ assets/palette_tint/rules/# 9 个内置调色规则
└─ src/com/palettetint/
   ├─ TetraTintMod.java       # 模组入口与资源重载
   ├─ TetraTintClient.java    # 客户端事件注册
   ├─ api/                    # 公开 API 与 PaletteRule
   ├─ config/                 # takeover.json 接管范围配置
   ├─ duck/                   # 模型附加数据接口
   ├─ mixin/                  # Tetra 模型构建 Mixin
   └─ render/                 # 模板/颜色/规则解析与动态贴图渲染
```

## 说明与限制

- 修改 `takeover.json` 或调色规则后建议重启游戏以重新加载。
- 本模组只接管命中配置规则的部件层；未被接管的部件保持 Tetra 原版行为。

## 许可证

本项目采用自定义的 **All Rights Reserved + 整合包有限许可**，完整条款见 [LICENSE](LICENSE)。

- 项目的全部版权归作者 `baimor` 所有；除 [LICENSE](LICENSE) 明确授予的有限许可外，所有权利保留。
- 允许：从官方 CurseForge 项目页或官方 GitHub 仓库/Releases 页面直接取得**未修改的模组 jar**，放入**免费整合包**并发布该整合包，无需另行申请授权。
- 条件：不得修改、反编译或重新打包模组；整合包需保留作者署名 `baimor` 与官方项目链接，注明许可条款，且不得暗示作者为整合包背书。
- 禁止：单独分发模组 jar、上传到其他网站或模组仓库、收费或付费墙分发整合包、将模组源码或素材用于其他作品。
- 本许可仅适用于当前版本；此前已按 MIT 许可发布的旧版本仍按其原许可分发。