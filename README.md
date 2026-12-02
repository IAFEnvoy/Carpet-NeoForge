# Carpet (NeoForge)

Carpet is a technical Minecraft mod that adds configurable vanilla tweaks, powerful debugging tools, loggers and the
Scarpet scripting language.

This is a **NeoForge port of [Fabric Carpet](https://www.curseforge.com/minecraft/mc-mods/carpet)** for Minecraft **26.1.2**.

## Features

- **Carpet rules** — change vanilla behavior with `/carpet`, from redstone and pistons to spawning, TNT, mobs and
  performance-related tweaks.
- **Scarpet** — a full scripting language for building tools, events and custom behavior with `/script`.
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
- `/script` — run and manage Scarpet scripts
- `/log` — enable loggers and HUD output
- `/counter` — hopper counters
- `/spawn` — spawn tracking
- `/track` — mob AI tracking
- `/draw` — draw shapes in the world
- `/info` — block information
- `/distance` — measure distances
- `/perimeterinfo` — perimeter and spawning information
- `/profile` — profiling tools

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
