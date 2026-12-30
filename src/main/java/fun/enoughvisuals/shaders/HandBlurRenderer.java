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
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteBuffer;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

/**
 * First-person hand shader pipeline for 1.21.11.
 *
 * <p>Reconstructs the pipeline described in {@code SPEC.md} using the new
 * GPU abstraction (no GL-id access):
 * <ol>
 *   <li>{@link #captureBeforeHands} - copy the main target colour into a capture
 *       texture (Sampler0 = scene behind the hand) and build a Kawase-down blur
 *       pyramid.</li>
 *   <li>{@link #captureAfterHands} - copy the main target again (Sampler2 = scene
 *       with the hand) and run Kawase-up to reconstruct a full-res blurred
 *       background (Sampler1).</li>
 *   <li>{@link #render} - composite {@code hand_blur} fullscreen over the main
 *       target, tinting/glassing only the hand region (the shader discards
 *       non-hand pixels via the before/after difference mask).</li>
 * </ol>
 *
 * <p>All textures are plain {@link GpuTexture}s with explicit usage flags; FBO
 * copies use {@code CommandEncoder.copyTextureToTexture}.
 */
public class HandBlurRenderer implements AutoCloseable {
    private static final int HAND_UNIFORMS_SIZE = 192;   // 12 vec4
    private static final int MATRICES_SIZE = 128;        // 2 mat4
    private static final int KAWASE_UNIFORMS_SIZE = 32;  // 2 vec4
    private static final int GLASS_PANEL_UNIFORMS_SIZE = 80; // 5 vec4

    /** Shared instance, accessed by the ItemInHandRenderer mixin. */
    public static HandBlurRenderer instance;

    public HandSettings settings = new HandSettings();

    private final ShaderSourceLoader shaderSource;

    private RenderPipeline handBlur;
    private RenderPipeline kawaseDown;
    private RenderPipeline kawaseUp;
    private RenderPipeline glassPanel;

    private volatile boolean initialized;

    private GpuBuffer handUniforms;
    private GpuBufferSlice handUniformsSlice;
    private GpuBuffer matrices;
    private GpuBufferSlice matricesSlice;
    private GpuBuffer kawaseUniforms;
    private GpuBufferSlice kawaseUniformsSlice;
    private GpuBuffer glassPanelUniforms;
    private GpuBufferSlice glassPanelUniformsSlice;

    private VertexFormat handFormat;
    private VertexFormat quadFormat;
    private GpuBuffer handVertexBuffer;
    private GpuBuffer quadVertexBuffer;
    private GpuBuffer glassPanelVertexBuffer;
    private GpuBuffer indexBuffer;

    private GpuSampler clampSampler;

    // Capture + pyramid textures and their views.
    private GpuTexture beforeTex, afterTex, b1, b2, u1, blurredTex;
    private GpuTextureView beforeView, afterView, b1View, b2View, u1View, blurredView;
    private int capW, capH;

    public HandBlurRenderer(ShaderSourceLoader shaderSource) {
        this.shaderSource = shaderSource;
    }

    /** Lazily initializes on first capture; the GPU device is only safe after the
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
        this.clampSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

        this.handBlur = buildPipeline(device, "enough:core/hand_blur", "enough:core/hand_blur",
                false, BlendFunction.TRANSLUCENT);
        this.kawaseDown = buildPipeline(device, "enough:core/blur/kawase_down", "enough:core/blur/kawase_down",
                false, null);
        this.kawaseUp = buildPipeline(device, "enough:core/blur/kawase_up", "enough:core/blur/kawase_up",
                false, null);
        this.glassPanel = buildPipeline(device, "enough:core/blur/glass_panel", "enough:core/blur/glass_panel",
                false, BlendFunction.TRANSLUCENT);

        this.handUniforms = device.createBuffer(() -> "enough:hand uniforms", 136, HAND_UNIFORMS_SIZE);
        this.handUniformsSlice = this.handUniforms.slice(0L, HAND_UNIFORMS_SIZE);
        this.matrices = device.createBuffer(() -> "enough:matrices", 136, MATRICES_SIZE);
        this.matricesSlice = this.matrices.slice(0L, MATRICES_SIZE);
        this.kawaseUniforms = device.createBuffer(() -> "enough:kawase uniforms", 136, KAWASE_UNIFORMS_SIZE);
        this.kawaseUniformsSlice = this.kawaseUniforms.slice(0L, KAWASE_UNIFORMS_SIZE);
        this.glassPanelUniforms = device.createBuffer(() -> "enough:glass panel uniforms", 136, GLASS_PANEL_UNIFORMS_SIZE);
        this.glassPanelUniformsSlice = this.glassPanelUniforms.slice(0L, GLASS_PANEL_UNIFORMS_SIZE);

        // Write identity matrices once; reused by every pass.
        Matrix4f identity = new Matrix4f().identity();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer m = Std140Builder.onStack(stack, MATRICES_SIZE)
                    .putMat4f(identity)
                    .putMat4f(identity)
                    .get();
            device.createCommandEncoder().writeToBuffer(this.matricesSlice, m);
        }

        this.handFormat = VertexFormat.builder()
                .add("Position", VertexFormatElement.POSITION)
                .add("Color", VertexFormatElement.COLOR)
                .build();
        this.quadFormat = VertexFormat.builder()
                .add("Position", VertexFormatElement.POSITION)
                .add("UV0", VertexFormatElement.UV0)
                .add("Color", VertexFormatElement.COLOR)
                .build();

        buildFullscreenQuadBuffers();
    }

    private RenderPipeline buildPipeline(GpuDevice device, String location, String fragment,
                                         boolean depth, BlendFunction blend) {
        // String overloads route through Identifier.withDefaultNamespace() -> "minecraft:" prefix,
        // which is invalid for namespaced ids. Use the Identifier overloads with explicit namespaces.
        Identifier locationId = Identifier.parse(location);
        Identifier fragmentId = Identifier.parse(fragment);
        var builder = RenderPipeline.builder()
                .withLocation(locationId)
                .withVertexShader(locationId)
                .withFragmentShader(fragmentId)
                .withUniform("Matrices", UniformType.UNIFORM_BUFFER)
                .withColorWrite(true)
                .withVertexFormat(this.quadFormat, VertexFormat.Mode.TRIANGLES);
        if (location.startsWith("enough:core/hand_blur")) {
            builder = builder.withUniform("HandUniforms", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withSampler("Sampler1")
                    .withSampler("Sampler2")
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false);
        } else if (location.startsWith("enough:core/blur/kawase")) {
            builder = builder.withUniform("KawaseUniforms", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0");
        } else if (location.startsWith("enough:core/blur/glass_panel")) {
            builder = builder.withUniform("GlassPanelUniforms", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false);
        }
        if (blend != null) {
            builder = builder.withBlend(blend);
        }
        RenderPipeline pipeline = builder.build();
        // Precompile for early shader validation; RenderPass.setPipeline takes the original.
        device.precompilePipeline(pipeline, shaderSource);
        return pipeline;
    }

    private void buildFullscreenQuadBuffers() {
        GpuDevice device = RenderSystem.getDevice();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // hand_blur quad: Position + Color (white; the shader ignores Color).
            ByteBuffer hand = stack.malloc(4 * 16);
            putQuad(hand, false);
            hand.flip();
            this.handVertexBuffer = this.handFormat.uploadImmediateVertexBuffer(hand);

            // kawase quad: Position + UV0 + Color (white).
            ByteBuffer quad = stack.malloc(4 * 24);
            putQuad(quad, true);
            quad.flip();
            this.quadVertexBuffer = this.quadFormat.uploadImmediateVertexBuffer(quad);

            // glass_panel quad: Position + UV0 + Color, with Color.rg = uv * 255.
            ByteBuffer glass = stack.malloc(4 * 24);
            putQuadGlass(glass);
            glass.flip();
            this.glassPanelVertexBuffer = this.quadFormat.uploadImmediateVertexBuffer(glass);

            // Shared index buffer (two triangles).
            ByteBuffer indices = stack.malloc(6 * 2);
            short[] idx = {0, 1, 2, 0, 2, 3};
            for (short i : idx) {
                indices.putShort(i);
            }
            indices.flip();
            this.indexBuffer = this.quadFormat.uploadImmediateIndexBuffer(indices);
        }
    }

    private void putQuad(ByteBuffer bb, boolean withUv) {
        float[][] pos = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (float[] p : pos) {
            bb.putFloat(p[0]).putFloat(p[1]).putFloat(0.0f);
            if (withUv) {
                bb.putFloat((p[0] + 1) * 0.5f).putFloat((p[1] + 1) * 0.5f);
            }
            bb.put((byte)255).put((byte)255).put((byte)255).put((byte)255);
        }
    }

    private void putQuadGlass(ByteBuffer bb) {
        float[][] pos = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (float[] p : pos) {
            float u = (p[0] + 1) * 0.5f;
            float v = (p[1] + 1) * 0.5f;
            bb.putFloat(p[0]).putFloat(p[1]).putFloat(0.0f);
            bb.putFloat(u).putFloat(v);
            bb.put((byte)255).put((byte)(int)(u * 255)).put((byte)(int)(v * 255)).put((byte)255);
        }
    }

    public void resizeIfNeeded(int w, int h) {
        if (w == this.capW && h == this.capH && this.beforeTex != null) {
            return;
        }
        GpuDevice device = RenderSystem.getDevice();
        closeTextures();
        this.capW = Math.max(1, w);
        this.capH = Math.max(1, h);
        this.beforeTex = createTexture(device, "enough:before", 5, capW, capH);
        this.afterTex = createTexture(device, "enough:after", 5, capW, capH);
        this.b1 = createTexture(device, "enough:blur1", 12, capW / 2, capH / 2);
        this.b2 = createTexture(device, "enough:blur2", 12, capW / 4, capH / 4);
        this.u1 = createTexture(device, "enough:blur-up1", 12, capW / 2, capH / 2);
        this.blurredTex = createTexture(device, "enough:blurred", 12, capW, capH);
        this.beforeView = device.createTextureView(beforeTex);
        this.afterView = device.createTextureView(afterTex);
        this.b1View = device.createTextureView(b1);
        this.b2View = device.createTextureView(b2);
        this.u1View = device.createTextureView(u1);
        this.blurredView = device.createTextureView(blurredTex);
    }

    private GpuTexture createTexture(GpuDevice device, String label, int usage, int w, int h) {
        return device.createTexture(label, usage, TextureFormat.RGBA8, Math.max(1, w), Math.max(1, h), 1, 1);
    }

    private void closeTextures() {
        if (beforeTex != null) beforeTex.close();
        if (afterTex != null) afterTex.close();
        if (b1 != null) b1.close();
        if (b2 != null) b2.close();
        if (u1 != null) u1.close();
        if (blurredTex != null) blurredTex.close();
        beforeTex = afterTex = b1 = b2 = u1 = blurredTex = null;
        beforeView = afterView = b1View = b2View = u1View = blurredView = null;
    }

    public void captureBeforeHands(Minecraft minecraft) {
        if (!settings.enabled) {
            return;
        }
        ensureInit();
        RenderTarget main = minecraft.getMainRenderTarget();
        resizeIfNeeded(main.width, main.height);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuTexture mainColor = main.getColorTexture();
        if (mainColor == null) {
            return;
        }
        encoder.copyTextureToTexture(mainColor, beforeTex, 0, 0, 0, 0, 0, capW, capH);
        runKawase(encoder, kawaseDown, beforeView, b1View, capW, capH);
        runKawase(encoder, kawaseDown, b1View, b2View, capW / 2, capH / 2);
    }

    public void captureAfterHands(Minecraft minecraft) {
        if (!settings.enabled) {
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        resizeIfNeeded(main.width, main.height);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuTexture mainColor = main.getColorTexture();
        if (mainColor == null) {
            return;
        }
        encoder.copyTextureToTexture(mainColor, afterTex, 0, 0, 0, 0, 0, capW, capH);
        runKawase(encoder, kawaseUp, b2View, u1View, capW / 4, capH / 4);
        runKawase(encoder, kawaseUp, u1View, blurredView, capW / 2, capH / 2);
    }

    private void runKawase(CommandEncoder encoder, RenderPipeline pipeline,
                           GpuTextureView src, GpuTextureView dst, int srcW, int srcH) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer u = Std140Builder.onStack(stack, KAWASE_UNIFORMS_SIZE)
                    .putVec4((float) srcW, (float) srcH, 0.0f, 1.0f) // Resolution
                    .putVec4(1.0f, 0.0f, 0.0f, 1.0f)                  // Offset
                    .get();
            encoder.writeToBuffer(this.kawaseUniformsSlice, u);
            try (RenderPass pass = encoder.createRenderPass(() -> "enough:kawase", dst, OptionalInt.empty())) {
                pass.setPipeline(pipeline);
                pass.bindTexture("Sampler0", src, clampSampler);
                pass.setUniform("KawaseUniforms", this.kawaseUniformsSlice);
                pass.setUniform("Matrices", this.matricesSlice);
                pass.setVertexBuffer(0, this.quadVertexBuffer);
                pass.setIndexBuffer(this.indexBuffer, VertexFormat.IndexType.SHORT);
                pass.drawIndexed(0, 0, 6, 1);
            }
        }
    }

    public void render(Minecraft minecraft) {
        if (!settings.enabled) {
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        GpuTextureView mainColorView = main.getColorTextureView();
        if (mainColorView == null || beforeView == null) {
            return;
        }
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        float time = (float) minecraft.level.getDayTime() * 0.05f;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer handU = Std140Builder.onStack(stack, HAND_UNIFORMS_SIZE)
                    .putVec4(settings.blurRadius, 0.0f, 0.0f, 1.0f)
                    .putVec4(settings.threshold, 0.0f, 0.0f, 1.0f)
                    .putVec4(settings.tintColor[0], settings.tintColor[1], settings.tintColor[2], settings.tintColor[3])
                    .putVec4(settings.glassColor[0], settings.glassColor[1], settings.glassColor[2], settings.glassColor[3])
                    .putVec4((float) settings.mode, 0.0f, 0.0f, 1.0f)
                    .putVec4(settings.glassBlur, 0.0f, 0.0f, 1.0f)
                    .putVec4(settings.glassZoom, 0.0f, 0.0f, 1.0f)
                    .putVec4(settings.glowStrength, 0.0f, 0.0f, 1.0f)
                    .putVec4((float) settings.useItemColor, 0.0f, 0.0f, 1.0f)
                    .putVec4(time, 0.0f, 0.0f, 1.0f)
                    .putVec4(settings.webOpacity, 0.0f, 0.0f, 1.0f)
                    .putVec4(settings.webGlow, 0.0f, 0.0f, 1.0f)
                    .get();
            encoder.writeToBuffer(this.handUniformsSlice, handU);

            try (RenderPass pass = encoder.createRenderPass(() -> "enough:hand_blur", mainColorView, OptionalInt.empty())) {
                pass.setPipeline(handBlur);
                pass.bindTexture("Sampler0", beforeView, clampSampler);
                pass.bindTexture("Sampler1", blurredView, clampSampler);
                pass.bindTexture("Sampler2", afterView, clampSampler);
                pass.setUniform("HandUniforms", this.handUniformsSlice);
                pass.setUniform("Matrices", this.matricesSlice);
                pass.setVertexBuffer(0, this.handVertexBuffer);
                pass.setIndexBuffer(this.indexBuffer, VertexFormat.IndexType.SHORT);
                pass.drawIndexed(0, 0, 6, 1);
            }

            if (settings.mode == 1) {
                renderGlassPanel(encoder, minecraft, mainColorView);
            }
        }
    }

    private void renderGlassPanel(CommandEncoder encoder, Minecraft minecraft, GpuTextureView mainColorView) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer u = Std140Builder.onStack(stack, GLASS_PANEL_UNIFORMS_SIZE)
                    .putVec4((float) capW, (float) capH, 0.0f, 1.0f) // PanelSize
                    .putVec4(24.0f, 0.0f, 0.0f, 1.0f)                // Radius
                    .putVec4(settings.tintColor[0], settings.tintColor[1], settings.tintColor[2], settings.tintColor[3])
                    .putVec4(0.12f, 0.0f, 0.0f, 1.0f)                // BlurAlpha
                    .putVec4(2.35f, 0.0f, 0.0f, 1.0f)                // SquircleExponent
                    .get();
            encoder.writeToBuffer(this.glassPanelUniformsSlice, u);
            try (RenderPass pass = encoder.createRenderPass(() -> "enough:glass_panel", mainColorView, OptionalInt.empty())) {
                pass.setPipeline(glassPanel);
                pass.bindTexture("Sampler0", blurredView, clampSampler);
                pass.setUniform("GlassPanelUniforms", this.glassPanelUniformsSlice);
                pass.setUniform("Matrices", this.matricesSlice);
                pass.setVertexBuffer(0, this.glassPanelVertexBuffer);
                pass.setIndexBuffer(this.indexBuffer, VertexFormat.IndexType.SHORT);
                pass.drawIndexed(0, 0, 6, 1);
            }
        }
    }

    @Override
    public void close() {
        closeTextures();
        if (handVertexBuffer != null) handVertexBuffer.close();
        if (quadVertexBuffer != null) quadVertexBuffer.close();
        if (glassPanelVertexBuffer != null) glassPanelVertexBuffer.close();
        if (indexBuffer != null) indexBuffer.close();
        if (handUniforms != null) handUniforms.close();
        if (matrices != null) matrices.close();
        if (kawaseUniforms != null) kawaseUniforms.close();
        if (glassPanelUniforms != null) glassPanelUniforms.close();
    }
}
