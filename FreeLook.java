package vn.autotrade;

import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** Giữ phím để nhìn quanh nhân vật, camera xuyên tường, nhân vật vẫn làm việc. */
public class FreeLook {
    public static boolean active;
    public static float yaw, pitch;
    private static CameraType before;

    public static void tick(Minecraft mc, KeyMapping key) {
        boolean want = key.isDown() && mc.player != null && mc.screen == null;
        if (want && !active) {
            yaw = mc.player.getYRot();
            pitch = mc.player.getXRot();
            before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            active = true;
        } else if (!want && active) {
            mc.options.setCameraType(before);
            active = false;
        }
    }

    public static void turn(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Mth.clamp(pitch + (float) dy * 0.15f, -90f, 90f);
    }
}
