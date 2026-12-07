# KDR War (Fabric, Minecraft 26.3)

Tracks kills, deaths, KDR and streaks of **your own clan** during clan wars. Everything in the mod is in English.

## Install / build
1. Generate a fresh project at https://fabricmc.net/develop/template (Minecraft 26.3, mod id `kdrwar`,
   keep "Split client and common sources" ON).
2. Delete the example mod's classes and resources, then copy this folder's `src/` into the generated project
   (merge `fabric.mod.json`; keep the template's own `build.gradle`/`gradle.properties`).
3. `./gradlew build` -> `build/libs/<name>.jar` goes into your mods folder (also works in Lunar Client's Fabric profile).

## First-time setup in game
1. `/kdr clan set Absolut`
2. `/kdr clan import`  (opens the guild GUIs by itself and reads every page of members)
3. Press **K** -> **Start War** when the war begins. **End War** stops counting, **Reset War** clears everything.

## What counts
* Only while a war is running (it never starts by itself, also not after a restart or joining a server).
* Your clan member kills someone who is not in your clan -> kill. Your member dies to someone else -> death.
* Friendly fire is logged in the history but not counted.
* Death messages are read from server (system) messages only and the whole line must match a template,
  so players can't fake kills by typing a line in chat.

## Commands
`/kdr` open the screen | `/kdr status` | `/kdr war start|end|reset`
`/kdr clan set <name>` | `clan import` | `clan list` | `clan add <nick>` | `clan remove <nick>`
`/kdr template add <regex>` (needs `(?<killer>..)` and `(?<victim>..)`) | `template list` | `template remove <n>`
`/kdr hud on|off` | `hud pos <x> <y>` | `/kdr minkills <n>` (for the Best KDR list)
`/kdr debug on|off` echoes raw server messages (also saved to `config/kdrwar-debug.log`) and dumps GUI slots during import.

Data is saved in `config/kdrwar.json`.
