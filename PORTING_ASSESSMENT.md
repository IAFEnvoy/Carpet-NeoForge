# Carpet → NeoForge 26.1.2 移植报告

本文记录初次移植时的验证基线。当前 GameTest 覆盖见 [已知限制](KNOWN_LIMITATIONS.md#验证基线)。

## 结果

| 项目 | 状态 |
|---|---|
| 源码迁移 | 完成：421 个 Java 文件、资源、Mixin 配置、Access Transformer |
| 构建 | `gradlew --offline build` 成功，产物 `build/libs/carpet-1.0.0.jar` |
| GameTest | **30/30 通过**（29 个 carpet 用例 + 1 个 vanilla `always_pass`） |
| 服务端启动 | `runServer` 启动到 `Done`，182 个 Mixin 配置全部应用 |
| 专服翻译 | RCON 执行 `/carpet allowSpawningOfflinePlayers` 返回中文名称/描述/分类/当前值/选项；`/reload` 后仍正常；`/stop` 优雅退出 |
| 客户端启动 | `runClient` 可启动，client Mixin 正常应用（渲染未做人工验证） |
| 假人 | 按你的要求暂缓；源码保留、命令仍注册，但未测试 |

GameTest 最终输出：

```text
========= 30 GAME TESTS COMPLETE IN 772.0 ms ======================
All 30 required tests passed :)
```

## 主要改动

### 1. 构建与元数据

- [`gradle.properties`](gradle.properties)：`mod_license=AGPL-3.0`；`neo_version` 固定为 `26.1.2.129`（本机无法访问 `maven.neoforged.net`，缓存中只有 .129；`.130` 解析不到）。`mod_version=1.0.0` 未动。
- [`build.gradle`](build.gradle)：移除 spike 用的 `-Xmaxerrs`；jar 内打包 AGPL `LICENSE`，并保留上游 MIT `LICENSE_carpet`。
- [`neoforge.mods.toml`](src/main/templates/META-INF/neoforge.mods.toml)：`[[mixins]]`、`[[accessTransformers]]`、AGPL-3.0 license、图标、描述、`authors=IAFEnvoy` / `credits=gnembon and contributors`。
- [`carpet.mixins.json`](src/main/resources/carpet.mixins.json)：`compatibilityLevel` 改为 `JAVA_25`；移除 3 个失效网络 Mixin 和 1 个失效活塞 Mixin。
- Access Widener → [`META-INF/accesstransformer.cfg`](src/main/resources/META-INF/accesstransformer.cfg)（12 条）。

### 2. Fabric API 替换

只涉及 7 个文件：

- `CarpetSettings`：`FabricLoader` 版本 → `ModList` / `SharedConstants`；版本初始化改为延迟到 `onGameStarted()`，避免 `Bootstrap` 阶段 `ModList.get()` 为 null。
- `CarpetServer`：`FabricLoader.isDevelopmentEnvironment()` → `!FMLEnvironment.isProduction()`。
- `SettingsManager`：`EnvType` / `getConfigDir()` → `Dist` / `FMLPaths.CONFIGDIR`。
- `script/external/Carpet`、`Vanilla`：同上；新增 [`ModVersionPredicate`](src/main/java/carpet/utils/ModVersionPredicate.java) 替代 Fabric `VersionPredicate`。
- `CarpetRulePrinter`：改为普通类，从 `FMLLoader.getProgramArgs()` 读取启动参数。
- `FabricAPIHooks`：上游本来整文件注释，未改动。

### 3. 入口与网络

- [`CarpetNeoForge`](src/main/java/com/iafenvoy/carpet/CarpetNeoForge.java)：调用 `CarpetServer.onGameStarted()`、`CarpetRulePrinter.run()`，注册 payload 与 GameTest。
- [`CarpetNetwork`](src/main/java/carpet/network/CarpetNetwork.java)：用 `RegisterPayloadHandlersEvent` + `PayloadRegistrar.playBidirectional(...).optional()` 注册 `carpet:hello`。
- [`CarpetClientNetwork`](src/main/java/carpet/network/CarpetClientNetwork.java)：客户端 handler 通过 `RegisterClientPayloadHandlersEvent` 注册。
- `ServerNetworkHandler` / `ClientNetworkHandler`：改用 `PacketDistributor.sendToPlayer` / `ClientPacketDistributor.sendToServer`，发送前检查 `hasChannel`。
- 删除 `CustomPacketPayload_networkStuffMixin`、`ServerGamePacketListenerimpl_connectionMixin`、`ServerGamePacketListenerImplMixin`；`ClientPacketListener_customPacketsMixin` 只保留登录钩子。

### 4. 运行时 Mixin 修复（NeoForge 26.1.2 重写了这些方法体）

| Mixin | 问题 | 修复 |
|---|---|---|
| `Level_fillUpdatesMixin` | 常量 16 已不在 `setBlock` 中 | 改为 `@ModifyVariable` 修改 updateFlags |
| `Explosion_scarpetEventMixin` | `hurtEntities()` 无参重载不再被调用 | 指向 `hurtEntities(List)` |
| `Explosion_optimizedTntMixin` | 同上，`@Redirect` 匹配不到重载 | 指定 `hurtEntities(Ljava/util/List;)V` |
| `ServerPlayerGameMode_scarpetEventsMixin` | NeoForge 重写 `destroyBlock`，`removeBlock` 目标消失 | 改为 `destroyBlock` HEAD 注入 |
| `ServerGamePacketListenerImpl_scarpetEventsMixin` | `getItemInHand` 交换手目标消失 | 在 `handlePlayerAction` HEAD 按 Action 判断 |
| `PersistentEntitySectionManager_scarpetMixin` | NeoForge 拆出 `addEntityWithoutEvent` | 注入改到 `addEntityWithoutEvent` |
| `ItemStack_stackableShulkerBoxesMixin` | `ItemInstance` 默认方法不覆盖 `ItemStack` 实现 | 目标改为 `ItemStack`（class mixin） |
| `PistonStructureResolver_customStickyMixin` | `canStickToEachOther` 在 26.1 被移除 | 删除该 Mixin；在 `ChainBlock` / `ChestBlock` 中提供 `isStickyBlock` |
| `CustomPacketPayload_networkStuffMixin` | `codec` 变 4 参数且 NeoForge 走通道协商 | 删除，改用 NeoForge payload 注册 |

### 5. GameTest

MC 26.1 移除了 `@GameTestHolder` / `@GameTest` 注解，改为数据驱动 `GameTestInstance`。本移植使用：

- [`CarpetGameTests`](src/main/java/carpet/CarpetGameTests.java)：通过 `RegisterGameTestsEvent` 注册 `carpet:default` 环境和 29 个测试实例；
- 自定义 `CarpetTestInstance`（`GameTestInstance` 子类）；
- `carpet:empty_9x5x9` / `carpet:empty_5x3x5` 结构 NBT（[`data/carpet/structure`](src/main/resources/data/carpet/structure)）；
- 只在 `ServerModLoader.isGameTestServer()` 时注册，避免普通世界把测试实例同步到客户端（修复了 dev 客户端进世界时的 `test_instance` 序列化错误）。

测试覆盖：

- 设置系统：规则加载、已知规则、默认值、全部规则字段合法、布尔/数值修改、非法值、命令路径、规则观察者。
- 命令：`/carpet`、`/script`、`/log`、`/counter`、`/spawn`、`/draw`、`/info`、`/distance`、`/perimeterinfo`、`/profile`、`/track`。
- 翻译：Server I18n 数据加载、控制台回退语言、假人玩家的 `zh_cn` 语言解析。
- Scarpet：算术、函数（`max`）、字符串、列表、布尔、错误。
- 规则行为：可堆叠潜影盒、活塞推动方块/方块实体、活塞推动上限、优化的 TNT。
- 网络：`CarpetPayload` 编解码往返、payload id。
- 其他：扩展注册、LoggerRegistry、日志数量。

### 6. 语言系统替换为 Server I18n API

- [`build.gradle`](build.gradle)：新增 `cursemaven` 仓库、
  `implementation "curse.maven:server-i18n-api-1278793:8328775"`，并用同一坐标的
  `jarJar` 配置把 Server I18n API 以 Jar-in-Jar 嵌入 Carpet jar；
- [`neoforge.mods.toml`](src/main/templates/META-INF/neoforge.mods.toml)：仍声明
  `server_i18n_api` 为 `SERVER` 侧必需依赖（版本 `[1.5,)`），由嵌入副本满足；
  客户端不需要单独安装；
- 语言文件从 `assets/carpet/lang` 移到
  [`data/carpet/lang`](src/main/resources/data/carpet/lang)（Server I18n 只读取
  `data/<namespace>/lang`）；
- [`Translations`](src/main/java/carpet/utils/Translations.java)：不再维护全局
  `translationMap`，改为按消息接收者的 `ClientInformation.language()` 调用
  `ServerI18nReloader.translate`；控制台/命令方块回退到 `carpet language` 规则；
  扩展的 `canHasTranslations` 仍以覆盖层形式合并，`/reload` 时清缓存；
- [`RuleHelper`](src/main/java/carpet/api/settings/RuleHelper.java) 新增
  `translatedName/Description/Category(..., CommandSourceStack)` 重载；
  [`ParsedRule`](src/main/java/carpet/settings/ParsedRule.java) 的
  `extraInfo(source)` 按玩家语言生成；
  [`SettingsManager`](src/main/java/carpet/api/settings/SettingsManager.java)
  的所有规则列表/详情/提示文本都传入 `source`；
- `en_us.json` 只包含 31 个命令/分类键，规则描述仍由旧 `@Rule(desc=...)` 的英文
  回退提供；其他语言文件包含更多规则翻译。

## 已知限制 / 未验证

1. **假人**：`carpet/patches` 与 `/player` 命令仍保留，但按要求未测试；如要启用需单独验证 NeoForge 的 `PlayerList` / 连接补丁。
2. **网络端到端**：只测了 payload codec；未做 NeoForge 客户端 ↔ 服务端的实际握手（单机/专服）。
3. **客户端**：`runClient` 可启动且 client Mixin 应用，但 HUD、`/draw`、形状渲染未人工验证。
4. **customSticky 语义**：`PistonStructureResolver_customStickyMixin` 删除后，链/箱子的“按邻居方向粘连”语义退化为普通的 `isStickyBlock`，`chainStone` 的精细行为不再完全等价。
5. **`CarpetRulePrinter`**：`--carpetDumpRules` 路径未实际运行验证。
6. **NeoForge 版本**：`.129` 是当前离线环境唯一可解析版本；网络恢复后可改回 `.130` 重新验证。
7. `neoforge.enabledGameTestNamespaces` 在 26.1.2 中已无实际读取方；`runGameTestServer` 靠 `ServerModLoader.isGameTestServer()` 触发，模板里的这个 property 可以忽略。
8. **翻译依赖**：`server_i18n_api` 已通过 Jar-in-Jar 嵌入，无需额外安装；不要再单独安装同名 jar，否则 FML 会看到两份同 ID mod。若嵌入副本被剥离，[`ServerI18nBridge`](src/main/java/carpet/utils/ServerI18nBridge.java) 会捕获 `LinkageError` 并回退到内置 `en_us`。玩家语言取自 `ClientInformation.language()`，未验证真实客户端切换语言后的热更新（`updateOptions` 路径已由假玩家测试覆盖）。第三方扩展只能用 `canHasTranslations` 提供语言数据，不能直接向 Server I18n 注册语言文件。

## 复现

```text
gradlew --offline build
gradlew --offline runGameTestServer
```

产物：`build/libs/carpet-1.0.0.jar`（约 1.5 MB，含 Mixin、AT、assets、scripts、测试结构）。
首次解析 `server-i18n-api` 需要访问 `https://cursemaven.com`；依赖进入 Gradle 缓存后可以离线构建。
