package foodstackmod;

import dev.oldschool.api.IMod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * FoodStackMod - Forces specific food items to be stackable.
 *
 * Directly modifies the Item class's maxStackSize field to 64
 * for these food items: apples, porkchop, cooked porkchop,
 * fish, cooked fish, cookies, bread, and golden apples.
 */
public class FoodStackMod implements IMod {
    private boolean itemsPatched = false;

    // List of stackable food item IDs
    private static final int[] STACKABLE_FOOD_IDS = {
        260,  // Apple
        297,  // Bread
        319,  // Porkchop (raw)
        320,  // Cooked Porkchop
        322,  // Golden Apple
        349,  // Fish (raw)
        350,  // Cooked Fish
        357   // Cookie
    };

    @Override
    public void onInit(Object mc) {
        System.out.println("[FoodStackMod] Initializing - Making food items stackable...");

        // Patch items immediately on init
        patchFoodItems();

        System.out.println("[FoodStackMod] Food stacking enabled!");
    }

    @Override
    public void onTick(Object mc) {
        // Re-patch once per session after world loads (in case items are reset)
        if (!itemsPatched && mc != null) {
            try {
                Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");
                if (player != null) {
                    patchFoodItems();
                    itemsPatched = true;
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Patch all food items to be stackable by modifying Item class directly
     */
    private void patchFoodItems() {
        int patchedCount = 0;

        try {
            // Try multiple class names for Item
            String[] itemClassNames = {
                "net.minecraft.src.Item",
                "net.minecraft.item.Item",
                "Item",
                "ahh",  // Obfuscated name
                "aqj"   // Another obfuscated name
            };

            Class<?> itemClass = null;
            for (String className : itemClassNames) {
                try {
                    itemClass = Class.forName(className);
                    System.out.println("[FoodStackMod] Found Item class: " + className);
                    break;
                } catch (ClassNotFoundException ignored) {}
            }

            if (itemClass == null) {
                System.out.println("[FoodStackMod] ERROR: Could not find Item class!");
                return;
            }

            // Try to get itemsList array - check ALL static fields
            Object itemsList = null;
            for (Field f : itemClass.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    Object val = f.get(null);
                    if (val != null && val.getClass().isArray()) {
                        Object[] arr = (Object[]) val;
                        // Check if array is large enough to contain item IDs
                        if (arr.length > 400) {
                            itemsList = val;
                            System.out.println("[FoodStackMod] Found itemsList array field: " + f.getName() + " (length=" + arr.length + ")");
                            break;
                        }
                    }
                }
            }

            if (itemsList != null && itemsList.getClass().isArray()) {
                Object[] items = (Object[]) itemsList;

                for (int id : STACKABLE_FOOD_IDS) {
                    if (id >= 0 && id < items.length && items[id] != null) {
                        boolean success = forceSetMaxStackSize(items[id], 64);
                        if (success) {
                            patchedCount++;
                            System.out.println("[FoodStackMod] Patched item ID " + id + " -> stack 64");
                        } else {
                            System.out.println("[FoodStackMod] FAILED to patch item ID " + id);
                        }
                    } else {
                        System.out.println("[FoodStackMod] Item ID " + id + " not found in array");
                    }
                }
            } else {
                System.out.println("[FoodStackMod] Could not find itemsList array, trying alternate method...");

                // Try to get items through static item fields (like Item.apple)
                for (Field f : itemClass.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) &&
                        itemClass.isAssignableFrom(f.getType())) {
                        try {
                            f.setAccessible(true);
                            Object item = f.get(null);
                            if (item != null) {
                                String fieldName = f.getName().toLowerCase();
                                if (fieldName.contains("apple") || fieldName.contains("bread") ||
                                    fieldName.contains("pork") || fieldName.contains("fish") ||
                                    fieldName.contains("cookie") || fieldName.contains("golden")) {
                                    boolean success = forceSetMaxStackSize(item, 64);
                                    if (success) {
                                        patchedCount++;
                                        System.out.println("[FoodStackMod] Patched " + fieldName + " -> stack 64");
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable t) {
            System.out.println("[FoodStackMod] Error patching items: " + t.getMessage());
            t.printStackTrace();
        }

        System.out.println("[FoodStackMod] Patched " + patchedCount + " food items");
    }

    /**
     * Get an item by ID using static method
     */
    private Object getItemById(Class<?> itemClass, int id) {
        try {
            // Try static method getItemById
            Method m = itemClass.getDeclaredMethod("getItemById", int.class);
            m.setAccessible(true);
            return m.invoke(null, id);
        } catch (Throwable ignored) {}

        try {
            // Try itemsList array directly
            Field f = itemClass.getDeclaredField("itemsList");
            f.setAccessible(true);
            Object[] items = (Object[]) f.get(null);
            if (id >= 0 && id < items.length) {
                return items[id];
            }
        } catch (Throwable ignored) {}

        return null;
    }

    /**
     * Force set maxStackSize on an Item object by modifying the field directly
     * @return true if successfully patched
     */
    private boolean forceSetMaxStackSize(Object item, int size) {
        if (item == null) return false;

        boolean success = false;
        Class<?> clazz = item.getClass();

        // Try all possible field names for maxStackSize
        String[] fieldNames = {
            "maxStackSize", "field_77777_bU", "bU", "c", "d", "e"
        };

        // First pass: try known field names
        Class<?> searchClass = clazz;
        while (searchClass != null && searchClass != Object.class) {
            for (String name : fieldNames) {
                try {
                    Field field = searchClass.getDeclaredField(name);
                    if (field.getType() == int.class) {
                        field.setAccessible(true);
                        removeFinal(field);
                        int oldValue = field.getInt(item);
                        field.setInt(item, size);
                        int newValue = field.getInt(item);
                        if (newValue == size) {
                            System.out.println("[FoodStackMod]   Set " + name + ": " + oldValue + " -> " + newValue);
                            success = true;
                        }
                    }
                } catch (Throwable ignored) {}
            }
            searchClass = searchClass.getSuperclass();
        }

        // Second pass: find all int fields = 1 and set them to 64
        searchClass = clazz;
        while (searchClass != null && searchClass != Object.class) {
            for (Field field : searchClass.getDeclaredFields()) {
                if (field.getType() == int.class && !java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    try {
                        field.setAccessible(true);
                        int val = field.getInt(item);
                        if (val == 1) {
                            removeFinal(field);
                            field.setInt(item, size);
                            int newVal = field.getInt(item);
                            if (newVal == size) {
                                System.out.println("[FoodStackMod]   Set field " + field.getName() + ": 1 -> " + size);
                                success = true;
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
            searchClass = searchClass.getSuperclass();
        }

        return success;
    }

    /**
     * Remove final modifier from a field
     */
    private void removeFinal(Field field) {
        try {
            Field modifiersField = Field.class.getDeclaredField("modifiers");
            modifiersField.setAccessible(true);
            modifiersField.setInt(field, field.getModifiers() & ~Modifier.FINAL);
        } catch (Throwable ignored) {
            // Java 9+ may need different approach, but MC Oldschool uses Java 8
        }
    }

    /**
     * Get a static field from a class
     */
    private Object getStaticField(Class<?> clazz, String... names) {
        for (String name : names) {
            try {
                Field f = clazz.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(null);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private Object getFieldAny(Object obj, String... names) {
        if (obj == null) return null;
        Class<?> clazz = obj.getClass();

        while (clazz != null) {
            for (String name : names) {
                try {
                    Field f = clazz.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(obj);
                } catch (Throwable ignored) {}
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }
}
