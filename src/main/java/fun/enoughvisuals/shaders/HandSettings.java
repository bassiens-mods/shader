package fun.enoughvisuals.shaders;

/**
 * Runtime settings for the first-person hand shader module.
 *
 * <p>Field names mirror the {@code hand_blur} shader uniforms documented in
 * {@code SPEC.md}:
 * <ul>
 *   <li>{@code BlurRadius} - blur/mask radius</li>
 *   <li>{@code Threshold} - hand-mask difference threshold</li>
 *   <li>{@code TintColor/GlassColor} - effect colours (vec4)</li>
 *   <li>{@code Mode} - hand variant index (see {@link HandBlurRenderer})</li>
 *   <li>{@code GlassBlur/GlassZoom} - glass-mode blur controls</li>
 *   <li>{@code GlowStrength} - outline/glow strength</li>
 *   <li>{@code UseItemColor} - 1 = sample the held item colour</li>
 *   <li>{@code Time} - animation time, set by the renderer</li>
 *   <li>{@code WebOpacity/WebGlow} - web-mode controls</li>
 * </ul>
 */
public class HandSettings {
    public boolean enabled = true;

    /** 0=Blur/Tint, 1=Glass, 2=Web, 3=Aurora, 4=Stars, 5=Glow, 6=Caustic, 7=Clouds. */
    public int mode = 0;

    public float blurRadius = 12.0f;
    public float threshold = 0.01f;
    public float glassBlur = 4.0f;
    public float glassZoom = 0.0f;
    public float glowStrength = 0.8f;
    public int useItemColor = 0;
    public float webOpacity = 0.9f;
    public float webGlow = 0.85f;

    public float[] tintColor = {0.20f, 0.90f, 1.00f, 0.65f};
    public float[] glassColor = {0.20f, 0.90f, 1.00f, 0.14f};

    public HandSettings copy() {
        HandSettings s = new HandSettings();
        s.enabled = enabled;
        s.mode = mode;
        s.blurRadius = blurRadius;
        s.threshold = threshold;
        s.glassBlur = glassBlur;
        s.glassZoom = glassZoom;
        s.glowStrength = glowStrength;
        s.useItemColor = useItemColor;
        s.webOpacity = webOpacity;
        s.webGlow = webGlow;
        s.tintColor = tintColor.clone();
        s.glassColor = glassColor.clone();
        return s;
    }
}
