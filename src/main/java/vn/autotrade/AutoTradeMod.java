package vn.autotrade;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class AutoTradeMod implements ClientModInitializer {
    public static Trader trader;
    public static FreeCam freeCam;
    public static KeyMapping openMenuKey; // tham số phím thứ 3 của MenuScreen là phím Free Cam

    @Override
    public void onInitializeClient() {
        KeyMapping menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Mo menu Hades Client", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT, KeyMapping.Category.MISC));
        KeyMapping camKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Hades Free Cam", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_V, KeyMapping.Category.MISC));
        KeyMapping lookKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Hades Free Look (giu)", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_LEFT_ALT, KeyMapping.Category.MISC));
        KeyMapping rotateKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Hades xoay ban thiet ke", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_R, KeyMapping.Category.MISC));
        trader = new Trader();
        freeCam = new FreeCam();
        openMenuKey = camKey;
        ClientTickEvents.START_CLIENT_TICK.register(freeCam::tick);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menuKey.consumeClick()) mc.setScreen(new MenuScreen(trader, freeCam, camKey));
            while (camKey.consumeClick()) freeCam.toggle(trader);
            if (trader.running) freeCam.off();
            trader.tick(mc);
            if (trader.running) Builder.INSTANCE.on = false;
            while (rotateKey.consumeClick()) Builder.INSTANCE.rotate();
            Builder.INSTANCE.tick(mc);
            FreeLook.tick(mc, lookKey);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("autotrade", "status"),
                (graphics, delta) -> {
                    freeCam.frame();
                    trader.drawHud(graphics);
                    Builder.INSTANCE.drawHud(graphics);
                });
        TitleFx.register();
        UseBlockCallback.EVENT.register(trader::markChest);
        UseBlockCallback.EVENT.register(Builder.INSTANCE::markSupply);
        UseBlockCallback.EVENT.register(Builder.INSTANCE::easy);
    }
}
