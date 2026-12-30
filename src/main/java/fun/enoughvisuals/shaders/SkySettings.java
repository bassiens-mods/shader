package fun.enoughvisuals.shaders;

/**
 * Runtime settings for the procedural sky module.
 *
 * <p>Field names mirror the sky shader uniforms documented in {@code SPEC.md}:
 * <ul>
 *   <li>{@code uTime}  - game time (seconds), set by the renderer</li>
 *   <li>{@code uResolution} - screen size in pixels, set by the renderer</li>
 *   <li>{@code uColor1/uColor2/uAccent} - aurora/night palette (vec3)</li>
 *   <li>{@code uColor} - caustic/clouds/water tint (vec3)</li>
 *   <li>{@code uAlpha} - overall opacity</li>
 *   <li>{@code uMode} - sky variant index (see {@link SkyRenderer})</li>
 *   <li>{@code uSpeed/uScale/uIntensity/uStars} - animation sliders</li>
 *   <li>{@code uVanillaBlend} - 0 = replace vanilla sky, 1 = blend with it</li>
 *   <li>{@code uCameraDir/uFov} - camera yaw/pitch/FOV, set by the renderer</li>
 * </ul>
 */
public class SkySettings {
    public boolean enabled = true;

    /** 0=Aurora, 1=Night, 2=Snow, 3=Sky, 4=Star, 5=Glow, 6=Caustic, 7=Clouds. */
    public int mode = 0;

    public float speed = 1.0f;
    public float scale = 1.1f;
    public float intensity = 1.0f;
    public float stars = 0.75f;
    public float alpha = 1.0f;
    public float vanillaBlend = 0.0f;

    public float[] color1 = {0.47f, 0.90f, 1.00f};
    public float[] color2 = {1.00f, 0.48f, 0.90f};
    public float[] accent = {1.00f, 1.00f, 1.00f};
    public float[] color = {0.23f, 0.91f, 0.88f};

    public SkySettings copy() {
        SkySettings s = new SkySettings();
        s.enabled = enabled;
        s.mode = mode;
        s.speed = speed;
        s.scale = scale;
        s.intensity = intensity;
        s.stars = stars;
        s.alpha = alpha;
        s.vanillaBlend = vanillaBlend;
        s.color1 = color1.clone();
        s.color2 = color2.clone();
        s.accent = accent.clone();
        s.color = color.clone();
        return s;
    }
}
