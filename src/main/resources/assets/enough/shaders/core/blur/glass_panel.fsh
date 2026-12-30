#version 330

in vec2 TexCoord;
in vec2 LocalCoord;

uniform sampler2D Sampler0;
layout(std140) uniform GlassPanelUniforms {
    vec4 PanelSize;
    vec4 Radius;
    vec4 TintColor;
    vec4 BlurAlpha;
    vec4 SquircleExponent;
} glassPanelUniforms;

#define PanelSize glassPanelUniforms.PanelSize.xy
#define Radius glassPanelUniforms.Radius.x
#define TintColor glassPanelUniforms.TintColor
#define BlurAlpha glassPanelUniforms.BlurAlpha.x
#define SquircleExponent glassPanelUniforms.SquircleExponent.x

out vec4 fragColor;

// SDF for a rounded rectangle centered at origin
// b = half-size, r = corner radius
float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    vec2 outside = max(q, 0.0);
    float exponent = max(SquircleExponent, 2.0);
    float corner = pow(pow(outside.x, exponent) + pow(outside.y, exponent), 1.0 / exponent);
    return corner + min(max(q.x, q.y), 0.0) - r;
}

void main() {
    vec3 blurColor = texture(Sampler0, TexCoord).rgb + TintColor.rgb * 0.000001;

    vec2 pixelPos = LocalCoord * PanelSize;              // position in panel pixels
    vec2 center = PanelSize * 0.5;                        // center of panel
    float d = sdRoundedBox(pixelPos - center, center, Radius);

    float alpha = 1.0 - smoothstep(-1.0, 0.5, d);

    fragColor = vec4(blurColor, alpha * BlurAlpha);
}
