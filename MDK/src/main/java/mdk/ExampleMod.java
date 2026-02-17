package mdk;

import dev.reforged.api.IMod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Example mod for OldschoolReforged.
 * This demonstrates the basic structure of a mod.
 */
public class ExampleMod implements IMod {
    private int ticks = 0;
    private boolean saidHello = false;

    @Override
    public void onInit(Object mc) throws Exception {
        System.out.println("[ExampleMod] init!");
    }

    @Override
    public void onTick(Object mc) throws Exception {
        if (mc == null) return;

        ticks++;

        Object player = getFieldAny(mc, "thePlayer", "player", "playerSP");
        if (player == null) return;

        if (!saidHello) {
            chatPlayer(player, "Hello from ExampleMod!");
            saidHello = true;
        }

        if (ticks % 100 == 0) {
            Object x = getFieldAny(player, "posX");
            Object y = getFieldAny(player, "posY");
            Object z = getFieldAny(player, "posZ");
            chatPlayer(player, "XYZ: " + x + " " + y + " " + z);
        }
    }

    private static void chatPlayer(Object player, String msg) {
        try {
            Method m = player.getClass().getMethod("addChatMessage", String.class);
            m.invoke(player, msg);
        } catch (Throwable t) {
            System.out.println("[ExampleMod] chat failed: " + t);
        }
    }

    private static Object getFieldAny(Object obj, String... names) throws Exception {
        for (String name : names) {
            try {
                Field f = obj.getClass().getField(name);
                return f.get(obj);
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }
}
