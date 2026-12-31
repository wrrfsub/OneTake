#version 330

uniform sampler2D InSampler;

layout(std140) uniform LookConfig {
    float Brightness;
    float Contrast;
    float Saturation;
    vec3 Shadows;
    vec3 Highlights;
};

layout(location = 0) out vec4 fragColor;

// Look.java does the same for finished videos.
void main() {
    vec3 color = clamp(texelFetch(InSampler, ivec2(gl_FragCoord.xy), 0).rgb, 0.0, 1.0);
    color = pow(color, vec3(1.0 / Brightness));
    color += (Contrast - 1.0) * (color - 0.5) * 2.0 * color * (1.0 - color);
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    vec3 tint = Shadows * (1.0 - luma) * (1.0 - luma) + Highlights * luma * luma;
    fragColor = vec4(luma + (color - luma) * Saturation + tint, 1.0);
}
