#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 texel = texture(Sampler0, texCoord0);
    if (texel.a < 0.1) {
        discard;
    }

    float luminance = dot(texel.rgb, vec3(0.21, 0.72, 0.07));
    float heat = smoothstep(0.045, 0.32, luminance);
    vec3 glow = mix(vec3(0.63, 0.15, 0.93), vec3(1.0, 0.91, 1.0), heat);
    float alpha = texel.a * vertexColor.a * mix(0.21, 0.74, heat);
    fragColor = vec4(glow * vertexColor.rgb * ColorModulator.rgb, alpha * ColorModulator.a);
}
