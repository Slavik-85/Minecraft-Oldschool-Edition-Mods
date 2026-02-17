package sprintmod;

import dev.oldschool.api.IMod;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;

public class SprintMod implements IMod {
    private static final int GLFW_KEY_W = GLFW.GLFW_KEY_W;
    private static final int GLFW_KEY_CTRL = GLFW.GLFW_KEY_LEFT_CONTROL;
    private static final float SPRINT_FOV_BOOST = 0.2f;
    private static final float SPRINT_SPEED_MULTIPLIER = 1.2f; // 20% faster
    private static final long DOUBLE_TAP_WINDOW_MS = 300; // 300ms window for double tap

    private boolean sprinting = false;
    private long lastWPressTime = 0;
    private boolean wPressedThisFrame = false;
    private Number originalFov = null;
    private Number targetFov = null;
    private Number currentFov = null;
    private Object cachedSettings = null;
    private Field cachedFovField = null;
    private int ticks = 0;

    // FOV animation
    private static final float FOV_ANIMATION_SPEED = 0.4f; // Interpolation speed per tick (matches modern Minecraft)

    // Sprint ability field caching
    private Object cachedPlayer = null;
    private Field cachedSprintField = null;
    private boolean hasNativeSprintField = false;
    private boolean initialized = false;
    private boolean wasOnGround = true; // Track previous ground state

    @Override
    public void onInit(Object mc) {
        System.out.println("[SprintMod] init!");
    }

    @Override
    public void onTick(Object mc) {
        try {
            if (mc == null) return;
            ticks++;

            // One-time initialization logic to fix broken FOV from previous versions
            if (!initialized) {
                if (resolveFovFields(mc)) {
                    try {
                        Number current = (Number) cachedFovField.get(cachedSettings);
                        // 1.0 is Quake Pro. If it's significantly higher (e.g. > 1.5 which is ~130 FOV),
                        // it's likely the "infinite stacking" bug occurred.
                        // We reset it to default (0.0 / Normal) to fix the user's config.
                        if (current != null && current.doubleValue() > 1.5) {
                            System.out.println("[SprintMod] Detected broken FOV (" + current + "), resetting to default.");
                            setNumeric(cachedFovField, cachedSettings, 0.0f);
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                    initialized = true;
                }
            }

            Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");

            // If player is null (not in world) but we have pending FOV changes, restore them immediately
            if (player == null) {
                if (originalFov != null && cachedFovField != null && cachedSettings != null) {
                    try {
                        setNumeric(cachedFovField, cachedSettings, originalFov);
                    } catch (Throwable ignored) {}
                    originalFov = null; // Clear state
                    targetFov = null;
                    currentFov = null;
                    sprinting = false;
                }
                cachedPlayer = null; // Reset cached player
                return;
            }

            // Cache player reference for sprint field detection
        if (cachedPlayer != player) {
            cachedPlayer = player;
            detectNativeSprintField(player);
        }

        long window = GLFW.glfwGetCurrentContext();
        if (window == 0L) window = getWindowHandleFromFields(mc);

        boolean isWalkingOrMoving = isPlayerMoving(player);
        boolean inGui = isInGui(mc);

        // Check for sprint activation
        boolean wPressed = window != 0L ? GLFW.glfwGetKey(window, GLFW_KEY_W) == GLFW.GLFW_PRESS : isKeyDownWithLwjgl2('W');
        boolean ctrlPressed = window != 0L ? GLFW.glfwGetKey(window, GLFW_KEY_CTRL) == GLFW.GLFW_PRESS : isKeyDownWithLwjgl2(null);

        long currentTime = System.currentTimeMillis();

        // Double-tap W detection
        if (wPressed && !wPressedThisFrame && !inGui) {
            if (currentTime - lastWPressTime < DOUBLE_TAP_WINDOW_MS) {
                // Double tap detected
                if (isWalkingOrMoving) {
                    sprinting = true;
                }
            }
            lastWPressTime = currentTime;
            wPressedThisFrame = true;
        }
        if (!wPressed) {
            wPressedThisFrame = false;
        }

        // CTRL press detection
        if (ctrlPressed && !inGui && isWalkingOrMoving && wPressed) {
            sprinting = true;
        }

        // Stop sprinting if not moving, in GUI, or if W is released (force forward movement)
        if (!isWalkingOrMoving || inGui || !wPressed) {
            sprinting = false;
        }

        // Apply sprint effects
        if (sprinting) {
            applySprintEffects(mc, player);
        } else {
            removeSprintEffects(mc, player);
        }

        // Update FOV with smooth animation
        updateFovAnimation();

        // Update ground state tracking for next tick
        try {
            Object onGroundObj = getFieldAny(player, "onGround");
            if (onGroundObj instanceof Boolean) {
                wasOnGround = (Boolean) onGroundObj;
            }
        } catch (Throwable ignored) {}

        } catch (Throwable t) {
            System.out.println("[SprintMod] onTick failed: " + t);
        }
    }

    private boolean isPlayerMoving(Object player) {
        try {
            // Check if player is flying - disable sprint if flying
            if (isPlayerFlying(player)) {
                return false;
            }

            // Check velocity (motionX and motionZ)
            // Allow sprinting while jumping (not just on ground)
            Object motionX = getFieldAny(player, "motionX");
            Object motionZ = getFieldAny(player, "motionZ");

            if (motionX instanceof Number && motionZ instanceof Number) {
                double vx = ((Number) motionX).doubleValue();
                double vz = ((Number) motionZ).doubleValue();
                double velocity = Math.sqrt(vx * vx + vz * vz);
                return velocity > 0.01; // Small threshold to avoid floating point errors
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isPlayerFlying(Object player) {
        try {
            // Check player capabilities for flying status
            Object capabilities = getFieldAny(player, "capabilities", "playerCapabilities");
            if (capabilities != null) {
                // Try different field names for flying status
                Object isFlying = getFieldAny(capabilities, "flying", "isFlying", "allowFlying");
                if (isFlying instanceof Boolean) {
                    return (Boolean) isFlying;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void detectNativeSprintField(Object player) {
        if (hasNativeSprintField) return;

        try {
            // Try common sprint field names
            cachedSprintField = findField(player.getClass(), "sprinting", "isSprinting", "setSprinting", "canSprint");
            if (cachedSprintField != null) {
                hasNativeSprintField = true;
                System.out.println("[SprintMod] Found native sprint field: " + cachedSprintField.getName());
            }
        } catch (Throwable ignored) {
        }
    }

    private void applySprintEffects(Object mc, Object player) {
        try {
            // If native sprint field exists, enable it
            if (hasNativeSprintField && cachedSprintField != null) {
                try {
                    cachedSprintField.setBoolean(player, true);
                } catch (Throwable ignored) {
                }
            }

            // Set target FOV for smooth animation
            if (resolveFovFields(mc)) {
                if (cachedFovField != null && cachedSettings != null) {
                    // Only capture original FOV if we haven't started boosting yet
                    if (originalFov == null) {
                         Number currentPlayerFov = (Number) cachedFovField.get(cachedSettings);
                         if (currentPlayerFov != null) {
                             originalFov = currentPlayerFov;
                             // We don't reset currentFov here because it should be tracking the actual value
                             currentFov = originalFov;
                         }
                    }

                    // Always set target if we have a base
                    if (originalFov != null) {
                        targetFov = originalFov.doubleValue() + SPRINT_FOV_BOOST;
                    }
                }
            }

            // Increase speed
            applySpeedBoost(player);
        } catch (Throwable t) {
            System.out.println("[SprintMod] applySprintEffects failed: " + t);
        }
    }

    private void removeSprintEffects(Object mc, Object player) {
        try {
            // If native sprint field exists, disable it
            if (hasNativeSprintField && cachedSprintField != null) {
                try {
                    cachedSprintField.setBoolean(player, false);
                } catch (Throwable ignored) {
                }
            }

            // Smoothly restore FOV to original value
            if (originalFov != null) {
                targetFov = originalFov.doubleValue();
            } else {
                 // Ensure we don't have residual target if original is gone
                 targetFov = null;
            }

            // Restore speed
            removeSpeedBoost(player);
        } catch (Throwable t) {
            System.out.println("[SprintMod] removeSprintEffects failed: " + t);
        }
    }

    private void applySpeedBoost(Object player) {
        try {
            Object motionXObj = getFieldAny(player, "motionX");
            Object motionZObj = getFieldAny(player, "motionZ");
            Object onGroundObj = getFieldAny(player, "onGround");
            Object rotationYawObj = getFieldAny(player, "rotationYaw");

            if (motionXObj instanceof Number && motionZObj instanceof Number) {
                double vx = ((Number) motionXObj).doubleValue();
                double vz = ((Number) motionZObj).doubleValue();
                boolean currentOnGround = onGroundObj instanceof Boolean && (Boolean) onGroundObj;

                double magnitude = Math.sqrt(vx * vx + vz * vz);
                if (magnitude > 0.01) {

                    // Logic: If player just LANDED (transitions from air -> ground)
                    // We reset their velocity to match their look direction.
                    // This allows for "180 turns on landing".

                    if (currentOnGround && !wasOnGround && rotationYawObj instanceof Number) {
                         float rotationYaw = ((Number) rotationYawObj).floatValue();
                         double radians = Math.toRadians(rotationYaw);
                         double newSpeed = magnitude * SPRINT_SPEED_MULTIPLIER;

                         // Force velocity forward based on yaw (resetting direction)
                         double newMotionX = -Math.sin(radians) * newSpeed;
                         double newMotionZ = Math.cos(radians) * newSpeed;

                         setFieldAny(player, "motionX", newMotionX);
                         setFieldAny(player, "motionZ", newMotionZ);
                    } else {
                        // Otherwise (running on ground or mid-air), just boost speed generally
                        // respecting current movement vector (diagonal, strafe, etc.)
                        double boostedVx = vx * SPRINT_SPEED_MULTIPLIER;
                        double boostedVz = vz * SPRINT_SPEED_MULTIPLIER;

                        setFieldAny(player, "motionX", boostedVx);
                        setFieldAny(player, "motionZ", boostedVz);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void removeSpeedBoost(Object player) {
        // Speed will naturally decelerate, so we don't need to explicitly restore
    }

    private void updateFovAnimation() {
        try {
            if (targetFov != null && currentFov != null && cachedFovField != null && cachedSettings != null) {
                double current = currentFov.doubleValue();
                double target = targetFov.doubleValue();

                // Interpolate smoothly towards target using easing function similar to Minecraft
                double difference = target - current;
                double newValue = current + (difference * FOV_ANIMATION_SPEED);

                // Snap to target when very close
                if (Math.abs(newValue - target) < 0.001) {
                    newValue = target;
                    // If we reached the target and we are not sprinting (target is original), clear state
                    if (!sprinting && originalFov != null && Math.abs(target - originalFov.doubleValue()) < 0.001) {
                         originalFov = null;
                         targetFov = null;
                         return;
                    }
                }

                currentFov = newValue;
                setNumeric(cachedFovField, cachedSettings, newValue);
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean resolveFovFields(Object mc) {
        if (cachedSettings != null && cachedFovField != null) return true;

        cachedSettings = getFieldAny(mc, "gameSettings", "options");
        if (cachedSettings == null) {
            return false;
        }

        cachedFovField = findField(cachedSettings.getClass(), "fov", "fieldOfView", "fovValue", "fovSetting");

        if (cachedFovField == null) {
            for (Field f : cachedSettings.getClass().getDeclaredFields()) {
                String n = f.getName().toLowerCase();
                if ((n.contains("fov") || n.contains("view")) && isNumericField(f)) {
                    f.setAccessible(true);
                    cachedFovField = f;
                    break;
                }
            }
        }

        if (cachedFovField != null) cachedFovField.setAccessible(true);
        return cachedFovField != null;
    }

    private static boolean isNumericField(Field f) {
        Class<?> t = f.getType();
        return t == float.class || t == double.class || t == int.class || t == long.class
                || Number.class.isAssignableFrom(t);
    }

    private static void setNumeric(Field f, Object target, Number value) throws IllegalAccessException {
        Class<?> t = f.getType();
        if (t == float.class) {
            f.setFloat(target, value.floatValue());
        } else if (t == double.class) {
            f.setDouble(target, value.doubleValue());
        } else if (t == int.class) {
            f.setInt(target, value.intValue());
        } else if (t == long.class) {
            f.setLong(target, value.longValue());
        } else if (Number.class.isAssignableFrom(t)) {
            f.set(target, value);
        }
    }

    private static Field findField(Class<?> clazz, String... names) {
        for (String name : names) {
            try {
                Field f = clazz.getField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static Object getFieldAny(Object obj, String... names) {
        for (String name : names) {
            try {
                Field f = obj.getClass().getField(name);
                return f.get(obj);
            } catch (NoSuchFieldException ignored) {
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static void setFieldAny(Object obj, String name, Object value) {
        try {
            Field f = obj.getClass().getField(name);
            f.set(obj, value);
        } catch (NoSuchFieldException ignored) {
        } catch (Exception ignored) {
        }
    }

    private static long getWindowHandleFromFields(Object mc) {
        try {
            Field f = mc.getClass().getField("displayWidth");
            f.setAccessible(true);
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private static boolean isInGui(Object mc) {
        try {
            Object currentScreen = getFieldAny(mc, "currentScreen", "openedGui");
            return currentScreen != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isKeyDownWithLwjgl2(Character key) {
        try {
            Class<?> keyboardClass = Class.forName("org.lwjgl.input.Keyboard");
            if (key == null) {
                // Return CTRL key state
                Field keyField = keyboardClass.getField("KEY_LCONTROL");
                int lwjgl2KeyCtrl = (Integer) keyField.get(null);
                return (Boolean) keyboardClass.getMethod("isKeyDown", int.class)
                        .invoke(null, lwjgl2KeyCtrl);
            } else if (key == 'W') {
                Field keyField = keyboardClass.getField("KEY_W");
                int lwjgl2KeyW = (Integer) keyField.get(null);
                return (Boolean) keyboardClass.getMethod("isKeyDown", int.class)
                        .invoke(null, lwjgl2KeyW);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
