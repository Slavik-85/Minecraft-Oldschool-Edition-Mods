# SprintMod

A mod for Oldschool Edition that adds sprinting functionality with enhanced FOV and speed.

## Features

- **Sprint Activation**: Activate by either:
  - Double-tapping the **W** key (300ms window)
  - Holding **CTRL** key
  
- **Sprint Effects**:
  - Increases player speed by 30% (1.3x multiplier)
  - Increases FOV by +0.1
  
- **Smart Sprinting**:
  - Only works when the player is walking/moving on the ground
  - Automatically disabled when entering GUIs
  - Automatically stops when player stops moving
  
- **Native Sprint Support**:
  - Detects and uses native sprint fields if available in the game
  - Falls back to manual speed/FOV adjustments if not

## Installation

1. Build the mod:
   ```bash
   ./gradlew jar
   ```

2. Copy the resulting JAR to your game's `mods` directory:
   ```
   <gameDir>/mods/SprintMod-1.0.0.jar
   ```

3. Launch the game with the agent:
   ```
   -javaagent:oldschool-agent-1.0.0-all.jar
   ```

## Technical Details

The mod uses reflection to:
- Detect player movement and position
- Modify FOV settings
- Adjust player velocity (motionX, motionZ)
- Detect and use native sprint capabilities if available

No bytecode manipulation is used - purely reflection-based for compatibility.

## Debugging

The mod outputs status messages to the console:
- `[SprintMod] init!` - Mod initialized
- `[SprintMod] Found native sprint field: ...` - Native sprint detected
- `[SprintMod] applySprintEffects failed: ...` - Error applying effects

