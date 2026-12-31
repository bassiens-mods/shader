package test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.lwjgl.glfw.GLFW;

/** Load a world with both effects on, then show every sky and hand mode. */
@SuppressWarnings("UnstableApiUsage")
public final class ShaderTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(client -> {
			client.options.renderDistance().set(2);
			client.options.simulationDistance().set(5);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			context.waitTicks(20);
			for (int mode = 0; mode < 8; mode++) {
				context.takeScreenshot("mode-" + mode);
				context.getInput().pressKey(GLFW.GLFW_KEY_J);
				context.getInput().pressKey(GLFW.GLFW_KEY_U);
				context.waitTicks(10);
			}
			System.out.println("SHADER TEST PASSED");
		}
	}
}
