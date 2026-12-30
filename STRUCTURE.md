> **v3 layout (drop-in):** `assets/enough/shaders/core/...` goes into `src/main/resources/`, `src/main/java/fun/enoughvisuals/...` keeps real package paths. The tree below uses those real paths.

# SHADER BUNDLE — Sky + Hand shaders (EnoughVisuals, 1.21.4 originals)

Owner's bundle for an AI to rebuild/reuse. NO license file included (owner's call).
Shader sources are the mod's 1.21.4 files, unchanged layout.

## File structure

shader.zip
├── STRUCTURE.md                  <- this file: structure + how everything connects
├── shaders/
│   └── core/
│       ├── hand_blur.fsh/.vsh/.json        first-person HAND shader (main)
│       ├── hand_glass_blur.fsh/.json       glass variant of the hand shader
│       └── sky/
│           ├── sky_box.vsh                 shared fullscreen vertex shader for all skies
│           ├── sky_procedural.fsh/.json    main procedural sky (268 lines)
│           ├── sky_caustic.fsh/.json       water-caustic sky
│           ├── sky_clouds.fsh/.json        clouds sky
│           ├── sky_dark_cube.fsh/.json     dark cube sky
│           ├── sky_panorama.fsh/.json      panorama sky
│           └── sky_water.fsh/.json         water sky
└── java/                                     loaders/settings that drive them
    ├── SkyBoxRenderer.java                   sky: picks variant, caches RawShaderPrograms
    ├── ShaderHandsRenderer.java              hand: render entry point
    ├── ShaderHands.java                      hand module: modes Glass/Web/Aurora/Stars/Glow/Caustic/Clouds + sliders
    ├── ShaderManager.java                    shared shader registry/loader helpers
    └── RawShaderProgram.java                 raw GLSL program wrapper (compile from classpath strings)

## How it connects (read this, AI)

### Registration format (1.21.4)
Each shader is a Minecraft core program:
  assets/<modid>/shaders/core/<name>.json   { "vertex": "<modid>:core/<name>",
                                               "fragment": "<modid>:core/<name>",
                                               "samplers": [...], "uniforms": [...] }
  assets/<modid>/shaders/core/<name>.vsh/.fsh
Sky variants share ONE vertex shader: every sky_*.json points vertex at
"enough:core/sky/sky_box" and only swaps the fragment.

### Sky (SkyBoxRenderer.java)
- CLASSPATH root constant: SKY_SHADER_ROOT = "/assets/enough/shaders/core/sky/"
- Loads sky_box.vsh once + the selected sky_*.fsh, caches RawShaderProgram
  per variant (caustic/clouds/procedural/...), draws fullscreen overlay.
- sky_procedural uniforms: uTime, uResolution(2), uColor1/uColor2/uAccent(vec4),
  uAlpha, uMode, uSpeed, uScale, uIntensity, uStars, uVanillaBlend,
  uCameraDir(2), uFov (+ ModelViewMat/ProjMat).
- 26.3 note: renderer owns raw GL programs because the old compiled-shader
  wrappers are gone; same .fsh/.vsh files, loaded as classpath strings.

### Hand (hand_blur + ShaderHands module)
- Uniforms (hand_blur.json): BlurRadius(12), Threshold(0.01), TintColor,
  GlassColor, Mode(int), GlassBlur(4), GlassZoom, GlowStrength(0.8),
  UseItemColor(int), Time, WebOpacity, WebGlow. Samplers: Sampler0/1/2.
- Modes from ShaderHands.java: Glass, Web, Aurora, Stars, Glow, Caustic, Clouds.
  Mode int + colors/blur/glow driven by module settings (sliders/booleans/color).
- hand_glass_blur.fsh is the lightweight glass-only variant (37 lines).

## To reuse in another version
1. Copy shaders/core/sky/* + hand_* into assets/<yourmodid>/shaders/core/...
2. Keep the .json program defs (rename namespace enough: -> yourmodid:).
3. Port java/SkyBoxRenderer + ShaderHandsRenderer loaders to your version's
   shader API (1.21.4: vanilla ShaderProgram from json; newer: raw program
   from classpath strings, as in RawShaderProgram.java).
4. Wire settings (mode/blend/intensity/stars...) straight to the uniforms above.
