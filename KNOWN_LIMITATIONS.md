# Carpet (NeoForge) 已知限制

> 对应版本：Minecraft 26.1.2 / NeoForge 26.1.2.129 / Carpet `1.0-beta.1`
> 本文件记录当前移植**已验证**的范围、**未验证**的部分，以及会导致行为不等价或发布风险的点。

## 验证基线

| 检查 | 结果 |
|---|---|
| `gradlew --offline build` | 成功，产物 `build/libs/carpet-1.0-beta.1.jar` |
| `gradlew --offline runServer` | 启动到 `Done`，服务端 Mixin 应用 |
| `gradlew --offline runClient` | 客户端启动、进入世界，`/carpet` 规则查询/修改可用 |
| `gradlew --offline runGameTestServer` | **147/147 通过**（146 个 Carpet 用例 + 1 个 vanilla `always_pass`） |

GameTest 覆盖的是代表性路径，不是全部规则/全部功能。未列出的功能默认视为“未验证”。

---

## L1. 假人系统

涉及文件：

- [`EntityPlayerMPFake.java`](src/main/java/carpet/patches/EntityPlayerMPFake.java)
- [`FakeClientConnection.java`](src/main/java/carpet/patches/FakeClientConnection.java)
- [`NetHandlerPlayServerFake.java`](src/main/java/carpet/patches/NetHandlerPlayServerFake.java)
- [`PlayerCommand.java`](src/main/java/carpet/commands/PlayerCommand.java)
- 相关 Mixin：`PlayerList_fakePlayersMixin`、`Player_fakePlayersMixin`、`TickRateManager_fakePlayersMixin`、`ServerGamePacketListenerImpl_scarpetEventsMixin` 等

GameTest 通过真实的 `/player` 命令验证了生成位置、拒绝重复生成、转向、退出、重新生成和背包恢复。在线账号认证、`shadow`、跨维度传送以及 tick 冻结仍待验证。

---

## L2. 网络只验证了 codec，没有端到端握手

**状态：部分验证。**

- [`CarpetNetwork.java`](src/main/java/carpet/network/CarpetNetwork.java) 使用 NeoForge 的 `RegisterPayloadHandlersEvent` + `PayloadRegistrar.playBidirectional(...).optional()` 注册 `carpet:hello`；
- [`ServerNetworkHandler.java`](src/main/java/carpet/network/ServerNetworkHandler.java) 发送前检查 `player.connection.hasChannel(...)`；
- GameTest 只覆盖 `CarpetPayload` 的编解码往返和 payload id；
- **没有**实际跑“NeoForge 客户端 → NeoForge 专服”的握手、规则同步、`/carpet` 客户端命令回传；
- **没有**验证 vanilla 客户端进 Carpet 服、Carpet 客户端进 vanilla 服的行为；
- `.optional()` 只保证通道协商不强制，具体发送/接收行为需要在真实多人环境确认。

建议：补一个集成测试或手动跑四种组合（NeoForge/vanilla × 客户端/专服）。

---

## L3. 客户端只验证了启动和命令，没有渲染验收

**状态：部分验证。**

- `runClient` 成功进入世界，client Mixin 应用日志正常；
- `/carpet creativeFlySpeed` 的查询/修改命令在客户端聊天栏正常返回；
- 以下未做人工视觉验证：
  - HUD（`/log tps`、`/log counter` 等）
  - `/draw` 形状渲染
  - `ShapesRenderer`
  - 活塞/方块实体渲染相关 client Mixin
  - 雾效、tab 列表等

建议：进游戏逐项看 HUD、`/draw`、`/log`，并检查客户端日志是否有 Mixin/渲染异常。

---

## L4. `customSticky` 语义被简化

**状态：不等价。**

原 Fabric 版通过 [`PistonStructureResolver_customStickyMixin`](src/main/java/carpet/mixins/PistonStructureResolver_customStickyMixin.java)（已删除）在活塞解析器内部按位置/方向判断 `isStickyToNeighbor`。MC 26.1 的 `PistonStructureResolver` 改为：

- `BlockState.isStickyBlock()`
- `BlockState.canStickTo(BlockState)`

当前处理：

- 删除原 Mixin；
- [`ChainBlock_customStickyMixin.java`](src/main/java/carpet/mixins/ChainBlock_customStickyMixin.java) 和 [`ChestBlock_customStickyMixin.java`](src/main/java/carpet/mixins/ChestBlock_customStickyMixin.java) 只增加 `isStickyBlock`；
- [`BlockPistonBehaviourInterface`](src/main/java/carpet/fakes/BlockPistonBehaviourInterface.java) 的 `isStickyToNeighbor` 目前没有调用方。

影响：

- 箱子/链子会作为“整体可粘”参与活塞逻辑；
- `chainStone` 的“沿轴吸附”“只吸 end rod / 可支撑面”等精细行为不再等价；
- 相邻方向判断可能比 Fabric 版更宽。

建议：后续若要完全还原，需要在 `PistonStructureResolver` 的 `addBlockLine` / `addBranchingBlocks` 里重新捕获位置并回调 `isStickyToNeighbor`。

---

## L5. `CarpetRulePrinter` 的 CLI

已通过 NeoForge 的 GameTest 启动入口导出 83 条规则，并比较迁移前后的导出文件。规则名称、默认值、说明和选项的导出内容逐字节一致。

[`CarpetRulePrinter.java`](src/main/java/carpet/utils/CarpetRulePrinter.java) 处理 `--carpetDumpRules`、`--dumpPath` 和 `--dumpFilter`。

---

## L6. 只能固定 NeoForge 26.1.2.129

**状态：环境限制。**

- 本机无法访问 `maven.neoforged.net`（CDN 超时），`repo1.maven.org` 也没有 `net.neoforged:neoforge`；
- `gradle.properties` 只能使用本地缓存中的 `26.1.2.129`；
- 模板原值 `26.1.2.130` 当前无法解析；

影响：无法验证 `.130` 的补丁差异；如果 CI 有网络，建议改回 `.130` 并重新跑构建 + GameTest。

---

## L7. GameTest 只在 `gameTestServer` 注册

**状态：有意为之。**

[`CarpetGameTests.java`](src/main/java/carpet/CarpetGameTests.java) 里：

```java
if (!ServerModLoader.isGameTestServer()) {
    return;
}
```

原因：

- 测试实例进入 `Registries.TEST_INSTANCE`，这是会被同步的 registry；
- 自定义 `CarpetTestInstance` 没有注册对应的 `TEST_INSTANCE_TYPE` codec；
- 在普通客户端/集成服里注册会触发：
  `Failed to serialize ... Unregistered holder ... test_instance_type`
- 该问题已实际出现并修复。

影响：

- `runServer` / `runClient` 不会注册 Carpet 测试；
- 只有 `runGameTestServer` 会跑完整套件；
- 如果以后想在普通 dev server 里启用测试，需要先注册一个 `TEST_INSTANCE_TYPE` 的 `MapCodec`。

---

## L8. GameTest 规则覆盖

当前注册的 **83 条 `/carpet` 规则**各有一个 `carpet:rules/<小写规则名>` 用例。用例通过命令查询和设置规则，检查建议值、适用的非法值及边界、默认值恢复。已接入的 Carpet 命令还会检查操作员和普通玩家的权限，客户端类规则会检查本地命令写入。

玩法用例覆盖潜影盒、活塞推力及方块实体搬运、链条粘连、红石粉及铁轨、流体和方块生成、珊瑚施肥、守卫者转换、方块交互距离、TNT、爆炸掉经验等路径。

```powershell
.\gradlew.bat --offline build runGameTestServer
.\gradlew.bat --offline runGameTestServer '--args=net.neoforged.fml.startup.GameTestServer --tests carpet:rules/*'
```

仍需在对应环境验证客户端渲染和飞行手感、实际专服的视距与模拟距离、多人移动包和账号验证，以及真实结构内的生物生成。`commandTick` 有设置用例，当前代码尚未把该规则接入原版 `/tick`。

---

## L9. `/player` 与 `commandPlayer` 暴露给玩家

**状态：与 L1 关联。**

`commandPlayer` 默认值为 `ops`。生命周期 GameTest 从服务端命令源执行，普通玩家的权限行为仍待验证。

---

## L10. `neoforge.enabledGameTestNamespaces` 已失效

**状态：无害，但模板残留。**

NeoForge 26.1.2 / MC 26.1.2 源码中没有读取 `neoforge.enabledGameTestNamespaces` 的地方；`build.gradle` 的 `gameTestServer` run 仍设置该 system property，但实际触发条件是 `ServerModLoader.isGameTestServer()`。

默认的 `runGameTestServer` 会跑所有注册的 `TEST_INSTANCE`（包括 vanilla 的 `always_pass`）。

建议：可删除该 property，避免误解。

---

## L11. 翻译依赖 Server I18n API，且语言数据有覆盖缺口

**状态：已接入，部分验证。**

现状：

- [`build.gradle`](build.gradle) 引入 `curse.maven:server-i18n-api-1278793:8328775`，并用 `jarJar` 配置把它嵌入 Carpet jar（`META-INF/jarjar`）；
- [`neoforge.mods.toml`](src/main/templates/META-INF/neoforge.mods.toml) 将 `server_i18n_api` 声明为 `side="SERVER"` 的必需依赖，由嵌入副本满足；**服务端/客户端都不需要单独安装**，但也不要再装同名独立 jar，否则会重复 mod ID；
- 若嵌入副本被剥离，[`ServerI18nBridge`](src/main/java/carpet/utils/ServerI18nBridge.java) 会捕获 `LinkageError` 并回退到内置 `en_us`；
- 语言文件在 [`data/carpet/lang`](src/main/resources/data/carpet/lang)，玩家消息按 `ClientInformation.language()` 取语言；
- 控制台、命令方块等非玩家来源回退到 `carpet language` 规则（默认 `en_us`）；
- 扩展的 `canHasTranslations` 仍作为覆盖层合并，`/reload` 时清缓存。

已验证：

- 专服用 RCON 执行 `/carpet language zh_cn` 后，控制台输出完整中文（名称、描述、分类、当前值、选项）；
- `/reload` 后翻译仍正常，说明 `ServerI18nReloader` 的服务器资源重载路径可用；
- 专服 `/stop` 优雅退出，RCON 监听正常关闭。

未验证/限制：

- 没有真实客户端连专服后的玩家语言测试；`translations_player_language` 只覆盖了 `ServerPlayer.updateOptions` 后重新查询；
- `en_us.json` 包含全部内置规则的英文说明。有翻译缺口时回退到英文资源。
- 第三方扩展通过 `canHasTranslations` 提供翻译，规则键使用 `<manager>.rule.<rule>.*`，分类键使用 `<manager>.category.<category>`。
- 依赖版本固定为 CurseForge file `8328775`（1.5.2），升级需重新验证 `ServerI18nReloader.translate` 的返回约定。

建议：发布前用真实客户端（中文/英文各一个）进服执行 `/carpet`、`/carpet <rule>`，确认消息语言跟随客户端。

---

## 总结：发布前建议至少完成

1. 验证在线账号、`/player shadow` 和跨维度传送；
2. 做一次真实多人网络验证（NeoForge 客户端 ↔ 专服、vanilla 客户端进服）；
3. 人工检查客户端 HUD、`/draw`、`/log`；
4. 若需要 `chainStone` 完整语义，恢复位置相关的 `isStickyToNeighbor` 回调；
5. 有网络后改用 NeoForge `26.1.2.130` 重新构建并跑 GameTest。
