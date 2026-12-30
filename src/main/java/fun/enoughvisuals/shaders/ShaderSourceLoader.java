package fun.enoughvisuals.shaders;

import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/**
 * Resolves {@code enough:core/...} shader identifiers to the actual GLSL source
 * files shipped under {@code assets/enough/shaders/core/...}.
 *
 * <p>A pipeline declares its vertex/fragment shaders by location, e.g.
 * {@code enough:core/sky/sky_procedural}. The corresponding source file lives at
 * {@code enough:shaders/core/sky/sky_procedural.fsh}, so this loader rewrites the
 * {@code core/...} path to {@code shaders/core/...} and appends the type
 * extension ({@code .vsh}/{@code .fsh}).
 *
 * <p>The returned source is the raw file text. Our shaders use no
 * {@code #moj_import} directives, and the vanilla compiler injects pipeline
 * defines separately, so no preprocessing is required here.
 */
public class ShaderSourceLoader implements ShaderSource {
    private static final String NAMESPACE = "enough";
    private static final String SHADER_DIR = "shaders/";

    private final ResourceManager resourceManager;

    public ShaderSourceLoader(ResourceManager resourceManager) {
        this.resourceManager = resourceManager;
    }

    @Override
    public @Nullable String get(Identifier id, ShaderType type) {
        if (!id.getNamespace().equals(NAMESPACE)) {
            return null;
        }
        String ext = type == ShaderType.FRAGMENT ? ".fsh" : ".vsh";
        String filePath = SHADER_DIR + id.getPath() + ext;
        Identifier sourceId = Identifier.tryParse(NAMESPACE + ":" + filePath);
        if (sourceId == null) {
            return null;
        }
        try {
            Resource resource = this.resourceManager.getResource(sourceId).orElse(null);
            if (resource == null) {
                return null;
            }
            try (InputStream stream = resource.open()) {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
