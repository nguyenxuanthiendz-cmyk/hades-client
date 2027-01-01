package com.example.fpsboost;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.ParticleStatus;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class FpsBoostClient implements ClientModInitializer {

    // options đặt 260 = "Unlimited" (không giới hạn fps)
    private static final int UNCAPPED_FPS = 260;
    // chống bật/tắt lặp khi giữ phím (10 tick = 0.5s)
    private static final int COOLDOWN_TICKS = 10;

    private KeyMapping toggleKey;
    private Snapshot saved;   // null = boost đang tắt
    private int cooldown;

    private record Snapshot(int framerate, boolean entityShadows, ParticleStatus particles) {}

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("fpsboost", "main"));
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.fpsboost.toggle", InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, category));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        // thoát game khi đang boost: khôi phục trước khi options được lưu xuống đĩa
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> restore(mc, false));
    }

    private void onTick(Minecraft mc) {
        if (cooldown > 0) cooldown--;
        while (toggleKey.consumeClick()) {
            if (cooldown > 0) continue;
            cooldown = COOLDOWN_TICKS;
            if (saved == null) apply(mc);
            else restore(mc, true);
        }
    }

    private void apply(Minecraft mc) {
        Options o = mc.options;
        // lưu giá trị gốc để khôi phục đúng khi tắt
        saved = new Snapshot(o.framerateLimit.get(), o.entityShadows.get(), o.particles.get());

        o.framerateLimit.set(UNCAPPED_FPS);          // bỏ giới hạn fps
        o.entityShadows.set(false);                  // bóng thực thể tốn draw call
        o.particles.set(ParticleStatus.DECREASED);   // giảm bớt hạt, giữ hiệu ứng chính
        notify(mc, "FPS Boost: BẬT");
    }

    private void restore(Minecraft mc, boolean announce) {
        if (saved == null) return;
        Options o = mc.options;
        o.framerateLimit.set(saved.framerate());
        o.entityShadows.set(saved.entityShadows());
        o.particles.set(saved.particles());
        saved = null;
        if (announce) notify(mc, "FPS Boost: TẮT");
    }

    private static void notify(Minecraft mc, String text) {
        if (mc.gui != null && mc.player != null) {
            mc.gui.setOverlayMessage(Component.literal(text), false);
        }
    }
}
