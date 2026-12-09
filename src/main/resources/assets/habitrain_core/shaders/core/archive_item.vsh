#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 PartMat;
uniform vec4 LampLight;
uniform int PassMode;
uniform float DepthBase;

out vec2 texCoord0;
out vec4 vertexColor;
out vec3 vWorldPos;
out vec3 vWorldNormal;
out vec3 vLocalPos;
flat out int vMatKind;
out vec2 vPbr;

void main() {
    vLocalPos = Position;
    vec4 wp = PartMat * vec4(Position, 1.0);
    texCoord0 = UV0;
    vertexColor = Color;
    vMatKind = UV2.x & 15;
    float metal = float((UV2.x >> 4) & 255) / 255.0;
    float rough = float(UV2.y & 255) / 255.0;
    vPbr = vec2(metal, rough);

    if (PassMode == 0) {
        // Directional 3D shadow projection onto the paper card plane away from the top-left desk lamp
        float lift = max(0.0, wp.z);
        vec2 ray = wp.xy - LampLight.xy;
        vec2 dir = length(ray) > 0.001 ? normalize(ray) : vec2(0.62, 0.78);
        float offset = 1.45 + lift * 0.42;
        vec2 shadowPos = wp.xy + dir * offset + vec2(0.35, 0.55);
        vWorldPos = vec3(shadowPos, 0.0);
        vWorldNormal = vec3(0.0, 0.0, 1.0);
        gl_Position = ProjMat * ModelViewMat * vec4(shadowPos.x, shadowPos.y, DepthBase - 18.0, 1.0);
    } else {
        vWorldPos = wp.xyz;
        vec3 tn = mat3(PartMat) * Normal;
        vWorldNormal = dot(tn, tn) > 0.000001 ? normalize(tn) : vec3(0.0, 0.0, 1.0);
        gl_Position = ProjMat * ModelViewMat * vec4(wp.x, wp.y, DepthBase + wp.z * 0.45, 1.0);
    }
}
