#version 150

uniform sampler2D Sampler0; // front
uniform sampler2D Sampler1; // right
uniform sampler2D Sampler2; // back
uniform sampler2D Sampler3; // left
uniform sampler2D Sampler4; // up
uniform sampler2D Sampler5; // down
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

vec2 safeUv(vec2 uv) {
    return clamp(uv * 0.5 + 0.5, vec2(0.0015), vec2(0.9985));
}

vec3 sampleCubeSky(vec3 dir) {
    vec3 ad = abs(dir);
    vec2 uv;

    if (ad.z >= ad.x && ad.z >= ad.y) {
        if (dir.z > 0.0) {
            uv = safeUv(vec2(dir.x / ad.z, -dir.y / ad.z));
            return texture(Sampler0, uv).rgb;
        }
        uv = safeUv(vec2(-dir.x / ad.z, -dir.y / ad.z));
        return texture(Sampler2, uv).rgb;
    }

    if (ad.x >= ad.y) {
        if (dir.x > 0.0) {
            uv = safeUv(vec2(-dir.z / ad.x, -dir.y / ad.x));
            return texture(Sampler1, uv).rgb;
        }
        uv = safeUv(vec2(dir.z / ad.x, -dir.y / ad.x));
        return texture(Sampler3, uv).rgb;
    }

    if (dir.y > 0.0) {
        uv = safeUv(vec2(dir.x / ad.y, dir.z / ad.y));
        return texture(Sampler4, uv).rgb;
    }

    uv = safeUv(vec2(dir.x / ad.y, -dir.z / ad.y));
    return texture(Sampler5, uv).rgb;
}

void main() {
    vec2 uv = gl_FragCoord.xy / uResolution.xy;
    vec2 sp = uv * 2.0 - 1.0;
    float aspect = uResolution.x / uResolution.y;

    float tanV = tan(radians(uFov) * 0.5);
    vec3 rayV = normalize(vec3(sp.x * tanV * aspect, sp.y * tanV, 1.0));
    vec3 rayW = normalize(rotY(uCameraDir.x) * rotX(uCameraDir.y) * rayV);

    vec3 tex = sampleCubeSky(rayW);
    vec3 tint = mix(vec3(1.0), uColor, 0.08);
    vec3 color = tex * tint;

    fragColor = vec4(color, uAlpha);
}
