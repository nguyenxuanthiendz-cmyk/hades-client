package vn.autotrade;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

/** Camera bay tự do, xuyên tường. Nhân vật đứng yên tại chỗ. */
public class FreeCam {
    public double speed = 12; // block mỗi giây

    private ArmorStand cam;
    private Vec3 pos;
    private float yaw, pitch, bodyYaw, bodyPitch;
    private long last;
    private boolean oldCull;

    public boolean on() { return cam != null; }

    public void toggle(Trader trader) {
        Minecraft mc = Minecraft.getInstance();
        if (on()) { off(); return; }
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        if (trader.running) trader.stop(mc, "Tạm dừng Auto Trade để dùng Free Cam");
        pos = p.getEyePosition();
        yaw = bodyYaw = p.getYRot();
        pitch = bodyPitch = p.getXRot();
        cam = new ArmorStand(mc.level, pos.x, pos.y, pos.z);
        place();
        oldCull = mc.smartCull;
        mc.smartCull = false; // để vẫn thấy được khi camera nằm trong tường
        mc.setCameraEntity(cam);
        last = System.nanoTime();
        p.displayClientMessage(Component.literal("[Hades] Free Cam BẬT"), true);
    }

    public void off() {
        if (cam == null) return;
        Minecraft mc = Minecraft.getInstance();
        cam = null;
        mc.smartCull = oldCull;
        if (mc.player != null) mc.setCameraEntity(mc.player);
    }

    /** Chạy đầu mỗi tick: chặn đánh / bấm khi đang ở xa thân. */
    public void tick(Minecraft mc) {
        if (cam == null) return;
        if (mc.player == null || mc.level != cam.level() || !mc.player.isAlive() || mc.player.hurtTime > 0) {
            off();
            return;
        }
        while (mc.options.keyAttack.consumeClick()) { }
        while (mc.options.keyUse.consumeClick()) { }
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
        if (System.nanoTime() - last > 200_000_000L) frame();
    }

    /** Chạy mỗi khung hình: xoay theo chuột và bay theo phím. */
    public void frame() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (cam == null || p == null) return;
        long now = System.nanoTime();
        double dt = Math.min((now - last) / 1.0e9, 0.1);
        last = now;
        yaw += Mth.wrapDegrees(p.getYRot() - bodyYaw); // chuột xoay thân, mình chuyển sang camera
        pitch = Mth.clamp(pitch + p.getXRot() - bodyPitch, -90f, 90f);
        p.setYRot(bodyYaw);
        p.setXRot(bodyPitch);
        if (mc.screen == null) {
            double f = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
            double s = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
            double u = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
            double r = Math.toRadians(yaw);
            double v = speed * dt * (mc.options.keySprint.isDown() ? 2.5 : 1);
            pos = pos.add((-Math.sin(r) * f + Math.cos(r) * s) * v, u * v, (Math.cos(r) * f + Math.sin(r) * s) * v);
        }
        place();
    }

    private void place() {
        cam.snapTo(pos.x, pos.y - cam.getEyeHeight(), pos.z, yaw, pitch);
        cam.setYHeadRot(yaw);
        cam.setOldPosAndRot();
    }
}
