package vn.autotrade.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.autotrade.HadesSplashScreen;
import vn.autotrade.HadesTitleScreen;

@Mixin(TitleScreen.class)
public class TitleScreenMixin {
    private static boolean hadesShownOnce = false;

    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private void onInit(CallbackInfo ci) {
        if (!hadesShownOnce) {
            hadesShownOnce = true;
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new HadesSplashScreen(new HadesTitleScreen()));
            ci.cancel();
        }
    }
}
