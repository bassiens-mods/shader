package fun.enoughvisuals.shaders;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Client entrypoint for Bassiens Shaders (1.21.11).
 *
 * <p>Wires the two modules:
 * <ul>
 *   <li><b>Sky</b> - rendered as a depth-tested overlay at
 *       {@link WorldRenderEvents#END_MAIN}, replacing/blending the vanilla sky
 *       according to {@link SkySettings}.</li>
 *   <li><b>Hand</b> - captured around {@code ItemInHandRenderer.renderHandsWithItems}
 *       via a mixin (see {@code ItemInHandRendererMixin}).</li>
 * </ul>
 *
 * <p>Settings persist to {@code config/enough-shaders.json}. Keybinds:
 * <ul>
 *   <li>K - toggle sky</li>
 *   <li>J - cycle sky mode</li>
 *   <li>L - toggle hand</li>
 *   <li>U - cycle hand mode</li>
 * </ul>
 */
public class EnoughShaders implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static SkyRenderer skyRenderer;
    private static HandBlurRenderer handRenderer;

    private static SkySettings skySettings = new SkySettings();
    private static HandSettings handSettings = new HandSettings();

    private static KeyMapping toggleSky;
    private static KeyMapping cycleSkyMode;
    private static KeyMapping toggleHand;
    private static KeyMapping cycleHandMode;

    public static void onInitializeClient() {
        Minecraft minecraft = Minecraft.getInstance();
        ShaderSourceLoader loader = new ShaderSourceLoader(minecraft.getResourceManager());

        skyRenderer = new SkyRenderer(loader);

        handRenderer = new HandBlurRenderer(loader);
        handRenderer.settings = handSettings;
        HandBlurRenderer.instance = handRenderer;

        loadConfig(minecraft);

        toggleSky = register("key.enough.sky.toggle", GLFW.GLFW_KEY_K);
        cycleSkyMode = register("key.enough.sky.mode", GLFW.GLFW_KEY_J);
        toggleHand = register("key.enough.hand.toggle", GLFW.GLFW_KEY_L);
        cycleHandMode = register("key.enough.hand.mode", GLFW.GLFW_KEY_U);

        WorldRenderEvents.END_MAIN.register(context -> renderSky(minecraft));

        ClientTickEvents.END_CLIENT_TICK.register(minecraftClient -> handleKeybinds(minecraftClient));
    }

    private static KeyMapping register(String name, int keysym) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyMapping(name, InputConstants.Type.KEYSYM, keysym, KeyMapping.Category.MISC));
    }

    private static void renderSky(Minecraft minecraft) {
        if (!skySettings.enabled || skyRenderer == null) {
            return;
        }
        if (minecraft.level == null) {
            return;
        }
        Camera camera = minecraft.gameRenderer.getMainCamera();
        float fov = ((Number) minecraft.options.fov().get()).floatValue();
        skyRenderer.render(minecraft, skySettings, camera.yRot(), camera.xRot(), fov);
    }

    private static void handleKeybinds(Minecraft minecraft) {
        if (toggleSky.consumeClick()) {
            skySettings.enabled = !skySettings.enabled;
            saveConfig(minecraft);
        }
        if (cycleSkyMode.consumeClick()) {
            skySettings.mode = (skySettings.mode + 1) % 8;
            saveConfig(minecraft);
        }
        if (toggleHand.consumeClick()) {
            handSettings.enabled = !handSettings.enabled;
            saveConfig(minecraft);
        }
        if (cycleHandMode.consumeClick()) {
            handSettings.mode = (handSettings.mode + 1) % 8;
            saveConfig(minecraft);
        }
    }

    private static Path configPath(Minecraft minecraft) {
        return minecraft.gameDirectory.toPath().resolve("config").resolve("enough-shaders.json");
    }

    private static void loadConfig(Minecraft minecraft) {
        Path path = configPath(minecraft);
        if (!Files.exists(path)) {
            return;
        }
        try {
            ConfigData data = GSON.fromJson(Files.readString(path), ConfigData.class);
            if (data != null) {
                if (data.sky != null) {
                    skySettings = data.sky;
                }
                if (data.hand != null) {
                    handSettings = data.hand;
                }
            }
        } catch (Exception e) {
            // Corrupt config - keep defaults.
        }
    }

    private static void saveConfig(Minecraft minecraft) {
        try {
            Path path = configPath(minecraft);
            Files.createDirectories(path.getParent());
            ConfigData data = new ConfigData();
            data.sky = skySettings;
            data.hand = handSettings;
            Files.writeString(path, GSON.toJson(data));
        } catch (IOException e) {
            // Ignore save failures.
        }
    }

    private static class ConfigData {
        SkySettings sky;
        HandSettings hand;
    }
}
