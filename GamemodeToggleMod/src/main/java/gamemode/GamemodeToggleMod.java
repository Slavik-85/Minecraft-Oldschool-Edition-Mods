package gamemode;

import dev.oldschool.api.IMod;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class GamemodeToggleMod implements IMod {
    private static final int GLFW_KEY = GLFW.GLFW_KEY_G;

    private boolean lastKeyDown = false;
    private boolean currentlyCreative = false; // Track mode internally
    private boolean needsSync = true; // Flag to sync state when entering a world
    private Object lastPlayer = null; // Track player to detect world changes

    @Override
    public void onInit(Object mc) {
        System.out.println("[GamemodeToggleMod] init!");
    }

    @Override
    public void onTick(Object mc) {
        if (mc == null) return;

        // Check if player changed (new world/server joined)
        Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");
        if (player != lastPlayer) {
            lastPlayer = player;
            needsSync = true;
        }

        // Sync gamemode state when entering a world
        if (needsSync && player != null) {
            syncGamemodeState(player);
            needsSync = false;
        }

        long window = GLFW.glfwGetCurrentContext();
        if (window == 0L) window = getWindowHandleFromFields(mc);

        boolean down = isToggleKeyDown(window);
        boolean inGui = isInGui(mc);

        if (down && !lastKeyDown && !inGui) {
            toggleGamemode(mc);
        }

        lastKeyDown = down;
    }

    /**
     * Sync internal state with the actual player capabilities to handle world rejoins
     */
    private void syncGamemodeState(Object player) {
        try {
            Object caps = getFieldAny(player, "capabilities", "playerCapabilities");
            if (caps == null) {
                System.out.println("[GamemodeToggleMod] Cannot sync - no capabilities found");
                return;
            }

            // Check if player is in creative mode by checking instabuild capability
            Boolean isCreative = getBooleanField(caps, "canInstabuild", "allowEdit", "isCreativeMode");
            if (isCreative != null) {
                currentlyCreative = isCreative;
                System.out.println("[GamemodeToggleMod] Synced state: " + (currentlyCreative ? "Creative" : "Survival"));
            }
        } catch (Throwable t) {
            System.out.println("[GamemodeToggleMod] syncGamemodeState failed: " + t);
        }
    }

    private Boolean getBooleanField(Object obj, String... names) {
        for (String name : names) {
            try {
                Field f;
                try {
                    f = obj.getClass().getField(name);
                } catch (NoSuchFieldException e) {
                    f = obj.getClass().getDeclaredField(name);
                    f.setAccessible(true);
                }
                if (f.getType() == boolean.class) {
                    return f.getBoolean(obj);
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private boolean isToggleKeyDown(long window) {
        if (window != 0L) {
            return GLFW.glfwGetKey(window, GLFW_KEY) == GLFW.GLFW_PRESS;
        }
        return isKeyDownWithLwjgl2();
    }

    private boolean isKeyDownWithLwjgl2() {
        try {
            Class<?> keyboardClass = Class.forName("org.lwjgl.input.Keyboard");
            Field keyField = keyboardClass.getField("KEY_G");
            int keyCode = (Integer) keyField.get(null);
            return (Boolean) keyboardClass.getMethod("isKeyDown", int.class)
                    .invoke(null, keyCode);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void toggleGamemode(Object mc) {
        Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");
        if (player == null) {
            System.out.println("[GamemodeToggleMod] Cannot find player object!");
            return;
        }

        // Toggle to opposite mode
        boolean targetCreative = !currentlyCreative;
        
        // Apply gamemode by setting capabilities and replacing controller
        boolean success = applyGamemode(mc, player, targetCreative);

        if (success) {
            currentlyCreative = targetCreative;
            String label = targetCreative ? "Creative" : "Survival";
            chatPlayer(player, "Gamemode: " + label);
            System.out.println("[GamemodeToggleMod] Toggled to " + label);
        } else {
            chatPlayer(player, "Failed to switch gamemode");
            System.out.println("[GamemodeToggleMod] Gamemode switch failed");
        }
    }
    
    private boolean applyGamemode(Object mc, Object player, boolean creative) {
        boolean success = false;

        // Set player capabilities
        success |= setPlayerCapabilities(player, creative);

        // Replace controller
        success |= replacePlayerController(mc, creative);

        // Update the GUI/HUD to reflect changes (show/hide hearts)
        updateIngameGui(mc, creative);

        return success;
    }

    /**
     * Update the in-game GUI to reflect the new gamemode.
     * In Survival, hearts should be visible; in Creative, they may be hidden.
     */
    private void updateIngameGui(Object mc, boolean creative) {
        try {
            Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");

            // Force health update - this is critical for hearts to show
            if (player != null && !creative) {
                // Set health to current health to trigger GUI update
                Float currentHealth = getFloatField(player, "health", "field_70725_aQ");
                if (currentHealth != null && currentHealth > 0) {
                    setFloatField(player, currentHealth, "health", "field_70725_aQ");
                } else {
                    // Default to 20 health (full hearts)
                    setFloatField(player, 20.0f, "health", "field_70725_aQ");
                }
                System.out.println("[GamemodeToggleMod] Reset player health for hearts display");
            }

            // Get the ingame GUI
            Object ingameGui = getFieldAny(mc, "ingameGUI", "guiIngame", "hud", "ingameHud");
            if (ingameGui != null) {
                // Try to reset the update counter to force immediate redraw
                setIntField(ingameGui, 0, "updateCounter", "field_73837_f");

                // Some versions have an update method
                Method updateMethod = findMethod(ingameGui.getClass(), "updateTick", "tick", "update");
                if (updateMethod != null) {
                    updateMethod.invoke(ingameGui);
                    System.out.println("[GamemodeToggleMod] Updated ingame GUI");
                }
            }

            // Also try to send capabilities to force a visual update
            if (player != null) {
                // Call sendPlayerAbilities if available
                Method sendAbilities = findMethod(player.getClass(), "sendPlayerAbilities", "syncAbilities", "sendAbilitiesUpdate");
                if (sendAbilities != null) {
                    sendAbilities.invoke(player);
                    System.out.println("[GamemodeToggleMod] Sent player abilities update");
                }
            }
        } catch (Throwable t) {
            System.out.println("[GamemodeToggleMod] updateIngameGui: " + t);
        }
    }

    private Float getFloatField(Object obj, String... names) {
        for (String name : names) {
            try {
                Field f;
                try {
                    f = obj.getClass().getField(name);
                } catch (NoSuchFieldException e) {
                    f = obj.getClass().getDeclaredField(name);
                    f.setAccessible(true);
                }
                if (f.getType() == float.class || f.getType() == Float.class) {
                    return f.getFloat(obj);
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private boolean setFloatField(Object obj, float value, String... names) {
        Field f = findField(obj.getClass(), names);
        if (f != null && (f.getType() == float.class || f.getType() == Float.class)) {
            try {
                f.setAccessible(true);
                f.setFloat(obj, value);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private boolean setIntField(Object obj, int value, String... names) {
        Field f = findField(obj.getClass(), names);
        if (f != null && (f.getType() == int.class || f.getType() == Integer.class)) {
            try {
                f.setAccessible(true);
                f.setInt(obj, value);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private boolean setPlayerCapabilities(Object player, boolean creative) {
        try {
            Object caps = getFieldAny(player, "capabilities", "playerCapabilities");
            if (caps == null) {
                System.out.println("[GamemodeToggleMod] No capabilities found");
                return false;
            }

            boolean changed = false;

            // Set all creative-related flags
            changed |= setBooleanField(caps, creative, "canInstabuild", "allowEdit", "isCreativeMode");
            changed |= setBooleanField(caps, creative, "allowFlying", "mayfly");
            changed |= setBooleanField(caps, creative, "disableDamage", "invulnerable");
            changed |= setBooleanField(caps, creative, "canCreativePickup");

            // Stop flying when switching to survival
            if (!creative) {
                setBooleanField(caps, false, "isFlying", "flying");
            }

            System.out.println("[GamemodeToggleMod] Set capabilities for " + (creative ? "Creative" : "Survival"));
            return changed;

        } catch (Throwable t) {
            System.out.println("[GamemodeToggleMod] setPlayerCapabilities failed: " + t);
            return false;
        }
    }

    private boolean setBooleanField(Object obj, boolean value, String... names) {
        Field f = findField(obj.getClass(), names);
        if (f != null && f.getType() == boolean.class) {
            try {
                f.setAccessible(true);
                f.setBoolean(obj, value);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private boolean replacePlayerController(Object mc, boolean creative) {
        try {
            Object oldController = getFieldAny(mc, "playerController", "controller", "gameController");
            if (oldController == null) {
                System.out.println("[GamemodeToggleMod] No controller found");
                return false;
            }

            String oldName = oldController.getClass().getSimpleName();
            String targetClassName = creative ? "PlayerControllerCreative" : "PlayerControllerSP";

            // Check if already correct type
            if ((creative && oldName.contains("Creative")) || (!creative && oldName.contains("SP"))) {
                System.out.println("[GamemodeToggleMod] Controller already correct type: " + oldName);
                // Still update the creative mode flag in the controller
                updateControllerCreativeFlag(oldController, creative);
                return true;
            }

            // Create new controller
            Object newController = createController(mc, targetClassName);

            if (newController != null) {
                // Update the creative mode flag in the new controller
                updateControllerCreativeFlag(newController, creative);

                // Replace in MC
                Field controllerField = findField(mc.getClass(), "playerController", "controller", "gameController");
                if (controllerField != null) {
                    controllerField.setAccessible(true);
                    controllerField.set(mc, newController);
                    System.out.println("[GamemodeToggleMod] Replaced controller: " + oldName + " -> " + newController.getClass().getSimpleName());
                    return true;
                }
            } else {
                System.out.println("[GamemodeToggleMod] Failed to create controller: " + targetClassName);
            }

        } catch (Throwable t) {
            System.out.println("[GamemodeToggleMod] replacePlayerController failed: " + t);
        }
        return false;
    }

    /**
     * Update the isInCreativeMode flag in the player controller.
     * This flag is often checked by GuiIngame to decide whether to render hearts.
     */
    private void updateControllerCreativeFlag(Object controller, boolean creative) {
        try {
            // Try to set isInCreativeMode or similar field
            boolean set = setBooleanField(controller, creative,
                "isInCreativeMode", "creativeMode", "isCreative", "field_78779_k");
            if (set) {
                System.out.println("[GamemodeToggleMod] Set controller creative flag to: " + creative);
            }
        } catch (Throwable t) {
            System.out.println("[GamemodeToggleMod] updateControllerCreativeFlag: " + t);
        }
    }

    private Object createController(Object mc, String className) {
        try {
            Class<?> controllerClass = Class.forName("net.minecraft.src." + className);

            // Try Constructor(Minecraft)
            for (java.lang.reflect.Constructor<?> constructor : controllerClass.getConstructors()) {
                Class<?>[] paramTypes = constructor.getParameterTypes();

                if (paramTypes.length == 1 && paramTypes[0].isAssignableFrom(mc.getClass())) {
                    return constructor.newInstance(mc);
                }

                if (paramTypes.length == 2 && paramTypes[0].isAssignableFrom(mc.getClass())) {
                    // Constructor(Minecraft, NetClientHandler) - pass null for singleplayer
                    return constructor.newInstance(mc, null);
                }
            }
        } catch (Throwable t) {
            System.out.println("[GamemodeToggleMod] createController failed: " + t.getMessage());
        }
        return null;
    }

    private static void chatPlayer(Object player, String msg) {
        try {
            Method m = player.getClass().getMethod("addChatMessage", String.class);
            m.invoke(player, msg);
        } catch (Throwable t) {
            System.out.println("[GamemodeToggleMod] chat failed: " + t);
        }
    }

    private long getWindowHandleFromFields(Object mc) {
        Object v = getFieldAny(mc, "windowHandle", "glfwWindow", "handle", "window", "mainWindow", "gameWindow");
        if (v instanceof Long) return (Long) v;
        if (v instanceof Number) return ((Number) v).longValue();
        return 0L;
    }

    private boolean isInGui(Object mc) {
        Object screen = getFieldAny(mc, "currentScreen", "screen", "guiScreen", "currentGui");
        return screen != null;
    }

    private static Object getFieldAny(Object obj, String... names) {
        for (String n : names) {
            try {
                Field f;
                try {
                    f = obj.getClass().getField(n);
                } catch (NoSuchFieldException e) {
                    f = obj.getClass().getDeclaredField(n);
                    f.setAccessible(true);
                }
                return f.get(obj);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Field findField(Class<?> c, String... names) {
        for (String n : names) {
            try {
                return c.getField(n);
            } catch (Throwable ignored) {
            }
            try {
                Field f = c.getDeclaredField(n);
                f.setAccessible(true);
                return f;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Method findMethod(Class<?> c, String... names) {
        for (String n : names) {
            for (Method m : c.getMethods()) {
                if (m.getName().equals(n)) return m;
            }
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(n)) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }
}
