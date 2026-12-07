#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform float GameTime;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    float along = clamp(1.0 - texCoord0.y, 0.0, 1.0);
    float across = texCoord0.x * 2.0 - 1.0;
    float time = 6.2831853 * fract(GameTime * 1200.0);
    float bend = 0.12 * along * sin(along * 19.0 - time);
    float width = mix(0.96, 0.12, along);
    float edge = abs(across - bend) / width;
    float envelope = (1.0 - smoothstep(0.36, 1.0, edge)) * (1.0 - smoothstep(0.62, 1.0, along));
    float wisp = 0.5 + 0.5 * sin(along * 34.0 - time + across * 5.0 + 1.5 * sin(along * 11.0 - time));
    float grain = texture(Sampler0, texCoord0).a;
    float alpha = envelope * (0.54 + 0.30 * wisp + 0.16 * grain) * vertexColor.a * ColorModulator.a;
    if (alpha < 0.002) discard;

    float head = 1.0 - smoothstep(0.08, 0.50, along);
    float core = head * (1.0 - smoothstep(0.08, 0.60, edge));
    vec3 plasma = mix(vec3(0.94, 0.12, 0.57), vec3(0.55, 0.24, 1.0), along);
    vec3 color = mix(plasma * (0.76 + 0.24 * wisp), vec3(1.0, 0.43, 0.10), head);
    color = mix(color, vec3(1.0, 0.95, 0.82), core);
    fragColor = linear_fog(vec4(color * ColorModulator.rgb, alpha), vertexDistance, FogStart, FogEnd, FogColor);
}
