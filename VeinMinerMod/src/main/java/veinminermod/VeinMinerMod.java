package veinminermod;

import dev.oldschool.api.IMod;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * VeinMinerMod - Mine entire ore veins while sneaking (Shift).
 * 
 * When the player holds Shift and mines an ore block, all connected
 * ore blocks of the same type will be mined automatically.
 * Uses 1 extra durability per block in the vein.
 */
public class VeinMinerMod implements IMod {
    private boolean initialized = false;
    
    // Ore block IDs (from old Minecraft)
    private static final Set<Integer> ORE_BLOCK_IDS = new HashSet<>(Arrays.asList(
        14,  // Gold Ore
        15,  // Iron Ore
        16,  // Coal Ore
        21,  // Lapis Ore
        56,  // Diamond Ore
        73,  // Redstone Ore
        74   // Redstone Ore (lit)
    ));

    // Ore drop mappings: blockId -> [itemId, minCount, maxCount]
    // Iron and Gold drop themselves (need smelting)
    // Coal, Diamond, Redstone, Lapis drop items
    private static final Map<Integer, int[]> ORE_DROPS = new HashMap<>();
    static {
        ORE_DROPS.put(14, new int[]{14, 1, 1});   // Gold Ore -> Gold Ore block (needs smelting)
        ORE_DROPS.put(15, new int[]{15, 1, 1});   // Iron Ore -> Iron Ore block (needs smelting)
        ORE_DROPS.put(16, new int[]{263, 1, 1});  // Coal Ore -> Coal (itemId 263)
        ORE_DROPS.put(21, new int[]{351, 4, 8});  // Lapis Ore -> Lapis Lazuli dye (itemId 351, damage 4) - drops 4-8
        ORE_DROPS.put(56, new int[]{264, 1, 1});  // Diamond Ore -> Diamond (itemId 264)
        ORE_DROPS.put(73, new int[]{331, 4, 5});  // Redstone Ore -> Redstone dust (itemId 331) - drops 4-5
        ORE_DROPS.put(74, new int[]{331, 4, 5});  // Redstone Ore (lit) -> Redstone dust
    }

    // Track the block player is mining (while holding attack button)
    private int miningBlockX = Integer.MIN_VALUE;
    private int miningBlockY = Integer.MIN_VALUE;
    private int miningBlockZ = Integer.MIN_VALUE;
    private int miningBlockId = 0;
    private boolean wasMiningOre = false;

    // Cooldown to prevent rapid re-triggering
    private long lastVeinMineTime = 0;
    private static final long VEIN_MINE_COOLDOWN = 500; // ms

    // Max blocks to mine in one vein (prevent lag)
    private static final int MAX_VEIN_SIZE = 64;

    private boolean debugPrinted = false;


    @Override
    public void onInit(Object mc) {
        System.out.println("[VeinMinerMod] Initialized - Hold Shift while mining ore to mine entire vein!");
        initialized = true;
    }

    @Override
    public void onTick(Object mc) {
        if (!initialized || mc == null) return;
        
        try {
            Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");
            if (player == null) return;
            
            Object world = getFieldAny(mc, "theWorld", "world", "worldClient");
            if (world == null) return;
            
            // Check if player is sneaking (holding Shift)
            boolean isSneaking = isPlayerSneaking(player);

            // Get the block player is looking at
            Object objectMouseOver = getFieldAny(mc, "objectMouseOver", "pointedEntity", "rayTrace");

            // Debug: print all fields of objectMouseOver once
            if (!debugPrinted && objectMouseOver != null) {
                debugPrinted = true;
                System.out.println("[VeinMinerMod] objectMouseOver class: " + objectMouseOver.getClass().getName());
                for (java.lang.reflect.Field f : objectMouseOver.getClass().getDeclaredFields()) {
                    f.setAccessible(true);
                    try {
                        System.out.println("[VeinMinerMod]   Field: " + f.getName() + " = " + f.get(objectMouseOver));
                    } catch (Exception e) {}
                }
            }

            // When sneaking and looking at an ore, start tracking it
            // But only if we're not already tracking another ore
            if (isSneaking && objectMouseOver != null && !wasMiningOre) {
                int[] blockPos = getBlockPosFromRayTrace(objectMouseOver);
                if (blockPos != null) {
                    int x = blockPos[0];
                    int y = blockPos[1];
                    int z = blockPos[2];
                    int blockId = getBlockIdAt(world, x, y, z);

                    // If looking at an ore, track it
                    if (ORE_BLOCK_IDS.contains(blockId)) {
                        System.out.println("[VeinMinerMod] Tracking ore at " + x + "," + y + "," + z + " (ID " + blockId + ")");
                        // Start tracking this ore block
                        miningBlockX = x;
                        miningBlockY = y;
                        miningBlockZ = z;
                        miningBlockId = blockId;
                        wasMiningOre = true;
                    }
                }
            }

            // If we're tracking a mining block, check if it was broken
            if (wasMiningOre && miningBlockId != 0) {
                int currentBlockId = getBlockIdAt(world, miningBlockX, miningBlockY, miningBlockZ);


                // The block was broken (now air)
                if (currentBlockId == 0) {
                    // Check if still sneaking and cooldown
                    if (isSneaking) {
                        long now = System.currentTimeMillis();
                        if (now - lastVeinMineTime > VEIN_MINE_COOLDOWN) {
                            lastVeinMineTime = now;

                            // The ore was broken! Mine the vein
                            System.out.println("[VeinMinerMod] Ore broken at " + miningBlockX + "," + miningBlockY + "," + miningBlockZ + " (ID " + miningBlockId + ") - mining vein!");
                            mineVein(mc, world, player, miningBlockX, miningBlockY, miningBlockZ, miningBlockId);
                        }
                    }

                    // Reset tracking
                    resetMiningTracking();
                }
            }

            // Reset tracking when player stops sneaking
            if (!isSneaking && wasMiningOre) {
                resetMiningTracking();
            }

        } catch (Throwable t) {
            // Debug output
            System.out.println("[VeinMinerMod] Error: " + t.getMessage());
        }
    }
    
    /**
     * Reset mining tracking state
     */
    private void resetMiningTracking() {
        miningBlockX = Integer.MIN_VALUE;
        miningBlockY = Integer.MIN_VALUE;
        miningBlockZ = Integer.MIN_VALUE;
        miningBlockId = 0;
        wasMiningOre = false;
    }


    /**
     * Mine all connected ore blocks of the same type
     */
    private void mineVein(Object mc, Object world, Object player, int startX, int startY, int startZ, int oreBlockId) {
        // BFS to find all connected ore blocks
        Queue<int[]> toCheck = new LinkedList<>();
        Set<String> visited = new HashSet<>();
        List<int[]> toMine = new ArrayList<>();
        
        // Start from adjacent blocks (the original block is already mined)
        int[][] directions = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
        };
        
        // Add starting position as visited
        visited.add(startX + "," + startY + "," + startZ);

        // Check all neighbors of the broken block
        for (int[] dir : directions) {
            int nx = startX + dir[0];
            int ny = startY + dir[1];
            int nz = startZ + dir[2];

            String key = nx + "," + ny + "," + nz;
            if (!visited.contains(key)) {
                visited.add(key);
                int neighborBlockId = getBlockIdAt(world, nx, ny, nz);
                if (neighborBlockId == oreBlockId) {
                    toCheck.add(new int[]{nx, ny, nz});
                }
            }
        }

        // BFS to find all connected ores
        while (!toCheck.isEmpty() && toMine.size() < MAX_VEIN_SIZE) {
            int[] pos = toCheck.poll();
            int x = pos[0], y = pos[1], z = pos[2];
            
            int blockId = getBlockIdAt(world, x, y, z);
            if (blockId == oreBlockId) {
                toMine.add(pos);

                // Check adjacent blocks
                for (int[] dir : directions) {
                    int nx = x + dir[0];
                    int ny = y + dir[1];
                    int nz = z + dir[2];

                    String key = nx + "," + ny + "," + nz;
                    if (!visited.contains(key)) {
                        visited.add(key);
                        int neighborBlockId = getBlockIdAt(world, nx, ny, nz);
                        if (neighborBlockId == oreBlockId) {
                            toCheck.add(new int[]{nx, ny, nz});
                        }
                    }
                }
            }
        }

        if (toMine.isEmpty()) {
            System.out.println("[VeinMinerMod] No connected ore blocks found");
            return;
        }

        System.out.println("[VeinMinerMod] Found " + toMine.size() + " connected ore blocks");
        
        // Get held item for durability damage
        Object heldItem = getHeldItem(player);

        // Track min/max coordinates for render update
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        // Mine each block
        for (int[] pos : toMine) {
            boolean broken = breakBlock(world, player, pos[0], pos[1], pos[2]);

            // Damage tool by 1 for each block
            if (broken && heldItem != null) {
                damageItem(heldItem, 1, player);
            }

            // Track bounds
            minX = Math.min(minX, pos[0]);
            minY = Math.min(minY, pos[1]);
            minZ = Math.min(minZ, pos[2]);
            maxX = Math.max(maxX, pos[0]);
            maxY = Math.max(maxY, pos[1]);
            maxZ = Math.max(maxZ, pos[2]);
        }

        // Force render update for the entire affected area
        markRangeForRenderUpdate(mc, minX - 1, minY - 1, minZ - 1, maxX + 1, maxY + 1, maxZ + 1);

        System.out.println("[VeinMinerMod] Mined " + toMine.size() + " blocks in vein");
    }

    /**
     * Mark a range of blocks for render update via RenderGlobal
     */
    private void markRangeForRenderUpdate(Object mc, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        Object renderGlobal = null;
        try {
            // Get renderGlobal from mc
            renderGlobal = getFieldAny(mc, "renderGlobal", "worldRenderer", "field_71438_f");
        } catch (Throwable ignored) {}

        // Method 1: Range update via renderGlobal.markBlocksForUpdate
        if (renderGlobal != null) {
            try {
                invokeMethod(renderGlobal, new Class[]{int.class, int.class, int.class, int.class, int.class, int.class},
                    new Object[]{minX, minY, minZ, maxX, maxY, maxZ},
                    "markBlocksForUpdate", "markBlockRangeForRenderUpdate", "func_72725_b", "markRangeForRenderUpdate");
            } catch (Throwable ignored) {}
        }

        // Method 2: Update each individual block via renderGlobal.markBlockNeedsUpdate
        if (renderGlobal != null) {
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        try {
                            invokeMethod(renderGlobal, new Class[]{int.class, int.class, int.class},
                                new Object[]{x, y, z},
                                "markBlockNeedsUpdate", "markBlockForUpdate", "markBlockForRenderUpdate",
                                "func_72725_b", "updateBlock");
                        } catch (Throwable ignored) {}
                    }
                }
            }
        }

        // Method 3: Through world.markBlockRangeForRenderUpdate
        try {
            Object world = getFieldAny(mc, "theWorld", "world", "worldClient");
            if (world != null) {
                invokeMethod(world, new Class[]{int.class, int.class, int.class, int.class, int.class, int.class},
                    new Object[]{minX, minY, minZ, maxX, maxY, maxZ},
                    "markBlockRangeForRenderUpdate", "markBlocksDirtyVertical", "func_147458_c");
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Get block ID at position
     */
    private int getBlockIdAt(Object world, int x, int y, int z) {
        try {
            // Try getBlockId method (old MC)
            Object blockId = invokeMethod(world, new Class[]{int.class, int.class, int.class},
                new Object[]{x, y, z}, "getBlockId", "func_72798_a", "a");
            if (blockId instanceof Number) {
                return ((Number) blockId).intValue();
            }
        } catch (Throwable ignored) {}
        return 0;
    }
    
    /**
     * Break a block at position and drop items
     */
    private boolean breakBlock(Object world, Object player, int x, int y, int z) {
        try {
            // Get block ID first
            int blockId = getBlockIdAt(world, x, y, z);
            if (blockId == 0) return false;

            // Try to drop block items BEFORE removing the block
            dropBlockItems(world, player, x, y, z, blockId);

            // Set block to air - try multiple methods
            boolean success = false;

            // Method 1: setBlockAndMetadataWithNotify (x, y, z, blockId, metadata) - very common in old MC
            try {
                Object result = invokeMethod(world, new Class[]{int.class, int.class, int.class, int.class, int.class},
                    new Object[]{x, y, z, 0, 0}, "setBlockAndMetadataWithNotify", "setBlockMetadataWithNotify");
                if (result instanceof Boolean && (Boolean) result) {
                    success = true;
                }
            } catch (Throwable ignored) {}

            // Method 2: setBlockWithNotify (x, y, z, blockId)
            if (!success) {
                try {
                    Object result = invokeMethod(world, new Class[]{int.class, int.class, int.class, int.class},
                        new Object[]{x, y, z, 0}, "setBlockWithNotify");
                    if (result instanceof Boolean && (Boolean) result) {
                        success = true;
                    }
                } catch (Throwable ignored) {}
            }

            // Method 3: setBlock with 5 params (x, y, z, blockId, flags)
            if (!success) {
                try {
                    Object result = invokeMethod(world, new Class[]{int.class, int.class, int.class, int.class, int.class},
                        new Object[]{x, y, z, 0, 3}, "setBlock", "func_72921_c");
                    if (result instanceof Boolean) {
                        success = (Boolean) result;
                    } else if (result != null) {
                        success = true;
                    }
                } catch (Throwable ignored) {}
            }

            // Method 4: setBlock with 4 params (x, y, z, blockId)
            if (!success) {
                try {
                    Object result = invokeMethod(world, new Class[]{int.class, int.class, int.class, int.class},
                        new Object[]{x, y, z, 0}, "setBlock", "b");
                    if (result instanceof Boolean) {
                        success = (Boolean) result;
                    } else if (result != null) {
                        success = true;
                    }
                } catch (Throwable ignored) {}
            }

            return success;
        } catch (Throwable t) {
            System.out.println("[VeinMinerMod] Failed to break block: " + t.getMessage());
        }
        return false;
    }


    /**
     * Drop items for the broken block
     */
    private void dropBlockItems(Object world, Object player, int x, int y, int z, int blockId) {
        try {
            // Use hardcoded ore drops for reliability
            int[] dropInfo = ORE_DROPS.get(blockId);

            int droppedItemId;
            int dropCount;
            int metadata = 0;

            if (dropInfo != null) {
                droppedItemId = dropInfo[0];
                int minCount = dropInfo[1];
                int maxCount = dropInfo[2];

                // Random count between min and max
                java.util.Random rand = new java.util.Random();
                dropCount = minCount + (maxCount > minCount ? rand.nextInt(maxCount - minCount + 1) : 0);

                // Special case for Lapis - needs metadata 4 (blue dye)
                if (blockId == 21) {
                    metadata = 4;
                }
            } else {
                // Fallback for non-ore blocks: drop the block itself
                droppedItemId = blockId;
                dropCount = 1;
            }

            if (droppedItemId <= 0 || dropCount <= 0) {
                return;
            }

            System.out.println("[VeinMinerMod] Dropping itemId=" + droppedItemId + " x" + dropCount + " at " + x + "," + y + "," + z);

            // Create ItemStack and spawn as entity
            spawnItemEntity(world, x, y, z, droppedItemId, dropCount, metadata);

        } catch (Throwable t) {
            System.out.println("[VeinMinerMod] dropBlockItems error: " + t.getMessage());
        }
    }

    /**
     * Spawn an item entity in the world
     */
    private void spawnItemEntity(Object world, int x, int y, int z, int itemId, int count, int metadata) {
        try {
            // Create ItemStack
            Class<?> itemStackClass = Class.forName("net.minecraft.src.ItemStack");
            Object itemStack = null;

            // Try constructor ItemStack(int itemId, int count, int damage)
            try {
                itemStack = itemStackClass.getConstructor(int.class, int.class, int.class)
                    .newInstance(itemId, count, metadata);
            } catch (Throwable ignored) {}

            // Try constructor ItemStack(int itemId, int count)
            if (itemStack == null) {
                try {
                    itemStack = itemStackClass.getConstructor(int.class, int.class)
                        .newInstance(itemId, count);
                } catch (Throwable ignored) {}
            }

            if (itemStack == null) {
                System.out.println("[VeinMinerMod] Failed to create ItemStack for itemId=" + itemId);
                return;
            }

            // Create EntityItem
            Class<?> entityItemClass = Class.forName("net.minecraft.src.EntityItem");
            Object entityItem = null;

            // Add small random offset to prevent items spawning at exact same position
            java.util.Random rand = new java.util.Random();
            double offsetX = x + 0.5 + (rand.nextDouble() - 0.5) * 0.5;
            double offsetY = y + 0.5;
            double offsetZ = z + 0.5 + (rand.nextDouble() - 0.5) * 0.5;

            // Constructor: EntityItem(World, double x, double y, double z, ItemStack)
            try {
                entityItem = entityItemClass.getConstructor(world.getClass(), double.class, double.class, double.class, itemStackClass)
                    .newInstance(world, offsetX, offsetY, offsetZ, itemStack);
            } catch (Throwable ignored) {}

            // Try with base World class
            if (entityItem == null) {
                try {
                    Class<?> worldClass = Class.forName("net.minecraft.src.World");
                    entityItem = entityItemClass.getConstructor(worldClass, double.class, double.class, double.class, itemStackClass)
                        .newInstance(world, offsetX, offsetY, offsetZ, itemStack);
                } catch (Throwable ignored) {}
            }

            if (entityItem == null) {
                System.out.println("[VeinMinerMod] Failed to create EntityItem");
                return;
            }

            // Add random velocity like normal drops
            try {
                setFieldAny(entityItem, rand.nextGaussian() * 0.05, "motionX", "field_70159_w");
                setFieldAny(entityItem, rand.nextGaussian() * 0.05 + 0.2, "motionY", "field_70181_x");
                setFieldAny(entityItem, rand.nextGaussian() * 0.05, "motionZ", "field_70179_y");
            } catch (Throwable ignored) {}

            // Spawn entity in world
            Object spawnResult = invokeMethod(world, new Class[]{Class.forName("net.minecraft.src.Entity")},
                new Object[]{entityItem},
                "spawnEntityInWorld", "addEntity", "func_72838_d");

            if (spawnResult == null || (spawnResult instanceof Boolean && !(Boolean)spawnResult)) {
                // Try alternative spawn method
                invokeMethod(world, new Class[]{Class.forName("net.minecraft.src.Entity")},
                    new Object[]{entityItem},
                    "entityJoinedWorld", "onEntityAdded", "addEntityToWorld");
            }

        } catch (Throwable t) {
            System.out.println("[VeinMinerMod] spawnItemEntity error: " + t.getMessage());
        }
    }
    
    /**
     * Damage the held item
     */
    private void damageItem(Object itemStack, int amount, Object player) {
        try {
            // Directly modify itemDamage field
            Object currentDamage = getFieldAny(itemStack, "itemDamage", "field_77991_e", "damage");
            if (currentDamage instanceof Number) {
                int newDamage = ((Number) currentDamage).intValue() + amount;
                setFieldAny(itemStack, newDamage, "itemDamage", "field_77991_e", "damage");
            }
        } catch (Throwable ignored) {}
    }
    
    /**
     * Get the item player is holding
     */
    private Object getHeldItem(Object player) {
        try {
            Object result = invokeMethod(player, "getCurrentEquippedItem", "getHeldItem", "func_70694_bm");
            if (result != null) return result;

            // Try through inventory
            Object inventory = getFieldAny(player, "inventory");
            if (inventory != null) {
                result = invokeMethod(inventory, "getCurrentItem", "getStackInSlot");
                if (result != null) return result;
            }
        } catch (Throwable ignored) {}
        return null;
    }
    
    /**
     * Check if player is sneaking
     */
    private boolean isPlayerSneaking(Object player) {
        // Check keyboard directly - most reliable
        try {
            long window = GLFW.glfwGetCurrentContext();
            if (window != 0L) {
                return GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS ||
                       GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
            }
        } catch (Throwable ignored) {}

        // Fallback: try method
        try {
            Object sneaking = invokeMethod(player, "isSneaking", "func_70093_af");
            if (sneaking instanceof Boolean) {
                return (Boolean) sneaking;
            }
        } catch (Throwable ignored) {}

        return false;
    }
    
    /**
     * Get block position from ray trace result
     */
    private int[] getBlockPosFromRayTrace(Object rayTrace) {
        try {
            // Try many possible field names for coordinates
            Object bx = getFieldAny(rayTrace, "blockX", "field_72311_a", "x", "xCoord", "posX", "hitX");
            Object by = getFieldAny(rayTrace, "blockY", "field_72312_b", "y", "yCoord", "posY", "hitY");
            Object bz = getFieldAny(rayTrace, "blockZ", "field_72309_c", "z", "zCoord", "posZ", "hitZ");

            if (bx instanceof Number && by instanceof Number && bz instanceof Number) {
                return new int[]{
                    ((Number) bx).intValue(),
                    ((Number) by).intValue(),
                    ((Number) bz).intValue()
                };
            }

            // Try Vec3 hitVec and convert
            Object hitVec = getFieldAny(rayTrace, "hitVec", "hitVector", "pos");
            if (hitVec != null) {
                Object hx = getFieldAny(hitVec, "x", "xCoord", "posX");
                Object hy = getFieldAny(hitVec, "y", "yCoord", "posY");
                Object hz = getFieldAny(hitVec, "z", "zCoord", "posZ");

                if (hx instanceof Number && hy instanceof Number && hz instanceof Number) {
                    return new int[]{
                        (int) Math.floor(((Number) hx).doubleValue()),
                        (int) Math.floor(((Number) hy).doubleValue()),
                        (int) Math.floor(((Number) hz).doubleValue())
                    };
                }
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
    
    private Object invokeMethod(Object obj, Class<?>[] paramTypes, Object[] args, String... methodNames) {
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
