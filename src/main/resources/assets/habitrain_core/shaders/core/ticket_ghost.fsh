#version 150

// MVP 人像从票面角落的黑暗里浮现：自下而上烟雾状地溶解出来，先是一团只剩轮廓光的黑色剪影，
// 再像相纸显影一样慢慢透出暗淡、去色的细节；腰部以下沉进黑暗。Glitch 时整条整条地横向错位并带色散。
// 输出为预乘 alpha（混合 ONE, ONE_MINUS_SRC_ALPHA）。

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform vec4 GhostRect;   // 纹理坐标下人像区域 (u0, v0, u1, v1)；v0 对应上缘
uniform vec2 TexelSize;   // 画布单个像素的纹理坐标尺寸
uniform float Reveal;     // 0..1 自下而上浮现
uniform float Develop;    // 0..1 由剪影显影为人像
uniform float Glitch;     // 0..1 横向撕裂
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

    // 1) 浮现烟雾湍流场：Reveal < 1 时对纹理采样 UV 施加随 (1 - Reveal) 衰减的上升 fBm 丝缕偏移
    float smokeCoarse = fbm(local * vec2(7.5, 11.0) + vec2(0.0, -Time * 0.92));
    float smokeFine = fbm(local * vec2(18.0, 24.0) + vec2(Time * 0.35, -Time * 1.75));
    float smoke = smokeCoarse * 0.65 + smokeFine * 0.35;
    float edge = mix(1.28, -0.28, Reveal);
    float dissolve = 1.0 - Reveal;
    float frontProx = smoothstep(0.46, 0.0, abs(local.y - edge));
    float turbAmp = dissolve * (0.32 + 0.68 * frontProx);
    vec2 smokeWarp = vec2((smokeCoarse - 0.5) * 0.052 + (smokeFine - 0.5) * 0.024,
                          -(smokeFine * 0.048 + 0.010)) * turbAmp;

    // 2) 显形 Glitch 横向错切（峰值幅度 0.12 * size.x）+ 人像红青双通道色散（RGB split）
    float frame = floor(Time * 24.0);
    float band = floor(local.y * 28.0);
    float torn = step(0.62, hash12(vec2(band, frame)));
    float shift = (hash12(vec2(band + 7.3, frame)) - 0.5) * 0.12 * Glitch * (0.32 + 0.68 * torn);
    vec2 uv = texCoord0 + vec2(shift * size.x, 0.0) + smokeWarp * size;

    float chromaShift = 0.013 * Glitch * size.x;
    vec4 texC = texture(Sampler0, uv);
    vec4 tex;
    if (chromaShift > 1e-5) {
        vec4 texR = texture(Sampler0, uv + vec2(chromaShift, 0.0));
        vec4 texB = texture(Sampler0, uv - vec2(chromaShift, 0.0));
        float aMax = max(texC.a, max(texR.a, texB.a));
        vec3 cR = texR.a > 0.001 ? texR.rgb / texR.a : vec3(0.0);
        vec3 cG = texC.a > 0.001 ? texC.rgb / texC.a : vec3(0.0);
        vec3 cB = texB.a > 0.001 ? texB.rgb / texB.a : vec3(0.0);
        tex = vec4(cR.r * texR.a, cG.g * texC.a, cB.b * texB.a, aMax);
    } else {
        tex = texC;
    }

    // 3) 定向侧逆光轮廓：撕裂时红青轮廓同步色散；不透明实心像素直接跳过外围采样
    float halo;
    vec3 rim;
    if (texC.a >= 0.999 && chromaShift <= 1e-5) {
        halo = 1.0;
        rim = vec3(0.0);
    } else {
        float split = 0.010 * Glitch * size.x;
        if (abs(split) < 1e-5) {
            halo = coverage(uv);
            rim = vec3(clamp(halo - tex.a, 0.0, 1.0)) * Rim.rgb;
        } else {
            float haloR = coverage(uv + vec2(split, 0.0));
            float haloB = coverage(uv - vec2(split, 0.0));
            halo = max(haloR, haloB);
            rim = vec3(clamp(haloR - tex.a, 0.0, 1.0) * max(Rim.r, 0.85),
                       clamp(halo - tex.a, 0.0, 1.0) * Rim.g * 0.65,
                       clamp(haloB - tex.a, 0.0, 1.0) * max(Rim.b, 0.90));
        }
    }

    // 4) 自下而上烟雾边缘溶解与紧凑档宽幅右缘羽化（0.84..1.0 彻底消除 480x270 右侧硬竖切边）
    float shown = smoothstep(edge - 0.18, edge + 0.05, local.y + (smoke - 0.5) * 0.42);
    float front = exp(-abs(local.y + (smoke - 0.5) * 0.26 - edge) * 14.0) * (1.0 - step(0.999, Reveal));
    float sink = 1.0 - smoothstep(0.58, 0.97, local.y + (smoke - 0.5) * 0.12);
    float sides = smoothstep(0.0, 0.045, local.x)
                * (1.0 - smoothstep(0.84, 1.0, local.x))
                * smoothstep(0.0, 0.035, local.y);
    float mask = shown * sink * sides;

    // 5) 冷峻高对比电影明暗 S 曲线 + 面部高光提至 0.90 + 克制扫描线（<= 2.6%，显影完成后降至 1.0%）
    vec3 unpremul = tex.a > 0.001 ? tex.rgb / tex.a : vec3(0.0);
    float lum = dot(unpremul, vec3(0.299, 0.587, 0.114));
    float sCurve = smoothstep(0.055, 0.89, lum);
    float contrastLum = mix(lum, sCurve * (0.94 + 0.10 * sCurve), 0.72);
    vec3 retoned = unpremul * (contrastLum / max(lum, 1e-4));
    vec3 col = clamp(mix(retoned, vec3(contrastLum) * Tint.rgb, Tint.a), 0.0, 1.12);
    col *= mix(0.028, 0.90, Develop * Develop);
    float beatFlash = smoothstep(0.82, 1.0, Glitch) * 0.24;
    col += vec3(0.84, 0.92, 1.0) * beatFlash * Develop;
    float scanAmp = mix(0.026, 0.010, Develop);
    col *= (1.0 - scanAmp) + scanAmp * sin(gl_FragCoord.y * 1.3 + Time * 3.0);

    float alpha = tex.a * mask * vertexColor.a;
    vec3 rgb = col * alpha;
    rgb += rim * Rim.a * mask * vertexColor.a;
    rgb += Rim.rgb * front * max(tex.a, halo) * 0.3 * sides * vertexColor.a;
    if (alpha < 0.002 && max(rgb.r, max(rgb.g, rgb.b)) < 0.002) {
        discard;
    }
    fragColor = vec4(rgb, alpha) * ColorModulator;
}
