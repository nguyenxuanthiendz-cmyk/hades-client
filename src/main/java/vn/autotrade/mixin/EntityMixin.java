package vn.autotrade.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.autotrade.FreeLook;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void hades$look(double dx, double dy, CallbackInfo info) {
        if (FreeLook.active && (Object) this == Minecraft.getInstance().player) {
            FreeLook.turn(dx, dy);
            info.cancel();
        }
    }
}
