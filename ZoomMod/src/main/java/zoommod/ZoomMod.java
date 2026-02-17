package zoommod;

import dev.oldschool.api.IMod;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;

public class ZoomMod implements IMod {

    private static final float ZOOM_FOV = 20.0f;
    private static final float ZOOM_FOV_SETTING_DEFAULT = -1.0f;
    private static final float ZOOM_FOV_SETTING_MIN = -1.7f;
    private static final float ZOOM_FOV_SETTING_MAX = 0.0f;
    private static final float ZOOM_FOV_SETTING_STEP = 0.15f;
    private static final float ZOOM_RENDERER_MULTIPLIER = 0.3f;
    private static final int MOUSE_WHEEL_TICK = 120;
    private static final int GLFW_KEY = GLFW.GLFW_KEY_C;

    private boolean zoomActive = false;
    private Number originalFovSetting = null;
    private Number originalFov = null;

    private float zoomSettingValue = ZOOM_FOV_SETTING_DEFAULT;

    private int ticks = 0;

    // cached reflection targets
    private Field cachedFovSettingField = null;
    private Field cachedFovField = null;
    private Object cachedSettings = null;

    // renderer-level FOV hooks (older versions often use these)
    private Object cachedRenderer = null;
    private Field cachedRendererFovField = null;
    private Field cachedRendererFovModifierField = null;
    private Field cachedRendererFovModifierHandField = null;
    private Number originalRendererFov = null;
    private Number originalRendererFovModifier = null;
    private Number originalRendererFovModifierHand = null;

    // hotbar lock while zooming
    private Object cachedPlayer = null;
    private Object cachedInventory = null;
    private Field cachedInventoryCurrentItemField = null;
    private Field[] cachedHotbarFields = null;
    private Integer lockedHotbarIndex = null;

    // cached LWJGL2 key lookup (optional in some runtimes)
    private Integer lwjgl2KeyC = null;
    private Boolean lwjgl2MouseAvailable = null;

    // diagnostics
    private boolean loggedFovCandidates = false;

    @Override
    public void onInit(Object mc) {
        System.out.println("[ZoomMod] init!");
    }

    @Override
    public void onTick(Object mc) {
        if (mc == null) return;
        ticks++;

        long window = GLFW.glfwGetCurrentContext();
        if (window == 0L) window = getWindowHandleFromFields(mc);

        // Print once after a short moment so you can see if we have a real window
        if (ticks == 200) {
            System.out.println("[ZoomMod] window(currentContext)=" + GLFW.glfwGetCurrentContext()
                    + " window(fromFields)=" + getWindowHandleFromFields(mc));
        }

        boolean down = isZoomKeyDown(window, mc);
        boolean inGui = isInGui(mc);

        if (down && !inGui) {
            lockHotbar(mc);
            adjustZoomFromScroll(mc);
            applyZoom(mc);
            lockHotbar(mc);
        } else {
            unlockHotbar();
            if (zoomActive) {
                removeZoom(mc);
            }
        }
    }

    private boolean isZoomKeyDown(long window, Object mc) {
        if (window != 0L) {
            return GLFW.glfwGetKey(window, GLFW_KEY) == GLFW.GLFW_PRESS;
        }
        return isKeyDownWithLwjgl2();
    }

    private boolean isKeyDownWithLwjgl2() {
        try {
            Class<?> keyboardClass = Class.forName("org.lwjgl.input.Keyboard");
            if (lwjgl2KeyC == null) {
                Field keyField = keyboardClass.getField("KEY_C");
                lwjgl2KeyC = (Integer) keyField.get(null);
            }
            return (Boolean) keyboardClass.getMethod("isKeyDown", int.class)
                    .invoke(null, lwjgl2KeyC.intValue());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void applyZoom(Object mc) {
        try {
            if (!resolveSettingsAndFovFields(mc)) return;

            if (!loggedFovCandidates) {
                logFovCandidates(mc);
                loggedFovCandidates = true;
            }

            // Save originals once
            if (!zoomActive) {
                if (cachedFovSettingField != null) {
                    originalFovSetting = (Number) cachedFovSettingField.get(cachedSettings);
                }
                if (cachedFovField != null) {
                    originalFov = (Number) cachedFovField.get(cachedSettings);
                }
                zoomActive = true;

                Number zoomSetting = computeZoomValue(originalFovSetting);
                Number zoomFov = computeZoomValue(originalFov);
                System.out.println("[ZoomMod] Zoom ON using fields: "
                        + (cachedFovSettingField != null ? cachedFovSettingField.getName() + "->" + zoomSetting : "(no fovSetting)")
                        + ", "
                        + (cachedFovField != null ? cachedFovField.getName() + "->" + zoomFov : "(no fov)"));

                if (cachedFovSettingField != null) {
                    setNumeric(cachedFovSettingField, cachedSettings, zoomSetting);
                }
                if (cachedFovField != null) {
                    setNumeric(cachedFovField, cachedSettings, zoomFov);
                }
                applyRendererZoom(mc, true);
                return;
            }

            if (cachedFovSettingField != null) {
                setNumeric(cachedFovSettingField, cachedSettings, computeZoomValue(originalFovSetting));
            }
            if (cachedFovField != null) {
                setNumeric(cachedFovField, cachedSettings, computeZoomValue(originalFov));
            }
            applyRendererZoom(mc, false);
        } catch (Throwable t) {
            System.out.println("[ZoomMod] applyZoom failed: " + t);
        }
    }

    private void applyRendererZoom(Object mc, boolean first) {
        if (!resolveRendererFields(mc)) return;

        try {
            if (first) {
                if (cachedRendererFovField != null) {
                    originalRendererFov = (Number) cachedRendererFovField.get(cachedRenderer);
                }
                if (cachedRendererFovModifierField != null) {
                    originalRendererFovModifier = (Number) cachedRendererFovModifierField.get(cachedRenderer);
                }
                if (cachedRendererFovModifierHandField != null) {
                    originalRendererFovModifierHand = (Number) cachedRendererFovModifierHandField.get(cachedRenderer);
                }
            }

            if (cachedRendererFovField != null) {
                setNumeric(cachedRendererFovField, cachedRenderer, ZOOM_FOV);
            }
            if (cachedRendererFovModifierField != null) {
                setNumeric(cachedRendererFovModifierField, cachedRenderer, ZOOM_RENDERER_MULTIPLIER);
            }
            if (cachedRendererFovModifierHandField != null) {
                setNumeric(cachedRendererFovModifierHandField, cachedRenderer, ZOOM_RENDERER_MULTIPLIER);
            }
        } catch (Throwable ignored) {
        }
    }

    private void removeZoom(Object mc) {
        try {
            if (!zoomActive) return;
            if (cachedSettings == null || (cachedFovSettingField == null && cachedFovField == null)) {
                zoomActive = false;
                return;
            }

            if (cachedFovSettingField != null && originalFovSetting != null) {
                setNumeric(cachedFovSettingField, cachedSettings, originalFovSetting);
            }
            if (cachedFovField != null && originalFov != null) {
                setNumeric(cachedFovField, cachedSettings, originalFov);
            }
            restoreRendererZoom();
            zoomSettingValue = ZOOM_FOV_SETTING_DEFAULT;
            System.out.println("[ZoomMod] Zoom OFF restored settings");
            zoomActive = false;
        } catch (Throwable t) {
            System.out.println("[ZoomMod] removeZoom failed: " + t);
        }
    }

    private void restoreRendererZoom() {
        if (cachedRenderer == null) return;
        try {
            if (cachedRendererFovField != null && originalRendererFov != null) {
                setNumeric(cachedRendererFovField, cachedRenderer, originalRendererFov);
            }
            if (cachedRendererFovModifierField != null && originalRendererFovModifier != null) {
                setNumeric(cachedRendererFovModifierField, cachedRenderer, originalRendererFovModifier);
            }
            if (cachedRendererFovModifierHandField != null && originalRendererFovModifierHand != null) {
                setNumeric(cachedRendererFovModifierHandField, cachedRenderer, originalRendererFovModifierHand);
            }
        } catch (Throwable ignored) {
        }
    }

    private void lockHotbar(Object mc) {
        if (!resolveHotbarFields(mc)) return;

        try {
            if (lockedHotbarIndex == null) {
                lockedHotbarIndex = readCurrentHotbarIndex();
            }
            if (lockedHotbarIndex != null) {
                setHotbarIndex(lockedHotbarIndex.intValue());
            }
        } catch (Throwable ignored) {
        }
    }

    private void unlockHotbar() {
        lockedHotbarIndex = null;
    }

    private boolean resolveSettingsAndFovFields(Object mc) {
        if (cachedSettings != null && (cachedFovSettingField != null || cachedFovField != null)) return true;

        cachedSettings = getFieldAny(mc, "gameSettings", "options");
        if (cachedSettings == null) {
            if (ticks == 200) System.out.println("[ZoomMod] Could not find gameSettings/options on mc.");
            return false;
        }

        cachedFovSettingField = findField(cachedSettings.getClass(), "fovSetting");
        cachedFovField = findField(cachedSettings.getClass(), "fov", "fieldOfView", "fovValue");

        if (cachedFovField == null) {
            for (Field f : cachedSettings.getClass().getDeclaredFields()) {
                String n = f.getName().toLowerCase();
                if ((n.contains("fov") || n.contains("view")) && !n.contains("setting") && isNumericField(f)) {
                    f.setAccessible(true);
                    cachedFovField = f;
                    break;
                }
            }
        }

        if (cachedFovSettingField == null) {
            for (Field f : cachedSettings.getClass().getDeclaredFields()) {
                String n = f.getName().toLowerCase();
                if (n.contains("fov") && n.contains("setting") && isNumericField(f)) {
                    f.setAccessible(true);
                    cachedFovSettingField = f;
                    break;
                }
            }
        }

        if (cachedFovSettingField == null && cachedFovField == null) {
            if (ticks == 200) {
                System.out.println("[ZoomMod] Could not locate an FOV field in settings class: "
                        + cachedSettings.getClass().getName());
            }
            return false;
        }

        if (cachedFovSettingField != null) cachedFovSettingField.setAccessible(true);
        if (cachedFovField != null) cachedFovField.setAccessible(true);
        return true;
    }

    private boolean resolveRendererFields(Object mc) {
        if (cachedRenderer != null && (cachedRendererFovField != null
                || cachedRendererFovModifierField != null || cachedRendererFovModifierHandField != null)) {
            return true;
        }

        cachedRenderer = getFieldAny(mc, "entityRenderer", "renderer", "gameRenderer");
        if (cachedRenderer == null) {
            for (Field f : mc.getClass().getDeclaredFields()) {
                try {
                    Class<?> t = f.getType();
                    if (t != null && t.getName().toLowerCase().contains("entityrenderer")) {
                        f.setAccessible(true);
                        cachedRenderer = f.get(mc);
                        break;
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        if (cachedRenderer == null) return false;

        cachedRendererFovModifierHandField = findField(cachedRenderer.getClass(), "fovModifierHand");
        cachedRendererFovModifierField = findField(cachedRenderer.getClass(), "fovModifier");
        cachedRendererFovField = findField(cachedRenderer.getClass(), "fov", "fieldOfView");

        return cachedRendererFovField != null
                || cachedRendererFovModifierField != null
                || cachedRendererFovModifierHandField != null;
    }

    private boolean resolveHotbarFields(Object mc) {
        if (cachedHotbarFields != null && cachedHotbarFields.length > 0) return true;

        cachedPlayer = getFieldAny(mc, "thePlayer", "player", "playerSP");
        if (cachedPlayer == null) return false;

        cachedInventory = getFieldAny(cachedPlayer, "inventory", "inventoryPlayer", "inv");

        Field[] playerFields = findHotbarFields(cachedPlayer);
        Field[] inventoryFields = cachedInventory != null ? findHotbarFields(cachedInventory) : new Field[0];

        cachedHotbarFields = new Field[playerFields.length + inventoryFields.length];
        System.arraycopy(playerFields, 0, cachedHotbarFields, 0, playerFields.length);
        System.arraycopy(inventoryFields, 0, cachedHotbarFields, playerFields.length, inventoryFields.length);

        if (cachedHotbarFields.length == 0) return false;
        return true;
    }

    private Field[] findHotbarFields(Object holder) {
        try {
            Field[] declared = holder.getClass().getDeclaredFields();
            int count = 0;
            for (Field f : declared) {
                String n = f.getName().toLowerCase();
                if ((n.contains("currentitem") || n.contains("selectedslot") || n.contains("currentitemindex")) && isNumericField(f)) {
                    count++;
                }
            }
            if (count == 0) return new Field[0];

            Field[] result = new Field[count];
            int idx = 0;
            for (Field f : declared) {
                String n = f.getName().toLowerCase();
                if ((n.contains("currentitem") || n.contains("selectedslot") || n.contains("currentitemindex")) && isNumericField(f)) {
                    f.setAccessible(true);
                    result[idx++] = f;
                }
            }
            return result;
        } catch (Throwable ignored) {
            return new Field[0];
        }
    }

    private Integer readCurrentHotbarIndex() throws IllegalAccessException {
        if (cachedHotbarFields == null || cachedHotbarFields.length == 0) return null;
        Object holder = cachedInventory != null ? cachedInventory : cachedPlayer;
        if (holder == null) return null;
        for (Field f : cachedHotbarFields) {
            Object v = f.get(holder);
            if (v instanceof Number) return ((Number) v).intValue();
        }
        return null;
    }

    private void setHotbarIndex(int value) throws IllegalAccessException {
        if (cachedHotbarFields == null || cachedHotbarFields.length == 0) return;
        Object playerHolder = cachedPlayer != null ? cachedPlayer : cachedInventory;
        Object inventoryHolder = cachedInventory != null ? cachedInventory : cachedPlayer;
        for (Field f : cachedHotbarFields) {
            Object target = f.getDeclaringClass().isInstance(playerHolder) ? playerHolder : inventoryHolder;
            if (target != null) {
                setNumeric(f, target, value);
            }
        }
    }

    private static boolean isNumericField(Field f) {
        Class<?> t = f.getType();
        return t == float.class || t == double.class || t == int.class || t == long.class
                || Number.class.isAssignableFrom(t);
    }

    private static void setNumeric(Field f, Object target, Number value) throws IllegalAccessException {
        Class<?> t = f.getType();
        if (t == float.class) f.setFloat(target, value.floatValue());
        else if (t == double.class) f.setDouble(target, value.doubleValue());
        else if (t == int.class) f.setInt(target, value.intValue());
        else if (t == long.class) f.setLong(target, value.longValue());
        else f.set(target, value);
    }

    private long getWindowHandleFromFields(Object mc) {
        Object v = getFieldAny(mc, "windowHandle", "glfwWindow", "handle", "window", "mainWindow", "gameWindow");
        if (v instanceof Long) return (Long) v;
        if (v instanceof Number) return ((Number) v).longValue();
        return 0L;
    }

    private static Object getFieldAny(Object obj, String... names) {
        for (String n : names) {
            try {
                Field f;
                try { f = obj.getClass().getField(n); }
                catch (NoSuchFieldException e) { f = obj.getClass().getDeclaredField(n); f.setAccessible(true); }
                return f.get(obj);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Field findField(Class<?> c, String... names) {
        for (String n : names) {
            try { return c.getField(n); } catch (Throwable ignored) {}
            try { Field f = c.getDeclaredField(n); f.setAccessible(true); return f; } catch (Throwable ignored) {}
        }
        return null;
    }

    private Number computeZoomValue(Number original) {
        if (original == null) return zoomSettingValue;
        double value = original.doubleValue();
        if (value >= 0.0 && value <= 1.5) {
            return zoomSettingValue;
        }
        return ZOOM_FOV;
    }

    private void adjustZoomFromScroll(Object mc) {
        if (!isLwjgl2MouseAvailable()) return;

        clearMouseWheelInMinecraft(mc);
        int wheel = drainMouseWheelDelta();
        if (wheel == 0) return;

        int notches = wheel / MOUSE_WHEEL_TICK;
        if (notches == 0) notches = wheel > 0 ? 1 : -1;

        float delta = -ZOOM_FOV_SETTING_STEP * notches;
        zoomSettingValue = clamp(zoomSettingValue + delta, ZOOM_FOV_SETTING_MIN, ZOOM_FOV_SETTING_MAX);
        clearMouseWheelInMinecraft(mc);
    }

    private int drainMouseWheelDelta() {
        int total = 0;
        for (int i = 0; i < 8; i++) {
            int part = readMouseWheelDelta();
            if (part == 0) break;
            total += part;
        }
        return total;
    }

    private int readMouseWheelDelta() {
        try {
            Class<?> mouseClass = Class.forName("org.lwjgl.input.Mouse");
            return (Integer) mouseClass.getMethod("getDWheel").invoke(null);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private boolean isLwjgl2MouseAvailable() {
        if (lwjgl2MouseAvailable != null) return lwjgl2MouseAvailable.booleanValue();
        try {
            Class.forName("org.lwjgl.input.Mouse");
            lwjgl2MouseAvailable = Boolean.TRUE;
        } catch (Throwable ignored) {
            lwjgl2MouseAvailable = Boolean.FALSE;
        }
        return lwjgl2MouseAvailable.booleanValue();
    }

    private void clearMouseWheelInMinecraft(Object mc) {
        if (mc == null) return;
        String[] candidates = new String[] { "mouseWheel", "wheel", "scroll", "scrollWheel", "mouseWheelDelta" };
        for (String name : candidates) {
            try {
                Field f;
                try { f = mc.getClass().getDeclaredField(name); }
                catch (NoSuchFieldException e) { f = mc.getClass().getField(name); }
                f.setAccessible(true);
                if (f.getType() == int.class) {
                    f.setInt(mc, 0);
                } else if (Number.class.isAssignableFrom(f.getType())) {
                    f.set(mc, 0);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    private void logFovCandidates(Object mc) {
        try {
            System.out.println("[ZoomMod][diag] mc=" + mc.getClass().getName());
            if (cachedSettings != null) {
                System.out.println("[ZoomMod][diag] settings=" + cachedSettings.getClass().getName());
                for (Field f : cachedSettings.getClass().getDeclaredFields()) {
                    if (!isNumericField(f)) continue;
                    String n = f.getName().toLowerCase();
                    if (n.contains("fov") || n.contains("view")) {
                        f.setAccessible(true);
                        Object v = f.get(cachedSettings);
                        System.out.println("[ZoomMod][diag] settings field=" + f.getName() + " value=" + v);
                    }
                }
            }

            if (resolveRendererFields(mc)) {
                System.out.println("[ZoomMod][diag] renderer=" + cachedRenderer.getClass().getName());
                for (Field f : cachedRenderer.getClass().getDeclaredFields()) {
                    if (!isNumericField(f)) continue;
                    String n = f.getName().toLowerCase();
                    if (n.contains("fov") || n.contains("view")) {
                        f.setAccessible(true);
                        Object v = f.get(cachedRenderer);
                        System.out.println("[ZoomMod][diag] renderer field=" + f.getName() + " value=" + v);
                    }
                }
            } else {
                System.out.println("[ZoomMod][diag] renderer not found");
            }
        } catch (Throwable t) {
            System.out.println("[ZoomMod][diag] failed to log candidates: " + t);
        }
    }

    private boolean isInGui(Object mc) {
        Object screen = getFieldAny(mc, "currentScreen", "screen", "guiScreen", "currentGui");
        return screen != null;
    }
}
