package fun.enoughvisuals.shaders.mixin;

import fun.enoughvisuals.shaders.HandBlurRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures the main render target around the first-person hand render so the
 * {@link HandBlurRenderer} can build its before/after difference mask and
 * composite the hand shader.
 *
 * <p>{@code HEAD} runs after the world (including the vanilla sky) has been
 * rendered but before the hand, giving Sampler0 (scene behind the hand).
 * {@code TAIL} runs after the hand has been drawn, giving Sampler2 (scene with
 * the hand); the blur pyramid and final composite are then rendered.
 */
@Mixin(ItemInHandRenderer.class)
public class ItemInHandRendererMixin {

    @Inject(method = "renderHandsWithItems", at = @At("HEAD"))
    private void enough$captureBeforeHands(CallbackInfo ci) {
        HandBlurRenderer renderer = HandBlurRenderer.instance;
        if (renderer != null) {
            renderer.captureBeforeHands(Minecraft.getInstance());
        }
    }

    @Inject(method = "renderHandsWithItems", at = @At("TAIL"))
    private void enough$captureAfterHandsAndRender(CallbackInfo ci) {
        HandBlurRenderer renderer = HandBlurRenderer.instance;
        if (renderer == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        renderer.captureAfterHands(minecraft);
        renderer.render(minecraft);
    }
}
