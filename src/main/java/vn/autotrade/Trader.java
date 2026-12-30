package vn.autotrade;

import java.io.IOException;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.BlockItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.Level;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;

public class Trader {
    private enum State { FIND, WALK, AIM, OPENING, TRADING, DEPOSIT, TAKE, SHOP, TRIM, EAT, AH }

    private static final double RANGE = 32;           // tìm dân làng trong 32 block

    public boolean running, carrot = true, potato = true, autoShop = true;

    public int delay = 2;          // số tick giữa các thao tác (2 = cực nhanh)
    public int depositAt = 64;     // đủ số ngọc này thì đi cất
    public BlockPos chest;         // rương đã đánh dấu bằng gậy
    public boolean farmerOnly = true; // chỉ trade với Nông dân
    private boolean toChest, openingChest;
    private int tries, step, stepTicks, repaths;
    private List<BlockPos> path;
    private int waitTicks;
    private boolean stopAfterTrim, forceExcess;
    public boolean pumpkin = true;                  // trade thêm bí ngô
    private BlockPos dest;                          // rương đang đi tới
    private boolean fetching;                       // đi lấy bí ngô (không phải cất ngọc)
    private final Set<Integer> finished = new HashSet<>();   // dân làng đã trade xong trong vòng này
    private final Set<BlockPos> checked = new HashSet<>();   // rương đã xem, không có bí ngô
    private long roundWait, forgetAt;
    private final Set<BlockPos> pumpkinBoxes = new HashSet<>(); // rương đã từng có bí ngô
    private String memKey;                                  // server đang nhớ
    private int boxMiss, sellTries;
    private long progressAt, lastFrame;
    private boolean turning, eating, boughtFood, eatOnly;
    private int confirms;
    public boolean autoEat = true, sprint = true;
    public boolean autoAh = true, needRoom;                // săn đồ rẻ trên /ah lúc nghỉ
    public int ahMax = 1;                                  // giá cao nhất chịu mua
    public final Set<String> ahItems = loadAh();
    private int ahTries;
    private long eatAt;
    private int foodTries;
    private float wantYaw, wantPitch;
    private int buyFails, lastBought = -1;
    private Item buying;

    private State state = State.FIND;
    private Entity target;
    private long now;
    private int timer, selected = -1, lastCount, stall;
    private final Map<Integer, Long> skip = new HashMap<>();

    private static String lastMsg = "";
    private static long lastMsgAt;

    private String doing() {
        return switch (state) {
            case FIND -> now < roundWait ? "Chờ vòng mới: " + (roundWait - now) / 20 + "s" : "Đang tìm việc tiếp theo";
            case WALK -> !toChest ? "Đang đi tới dân làng" : fetching ? "Đi tìm bí ngô" : "Đi cất ngọc";
            case AIM, OPENING -> !toChest ? "Đang mở dân làng" : "Đang mở rương";
            case TRADING -> "Đang trade";
            case DEPOSIT -> "Đang cất ngọc";
            case TAKE -> "Đang lấy bí ngô";
            case SHOP -> "Đang mua trong shop";
            case TRIM -> "Đang bán đồ dư (/sell)";
            case EAT -> "Đang mua / ăn cà rốt vàng";
            case AH -> "Đang săn /ah giá ≤ $" + ahMax;
        };
    }

    /** Bảng theo dõi ở góc trên bên phải. */
    public void drawHud(GuiGraphics g) {
        smoothTurn();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        boolean recent = System.currentTimeMillis() - lastMsgAt < 8000;
        if (p == null || mc.options.hideGui || !running && !recent) return;
        List<String> lines = new ArrayList<>();
        lines.add("✿ HADES CLIENT");
        lines.add(running ? doing() : "Đã dừng");
        lines.add("Cà rốt: " + count(p, Items.CARROT) + "  Khoai: " + count(p, Items.POTATO));
        lines.add("Bí ngô: " + count(p, Items.PUMPKIN) + "  Ngọc: " + count(p, Items.EMERALD) + "/" + depositAt);
        lines.add("Dân làng đã xong: " + finished.size());
        if (recent) lines.add(lastMsg);
        int w = 0;
        for (String l : lines) w = Math.max(w, mc.font.width(l));
        int x = g.guiWidth() - w - 10;
        g.fill(x - 4, 4, g.guiWidth() - 4, 10 + lines.size() * 11, 0xB0141019);
        g.fill(x - 4, 4, g.guiWidth() - 4, 5, 0xFFFF7A29);
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? 0xFFFF7A29 : i == 1 ? 0xFFFFC857 : 0xFFF4EEFF;
            g.drawString(mc.font, lines.get(i), x, 8 + i * 11, color, true);
        }
    }

    public InteractionResult markChest(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
        if (openingChest || !world.isClientSide() || !player.getItemInHand(hand).is(Items.STICK)) {
            return InteractionResult.PASS;
        }
        Block b = world.getBlockState(hit.getBlockPos()).getBlock();
        if (!(b instanceof ChestBlock || b instanceof BarrelBlock)) return InteractionResult.PASS;
        chest = hit.getBlockPos().immutable();
        save();
        say(Minecraft.getInstance(), "Đã đánh dấu rương tại " + chest.toShortString());
        return InteractionResult.FAIL;
    }

    public void trimNow() {
        stopAfterTrim = !running;
        forceExcess = true;
        sellTries = 0;
        running = true;
        go(State.TRIM);
    }

    private boolean excess(LocalPlayer p) {
        int each = stacksEach(p);
        return each > 0 && (carrot && count(p, Items.CARROT) >= (each + 1) * 64
                || potato && count(p, Items.POTATO) >= (each + 1) * 64);
    }

    public int boxCount() { return pumpkinBoxes.size(); }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("hades-client.txt");
    }

    /** Đọc rương đã nhớ của server đang chơi. */
    private void load(Minecraft mc) {
        String key = mc.getCurrentServer() == null ? "local" : mc.getCurrentServer().ip;
        if (key.equals(memKey)) return;
        memKey = key;
        chest = null;
        pumpkinBoxes.clear();
        checked.clear();
        try {
            if (!Files.exists(file())) return;
            for (String line : Files.readAllLines(file())) {
                String[] part = line.split("\t");
                if (part.length != 3 || !part[0].equals(key)) continue;
                BlockPos pos = BlockPos.of(Long.parseLong(part[2]));
                if (part[1].equals("C")) chest = pos;
                else pumpkinBoxes.add(pos);
            }
        } catch (IOException | NumberFormatException e) {
            say(mc, "Không đọc được file nhớ rương");
        }
    }

    private void save() {
        if (memKey == null) return;
        try {
            List<String> lines = new ArrayList<>();
            if (Files.exists(file())) {
                for (String line : Files.readAllLines(file())) {
                    if (!line.startsWith(memKey + "\t")) lines.add(line);
                }
            }
            if (chest != null) lines.add(memKey + "\tC\t" + chest.asLong());
            for (BlockPos pos : pumpkinBoxes) lines.add(memKey + "\tB\t" + pos.asLong());
            Files.write(file(), lines);
        } catch (IOException e) {
            say(Minecraft.getInstance(), "Không lưu được rương đã nhớ");
        }
    }

    public void huntNow() {
        if (!running) start();
        autoAh = true;
        roundWait = now + 20 * 30;
        go(State.FIND);
    }

    private static Path ahFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("hades-ah.txt");
    }

    private static Set<String> loadAh() {
        Set<String> set = new HashSet<>();
        try {
            if (Files.exists(ahFile())) set.addAll(Files.readAllLines(ahFile()));
        } catch (IOException e) {
            // không đọc được thì bắt đầu với danh sách trống
        }
        return set;
    }

    public void toggleAhItem(String id) {
        if (!ahItems.remove(id)) ahItems.add(id);
        try {
            Files.write(ahFile(), ahItems);
        } catch (IOException e) {
            say(Minecraft.getInstance(), "Không lưu được danh sách /ah");
        }
    }

    private static final Pattern PRICE = Pattern.compile("\\$\\s*([0-9]+(?:\\.[0-9]+)?)\\s*([KkᴋMmᴍBbʙ]?)\\s*");

    /** Giá đọc từ mô tả; -1 nếu không chắc chắn (khi đó không bao giờ bấm). */
    static double price(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return -1;
        double found = -1;
        for (Component line : lore.lines()) {
            String text = line.getString().replaceAll("§.", "").replace(",", "");
            int at = text.indexOf('$');
            if (at < 0) continue;
            Matcher m = PRICE.matcher(text.substring(at));
            if (!m.matches()) return -1;
            double value = Double.parseDouble(m.group(1));
            String unit = m.group(2);
            if (!unit.isEmpty()) value *= "Kkᴋ".contains(unit) ? 1e3 : "Mmᴍ".contains(unit) ? 1e6 : 1e9;
            found = Math.max(found, value); // lấy giá cao nhất để tránh mô tả giả
        }
        return found;
    }

    // giá dưới ngưỡng mua nhanh của server thì bấm một lần là mua
    private void auction(Minecraft mc, LocalPlayer p) {
        if (now >= roundWait || p.getInventory().getFreeSlot() < 0) {
            p.closeContainer();
            go(State.FIND);
            return;
        }
        if (!(p.containerMenu instanceof ChestMenu menu) || menu.getRowCount() != 6) {
            if (ahTries > 0 && timer < 40) return;
            if (++ahTries > 5) { say(mc, "Không mở được /ah"); roundWait = now; return; }
            p.closeContainer();
            p.connection.sendCommand("ah");
            timer = 0;
            return;
        }
        if (timer < 10) return;
        for (int i = 0; i < 45; i++) {
            ItemStack s = menu.getSlot(i).getItem();
            if (s.isEmpty() || !ahItems.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString())) continue;
            if (s.getItem() instanceof BlockItem b && b.getBlock() instanceof ShulkerBoxBlock) continue;
            double cost = price(s);
            if (cost < 0 || cost > ahMax) continue;
            click(mc, p, menu, i);
            say(mc, "Bấm mua " + s.getHoverName().getString() + " x" + s.getCount() + " giá $" + (int) cost);
            ahTries = 0;
            timer = -10;
            return;
        }
        if (timer > 50) { // đóng rồi mở lại để làm mới danh sách
            p.closeContainer();
            ahTries = 0;
            timer = 0;
        }
    }

    public void forgetBoxes() {
        checked.clear();
        pumpkinBoxes.clear();
        save();
        boxMiss = 0;
    }

    /** Nhớ rương đã xem, tính cả nửa còn lại của rương đôi. */
    private void remember(Level level, BlockPos pos) {
        checked.add(pos);
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof ChestBlock && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            checked.add(pos.relative(ChestBlock.getConnectedDirection(st)));
        }
    }

    public void start() {
        eatOnly = false;
        Minecraft.getInstance().options.pauseOnLostFocus = false; // chuyển cửa sổ vẫn chạy
        eating = false;
        stopAfterTrim = false;
        running = true;
        skip.clear();
        finished.clear();
        boxMiss = 0;
        forceExcess = false;
        roundWait = 0;
        go(State.FIND);
    }

    public void stop(Minecraft mc, String why) {
        running = false;
        release(mc);
        say(mc, why);
    }

    private void go(State s) {
        state = s;
        timer = 0;
        selected = -1;
        stall = 0;
        path = null;
        repaths = 0;
    }

    public void tick(Minecraft mc) {
        now++;
        if (mc.player != null) load(mc);
        if (!running) { // đói thì tự đi mua và ăn, kể cả khi chưa bật trade
            if (!autoEat || now < eatAt || mc.screen != null || mc.player == null || mc.gameMode == null
                    || !mc.player.isAlive() || mc.player.isCreative() || mc.player.isSpectator()
                    || mc.player.getFoodData().getFoodLevel() > 14) return;
            running = true;
            eatOnly = true;
            startEat(mc, mc.player);
            return;
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || !p.isAlive()) {
            running = false;
            release(mc);
            return;
        }
        timer++;
        if (System.nanoTime() - lastFrame > 200_000_000L) smoothTurn(); // khi ẩn giao diện (F1)
        turning = false;
        // bạn tự mở bảng trade thì mod cũng trade luôn
        if ((state == State.FIND || state == State.WALK) && p.containerMenu instanceof MerchantMenu) {
            release(mc);
            target = null;
            go(State.TRADING);
        }
        if (autoEat && now >= eatAt && p.getFoodData().getFoodLevel() <= 14 // mất 3 đùi gà
                && (state == State.FIND || state == State.WALK || state == State.AH)) {
            startEat(mc, p);
        }
        switch (state) {
            case FIND -> find(mc, p);
            case WALK -> walk(mc, p);
            case AIM -> aim(mc, p);
            case OPENING -> opening(mc, p);
            case DEPOSIT -> deposit(mc, p);
            case TAKE -> take(mc, p);
            case EAT -> eat(mc, p);
            case AH -> auction(mc, p);
            case TRADING -> trade(mc, p);
            case SHOP -> buy(mc, p);
            case TRIM -> sell(mc, p);
        }
    }

    private void startEat(Minecraft mc, LocalPlayer p) {
        release(mc);
        if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        say(mc, "Đói (" + p.getFoodData().getFoodLevel() + "/20), đi ăn cà rốt vàng");
        foodTries = 0;
        boughtFood = false;
        boolean hasFood = p.getInventory().countItem(Items.GOLDEN_CARROT) > 0;
        if (!hasFood && p.getInventory().getFreeSlot() < 0) { // túi đầy: bán bớt 1 stack
            needRoom = true;
            sellTries = 0;
            go(State.TRIM);
        } else {
            go(State.EAT);
        }
    }

    // hết đồ ăn thì mua đúng 1 cà rốt vàng rồi ăn
    private void eat(Minecraft mc, LocalPlayer p) {
        if (p.getFoodData().getFoodLevel() > 14) { endEat(mc, p); return; }
        int slot = -1;
        for (int i = 0; i < 36; i++) {
            if (p.getInventory().getItem(i).is(Items.GOLDEN_CARROT)) { slot = i; break; }
        }
        if (slot < 0) {
            if (timer < 8) return;
            if (p.containerMenu instanceof ChestMenu menu && menu.getRowCount() >= 3) {
                if (menu.getSlot(13).getItem().is(Items.GOLDEN_CARROT)) {
                    if (!boughtFood) {
                        boughtFood = true;
                        confirms = 0;
                        timer = 0;
                    } else if (confirms == 0 || timer > 30) {
                        if (++confirms > 3) {
                            giveUpEat(mc, p, "Không mua được cà rốt vàng (hết tiền / hết chỗ?)");
                            return;
                        }
                        click(mc, p, menu, 23);
                        timer = 8;
                    }
                    return;
                }
                for (int i = 9; i < 18; i++) {
                    if (menu.getSlot(i).getItem().is(Items.GOLDEN_CARROT)) { click(mc, p, menu, i); timer = 0; return; }
                }
            }
            if (foodTries == 0 || timer > 60) {
                if (++foodTries > 3) { giveUpEat(mc, p, "Không mua được cà rốt vàng"); return; }
                p.closeContainer();
                p.connection.sendCommand("shop open food");
                boughtFood = false;
                timer = 0;
            }
            return;
        }
        if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); timer = 0; return; }
        if (slot > 8) { // chuyển lên thanh tay
            if (timer < 5) return;
            mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, slot,
                    p.getInventory().getSelectedSlot(), ClickType.SWAP, p);
            timer = 0;
            return;
        }
        p.getInventory().setSelectedSlot(slot);
        turn(p, p.getYRot(), -80f); // nhìn lên trời để không bấm nhầm dân làng
        if (timer < 8) return;
        eating = true;
        mc.options.keyShift.setDown(true); // ngồi để không mở nhầm rương
        mc.options.keyUse.setDown(true);
        if (!p.isUsingItem() && timer % 4 == 0) mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        if (timer > 200) giveUpEat(mc, p, "Không ăn được");
    }

    private void endEat(Minecraft mc, LocalPlayer p) {
        release(mc);
        if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        if (eatOnly) {
            eatOnly = false;
            running = false;
        }
        go(State.FIND);
    }

    private void giveUpEat(Minecraft mc, LocalPlayer p, String why) {
        say(mc, why + ", 1 phút nữa thử lại");
        eatAt = now + 20 * 60;
        endEat(mc, p);
    }

    private void find(Minecraft mc, LocalPlayer p) {
        if (mc.screen instanceof AbstractContainerScreen<?> || timer < 10) return;
        int crops = (carrot ? count(p, Items.CARROT) : 0) + (potato ? count(p, Items.POTATO) : 0);
        int pumpkins = pumpkin ? count(p, Items.PUMPKIN) : 0;
        int emeralds = count(p, Items.EMERALD);
        if (chest != null && emeralds >= depositAt) {
            walkToBox(chest, false);
            return;
        }
        if (forgetAt <= now) { // 5 phút xem lại các rương một lần
            checked.clear();
            forgetAt = now + 20 * 300;
        }
        if (pumpkin && pumpkins < 6 && p.getInventory().getFreeSlot() >= 0) {
            BlockPos box = findBox(mc, p);
            if (box != null) { walkToBox(box, true); return; }
        }
        if (autoShop && excess(p)) { // dư quá nửa túi thì đem /sell
            forceExcess = true;
            sellTries = 0;
            go(State.TRIM);
            return;
        }
        boolean low = autoShop && (carrot && count(p, Items.CARROT) < 26 || potato && count(p, Items.POTATO) < 26);
        if (low || crops + pumpkins == 0) { shop(mc, p); return; }
        if (now < roundWait) { // đang nghỉ: đi săn /ah
            if (autoAh && !ahItems.isEmpty() && p.getInventory().getFreeSlot() >= 0) {
                ahTries = 0;
                say(mc, "Đang nghỉ, mở /ah săn đồ");
                go(State.AH);
            }
            return;
        }
        toChest = false;
        tries = 0;
        target = null;
        double best = RANGE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.getType() != EntityType.VILLAGER || !e.isAlive()) continue;
            if (e instanceof LivingEntity l && l.isBaby()) continue;
            if (farmerOnly && !(e instanceof Villager v && v.getVillagerData().profession().is(VillagerProfession.FARMER))) continue;
            if (finished.contains(e.getId()) || skip.getOrDefault(e.getId(), 0L) > now) continue;
            double d = p.distanceTo(e);
            if (d < best) { best = d; target = e; }
        }
        if (target != null) { go(State.WALK); return; }
        timer = 0;
        boolean resting = skip.values().stream().anyMatch(until -> until > now);
        if (!finished.isEmpty() || resting) { // không còn ai trade được: nghỉ 30 giây
            finished.clear();
            skip.clear();
            boxMiss = 0;
            roundWait = now + 20 * 30;
            say(mc, "Đã trade hết một vòng, 30 giây nữa quay lại kiểm tra");
        }
    }

    private void walkToBox(BlockPos pos, boolean fetch) {
        dest = pos;
        fetching = fetch;
        toChest = true;
        tries = 0;
        go(State.WALK);
    }

    /** Rương / shulker / thùng gần nhất (trong 8 block) chưa xem. */
    private BlockPos findBox(Minecraft mc, LocalPlayer p) {
        BlockPos at = p.blockPosition(), best = null;
        for (BlockPos known : pumpkinBoxes) { // rương nhớ là có bí ngô được xem trước
            if (!checked.contains(known) && known.distSqr(at) < 1024 && (best == null || known.distSqr(at) < best.distSqr(at))) {
                best = known;
            }
        }
        if (best != null) return best;
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-12, -3, -12), at.offset(12, 3, 12))) {
            if (pos.equals(chest) || checked.contains(pos)) continue;
            BlockState st = mc.level.getBlockState(pos);
            if (chest != null && st.getBlock() instanceof ChestBlock && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && pos.relative(ChestBlock.getConnectedDirection(st)).equals(chest)) continue;
            Block b = mc.level.getBlockState(pos).getBlock();
            if (!(b instanceof ChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock)) continue;
            if (best == null || pos.distSqr(at) < best.distSqr(at)) best = pos.immutable();
        }
        return best;
    }

    // lấy đúng 1 stack bí ngô từ rương / shulker đang mở
    private void take(Minecraft mc, LocalPlayer p) {
        if (timer < 8) return;
        AbstractContainerMenu menu = p.containerMenu;
        if (menu == p.inventoryMenu) { go(State.FIND); return; }
        for (int i = 0; i < menu.slots.size() - 36; i++) {
            if (!menu.getSlot(i).getItem().is(Items.PUMPKIN)) continue;
            mc.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, p);
            p.closeContainer();
            if (pumpkinBoxes.add(dest)) save();
            boxMiss = 0;
            say(mc, "Đã lấy bí ngô");
            go(State.FIND);
            return;
        }
        remember(mc.level, dest);
        if (pumpkinBoxes.remove(dest)) save();
        boxMiss++;
        p.closeContainer();
        go(State.FIND);
    }

    private Vec3 goal() {
        return toChest ? Vec3.atCenterOf(dest) : target.getEyePosition();
    }

    private void lookAt(LocalPlayer p, Vec3 g) {
        double dx = g.x - p.getX();
        double dy = g.y - p.getEyeY();
        double dz = g.z - p.getZ();
        turn(p, (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f,
                (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    /** Đặt hướng cần nhìn; việc quay diễn ra mỗi khung hình nên không bị giật. */
    private float turn(LocalPlayer p, float yaw, float pitch) {
        wantYaw = yaw;
        wantPitch = pitch;
        turning = true;
        return Math.abs(Mth.wrapDegrees(yaw - p.getYRot()));
    }

    private void smoothTurn() {
        long t = System.nanoTime();
        float dt = Math.min((t - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = t;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || !running || !turning || mc.screen instanceof AbstractContainerScreen<?>) return;
        float k = 1f - (float) Math.exp(-dt * 16f);
        p.setYRot(p.getYRot() + Mth.wrapDegrees(wantYaw - p.getYRot()) * k);
        p.setXRot(p.getXRot() + (wantPitch - p.getXRot()) * k);
    }

    private void walk(Minecraft mc, LocalPlayer p) {
        if (mc.screen instanceof AbstractContainerScreen<?>) { release(mc); timer = 0; return; }
        if (!toChest && !target.isAlive()) { done(mc, p); return; }
        if (timer > (toChest ? 800 : 400)) {
            if (toChest) { boxFailed(mc, "Không đi tới được rương"); return; }
            say(mc, "Không đi tới được dân làng này, bỏ qua");
            done(mc, p);
            return;
        }
        if (path == null) {
            release(mc);
            path = PathFinder.find(mc.level, p, goal());
            step = 0;
            stepTicks = 0;
            if (path == null) {
                if (toChest) { boxFailed(mc, "Không tìm được đường tới rương"); return; }
                say(mc, "Không có đường tới dân làng này, bỏ qua");
                done(mc, p);
                return;
            }
        }
        BlockPos node = path.get(step);
        double dx = node.getX() + 0.5 - p.getX();
        double dz = node.getZ() + 0.5 - p.getZ();
        if (Math.hypot(dx, dz) < 0.35 && Math.abs(node.getY() - p.getY()) < 1.2) {
            stepTicks = 0;
            if (++step >= path.size()) {
                release(mc);
                go(State.AIM);
            }
            return;
        }
        if (++stepTicks > 40) { // bị kẹt thì tìm đường lại
            if (++repaths > 3) timer = 10000;
            path = null;
            return;
        }
        float off = turn(p, (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f, 10f);
        mc.options.keyUp.setDown(off < 45f); // quay gần đúng hướng rồi mới bước
        p.setSprinting(sprint && off < 20f && step < path.size() - 1);
        mc.options.keyJump.setDown(node.getY() > p.getY() + 0.6 || p.isInWater());
    }

    // quay mặt, chờ server nhận hướng nhìn rồi mới bấm
    private void aim(Minecraft mc, LocalPlayer p) {
        if (!toChest && !target.isAlive()) { done(mc, p); return; }
        lookAt(p, goal());
        if (timer < 5) return;
        tries++;
        if (toChest) {
            BlockHitResult hit = seeBox(mc, p);
            BlockPos above = dest.above();
            if (mc.level.getBlockState(dest).getBlock() instanceof ChestBlock
                    && mc.level.getBlockState(above).isRedstoneConductor(mc.level, above)) {
                boxFailed(mc, "Rương bị khối đè lên nên game không cho mở");
                return;
            }
            if (hit == null) { boxFailed(mc, "Không nhìn thấy rương"); return; }
            lookAt(p, hit.getLocation());
            openingChest = true;
            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
            openingChest = false;
        } else {
            EntityHitResult hit = new EntityHitResult(target, target.position().add(0, target.getBbHeight() * 0.6, 0));
            InteractionResult r = mc.gameMode.interactAt(p, target, hit, InteractionHand.MAIN_HAND);
            if (!r.consumesAction()) mc.gameMode.interact(p, target, InteractionHand.MAIN_HAND);
        }
        p.swing(InteractionHand.MAIN_HAND);
        go(State.OPENING);
    }

    /** Tìm mặt rương thực sự nhìn thấy được, kể cả khi rương ở trên cao. */
    private BlockHitResult seeBox(Minecraft mc, LocalPlayer p) {
        Vec3 center = Vec3.atCenterOf(dest);
        Vec3 eye = p.getEyePosition();
        for (Direction side : new Direction[] {null, Direction.DOWN, Direction.NORTH, Direction.SOUTH,
                Direction.WEST, Direction.EAST, Direction.UP}) {
            Vec3 aim = side == null ? center
                    : center.add(side.getStepX() * 0.4, side.getStepY() * 0.4, side.getStepZ() * 0.4);
            BlockHitResult hit = mc.level.clip(new ClipContext(eye, aim,
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(dest)
                    && eye.distanceTo(hit.getLocation()) <= 4.5) return hit;
        }
        return null;
    }

    private void opening(Minecraft mc, LocalPlayer p) {
        if (!toChest && p.containerMenu instanceof MerchantMenu m && !m.getOffers().isEmpty()) {
            go(State.TRADING);
        } else if (toChest && p.containerMenu != p.inventoryMenu) {
            go(fetching ? State.TAKE : State.DEPOSIT);
        } else if (timer > 30) {
            if (tries < 3) { go(State.AIM); return; }
            if (toChest) { boxFailed(mc, "Không mở được rương"); return; }
            say(mc, "Bấm 3 lần không mở được dân làng, thử lại sau");
            done(mc, p);
            if (target != null) skip.put(target.getId(), now + 200);
        }
    }

    private void boxFailed(Minecraft mc, String why) {
        release(mc);
        if (fetching) { // bỏ qua rương này, tìm rương khác
            remember(mc.level, dest);
            boxMiss++;
            go(State.FIND);
        } else {
            stop(mc, why + ". Đã dừng.");
        }
    }

    private void deposit(Minecraft mc, LocalPlayer p) {
        if (!(p.containerMenu instanceof ChestMenu menu)) { go(State.FIND); return; }
        if (timer < Math.max(delay, 3)) return;
        timer = 0;
        for (int i = menu.getRowCount() * 9; i < menu.slots.size(); i++) {
            if (!menu.getSlot(i).getItem().is(Items.EMERALD)) continue;
            int total = count(p, Items.EMERALD);
            stall = total == lastCount ? stall + 1 : 0;
            lastCount = total;
            if (stall >= 4) {
                p.closeContainer();
                stop(mc, "Rương đầy. Đã dừng.");
                return;
            }
            mc.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, p);
            return;
        }
        p.closeContainer();
        say(mc, "Đã cất ngọc vào rương");
        go(State.FIND);
    }

    private void trade(Minecraft mc, LocalPlayer p) {
        if (!(p.containerMenu instanceof MerchantMenu menu)) { done(mc, p); return; }
        if (timer < delay) return; // nghỉ giữa các thao tác
        timer = 0;

        if (selected >= 0) {
            mc.gameMode.handleInventoryMouseClick(menu.containerId, 2, 0, ClickType.QUICK_MOVE, p);
            selected = -1;
            return;
        }

        int need = 0;
        boolean lacking = false;
        for (int i = 0; i < menu.getOffers().size(); i++) {
            MerchantOffer o = menu.getOffers().get(i);
            ItemStack cost = o.getCostA();
            Item item = cost.getItem();
            boolean wanted = carrot && item == Items.CARROT || potato && item == Items.POTATO
                    || pumpkin && item == Items.PUMPKIN;
            if (!wanted || !o.getCostB().isEmpty() || o.isOutOfStock()) continue;

            int have = count(p, item) + inSlot(menu, 0, item) + inSlot(menu, 1, item);
            if (have < cost.getCount()) {
                if (item == Items.PUMPKIN) lacking = true;
                else need = cost.getCount();
                continue;
            }

            int total = count(p, item) + inSlot(menu, 0, item);
            if (stall == 0 || total != lastCount) {
                stall = 1;
                lastCount = total;
                progressAt = now;
            } else if (now - progressAt > 40) { // 2 giây không trade được thì bỏ qua người này
                say(mc, "Dân làng này không nhận hàng, bỏ qua");
                done(mc, p);
                return;
            }
            selected = i;
            menu.setSelectionHint(i);
            menu.tryMoveItems(i);
            p.connection.send(new ServerboundSelectTradePacket(i));
            return;
        }

        if (need > 0 && (!carrot || count(p, Items.CARROT) < need) && (!potato || count(p, Items.POTATO) < need)) {
            shop(mc, p);
        } else if (need > 0 || lacking) { // thiếu hàng: chưa tính là xong
            if (target != null) skip.put(target.getId(), now + 20 * 30);
            release(mc);
            p.closeContainer();
            go(State.FIND);
        } else {
            done(mc, p);
        }
    }

    private void shop(Minecraft mc, LocalPlayer p) {
        release(mc);
        p.closeContainer();
        // phần lẻ không đủ trade thì vứt trước khi mua
        int c = count(p, Items.CARROT), t = count(p, Items.POTATO);
        if (autoShop && (carrot && c > 0 && c < 26 || potato && t > 0 && t < 26)) {
            sellTries = 0;
            go(State.TRIM);
            return;
        }
        if (!autoShop) { stop(mc, "Hết cà rốt / khoai tây. Đã dừng."); return; }
        p.connection.sendCommand("shop open food");
        buyFails = 0;
        lastBought = -1;
        buying = null;
        go(State.SHOP);
    }

    /** Số stack cho mỗi loại: nửa túi đồ, chừa 2 ô trống để nhận ngọc. */
    private int stacksEach(LocalPlayer p) {
        int usable = -(depositAt / 64 + 1) - (pumpkin ? 1 : 0) - (autoEat ? 1 : 0) - (autoAh && !ahItems.isEmpty() ? 1 : 0); // chừa ô cho ngọc và bí ngô
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty() || s.getItem() == Items.EMERALD || autoEat && s.getItem() == Items.GOLDEN_CARROT || pumpkin && s.getItem() == Items.PUMPKIN || carrot && s.getItem() == Items.CARROT || potato && s.getItem() == Items.POTATO) usable++;
        }
        return Math.max(0, usable / (carrot && potato ? 2 : 1));
    }

    private boolean wants(LocalPlayer p, Item item, int each) {
        int have = count(p, item);
        return have <= (each - 1) * 64 || have < 26;
    }

    private void buy(Minecraft mc, LocalPlayer p) {
        if (timer < 5) return;
        if (excess(p)) { // mua lố thì đem /sell
            p.closeContainer();
            forceExcess = true;
            sellTries = 0;
            go(State.TRIM);
            return;
        }
        int each = stacksEach(p);
        Item want = carrot && wants(p, Items.CARROT, each) ? Items.CARROT
                : potato && wants(p, Items.POTATO, each) ? Items.POTATO : null;
        if (each == 0) { closeAndStop(mc, p, "Túi đồ không còn chỗ để mua. Đã dừng."); return; }
        if (want == null) {
            p.closeContainer();
            go(State.FIND);
            return;
        }
        if (!(p.containerMenu instanceof ChestMenu menu)) {
            if (timer < 40) return;
            if (++buyFails > 5) { stop(mc, "Không mở được shop. Đã dừng."); return; }
            p.connection.sendCommand("shop open food");
            timer = 0;
            return;
        }
        timer = 0;
        if (menu.getRowCount() < 3) return;
        Item shown = menu.getSlot(13).getItem().getItem();
        if (shown == Items.CARROT || shown == Items.POTATO) { // bảng "Mua ..."
            if (shown != want) { click(mc, p, menu, 21); return; }
            if (menu.getSlot(23).getItem().isEmpty()) return; // bảng chưa tải xong
            ItemStack max = menu.getSlot(17).getItem();
            if (!max.isEmpty() && menu.getSlot(13).getItem().getCount() < 64) { // nút "đặt 64"; shop ẩn nút này khi đã đủ 64
                String name = max.getHoverName().getString();
                if (!name.contains("64")) { closeAndStop(mc, p, "Nút lạ, chưa mua gì: " + name); return; }
                click(mc, p, menu, 17);
                return;
            }
            // bấm xác nhận liên tục; lâu mà hàng không tăng thì dừng
            int have = count(p, want);
            if (buying != want || have > lastBought) {
                buying = want;
                lastBought = have;
                waitTicks = 0;
            } else if ((waitTicks += 5) > 80) {
                closeAndStop(mc, p, "Mua không được (hết tiền?). Đã dừng.");
                return;
            } else if (have > (each - 4) * 64) {
                return; // gần đủ: chờ hàng về rồi mới bấm tiếp để khỏi mua lố
            }
            click(mc, p, menu, 23); // ✓ xác nhận
            return;
        }
        for (int i = 9; i < 18; i++) { // trang chính của shop food
            if (menu.getSlot(i).getItem().is(want)) { click(mc, p, menu, i); return; }
        }
    }

    /** Stack này có cần đem bán không: phần lẻ dưới 26, hoặc phần dư quá nửa túi. */
    private boolean sellable(LocalPlayer p, ItemStack s, int each) {
        Item item = s.getItem();
        if (!(carrot && item == Items.CARROT || potato && item == Items.POTATO)) return false;
        if (needRoom) return true;
        return count(p, item) < 26 || forceExcess && each > 0 && count(p, item) - s.getCount() >= each * 64;
    }

    private void sell(Minecraft mc, LocalPlayer p) {
        if (timer < 4) return;
        int each = stacksEach(p);
        if (p.containerMenu instanceof ChestMenu menu && menu.getRowCount() == 6) {
            if (timer < 8 && lastCount == 0) return;
            timer = 4;
            for (int i = 54; i < menu.slots.size(); i++) {
                if (!sellable(p, menu.getSlot(i).getItem(), each)) continue;
                if (++lastCount > 50) { closeAndStop(mc, p, "Không bỏ được đồ vào /sell. Đã dừng."); return; }
                mc.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, p);
                needRoom = false; // chỉ cần trống 1 ô
                return;
            }
            p.closeContainer(); // đóng bảng là bán
            say(mc, "Đã bán đồ dư");
            finishSell(mc);
            return;
        }
        boolean any = false;
        for (int i = 0; i < 36; i++) any |= sellable(p, p.getInventory().getItem(i), each);
        if (!any) { finishSell(mc); return; }
        if (sellTries == 0 || timer > 40) {
            if (++sellTries > 3) { stop(mc, "Không mở được /sell. Đã dừng."); return; }
            p.closeContainer();
            p.connection.sendCommand("sell");
            lastCount = 0;
            timer = 0;
        }
    }

    private void finishSell(Minecraft mc) {
        forceExcess = false;
        needRoom = false;
        if (stopAfterTrim) { stop(mc, "Xong"); return; }
        go(State.FIND);
    }

    private void click(Minecraft mc, LocalPlayer p, ChestMenu menu, int slot) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.PICKUP, p);
    }

    private void closeAndStop(Minecraft mc, LocalPlayer p, String why) {
        p.closeContainer();
        stop(mc, why);
    }

    private void done(Minecraft mc, LocalPlayer p) {
        release(mc);
        p.closeContainer();
        if (target != null) finished.add(target.getId());
        boxMiss = 0;
        go(State.FIND);
    }

    private static int inSlot(MerchantMenu menu, int slot, Item item) {
        ItemStack s = menu.getSlot(slot).getItem();
        return s.getItem() == item ? s.getCount() : 0;
    }

    private static int count(LocalPlayer p, Item item) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.getItem() == item) n += s.getCount();
        }
        return n;
    }

    private void release(Minecraft mc) {
        if (mc.player != null) mc.player.setSprinting(false);
        if (eating) {
            mc.options.keyUse.setDown(false);
            mc.options.keyShift.setDown(false);
            eating = false;
        }
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    private static void say(Minecraft mc, String text) {
        lastMsg = text;
        lastMsgAt = System.currentTimeMillis();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[Hades] " + text), false);
    }
}
