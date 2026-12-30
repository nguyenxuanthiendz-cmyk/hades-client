package vn.autotrade;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Menu Hades Client: thanh bên chọn module, bảng cài đặt có công tắc và thanh trượt. */
public class MenuScreen extends Screen {
    private static final int W = 440, H = 250, SIDE = 128, ROW = 17, SHOWN = 11;
    private static final int INK = 0xFF292929, GREY = 0xFF87857E, PAPER = 0xFFF8F7F2;
    private static final int PICK = 0xFFFFF0B8, ON = 0xFF9BCDF5, OFF = 0xFFEEEEEA, ACCENT = 0xFFD8C5FF, PEACH = 0xFFFFD9C2;
    private static boolean scenery;
    private static final Path LANG = FabricLoader.getInstance().getConfigDir().resolve("hades-lang.txt");
    private static boolean english = Files.exists(LANG);
    private static int page;

    private interface Row { String name(); }
    private record Toggle(String name, BooleanSupplier on, Runnable flip) implements Row {}
    private record Slider(String name, int min, int max, int step, IntSupplier get, IntConsumer set) implements Row {}
    private record Action(String name, Supplier<String> value, Runnable run) implements Row {}

    private final Trader trader;
    private final FreeCam cam;
    private final KeyMapping camKey;
    private final List<Row> rows = new ArrayList<>();
    private Slider dragging;
    private boolean binding;
    private int left, top, scroll;
    private String query = "";

    public MenuScreen(Trader trader, FreeCam cam, KeyMapping camKey) {
        super(Component.literal("Hades Client"));
        this.trader = trader;
        this.cam = cam;
        this.camKey = camKey;
    }

    private static String t(String vi, String en) { return english ? en : vi; }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2 + 6;
        EditBox search = new EditBox(font, left + SIDE + 30, top + 13, 170, 12, Component.literal("search"));
        search.setBordered(false);
        search.setTextColor(INK);
        search.setTextShadow(false);
        search.setValue(query);
        search.setResponder(text -> { query = text; scroll = 0; build(); });
        addRenderableWidget(search);
        build();
    }

    private void build() {
        rows.clear();
        String q = query.toLowerCase().trim();
        if (q.isEmpty()) {
            addRows(page);
            return;
        }
        for (int i = 0; i < 5; i++) addRows(i);
        rows.removeIf(r -> !r.name().toLowerCase().contains(q));
        scroll = Math.min(scroll, Math.max(0, rows.size() - SHOWN));
    }

    private static void setEnglish(boolean on) {
        english = on;
        try {
            if (on) Files.writeString(LANG, "en");
            else Files.deleteIfExists(LANG);
        } catch (IOException e) {
            // không lưu được thì chỉ đổi cho lần chơi này
        }
    }

    private void addRows(int page) {
        if (page == 0) {
            rows.add(new Toggle(t("Cà rốt", "Carrots"), () -> trader.carrot, () -> trader.carrot = !trader.carrot));
            rows.add(new Toggle(t("Khoai tây", "Potatoes"), () -> trader.potato, () -> trader.potato = !trader.potato));
            rows.add(new Toggle(t("Bí ngô", "Pumpkins"), () -> trader.pumpkin, () -> trader.pumpkin = !trader.pumpkin));
            rows.add(new Toggle(t("Chỉ Nông dân", "Farmers only"), () -> trader.farmerOnly, () -> trader.farmerOnly = !trader.farmerOnly));
            rows.add(new Toggle(t("Chạy nhanh", "Sprint"), () -> trader.sprint, () -> trader.sprint = !trader.sprint));
            rows.add(new Toggle(t("Tự ăn", "Auto eat"), () -> trader.autoEat, () -> trader.autoEat = !trader.autoEat));
            rows.add(new Toggle(t("Tự mua shop", "Auto buy"), () -> trader.autoShop, () -> trader.autoShop = !trader.autoShop));
            rows.add(new Slider(t("Độ trễ trade (tick)", "Trade delay (ticks)"), 2, 8, 1, () -> trader.delay, v -> trader.delay = v));
            rows.add(new Slider(t("Cất ngọc khi đủ", "Store emeralds at"), 64, 320, 64, () -> trader.depositAt, v -> trader.depositAt = v));
            rows.add(new Action(t("Bán đồ dư", "Sell extras"), () -> "/sell", () -> { trader.trimNow(); onClose(); }));
            rows.add(new Action(t("Quên rương bí", "Forget boxes"), () -> String.valueOf(trader.boxCount()), trader::forgetBoxes));
        } else if (page == 1) {
            rows.add(new Action(t("Chọn item", "Pick items"), () -> String.valueOf(trader.ahItems.size()),
                    () -> minecraft.setScreen(new AhScreen(trader, this))));
            rows.add(new Slider(t("Giá tối đa ($)", "Max price ($)"), 1, 500, 1, () -> trader.ahMax, v -> trader.ahMax = v));
            rows.add(new Action(t("Săn ngay 30s", "Hunt now 30s"), () -> "▶", () -> { cam.off(); trader.huntNow(); onClose(); }));
        } else if (page == 2) {
            rows.add(new Action(t("Phím bật", "Toggle key"),
                    () -> binding ? "..." : camKey.getTranslatedKeyMessage().getString(), () -> binding = true));
            rows.add(new Slider(t("Tốc độ bay", "Fly speed"), 4, 32, 2, () -> (int) cam.speed, v -> cam.speed = v));
            rows.add(new Action("Free Look", () -> t("giữ Alt", "hold Alt"), () -> {}));
        } else if (page == 3) {
            Builder b = Builder.INSTANCE;
            rows.add(new Action(t("File litematic", "Schematic"), b::fileName, b::nextFile));
            rows.add(new Action(t("Đặt vị trí tại đây", "Set origin here"), b::originText, b::setOrigin));
            rows.add(new Action(t("Số block", "Blocks"), () -> String.valueOf(b.size()), () -> {}));
            rows.add(new Toggle(t("Tự đi theo", "Auto walk"), () -> b.autoWalk, () -> b.autoWalk = !b.autoWalk));
            rows.add(new Toggle(t("Khung xem trước", "Preview"), () -> b.frame, () -> b.frame = !b.frame));
            rows.add(new Toggle(t("Tự dọn block kê", "Clean scaffold"), () -> b.cleanup, () -> b.cleanup = !b.cleanup));
            rows.add(new Toggle(t("Tự lấy đồ trong rương", "Restock from chests"), () -> b.restock, () -> b.restock = !b.restock));
            rows.add(new Toggle(t("Tự mua trên /ah", "Buy from /ah"), () -> b.buyAh, () -> b.buyAh = !b.buyAh));
            rows.add(new Action(t("Tổng tiền tối đa", "Total budget"), () -> "$" + b.budget + "M",
                    () -> b.budget = b.budget >= 9 ? 1 : b.budget + 2));
            rows.add(new Action(t("Số block xem trước", "Preview blocks"), () -> String.valueOf(b.preview),
                    () -> b.preview = b.preview >= 2000 ? 200 : b.preview == 200 ? 600 : 2000));
            rows.add(new Toggle("Easy Redstone", () -> b.easyRedstone, () -> b.easyRedstone = !b.easyRedstone));
            rows.add(new Slider(t("Tầm đặt", "Place range"), 2, 4, 1, () -> b.range, v -> b.range = v));
            rows.add(new Slider(t("Độ trễ đặt (tick)", "Place delay (ticks)"), 1, 10, 1, () -> b.delay, v -> b.delay = v));
        } else {
            rows.add(new Toggle(t("Nền 4 mùa", "Season background"), () -> scenery, () -> scenery = !scenery));
            rows.add(new Action(t("Mùa", "Season"), () -> Scenery.SEASON[Scenery.season],
                    () -> Scenery.season = (Scenery.season + 1) % Scenery.SEASON.length));
            rows.add(new Action(t("Thời tiết", "Weather"), () -> Scenery.WEATHER[Scenery.weather],
                    () -> Scenery.weather = (Scenery.weather + 1) % Scenery.WEATHER.length));
            rows.add(new Action(t("Giờ", "Time"), () -> Scenery.HOUR[Scenery.hour],
                    () -> Scenery.hour = (Scenery.hour + 1) % Scenery.HOUR.length));
            rows.add(new Action("Ngôn ngữ / Language", () -> t("Tiếng Việt", "English"), () -> { setEnglish(!english); build(); }));
            rows.add(new Action(t("Nhạc chill", "Chill music"), () -> t("Mở web", "Open web"),
                    () -> ConfirmLinkScreen.confirmLinkNow(this, "https://www.youtube.com/@LofiGirl/live")));
        }
    }

    private static boolean over(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean moduleOn() {
        return page == 3 ? Builder.INSTANCE.on : page == 0 ? trader.running : page == 1 ? trader.autoAh : cam.on();
    }

    private void slide(Slider s, double mx) {
        double f = Math.max(0, Math.min(1, (mx - (left + W - 136)) / 80.0));
        int v = s.min + (int) Math.round(f * (s.max - s.min) / s.step) * s.step;
        s.set.accept(v);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (mx < left && Scenery.click(mx, my)) return true;
        for (int i = 0; i < 5; i++) {
            if (over(mx, my, left + 8, top + 44 + i * 34, SIDE - 16, 30)) {
                page = i;
                scroll = 0;
                binding = false;
                build();
                return true;
            }
        }
        if (query.isEmpty() && page < 4 && over(mx, my, left + W - 50, top + 34, 34, 18)) { // công tắc chính
            if (page == 3) {
                Builder.INSTANCE.toggle(trader);
                if (Builder.INSTANCE.on) onClose();
            } else if (page == 1) {
                trader.autoAh = !trader.autoAh;
            } else if (page == 2) {
                cam.toggle(trader);
                onClose();
            } else if (trader.running) {
                trader.stop(minecraft, t("Đã dừng", "Stopped"));
            } else {
                cam.off();
                trader.start();
                onClose();
            }
            return true;
        }
        for (int i = scroll; i < rows.size() && i < scroll + SHOWN; i++) {
            if (!over(mx, my, left + SIDE + 8, top + 56 + (i - scroll) * ROW, W - SIDE - 20, ROW)) continue;
            Row row = rows.get(i);
            if (row instanceof Toggle toggle) toggle.flip.run();
            else if (row instanceof Action action) action.run.run();
            else if (row instanceof Slider slider) {
                dragging = slider;
                slide(slider, mx);
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.max(0, Math.min(rows.size() - SHOWN, scroll - (int) Math.signum(sy)));
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) return super.mouseDragged(event, dx, dy);
        slide(dragging, event.x());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (binding) {
            if (event.key() != 256) {
                camKey.setKey(InputConstants.Type.KEYSYM.getOrCreate(event.key()));
                KeyMapping.resetMapping();
                minecraft.options.save();
            }
            binding = false;
            return true;
        }
        return super.keyPressed(event);
    }

    // hình bo góc vẽ ở độ phân giải thật của màn hình, mép được làm mịn
    static void box(GuiGraphics g, int x, int y, int w, int h, int color) {
        int k = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        int pw = w * k, ph = h * k, r = Math.min(7 * k, Math.min(pw, ph) / 2);
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        int px = x * k, py = y * k, alpha = color >>> 24, rgb = color & 0xFFFFFF;
        g.fill(px, py + r, px + pw, py + ph - r, color);
        for (int row = 0; row < r; row++) {
            double dy = r - row - 0.5, cut = r - Math.sqrt(r * r - dy * dy);
            int full = (int) Math.ceil(cut);
            int edge = (int) (alpha * (full - cut)) << 24 | rgb;
            for (int yy : new int[] {py + row, py + ph - 1 - row}) {
                g.fill(px + full, yy, px + pw - full, yy + 1, color);
                if (full > 0) {
                    g.fill(px + full - 1, yy, px + full, yy + 1, edge);
                    g.fill(px + pw - full, yy, px + pw - full + 1, yy + 1, edge);
                }
            }
        }
        g.pose().popMatrix();
    }

    // thẻ viền mực
    private static void card(GuiGraphics g, int x, int y, int w, int h, int color) {
        box(g, x, y, w, h, INK);
        box(g, x + 1, y + 1, w - 2, h - 2, color);
    }

    // viên thuốc bật / tắt
    private static void toggle(GuiGraphics g, int x, int y, boolean on) {
        card(g, x, y, 24, 12, on ? ON : OFF);
        card(g, on ? x + 12 : x, y, 12, 12, 0xFFFFFFFF);
    }

    private static void sketch(GuiGraphics g, int x, int y, int w, int h) {
        box(g, x + 4, y + 6, w, h, 0x60201F1C);
        box(g, x - 1, y - 1, w + 2, h + 2, INK);
        box(g, x + 1, y + 1, w - 2, h - 2, PAPER);
    }

    private static final Style UI = Style.EMPTY.withFont(
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("autotrade", "ui")));

    private static Component ui(String s) { return Component.literal(s).withStyle(UI); }

    private void text(GuiGraphics g, String s, int x, int y, int color) {
        g.drawString(font, ui(s), x, y, color, false);
    }

    private void bold(GuiGraphics g, String text, int x, int y) {
        g.drawString(font, ui(text).copy().withStyle(ChatFormatting.BOLD), x, y, INK, false);
    }

    // mèo đi trên mép bảng
    private void cat(GuiGraphics g) {
        long t = System.currentTimeMillis();
        int span = W - 180, p = (int) (t / 35 % (span * 2));
        boolean back = p > span;
        int x = left + 130 + (back ? span * 2 - p : p), y = top - 12;
        int head = back ? x - 3 : x + 9, tail = back ? x + 14 : x - 2;
        card(g, x, y + 3, 15, 8, PEACH);
        card(g, head, y - 2, 10, 9, PEACH);
        g.fill(head + 1, y - 4, head + 3, y - 1, INK);
        g.fill(head + 7, y - 4, head + 9, y - 1, INK);
        g.fill(head + (back ? 2 : 6), y + 1, head + (back ? 4 : 8), y + 3, INK);
        g.fill(tail, y - (int) (t / 250 % 2), tail + 2, y + 6, INK);
        int step = (int) (t / 160 % 2);
        g.fill(x + 2 + step, y + 10, x + 4 + step, y + 12, INK);
        g.fill(x + 11 - step, y + 10, x + 13 - step, y + 12, INK);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        if (scenery) {
            Scenery.draw(g, font, width, height);
            Scenery.girl(g, font, Math.max(70, left), height);
        } else { // giấy kem rắc hình vẽ nguệch ngoạc
            g.fill(0, 0, width, height, 0xF2EDEBE3);
            String[] doodle = {"✦", "♡", "☆", "♪", "✿", "☁"};
            for (int i = 0; i < 46; i++) {
                int x = i * 157 % Math.max(1, width - 8), y = i * 89 % Math.max(1, height - 8);
                text(g, doodle[i % 6], x, y, 0x70807D72);
            }
        }
        sketch(g, left, top, W, H);
        cat(g);
        bold(g, "HADES ✦", left + 14, top + 13);
        text(g, "by Hadesior", left + 14, top + 25, GREY);
        g.fill(left + SIDE, top + 10, left + SIDE + 1, top + H - 10, INK);
        String[] names = {"Auto Trade", "Auto AH", "Free Cam", "Auto Build", t("Chung", "General")};
        String[] about = {t("Tự trade với dân làng", "Trades with villagers"), t("Săn đồ rẻ trên /ah", "Snipes cheap listings"),
                t("Camera bay tự do", "Free flying camera"), t("Xây theo bản thiết kế", "Builds schematics"),
                t("Giao diện và âm nhạc", "Look and music")};
        boolean[] on = {trader.running, trader.autoAh, cam.on(), Builder.INSTANCE.on, false};
        Item[] icons = {Items.EMERALD, Items.GOLD_INGOT, Items.ENDER_EYE, Items.BRICKS, Items.COMPASS};
        for (int i = 0; i < 5; i++) {
            int y = top + 44 + i * 34;
            boolean hover = over(mx, my, left + 8, y, SIDE - 16, 30);
            if (i == page) {
                box(g, left + 10, y + 3, SIDE - 16, 30, INK);
                card(g, left + 8, y, SIDE - 16, 30, PICK);
            } else {
                card(g, left + 8, y - (hover ? 1 : 0), SIDE - 16, 30, 0xFFFFFFFF);
            }
            g.renderItem(new ItemStack(icons[i]), left + 13, y + 7);
            bold(g, names[i], left + 33, y + 6);
            text(g, i == 4 ? "♪" : on[i] ? t("● đang bật", "● on") : t("○ tắt", "○ off"),
                    left + 33, y + 18, on[i] ? 0xFF2F8F5B : GREY);
        }
        card(g, left + SIDE + 10, top + 8, W - SIDE - 24, 19, 0xFFFFFFFF); // ô tìm kiếm
        text(g, "⌕", left + SIDE + 17, top + 13, INK);
        if (query.isEmpty()) text(g, t("Tìm chức năng...", "Search..."), left + SIDE + 31, top + 13, GREY);
        bold(g, query.isEmpty() ? names[page] : t("Kết quả: ", "Results: ") + rows.size(), left + SIDE + 14, top + 34);
        if (query.isEmpty()) {
            text(g, about[page], left + SIDE + 14, top + 45, GREY);
            if (page < 4) toggle(g, left + W - 44, top + 37, moduleOn());
        }
        for (int i = scroll; i < rows.size() && i < scroll + SHOWN; i++) {
            Row row = rows.get(i);
            int y = top + 56 + (i - scroll) * ROW;
            if (over(mx, my, left + SIDE + 8, y, W - SIDE - 20, ROW)) box(g, left + SIDE + 8, y, W - SIDE - 20, ROW - 1, PICK);
            text(g, row.name(), left + SIDE + 14, y + 4, INK);
            if (row instanceof Toggle toggle) {
                toggle(g, left + W - 44, y + 2, toggle.on.getAsBoolean());
            } else if (row instanceof Slider slider) {
                int x = left + W - 136, v = slider.get.getAsInt();
                int fill = Math.max(0, Math.min(80, 80 * (v - slider.min) / (slider.max - slider.min)));
                card(g, x, y + 5, 80, 6, OFF);
                g.fill(x + 1, y + 6, x + Math.max(1, fill), y + 10, ON);
                card(g, x + fill - 4, y + 3, 9, 10, 0xFFFFFFFF);
                card(g, left + W - 48, y + 1, 34, 14, 0xFFFFFFFF);
                text(g, String.valueOf(v), left + W - 44, y + 4, INK);
            } else if (row instanceof Action action) {
                String v = action.value.get();
                int w = font.width(ui(v)) + 12;
                card(g, left + W - 14 - w, y + 1, w, 14, ACCENT);
                text(g, v, left + W - 8 - w, y + 4, INK);
            }
        }
        if (rows.size() > SHOWN) { // thanh cuộn
            int track = SHOWN * ROW, size = Math.max(14, track * SHOWN / rows.size());
            int y = top + 56 + (track - size) * scroll / (rows.size() - SHOWN);
            box(g, left + W - 9, y, 4, size, INK);
        }
        for (var child : children()) {
            if (child instanceof EditBox field) field.render(g, mx, my, delta);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
