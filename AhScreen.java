package vn.autotrade;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Bảng chọn item cho Auto AH: gõ để tìm, bấm để chọn / bỏ chọn. */
public class AhScreen extends Screen {
    private static final int COLS = 12, ROWS = 7, CELL = 20;
    private final Trader trader;
    private final Screen back;
    private final List<Item> shown = new ArrayList<>();
    private String query = "";
    private int scroll, left, top;

    public AhScreen(Trader trader, Screen back) {
        super(Component.literal("Chọn item Auto AH"));
        this.trader = trader;
        this.back = back;
    }

    @Override
    protected void init() {
        left = (width - COLS * CELL) / 2;
        top = (height - ROWS * CELL) / 2;
        EditBox search = new EditBox(font, left, top - 22, COLS * CELL, 18, Component.literal("Tìm"));
        search.setValue(query);
        search.setResponder(text -> { query = text; scroll = 0; filter(); });
        addRenderableWidget(search);
        setInitialFocus(search);
        filter();
    }

    private void filter() {
        shown.clear();
        String q = query.toLowerCase().trim();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) continue;
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            if (id.contains(q) || new ItemStack(item).getHoverName().getString().toLowerCase().contains(q)) {
                if (trader.ahItems.contains(id)) shown.add(0, item); // đã chọn thì lên đầu
                else shown.add(item);
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int max = Math.max(0, (shown.size() + COLS - 1) / COLS - ROWS);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(sy)));
        return true;
    }

    private Item at(double mx, double my) {
        if (mx < left || my < top || mx >= left + COLS * CELL || my >= top + ROWS * CELL) return null;
        int i = (scroll + (int) (my - top) / CELL) * COLS + (int) (mx - left) / CELL;
        return i < shown.size() ? shown.get(i) : null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        Item item = at(event.x(), event.y());
        if (item != null) {
            trader.toggleAhItem(BuiltInRegistries.ITEM.getKey(item).toString());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        g.fill(left - 8, top - 40, left + COLS * CELL + 8, top + ROWS * CELL + 18, 0xF51A1840);
        g.drawString(font, "Đã chọn: " + trader.ahItems.size() + "  (lăn chuột để xem thêm, Esc để quay lại)",
                left, top - 35, 0xFFFFE3A8, false);
        for (int i = 0; i < ROWS * COLS && scroll * COLS + i < shown.size(); i++) {
            Item item = shown.get(scroll * COLS + i);
            int x = left + (i % COLS) * CELL, y = top + (i / COLS) * CELL;
            boolean picked = trader.ahItems.contains(BuiltInRegistries.ITEM.getKey(item).toString());
            g.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, picked ? 0xFFF29AC4 : 0xD02C2856);
            g.renderItem(new ItemStack(item), x + 2, y + 2);
        }
        Item hover = at(mx, my);
        if (hover != null) {
            g.drawString(font, new ItemStack(hover).getHoverName().getString(), left, top + ROWS * CELL + 5, 0xFFFDF6FF, true);
        }
        super.render(g, mx, my, delta);
    }

    @Override
    public void onClose() { minecraft.setScreen(back); }

    @Override
    public boolean isPauseScreen() { return false; }
}
