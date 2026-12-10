#version 150

// Procedural 3D Orient Spun & Cast Brass BRDF shader.
// Coordinates are in GUI 3D space (+X right, +Y down, +Z up out of the desk toward the viewer).
uniform vec4 LampLight;   // (lampX, lampY, lampZ, filamentIntensity)
uniform vec4 ViewState;   // (cursorX, cursorY, warmth, hoverBoost)
uniform float Opacity;
uniform vec4 NightMoon;   // (moonPane, moonScatter, domShear, nightDark)

in vec2 texCoord0;
in vec4 vertexColor;
in vec3 vWorldPos;
in vec3 vWorldNormal;
in vec3 vLocalPos;
in vec3 vLocalNormal;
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

float fbm3(vec2 p) {
    float v = 0.0;
    v += 0.54 * noise(p);
    v += 0.30 * noise(p * 2.13 + vec2(17.3, 9.1));
    v += 0.16 * noise(p * 4.47 + vec2(3.7, 28.4));
    return v;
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
    float lampOn = smoothstep(0.0, 0.88, filament);
    float warmth = clamp(ViewState.z, 0.5, 1.4);
    float hover = ViewState.w;

    // Incandescent tungsten bulb core inside the tilted bell shade (cools to dark smoked glass when lamp is off)
    if (vMatType == 3) {
        vec3 n = normalize(vWorldNormal);
        float core = clamp(n.z * 0.5 + 0.5, 0.0, 1.0);
        vec3 coldGlass = vec3(0.062, 0.076, 0.114) + vec3(0.088, 0.120, 0.192) * pow(core, 3.1);
        if (NightMoon.w > 0.001) {
            vec3 Lmoon = normalize(vec3(NightMoon.z * 0.65, -0.56, 0.62));
            float moonGlint = pow(max(dot(n, Lmoon), 0.0), 4.5) * (0.25 * NightMoon.y + 0.95 * clamp(NightMoon.x, 0.0, 1.15)) * NightMoon.w;
            coldGlass += vec3(0.12, 0.17, 0.28) * moonGlint;
        }
        vec3 ember = vec3(0.58, 0.23, 0.06);
        vec3 hot = vec3(1.00, 0.94, 0.78);
        vec3 litBulb = mix(ember, hot, clamp(filament * (0.65 + 0.35 * core), 0.0, 1.0)) * (0.55 + 0.85 * filament);
        vec3 bulb = mix(coldGlass, litBulb, smoothstep(0.0, 0.36, filament));
        fragColor = vec4(bulb, Opacity);
        return;
    }

    // Warm gilded/enamel inner lampshade reflector (dark unlit brass cavity when lamp is off)
    if (vMatType == 2) {
        float angle = texCoord0.x * 6.2831853;
        float lathe = noise(vec2(cos(angle) * 24.0 + sin(angle) * 24.0, texCoord0.y * 1.4));
        float glowFalloff = clamp(1.0 - texCoord0.y * 0.55, 0.18, 1.0);
        vec3 innerBrass = mix(vec3(0.36, 0.22, 0.09), vec3(1.00, 0.78, 0.38), glowFalloff);
        vec3 darkCavity = vec3(0.030, 0.034, 0.050) * (0.48 + 0.52 * glowFalloff);
        vec3 warmCavity = innerBrass * (0.28 + 1.18 * filament * (0.55 + 0.45 * glowFalloff))
                        + vec3(1.00, 0.86, 0.54) * pow(glowFalloff, 2.4) * 0.48 * filament;
        vec3 lit = mix(darkCavity, warmCavity, smoothstep(0.0, 0.40, filament));
        lit *= 0.95 + 0.10 * lathe;
        fragColor = vec4(lit, Opacity);
        return;
    }

    vec3 n = normalize(vWorldNormal);
    if (!gl_FrontFacing && vMatType == 0) {
        n = -n;
    }

    float polish = clamp(vertexColor.r, 0.12, 1.0);
    float patinaWeight = clamp(vertexColor.g, 0.0, 1.0);
    float brushGain = clamp(vertexColor.b, 0.0, 1.0);
    float ao = mix(0.22, 1.0, vCavityAo);
    bool weatheredClamp = (vMatType == 5 || vMatType == 6);
    bool clampJaw = (vMatType == 5);

    // Mesh-local surface coordinates anchored strictly to 3D VBO Position (vLocalPos) so brushed grain,
    // micro-pitting, and edge rust translate, tilt & foreshorten rigidly with the clamp jaw as it opens/closes!
    vec2 partSeed = (vMatType == 6) ? vec2(41.7, 23.3) : vec2(0.0, 0.0);
    vec2 lp = vec2(vLocalPos.x * 96.0 + vLocalPos.z * 0.65,
                   vLocalPos.y * 48.0 + vLocalPos.z * 0.95) + partSeed;
    vec2 castLocal = vec2(vLocalPos.x * 24.0 + vLocalPos.z * 0.5, vLocalPos.y * 24.0 + vLocalPos.z * 0.5);

    // Fine lathe-spun / cold-rolled micro-grooves & sand-cast pitting in mesh-local space
    float uAngle = texCoord0.x * 6.2831853;
    vec2 ringCoord = (vMatType == 0)
            ? vec2(cos(uAngle) * 18.0 + sin(uAngle) * 18.0, texCoord0.y * 0.95)
            : (weatheredClamp
                    ? vec2(lp.x * 0.78, lp.y * 3.90)
                    : vec2(castLocal.x + texCoord0.x * 14.0, castLocal.y * 2.4 + texCoord0.y * 42.0));
    float fineGroove = (noise(ringCoord * vec2(1.0, 2.8)) - 0.5) * (weatheredClamp ? 0.13 : 0.095) * brushGain;
    vec2 tarnishAnchor = weatheredClamp ? lp : ((vMatType == 1) ? castLocal : vWorldPos.xy);
    float tarnish = noise(ringCoord * 0.35 + tarnishAnchor * 0.045) * 0.58
                  + noise(ringCoord * 1.45 + tarnishAnchor * 0.18) * 0.42;

    // Subtle localized partial-edge ferric-red rust traces for the articulated clamp jaw (vMatType == 5)
    float rustPatch = 0.0;
    float rustCore = 0.0;
    float pitBumpX = 0.0;
    float pitBumpY = 0.0;
    float edgeWear = 0.0;
    if (weatheredClamp) {
        vec2 p = vLocalPos.xy;
        vec3 ln = normalize(vLocalNormal);
        float localSlope = length(ln.xy);
        float scratchLine = smoothstep(0.72, 0.96, noise(vec2(lp.x * 0.30, lp.y * 5.8)));
        float microFlake = noise(lp * 2.45 + vec2(19.4, 3.8)) * 0.56
                         + noise(lp * 5.20 + vec2(8.1, 27.6)) * 0.44;

        if (clampJaw) {
            // Strictly 3D bevel & curved-lip partial-edge traces (rimSlope excludes all flat front faces so end-caps
            // never turn into solid red blocks); center, apron, channel, rivets & >88% of edges stay clean metal.
            float rimSlope = smoothstep(0.36, 0.68, localSlope);
            float rightCornerEdge = rimSlope * max(
                    smoothstep(0.445, 0.475, p.x) * smoothstep(0.115, 0.175, p.y),
                    smoothstep(0.320, 0.445, p.x) * smoothstep(0.220, 0.258, p.y)
            );
            float leftLipTrace = rimSlope * smoothstep(0.218, 0.256, p.y)
                    * clamp(1.0 - abs(p.x + 0.275) / 0.082, 0.0, 1.0);
            float fanBevelTrace = rimSlope
                    * exp(-pow((p.x - 0.176) / 0.046, 2.0) - pow((p.y + 0.225) / 0.076, 2.0));

            float edgeZone = clamp(max(rightCornerEdge, max(leftLipTrace * 0.90, fanBevelTrace * 0.88)), 0.0, 1.0);
            if (edgeZone > 0.004) {
                float grainCoarse = noise(lp * 0.95 + vec2(5.2, 11.7));
                float speckGate = smoothstep(0.30, 0.76, grainCoarse * 0.52 + microFlake * 0.48);
                float rustField = edgeZone * (0.24 + 0.86 * speckGate);
                rustPatch = smoothstep(0.36, 0.68, rustField);
                rustCore = smoothstep(0.56, 0.84, rustField) * smoothstep(0.48, 0.82, microFlake);
            }
        }

        // Exposed high-AO convex ridges, bevels, fan flutes & scratched edges get rubbed down to bright worn steel-brass
        float bevelBoost = clamp(1.0 - abs(ln.z) * 0.42 + abs(ln.y) * 0.48 + abs(ln.x) * 0.30, 0.0, 1.0);
        float ridge = smoothstep(0.68, 0.96, vCavityAo) * bevelBoost;
        edgeWear = clamp((ridge * 0.76 + scratchLine * 0.48 * polish) * (1.0 - rustPatch * 0.92), 0.0, 1.0);

        float metalPit = (noise(lp * 3.1) - 0.5) * 0.14;
        float p0 = microFlake * rustPatch + metalPit;
        float px = (noise((lp + vec2(0.50, 0.0)) * 2.45 + vec2(19.4, 3.8)) * 0.56
                  + noise((lp + vec2(0.50, 0.0)) * 5.20 + vec2(8.1, 27.6)) * 0.44) * rustPatch;
        float py = (noise((lp + vec2(0.0, 0.50)) * 2.45 + vec2(19.4, 3.8)) * 0.56
                  + noise((lp + vec2(0.0, 0.50)) * 5.20 + vec2(8.1, 27.6)) * 0.44) * rustPatch;
        pitBumpX = (p0 - px) * 0.52;
        pitBumpY = (p0 - py) * 0.52;
    }

    vec3 tangent;
    vec3 bitangent;
    if (weatheredClamp) {
        // Continuous rotateX-safe local +X brushing frame (avoids 90-deg tangent flip when cos(jawAngle) crosses 0.92)
        bitangent = normalize(cross(n, vec3(1.0, 0.0, 0.0)));
        tangent = cross(bitangent, n);
    } else {
        vec3 upHint = abs(n.z) > 0.92 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 0.0, 1.0);
        tangent = normalize(cross(upHint, n));
        bitangent = cross(n, tangent);
    }
    n = normalize(n + bitangent * (fineGroove + pitBumpY) + tangent * pitBumpX);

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

    // Orient Antiqued Spun & Cast Brass / Weathered Rusted Iron-Bronze metallic BRDF
    vec3 deepPatina = vec3(0.068, 0.044, 0.020);
    vec3 midBrass = mix(vec3(0.355, 0.242, 0.105), vec3(0.735, 0.558, 0.268), tarnish * 0.58 + polish * 0.42);
    vec3 baseMetal = mix(midBrass, deepPatina, clamp(patinaWeight * (1.0 - tarnish * 0.42) + (1.0 - ao) * 0.72, 0.0, 0.92));

    float specMask = 1.0;
    if (weatheredClamp) {
        // Authentic cold-rolled brushed antique steel-iron with subtle aged brass oil-tarnish + delicate edge-only ferric red rust
        float brushStreak = noise(lp * vec2(0.38, 5.4)) * 0.60 + noise(lp * vec2(1.25, 11.5)) * 0.40;
        float mottling = noise(lp * 0.24 + vec2(7.4, 3.1));
        vec3 darkCreviceSteel = vec3(0.095, 0.098, 0.104);
        vec3 coldAgedSteel = mix(vec3(0.275, 0.282, 0.288), vec3(0.525, 0.515, 0.485), brushStreak * 0.68 + polish * 0.32);
        vec3 antiqueBrassTint = mix(vec3(0.30, 0.24, 0.16), vec3(0.54, 0.45, 0.31), brushStreak);
        vec3 bodyMetal = mix(coldAgedSteel, antiqueBrassTint, 0.28 + 0.20 * mottling);
        vec3 rubbedBrightEdge = vec3(0.80, 0.76, 0.67);

        vec3 agedMetal = mix(bodyMetal, darkCreviceSteel,
                clamp(patinaWeight * 0.44 + (1.0 - ao) * 0.82 - brushStreak * 0.14, 0.0, 0.88));
        agedMetal = mix(agedMetal, rubbedBrightEdge, edgeWear * 0.72);

        // Delicate partial-edge crimson-ferric oxide traces: oxblood edge stain -> deep ferric red oxide -> pinpoint red rust fleck
        vec3 rustHaloCol = vec3(0.26, 0.092, 0.056);
        vec3 rustCrustCol = vec3(0.54, 0.148, 0.076);
        vec3 rustFlakeCol = vec3(0.70, 0.205, 0.096);
        vec3 rustCol = mix(rustHaloCol, rustCrustCol, smoothstep(0.08, 0.65, rustPatch));
        rustCol = mix(rustCol, rustFlakeCol, rustCore * 0.84);

        baseMetal = mix(agedMetal, rustCol, clamp(rustPatch * 0.84, 0.0, 0.84));
        // Strong metallic glint on exposed brushed steel/bevels; matte oxide suppression inside tiny edge rust traces
        specMask = clamp((0.78 + 0.78 * edgeWear + 0.38 * brushStreak) * (1.0 - 0.90 * rustPatch), 0.03, 1.50);
    }

    // Self-shadow cast by the overhanging 3D bell shade onto the upper brass pedestal & base moat
    float shadeUmbra = 1.0;
    if (vMatType == 0 && vWorldPos.z < LampLight.z - 6.0) {
        float underDist = length(vWorldPos.xy - (LampLight.xy + vec2(-10.0, 14.0)));
        shadeUmbra = mix(0.36, 1.0, smoothstep(10.0, 56.0, underDist));
    }

    vec3 warmLampCol = vec3(1.10, 0.89, 0.60) * warmth;
    vec3 studioCol = mix(vec3(0.28, 0.38, 0.58), vec3(0.98, 0.86, 0.66), lampOn);
    vec3 ceilingCol = mix(vec3(0.26, 0.36, 0.56), vec3(0.94, 0.90, 0.82), lampOn);
    vec3 bounceCol = mix(vec3(0.065, 0.095, 0.165), vec3(0.88, 0.60, 0.28), lampOn);
    vec3 coolSkyFill = vec3(0.22, 0.29, 0.42);

    // Overhead carriage ceiling key light so top-right clamp front plates, ribs & rivets catch crisp 3D metallic relief
    vec3 L4 = normalize(vec3(-0.24, -0.52, 0.82));
    float ndl4 = weatheredClamp ? max(dot(n, L4), 0.0) : 0.0;
    vec3 H4 = normalize(L4 + viewDir);
    float th4 = dot(tangent, H4);
    float bh4 = dot(bitangent, H4);
    float nh4 = max(dot(n, H4), 0.0);
    float aniso4 = (weatheredClamp && nh4 > 0.0)
            ? exp(-((th4 * th4) / (0.14 * 0.14) + (bh4 * bh4) / (0.46 * 0.46)) / max(nh4 * nh4, 0.08)) * nh4
            : 0.0;
    float crisp4 = weatheredClamp ? pow(nh4, mix(24.0, 70.0, polish)) : 0.0;

    float lampFactor = filament * atten * shadeUmbra;
    float baseAmb = mix(0.085, (vMatType == 0 ? 0.11 : (weatheredClamp ? 0.18 : 0.16)), lampOn);
    vec3 diffuse = baseMetal * (
            baseAmb * ao
          + (weatheredClamp ? 0.78 : 0.68) * ndl1 * lampFactor * warmLampCol
          + (vMatType == 0 ? 0.54 * shadeUmbra : 0.50 * (0.48 + 0.52 * atten)) * ndl2 * studioCol
          + (weatheredClamp ? 0.60 : 0.0) * ndl4 * ceilingCol * ao
          + 0.26 * ndl3 * bounceCol * (0.40 + 0.60 * lampFactor)
    );

    // Cool nocturnal carriage reflection in upward-facing metallic facets adds crisp steel-vs-rust separation
    diffuse += coolSkyFill * ((weatheredClamp ? 0.11 : 0.045) * mix(1.45, 1.0, lampOn) * ao * (1.0 - rustPatch * 0.90)
            * clamp(-n.y * 0.5 + 0.5, 0.0, 1.0) * (1.0 - 0.25 * atten * lampOn));

    vec3 specSatin = mix(vec3(0.40, 0.50, 0.70), weatheredClamp ? vec3(0.82, 0.77, 0.66) : vec3(0.92, 0.71, 0.34), lampOn);
    vec3 specGold = mix(vec3(0.52, 0.64, 0.86), weatheredClamp ? vec3(0.95, 0.90, 0.78) : vec3(1.00, 0.86, 0.50), lampOn);
    vec3 specHot = mix(vec3(0.68, 0.78, 0.96), vec3(1.00, 0.97, 0.88), lampOn);
    float studioSpecScale = mix(0.36, 1.0, lampOn);
    float studioSpecWeight = ((vMatType == 0) ? (0.45 + 0.75 * shadeUmbra) : (0.52 + 0.55 * atten)) * studioSpecScale;
    // Tighter exponent on weathered clamp kills broad plastic sheen while keeping razor-sharp metallic bevel glints
    float satinSheen = weatheredClamp
            ? (pow(nh2, 16.0) * 0.16 + pow(nh1, 14.0) * 0.14 + pow(nh4, 18.0) * 0.22)
            : (pow(nh2, 6.5) * 0.36 + pow(nh1, 6.0) * 0.28);

    vec3 specular = (
            specSatin * (satinSheen * studioSpecWeight)
          + specGold * (aniso1 * (weatheredClamp ? 1.15 : 0.92) * lampFactor
                      + aniso2 * (weatheredClamp ? 1.25 : 1.05) * studioSpecWeight
                      + aniso4 * 1.10 * studioSpecScale)
          + specHot * (crisp1 * (weatheredClamp ? 0.95 : 0.78) * lampFactor
                     + crisp2 * (weatheredClamp ? 1.05 : 0.86) * studioSpecWeight
                     + crisp4 * 0.92 * studioSpecScale)
    ) * (0.35 + 0.65 * polish) * ao * specMask;

    // Warm incandescent rim bounce when lit; cool moonlit carriage contour rim when turned off
    vec3 rimTint = mix(vec3(0.24, 0.36, 0.58), vec3(0.96, 0.68, 0.32), lampOn);
    vec3 rimCol = rimTint * fresnel * (mix(0.10, 0.14, lampOn) + 0.36 * lampFactor) * ao * (1.0 - rustPatch * 0.82);

    // 3D directional response as exterior train-window light sweeps right-to-left over 3D metal hardware & lamp
    if (NightMoon.w > 0.001) {
        float mPane = clamp(NightMoon.x, 0.0, 1.15);
        float mScat = clamp(NightMoon.y, 0.0, 1.0);
        float mDark = clamp(NightMoon.w, 0.0, 1.0);
        float moonEnergy = (0.26 * mScat + 0.92 * mPane) * mDark;
        vec3 Lmoon = normalize(vec3(NightMoon.z * 0.65, -0.56, 0.62));
        float ndlMoon = max(dot(n, Lmoon), 0.0);
        float nhMoon = max(dot(n, normalize(Lmoon + viewDir)), 0.0);
        diffuse += baseMetal * (ndlMoon * (weatheredClamp ? 0.60 : 0.50) * vec3(0.76, 0.90, 1.18) * moonEnergy * ao);
        float moonSatin = pow(nhMoon, weatheredClamp ? 20.0 : 12.0);
        float moonCrisp = pow(nhMoon, mix(26.0, 82.0, polish));
        specular += (vec3(0.56, 0.70, 0.94) * moonSatin * 0.44 + vec3(0.80, 0.89, 1.05) * moonCrisp * 0.58)
                * moonEnergy * (0.35 + 0.65 * polish) * ao * specMask;
        rimCol += vec3(0.40, 0.56, 0.86) * fresnel * 0.22 * moonEnergy * ao * (1.0 - rustPatch * 0.82);
    }

    vec3 color = diffuse + specular + rimCol;
    vec3 hoverTint = mix(vec3(0.14, 0.20, 0.32), vec3(0.14, 0.105, 0.052), lampOn);
    color += hover * hoverTint * (0.45 + 0.55 * nh2) * (1.0 - rustCore * 0.55);
    color *= weatheredClamp
            ? (0.93 + 0.13 * noise(lp * 1.85))
            : (0.95 + 0.09 * noise(ringCoord * 3.8));

    fragColor = vec4(color, Opacity);
}

