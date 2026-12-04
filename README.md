# Carpet (NeoForge)

This is a **NeoForge port of [Fabric Carpet](https://www.curseforge.com/minecraft/mc-mods/carpet)**. Carpet is a
technical Minecraft mod that adds configurable vanilla tweaks, debugging tools, loggers and optional JavaScript scripting.

## Features

- **Carpet rules** — change vanilla behavior with `/carpet`, from redstone and pistons to spawning, TNT, mobs and
  performance-related tweaks.
- **JavaScript** — build tools, event handlers and custom commands with `/script` and Rhino.
- **Loggers and HUD** — inspect TPS, mob spawning, hopper counters, chunk loading and more with `/log`.
- **Technical tools** — `/counter`, `/spawn`, `/track`, `/draw`, `/info`, `/distance`, `/perimeterinfo` and `/profile`.
- **Multiplayer aware** — rules are synced to Carpet clients, and most messages follow the language of the player
  receiving them.

## Client is optional

Carpet is designed to be optional on both sides:

- A **vanilla client can join a Carpet server**. Server-side rules and tools still work.
- A **Carpet client can join a server without Carpet**. No Carpet server features are added.
- With Carpet on **both sides**, you also get rule synchronization, HUD output and client-side rendering features.

Other mods on your server may still require their own client-side installation.

## Languages

Carpet messages follow each player's Minecraft language. The console and command locks use the `language` Carpet rule
(default `en_us`).

Included translations:

- English (`en_us`)
- French (`fr_fr`)
- Spanish (Argentina) (`es_ar`)
- Portuguese (Brazil) (`pt_br`)
- Simplified Chinese (`zh_cn`)
- Traditional Chinese (`zh_tw`)

Server I18n API is bundled, so no separate language mod is needed.

## Commands

- `/carpet` — list and change Carpet rules
- `/script` — run and manage JavaScript apps when Rhino is installed
- `/log` — enable loggers and HUD output
- `/counter` — hopper counters
- `/spawn` — spawn tracking
- `/track` — mob AI tracking
- `/draw` — draw shapes in the world
- `/info` — block information
- `/distance` — measure distances
- `/perimeterinfo` — perimeter and spawning information
- `/profile` — profiling tools

## JavaScript scripting

Install the [Rhino mod](https://www.curseforge.com/minecraft/mc-mods/rhino) alongside Carpet in the server or single-player instance to enable `/script`. Carpet rules, loggers and technical commands also work without Rhino.

- `/script run mc.entities.player('all').length` evaluates JavaScript directly.
- Put app files in `<world>/scripts/<name>.js` and load them with `/script load <name>`. Append `global` for a shared instance. Apps can also set `scope: "global"` in `__config()`.
- `/script in <name> invoke <function> <arguments>` passes comma-separated arguments to an app function. Players with `commandScriptACE` can pass JavaScript expressions, including `undefined` to use a parameter's default. Other players with access to `/script` can pass JSON values such as `42, "hello", {"enabled":true}`. `/script unload <name>` removes the app's commands, events and scheduled calls.
- Libraries in `<world>/scripts/<name>.lib.js` are accessed through `require("<name>")`. A library can expose functions or other values through `module.exports`.
- Set `scriptsAppStore` to `<owner>/<repo>/contents/<path>` to enable `/script download` for a JavaScript app repository.

Minecraft API functions retain their names and are grouped under `mc.world`, `mc.entities`, `mc.inventory`, `mc.server`, `mc.tasks`, `mc.scoreboard` and `mc.util`. Most also have flat aliases. Arrays and plain objects cross the API boundary directly. Use `query()` and `modify()` for entity handles and the corresponding block and NBT functions for those handles. For APIs that evaluate code in another context, pass a callback, for example `mc.server.in_dimension("the_nether", () => mc.world.block(0, 64, 0))`.

```js
function __config() {
    return {scope: "global", commands: {hello: "hello"}};
}

function hello() {
    console.log("Hello from Carpet");
    return 1;
}

function __on_player_connects(player) {
    console.log("Joined", String(player));
}
```

Save this as `example.js`, run `/script load example`, then use `/example hello`. You can also register event callbacks with `mc.events.on(name, callback)`. Use JavaScript syntax for control flow, operators and containers. Existing `.sc` and `.scl` scripts need to be rewritten as JavaScript.

Run the GameTest suite with `./gradlew runGameTestServer`. Repeat with `./gradlew -PwithoutRhino runGameTestServer` to exercise the optional-dependency setup.

## Data pack tags for rules

Add members to these tags in `data/carpet/tags/block/` or `data/carpet/tags/item/`. Use `"replace": false` to keep the built-in members. Tags are read when the rule runs, so `/reload` picks up changes.

| Rule | Tag | What the tag controls |
| --- | --- | --- |
| `renewableBlackstone` | `#carpet:renewable_blackstone_catalysts` | Adjacent blocks that let lava form blackstone. Defaults to blue ice. |
| `liquidDamageDisabled` | `#carpet:liquid_damage_disabled_replaceable` | Blocks that fluids may replace with the rule enabled. Defaults to water and lava. Air remains allowed. |
| `updateSuppressionBlock` | `#carpet:update_suppression_rails` | Blocks above the barrier that trigger the rule. They need the standard `powered` property. Defaults to activator rails. |
| `chainStone` | `#carpet:chain_stone_blocks`, `#carpet:chain_stone_connectors` | Chain blocks with the standard `axis` property and connectors with `facing` or `axis`. Defaults to `#minecraft:chains` and end rods. Custom chain classes derived from the vanilla chain class also work. |
| `movableBlockEntities` | `#carpet:immovable_block_entities`, `#carpet:movable_block_entity_push_overrides` | Block entity exclusions and blocks whose push reaction becomes normal. The second tag defaults to grindstones. Moving piston placeholders stay immovable. |
| `movableAmethyst` | `#carpet:movable_amethyst` | Blocks that get a normal push reaction and drop their own item when mined with a Silk Touch pickaxe if the loot table did not already drop it. Defaults to budding amethyst, including subclasses. |
| `flippinCactus`, `rotatorBlock` | `#carpet:cactus_rotators` (item), `#carpet:rotator_hoppers` | Items that activate rotation, and blocks with the hopper `facing` property that players and dispensers can rotate like hoppers. Defaults to cactus and hoppers. |
| `hopperCounters`, `carpets` | `#carpet:hopper_counter/<color>` | Blocks that identify a counter color. Each tag defaults to the matching wool block. Add a block to one color tag. |
| `structureBlockIgnored` | `#carpet:structure_block_ignored` | Blocks ignored when saving a structure. Defaults to structure void. The rule accepts a `#tag` or a single block ID. |

## Current limitations

- The `/player` fake-player command is present, but has not been fully validated on NeoForge. Use it with caution on
  production servers.
- Client-side visual features such as HUD overlays and `/draw` have not been exhaustively tested in every setup.
- This is a port, not an official Carpet release. Please report reproducible issues with the Minecraft/NeoForge versions
  and a log.

## License and credits

- Original Carpet: **gnembon and contributors** — MIT license.
- NeoForge port: **IAFEnvoy** — **AGPL-3.0**.
- Bundled Server I18n API: **IAFEnvoy, teddyxlandlee** — LGPL-3.0.

See `LICENSE`, `LICENSE-CARPET-MIT` and `THIRD_PARTY_NOTICES.md` in GitHub repo for details.

Carpet is not affiliated with Mojang Studios or Microsoft.
