package me.server.myth;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class MythClient implements ClientModInitializer {
    private boolean f5Down, altDown;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("myth", "abilities"));
        String[] names = {"tnt", "wind", "shields", "leap", "slam"};
        int[] codes = {GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_H, GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_K};
        KeyMapping[] keys = new KeyMapping[names.length];
        for (int i = 0; i < names.length; i++) {
            keys[i] = key(names[i], codes[i], category);
        }
        KeyMapping activate = key("activate", GLFW.GLFW_KEY_LEFT_ALT, category);

        // F5 بالسيف = تبدل المهارة (بلا سيف تبقى الكاميرا عادية)
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            boolean down = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_F5);
            if (holdsSword(client)) {
                while (client.options.keyTogglePerspective.consumeClick()) {
                    // ما نبدلوش الكاميرا
                }
                if (down && !f5Down && client.screen == null) send(10);
            }
            f5Down = down;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            for (int i = 0; i < keys.length; i++) {
                while (keys[i].consumeClick()) send(i);
            }
            boolean down = activate.isDown() && holdsSword(client);
            if (down && !altDown) send(11);
            if (!down && altDown) send(12);
            altDown = down;
        });
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.myth." + name, InputConstants.Type.KEYSYM, code, category));
    }

    private static void send(int ability) {
        ClientPlayNetworking.send(new AbilityPayload(ability));
    }

    private static boolean holdsSword(Minecraft client) {
        if (client.player == null) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(client.player.getMainHandItem().getItem());
        return id.getNamespace().equals("myth")
                && (id.getPath().equals("void_sword") || id.getPath().equals("soul_sword")
                || id.getPath().equals("storm_katana"));
    }
}
