#version 150

// Procedural 3D Orient Spun & Cast Brass BRDF shader.
// Coordinates are in GUI 3D space (+X right, +Y down, +Z up out of the desk toward the viewer).
uniform vec4 LampLight;   // (lampX, lampY, lampZ, filamentIntensity)
uniform vec4 ViewState;   // (cursorX, cursorY, warmth, hoverBoost)
uniform float Opacity;

in vec2 texCoord0;
in vec4 vertexColor;
in vec3 vWorldPos;
in vec3 vWorldNormal;
flat in int vMatType;
in float vCavityAo;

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
    float alpha = Opacity * vertexColor.a;
    if (alpha <= 0.002) {
        discard;
    }

    // Projected 3D hardware contact/cast shadow pass
    if (vMatType == 4) {
        float soft = clamp(texCoord0.y, 0.0, 1.0);
        fragColor = vec4(vec3(0.042, 0.025, 0.012), alpha * soft);
        return;
    }

    float filament = max(0.0, LampLight.w);
    float warmth = clamp(ViewState.z, 0.5, 1.4);
    float hover = ViewState.w;

    // Incandescent tungsten bulb core inside the tilted bell shade
    if (vMatType == 3) {
        vec3 n = normalize(vWorldNormal);
        float core = clamp(n.z * 0.5 + 0.5, 0.0, 1.0);
        vec3 ember = vec3(0.58, 0.23, 0.06);
        vec3 hot = vec3(1.00, 0.94, 0.78);
        vec3 bulb = mix(ember, hot, clamp(filament * (0.65 + 0.35 * core), 0.0, 1.0));
        bulb *= 0.55 + 0.85 * filament;
        fragColor = vec4(bulb, Opacity);
        return;
    }

    // Warm gilded/enamel inner lampshade reflector
    if (vMatType == 2) {
        vec3 n = normalize(vWorldNormal);
        float angle = texCoord0.x * 6.2831853;
        float lathe = noise(vec2(cos(angle) * 24.0 + sin(angle) * 24.0, texCoord0.y * 1.4));
        float glowFalloff = clamp(1.0 - texCoord0.y * 0.55, 0.18, 1.0);
        vec3 innerBrass = mix(vec3(0.36, 0.22, 0.09), vec3(1.00, 0.78, 0.38), glowFalloff);
        vec3 lit = innerBrass * (0.28 + 1.18 * filament * (0.55 + 0.45 * glowFalloff));
        lit += vec3(1.00, 0.86, 0.54) * pow(glowFalloff, 2.4) * 0.48 * filament;
        lit *= 0.95 + 0.10 * lathe;
        fragColor = vec4(lit, Opacity);
        return;
    }

    vec3 n = normalize(vWorldNormal);
    if (!gl_FrontFacing && vMatType == 0) {
        n = -n;
    }

    float polish = clamp(vertexColor.r, 0.15, 1.0);
    float patinaWeight = clamp(vertexColor.g, 0.0, 1.0);
    float brushGain = clamp(vertexColor.b, 0.0, 1.0);
    float ao = mix(0.28, 1.0, vCavityAo);

    // Fine lathe-spun / brushed micro-grooves perturb the normal subtly along the profile axis
    float uAngle = texCoord0.x * 6.2831853;
    vec2 ringCoord = (vMatType == 0)
            ? vec2(cos(uAngle) * 18.0 + sin(uAngle) * 18.0, texCoord0.y * 0.95)
            : vec2(texCoord0.x * 26.0, texCoord0.y * 120.0);
    float fineGroove = (noise(ringCoord * vec2(1.0, 2.8)) - 0.5) * 0.09 * brushGain;
    float tarnish = noise(ringCoord * 0.35 + vWorldPos.xy * 0.025) * 0.62
                  + noise(ringCoord * 1.4 + vWorldPos.xy * 0.09) * 0.38;

    vec3 upHint = abs(n.z) > 0.92 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 0.0, 1.0);
    vec3 tangent = normalize(cross(upHint, n));
    vec3 bitangent = cross(n, tangent);
    n = normalize(n + bitangent * fineGroove);

    // Subtle physical eye vector parallax toward cursor
    vec3 viewDir = normalize(vec3((ViewState.xy - vWorldPos.xy) * 0.00045, 1.0));

    // 1) Primary warm incandescent desk-lamp key light
    vec3 toLamp = LampLight.xyz - vWorldPos;
    float lampDist = length(toLamp);
    vec3 L1 = toLamp / max(lampDist, 1.0);
    float atten = 1.0 / (1.0 + pow(lampDist / 470.0, 1.85));
    if (vMatType == 0) {
        // The lamp body itself sits right beside/above the bulb and catches strong studio key + warm bounce
        atten = mix(0.72, 1.08, atten);
    }

    // 2) Overhead studio key light (creates the crisp spun-brass specular fan on the lamp dome & base)
    vec3 L2 = normalize(vec3(-0.48, -0.62, 0.62));
    // 3) Warm walnut-desk upward bounce on lower bevels & rolled lips
    vec3 L3 = normalize(vec3(0.24, 0.70, 0.67));

    float ndl1 = max(dot(n, L1), 0.0);
    float ndl2 = max(dot(n, L2), 0.0);
    float ndl3 = max(dot(n, L3), 0.0);

    // Anisotropic Ward-like brushed specular + sharp polished bevel specular
    vec3 H1 = normalize(L1 + viewDir);
    vec3 H2 = normalize(L2 + viewDir);
    float th1 = dot(tangent, H1);
    float bh1 = dot(bitangent, H1);
    float nh1 = max(dot(n, H1), 0.0);
    float th2 = dot(tangent, H2);
    float bh2 = dot(bitangent, H2);
    float nh2 = max(dot(n, H2), 0.0);

    float ax = mix(0.24, 0.13, polish);
    float ay = mix(0.54, 0.34, polish);
    float aniso1 = nh1 > 0.0 ? exp(-((th1 * th1) / (ax * ax) + (bh1 * bh1) / (ay * ay)) / max(nh1 * nh1, 0.08)) * nh1 : 0.0;
    float aniso2 = nh2 > 0.0 ? exp(-((th2 * th2) / (ax * ax) + (bh2 * bh2) / (ay * ay)) / max(nh2 * nh2, 0.08)) * nh2 : 0.0;

    float crisp1 = pow(nh1, mix(24.0, 76.0, polish));
    float crisp2 = pow(nh2, mix(28.0, 92.0, polish));
    float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 3.2);

    // Orient Antiqued Spun & Cast Brass metallic BRDF (deep umber-bronze shadows + blazing anisotropic gold highlights)
    vec3 deepPatina = vec3(0.072, 0.045, 0.016);
    vec3 midBrass = mix(vec3(0.365, 0.248, 0.105), vec3(0.745, 0.565, 0.268), tarnish * 0.60 + polish * 0.40);
    vec3 baseMetal = mix(midBrass, deepPatina, clamp(patinaWeight * (1.0 - tarnish * 0.42) + (1.0 - ao) * 0.72, 0.0, 0.92));

    // Self-shadow cast by the overhanging 3D bell shade onto the upper brass pedestal & base moat
    float shadeUmbra = 1.0;
    if (vMatType == 0 && vWorldPos.z < LampLight.z - 6.0) {
        float underDist = length(vWorldPos.xy - (LampLight.xy + vec2(-10.0, 14.0)));
        shadeUmbra = mix(0.36, 1.0, smoothstep(10.0, 56.0, underDist));
    }

    vec3 warmLampCol = vec3(1.10, 0.89, 0.60) * warmth;
    vec3 studioCol = vec3(0.98, 0.86, 0.66);
    vec3 coolSkyFill = vec3(0.14, 0.19, 0.28);

    float lampFactor = filament * atten * shadeUmbra;
    vec3 diffuse = baseMetal * (
            (vMatType == 0 ? 0.11 : 0.17) * ao
          + 0.68 * ndl1 * lampFactor * warmLampCol
          + (vMatType == 0 ? 0.54 * shadeUmbra : 0.52 * (0.48 + 0.52 * atten)) * ndl2 * studioCol
          + 0.28 * ndl3 * vec3(0.88, 0.60, 0.28) * (0.40 + 0.60 * lampFactor)
    );

    // Cool nocturnal carriage reflection in dark upward-away faces adds real metallic contrast
    diffuse += coolSkyFill * (0.045 * ao * clamp(-n.y * 0.5 + 0.5, 0.0, 1.0) * (1.0 - 0.45 * atten));

    vec3 specSatin = vec3(0.92, 0.71, 0.34);
    vec3 specGold = vec3(1.00, 0.86, 0.50);
    vec3 specHot = vec3(1.00, 0.97, 0.84);
    float studioSpecWeight = (vMatType == 0) ? (0.45 + 0.75 * shadeUmbra) : (0.52 + 0.55 * atten);
    float satinSheen = pow(nh2, 6.5) * 0.36 + pow(nh1, 6.0) * 0.28;

    vec3 specular = (
            specSatin * (satinSheen * studioSpecWeight)
          + specGold * (aniso1 * 0.92 * lampFactor + aniso2 * 1.05 * studioSpecWeight)
          + specHot * (crisp1 * 0.78 * lampFactor + crisp2 * 0.86 * studioSpecWeight)
    ) * (0.35 + 0.65 * polish) * ao;

    // Warm incandescent rim bounce on the rolled lampshade bead & brass bevels
    vec3 rimCol = vec3(0.98, 0.70, 0.32) * fresnel * (0.16 + 0.38 * lampFactor) * ao;

    vec3 color = diffuse + specular + rimCol;
    color += hover * vec3(0.15, 0.115, 0.055) * (0.45 + 0.55 * nh2);
    color *= 0.96 + 0.08 * noise(ringCoord * 4.5);

    fragColor = vec4(color, Opacity);
}

