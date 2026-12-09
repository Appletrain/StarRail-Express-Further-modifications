#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 Scene;
out vec2 texCoord0;
out vec4 vertexColor;
out vec2 deskPosition;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vec2 ndc = gl_Position.xy / gl_Position.w;
    deskPosition = (ndc * vec2(.5,-.5) + .5) * Scene.xy;
    texCoord0 = UV0;
    vertexColor = Color;
}
