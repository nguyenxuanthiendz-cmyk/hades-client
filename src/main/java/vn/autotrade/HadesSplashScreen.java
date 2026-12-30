package vn.autotrade;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class HadesSplashScreen extends Screen {
    private final Screen nextScreen;
    private final long startTimeMs = System.currentTimeMillis();
    private static final long DURATION_MS = 1800L;

    public HadesSplashScreen(Screen nextScreen) {
        super(Component.literal("Hades Client Loading"));
        this.nextScreen = nextScreen;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long elapsed = System.currentTimeMillis() - startTimeMs;
        float progress = Math.min(1.0f, elapsed / (float) DURATION_MS);

        graphics.fill(0, 0, this.width, this.height, 0xFFFBF3E4);

        int boxW = Math.min(420, this.width - 40);
        int boxH = 150;
        int bx = (this.width - boxW) / 2;
        int by = (this.height - boxH) / 2;

        drawPixelPanel(graphics, bx, by, boxW, boxH, 0xFFFFFDF7, 0xFF3A2E2A);

        graphics.drawCenteredString(this.font,
                Component.literal("HADES CLIENT v2.3.0 - FIXED"),
                this.width / 2, by + 22, 0xFF3A2E2A);
        graphics.drawCenteredString(this.font,
                Component.literal("Đang tải giao diện Hades..."),
                this.width / 2, by + 46, 0xFF7A685F);

        int barX = bx + 28;
        int barY = by + 82;
        int barW = boxW - 56;
        int barH = 18;
        graphics.fill(barX - 2, barY - 2, barX + barW + 2, barY + barH + 2, 0xFF3A2E2A);
        graphics.fill(barX, barY, barX + barW, barY + barH, 0xFFEADBC8);
        graphics.fill(barX, barY, barX + (int) (barW * progress), barY + barH, 0xFF9AD0A8);

        int pct = (int) (progress * 100);
        graphics.drawCenteredString(this.font,
                Component.literal(pct + "%"),
                this.width / 2, barY + 5, 0xFF231F1E);

        if (elapsed >= DURATION_MS && this.minecraft != null) {
            this.minecraft.setScreen(nextScreen);
        }
    }

    private void drawPixelPanel(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x + 4, y + 4, x + w + 4, y + h + 4, 0x33000000);
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w, y + 2, border);
        g.fill(x, y + h - 2, x + w, y + h, border);
        g.fill(x, y, x + 2, y + h, border);
        g.fill(x + w - 2, y, x + w, y + h, border);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
