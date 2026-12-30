package vn.autotrade;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Cảnh nền phủ kín màn hình: giờ trong ngày, 4 mùa, thời tiết, cây cổ thụ và cô bé đi dạo. */
final class Scenery {
    static int season, weather, hour; // 0 = tự động
    static final String[] SEASON = {"Tự động", "Xuân", "Hạ", "Thu", "Đông"};
    static final String[] WEATHER = {"Tự động", "Trời quang", "Mưa", "Giông bão"};
    static final String[] HOUR = {"Theo đồng hồ", "Bình minh", "Ban ngày", "Hoàng hôn", "Ban đêm"};

    static int season() { return season > 0 ? season - 1 : (int) (System.currentTimeMillis() / 12000 % 4); }

    private static int weather() {
        if (weather > 0) return weather - 1;
        int step = (int) (System.currentTimeMillis() / 13000 % 5);
        return step == 3 ? 1 : step == 4 ? 2 : 0;
    }

    private static int time() {
        if (hour > 0) return hour - 1;
        int h = LocalTime.now().getHour();
        return h >= 5 && h < 8 ? 0 : h >= 8 && h < 17 ? 1 : h >= 17 && h < 19 ? 2 : 3;
    }

    private static void disc(GuiGraphics g, int x, int y, int r, int color) {
        for (int dy = -r; dy <= r; dy += 2) {
            int dx = (int) Math.sqrt(r * r - dy * dy);
            g.fill(x - dx, y + dy, x + dx, y + dy + 2, color);
        }
    }

    static void draw(GuiGraphics g, Font font, int w, int h) {
        long t = System.currentTimeMillis();
        int s = season(), sky = weather(), day = time(), ground = h - 22;
        int[] top = {0xFF6B5B95, 0xFF5AB4F0, 0xFF5B3A78, 0xFF0D1030};
        int[] low = {0xFFFFC3A0, 0xFFD4F1FF, 0xFFFF8E53, 0xFF2D3A70};
        g.fillGradient(0, 0, w, h, top[day], low[day]);
        if (day == 3) {
            for (int i = 0; i < 70; i++) {
                if ((t / 400 + i) % 9 != 0) g.fill(i * 137 % w, i * 53 % (h / 2), i * 137 % w + 1, i * 53 % (h / 2) + 1, 0xFFFFFFFF);
            }
        }
        if (sky == 0) disc(g, w - 60, day == 0 || day == 2 ? 70 : 34, 16, day == 3 ? 0xFFFFF3C4 : 0xFFFFD447);
        if (sky > 0) g.fill(0, 0, w, h, sky == 2 ? 0x90101828 : 0x50404A60);
        for (int i = 0; i < 6; i++) { // mây
            int x = (int) ((t / (50 + i * 15) + i * 211) % (w + 120)) - 60, y = 14 + i * 23 % 70;
            int c = sky == 0 ? 0xB0FFFFFF : 0xD0586074;
            disc(g, x, y, 11, c);
            disc(g, x + 14, y - 4, 15, c);
            disc(g, x + 30, y, 10, c);
        }
        for (int x = 0; x < w; x += 4) { // núi xa
            int m = (int) (40 + 18 * Math.sin(x / 70.0) + 9 * Math.sin(x / 23.0));
            g.fill(x, ground - m, x + 4, ground, 0x60302A60);
        }
        int[] grass = {0xFF8FCB6B, 0xFF4E9B45, 0xFFC98A3C, 0xFFEFF6FC};
        g.fill(0, ground, w, h, grass[s]);
        for (int x = 3; x < w; x += 11) {
            int lean = (int) Math.round(2 * Math.sin(t / (sky == 2 ? 120.0 : 600.0) + x));
            g.fill(x + lean, ground - 5, x + lean + 2, ground, grass[s]);
        }
        tree(g, w - Math.max(50, w / 10), ground, s, t, sky);
        tree(g, Math.max(30, w / 14), ground, s, t + 900, sky);
        int[] bits = {0xFFF7A8C4, 0xFFF5FF7A, 0xFFE8702A, 0xFFFFFFFF};
        for (int i = 0; i < 45; i++) { // hoa, đom đóm, lá, tuyết
            int x = (int) ((i * 173 + t / (sky == 2 ? 8 : 60) + 20 * Math.sin(t / 800.0 + i)) % w);
            int y = (int) ((i * 97 + t / (30 + i % 7 * 8)) % ground);
            if (s == 1) y = ground - y / 3;
            g.fill(x, y, x + 2 + i % 2, y + 2, bits[s]);
        }
        if (sky > 0) {
            for (int i = 0; i < (sky == 2 ? 220 : 110); i++) {
                int x = (int) ((i * 61 + (sky == 2 ? t / 3 : 0)) % w), y = (int) ((i * 43 + t / 2) % h);
                g.fill(x, y, x + 1, y + 7, 0x90BFD8FF);
            }
        }
        if (sky == 2 && t % 3700 < 260) { // sét
            int x = (int) (t / 3700 * 331 % w), y = 0;
            for (int i = 0; i < 9; i++, y += 16) {
                x += i % 2 == 0 ? 9 : -5;
                g.fill(x, y, x + 3, y + 18, 0xFFFFF7B0);
            }
            if (t % 3700 < 90) g.fill(0, 0, w, h, 0x50FFFFFF);
        }
        LocalTime now = LocalTime.now();
        String info = String.format("%02d:%02d · Mùa %s · %s", now.getHour(), now.getMinute(), SEASON[s + 1], WEATHER[sky + 1]);
        g.drawString(font, info, 8, 8, 0xFFFFFFFF, true);
    }

    // mỗi mùa một loại cây cổ thụ
    private static void tree(GuiGraphics g, int x, int ground, int s, long t, int sky) {
        int sway = (int) Math.round((sky == 2 ? 6 : 2) * Math.sin(t / (sky == 2 ? 250.0 : 900.0)));
        int trunk = s == 3 ? 0xFF4A3A34 : 0xFF6B4428;
        g.fill(x - 9, ground - 90, x + 9, ground, trunk);
        g.fill(x - 17, ground - 9, x + 17, ground, trunk);
        g.fill(x - 4, ground - 80, x - 2, ground - 20, 0x60000000);
        for (int i = 0; i < 26; i += 2) { // cành
            g.fill(x - 9 - i, ground - 70 - i, x - 3 - i, ground - 66 - i, trunk);
            g.fill(x + 3 + i, ground - 62 - i, x + 9 + i, ground - 58 - i, trunk);
        }
        int cx = x + sway, cy = ground - 108;
        if (s == 0) { // anh đào
            disc(g, cx - 30, cy + 12, 28, 0xFFE986AE);
            disc(g, cx + 30, cy + 8, 30, 0xFFF39BBE);
            disc(g, cx, cy - 14, 36, 0xFFF9B7D0);
            disc(g, cx - 10, cy - 24, 16, 0xFFFFD6E4);
        } else if (s == 1) { // đa cổ thụ, rễ rủ
            for (int i = -46; i <= 46; i += 13) g.fill(cx + i, cy + 10, cx + i + 1, cy + 50 + Math.abs(i * 7) % 30, 0xFF7A6A40);
            disc(g, cx - 34, cy + 6, 27, 0xFF2F6B38);
            disc(g, cx + 34, cy + 6, 27, 0xFF2F6B38);
            disc(g, cx, cy - 10, 37, 0xFF3F8A46);
            disc(g, cx - 8, cy - 22, 18, 0xFF5AA855);
        } else if (s == 2) { // phong lá đỏ
            int[] c = {0xFFB93A24, 0xFFDA5A22, 0xFFF08A24, 0xFFF7B23C};
            for (int i = 0; i < 4; i++) {
                for (int k = 0; k < 30 - i * 3; k += 3) g.fill(cx - 14 - k * 2 + i * 6, cy + 24 - i * 22 + k / 2 - 14, cx + 14 + k * 2 - i * 6, cy + 27 - i * 22 + k / 2 - 14, c[i]);
            }
        } else { // cây trụi phủ tuyết
            for (int i = 0; i < 44; i += 2) {
                for (int side = -1; side <= 1; side += 2) {
                    int bx = cx + side * i, by = cy + 22 - i + (i % 12 < 6 ? 0 : 4);
                    g.fill(bx - 2, by, bx + 3, by + 5, trunk);
                    g.fill(bx - 2, by - 3, bx + 3, by, 0xFFFFFFFF);
                }
            }
            g.fill(cx - 3, cy - 30, cx + 3, ground - 90, trunk);
            disc(g, cx, cy - 30, 7, 0xFFFFFFFF);
        }
    }

    private static void oval(GuiGraphics g, int cx, int cy, int rx, int ry, int color) {
        for (int dy = -ry; dy <= ry; dy++) {
            int dx = (int) Math.round(rx * Math.sqrt(1 - (double) dy * dy / (ry * ry)));
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    private static int girlX, girlY, line;
    private static long talkUntil;
    private static int girlW = 40, girlH = 96, imageW, imageH;
    private static boolean tried;
    private static final Identifier IMAGE = Identifier.fromNamespaceAndPath("autotrade", "custom_girl");

    // ảnh riêng của người chơi: config/hades-girl.png (thu nhỏ cho mịn)
    private static void loadImage() {
        tried = true;
        Path file = FabricLoader.getInstance().getConfigDir().resolve("hades-girl.png");
        if (!Files.exists(file)) return;
        try (InputStream in = Files.newInputStream(file); NativeImage full = NativeImage.read(in)) {
            int h = Math.min(full.getHeight(), 512);
            int w = Math.max(1, full.getWidth() * h / full.getHeight());
            NativeImage small = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int x0 = x * full.getWidth() / w, x1 = Math.max(x0 + 1, (x + 1) * full.getWidth() / w);
                    int y0 = y * full.getHeight() / h, y1 = Math.max(y0 + 1, (y + 1) * full.getHeight() / h);
                    long a = 0, r = 0, g = 0, b = 0, n = 0;
                    for (int j = y0; j < y1; j++) {
                        for (int i = x0; i < x1; i++) {
                            int c = full.getPixel(i, j), alpha = c >>> 24;
                            a += alpha;
                            r += (c >> 16 & 255) * alpha;
                            g += (c >> 8 & 255) * alpha;
                            b += (c & 255) * alpha;
                            n++;
                        }
                    }
                    int color = a == 0 ? 0 : (int) (a / n) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
                    small.setPixel(x, y, color);
                }
            }
            Minecraft.getInstance().getTextureManager().register(IMAGE, new DynamicTexture(() -> "hades-girl", small));
            imageW = w;
            imageH = h;
        } catch (IOException | RuntimeException e) {
            imageW = 0; // ảnh hỏng hoặc không phải PNG: dùng nhân vật có sẵn
        }
    }
    private static final String[] TALK = {"Chào bạn ♡", "Hôm nay xây gì thế?", "Nhớ nghỉ mắt nha!",
            "Trade được nhiều ngọc chưa?", "Cẩn thận creeper đó!", "Mình thích mùa xuân nhất ✿"};

    static boolean click(double mx, double my) {
        if (Math.abs(mx - girlX) > girlW / 2 || my < girlY || my > girlY + girlH) return false;
        line = (line + 1) % TALK.length;
        talkUntil = System.currentTimeMillis() + 3500;
        return true;
    }

    private static void picture(GuiGraphics g, Font font, int room, int h, long t) {
        girlH = Math.min(h * 2 / 3, imageH);
        girlW = imageW * girlH / imageH;
        if (girlW > room - 8) {
            girlW = room - 8;
            girlH = imageH * girlW / imageW;
        }
        int span = Math.max(1, room - girlW - 8), p = (int) (t / 60 % (span * 2));
        int x = 4 + (p > span ? span * 2 - p : p), y = h - girlH - (int) Math.abs(3 * Math.sin(t / 400.0));
        girlX = x + girlW / 2;
        girlY = y;
        g.blit(RenderPipelines.GUI_TEXTURED, IMAGE, x, y, 0, 0, girlW, girlH, imageW, imageH, imageW, imageH);
        if (t < talkUntil) {
            int tw = font.width(TALK[line]) + 8, bx = Math.max(2, girlX - tw / 2), by = Math.max(20, y - 14);
            g.fill(bx, by, bx + tw, by + 14, 0xF0FFFFFF);
            g.drawString(font, TALK[line], bx + 4, by + 3, 0xFF3A2348, false);
        }
    }

    // cô bé đi qua đi lại ở khoảng trống bên trái bảng
    private static final List<EntityType<? extends LivingEntity>> MOBS = List.of(EntityType.CAT, EntityType.FOX,
            EntityType.PANDA, EntityType.AXOLOTL, EntityType.WOLF, EntityType.FROG, EntityType.RABBIT,
            EntityType.ALLAY, EntityType.PARROT, EntityType.ARMADILLO, EntityType.SNIFFER, EntityType.PIG);
    private static LivingEntity mob;
    private static int mobIndex = -1;

    // thú 3D trong game, đổi con cùng lúc đổi mùa
    static void girl(GuiGraphics g, Font font, int room, int h) {
        long t = System.currentTimeMillis();
        if (!tried) loadImage();
        if (imageW > 0) {
            picture(g, font, room, h, t);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        int index = (int) (t / 12000 % MOBS.size());
        if (mob == null || index != mobIndex || mob.level() != mc.level) {
            mobIndex = index;
            mob = MOBS.get(index).create(mc.level, EntitySpawnReason.LOAD);
            if (mob == null) return;
        }
        mob.tickCount = (int) (t / 50);
        int box = Math.min(100, room - 8), span = Math.max(1, room - box - 6), p = (int) (t / 50 % (span * 2));
        boolean back = p > span;
        int x = 3 + (back ? span * 2 - p : p), y = h - box - 8 - (int) Math.abs(6 * Math.sin(t / 200.0));
        girlX = x + box / 2;
        girlY = y;
        girlW = box;
        girlH = box;
        float size = Math.max(mob.getBbHeight(), mob.getBbWidth());
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, x, y, x + box, y + box, (int) (box * 0.55f / size),
                0.1f, girlX + (back ? -90 : 90), y + box / 2f, mob);
        if (t < talkUntil) {
            int tw = font.width(TALK[line]) + 8, bx = Math.max(2, girlX - tw / 2);
            g.fill(bx, y - 16, bx + tw, y - 2, 0xF0FFFFFF);
            g.drawString(font, TALK[line], bx + 4, y - 13, 0xFF3A2348, false);
        }
    }

}
