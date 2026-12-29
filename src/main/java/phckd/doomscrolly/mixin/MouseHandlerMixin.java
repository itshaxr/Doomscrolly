package phckd.doomscrolly.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import phckd.doomscrolly.Doomscrolly;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;

	@Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
	private void doomscrolly$click(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		if (window == minecraft.getWindow().handle() && Doomscrolly.click(minecraft, info.button(), action == 1)) ci.cancel();
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void doomscrolly$wheel(long window, double x, double y, CallbackInfo ci) {
		if (window == minecraft.getWindow().handle() && Doomscrolly.wheel(minecraft, y)) ci.cancel();
	}
}
