#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 InverseViewProjection;
uniform vec3 EyeOffset;
uniform vec2 Strength;
// x: seconds scaled by the effect option (0 freezes everything), y: width / height
uniform vec2 Clock;
in vec2 uv;
out vec4 fragColor;

// Reconstruct a point relative to the player's eyes, even with view bob or a clipped camera.
vec3 relativePoint(vec2 p, float z) {
    vec4 v = InverseViewProjection * vec4(vec3(p, z) * 2.0 - 1.0, 1.0);
    return v.xyz / max(v.w, 0.00001) + EyeOffset;
}

const vec2 taps[12] = vec2[](
    vec2(.32,.12),vec2(-.12,.32),vec2(-.32,-.12),vec2(.12,-.32),
    vec2(.81,.06),vec2(.48,.65),vec2(-.06,.81),vec2(-.65,.48),
    vec2(-.81,-.06),vec2(-.48,-.65),vec2(.06,-.81),vec2(.65,-.48));

float hash21(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
               mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x), f.y);
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += amp * vnoise(p);
        p = p * 2.03 + vec2(17.3, 9.1);
        amp *= 0.5;
    }
    return sum;
}

void main() {
    vec4 src = texture(Sampler0, uv);
    float z = texture(Sampler1, uv).r;
    vec3 point = relativePoint(uv, z);
    vec2 size = vec2(textureSize(Sampler0, 0));
    vec2 unit = max(1.0, size.y / 720.0) / size;
    float distanceXZ = length(point.xz);
    float subject = (1.0 - smoothstep(.56, .74, distanceXZ))
        * smoothstep(-1.63,-1.55,point.y) * (1.0 - smoothstep(.38,.62,point.y));
    vec2 d = (uv-.5) * vec2(1.6,1.35);
    float shade = smoothstep(.18,1.0,dot(d,d));
    vec3 scene = src.rgb;
    if (subject > .001) {
        // Keep the model's own contrast: a gentle S-curve and a much lighter warm lift than a flat wash.
        float light = dot(src.rgb, vec3(.25,.65,.10));
        vec3 graded = src.rgb * vec3(1.05, 1.02, .97);
        graded = mix(graded, graded * graded * (3.0 - 2.0 * graded), .30);
        graded += (1.0 - graded) * vec3(.07, .055, .038) * (1.0 - light);
        // Silhouette rim: cool from the dark room on the left, warm from the ticket lamp on the right.
        vec3 rim = vec3(0.0);
        for (int i = 0; i < 8; i++) {
            vec2 p = uv + taps[i] * unit * 7.0;
            float edge = smoothstep(.12,.45,length(relativePoint(p,texture(Sampler1,p).r)-point));
            rim += edge * (vec3(.012,.026,.048) + max(taps[i].x, 0.0) * vec3(.115,.066,.026)
                + max(-taps[i].x, 0.0) * vec3(.012,.028,.060));
        }
        graded += rim;
        // Settle the feet into the floor so the figure does not float over the background.
        graded *= 1.0 - .24 * smoothstep(-1.05, -1.62, point.y);
        scene = mix(scene, graded, subject);
    } else {
        float blur = smoothstep(.45, 3.2, distanceXZ) * Strength.y;
        vec3 sum = src.rgb * 1.5;
        float weight = 1.5;
        if (blur > .02) {
            for (int i = 0; i < 12; i++) {
                vec2 p = clamp(uv + taps[i] * unit * (5.0 * blur), vec2(0), vec2(1));
                // Reject foreground samples to avoid smearing skin colours into the sky.
                float keep = smoothstep(.56,.78,length(relativePoint(p,texture(Sampler1,p).r).xz));
                sum += texture(Sampler0,p).rgb * keep;
                weight += keep;
            }
        }
        scene = sum / weight;
    }

    vec3 night = mix(vec3(.048,.078,.178), vec3(.054,.050,.140), uv.y);
    vec3 background = mix(scene, night, .22 + .35 * shade) * vec3(.90,.94,1.0);
    if (subject < .999) {
        vec2 p = vec2(uv.x * Clock.y, uv.y);
        float t = Clock.x;
        // Slow nebula ribbons drifting across the upper half.
        float n1 = fbm(p * 1.7 + vec2(t * .010, -t * .006));
        float n2 = fbm(p * 2.6 + vec2(-t * .008, t * .012) + 7.3);
        float ribbon = smoothstep(.46, .82, n1) * smoothstep(.25, .9, uv.y + .15 * n2);
        vec3 nebula = mix(vec3(.10,.26,.62), vec3(.55,.26,.66), n2) * ribbon * .20;
        // Warm light leaking from the ticket side, breathing very slowly.
        vec2 g = (uv - vec2(.70,.46)) * vec2(Clock.y * .6, 1.35);
        vec3 leak = vec3(1.0,.64,.30) * exp(-dot(g, g) * 5.5) * .11 * (.92 + .08 * sin(t * .7));
        // Soft moonlight shafts fanning from the upper right corner.
        vec2 r = (uv - vec2(1.08, 1.18)) * vec2(Clock.y, 1.0);
        float shafts = smoothstep(.45, 1.0, vnoise(vec2(atan(r.y, r.x) * 9.0, t * .12))) * exp(-length(r) * 1.35);
        vec3 moon = vec3(.62,.72,1.0) * shafts * .085;
        background += nebula + leak + moon;
        background *= 1.0 - .22 * shade;
    }
    vec3 result = mix(background,scene,subject);
    fragColor = vec4(mix(src.rgb,result,Strength.x),src.a);
}
