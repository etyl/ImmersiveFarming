#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform float GameTime;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
flat in vec2 plantSeed;

out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

// Drawn over a diseased crop: the leaves turn to withered straw and brown, keeping the texture's light and dark
// detail, with dark rot spots and grey-violet mould blotches, one texel wide like the pixel art.
void main() {
    vec4 tex = texture(Sampler0, texCoord0);
    if (tex.a < 0.1) {
        discard;
    }
    vec2 texel = floor(texCoord0 * vec2(textureSize(Sampler0, 0)));
    float lum = dot(tex.rgb, vec3(0.299, 0.587, 0.114));

    float grain = hash(texel * 1.31 + plantSeed.yx);
    vec3 color = mix(vec3(0.24, 0.18, 0.14), vec3(0.68, 0.58, 0.46), smoothstep(0.08, 0.70, lum)) * (0.92 + 0.16 * grain);
    float alpha = 0.80;

    float spot = hash(texel + plantSeed);
    float blotch = hash(floor(texel * 0.5) + plantSeed * 1.37);
    if (blotch > 0.93) {
        color = vec3(0.74, 0.65, 0.72) * (0.80 + 0.30 * lum);
        alpha = 0.90;
    } else if (spot > 0.90) {
        color = vec3(0.20, 0.12, 0.07);
        alpha = 0.88;
    }

    // Slow, faint pulse (GameTime loops over a day; 240 periods = one every 5 seconds)
    alpha *= 0.93 + 0.07 * sin(GameTime * 1507.96 + plantSeed.x * 0.1);

    vec4 result = vec4(color, alpha * tex.a) * vertexColor * ColorModulator;
    fragColor = linear_fog(result, vertexDistance, FogStart, FogEnd, FogColor);
}
