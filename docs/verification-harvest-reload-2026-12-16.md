# VD 0.1.1 收割、预览、作物重载与 NMS 复用验证

2026-12-16，在 `main` 基线 `340f5c6ea24f820f028888043e2bfac30718d5ad` 上验证本地修改。本文用 SHA-256 区分基线、中间对照与交付包。

## 源码检查与行为变化

| 范围 | 原因与处理 | 回归入口 |
| --- | --- | --- |
| [村民行为](../nms-common/src/main/java/com/huidu/villagersdelight/nms/VillagerFarmBehavior.java) | 旧版先发掉落，原目标被更换后也可能破坏新作物。现在验证事件前的成熟状态和作物定义，移除后再读世界，确认后才交付、播放粒子和重置水稻下半株。村民 PICK 仍调用 CE 右键。 | 重放同一坐标和旧状态，先测空气，再测年龄 0 的替换株 |
| [移除检查](../core/src/main/java/com/huidu/villagersdelight/core/CeBlockAccess.java) 与 [掉落结算](../core/src/main/java/com/huidu/villagersdelight/core/CeHarvest.java) | CE 可能仅确认目标属于自定义方块。要求旧状态仍匹配、CE 接受移除、原位置无 CE 状态且为空气或液体。先计算掉落，暂存物品与经验，确认移除再结算。破坏函数此时使用保存的原状态，实时读取世界的函数可能看到空位。 | [VillagersDelightApiCheck](../core/src/test/java/com/huidu/villagersdelight/core/VillagersDelightApiCheck.java) 覆盖 8 种回执组合与短路，还验证 7、3 两笔经验延后释放 |
| [公开 API](../core/src/main/java/com/huidu/villagersdelight/api/VillagersDelightApi.java) 与 `CropHandle` | `harvestPreview` 原先委托给真实收割。现在只对成熟目标采样掉落表，不触发破坏函数、经验、复种或重置。随机预览可变化，只有事件产物的作物可返回空样本，禁止把样本发给玩家。需要实际取走物品的旧调用方应改用 `harvest(block, false)`。 | 两个 API 入口连续预览，比较 CE 状态、地面物品和经验。再测 `false` 收取与 `true` 生成 |
| [重载](../core/src/main/java/com/huidu/villagersdelight/core/VillagersDelightPlugin.java) 与 [作物索引](../core/src/main/java/com/huidu/villagersdelight/core/CropRegistry.java) | 配置与派生索引通过同一 volatile 引用发布。有启用作物时，在解析前后检查 CE 启动、重载和方块表状态。忙时保留上一版，首次启动等待首份有效快照。每 10 tick 重试，最多 40 次。手动重载取代旧任务，停用取消重试。 | [CropRegistryReloadCheck](../core/src/test/java/com/huidu/villagersdelight/core/CropRegistryReloadCheck.java) 用闩锁在解析中切忙，验证异常、旧快照、重新发布、可选作物缺装、全禁用和清理。已接入 core 与 CI |
| [NMS 共用源码](../nms-common/src/main/java/com/huidu/villagersdelight/nms/) | 四个版本层的 AI 与耕作行为从 8 份文件合并为 2 份。沿用各层 Gradle 源码转换、版本兼容类与对应开发包。1.21 层同步停用和归属检查。 | `checkBehaviorWithdraw` 检查共用源码，launcher 验证各层独立类，26.x 运行原生库存和行为恢复测试 |

### CE 依据

- `CraftEngineBlocks.remove(Block, boolean)` 在 26.9.2 的 `bukkit/.../api/CraftEngineBlocks.java` 第 271–275 行丢弃底层 `removeBlock` 返回值。用 `javap -c` 核对 26.9.1 Bukkit 和所测 26.10-SNAPSHOT，调用后均有 `pop` 再返回真。其他重载和版本需另验。
- 26.9.2 的 `core/.../loot/entry/ExpLootEntryContainer.java` 及 `loot/function/DropExpFunction.java` 从 `POSITION.world()` 调用 `dropExp`。真实掉落表查询可能改变世界。VD 让位置、`WORLD` 参数和掉落上下文共用捕获经验与自然物品掉落的世界代理。CE Wiki `6e1133378d9f62d64e5a31a2ba214c30ce3f9e18` 的 `docs/reference/loot_table.mdx` 用于核对 `exp` 配置。

## 自动化构建

各模块在自身目录使用 `gradlew.bat --offline clean build`，先完成 core 和四层，再合并 launcher。core、1.21 两层、launcher 使用 JDK 21，26.x 使用 JDK 25。所有构建成功。

- core 六项 JavaExec 通过，任务为 `checkApi`、`checkCropRegistryReload`、`checkBehaviorWithdraw`、`checkCraftMirror`、`checkFoodRules`、`checkServerCompatibility`。本地执行，未运行远端 CI。
- `nms-1.21.5`、`nms-1211` 分别编译 1.21.5、1.21.11，两层没有 JUnit 测试。`nms-26` 和 `nms-263` 分别使用 `26.1.2.build.74-stable` 与 `26.3.build.175-stable`，各 3 项 JUnit 通过，失败、错误、跳过均为 0。
- 另在 `nms-1.21.5` 使用 `1.21.9-R0.1-SNAPSHOT` 和 `1.21.10-R0.1-SNAPSHOT`，在 `nms-26` 使用 `26.2.build.135-stable`，分别传 `compileJava -PpaperDevBundle=<版本> --rerun-tasks` 验证成功。已恢复默认开发包并清理构建。未逐版编译 1.21.6–1.21.8。
- 合并包的 `impl215`、`impl1211`、`impl26`、`impl263` 各含一份 `NmsVillagerAi`、`VillagerFarmBehavior` 和 `common/VillagerWorkAtComposter`。前两层 class 主版本 65，后两层 69。

## 隔离服复现步骤

两端均为本地独立新世界，Java 25.0.3，`pickup.use-datapack-tag=false`。测试探针只装在临时服。对 FD 原有作物配置和加经验配置各跑一次。加经验时保留 CE 默认模板，在洋葱掉落表添加一个固定 1 次、`type: exp`、`count: 7` 的池。没有修改部署配置。

1. 在同一区域、同一 tick 内对成熟洋葱依次调用 API 与 handle 预览，比较原 CE 状态，统计附近物品总数和经验球总点数。换成幼株后把旧状态交给两个收割路径。再放成熟株，先收取，再重试。独立验证实际生成物品的数量与返回总数相等。
2. 在耕地放置番茄，预览后实际收取。核对 CE 方块 `farmersdelight:budding_tomatoes[age=0]`。幼苗 ID 没有单独登记在作物清单，`api.age` 会返回 -1。水稻从下半株预览再收取，检查上半移除、下半年龄从 4 回到 3。
3. 通过反射直接调用 `impl26` 的 `breakCeBlock` 和 `harvestFdCrop`，重放已收割状态，再用旧目标测试同坐标的幼株。检查地面物品和经验增量。
4. 在全局调度线程将配置改为禁用洋葱，临时置 CE `isReloading=true` 并派发 `/vd reload`。比较配置及注册表对象身份，释放忙标记，25 tick 后检查自动重试，再恢复原文件和重载。应为 8 → 8 → 7 → 8。

### 对照与局限

基线两服均得到 `preview=true repeat=false same=false`、`pickPreview=true same=false`、`replaced=null age=-1 delta=1`。Folia 的稻米预览同时改动上下株，Paper 首轮稻米布置不可靠，放弃该样本。后续固定地面及上下位置后再测。仅修复移除逻辑的中间包在两个服均得到 `preview=true repeat=true same=true items=2 ground=0 xp=14`，真实收取后累计 `xp=21`。曾漏装 CE 默认模板导致索引为空的测试环境已排除。

真实服验证覆盖同区 API 和 NMS 方法，重载忙标记为注入。未覆盖自然寻路、跨区、客户端、插件取消物品生成、底层移除返回假但 CE 返回真时的真实世界、完整 CE 热重载或其他服务端版本。经验实测使用 `exp` 条目，`drop_exp` 只查源码。捕获范围限于已核对的 CE 调用，第三方扩展可自行操作世界。配置发布只涵盖 VD 解析结果及其索引，不保证语言、数据包、NMS 注入等外部副作用原子化，前后检查也不能识别其间完整结束的另一轮 CE 加载。

隔离服有 CE 默认资源与蛋盒等外观状态冲突、`sugar_cane` 状态组满及野生作物地物警告。参与测试的洋葱、番茄、稻米均成功放置，未对其他资源作兼容结论。

## 实服日志摘录

以下按服分别保留探针字段。`items` 表示返回堆叠数，`quantity` 和地面 `delta` 按物品个数计，`xp` 是附近经验球总点数。两种配置的两台服均正常停止，退出码为 0。

### Paper 26.2-121 a2a42c5

原有作物掉落表

```text
pick=true apiAge=-1 state=farmersdelight:budding_tomatoes[age=0] ceAge=0 ground=0
tall=true drops=1 lowerAge=3 air=true ground=0
spawn=true air=true quantity=4 delta=4 xpChange=0
nms=true air=true drops=5 repeat=false delta=0 xp=0
simulatedBusy kept=true crops=8
retry=true crops=7
restored=8
END done
```

增加经验池

```text
registry=8
preview=true repeat=true same=true items=2 ground=0 xp=0
rejected=true age=0 xpChange=0 dropChange=0
collect=true air=true items=2 ground=0 xp=7 second=false
young=false age=0
pickPreview=true same=true ground=0
pick=true apiAge=-1 state=farmersdelight:budding_tomatoes[age=0] ceAge=0 ground=0
tallPreview=true sameLower=true sameUpper=true ground=0
tall=true drops=1 lowerAge=3 air=true ground=0
spawn=true air=true quantity=2 delta=2 xpChange=7
nms=true air=true drops=2 repeat=false delta=0 xp=7
replaced=false age=0 delta=0 xp=7
nmsRice=true drops=1 lowerAge=3 air=true repeat=false delta=0
simulatedBusy kept=true crops=8
retry=true crops=7
restored=8
END done
```

### Folia 26.2-7 14b7fee

原有作物掉落表

```text
pick=true apiAge=-1 state=farmersdelight:budding_tomatoes[age=0] ceAge=0 ground=0
tall=true drops=1 lowerAge=3 air=true ground=0
spawn=true air=true quantity=3 delta=3 xpChange=0
nms=true air=true drops=4 repeat=false delta=0 xp=0
simulatedBusy kept=true crops=8
retry=true crops=7
restored=8
END done
```

增加经验池

```text
registry=8
preview=true repeat=true same=true items=2 ground=0 xp=0
rejected=true age=0 xpChange=0 dropChange=0
collect=true air=true items=2 ground=0 xp=7 second=false
young=false age=0
pickPreview=true same=true ground=0
pick=true apiAge=-1 state=farmersdelight:budding_tomatoes[age=0] ceAge=0 ground=0
tallPreview=true sameLower=true sameUpper=true ground=0
tall=true drops=1 lowerAge=3 air=true ground=0
spawn=true air=true quantity=2 delta=2 xpChange=7
nms=true air=true drops=4 repeat=false delta=0 xp=7
replaced=false age=0 delta=0 xp=7
nmsRice=true drops=1 lowerAge=3 air=true repeat=false delta=0
simulatedBusy kept=true crops=8
retry=true crops=7
restored=8
END done
```

## 制品 SHA-256

- 交付包 villagersdelight-0.1.1.jar `9ff4fe23d1997cf36e1a020eb5989112c040249b0f50d818c1054859803e0e95`
- 旧包 `d053d04daa81d87c588ac7085a601dd684bf0bf3e3eb5943fa8ce7ca473fdecb`
- 尚未拦截经验的中间对照包 `445f69c58e8eaa957479ec78ca3c50fd6cbc90f05e133b7faed7d75dac0c1c1f`
- CraftEngine 26.10-SNAPSHOT `46ebe45f31f3e3f0965179a85cb1f308d8729f53281d6c64f4ef2af5c23d99f6`
- FarmersDelight 1.0.4 `e9fc29ff72ea77874aba8c115d5bb971165ce19b010699add513310aa1bcd5f5`
- CraftEngine Bukkit 26.9.1 静态核对 `011afd3b1cfcaf5fc4b4af4757843e5479e1be4a9763c1a97bde04dcb1c0795d`
