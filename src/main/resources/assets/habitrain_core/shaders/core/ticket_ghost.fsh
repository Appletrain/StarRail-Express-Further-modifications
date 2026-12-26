#version 150

// 琴音落下时，金色的轮廓光沿显影边缘掠过，保留皮肤颜色与五官。
// 输出为预乘 alpha（混合 ONE, ONE_MINUS_SRC_ALPHA）。

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform vec4 GhostRect;   // 纹理坐标下人像区域 (u0, v0, u1, v1)；v0 对应上缘
uniform vec2 TexelSize;   // 画布单个像素的纹理坐标尺寸
uniform float Reveal;     // 0..1 自下而上浮现
uniform float Develop;    // 0..1 由剪影显影为人像
uniform float Gleam;      // 0..1 末和弦的暖边光
uniform float Time;
uniform vec4 Tint;        // rgb 着色，a 去色程度
uniform vec4 Rim;         // rgb 轮廓光颜色，a 强度

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1.0, 0.0)), u.x),
               mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        s += a * noise(p);
        p = p * 2.07 + vec2(13.7, 7.9);
        a *= 0.5;
    }
    return s / 0.875;
}

const vec2 DIRS[12] = vec2[12](
    vec2(1.0, 0.0),
    vec2(0.8660254, 0.5),
    vec2(0.5, 0.8660254),
    vec2(0.0, 1.0),
    vec2(-0.5, 0.8660254),
    vec2(-0.8660254, 0.5),
    vec2(-1.0, 0.0),
    vec2(-0.8660254, -0.5),
    vec2(-0.5, -0.8660254),
    vec2(0.0, -1.0),
    vec2(0.5, -0.8660254),
    vec2(0.8660254, -0.5)
);

// 定向侧逆光轮廓覆盖：强化右上方主逆光与左侧持械边轮廓，压暗头顶正上与底侧，消除 2D 贴纸均质外发光感。
float coverage(vec2 uv) {
    float halo = 0.0;
    float weightSum = 0.0;
    const vec2 keyLight = vec2(0.7682213, 0.6401844);   // 右上主侧逆光
    const vec2 weaponKick = vec2(-0.9363292, 0.3511234); // 左侧持械轮廓辅逆光
    for (int i = 0; i < 12; i++) {
        vec2 outward = -DIRS[i];
        float w = 0.16
                + 1.25 * max(0.0, dot(outward, keyLight))
                + 0.78 * max(0.0, dot(outward, weaponKick));
        vec2 dir = DIRS[i] * TexelSize;
        float sampleAlpha = texture(Sampler0, uv + dir * 3.2).a * 0.64
                          + texture(Sampler0, uv + dir * 8.2).a * 0.36;
        halo += sampleAlpha * w;
        weightSum += w;
    }
    return clamp(halo / max(weightSum, 1e-4) * 1.85, 0.0, 1.0);
}

void main() {
    vec2 rawSize = GhostRect.zw - GhostRect.xy;
    vec2 size = sign(rawSize) * max(abs(rawSize), vec2(1e-5));
    vec2 local = (texCoord0 - GhostRect.xy) / size;

    // 票面纤维打散显影边缘，人物采样位置始终稳定。
    float grain = fbm(local * vec2(13.0, 16.0) + vec2(0.0, -Time * 0.16)) - 0.5;
    float edge = mix(1.24, -0.23, Reveal);
    float distanceToEdge = local.y + grain * 0.17 - edge;
    float shown = smoothstep(-0.14, 0.10, distanceToEdge);
    float front = exp(-abs(distanceToEdge) * 23.0) * (1.0 - smoothstep(0.84, 1.0, Reveal));
    float sink = 1.0 - smoothstep(0.64, 0.98, local.y + grain * 0.045);
    float sides = smoothstep(0.0, 0.045, local.x)
                * (1.0 - smoothstep(0.84, 1.0, local.x))
                * smoothstep(0.0, 0.035, local.y);
    float mask = shown * sink * sides * vertexColor.a;
    if (mask < 0.001) discard;

    vec4 tex = texture(Sampler0, texCoord0);
    float halo = tex.a >= 0.999 ? 1.0 : coverage(texCoord0);
    vec3 pigment = tex.rgb / max(tex.a, 0.001);
    float lum = dot(pigment, vec3(0.299, 0.587, 0.114));
    vec3 col = mix(pigment, lum * Tint.rgb, Tint.a) * mix(0.17, 1.02, Develop);
    float edgeLight = max(0.0, halo - tex.a) * (Rim.a + Gleam * 0.68);
    float glint = front * 0.44 * max(tex.a, halo) + Gleam * tex.a * (0.07 + 0.08 * lum);
    vec3 rgb = col * tex.a + Rim.rgb * (edgeLight + glint);
    fragColor = vec4(rgb, tex.a) * mask * ColorModulator;
}
