package vn.autotrade;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;

/** Hiệu ứng động trên màn hình chính: cánh hoa rơi, đom đóm, mèo đi dạo. */
final class TitleFx {
    static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof TitleScreen) {
                ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> draw(g, s.width, s.height));
            }
        });
    }

    private static void draw(GuiGraphics g, int w, int h) {
        long t = System.currentTimeMillis();
        for (int i = 0; i < 34; i++) { // cánh hoa rơi lắc lư
            int x = (int) ((i * 131 + t / (38 + i % 5 * 9) + 14 * Math.sin(t / 700.0 + i)) % (w + 20)) - 10;
            int y = (int) ((i * 83 + t / (26 + i % 7 * 6)) % (h + 20)) - 10;
            int size = 3 + i % 3;
            MenuScreen.box(g, x, y, size + 1, size - 1, i % 3 == 0 ? 0xE0FFD6E4 : 0xD0F59BBE);
        }
        for (int i = 0; i < 12; i++) { // đom đóm nhấp nháy
            int x = (int) (i * 97 % w + 18 * Math.sin(t / 1300.0 + i * 2));
            int y = (int) (h * 0.7 + i * 23 % (h / 4 + 1) + 10 * Math.sin(t / 900.0 + i));
            int a = 40 + (int) (170 * Math.abs(Math.sin(t / 600.0 + i)));
            MenuScreen.box(g, x - 2, y - 2, 6, 6, (a / 4) << 24 | 0xFFF2A0);
            MenuScreen.box(g, x, y, 2, 2, a << 24 | 0xFFF7B8);
        }
        int span = w + 60, x = (int) (t / 45 % span) - 30, y = h - 22, ink = 0xFF2E2034;
        MenuScreen.box(g, x, y, 16, 9, ink);
        MenuScreen.box(g, x + 11, y - 6, 11, 11, ink);
        g.fill(x + 13, y - 9, x + 15, y - 5, ink);
        g.fill(x + 19, y - 9, x + 21, y - 5, ink);
        g.fill(x + 17, y - 2, x + 19, y, 0xFFFFD96A);
        int wag = (int) (2 * Math.sin(t / 220.0));
        g.fill(x - 3, y - 4 + wag, x - 1, y + 4, ink);
        int step = (int) (t / 160 % 2);
        g.fill(x + 2 + step, y + 8, x + 4 + step, y + 12, ink);
        g.fill(x + 12 - step, y + 8, x + 14 - step, y + 12, ink);
    }
}
