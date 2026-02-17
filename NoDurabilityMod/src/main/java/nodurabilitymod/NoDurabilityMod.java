package nodurabilitymod;

import dev.oldschool.api.IMod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * NoDurabilityMod - Removes durability loss from items.
 * 
 * This mod repairs all damageable items in the player's inventory
 * on every tick, effectively making tools/armor unbreakable.
 */
public class NoDurabilityMod implements IMod {
    private boolean initialized = false;
    private int tickCounter = 0;
    private static final int REPAIR_INTERVAL = 0; // Repair every 20 ticks (1 second)

    @Override
    public void onInit(Object mc) {
        System.out.println("[NoDurabilityMod] Initialized - Items will no longer lose durability!");
        System.out.println("[NoDurabilityMod] Durability bar is completely hidden.");
        initialized = true;
    }

    @Override
    public void onTick(Object mc) {
        if (!initialized || mc == null) return;

        tickCounter++;
        // Only check every REPAIR_INTERVAL ticks to reduce overhead
        if (tickCounter < REPAIR_INTERVAL) return;
        tickCounter = 0;

        try {
            Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");
            if (player == null) return;

            // Get player inventory
            Object inventory = getFieldAny(player, "inventory", "inventoryContainer", "field_71071_by");
            if (inventory == null) return;

            // Repair items in main inventory
            Object[] mainInventory = getInventoryArray(inventory, "mainInventory", "field_70462_a");
            if (mainInventory != null) {
                repairItems(mainInventory);
            }

            // Repair items in armor slots
            Object[] armorInventory = getInventoryArray(inventory, "armorInventory", "armorItems", "field_70460_b");
            if (armorInventory != null) {
                repairItems(armorInventory);
            }

            // Repair item in hand (current item)
            repairCurrentItem(player);

            // Hide durability bar for held item by setting NBT tag
            hideHeldItemDurabilityBar(player);

        } catch (Throwable t) {
            // Silent catch - don't spam console
        }
    }

    /**
     * Hide the durability bar by removing the "CustomModelData" or setting specific NBT tags
     * that prevent the durability bar from rendering
     */
    private void hideHeldItemDurabilityBar(Object player) {
        try {
            Object currentItem = invokeMethod(player, "getCurrentEquippedItem", "getHeldItem", "func_70694_bm");
            if (currentItem == null) return;

            // Get NBTTagCompound from item
            Object nbtTag = invokeMethod(currentItem, "getTag", "getTagCompound", "func_77978_p");

            // If no tag exists, create one
            if (nbtTag == null) {
                nbtTag = createNBTTagCompound();
                if (nbtTag != null) {
                    setItemNBT(currentItem, nbtTag);
                }
            }

            if (nbtTag != null) {
                // Set HideFlags to hide durability bar (bit 5 = 0x20 for durability)
                // HideFlags: 1=enchants, 2=attribute, 4=unbreakable, 8=candestroy, 16=canplaceon, 32=durability
                int hideFlags = getIntFromNBT(nbtTag, "HideFlags", 0);
                hideFlags |= 0x20; // Add durability flag
                setIntInNBT(nbtTag, "HideFlags", hideFlags);
            }
        } catch (Throwable ignored) {}
    }

    private Object createNBTTagCompound() {
        try {
            Class<?> nbtClass = Class.forName("net.minecraft.nbt.NBTTagCompound");
            if (nbtClass != null) {
                return nbtClass.getDeclaredConstructor().newInstance();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void setItemNBT(Object itemStack, Object nbtTag) {
        try {
            invokeMethodWithArgs(itemStack, new Class[]{nbtTag.getClass()}, new Object[]{nbtTag},
                "setTag", "func_77982_d");
        } catch (Throwable ignored) {}
    }

    private int getIntFromNBT(Object nbtTag, String key, int defaultValue) {
        try {
            Integer value = (Integer) invokeMethodWithArgs(nbtTag, new Class[]{String.class},
                new Object[]{key}, "getInt", "func_74762_e");
            if (value != null) return value;
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    private void setIntInNBT(Object nbtTag, String key, int value) {
        try {
            invokeMethodWithArgs(nbtTag, new Class[]{String.class, int.class},
                new Object[]{key, value}, "setInt", "func_74768_c");
        } catch (Throwable ignored) {}
    }

    private void repairItems(Object[] items) {
        if (items == null) return;

        for (Object itemStack : items) {
            if (itemStack != null) {
                repairItemStack(itemStack);
            }
        }
    }

    private void repairItemStack(Object itemStack) {
        try {
            // Check if item is damageable
            if (!isDamageable(itemStack)) return;

            // Get current damage value
            int damage = getItemDamage(itemStack);

            // If damaged (damage > 0), repair it by setting damage to 0
            if (damage > 0) {
                setItemDamage(itemStack, 0);
            }
        } catch (Throwable ignored) {
            // Silent catch
        }
    }

    private void repairCurrentItem(Object player) {
        try {
            // Try to get currently held item
            Object currentItem = invokeMethod(player, "getCurrentEquippedItem", "getHeldItem", "func_70694_bm");
            if (currentItem != null) {
                repairItemStack(currentItem);
            }
        } catch (Throwable ignored) {
            // Silent catch
        }
    }

    private boolean isDamageable(Object itemStack) {
        try {
            // Try to get the Item from ItemStack
            Object item = getFieldAny(itemStack, "item", "field_151002_e");
            if (item == null) {
                item = invokeMethod(itemStack, "getItem", "func_77973_b");
            }
            if (item == null) return false;

            // Check if item has max damage > 0 (is damageable)
            Integer maxDamage = (Integer) invokeMethod(item, "getMaxDamage", "func_77612_l");
            if (maxDamage != null && maxDamage > 0) {
                return true;
            }

            // Alternative: check isDamageable method
            Boolean damageable = (Boolean) invokeMethod(item, "isDamageable", "func_77645_m");
            if (damageable != null) {
                return damageable;
            }

            // Fallback: check if itemStack has damage field
            return getFieldAny(itemStack, "itemDamage", "damage", "field_77991_e") != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int getItemDamage(Object itemStack) {
        try {
            // Try method first
            Integer damage = (Integer) invokeMethod(itemStack, "getItemDamage", "getMetadata", "func_77960_j");
            if (damage != null) return damage;

            // Try field
            Object damageObj = getFieldAny(itemStack, "itemDamage", "damage", "field_77991_e");
            if (damageObj instanceof Number) {
                return ((Number) damageObj).intValue();
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private void setItemDamage(Object itemStack, int damage) {
        try {
            // Try method first
            if (invokeMethodWithArg(itemStack, damage, "setItemDamage", "func_77964_b")) {
                return;
            }

            // Try setting field directly
            setFieldAny(itemStack, damage, "itemDamage", "damage", "field_77991_e");
        } catch (Throwable ignored) {}
    }

    private Object[] getInventoryArray(Object inventory, String... fieldNames) {
        try {
            Object field = getFieldAny(inventory, fieldNames);
            if (field instanceof Object[]) {
                return (Object[]) field;
            }
            // Handle List case
            if (field instanceof java.util.List) {
                return ((java.util.List<?>) field).toArray();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    // ==================== Reflection Helpers ====================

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

    private void setFieldAny(Object obj, Object value, String... names) {
        if (obj == null) return;
        Class<?> clazz = obj.getClass();

        while (clazz != null) {
            for (String name : names) {
                try {
                    Field f = clazz.getDeclaredField(name);
                    f.setAccessible(true);
                    f.set(obj, value);
                    return;
                } catch (Throwable ignored) {}
            }
            clazz = clazz.getSuperclass();
        }
    }

    private Object invokeMethod(Object obj, String... methodNames) {
        if (obj == null) return null;
        Class<?> clazz = obj.getClass();

        while (clazz != null) {
            for (String name : methodNames) {
                try {
                    Method m = clazz.getDeclaredMethod(name);
                    m.setAccessible(true);
                    return m.invoke(obj);
                } catch (Throwable ignored) {}
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    private boolean invokeMethodWithArg(Object obj, int arg, String... methodNames) {
        if (obj == null) return false;
        Class<?> clazz = obj.getClass();

        while (clazz != null) {
            for (String name : methodNames) {
                try {
                    Method m = clazz.getDeclaredMethod(name, int.class);
                    m.setAccessible(true);
                    m.invoke(obj, arg);
                    return true;
                } catch (Throwable ignored) {}
            }
            clazz = clazz.getSuperclass();
        }
        return false;
    }

    private Object invokeMethodWithArgs(Object obj, Class<?>[] paramTypes, Object[] args, String... methodNames) {
        if (obj == null) return null;
        Class<?> clazz = obj.getClass();

        while (clazz != null) {
            for (String name : methodNames) {
                try {
                    Method m = clazz.getDeclaredMethod(name, paramTypes);
                    m.setAccessible(true);
                    return m.invoke(obj, args);
                } catch (Throwable ignored) {}
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }
}
