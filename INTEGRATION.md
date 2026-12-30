# INTEGRATION GUIDE — making the sky + hand shaders WORK (for the AI)

## ⚠️ Honest status of the sources in this zip
- SKY: fully working (SkyBoxRenderer.drawOverlay). Call site:
  SkyBox module registers Fabric `LevelRenderEvents.START_MAIN` ->
  SkyBoxRenderer.drawOverlay()  (SkyBox.java:111). Module modes:
  Aurora(default), Night, Snow, Sky, Star, Glow, Caustic, Clouds.
  Sliders: speed, scale, intensity, stars, alpha -> uSpeed/uScale/uIntensity/uStars/uAlpha.
- HAND: in this 26.3 tree ShaderHandsRenderer is a STUB ("effect inactive
  until ported to the deferred first-person pipeline"). Its method names
  ARE the original 1.21.4 pipeline — rebuild it exactly like this:

## Hand pipeline (1.21.4 reconstruction — this is the part the AI must build)
Called from the HUD render (InGameHudMixin: `ShaderHandsRenderer.render(ctx)`):
  1. beginHudFrame()        - start of HUD frame, reset state
  2. captureBeforeHands()   - BEFORE the player hand renders: copy the main
                              framebuffer color into a capture FBO (this becomes
                              Sampler0 = scene behind the hand). Build the blur
                              pyramid with kawase_down (shaders/core/blur/) passes.
  3. captureAfterHands()    - AFTER hands render: copy again (Sampler1/2 =
                              extra scene/hand masks) and run kawase_up passes.
  4. render(ctx)            - draw hand_blur fullscreen/hand quad:
                              Sampler0 = blurred scene, Sampler1/2 = copies,
                              uniforms from hand_blur.json (BlurRadius 12,
                              Threshold .01, TintColor, GlassColor, Mode int,
                              GlassBlur 4, GlassZoom, GlowStrength .8,
                              UseItemColor, Time, WebOpacity .9, WebGlow .85)
  5. renderDirect()         - direct (non-HUD) path variant
  6. reset()                - on module toggle off (ShaderHands.java:119)
Hand modes (ShaderHands.java): Glass, Web, Aurora, Stars, Glow, Caustic,
Clouds -> the `Mode` int uniform. Constants: RADIUS=3.0, THRESHOLD=0.01.
Glass mode needs shaders/core/blur/glass_panel.* (glass_panel.fsh included).

## Version API mapping (1.21.4 target vs this tree's 26.3 raw path)
- 1.21.4 (target): vanilla compiled ShaderProgram from the .json defs
  (assets/<modid>/shaders/core/...), uniforms via getUniform("uTime") etc.,
  RenderSystem.setShaderTexture(0..2, fbo.getColorTextureId()),
  framebuffer blit via GlStateManager._glBlitFramebuffer or copy pass.
- 26.3 (this tree): ShaderManager-free raw path — RawShaderProgram compiles
  the same .fsh/.vsh strings from classpath and sets uniforms by name.
  SkyBoxRenderer already shows the pattern; reuse it for hand if targeting 26.3.
- GLSL: Minecraft core shaders are #version 150; attributes Position/UV,
  built-ins ModelViewMat/ProjMat are declared by the json uniforms.

## Acceptance tests
SKY:  toggle SkyBox -> sky changes in-world (all 8 modes), sliders move it,
      disabling module restores vanilla sky (reset()).
HAND: first person with an item in hand -> tinted/glass hand effect visible,
      every Mode (Glass..Clouds) renders without pink/black errors,
      toggling module off = vanilla hand instantly, no leftover FBO binding.
