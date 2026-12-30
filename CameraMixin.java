package vn.autotrade.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.autotrade.FreeLook;

@Mixin(Camera.class)
public class CameraMixin {
    @ModifyVariable(method = "setRotation", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float hades$yaw(float value) {
        return FreeLook.active ? FreeLook.yaw : value;
    }

    @ModifyVariable(method = "setRotation", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float hades$pitch(float value) {
        return FreeLook.active ? FreeLook.pitch : value;
    }

    // không kéo camera lại gần khi vướng tường
    @Inject(method = "getMaxZoom", at = @At("HEAD"), cancellable = true)
    private void hades$zoom(float distance, CallbackInfoReturnable<Float> info) {
        if (FreeLook.active) info.setReturnValue(distance);
    }
}
