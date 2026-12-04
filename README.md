# Carpet (NeoForge)

This is a **NeoForge port of [Fabric Carpet](https://www.curseforge.com/minecraft/mc-mods/carpet)**. Carpet is a
technical Minecraft mod that adds configurable vanilla tweaks, debugging tools, loggers and optional JavaScript
scripting.

## Features

These features port directly from Fabric Carpet and retain same. You can see the Fabric Carpet's wiki.

- **Carpet rules** — change vanilla behavior with `/carpet`, from redstone and pistons to spawning, TNT, mobs and
  performance-related tweaks.
- **JavaScript** — build tools, event handlers and custom commands with `/script` and Rhino.
- **Loggers and HUD** — inspect TPS, mob spawning, hopper counters, chunk loading and more with `/log`.
- **Technical tools** — `/counter`, `/spawn`, `/track`, `/draw`, `/info`, `/distance`, `/perimeterinfo` and `/profile`.
- **Multiplayer aware** — rules are synced to Carpet clients, and most messages follow the language of the player
  receiving them.

The following are new features added by this fork:

### Auto Language

Carpet messages follow each player's Minecraft language. The console and command locks use the `language` Carpet rule
(default `en_us`). Server I18n API is bundled, so no separate language mod is needed.

### JavaScript scripting

This fork remove Scarpet scripting language and add JavaScript scripting engines as replacement.

**This feature requires [Rhino](https://www.curseforge.com/minecraft/mc-mods/rhino). If Rhino doesn't install, other
features still available.**

- `/script run mc.entities.player('all').length` evaluates JavaScript directly.
- Put app files in `<world>/scripts/<name>.js` and load them with `/script load <name>`. Append `global` for a shared
  instance. Apps can also set `scope: "global"` in `__config()`.
- `/script in <name> invoke <function> <arguments>` passes comma-separated arguments to an app function. Players with
  `commandScriptACE` can pass JavaScript expressions, including `undefined` to use a parameter's default. Other players
  with access to `/script` can pass JSON values such as `42, "hello", {"enabled":true}`. `/script unload <name>` removes
  the app's commands, events and scheduled calls.
- Libraries in `<world>/scripts/<name>.lib.js` are accessed through `require("<name>")`. A library can expose functions
  or other values through `module.exports`.
- Set `scriptsAppStore` to `<owner>/<repo>/contents/<path>` to enable `/script download` for a JavaScript app
  repository.

For more info, see: https://docs.iafenvoy.com/docs/mod/carpet-neoforge/javascript

### Data pack tags for rules

Add members to these tags in `data/carpet/tags/block/` or `data/carpet/tags/item/`. Tags are read when the rule runs, so
`/reload` picks up changes.

For more info, see: https://docs.iafenvoy.com/docs/mod/carpet-neoforge/rule-tags

## Current limitations

- The `/player` fake-player command is present, but has not been fully validated on NeoForge. Use it with caution on
  production servers.
- Client-side visual features such as HUD overlays and `/draw` have not been exhaustively tested in every setup.

## License and credits

- Original Carpet: **gnembon and contributors** — MIT license.
- NeoForge port: **IAFEnvoy** — **AGPL-3.0**.
- Bundled Server I18n API: **IAFEnvoy** — LGPL-3.0.

See `LICENSE`, `LICENSE-CARPET-MIT` and `THIRD_PARTY_NOTICES.md` in GitHub repo for details.

Carpet is not affiliated with Mojang Studios or Microsoft.
