package vn.autotrade;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;

public class HadesTitleScreen extends Screen {

    public HadesTitleScreen() {
        super(Component.literal("Hades Client"));
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int noteW = Math.min(300, this.width / 2);
        int noteX = centerX - noteW / 2;
        int startY = this.height / 2 - 66;
        int btnW = noteW - 44;
        int btnH = 24;
        int gap = 5;

        addRenderableWidget(Button.builder(Component.literal("Chơi đơn"), b -> {
            if (minecraft != null) minecraft.setScreen(new SelectWorldScreen(this));
        }).bounds(noteX + 22, startY, btnW, btnH).build());

        addRenderableWidget(Button.builder(Component.literal("Chơi mạng"), b -> {
            if (minecraft != null) minecraft.setScreen(new JoinMultiplayerScreen(this));
        }).bounds(noteX + 22, startY + (btnH + gap), btnW, btnH).build());

        addRenderableWidget(Button.builder(Component.literal("Minecraft Realms"), b -> {
        }).bounds(noteX + 22, startY + (btnH + gap) * 2, btnW, btnH).build());

        addRenderableWidget(Button.builder(Component.literal("HADES CLIENT MENU (Mod)"), b -> {
            if (minecraft != null) {
                minecraft.setScreen(new MenuScreen(AutoTradeMod.trader, AutoTradeMod.freeCam, AutoTradeMod.openMenuKey));
            }
        }).bounds(noteX + 22, startY + (btnH + gap) * 3, btnW, btnH).build());

        addRenderableWidget(Button.builder(Component.literal("Tuỳ chọn..."), b -> {
            if (minecraft != null) minecraft.setScreen(new OptionsScreen(this, minecraft.options));
        }).bounds(noteX + 22, startY + (btnH + gap) * 4, btnW, btnH).build());

        addRenderableWidget(Button.builder(Component.literal("Thoát trò chơi"), b -> {
            if (minecraft != null) minecraft.stop();
        }).bounds(noteX + 22, startY + (btnH + gap) * 5, btnW, btnH).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0xFFFBF3E4);

        graphics.drawCenteredString(this.font,
                Component.literal("HADES CLIENT"), this.width / 2, 22, 0xFF3A2E2A);
        graphics.drawCenteredString(this.font,
                Component.literal("v2.3.0 - fixed  |  by Hadesior | AutoTrade & Client Edition"),
                this.width / 2, 36, 0xFF7A685F);

        int sideW = Math.min(145, (this.width - 340) / 2);
        if (sideW >= 95) {
            int lx = 16;
            int ly = this.height / 2 - 95;
            drawCard(graphics, lx, ly, sideW, 205);
            graphics.drawString(this.font, Component.literal("HADES QUICK TOOLS"), lx + 8, ly + 8, 0xFF3A2E2A);

            boolean tradeOn = AutoTradeMod.trader != null && AutoTradeMod.trader.running;
            boolean camOn = AutoTradeMod.freeCam != null && AutoTradeMod.freeCam.on();
            String[][] tools = {
                {"Auto Trade", tradeOn ? "• đang bật" : "o tắt"},
                {"Auto AH", (AutoTradeMod.trader != null && AutoTradeMod.trader.autoAh) ? "• đang bật" : "o tắt"},
                {"Free Cam", camOn ? "• đang bật" : "o tắt"},
                {"Auto Build", Builder.INSTANCE.on ? "• đang bật" : "o tắt"},
                {"Chung ♪", ""}
            };
            for (int i = 0; i < tools.length; i++) {
                int ty = ly + 26 + i * 34;
                int bg = i == 0 ? 0xFFFFF0C2 : 0xFFFFFFFF;
                drawCard(graphics, lx + 8, ty, sideW - 16, 28);
                graphics.fill(lx + 9, ty + 1, lx + sideW - 9, ty + 27, bg);
                graphics.drawString(this.font, Component.literal(tools[i][0]), lx + 14, ty + 5, 0xFF231F1E);
                if (!tools[i][1].isEmpty()) {
                    int col = tools[i][1].contains("bật") ? 0xFF1E8E5A : 0xFF7A685F;
                    graphics.drawString(this.font, Component.literal(tools[i][1]), lx + 14, ty + 16, col);
                }
            }

            int rx = this.width - sideW - 16;
            int ry = this.height / 2 - 95;
            drawCard(graphics, rx, ry, sideW, 132);
            graphics.drawString(this.font, Component.literal("STATISTICS / SERVER"), rx + 8, ry + 8, 0xFF3A2E2A);

            int fps = minecraft != null ? minecraft.getFps() : 0;
            String[] stats = {
                "Ping: OK",
                "AutoTrade: " + (tradeOn ? "Running" : "Ready"),
                "FPS: " + fps
            };
            for (int i = 0; i < stats.length; i++) {
                int sy = ry + 26 + i * 32;
                drawCard(graphics, rx + 8, sy, sideW - 16, 25);
                graphics.drawString(this.font, Component.literal(stats[i]), rx + 14, sy + 8, 0xFF231F1E);
            }
        }

        int noteW = Math.min(300, this.width / 2);
        int noteX = this.width / 2 - noteW / 2;
        int noteY = this.height / 2 - 84;
        int noteH = 205;
        drawCard(graphics, noteX, noteY, noteW, noteH);

        for (int x = noteX + 14; x < noteX + noteW - 14; x += 14) {
            graphics.fill(x, noteY - 6, x + 6, noteY + 4, 0xFF5C4B43);
        }

        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawString(this.font,
                Component.literal("Minecraft 1.21.11/modified/Fabric | HADES CLIENT v2.3.0"),
                10, this.height - 14, 0xFF5C4B43);
        String rightFooter = "© Mojang AB. Không phân phối! | Created by Hadesior";
        graphics.drawString(this.font,
                Component.literal(rightFooter),
                this.width - this.font.width(rightFooter) - 10,
                this.height - 14, 0xFF5C4B43);
    }

    private void drawCard(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x26000000);
        g.fill(x, y, x + w, y + h, 0xFFFFFDF7);
        g.fill(x, y, x + w, y + 2, 0xFF3A2E2A);
        g.fill(x, y + h - 2, x + w, y + h, 0xFF3A2E2A);
        g.fill(x, y, x + 2, y + h, 0xFF3A2E2A);
        g.fill(x + w - 2, y, x + w, y + h, 0xFF3A2E2A);
    }
}
