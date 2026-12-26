#version 150

// 结算纪念车票的贴屏着色器：离屏画布上的车票 → 做旧（泛黄、焦边、水渍、折痕、霉斑）→ 撕缺一角 → 燃烧（焦黄、焦黑、火线、烧穿）。
// 纪念车票不撕（Tear.w = 0）、火星全亮（Smolder = 1）；陪它飘落的残票（TicketScraps）用固定的 Front 烧缺、Tear 撕角、Smolder 压暗余火。
// 画布内容为预乘 alpha；输出同样是预乘 alpha（混合 ONE, ONE_MINUS_SRC_ALPHA），alpha 为 0 而颜色非 0 的像素即纯加光。
// 顶点色 r = 漫反射 / 2（平放为 0.5），g = 高光，a = 不透明度。
// 车厢灯光：Lamp 是票面上方一盏吊灯（票面局部坐标的位置、衰减、强度），Exposure 是整体亮度（闪烁）。

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform vec4 TicketRect;   // 纹理坐标下车票的 (u0, v0, u1, v1)；v0 对应票面上缘
uniform vec2 TicketSize;   // 车票宽高（GUI 像素），用于各向同性的噪声与距离
uniform float Age;         // 0..1 做旧
uniform float Burn;        // 0..1 燃烧进度，0 时不燃烧
uniform float Front;       // 燃烧前沿在燃烧场里的位置（TicketFire.front）
uniform float Time;        // 秒，火苗闪烁
uniform float Seed;
uniform vec4 Lamp;         // (x, y, falloff, strength)，x/y 为票面局部坐标
uniform float Exposure;    // 灯光整体亮度，1 为正常
uniform vec4 Tear;         // (方向 x, 方向 y, 撕口离票面中心的距离（相对票高）, 启用 0/1)，方向 y 向下
uniform float Smolder;     // 火线、余晖与火星的亮度，1 为正常燃烧，0 为早已熄灭的焦边

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

// ---- 噪声：与 TicketFire.java 的 CPU 版本逐行对应 ----

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += amp * noise(p);
        p = p * 2.03 + vec2(17.1, 9.7);
        amp *= 0.5;
    }
    return sum / 0.9375;
}

// 燃烧场：两处底边起火点（右侧稍晚），火势向上蔓延更快，边缘叠加高频锯齿碳化细节（与 TicketFire.java#field 严格一致）。
float burnField(vec2 q, float aspect) {
    vec2 d1 = (q - vec2(aspect * 0.18, 1.06)) * vec2(1.0, 0.72);
    vec2 d2 = (q - vec2(aspect * 0.90, 1.04)) * vec2(1.0, 0.72);
    float r = min(length(d1), length(d2) + 0.30);
    return r + (fbm(q * 3.0 + vec2(Seed, Seed * 0.7)) - 0.5) * 0.48
             + (noise(q * 12.0 + vec2(Seed * 1.3, 4.0)) - 0.5) * 0.085
             + (abs(noise(q * 28.0 + vec2(Seed * 2.1, 8.5)) - 0.5) - 0.25) * 0.045;
}

// 片元级双频平滑褶皱高度场，用于有限差分微法线哑光受光，零几何多边形尖刺。
float wrinkleHeight(vec2 p) {
    float broad = fbm(p * 3.4 + vec2(Seed * 2.3, 4.7));
    float ridge = 1.0 - abs(noise(p * 8.8 + vec2(Seed * 4.1, 9.2)) * 2.0 - 1.0);
    return broad * 0.68 + ridge * ridge * 0.32;
}

void main() {
    vec4 tex = texture(Sampler0, texCoord0);
    vec2 rectSpan = TicketRect.zw - TicketRect.xy;
    vec2 safeSpan = sign(rectSpan) * max(abs(rectSpan), vec2(1e-5));
    vec2 local = (texCoord0 - TicketRect.xy) / safeSpan;
    float aspect = max(TicketSize.x, 1.0) / max(TicketSize.y, 1.0);
    vec2 q = vec2(local.x * aspect, local.y);
    float paper = tex.a;
    if (paper < 0.001) {
        discard;
    }
    vec3 col = tex.rgb / paper;

    // 静止落定态亦保留细腻微弱的棉浆纸纤维肌理，避免飞行落地瞬间画面变平
    float baseGrain = (noise(q * vec2(135.0, 42.0) + vec2(Seed * 1.7, 3.1)) - 0.5) * 0.034
                    + (noise(q * vec2(38.0, 110.0) + vec2(5.3, Seed * 2.3)) - 0.5) * 0.018;
    col *= 1.0 + baseGrain;

    if (Age > 0.0) {
        // 1) 片元级褶皱微法线：有限差分估算像素级梯度，施加克制哑光受光起伏（±11%）
        float eps = 0.007;
        float hC = wrinkleHeight(q);
        float dHx = (wrinkleHeight(q + vec2(eps, 0.0)) - hC) / eps;
        float dHy = (wrinkleHeight(q + vec2(0.0, eps)) - hC) / eps;
        float microShade = clamp((-dHx * 0.62 - dHy * 0.78) * 0.085, -0.11, 0.11);
        col *= 1.0 + microShade * Age;

        // 2) 保留胜方印章可读性的斑驳做旧调色：压低泥褐 sepia 上限并保护高彩度红/金印泥
        float patchy = fbm(q * 1.7 + vec2(Seed * 3.1, 2.0));
        float a = clamp(Age * 1.55 - patchy * 0.55, 0.0, 1.0);
        float lum = dot(col, vec3(0.299, 0.587, 0.114));
        float chroma = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));
        float inkKeep = smoothstep(0.16, 0.52, chroma);
        vec3 sepia = vec3(lum * 1.06 + 0.075, lum * 0.88 + 0.052, lum * 0.62 + 0.024);
        col = mix(col, sepia, a * mix(0.52, 0.22, inkKeep));

        // 3) 细腻纸纤维与枯黄焦边（微枯黄而非整体压黑，为漆黑碳化火线留足反差）
        col *= 1.0 + (noise(q * vec2(150.0, 40.0)) - 0.5) * 0.11 * a;
        vec2 ed = min(local, 1.0 - local) * vec2(aspect, 1.0);
        float rim = 1.0 - smoothstep(0.0, 0.045 + 0.085 * fbm(q * 4.0 + vec2(7.0, 7.0)), min(ed.x, ed.y));
        vec3 dryEdge = mix(col * vec3(0.86, 0.72, 0.52) + vec3(0.080, 0.054, 0.022),
                           col * vec3(0.76, 0.60, 0.40), smoothstep(0.18, 0.65, lum));
        col = mix(col, dryEdge, rim * a * 0.58);

        // 4) 克制水渍圈、自然折痕与细微霉斑
        float s = fbm(q * 1.3 + vec2(Seed * 5.3, 11.0));
        float ring = 1.0 - smoothstep(0.0, 0.016, abs(s - 0.68));
        float pool = smoothstep(0.68, 0.78, s);
        col = mix(col, col * vec3(0.86, 0.73, 0.56), (pool * 0.14 + ring * 0.26) * a);
        float fx = abs(q.x - aspect * 0.5 + (noise(vec2(q.y * 5.0, 3.0)) - 0.5) * 0.012);
        float fy = abs(q.y - 0.5 + (noise(vec2(q.x * 5.0, 9.0)) - 0.5) * 0.012);
        float fold = max(exp(-fx * 280.0), exp(-fy * 280.0));
        col = mix(col, col * 1.18 + vec3(0.048, 0.040, 0.024), fold * 0.34 * a);
        float fox = smoothstep(0.84, 0.92, noise(q * 34.0 + vec2(Seed * 2.0, 5.0)));
        col = mix(col, vec3(0.34, 0.22, 0.11), fox * 0.22 * a);
    }

    if (Tear.w > 0.0) {
        // 撕掉一角：撕口沿给定方向参差不齐，边上露出浅色毛糙的纸芯
        float tearLen = length(Tear.xy);
        vec2 tearDir = tearLen > 1e-5 ? Tear.xy / tearLen : vec2(1.0, 0.0);
        float s = dot(q - vec2(aspect * 0.5, 0.5), tearDir) - Tear.z
                - (fbm(q * 5.0 + vec2(Seed * 2.7, 3.0)) - 0.5) * 0.12
                - (noise(q * 48.0 + vec2(Seed, 1.0)) - 0.5) * 0.025;
        float fiber = 1.0 - smoothstep(0.0, 0.012 + 0.010 * noise(q * 90.0 + vec2(Seed, 7.0)), -s);
        col = mix(col, vec3(0.80, 0.75, 0.66), fiber * 0.85 * Tear.w);
        paper *= 1.0 - smoothstep(-0.003, 0.003, s);
    }

    vec3 glow = vec3(0.0);
    if (Burn > 0.0) {
        float d = burnField(q, aspect) - Front;
        float flick = 0.86 + 0.14 * noise(q * 24.0 + vec2(Time * 0.8, -Time * 2.2));
        if (d < 0.0) {
            // 已烧穿：紧贴边缘的深琥珀红余晖，指数衰减干脆利落，绝不泛白粉
            glow = vec3(0.96, 0.51, 0.14) * exp(d * 88.0) * 0.34 * flick * paper * Smolder;
            paper = 0.0;
        } else {
            // 4 层分明燃烧带：前缘暗褐热烤 -> 明显漆黑碳化带 -> 脉动深橙红裂纹 -> 极窄炽白黄火核
            float scorch = 1.0 - smoothstep(0.045, 0.21, d);
            float charred = 1.0 - smoothstep(0.010, 0.082, d);
            float ember = 1.0 - smoothstep(0.0, 0.017, d);
            float core = 1.0 - smoothstep(0.0, 0.0082, d);
            float charTex = 0.74 + 0.26 * noise(q * 64.0 + vec2(Seed * 3.0, 2.0));

            col = mix(col, col * vec3(0.58, 0.38, 0.20) + vec3(0.032, 0.015, 0.004), scorch * 0.78);
            col = mix(col, vec3(0.020, 0.015, 0.012) * charTex, charred * 0.97);

            float crackNoise = noise(q * 54.0 + vec2(Seed * 4.7, -Time * 0.95));
            float cracks = smoothstep(0.55, 0.85, crackNoise)
                         * (1.0 - smoothstep(0.005, 0.048, d))
                         * smoothstep(0.001, 0.012, d);
            float crackPulse = 0.65 + 0.35 * sin(Time * 3.8 + crackNoise * 9.0);
            col += vec3(0.94, 0.48, 0.13) * cracks * 0.50 * crackPulse * flick * Smolder;

            vec3 fire = mix(vec3(0.98, 0.60, 0.23), vec3(1.0, 0.94, 0.68), core);
            col = mix(col, fire * (0.88 + 0.24 * flick), ember * Smolder);
        }
    }

    // 纸面弯折的明暗与哑光暖纸漫射高光（消除冷紫蓝塑料感，烧焦处无高光）
    float diffuse = vertexColor.r * 2.0;
    float spec = vertexColor.g * (1.0 - smoothstep(0.0, 0.55, Burn));
    col = col * diffuse + vec3(0.88, 0.81, 0.68) * spec * 0.28;
    // 吊灯：离灯越远越暗；整体亮度随闪烁变化
    vec2 dl = (local - Lamp.xy) * vec2(aspect, 1.0);
    float lamp = mix(1.0, 1.0 / (1.0 + dot(dl, dl) * Lamp.z), Lamp.w);
    col *= lamp * Exposure;

    float a = vertexColor.a;
    vec3 rgb = col * paper * a + glow * a;
    float alpha = paper * a;
    if (alpha < 0.002 && max(rgb.r, max(rgb.g, rgb.b)) < 0.002) {
        discard;
    }
    fragColor = vec4(rgb, alpha) * ColorModulator;
}
