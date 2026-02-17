# GamemodeToggleMod

Toggle between Creative and Survival gamemode by pressing **G**.

## How it works

The mod directly manipulates game state for singleplayer compatibility:
1. **Sets player capabilities** (`canInstabuild`, `allowFlying`, `disableDamage`, etc.)
2. **Replaces PlayerController** between `PlayerControllerCreative` and `PlayerControllerSP`

This ensures full compatibility with singleplayer mode where commands don't work the same way.

## Features

- Press **G** to toggle Creative ⇄ Survival
- Works in **singleplayer** mode
- Works with both GLFW (modern) and LWJGL2 (legacy) input
- No toggle when GUI is open (prevents accidental switches)
- Properly shows/hides hearts, changes inventory GUI, enables/disables damage

## Build

```powershell
.\gradlew.bat build
```

The jar will be in `build\libs\GamemodeToggleMod-1.0.0.jar`

## Install

1. Build the jar (see above)
2. Copy `GamemodeToggleMod-1.0.0.jar` to your Oldschool Edition mods folder
3. Launch the game with the Oldschool loader

## Usage

In-game, press **G** to toggle between Creative and Survival modes.

## Note

- Requires Gradle 8.5+ if building with Java 21
- The mod itself targets Java 8 for compatibility with Oldschool Edition (Minecraft beta 1.7.3)
- Starts in Survival mode by default (first press of G switches to Creative)

