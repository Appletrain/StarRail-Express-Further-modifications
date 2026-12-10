#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 PartMat;
uniform float DepthBase;

out vec2 texCoord0;
out vec4 vertexColor;
out vec3 vWorldPos;
out vec3 vWorldNormal;
out vec3 vLocalPos;
out vec3 vLocalNormal;
flat out int vMatType;
out float vCavityAo;

void main() {
    vec4 wp = PartMat * vec4(Position, 1.0);
    vWorldPos = wp.xyz;
    vLocalPos = Position;
    vLocalNormal = dot(Normal, Normal) > 0.000001 ? normalize(Normal) : vec3(0.0, 0.0, 1.0);
    // Extract orthonormal rotation/reflection columns so non-uniform GUI widget scaling (drawW x drawH x 1)
    // never squashes 3D bevel & cylinder Z-normals into flat plastic planes.
    vec3 c0 = PartMat[0].xyz;
    vec3 c1 = PartMat[1].xyz;
    vec3 c2 = PartMat[2].xyz;
    mat3 rotMat = mat3(
            c0 / max(length(c0), 0.00001),
            c1 / max(length(c1), 0.00001),
            c2 / max(length(c2), 0.00001)
    );
    vec3 tn = rotMat * Normal;
    vWorldNormal = dot(tn, tn) > 0.000001 ? normalize(tn) : vec3(0.0, 0.0, 1.0);
    vMatType = UV2.x;
    vCavityAo = clamp(float(UV2.y) / 255.0, 0.0, 1.0);
    texCoord0 = UV0;
    vertexColor = Color;
    gl_Position = ProjMat * ModelViewMat * vec4(wp.x, wp.y, DepthBase + wp.z * 0.28, 1.0);
}

