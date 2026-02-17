# OldschoolReforged MDK (Mod Development Kit)

A template project for creating mods for **Minecraft Oldschool Edition** using the OldschoolReforged mod loader.

## Quick Start

1. **Clone/Download this MDK**
2. **Rename your mod**: Edit `build.gradle` and change `archiveBaseName` to your mod name
3. **Edit the example mod**: Modify `src/main/java/mdk/ExampleMod.java` or create your own class
4. **Update mod.json**: Edit `src/main/resources/mod.json` with your main class
5. **Build**: Run `./gradlew jar`
6. **Install**: Copy the JAR from `build/libs/` to your Minecraft `mods` folder

## Project Structure

```
MDK/
├── build.gradle           # Build configuration
├── libs/
│   └── OldschoolReforged-1.0.0.jar  # API library (compile-only)
├── src/
│   └── main/
│       ├── java/
│       │   └── mdk/
│       │       └── ExampleMod.java  # Your mod code
│       └── resources/
│           └── mod.json             # Mod metadata
└── README.md
```

## Creating Your Mod

### 1. Implement IMod Interface

```java
package mymod;

import dev.reforged.api.IMod;

public class MyMod implements IMod {
    @Override
    public void onInit(Object mc) throws Exception {
        System.out.println("[MyMod] Initialized!");
    }
    
    @Override
    public void onTick(Object mc) throws Exception {
        // Called every tick (~20 times per second)
        // Access player: Object player = getField(mc, "thePlayer");
    }
}
```

### 2. Configure mod.json

```json
{
    "main": "mymod.MyMod"
}
```

### 3. Build

```bash
./gradlew jar
```

Your mod JAR will be in `build/libs/`.

## API Reference

### IMod Interface

| Method | Description |
|--------|-------------|
| `onInit(Object mc)` | Called once when player joins a world |
| `onTick(Object mc)` | Called every game tick (~20/sec) |

### Accessing Minecraft Objects

Use reflection to access Minecraft internals:

```java
// Get player
Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");

// Get player position
Object x = getFieldAny(player, "posX");
Object y = getFieldAny(player, "posY");
Object z = getFieldAny(player, "posZ");

// Helper method
private static Object getFieldAny(Object obj, String... names) throws Exception {
    for (String name : names) {
        try {
            java.lang.reflect.Field f = obj.getClass().getField(name);
            return f.get(obj);
        } catch (NoSuchFieldException ignored) {}
    }
    return null;
}
```

## Requirements

- Java 8 or higher
- OldschoolReforged mod loader installed in your Minecraft instance

## Installation (For Players)

1. Download `ReforgedAgent-1.0.0-all.jar`
2. Add to your launcher JVM arguments:
   ```
   -javaagent:path/to/ReforgedAgent-1.0.0-all.jar
   ```
3. Create a `mods` folder in your Minecraft instance
4. Place mod JARs in the `mods` folder

## Notes

- Oldschool Edition is based on Minecraft beta 1.7.3
- No absolute paths are used - builds on any machine with Java 8+
- The API JAR in `libs/` is compile-only (provided at runtime by the agent)

## License

MIT License - Feel free to use this MDK for your mods!
