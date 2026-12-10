#version 150

// Procedural 3D Relief & Articulated Mechanism PBR Shader for Dossier Artifacts.
// Material kinds (vMatKind): 0 = Matte/Paper, 1 = Brass/Gold, 2 = Blued Gunmetal/Steel, 3 = Crystal Glass/Liquid, 4 = Walnut Wood/Leather/Cork.
uniform sampler2D Sampler0;
uniform vec4 LampLight;   // (lampX, lampY, lampZ, filamentIntensity)
uniform vec4 ItemAnim;    // (timeSec, hover, alpha, warmth)
uniform vec4 BeamDir;     // (beamDirX, beamDirY, screenW, screenH)
uniform vec4 FluoGlow;    // (fluoR, fluoG, fluoB, fluoStrength - strictly 0 when lamp is ON)
uniform vec4 NightMoon;   // (moonPane, moonScatter, localMoonDirX, nightDark)
uniform int PassMode;
uniform int UseTex;

in vec2 texCoord0;
in vec4 vertexColor;
in vec3 vWorldPos;
in vec3 vWorldNormal;
in vec3 vLocalPos;
flat in int vMatKind;
in vec2 vPbr;

out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

void main() {
    vec4 tex = UseTex != 0 ? texture(Sampler0, texCoord0) : vec4(1.0);
    vec4 base = tex * vertexColor;
    float outAlpha = base.a * ItemAnim.z;
    if (outAlpha <= 0.01) {
        discard;
    }

    float fluoW = clamp(FluoGlow.w, 0.0, 1.25);

    // Pass 0: Soft warm sepia contact & penumbra shadow cast onto ivory card/ticket (suppressed when floating over glowing fluorescence)
    if (PassMode == 0) {
        float hover = ItemAnim.y;
        float shadowSuppress = 1.0 - clamp(fluoW, 0.0, 1.0) * 0.90;
        float shadowAlpha = (0.25 - 0.06 * hover) * shadowSuppress * ItemAnim.z * clamp(base.a, 0.0, 1.0);
        fragColor = vec4(0.095, 0.062, 0.032, shadowAlpha);
        return;
    }

    vec3 n = normalize(vWorldNormal);
    if (!gl_FrontFacing) {
        n = -n;
    }

    float timeSec = ItemAnim.x;
    float hover = ItemAnim.y;
    float warmth = ItemAnim.w;
    float metal = vPbr.x;
    float rough = clamp(vPbr.y, 0.06, 0.96);

    vec3 viewDir = vec3(0.0, 0.0, 1.0);
    vec3 toLamp = LampLight.xyz - vWorldPos;
    float lampDist = length(toLamp);
    vec3 L1 = toLamp / max(lampDist, 1.0);
    vec2 beamAxis = length(BeamDir.xy) > 0.01 ? normalize(BeamDir.xy) : vec2(0.84, 0.54);
    vec2 screenSz = max(BeamDir.zw, vec2(320.0, 200.0));
    float reachRadius = length(screenSz) * 0.96;
    vec2 d2 = vWorldPos.xy - LampLight.xy;
    float dist2D = length(d2);
    float cosBeam = dist2D > 0.5 ? dot(d2 / dist2D, beamAxis) : 1.0;
    float cone = pow(smoothstep(0.14, 0.92, cosBeam), 1.05);
    float normD = dist2D / reachRadius;
    float spotFalloff = (1.0 / (1.0 + normD * normD * 2.35)) * (1.0 - smoothstep(0.54, 1.02, normD));
    float diffusePool = pow(1.0 - smoothstep(0.0, 1.00, normD), 1.48) * (0.34 + 0.66 * smoothstep(0.02, 0.82, cosBeam));
    float atten = clamp(cone * spotFalloff * 0.48 + diffusePool * 0.40, 0.0, 0.86);
    float lampOn = smoothstep(0.0, 0.88, max(0.0, LampLight.w));
    float lampPower = max(0.0, LampLight.w) * (0.50 + 0.62 * atten);
    float studioKey = mix(mix(0.64, 0.78, clamp(fluoW, 0.0, 1.0)), 1.0, lampOn);

    // Secondary crisp studio key from upper-left so fine bevels always read razor-sharp
    vec3 L2 = normalize(vec3(-0.46, -0.58, 0.67));
    vec3 L3 = normalize(vec3(0.35, 0.62, 0.70));

    float ndl1 = max(dot(n, L1), 0.0);
    float ndl2 = max(dot(n, L2), 0.0) * studioKey;
    float ndl3 = max(dot(n, L3), 0.0) * studioKey;

    vec3 H1 = normalize(L1 + viewDir);
    vec3 H2 = normalize(L2 + viewDir);
    float nh1 = max(dot(n, H1), 0.0);
    float nh2 = max(dot(n, H2), 0.0);
    float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 2.8);

    vec3 rawAlbedo = base.rgb;
    float lum = dot(rawAlbedo, vec3(0.299, 0.587, 0.114));
    // Ambient reflection floor for dark outlines / black gunmetal so dark weapons & thin leads stay crisp instead of dead black
    float lowLumBoost = 1.0 - smoothstep(0.02, 0.26, lum);
    vec3 albedo = rawAlbedo + vec3(0.105, 0.108, 0.116) * lowLumBoost;

    float shininess = mix(14.0, 96.0, 1.0 - rough);
    float spec1 = pow(nh1, shininess);
    float spec2 = pow(nh2, shininess * 1.15) * studioKey;

    vec3 warmLight = vec3(1.08, 0.94, 0.74) * warmth;
    vec3 color;

    if (vMatKind == 1) {
        // Orient Brass / 24K Gold (Keys, Pocket Watch case, Brass badges, Coins)
        float brush = (noise(vLocalPos.xy * vec2(18.0, 4.5)) - 0.5) * 0.08;
        float shadowK = mix(0.42, 0.68, lowLumBoost);
        vec3 brassF0 = mix(albedo * vec3(1.16, 1.00, 0.72), vec3(1.00, 0.85, 0.44), 0.55);
        vec3 darkBronze = albedo * vec3(shadowK, shadowK * 0.74, shadowK * 0.38);
        float lit = 0.28 * studioKey + 0.58 * ndl1 * lampPower + 0.48 * ndl2 + 0.18 * ndl3;
        color = mix(darkBronze, brassF0, clamp(lit * 0.82 + brush, 0.0, 1.0));
        color += vec3(1.00, 0.92, 0.64) * (spec1 * 0.78 * lampPower + spec2 * 0.84);
        color += vec3(0.98, 0.76, 0.36) * fresnel * 0.28 * studioKey;
    } else if (vMatKind == 2) {
        // Blued Gunmetal & Oiled Forged Steel (Revolver barrel/cylinder, Knives, Lockpicks, Crowbars)
        float grain = (noise(vLocalPos.xy * vec2(26.0, 6.0)) - 0.5) * 0.05;
        float shadowK = mix(0.46, 0.72, lowLumBoost);
        vec3 coldShadow = albedo * vec3(shadowK, shadowK * 1.07, shadowK * 1.22);
        vec3 litSteel = mix(albedo * 1.22, vec3(0.86, 0.89, 0.94), 0.34);
        float lit = 0.30 * studioKey + 0.56 * ndl1 * lampPower + 0.50 * ndl2 + 0.18 * ndl3;
        color = mix(coldShadow, litSteel, clamp(lit * 0.80 + grain, 0.0, 1.0));
        // Oiled steel carries both a warm lamp glint and a cool blue-white specular edge
        color += warmLight * (spec1 * 0.70 * lampPower) + vec3(0.92, 0.96, 1.00) * (spec2 * 0.78);
        color += vec3(0.64, 0.73, 0.88) * fresnel * 0.28 * studioKey;
    } else if (vMatKind == 3) {
        // Bevelled Apothecary Crystal Glass & Animated Internal Liquid/Powder
        float liquidWave = sin(vLocalPos.x * 5.2 + timeSec * 2.1) * 0.06;
        float bubble1 = smoothstep(0.84, 0.95, noise(vLocalPos.xy * 7.5 + vec2(0.0, timeSec * 0.85)));
        float bubble2 = smoothstep(0.87, 0.96, noise(vLocalPos.xy * 13.0 + vec2(3.7, timeSec * 1.25)));
        float lit = 0.48 * studioKey + 0.42 * ndl1 * lampPower + 0.36 * ndl2;
        color = albedo * lit;
        color += vec3(0.88, 0.94, 1.00) * (bubble1 * 0.16 + bubble2 * 0.14 + liquidWave * 0.15) * studioKey;
        // Sharp curved glass highlight ribbon + rim refraction
        float streak = pow(max(dot(n, normalize(vec3(-0.55, -0.45, 0.70))), 0.0), 42.0) * studioKey;
        color += vec3(1.00, 0.98, 0.93) * (streak * 0.78 + spec1 * 0.52 * lampPower);
        color += vec3(0.86, 0.93, 0.98) * fresnel * 0.38 * studioKey;
    } else if (vMatKind == 4) {
        // Polished Walnut Grip / Cork Stopper / Saddle Leather
        float grain = (noise(vLocalPos.xy * vec2(5.0, 22.0)) - 0.5) * 0.07;
        float lit = 0.42 * studioKey + 0.50 * ndl1 * lampPower + 0.34 * ndl2 + 0.14 * ndl3;
        color = albedo * clamp(lit + grain * studioKey, 0.22 * studioKey, 1.25);
        color += warmLight * (spec1 * 0.20 * lampPower + spec2 * 0.18);
    } else {
        // Tactile Satin Relief (Ivory dial face, Paper letters, Cloth, Medical leads)
        float lit = 0.50 * studioKey + 0.44 * ndl1 * lampPower + 0.30 * ndl2 + 0.12 * ndl3;
        color = albedo * mix(studioKey, lit, 0.76);
        color += warmLight * (spec1 * 0.16 * lampPower + spec2 * 0.14) * (0.28 + 0.72 * max(metal, lowLumBoost * 0.5));
    }

    // Subtle warm desk-lamp colour temperature modulation (shifts to cool moonlit silver when lamp is off)
    vec3 offTemp = mix(vec3(0.72, 0.82, 0.98), vec3(0.86, 0.93, 1.04), clamp(fluoW, 0.0, 1.0));
    vec3 ambTemp = mix(offTemp, vec3(0.92, 0.91, 0.92), lampOn);
    color *= mix(ambTemp, vec3(1.06, 1.01, 0.94), atten * lampOn);

    // 3D directional window-light glint across beveled item facets as exterior train light sweeps right-to-left
    if (NightMoon.w > 0.001) {
        float mPane = clamp(NightMoon.x, 0.0, 1.15);
        float mScat = clamp(NightMoon.y, 0.0, 1.0);
        float mDark = clamp(NightMoon.w, 0.0, 1.0);
        float moonEnergy = (0.24 * mScat + 0.88 * mPane) * mDark;
        vec3 Lmoon = normalize(vec3(NightMoon.z, -0.56, 0.64));
        float ndlMoon = max(dot(n, Lmoon), 0.0);
        float nhMoon = max(dot(n, normalize(Lmoon + viewDir)), 0.0);
        float specMoon = pow(nhMoon, shininess);
        color *= mix(1.0, 0.82 + 0.34 * clamp(mPane + 0.35 * mScat, 0.0, 1.1), mDark);
        color += albedo * ndlMoon * 0.22 * vec3(0.82, 0.92, 1.12) * moonEnergy;
        color += vec3(0.80, 0.90, 1.08) * specMoon * (0.22 + 0.36 * max(metal, lowLumBoost * 0.4)) * moonEnergy;
    }

    // Subtle 3D beveled fluorescent rim catchlight (active ONLY when lamp is OFF)
    if (fluoW > 0.001) {
        float bevelEdge = clamp(1.0 - abs(n.z), 0.0, 1.0);
        float rim = clamp(fresnel * 1.06 + pow(bevelEdge, 1.32) * 0.60, 0.0, 1.25);
        vec3 fluoCol = FluoGlow.rgb;
        color += fluoCol * (0.03 + 0.24 * rim) * fluoW;
        color += mix(fluoCol, vec3(1.0), 0.45) * pow(rim, 2.6) * 0.09 * fluoW;
    }

    color += hover * mix(vec3(0.06, 0.09, 0.14), vec3(0.08, 0.065, 0.035), lampOn) * (0.4 + 0.6 * nh2);

    fragColor = vec4(color, outAlpha);
}
