#version 150

layout(std140) uniform SkyUniforms {
    vec4 uTime;
    vec4 uResolution;
    vec4 uColor1;
    vec4 uColor2;
    vec4 uAccent;
    vec4 uColor;
    vec4 uAlpha;
    vec4 uMode;
    vec4 uSpeed;
    vec4 uScale;
    vec4 uIntensity;
    vec4 uStars;
    vec4 uVanillaBlend;
    vec4 uCameraDir;
    vec4 uFov;
} skyUniforms;

#define uTime skyUniforms.uTime.x
#define uResolution skyUniforms.uResolution
#define uColor1 skyUniforms.uColor1
#define uColor2 skyUniforms.uColor2
#define uAccent skyUniforms.uAccent
#define uColor skyUniforms.uColor.xyz
#define uAlpha skyUniforms.uAlpha.x
#define uMode skyUniforms.uMode.x
#define uSpeed skyUniforms.uSpeed.x
#define uScale skyUniforms.uScale.x
#define uIntensity skyUniforms.uIntensity.x
#define uStars skyUniforms.uStars.x
#define uVanillaBlend skyUniforms.uVanillaBlend.x
#define uCameraDir skyUniforms.uCameraDir
#define uFov skyUniforms.uFov.x

out vec4 fragColor;

#define MAX_ITER 3

mat3 rotX(float a) {
    float c = cos(a), s = sin(a);
    return mat3(1.0, 0.0, 0.0,
                0.0,   c,   s,
                0.0,  -s,   c);
}

mat3 rotY(float a) {
    float c = cos(a), s = sin(a);
    return mat3(  c, 0.0,   s,
                0.0, 1.0, 0.0,
                 -s, 0.0,   c);
}

void main() {
    vec2 uv = gl_FragCoord.xy / uResolution.xy;
    vec2 sp = uv * 2.0 - 1.0;
    float aspect = uResolution.x / uResolution.y;

    float tanV = tan(radians(uFov) * 0.5);
    vec3 rayV = normalize(vec3(sp.x * tanV * aspect, sp.y * tanV, 1.0));
    vec3 rayW = rotY(uCameraDir.x) * rotX(uCameraDir.y) * rayV;

    vec3 p = rayW * uScale;
    vec3 i = p;
    float c = 1.0;
    float inten = uIntensity;

    for (int n = 0; n < MAX_ITER; n++) {
        float t = uTime * uSpeed * (1.0 - (3.0 / float(n + 1)));
        i = p + vec3(
            cos(t - i.x) + sin(t + i.y),
            sin(t - i.y) + cos(t + i.z),
            cos(t - i.z) + sin(t + i.x)
        );
        c += 1.0 / length(vec3(
            p.x / (sin(i.x + t) / inten),
            p.y / (cos(i.y + t) / inten),
            p.z / (sin(i.z + t) / inten)
        ));
    }

    c /= float(MAX_ITER);
    c = 1.5 - sqrt(c);
    float brightness = clamp(c * c * c * c, 0.0, 1.0);
    float horizon = clamp(rayW.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 deepSky = uColor * 0.18 + vec3(0.01, 0.02, 0.04);
    vec3 horizonSky = uColor * 0.55 + vec3(0.03, 0.05, 0.08);
    vec3 baseSky = mix(horizonSky, deepSky, smoothstep(0.0, 1.0, horizon));
    vec3 color = baseSky + uColor * brightness * 1.35;

    fragColor = vec4(color, uAlpha);
}
