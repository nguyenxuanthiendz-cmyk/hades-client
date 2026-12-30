package vn.autotrade;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionResult;
import vn.autotrade.mixin.DisplayAccessor;
import vn.autotrade.mixin.BlockDisplayAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Display;
import org.joml.Vector3f;
import com.mojang.math.Transformation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Auto Build: đọc file .litematic và tự đặt block trong tầm tay. */
public class Builder {
    public static final Builder INSTANCE = new Builder();
    public boolean on;
    public int range = 4, delay = 3;
    public boolean frame = true, autoWalk = true, easyRedstone = true;
    private record Plan(BlockPos pos, int slot, Vec3 hit, Direction face, BlockPos base, float yaw, float pitch) {}
    private Plan pending;
    private List<BlockPos> path;
    private BlockPos goal;
    private int step, stuck, idle, back, ticks;
    private final Map<BlockPos, Integer> skip = new HashMap<>();
    private final Map<BlockPos, BlockState> plan = new HashMap<>(); // vị trí tính từ góc nhỏ nhất
    private BlockPos origin;
    private String file = "";
    private int timer;

    public String fileName() { return file.isEmpty() ? "-" : file.length() > 22 ? file.substring(0, 20) + "…" : file; }

    public int size() { return plan.size(); }

    public String originText() { return origin == null ? "-" : origin.toShortString(); }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[Hades] " + text), false);
    }

    private static Path folder() { return Minecraft.getInstance().gameDirectory.toPath().resolve("schematics"); }

    /** Bấm lần lượt qua các file trong thư mục schematics. */
    public void nextFile() {
        List<String> names = new ArrayList<>();
        try {
            Files.createDirectories(folder());
            try (Stream<Path> list = Files.list(folder())) {
                list.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".litematic")).sorted().forEach(names::add);
            }
        } catch (IOException e) {
            say("Không đọc được thư mục schematics");
            return;
        }
        if (names.isEmpty()) { say("Hãy bỏ file .litematic vào thư mục .minecraft/schematics"); return; }
        load(names.get((names.indexOf(file) + 1) % names.size()));
    }

    private void load(String name) {
        on = false;
        plan.clear();
        clearGhosts();
        file = name;
        Map<String, Block> blocks = new HashMap<>();
        for (Block b : BuiltInRegistries.BLOCK) blocks.put(BuiltInRegistries.BLOCK.getKey(b).toString(), b);
        try {
            CompoundTag regions = NbtIo.readCompressed(folder().resolve(name), NbtAccounter.unlimitedHeap())
                    .getCompoundOrEmpty("Regions");
            Map<BlockPos, BlockState> found = new HashMap<>();
            for (String key : regions.keySet()) {
                CompoundTag r = regions.getCompoundOrEmpty(key);
                CompoundTag pos = r.getCompoundOrEmpty("Position"), size = r.getCompoundOrEmpty("Size");
                int sx = size.getIntOr("x", 0), sy = size.getIntOr("y", 0), sz = size.getIntOr("z", 0);
                BlockPos min = new BlockPos(pos.getIntOr("x", 0) + (sx < 0 ? sx + 1 : 0),
                        pos.getIntOr("y", 0) + (sy < 0 ? sy + 1 : 0), pos.getIntOr("z", 0) + (sz < 0 ? sz + 1 : 0));
                sx = Math.abs(sx);
                sy = Math.abs(sy);
                sz = Math.abs(sz);
                ListTag palette = r.getListOrEmpty("BlockStatePalette");
                long[] data = r.getLongArray("BlockStates").orElse(new long[0]);
                int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, palette.size() - 1)));
                long volume = (long) sx * sy * sz;
                if (volume > 2_000_000 || data.length * 64L < volume * bits) throw new IOException("quá lớn hoặc hỏng");
                for (int i = 0; i < volume; i++) {
                    long start = (long) i * bits;
                    int word = (int) (start >>> 6), off = (int) (start & 63);
                    long v = data[word] >>> off;
                    if (off + bits > 64) v |= data[word + 1] << (64 - off);
                    int id = (int) (v & ((1L << bits) - 1));
                    CompoundTag entry = palette.getCompoundOrEmpty(id);
                    Block b = blocks.get(entry.getStringOr("Name", ""));
                    if (b == null || b.asItem() == Items.AIR) continue;
                    BlockState want = b.defaultBlockState();
                    CompoundTag props = entry.getCompoundOrEmpty("Properties");
                    for (String n : props.keySet()) {
                        Property<?> prop = b.getStateDefinition().getProperty(n);
                        if (prop != null) want = with(want, prop, props.getStringOr(n, ""));
                    }
                    found.put(min.offset(i % sx, i / (sx * sz), i / sx % sz), want);
                }
            }
            if (found.isEmpty()) { say("File không có block nào đặt được"); return; }
            int x = found.keySet().stream().mapToInt(BlockPos::getX).min().orElse(0);
            int y = found.keySet().stream().mapToInt(BlockPos::getY).min().orElse(0);
            int z = found.keySet().stream().mapToInt(BlockPos::getZ).min().orElse(0);
            found.forEach((p, b) -> plan.put(p.offset(-x, -y, -z), b));
            say("Đã nạp " + name + ": " + plan.size() + " block");
        } catch (IOException | RuntimeException e) {
            say("Không đọc được file: " + e.getMessage());
        }
    }

    /** Góc bản thiết kế = chỗ đang đứng; công trình trải theo hướng Đông (+X) và Nam (+Z). */
    public void setOrigin() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        origin = p.blockPosition();
        scaffolds.clear();
        clearGhosts();
        say("Góc công trình: " + origin.toShortString() + " (trải về +X và +Z)");
    }

    public void toggle(Trader trader) {
        if (!on && (plan.isEmpty() || origin == null)) { say("Hãy chọn file và đặt vị trí trước"); return; }
        on = !on;
        if (on && trader.running) trader.stop(Minecraft.getInstance(), "Tạm dừng Auto Trade để xây");
        say(on ? "Auto Build BẬT: đi quanh công trình, bot tự đặt" : "Auto Build TẮT");
    }

    private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> prop, String value) {
        return prop.getValue(value).map(v -> s.setValue(prop, v)).orElse(s);
    }

    public void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) { on = false; return; }
        ticks++;
        if (easyWait > 0 && --easyWait == 0) {
            placing = true;
            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, easyHit);
            placing = false;
            p.swing(InteractionHand.MAIN_HAND);
            p.setYRot(easyYaw);
            p.setXRot(easyPitch);
        }
        if (ticks % 8 == 0) drawFrame(mc, p);
        if (on && origin != null && ticks % 40 == 0) {
            left = 0;
            for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) {
                if (mc.level.getBlockState(origin.offset(e.getKey())).canBeReplaced()) left++;
            }
        }
        if (on && buying != null) {
            auction(mc, p);
            return;
        }
        if (!on) { spent = 0; cost = 0; buying = null; unavailable.clear(); }
        if (on && box != null && p.containerMenu != p.inventoryMenu) {
            takeFrom(mc, p);
            return;
        }
        if (!on || mc.screen != null) {
            if (!on) { box = null; opened.clear(); }
            if (pillar > 0) { pillar = 0; mc.options.keyJump.setDown(false); }
            if (sneaking) { sneaking = false; mc.options.keyShift.setDown(false); }
            stopWalking(mc);
            if (mining != null) { mining = null; mc.options.keyAttack.setDown(false); }
            pending = null;
            target = null;
            if (mc.screen != null) resumeAt = ticks + 40;
            return;
        }
        if (ticks < resumeAt) return;
        if (pillar > 0) { pillarUp(mc, p); return; }
        if (mining != null) { mine(mc, p); return; }
        if (path != null) { walk(mc, p); return; }
        if (++timer < delay) return;
        timer = 0;
        if (pending != null) { place(mc, p); return; }
        if (sneaking) { sneaking = false; mc.options.keyShift.setDown(false); }
        if (!adjust(mc, p)) work(mc, p);
    }

    private int pillar, easyWait;
    private double pillarY;
    private boolean placing;
    private BlockHitResult easyHit;
    private float easyYaw, easyPitch;

    private static final List<Item> SCAFFOLD = List.of(Items.COBBLESTONE, Items.DIRT, Items.COBBLED_DEEPSLATE,
            Items.NETHERRACK, Items.STONE,
            Items.DEEPSLATE, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF);

    private boolean sneaking;
    private int nextScan;
    public boolean cleanup = true;
    private final java.util.Set<BlockPos> scaffolds = new java.util.HashSet<>(); // chỉ block kê do bot đặt
    private BlockPos mining;
    public boolean restock = true;
    private final java.util.Set<BlockPos> opened = new java.util.HashSet<>();
    private final Map<Item, Integer> need = new HashMap<>(); // vật liệu còn thiếu
    private BlockPos box;
    private int boxTries, boxOpen;
    public boolean buyAh;                        // tự mua trên /ah (mặc định tắt)
    public int budget = 5;                       // tổng tiền tối đa (triệu $)
    public int preview = 600;                    // số block xem trước tối đa
    private int left;
    private boolean opening;
    private final java.util.Set<BlockPos> supply = new java.util.HashSet<>(); // rương vật liệu đã đánh dấu
    private double spent, cost;
    private Item buying;
    private int buyCount, haveBefore, ahWait, ahTries;
    private final java.util.Set<Item> unavailable = new java.util.HashSet<>();
    private int mineTicks;
    private int resumeAt, nextSearch;
    private final Map<BlockPos, Integer> adjustAt = new HashMap<>();
    private Double standY;
    private String status = "";
    private BlockPos target;   // làm xong block này mới qua block khác
    private int tries;

    private void pillarUp(Minecraft mc, LocalPlayer p) {
        pillar--;
        p.setXRot(90);
        mc.options.keyJump.setDown(true);
        if (p.getY() > pillarY + 1.05) {
            BlockPos base = BlockPos.containing(p.getX(), pillarY - 0.5, p.getZ());
            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(
                    new Vec3(p.getX(), base.getY() + 1, p.getZ()), Direction.UP, base, false));
            p.swing(InteractionHand.MAIN_HAND);
            scaffolds.add(base.above());
            pillar = 0;
        }
        if (pillar == 0) mc.options.keyJump.setDown(false);
    }

    /** Easy Redstone: bạn bấm đặt một lần, mod tự quay đúng hướng theo bản thiết kế. */
    public InteractionResult easy(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
        if (on || placing || !easyRedstone || origin == null || !world.isClientSide()
                || !(player instanceof LocalPlayer p)) return InteractionResult.PASS;
        BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
        BlockState want = plan.get(pos.subtract(origin));
        ItemStack stack = p.getItemInHand(hand);
        if (want == null || hand != InteractionHand.MAIN_HAND || !stack.is(want.getBlock().asItem())) return InteractionResult.PASS;
        float yaw = p.getYRot(), pitch = p.getXRot();
        BlockPlaceContext context = new BlockPlaceContext(p, hand, stack, hit);
        BlockState now = want.getBlock().getStateForPlacement(context);
        if (now != null && matches(want, now)) return InteractionResult.PASS;
        for (Direction d : Direction.values()) {
            p.setYRot(d.getAxis().isVertical() ? yaw : d.toYRot());
            p.setXRot(d == Direction.UP ? -90 : d == Direction.DOWN ? 90 : 0);
            BlockState got = want.getBlock().getStateForPlacement(new BlockPlaceContext(p, hand, stack, hit));
            if (got != null && matches(want, got)) {
                easyYaw = yaw;
                easyPitch = pitch;
                easyHit = hit;
                easyWait = 2;
                return InteractionResult.FAIL;
            }
        }
        p.setYRot(yaw);
        p.setXRot(pitch);
        return InteractionResult.PASS;
    }

    // chọn block thấp nhất, gần nhất còn thiếu
    private BlockPos nextTarget(Minecraft mc, LocalPlayer p) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) {
            BlockPos pos = origin.offset(e.getKey());
            double score = pos.getY() * 1000.0 + Math.sqrt(pos.distSqr(p.blockPosition()));
            if (score >= bestScore || skip.getOrDefault(pos, 0) > ticks || !mc.level.getBlockState(pos).canBeReplaced()
                    || slotOf(p, e.getValue().getBlock().asItem()) < 0 || !supported(mc, pos)) continue;
            best = pos;
            bestScore = score;
        }
        return best;
    }

    private boolean supported(Minecraft mc, BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (!mc.level.getBlockState(pos.relative(side)).canBeReplaced()) return true;
        }
        return false;
    }

    private void work(Minecraft mc, LocalPlayer p) {
        if (target != null && !mc.level.getBlockState(target).canBeReplaced()) target = null;
        if (target == null) {
            if (ticks < nextScan) return;
            target = nextTarget(mc, p);
            if (target == null) nextScan = ticks + 20;
            tries = 0;
            standY = null;
            if (target == null) {
                status = "Chờ: không còn block nào đặt được (kiểm tra vật liệu)";
                if (restock && fetch(mc, p)) return;
                if (buyAh && startBuying(p)) return;
                if (cleanup && !scaffolds.isEmpty()) clean(mc, p);
                return;
            }
        }
        BlockState want = plan.get(target.subtract(origin));
        String name = new ItemStack(want.getBlock().asItem()).getHoverName().getString();
        if (++tries > 40) { giveUp("Không đặt được " + name + " ở " + target.toShortString() + ", bỏ qua"); return; }
        int slot = slotOf(p, want.getBlock().asItem());
        if (slot < 0) { target = null; return; }
        if (p.getDeltaMovement().horizontalDistance() > 0.01) return; // chờ đứng hẳn
        if (tries <= 8 && !p.getBoundingBox().intersects(new AABB(target))) { // đặt được từ chỗ đang đứng thì khỏi đi
            pending = aim(mc, p, p.getEyePosition(), target, want, slot);
            if (pending != null) {
                status = "Đang đặt " + name;
                p.setYRot(pending.yaw);
                p.setXRot(pending.pitch);
                return;
            }
        }
        if (standY != null && p.getY() < standY - 0.1 && p.onGround()) { // đã tới chỗ, còn phải kê cao
            status = "Đang nhảy kê lên cao";
            jumpUp(mc, p);
            return;
        }
        if (!autoWalk) { status = "Hãy lại gần " + target.toShortString(); return; }
        status = "Đang đi tới chỗ đặt " + name;
        if (ticks < nextSearch) return;
        nextSearch = ticks + 20;
        findSpot(mc, p, want, slot);
    }

    // tìm bất kỳ chỗ đứng nào (kể cả phải kê cao) mà từ đó đặt đúng hướng được
    private void findSpot(Minecraft mc, LocalPlayer p, BlockState want, int slot) {
        BlockPos aimAt = target;
        double[] height = {0};
        int[] budgetAim = {150};
        PathFinder.accept = cell -> {
            if (Math.abs(cell.getX() - aimAt.getX()) > 4 || Math.abs(cell.getZ() - aimAt.getZ()) > 4 || cell.equals(aimAt) || cell.above().equals(aimAt)
                    || (tries > 8 && cell.equals(p.blockPosition()))) return false;
            for (int h = 0; h <= 4; h++) {
                if (h > 0 && (!mc.level.getBlockState(cell.above(h + 1)).canBeReplaced()
                        || plan.containsKey(cell.above(h - 1).subtract(origin)) || cell.above(h - 1).equals(aimAt))) return false;
                Vec3 eye = new Vec3(cell.getX() + 0.5, cell.getY() + h + 1.62, cell.getZ() + 0.5);
                if (eye.distanceTo(Vec3.atCenterOf(aimAt)) <= 4.3 && budgetAim[0]-- > 0 && aim(mc, p, eye, aimAt, want, slot) != null) {
                    height[0] = h;
                    return true;
                }
            }
            return false;
        };
        path = PathFinder.find(mc.level, p, Vec3.atCenterOf(aimAt));
        PathFinder.accept = null;
        step = 0;
        stuck = 0;
        if (path == null) {
            giveUp("Không tìm được chỗ đứng cho " + target.toShortString());
            return;
        }
        BlockPos end = path.get(path.size() - 1);
        standY = height[0] > 0 ? end.getY() + height[0] : null;
    }

    // đi tới rương gần nhất (ngoài công trình) để lấy thứ còn thiếu
    /** Cầm rương hoặc shulker rồi chuột phải vào rương: đánh dấu / bỏ đánh dấu kho vật liệu. */
    public InteractionResult markSupply(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
        Item held = player.getItemInHand(hand).getItem();
        if (opening || on || !world.isClientSide() || player.isShiftKeyDown() || !(held == Items.CHEST
                || Block.byItem(held) instanceof net.minecraft.world.level.block.ShulkerBoxBlock)) return InteractionResult.PASS;
        Block b = world.getBlockState(hit.getBlockPos()).getBlock();
        if (!(b instanceof net.minecraft.world.level.block.ChestBlock || b instanceof net.minecraft.world.level.block.BarrelBlock
                || b instanceof net.minecraft.world.level.block.ShulkerBoxBlock)) return InteractionResult.PASS;
        BlockPos pos = hit.getBlockPos().immutable();
        boolean added = !supply.remove(pos) && supply.add(pos);
        say((added ? "Đã đánh dấu kho vật liệu " : "Đã bỏ đánh dấu ") + pos.toShortString() + " (" + supply.size() + " rương)");
        return InteractionResult.FAIL;
    }

    private boolean fetch(Minecraft mc, LocalPlayer p) {
        need.clear();
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) {
            if (mc.level.getBlockState(origin.offset(e.getKey())).canBeReplaced()) {
                need.merge(e.getValue().getBlock().asItem(), 1, Integer::sum);
            }
        }
        need.entrySet().removeIf(e -> slotOf(p, e.getKey()) >= 0);
        if (need.isEmpty()) return false;
        String names = String.join(", ", need.keySet().stream()
                .map(i -> new ItemStack(i).getHoverName().getString()).limit(3).toList());
        if (p.getInventory().getFreeSlot() < 0) { status = "Túi đầy, cần chỗ để lấy: " + names; return true; }
        if (box == null) {
            BlockPos at = p.blockPosition();
            for (BlockPos pos : supply) {
                if (!opened.contains(pos) && (box == null || pos.distSqr(at) < box.distSqr(at))) box = pos;
            }
            if (supply.isEmpty()) for (BlockPos pos : BlockPos.betweenClosed(at.offset(-12, -3, -12), at.offset(12, 4, 12))) {
                Block b = mc.level.getBlockState(pos).getBlock();
                if (!(b instanceof net.minecraft.world.level.block.ChestBlock
                        || b instanceof net.minecraft.world.level.block.BarrelBlock
                        || b instanceof net.minecraft.world.level.block.ShulkerBoxBlock)) continue;
                if (opened.contains(pos) || plan.containsKey(pos.subtract(origin))) continue;
                if (box == null || pos.distSqr(at) < box.distSqr(at)) box = pos.immutable();
            }
            boxTries = 0;
            if (box == null) { status = "Thiếu: " + names + " (không còn rương nào)"; return false; }
        }
        status = "Đi lấy " + names;
        BlockHitResult hit = face(mc, p, box);
        if (hit != null) {
            if (++boxTries > 4) { opened.add(box); box = null; return true; }
            p.setYRot((float) Math.toDegrees(Math.atan2(hit.getLocation().z - p.getZ(), hit.getLocation().x - p.getX())) - 90f);
            boxOpen = 0;
            opening = true;
            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
            opening = false;
            resumeAt = ticks + 10;
            return true;
        }
        path = PathFinder.find(mc.level, p, Vec3.atCenterOf(box));
        step = 0;
        stuck = 0;
        if (path == null) { opened.add(box); box = null; }
        return true;
    }

    private void takeFrom(Minecraft mc, LocalPlayer p) {
        if (++boxOpen < 16 || boxOpen % 8 != 0) return; // chờ server gửi đồ, rồi lấy từ từ
        var menu = p.containerMenu;
        if (p.getInventory().getFreeSlot() >= 0) {
            for (int i = 0; i < menu.slots.size() - 36; i++) {
                ItemStack stack = menu.getSlot(i).getItem();
                if (stack.isEmpty() || need.getOrDefault(stack.getItem(), 0) <= 0) continue;
                need.merge(stack.getItem(), -stack.getCount(), Integer::sum);
                mc.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, p);
                return;
            }
        }
        BlockState s = mc.level.getBlockState(box);
        opened.add(box);
        if (s.getBlock() instanceof net.minecraft.world.level.block.ChestBlock
                && s.getValue(net.minecraft.world.level.block.ChestBlock.TYPE)
                != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
            opened.add(box.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(s)));
        }
        box = null;
        p.closeContainer();
        resumeAt = ticks + 10;
    }

    private boolean startBuying(LocalPlayer p) {
        if (p.getInventory().getFreeSlot() < 0 || spent >= budget * 1_000_000.0) return false;
        need.clear();
        Minecraft mc = Minecraft.getInstance();
        plan.forEach((pos, state) -> {
            if (mc.level.getBlockState(origin.offset(pos)).canBeReplaced()) need.merge(state.getBlock().asItem(), 1, Integer::sum);
        });
        for (Item item : need.keySet()) {
            if (unavailable.contains(item) || countOf(p, item) >= need.get(item)) continue;
            buying = item;
            cost = 0;
            ahWait = 100;
            ahTries = 0;
            return true;
        }
        return false;
    }

    private static int countOf(LocalPlayer p, Item item) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            if (p.getInventory().getItem(i).is(item)) n += p.getInventory().getItem(i).getCount();
        }
        return n;
    }

    private void stopBuying(LocalPlayer p, String why) {
        if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        say(why);
        buying = null;
        cost = 0;
        resumeAt = ticks + 20;
    }

    private void auction(Minecraft mc, LocalPlayer p) {
        ahWait++;
        String name = BuiltInRegistries.ITEM.getKey(buying).getPath().replace('_', ' ');
        status = "Đang mua " + name + " trên /ah (đã tiêu $" + (long) spent + ")";
        if (cost > 0 && countOf(p, buying) > haveBefore) { // hàng đã về túi
            spent += cost;
            say("Đã mua " + name + " giá $" + (long) cost);
            stopBuying(p, "Tổng đã tiêu $" + (long) spent);
            return;
        }
        if (!(p.containerMenu instanceof net.minecraft.world.inventory.ChestMenu menu)) {
            if (ahWait < 60) return;
            if (++ahTries > 3 || cost > 0) {
                unavailable.add(buying);
                stopBuying(p, "Không mua được " + name + " (hết tiền?)");
                return;
            }
            p.connection.sendCommand("ah " + name);
            ahWait = 0;
            return;
        }
        if (ahWait < 20) return; // chờ bảng tải đủ
        if (menu.getRowCount() == 3) { // bảng "xác nhận mua"
            ItemStack shown = menu.getSlot(13).getItem();
            if (menu.getSlot(16).getItem().isEmpty()) return;
            boolean right = cost > 0 && shown.is(buying) && shown.getCount() == buyCount && Trader.price(shown) <= cost;
            mc.gameMode.handleInventoryMouseClick(menu.containerId, right ? 16 : 10, 0, ClickType.PICKUP, p);
            if (!right) cost = 0;
            ahWait = 0;
            return;
        }
        if (menu.getRowCount() != 6) return;
        if (cost > 0) { // đã bấm mà chưa thấy hàng
            if (ahWait < 80) return;
            unavailable.add(buying);
            stopBuying(p, "Bấm mua " + name + " nhưng không nhận được hàng");
            return;
        }
        int best = -1;
        double bestUnit = Double.MAX_VALUE;
        int missing = Math.max(1, need.getOrDefault(buying, 1) - countOf(p, buying));
        for (int i = 0; i < 45; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (!stack.is(buying)) continue;
            double price = Trader.price(stack);
            if (price < 0 || spent + price > budget * 1_000_000.0) continue;
            double unit = price / Math.min(stack.getCount(), missing); // giá cho mỗi cái thực sự cần
            if (unit < bestUnit) { best = i; bestUnit = unit; }
        }
        if (best < 0) {
            unavailable.add(buying);
            stopBuying(p, "Không có " + name + " trong số tiền còn lại");
            return;
        }
        ItemStack chosen = menu.getSlot(best).getItem();
        cost = Trader.price(chosen);
        buyCount = chosen.getCount();
        haveBefore = countOf(p, buying);
        mc.gameMode.handleInventoryMouseClick(menu.containerId, best, 0, ClickType.PICKUP, p);
        ahWait = 0;
    }

    private BlockHitResult face(Minecraft mc, LocalPlayer p, BlockPos pos) {
        BlockHitResult ray = mc.level.clip(new ClipContext(p.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        return ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(pos)
                && p.getEyePosition().distanceTo(ray.getLocation()) <= 4.3 ? ray : null;
    }

    // dọn block kê: cao nhất trước
    private void clean(Minecraft mc, LocalPlayer p) {
        scaffolds.removeIf(s -> !SCAFFOLD.contains(mc.level.getBlockState(s).getBlock().asItem()));
        BlockPos visible = null, any = null;
        for (BlockPos s : scaffolds) {
            if (any == null || s.getY() > any.getY()) any = s;
            if ((visible == null || s.getY() > visible.getY()) && face(mc, p, s) != null) visible = s;
        }
        if (any == null) return;
        status = "Đang dọn block kê, còn " + scaffolds.size();
        if (visible != null) {
            mining = visible;
            mineTicks = 0;
            BlockState state = mc.level.getBlockState(visible);
            int best = p.getInventory().getSelectedSlot();
            for (int i = 0; i < 9; i++) {
                if (p.getInventory().getItem(i).getDestroySpeed(state)
                        > p.getInventory().getItem(best).getDestroySpeed(state)) best = i;
            }
            p.getInventory().setSelectedSlot(best);
            return;
        }
        path = PathFinder.find(mc.level, p, Vec3.atCenterOf(any));
        step = 0;
        stuck = 0;
        if (path == null) {
            say("Không tới được block kê ở " + any.toShortString() + ", bạn tự đập nhé");
            scaffolds.remove(any);
        }
    }

    // chỉ giữ chuột trái khi tâm ngắm đúng vào block kê, tránh đập nhầm máy
    private void mine(Minecraft mc, LocalPlayer p) {
        BlockHitResult hit = face(mc, p, mining);
        if (hit == null || ++mineTicks > 200 || !SCAFFOLD.contains(mc.level.getBlockState(mining).getBlock().asItem())) {
            if (mineTicks > 200) scaffolds.remove(mining);
            mining = null;
            mc.options.keyAttack.setDown(false);
            return;
        }
        Vec3 look = hit.getLocation().subtract(p.getEyePosition());
        p.setYRot((float) Math.toDegrees(Math.atan2(look.z, look.x)) - 90f);
        p.setXRot((float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z))));
        mc.options.keyAttack.setDown(mc.hitResult instanceof BlockHitResult aim && aim.getBlockPos().equals(mining));
    }

    private void giveUp(String why) {
        say(why);
        skip.put(target, ticks + 600);
        target = null;
    }

    // đưa đá cuội / đất lên tay rồi nhảy kê
    private void jumpUp(Minecraft mc, LocalPlayer p) {
        for (int i = 0; i < 36; i++) {
            if (!SCAFFOLD.contains(p.getInventory().getItem(i).getItem())) continue;
            if (i > 8) {
                mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i,
                        p.getInventory().getSelectedSlot(), ClickType.SWAP, p);
                resumeAt = ticks + 10;
                return;
            }
            p.getInventory().setSelectedSlot(i);
            pillar = 20;
            pillarY = p.getY();
            return;
        }
        giveUp("Cần đá cuội hoặc đất trong túi để kê lên cao");
    }

    // thử các mặt tựa và hướng nhìn, chọn cách cho ra đúng hướng như bản thiết kế
    private Plan aim(Minecraft mc, LocalPlayer p, Vec3 eye, BlockPos pos, BlockState want, int slot) {
        Block block = want.getBlock();
        ItemStack stack = new ItemStack(block.asItem());
        float oldYaw = p.getYRot(), oldPitch = p.getXRot();
        try {
            for (Direction side : Direction.values()) {
                BlockPos base = pos.relative(side);
                if (!usable(mc, eye, base)) continue;
                Direction face = side.getOpposite();
                Vec3 center = Vec3.atCenterOf(base).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
                if (eye.subtract(center).dot(new Vec3(face.getStepX(), face.getStepY(), face.getStepZ())) <= 0.05) continue;
                for (double dy : face.getAxis().isVertical() ? new double[] {0} : new double[] {-0.25, 0.25}) {
                    Vec3 hit = center.add(0, dy, 0);
                    Vec3 look = hit.subtract(eye);
                    float yaw = (float) Math.toDegrees(Math.atan2(look.z, look.x)) - 90f;
                    float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
                    p.setYRot(yaw);
                    p.setXRot(pitch);
                    if (!easyRedstone) return new Plan(pos, slot, hit, face, base, yaw, pitch);
                    BlockState got = block.getStateForPlacement(new BlockPlaceContext(p, InteractionHand.MAIN_HAND,
                            stack, new BlockHitResult(hit, face, base, false)));
                    boolean sideways = want.getProperties().stream().anyMatch(x -> x.getName().equals("facing"))
                            && got != null && got.toString().matches(".*facing=(north|south|east|west).*");
                    if (sideways && !(block instanceof net.minecraft.world.level.block.HopperBlock) && Math.abs(pitch) > 40) continue; // đứng gần quá, cần lùi ra
                    if (got != null && matches(want, got) && sees(mc, p, eye, hit, base, face)) return new Plan(pos, slot, hit, face, base, yaw, pitch);
                }
            }
            return null;
        } finally {
            p.setYRot(oldYaw);
            p.setXRot(oldPitch);
        }
    }

    private boolean sees(Minecraft mc, LocalPlayer p, Vec3 eye, Vec3 hit, BlockPos base, Direction face) {
        Vec3 inside = hit.subtract(face.getStepX() * 0.02, face.getStepY() * 0.02, face.getStepZ() * 0.02);
        BlockHitResult ray = mc.level.clip(new ClipContext(eye, inside, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        return ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(base) && ray.getDirection() == face;
    }

    private static boolean matches(BlockState want, BlockState got) {
        for (Property<?> prop : want.getProperties()) {
            String n = prop.getName();
            if (!(n.equals("facing") || n.equals("axis") || n.equals("half") || n.equals("type")
                    || n.equals("face") || n.equals("attachment"))) continue;
            if (got.hasProperty(prop) && !got.getValue(prop).equals(want.getValue(prop))) return false;
        }
        return true;
    }

    private void place(Minecraft mc, LocalPlayer p) {
        Plan now = pending;
        BlockState below = mc.level.getBlockState(now.base);
        Block bb = below.getBlock();
        boolean opens = below.hasBlockEntity() || bb instanceof CraftingTableBlock || bb instanceof DoorBlock
                || bb instanceof TrapDoorBlock || bb instanceof ButtonBlock || bb instanceof LeverBlock;
        if (opens && !p.isShiftKeyDown()) { // ngồi trước, lượt sau mới đặt
            sneaking = true;
            mc.options.keyShift.setDown(true);
            return;
        }
        if (now.slot > 8) { // đưa lên thanh tay trước
            mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, now.slot,
                    p.getInventory().getSelectedSlot(), ClickType.SWAP, p);
            resumeAt = ticks + 10;
            pending = null;
            return;
        }
        pending = null;
        p.getInventory().setSelectedSlot(now.slot);
        if (Math.abs(p.getYRot() - now.yaw) > 1 || Math.abs(p.getXRot() - now.pitch) > 1) return; // bị xoay chuột
        BlockState want = plan.get(now.pos.subtract(origin));
        if (want == null) return;
        if (easyRedstone) {
            BlockState got = want.getBlock().getStateForPlacement(new BlockPlaceContext(p, InteractionHand.MAIN_HAND,
                    p.getMainHandItem(), new BlockHitResult(now.hit, now.face, now.base, false)));
            if (got == null || !matches(want, got)) return;
        }
        mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(now.hit, now.face, now.base, false));
        p.swing(InteractionHand.MAIN_HAND);
    }

    // bấm chỉnh độ trễ repeater và chế độ comparator
    private boolean adjust(Minecraft mc, LocalPlayer p) {
        if (!easyRedstone || p.isShiftKeyDown()) return false;
        BlockPos at = BlockPos.containing(p.getEyePosition());
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, -3, -3), at.offset(3, 3, 3))) {
            BlockState want = plan.get(pos.subtract(origin)), got = mc.level.getBlockState(pos);
            if (want == null || got.getBlock() != want.getBlock()) continue;
            if (adjustAt.getOrDefault(pos.immutable(), 0) > ticks) continue;
            for (Property<?> prop : want.getProperties()) {
                if (!(prop.getName().equals("delay") || prop.getName().equals("mode"))) continue;
                String kind = want.getBlock().getDescriptionId();
                if (!(kind.endsWith("repeater") || kind.endsWith("comparator"))) continue;
                if (got.getValue(prop).equals(want.getValue(prop))) continue;
                adjustAt.put(pos.immutable(), ticks + 12);
                mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos.immutable(), false));
                return true;
            }
        }
        return false;
    }

    /** Chỗ cần đứng để khi nhìn vào block thì nó quay đúng hướng. */
    private BlockPos standFor(Minecraft mc, LocalPlayer p, BlockPos pos, BlockState want) {
        float oldYaw = p.getYRot(), oldPitch = p.getXRot();
        ItemStack stack = new ItemStack(want.getBlock().asItem());
        try {
            for (Direction look : Direction.Plane.HORIZONTAL) {
                p.setYRot(look.toYRot());
                p.setXRot(0);
                BlockState got = want.getBlock().getStateForPlacement(new BlockPlaceContext(p, InteractionHand.MAIN_HAND,
                        stack, new BlockHitResult(Vec3.atCenterOf(pos.below()).add(0, 0.5, 0), Direction.UP, pos.below(), false)));
                if (got != null && matches(want, got)) return pos.relative(look.getOpposite(), 3);
            }
            return null;
        } finally {
            p.setYRot(oldYaw);
            p.setXRot(oldPitch);
        }
    }

    private void walk(Minecraft mc, LocalPlayer p) {
        // bỏ các điểm trung gian nếu đi thẳng được, khỏi lắc qua lắc lại
        while (step + 1 < path.size() && straight(mc, p, path.get(step + 1))) step++;
        BlockPos node = path.get(step);
        double dx = node.getX() + 0.5 - p.getX(), dz = node.getZ() + 0.5 - p.getZ();
        boolean last = step == path.size() - 1;
        if (last && Math.hypot(dx, dz) < 0.6) mc.options.keyShift.setDown(true); // đi chậm để đứng đúng giữa ô
        if (Math.hypot(dx, dz) < (last ? 0.15 : 0.35)) {
            stuck = 0;
            if (++step >= path.size()) stopWalking(mc);
            return;
        }
        if (++stuck > 40) { stopWalking(mc); return; }
        float off = net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(dz, dx)) - 90f - p.getYRot());
        p.setYRot(p.getYRot() + net.minecraft.util.Mth.clamp(off, -40f, 40f));
        mc.options.keyUp.setDown(Math.abs(off) < 50f);
        mc.options.keyJump.setDown(node.getY() > p.getY() + 0.6 || p.isInWater());
    }

    private boolean straight(Minecraft mc, LocalPlayer p, BlockPos to) {
        if (Math.abs(to.getY() - p.getY()) > 0.3) return false;
        double dx = to.getX() + 0.5 - p.getX(), dz = to.getZ() + 0.5 - p.getZ(), length = Math.hypot(dx, dz);
        for (double d = 0.3; d <= length; d += 0.3) {
            for (int side = -1; side <= 1; side += 2) { // kiểm tra theo bề rộng người
                BlockPos at = BlockPos.containing(p.getX() + dx * d / length - dz / length * 0.35 * side,
                        p.getY() + 0.1, p.getZ() + dz * d / length + dx / length * 0.35 * side);
                if (!mc.level.getBlockState(at).getCollisionShape(mc.level, at).isEmpty()
                        || !mc.level.getBlockState(at.above()).getCollisionShape(mc.level, at.above()).isEmpty()
                        || mc.level.getBlockState(at.below()).getCollisionShape(mc.level, at.below()).isEmpty()) return false;
            }
        }
        return true;
    }

    private void stopWalking(Minecraft mc) {
        if (path == null && back == 0) return;
        path = null;
        back = 0;
        mc.options.keyShift.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    private final Map<BlockPos, Entity> ghosts = new HashMap<>();
    private int ghostId = -1000;

    // block thu nhỏ hiện ở chỗ còn thiếu, chỉ mình bạn thấy
    private void drawFrame(Minecraft mc, LocalPlayer p) {
        ghosts.entrySet().removeIf(e -> {
            boolean gone = !frame || e.getValue().level() != mc.level || !mc.level.getBlockState(e.getKey()).canBeReplaced()
                    || e.getKey().distSqr(p.blockPosition()) > 4900;
            if (gone) mc.level.removeEntity(e.getValue().getId(), Entity.RemovalReason.DISCARDED);
            return gone;
        });
        if (!frame || origin == null) return;
        int added = 0;
        for (Map.Entry<BlockPos, BlockState> e : plan.entrySet()) {
            if (ghosts.size() >= preview || added >= 60) break; // thêm dần mỗi đợt để không giật
            BlockPos rel = e.getKey(), pos = origin.offset(rel);
            if (ghosts.containsKey(pos) || pos.distSqr(p.blockPosition()) > 4096 || buried(rel)
                    || !mc.level.getBlockState(pos).canBeReplaced()) continue;
            added++;
            Display.BlockDisplay ghost = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, mc.level);
            ghost.setId(ghostId--);
            ghost.setPos(pos.getX(), pos.getY(), pos.getZ());
            ((BlockDisplayAccessor) ghost).hades$block(e.getValue());
            ((DisplayAccessor) ghost).hades$transform(new Transformation(new Vector3f(0.15f), null, new Vector3f(0.7f), null));
            mc.level.addEntity(ghost);
            ghosts.put(pos, ghost);
        }
    }

    private boolean buried(BlockPos rel) {
        for (Direction side : Direction.values()) {
            if (!plan.containsKey(rel.relative(side))) return false;
        }
        return true;
    }

    private void clearGhosts() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) ghosts.values().forEach(g -> mc.level.removeEntity(g.getId(), Entity.RemovalReason.DISCARDED));
        ghosts.clear();
    }

    /** Phím R: xoay bản thiết kế 90 độ quanh góc đặt. */
    public void rotate() {
        if (plan.isEmpty()) return;
        Map<BlockPos, BlockState> turned = new HashMap<>();
        plan.forEach((pos, state) -> turned.put(new BlockPos(-pos.getZ(), pos.getY(), pos.getX()),
                state.rotate(Rotation.CLOCKWISE_90)));
        plan.clear();
        plan.putAll(turned);
        clearGhosts();
        pending = null;
        skip.clear();
        say("Đã xoay bản thiết kế 90°");
    }

    /** Bảng trạng thái góc trên bên phải. */
    public void drawHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (!on || mc.player == null || mc.options.hideGui || origin == null) return;
        String[] lines = {"✿ HADES AUTO BUILD", status, "Còn lại: " + left + " / " + plan.size(), "File: " + fileName()};
        int w = 0;
        for (String l : lines) w = Math.max(w, mc.font.width(l));
        int x = g.guiWidth() - w - 10;
        g.fill(x - 4, 4, g.guiWidth() - 4, 10 + lines.length * 11, 0xB0141019);
        for (int i = 0; i < lines.length; i++) {
            g.drawString(mc.font, lines[i], x, 8 + i * 11, i == 0 ? 0xFF55CCFF : 0xFFF4EEFF, true);
        }
    }

    private static int slotOf(LocalPlayer p, Item item) {
        for (int i = 0; i < 36; i++) {
            if (p.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    // tránh tựa vào rương, cửa... vì bấm vào sẽ mở chúng
    private boolean usable(Minecraft mc, Vec3 eye, BlockPos base) {
        BlockState under = mc.level.getBlockState(base);
        Block kind = under.getBlock();
        if (under.canBeReplaced() || kind instanceof net.minecraft.world.level.block.DiodeBlock
                || kind instanceof net.minecraft.world.level.block.RedStoneWireBlock
                || kind instanceof net.minecraft.world.level.block.NoteBlock) return false;
        return eye.distanceTo(Vec3.atCenterOf(base)) <= range + 0.5;
    }
}
