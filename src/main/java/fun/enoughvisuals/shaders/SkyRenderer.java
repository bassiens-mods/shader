package fun.enoughvisuals.shaders;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;

/**
 * Renders the procedural sky as a depth-tested fullscreen overlay on top of the
 * main render target.
 *
 * <p>All eight sky variants share the {@code sky_box} vertex shader (a fullscreen
 * triangle) and differ only in their fragment shader:
 * <ul>
 *   <li>modes 0-5 (Aurora/Night/Snow/Sky/Star/Glow) - {@code sky_procedural}</li>
 *   <li>mode 6 (Caustic) - {@code sky_caustic}</li>
 *   <li>mode 7 (Clouds) - {@code sky_clouds}</li>
 * </ul>
 *
 * <p>The overlay uses a {@code LEQUAL} depth test with depth writes disabled, so
 * it only fills the sky region (where the scene depth is far) and never overwrites
 * terrain. This lets it replace or blend with the vanilla sky depending on
 * {@code uVanillaBlend}/{@code uAlpha}.
 */
public class SkyRenderer implements AutoCloseable {
    /** 15 vec4 members × 16 bytes. */
    private static final int SKY_UNIFORMS_SIZE = 240;

    private final ShaderSourceLoader shaderSource;

    private RenderPipeline skyProcedural;
    private RenderPipeline skyCaustic;
    private RenderPipeline skyClouds;

    private volatile boolean initialized;

    private GpuBuffer skyUniforms;
    private GpuBufferSlice skyUniformsSlice;
    private GpuBuffer skyVertexBuffer;

    public SkyRenderer(ShaderSourceLoader shaderSource) {
        this.shaderSource = shaderSource;
    }

    /** Lazily initializes on first render; the GPU device is only safe after the
     *  render system is initialized, which is not guaranteed at entrypoint time. */
    public void ensureInit() {
        if (this.initialized) {
            return;
        }
        this.init();
        this.initialized = true;
    }

    public void init() {
        GpuDevice device = RenderSystem.getDevice();

        this.skyProcedural = buildSkyPipeline(device, "enough:core/sky/sky_procedural");
        this.skyCaustic = buildSkyPipeline(device, "enough:core/sky/sky_caustic");
        this.skyClouds = buildSkyPipeline(device, "enough:core/sky/sky_clouds");

        this.skyUniforms = device.createBuffer(() -> "enough:sky uniforms", 136, SKY_UNIFORMS_SIZE);
        this.skyUniformsSlice = this.skyUniforms.slice(0L, SKY_UNIFORMS_SIZE);

        VertexFormat format = DefaultVertexFormat.POSITION;
        // Fullscreen triangle: covers the whole clip-space viewport.
        ByteBuffer vertices = MemoryStack.stackPush().malloc(3 * 3 * 4);
        try {
            vertices.putFloat(-1.0f).putFloat(-1.0f).putFloat(0.0f);
            vertices.putFloat(3.0f).putFloat(-1.0f).putFloat(0.0f);
            vertices.putFloat(-1.0f).putFloat(3.0f).putFloat(0.0f);
            vertices.flip();
            this.skyVertexBuffer = format.uploadImmediateVertexBuffer(vertices);
        } finally {
            MemoryStack.stackPop();
        }
    }

    private RenderPipeline buildSkyPipeline(GpuDevice device, String fragmentLocation) {
        // withLocation(String)/withVertexShader(String)/withFragmentShader(String) all route through
        // Identifier.withDefaultNamespace(), which prepends "minecraft:" and makes the path invalid
        // (the colon in "enough:core/..." is illegal). Use the Identifier overloads with explicit
        // namespaces so the location is "enough:core/sky/..." and getPath() stays "core/sky/...".
        Identifier location = Identifier.parse(fragmentLocation);
        Identifier vertexShader = Identifier.parse("enough:core/sky/sky_box");
        RenderPipeline pipeline = RenderPipeline.builder()
                .withLocation(location)
                .withVertexShader(vertexShader)
                .withFragmentShader(location)
                .withUniform("SkyUniforms", UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                .withDepthWrite(false)
                .withBlend(BlendFunction.TRANSLUCENT)
                .withColorWrite(true)
                .withVertexFormat(DefaultVertexFormat.POSITION, VertexFormat.Mode.TRIANGLES)
                .build();
        // Precompile for early shader validation; RenderPass.setPipeline takes the original.
        device.precompilePipeline(pipeline, shaderSource);
        return pipeline;
    }

    private RenderPipeline selectPipeline(int mode) {
        if (mode == 6) return this.skyCaustic;
        if (mode == 7) return this.skyClouds;
        return this.skyProcedural;
    }

    public void render(Minecraft minecraft, SkySettings settings, float yaw, float pitch, float fov) {
        if (!settings.enabled) {
            return;
        }
        ensureInit();
        RenderTarget main = minecraft.getMainRenderTarget();
        GpuTextureView colorView = main.getColorTextureView();
        if (colorView == null) {
            return;
        }
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();

        float time = (float) minecraft.level.getDayTime() * 0.05f;
        int w = main.width;
        int h = main.height;
        RenderPipeline pipeline = selectPipeline(settings.mode);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer uniforms = Std140Builder.onStack(stack, SKY_UNIFORMS_SIZE)
                    .putVec4(time, 0.0f, 0.0f, 1.0f)                                   // uTime
                    .putVec4((float) w, (float) h, 0.0f, 1.0f)                          // uResolution
                    .putVec4(settings.color1[0], settings.color1[1], settings.color1[2], 1.0f) // uColor1
                    .putVec4(settings.color2[0], settings.color2[1], settings.color2[2], 1.0f) // uColor2
                    .putVec4(settings.accent[0], settings.accent[1], settings.accent[2], 1.0f) // uAccent
                    .putVec4(settings.color[0], settings.color[1], settings.color[2], 1.0f)    // uColor
                    .putVec4(settings.alpha, 0.0f, 0.0f, 1.0f)                           // uAlpha
                    .putVec4((float) settings.mode, 0.0f, 0.0f, 1.0f)                   // uMode
                    .putVec4(settings.speed, 0.0f, 0.0f, 1.0f)                          // uSpeed
                    .putVec4(settings.scale, 0.0f, 0.0f, 1.0f)                          // uScale
                    .putVec4(settings.intensity, 0.0f, 0.0f, 1.0f)                      // uIntensity
                    .putVec4(settings.stars, 0.0f, 0.0f, 1.0f)                          // uStars
                    .putVec4(settings.vanillaBlend, 0.0f, 0.0f, 1.0f)                   // uVanillaBlend
                    .putVec4(yaw, pitch, 0.0f, 1.0f)                                     // uCameraDir
                    .putVec4(fov, 0.0f, 0.0f, 1.0f)                                      // uFov
                    .get();

            encoder.writeToBuffer(this.skyUniformsSlice, uniforms);

            GpuTextureView depthView = main.getDepthTextureView();
            try (RenderPass pass = encoder.createRenderPass(
                    () -> "enough:sky", colorView, OptionalInt.empty(), depthView, OptionalDouble.empty())) {
                pass.setPipeline(pipeline);
                pass.setUniform("SkyUniforms", this.skyUniformsSlice);
                pass.setVertexBuffer(0, this.skyVertexBuffer);
                pass.draw(0, 3);
            }
        }
    }

    @Override
    public void close() {
        if (this.skyVertexBuffer != null) {
            this.skyVertexBuffer.close();
        }
        if (this.skyUniforms != null) {
            this.skyUniforms.close();
        }
    }
}
