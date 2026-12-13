#version 150

// Analytic PBR surfaces for Midnight Sleeper Conductor Confidential Dossier.
// Signed distances are in GUI units; negative distances lie inside the solid.
uniform int Shape;
uniform int Variant;
uniform vec4 Bounds;
uniform vec4 Scene;      // (screenW, screenH, lightStrength, hoverBoost / foldRatio on Shape 20)
uniform vec4 LampState;  // (lampX, lampY, filamentIntensity, warmth)
uniform vec4 BeamDir;    // (beamDirX, beamDirY, baseDesignX, baseDesignY)
uniform vec4 NightWindow;// (nightDarkness, cyclePhase, bogieVerticalSway, lampPitch)

in vec2 texCoord0;
in vec2 deskPosition;
in vec4 vertexColor;

out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 t = fract(p);
    t = t * t * (3.0 - 2.0 * t);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), t.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), t.x), t.y);
}

float box(vec2 p, vec2 halfSize, float r) {
    vec2 q = abs(p) - halfSize + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float aa(float d) {
    float fw = max(1.25 * fwidth(d), 0.095);
    return 1.0 - smoothstep(-0.5 * fw, 0.5 * fw, d);
}

float stroke(float d, float w) {
    return aa(abs(d) - w);
}

// Sub-pixel 1.25*fwidth soft stroke with subtle cotton-rag paper capillary ink halo.
float softStroke(float d, float w) {
    float fw = max(1.25 * fwidth(d), 0.105);
    float ad = abs(d);
    float core = 1.0 - smoothstep(max(0.0, w - 0.5 * fw), w + 0.5 * fw, ad);
    float bleed = (1.0 - smoothstep(w, w + fw * 1.45 + 0.30, ad)) * 0.17;
    return clamp(core + bleed, 0.0, 1.0);
}

float smax(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / max(k, 0.0001), 0.0, 1.0);
    return mix(a, b, h) + k * h * (1.0 - h);
}

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 ab = b - a;
    return length(p - a - ab * clamp(dot(p - a, ab) / max(dot(ab, ab), 0.0001), 0.0, 1.0));
}

float taperedSegmentStroke(vec2 p, vec2 a, vec2 b, float w) {
    vec2 ab = b - a;
    float t = clamp(dot(p - a, ab) / max(dot(ab, ab), 0.0001), 0.0, 1.0);
    float d = length(p - a - ab * t);
    float taper = sin(t * 3.14159265);
    float localW = w * (0.24 + 0.76 * sqrt(max(taper, 0.0)));
    float endFade = smoothstep(0.0, 0.16, min(t, 1.0 - t) + 0.025);
    return softStroke(d, localW) * endFade;
}

// Topologically closed 2D SDF Cove-Fillet Art Deco double border + tapered corner flourishes (zero hard step cuts).
float decoTicketFrame(vec2 p, vec2 size, float inset, bool withRays) {
    vec2 q = p - size * 0.5;
    vec2 h = max(vec2(2.0), size * 0.5 - vec2(inset));
    float rCove = clamp(min(size.x, size.y) * 0.145, 2.4, 6.8);
    vec2 aq = abs(q);
    float dCorner = length(aq - h);

    float dOuter = smax(box(q, h, 0.75), rCove - dCorner, 0.50);
    float dInner = smax(box(q, max(vec2(1.0), h - vec2(1.48)), 0.65), (rCove + 1.42) - dCorner, 0.50);

    vec2 cq = aq - (h - vec2(rCove * 0.35));
    vec2 cqRot = vec2(cq.x + cq.y, cq.x - cq.y) * 0.70710678;
    float cornerGem = softStroke(box(cqRot, vec2(rCove * 0.19), 0.34), 0.19);
    float cornerDot = aa(length(cq) - rCove * 0.085);

    float res = max(max(softStroke(dOuter, 0.22), softStroke(dInner, 0.18) * 0.88),
                    max(cornerGem, cornerDot * 0.84));
    if (withRays) {
        vec2 hm = h - aq;
        float ray1 = taperedSegmentStroke(hm, vec2(rCove * 0.80), vec2(rCove * 1.58), 0.18);
        float ray2 = taperedSegmentStroke(hm, vec2(1.52, rCove * 1.36), vec2(rCove * 1.36, 1.52), 0.17);
        res = max(res, max(ray1, ray2) * 0.86);
    }
    return res;
}

// Closed continuous 2D SDF of the dossier's Cove-Fillet corners & midpoint 45-deg diamond alcoves (negative = interior).
float dossierTripleFrameBaseSdf(vec2 p, vec2 size, float inset) {
    vec2 q = p - size * 0.5;
    vec2 h = max(vec2(8.0), size * 0.5 - vec2(inset));
    float rCove = clamp(min(size.x, size.y) * 0.060, 6.8, 12.8);
    float peakR = clamp(min(size.x, size.y) * 0.042, 4.8, 9.0);
    vec2 aq = abs(q);
    float dCorner = length(aq - h);

    vec2 bOff = vec2(q.x, q.y - h.y);
    vec2 bRot = vec2(bOff.x + bOff.y, bOff.x - bOff.y) * 0.70710678;
    float dBotIndent = box(bRot, vec2(peakR), 1.35);

    vec2 sOff = vec2(aq.x - h.x, q.y);
    vec2 sRot = vec2(sOff.x + sOff.y, sOff.x - sOff.y) * 0.70710678;
    float dSideIndent = box(sRot, vec2(peakR * 0.90), 1.35);

    float dBase = box(q, h, 0.95);
    dBase = smax(dBase, rCove - dCorner, 0.65);
    dBase = smax(dBase, -dBotIndent, 0.65);
    dBase = smax(dBase, -dSideIndent, 0.65);
    return dBase;
}

// Topologically closed continuous 2D SDF triple Art Deco dossier border with Cove Fillets & smooth midpoint indents.
float dossierTripleFrame(vec2 p, vec2 size, float inset) {
    vec2 q = p - size * 0.5;
    vec2 h = max(vec2(8.0), size * 0.5 - vec2(inset));
    float rCove = clamp(min(size.x, size.y) * 0.060, 6.8, 12.8);
    float peakR = clamp(min(size.x, size.y) * 0.042, 4.8, 9.0);
    vec2 aq = abs(q);

    vec2 bOff = vec2(q.x, q.y - h.y);
    vec2 bRot = vec2(bOff.x + bOff.y, bOff.x - bOff.y) * 0.70710678;
    vec2 sOff = vec2(aq.x - h.x, q.y);
    vec2 sRot = vec2(sOff.x + sOff.y, sOff.x - sOff.y) * 0.70710678;

    float dBase = dossierTripleFrameBaseSdf(p, size, inset);

    float lines = max(softStroke(dBase, 0.23),
                  max(softStroke(dBase + 1.62, 0.18) * 0.86,
                      softStroke(dBase + 3.22, 0.195) * 0.92));

    // Closed rounded corner medallions nestled inside the 4 corner cove pockets
    vec2 cq = aq - (h - vec2(rCove * 0.34));
    vec2 cqRot = vec2(cq.x + cq.y, cq.x - cq.y) * 0.70710678;
    float cornerOuter = softStroke(box(cqRot, vec2(rCove * 0.23), 0.45), 0.20);
    float cornerCore = aa(box(cqRot, vec2(rCove * 0.085), 0.22));

    // Closed micro-lozenges nestled inside the 3 midpoint alcoves
    float botGem = softStroke(box(bRot, vec2(peakR * 0.38), 0.45), 0.185) * smoothstep(2.2, -0.4, q.y - h.y);
    float sideGem = softStroke(box(sRot, vec2(peakR * 0.34), 0.45), 0.185) * smoothstep(2.2, -0.4, aq.x - h.x);

    return max(max(lines, max(cornerOuter, cornerCore * 0.88)), max(botGem, sideGem));
}

// Softly tapered diamond & triple-wing cartouche engraved along top & bottom edges of a ticket.
float cartouche(vec2 p, vec2 size, float inset) {
    vec2 q = vec2(abs(p.x - size.x * 0.5), min(p.y, size.y - p.y) - inset);
    float r = clamp(size.y * 0.082, 1.4, 4.1);
    vec2 qRot = vec2(q.x + q.y, q.x - q.y) * 0.70710678;
    float lines = max(softStroke(box(qRot, vec2(r * 0.72), 0.28), 0.21),
                      aa(box(qRot, vec2(r * 0.26), 0.16)) * 0.88);
    for (int i = 0; i < 3; i++) {
        float off = r * (1.28 + float(i) * 0.62);
        lines = max(lines, taperedSegmentStroke(q, vec2(off, 0.05), vec2(off + r * 0.70, r * 0.70), 0.19));
    }
    float env = smoothstep(-r * 1.15, -r * 0.35, q.y) * smoothstep(r * 1.45, r * 0.75, q.y);
    return lines * env;
}

// Softly scattered, wide-feathered incandescent reading light + broad diffuse pool (matches ArchiveLamp.evalBeamField).
float evalLampBeamField(vec2 screenPos, vec2 lampOrigin, vec2 beamDir, vec2 screenSize) {
    float diag = max(200.0, length(screenSize));
    float reachRadius = diag * 0.96;
    vec2 delta = screenPos - lampOrigin;
    float dist = length(delta);
    vec2 dir = dist > 0.5 ? (delta / dist) : beamDir;
    float cosTheta = dot(dir, beamDir);

    float cone = pow(smoothstep(0.14, 0.92, cosTheta), 1.05);
    float normD = dist / reachRadius;
    float spotFalloff = (1.0 / (1.0 + normD * normD * 2.35)) * (1.0 - smoothstep(0.54, 1.02, normD));
    float diffusePool = pow(1.0 - smoothstep(0.0, 1.00, normD), 1.48) * (0.34 + 0.66 * smoothstep(0.02, 0.82, cosTheta));
    return clamp(cone * spotFalloff * 0.48 + diffusePool * 0.40, 0.0, 0.86);
}

// Single Pullman sleeper-carriage window passing-light field projected in 3D onto the horizontal desk & open dossier.
// Exterior trackside lamps sweep unidirectionally right-to-left across a 3-lamp periodic lattice k in {-1, 0, +1},
// guaranteeing <= 1 window reflection on screen at all times while relaying outgoing left afterglow into incoming right pre-glow.
// Returns vec3(directWindowPaneLight, ambientHandoffScatter, dominantRayShear). Strictly bypassed when NightWindow.x == 0 (Lamp ON).
vec3 evalTrainWindowMoonlight(vec2 screenPos, vec2 screenSize, vec4 nightWin, bool fastMode) {
    float sw = max(160.0, screenSize.x);
    float sh = max(120.0, screenSize.y);
    float ny = screenPos.y / sh;
    float ax = (screenPos.x - sw * 0.5) / sh;

    float halfAspect = max(0.90, 0.5 * (sw / sh));
    float pitch = (nightWin.w > 0.5) ? nightWin.w : ((2.0 * halfAspect + 0.70) / 1.32);
    float phase = fract(nightWin.y);
    float bogieY = nightWin.z;

    float clampedNy = clamp(ny, -0.15, 1.25);
    float depthFromWall = 1.32 + 0.96 * clampedNy;
    float perspScale = 0.80 + 0.44 * clampedNy;
    float distAtten = 1.08 - 0.17 * clamp(ny, 0.0, 1.0);

    float directPane = 0.0;
    float scatterGlow = 0.0;
    float weightedShear = 0.0;
    float shearWeightSum = 0.0;

    for (int k = -1; k <= 1; k++) {
        float s = (phase - 0.5 + float(k)) * pitch;
        float absS = abs(s);
        float supportEnv = 1.0 - smoothstep(0.58 * pitch, 1.40 * pitch, absS);
        if (supportEnv <= 0.0005) {
            continue;
        }

        // 3D ray intersection from passing exterior lamp through single carriage window onto horizontal desk
        float rayCenterAx = 0.04 - s * depthFromWall;
        float wlx = (ax - rayCenterAx) / perspScale;

        // 3D hyperbolic elevation arc: steepest depression angle at closest pass (s = 0), stretching gently at grazing |s|
        float s2 = min(s * s, 2.4);
        float wyCenter = 0.472 + 0.040 * s2 + bogieY;
        float wyScale = 0.765 + 0.052 * s2;
        float wly = (ny - wyCenter) / wyScale;

        vec2 wOuter = vec2(wlx, wly);
        float cornerR = (wly < 0.0) ? 0.104 : 0.034;
        float dOuter = box(wOuter, vec2(0.282, 0.442), cornerR);

        // 3D thick carriage-wall window reveal CSG occlusion (foreshortens clear aperture on the grazing jamb side)
        float jambShift = clamp(s * 0.145, -0.215, 0.215);
        vec2 wInner = wOuter - vec2(jambShift, 0.012 * s2);
        float dInner = box(wInner, vec2(0.282, 0.442), cornerR);
        float dFrame = max(dOuter, dInner);

        // 3D inverse-distance & oblique incidence photometric attenuation
        float invDist = 1.0 / pow(1.0 + 0.38 * s2, 0.82);
        float lampPower = invDist * supportEnv;

        // Wide 3D window-jamb bounce & atmospheric handoff wash (relays outgoing left tail into incoming right pre-glow)
        float nearHalo = (1.0 - smoothstep(-0.04, 0.68, dFrame)) * lampPower;
        float dxNorm = (ax - rayCenterAx) / (1.08 * perspScale);
        float dyNorm = (ny - 0.48) / 0.84;
        float wideWash = exp(-(dxNorm * dxNorm + 0.36 * dyNorm * dyNorm)) * 0.54 * lampPower;
        float lampScatter = clamp(max(nearHalo * 0.92, wideWash + nearHalo * 0.28), 0.0, 1.0);
        scatterGlow = clamp(scatterGlow + lampScatter - scatterGlow * lampScatter * 0.32, 0.0, 1.0);

        // Depth- & obliquity-dependent 3D area-light penumbra
        float penOut = (0.016 + 0.013 * clamp(ny, 0.0, 1.0)) * (1.0 + 0.25 * s2);
        float penIn = 0.014 + 0.008 * clamp(ny, 0.0, 1.0);
        float outerMask = 1.0 - smoothstep(-penIn, penOut, dFrame);

        float localWeight = lampScatter + outerMask * 1.6 + 0.001 * supportEnv;
        weightedShear += (-s) * localWeight;
        shearWeightSum += localWeight;

        if (outerMask > 0.001) {
            // Recessed wooden window sash midway inside the 3D wall reveal casts parallax-shifted mullion & transom shadows
            float sashShift = jambShift * 0.52;
            float mullionBlur = 0.011 + 0.006 * clamp(ny, 0.0, 1.0) + 0.003 * absS;
            float vMullion = smoothstep(0.010, 0.010 + mullionBlur, abs(wlx - sashShift));
            float hTransom = smoothstep(0.009, 0.009 + mullionBlur * 0.92, abs(wly + 0.145 - 0.006 * s2));

            // Beveled Pullman carriage glass refraction catchlight along the grazing reveal rim
            float bevelGlint = 1.0 + 0.08 * min(absS, 1.2) * exp(-pow((dFrame + 0.022) / 0.016, 2.0));
            float glassCaustic = fastMode ? 1.0
                    : (0.95 + 0.075 * noise((wOuter - vec2(sashShift, 0.0)) * vec2(13.0, 8.5) + vec2(s * 1.8, 0.0)));

            float pane = outerMask * vMullion * hTransom * bevelGlint * glassCaustic * distAtten * lampPower;
            directPane = max(directPane, pane);
        }
    }

    float domShear = (shearWeightSum > 0.0001) ? (weightedShear / shearWeightSum) : 0.0;
    return vec3(clamp(directPane, 0.0, 1.15), clamp(scatterGlow, 0.0, 1.0), clamp(domShear, -1.35, 1.35));
}

vec3 walnutDesk(vec2 designPos, vec2 lampDesign, float lampCone, float filament, float warmth, vec3 moon, float nightDark, bool fastMode) {
    vec3 darkWalnut = vec3(0.145, 0.076, 0.044);
    vec3 warmHeart = vec3(0.355, 0.196, 0.114);
    vec3 wood;
    float cathedral = 0.48;
    float fiber = 0.50;
    if (fastMode) {
        wood = mix(darkWalnut, warmHeart, 0.44);
    } else {
        // Horizontal American walnut planks with cathedral heartwood grain and fine dark pores
        float bend = 18.0 * noise(designPos * vec2(0.0018, 0.0075))
                   + 5.4 * noise(designPos * vec2(0.0065, 0.028));
        float grainY = designPos.y + bend + 1.4 * sin(designPos.x * 0.006 + designPos.y * 0.017);
        cathedral = noise(vec2(designPos.x * 0.0026, grainY * 0.044));
        float latewood = smoothstep(0.42, 0.85, noise(vec2(designPos.x * 0.011, grainY * 0.26)));
        fiber = noise(vec2(designPos.x * 0.055, grainY * 0.92));
        float pores = smoothstep(0.64, 0.91, noise(vec2(designPos.x * 0.19, grainY * 1.45)));

        wood = mix(darkWalnut, warmHeart, cathedral);
        wood = mix(wood, wood * vec3(0.66, 0.60, 0.56), latewood * 0.62);
        wood += (fiber - 0.5) * vec3(0.055, 0.038, 0.024);
        wood -= pores * vec3(0.045, 0.030, 0.020);
    }

    // Subtle plank seam line near bottom/top edges
    float plankSeam = exp(-abs(mod(designPos.y + 42.0, 290.0) - 145.0) * 1.6);
    wood *= 1.0 - 0.16 * plankSeam;

    // Softly scattered incandescent reading-lamp illumination & gentle satin varnish wood sheen
    float lampOn = smoothstep(0.0, 0.88, filament);
    float directPool = pow(lampCone, 1.25) * filament;
    float widePool = pow(lampCone, 0.62) * filament;
    vec3 warmBeam = vec3(0.30, 0.20, 0.10) * warmth;
    float varnish = pow(lampCone, 1.85) * (0.68 + 0.50 * fiber) * filament;

    vec3 nocturnalWoodAmb = vec3(0.036, 0.048, 0.084);
    vec3 litWood = wood * (mix(nocturnalWoodAmb, vec3(0.29), lampOn) + 0.74 * widePool)
                 + warmBeam * directPool * (0.76 + 0.24 * cathedral)
                 + vec3(0.15, 0.10, 0.05) * varnish;
    if (nightDark > 0.0001) {
        vec3 moonShadowWood = wood * (vec3(0.052, 0.072, 0.124) + vec3(0.118, 0.156, 0.242) * moon.y)
                            + vec3(0.015, 0.023, 0.040) * pow(moon.y, 1.30);
        float rayAlign = clamp(1.0 - 0.16 * abs((designPos.x / 1600.0 - 0.5) - moon.z * 0.32), 0.76, 1.14);
        float moonSheen = pow(clamp(moon.x, 0.0, 1.0), 1.40) * (0.65 + 0.48 * fiber) * rayAlign;
        vec3 moonPaneWood = wood * vec3(0.41, 0.50, 0.69)
                          + vec3(0.074, 0.106, 0.168) * moonSheen * (0.78 + 0.22 * cathedral);
        vec3 moonWood = mix(moonShadowWood, moonPaneWood, clamp(moon.x, 0.0, 1.0));
        litWood = mix(litWood, moonWood, nightDark);
    }

    // Double-layer elliptical contact umbra + directional penumbra directly beneath the 3D brass lamp base
    vec2 baseCenter = BeamDir.zw;
    vec2 baseDelta = (designPos - baseCenter) / vec2(104.0, 82.0);
    float baseContact = 1.0 - smoothstep(0.86, 1.06, length(baseDelta));
    vec2 penOffset = normalize(vec2(max(0.25, BeamDir.x), max(0.25, BeamDir.y))) * 26.0;
    vec2 penDelta = (designPos - (baseCenter + penOffset)) / vec2(138.0, 110.0);
    float basePenumbra = 1.0 - smoothstep(0.68, 1.28, length(penDelta));
    litWood *= clamp(1.0 - 0.66 * baseContact - 0.29 * basePenumbra, 0.08, 1.0);

    // Far-plane 4-corner walnut-desk vignette reinforcing 3-layer spatial depth (deepened in dark mode)
    vec2 normUv = clamp(designPos / vec2(1600.0, 900.0), 0.0, 1.0);
    vec2 cornerVec = (normUv - vec2(0.50, 0.50)) * vec2(2.06, 2.04);
    float fourCornerDark = smoothstep(0.66, 1.48, length(cornerVec));
    float farEdgeDark = smoothstep(0.30, 1.22, length((normUv - vec2(0.16, 0.16)) * vec2(1.04, 0.96)));
    litWood *= 1.0 - mix(0.46, 0.30, lampOn) * fourCornerDark - mix(0.28, 0.20, lampOn) * farEdgeDark;
    return litWood;
}

vec3 flatBrassFallback(vec2 p, float height, float lamp, float lampOn, vec3 moon, float nightDark, bool fastMode) {
    vec3 n = normalize(vec3(-dFdx(height) / max(fwidth(p.x), 0.08), dFdy(height) / max(fwidth(p.y), 0.08), 1.0));
    float tarnish = fastMode ? 0.52 : (noise(p * 0.07) * 0.62 + noise(p * 0.44) * 0.38);
    float scratches = fastMode ? 0.50 : noise(p * vec2(0.46, 4.7));
    vec3 base = mix(vec3(0.39, 0.28, 0.14), vec3(0.68, 0.52, 0.28), tarnish);
    vec3 r = reflect(vec3(0.0, 0.0, -1.0), n);
    float shine = exp(-2.2 * pow((r.x + 0.34) / 0.72, 2.0) - 2.4 * pow((r.y + 0.68) / 0.58, 2.0));
    float diffuse = (0.55 + 0.52 * max(dot(n, normalize(vec3(-0.48, -0.70, 0.78))), 0.0)) * mix(0.18, 1.0, lampOn);
    vec3 res = base * diffuse + shine * vec3(0.74, 0.60, 0.34) * (mix(0.08, 0.45, lampOn) + 0.55 * lamp)
            + (scratches - 0.5) * 0.045 * mix(0.25, 1.0, lampOn) + Scene.w * 0.11;
    if (nightDark > 0.0001) {
        vec3 moonL = normalize(vec3(moon.z * 0.65, -0.58, 0.72));
        float moonEnergy = (0.28 * moon.y + 0.92 * clamp(moon.x, 0.0, 1.0)) * nightDark;
        float moonSpec = pow(max(dot(n, normalize(moonL + vec3(0.0, 0.0, 1.0))), 0.0), 18.0);
        res += (base * max(dot(n, moonL), 0.0) * 0.52 + vec3(0.62, 0.74, 0.96) * moonSpec * 0.58) * moonEnergy;
    }
    return res;
}

void main() {
    vec2 size = Bounds.zw;
    vec2 uv = texCoord0;
    vec2 p = uv * size;
    vec2 c = p - size * 0.5;
    vec2 screen = deskPosition;
    float scale = max(0.05, min(Scene.x / 1600.0, Scene.y / 900.0));
    bool fastMode = (Variant & 65536) != 0;
    bool docket = (Variant & 131072) != 0;

    // Unified physical lamp vector & 70%-screen-coverage directional spotlight cone from the live 3D brass desk lamp
    vec2 lampOrigin = LampState.xy;
    float filament = max(0.0, LampState.z);
    float lampOn = smoothstep(0.0, 0.88, filament);
    float warmth = clamp(LampState.w, 0.6, 1.4);
    vec2 beamDir = length(BeamDir.xy) > 0.01 ? normalize(BeamDir.xy) : vec2(0.84, 0.54);
    float lamp = docket ? 0.0 : evalLampBeamField(screen, lampOrigin, beamDir, Scene.xy);
    vec2 lightDir2D = length(screen - lampOrigin) > 0.5 ? normalize(lampOrigin - screen) : -beamDir;
    float nightDark = docket ? 0.0 : clamp(NightWindow.x, 0.0, 1.0);
    vec3 moon = (nightDark > 0.0001) ? evalTrainWindowMoonlight(screen, Scene.xy, NightWindow, fastMode) : vec3(0.0);

    if (Shape == 0) {
        vec2 designPos = screen / scale;
        vec2 lampDesign = lampOrigin / scale;
        vec3 wood = walnutDesk(designPos, lampDesign, lamp, filament, warmth, moon, nightDark, fastMode);
        fragColor = vec4(wood, vertexColor.a);
        return;
    }

    float d = box(c, size * 0.5 - 1.4, 1.5);
    float ink = 0.0;
    float relief = 0.0;
    vec3 color = vec3(1.0);
    vec3 rule = vec3(0.42, 0.31, 0.18);
    bool metal = false;
    float customShadow = -1.0;

    if (Shape == 1 || Shape == 2 || Shape == 7 || Shape == 13 || Shape == 18) {
        // Bump-lit Midnight Navy Morocco Calfskin & Woven Grosgrain Bookcloth
        float p0 = 0.48;
        float bump = 0.0;
        if (!fastMode) {
            vec2 hide = p + 1.5 * vec2(noise(p * 0.52), noise(p * 0.61 + 19.0));
            p0 = 0.54 * noise(hide * vec2(1.45, 2.75)) + 0.29 * noise(hide * 0.85) + 0.17 * noise(p * 4.2);
            float px = 0.54 * noise((hide + vec2(0.45, 0.0)) * vec2(1.45, 2.75)) + 0.29 * noise((hide + vec2(0.45, 0.0)) * 0.85);
            float py = 0.54 * noise((hide + vec2(0.0, 0.45)) * vec2(1.45, 2.75)) + 0.29 * noise((hide + vec2(0.0, 0.45)) * 0.85);
            vec2 pebbleGrad = vec2(p0 - px, p0 - py) * 3.4;
            vec2 effLight2D = (nightDark > 0.0001)
                    ? normalize(mix(lightDir2D, normalize(vec2(moon.z * 0.75, -1.0)), nightDark))
                    : lightDir2D;
            bump = clamp(dot(pebbleGrad, effLight2D), -0.35, 0.45);
        }

        color = mix(vec3(0.068, 0.102, 0.164), vec3(0.168, 0.226, 0.318), p0);
        color += bump * vec3(0.055, 0.062, 0.072) * (mix(0.14, 0.45, lampOn) + 0.75 * lamp * filament + (0.54 * moon.x + 0.22 * moon.y) * nightDark);
        color += pow(lamp, 1.5) * filament * vec3(0.072, 0.054, 0.032) * (0.6 + 0.6 * p0);
        if (nightDark > 0.0001) {
            color += (pow(clamp(moon.x, 0.0, 1.0), 1.35) + 0.28 * pow(moon.y, 1.30)) * nightDark * vec3(0.045, 0.062, 0.095) * (0.6 + 0.5 * p0);
        }

        if (Shape == 2) {
            // 3D Cylindrical central leather spine + raised horizontal hubs + twin vertical stitch rows + gutter AO
            d = -1.0;
            float arch = sin(uv.x * 3.14159265);
            float gutter = smoothstep(0.0, 0.22, uv.x) * smoothstep(1.0, 0.78, uv.x);
            float hub1 = exp(-pow((uv.y - 0.12) * 34.0, 2.0));
            float hub2 = exp(-pow((uv.y - 0.88) * 34.0, 2.0));
            color *= (0.42 + 0.74 * arch) * (0.68 + 0.32 * gutter) + (hub1 + hub2) * 0.16;
            float spineStitch = smoothstep(0.28, 0.65, fract(p.y * 0.36))
                              * (stroke(abs(uv.x - 0.24) * size.x, 0.26) + stroke(abs(uv.x - 0.76) * size.x, 0.26));
            color = mix(color, vec3(0.58, 0.45, 0.27), clamp(spineStitch, 0.0, 1.0) * 0.78);
            float edgeFade = smoothstep(0.0, 0.12, uv.x) * smoothstep(1.0, 0.88, uv.x);
            vec3 spineAmb = mix(vec3(0.12, 0.15, 0.23), vec3(0.62, 0.61, 0.64), lampOn);
            vec3 spineLit = mix(spineAmb, vec3(1.14, 1.06, 0.96), clamp(lamp * filament, 0.0, 1.0));
            if (nightDark > 0.0001) {
                float cylTurn = clamp(1.0 + (uv.x - 0.5) * moon.z * 0.34, 0.78, 1.24);
                vec3 spineShadowMoon = vec3(0.22, 0.28, 0.42) + vec3(0.10, 0.13, 0.20) * moon.y;
                vec3 spineMoon = mix(spineShadowMoon, vec3(0.86, 0.96, 1.16), clamp(moon.x, 0.0, 1.0)) * cylTurn;
                spineLit = mix(spineLit, spineMoon, nightDark);
            }
            fragColor = vec4(color * spineLit,
                             vertexColor.a * (0.55 + 0.45 * edgeFade));
            return;
        } else if (Shape == 13) {
            // Active category Royal Navy ribbed grosgrain swallowtail silk ribbon bookmark
            d = max(d, abs(c.y) * -0.68 + size.y * 0.34 - p.x);
            float ribs = fastMode ? 0.92 : (0.84 + 0.22 * sin(p.x * 5.2));
            float satinFold = exp(-pow(c.y / max(size.y * 0.28, 1.0), 2.0)) * 0.18;
            color = (vec3(0.115, 0.185, 0.315) * ribs + vec3(0.08, 0.11, 0.17) * satinFold);
            float ribEdge = stroke(abs(c.y) - size.y * 0.36, 0.28) * step(size.y * 0.34, p.x + abs(c.y) * 0.68);
            color = mix(color, vec3(0.24, 0.34, 0.52), ribEdge * 0.75);
        } else if (Shape == 18) {
            // 1:1 Stepped Saddle-Stitched Morocco Leather Ticket Pocket (casts upward shadow onto tucked tickets!)
            float stepCurve = smoothstep(0.48, 0.66, uv.x);
            float lipY = size.y * (0.20 + 0.24 * stepCurve);
            float pocketD = lipY - p.y;
            d = max(box(c, size * 0.5 - 0.6, 1.2), pocketD);
            // Blind-debossed lip groove & waxed gold saddle stitch following the exact stepped contour
            float groove = exp(-pow((p.y - lipY - 1.5) * 1.1, 2.0));
            color *= 1.0 - 0.34 * groove;
            float arcCoord = p.x + stepCurve * size.y * 0.24;
            float lipStitch = stroke(pocketD + 2.75, 0.28) * smoothstep(0.14, 0.36, fract(arcCoord * 0.34));
            float sideStitch = (stroke(p.x - 2.6, 0.25) + stroke(size.x - p.x - 2.6, 0.25) + stroke(size.y - p.y - 2.5, 0.25))
                             * smoothstep(0.14, 0.36, fract((p.x + p.y) * 0.34)) * step(lipY + 2.5, p.y);
            color = mix(color, vec3(0.64, 0.50, 0.30), clamp(lipStitch + sideStitch, 0.0, 1.0) * 0.90);
            // Deep upward shadow cast onto the tickets tucked into the pocket mouth
            if (d > 0.0 && p.x > 1.2 && p.x < size.x - 1.2 && pocketD > 0.0) {
                customShadow = exp(-pocketD * 0.42) * 0.62;
            }
        } else if (Shape == 7) {
            // Left vertical ribbed grosgrain spine band + 24K gold-foiled Art Deco Greek-key Morocco leather flap
            if (uv.x < 0.40) {
                float rib = fastMode ? 0.88 : (0.80 + 0.16 * sin(p.y * 5.8) + 0.05 * cos(p.x * 4.0));
                color = vec3(0.088, 0.138, 0.232) * rib + lamp * vec3(0.05, 0.04, 0.025);
                float seam = exp(-pow((uv.x - 0.40) * size.x, 2.0) * 0.9);
                color *= 1.0 - 0.45 * seam;
            } else {
                vec2 subP = p - vec2(size.x * 0.40, 0.0);
                vec2 subSize = vec2(size.x * 0.60, size.y);
                float foil = decoTicketFrame(subP, subSize, 2.6, false);
                // Central stepped Art Deco gold diamond border on the leather flap
                float dia = abs((uv.x - 0.42) * 2.5) + abs((uv.y - 0.5) * 7.6);
                float midGold = max(stroke((dia - 0.80) * size.x, 0.42), stroke((dia - 0.98) * size.x, 0.34))
                              * step(0.42, uv.x);
                vec3 goldFoil = mix(vec3(0.62, 0.47, 0.24), vec3(0.94, 0.78, 0.44), 0.45 + 0.55 * lamp * filament);
                color = mix(color, goldFoil, clamp(max(foil, midGold), 0.0, 1.0) * 0.92);
            }
        }

        if (Shape == 1 || Shape == 7) {
            // Blind-debossed perimeter channel + dimensional waxed tan saddle-stitching with needle pinholes
            float groove = exp(-pow((d + 3.2) * 1.15, 2.0));
            color *= 1.0 - 0.32 * groove;
            float along = (abs(c.x) > size.x * 0.5 - 4.5) ? p.y : p.x;
            float phase = fract(along * 0.34);
            float threadMask = smoothstep(0.12, 0.26, phase) * smoothstep(0.88, 0.74, phase);
            float pinhole = smoothstep(0.16, 0.04, min(phase, 1.0 - phase)) * stroke(d + 2.45, 0.34);
            float stitch = stroke(d + 2.45, 0.27) * threadMask;
            color *= 1.0 - 0.45 * pinhole;
            vec3 stitchCol = mix(vec3(0.48, 0.37, 0.22), vec3(0.76, 0.61, 0.38), 0.35 + 0.65 * lamp);
            color = mix(color, stitchCol, stitch * 0.90);
        }
    } else if ((Shape >= 3 && Shape <= 12) || Shape == 19 || (Shape >= 26 && Shape <= 28)) {
        metal = true;
        if (Shape >= 3 && Shape <= 6) {
            vec2 q = p;
            if (Shape == 4 || Shape == 6) q.x = size.x - p.x;
            if (Shape >= 5) q.y = size.y - p.y;
            d = max(d, max(min(q.x, q.y) - size.x * 0.20, (q.x + q.y - size.x) * 0.707));
        } else if (Shape == 8) {
            d = (abs(c.x) * 1.25 + abs(c.y) * 0.72) - min(size.x * 0.46, size.y * 0.42);
            ink = max(stroke(d + 2.2, 0.28), stroke(d + 4.4, 0.26));
        } else if (Shape == 9) {
            float rivet = length(vec2(c.x, abs(c.y) - size.y * 0.30));
            relief = 2.0 * sqrt(max(0.0, 1.0 - pow(rivet / (size.x * 0.24), 2.0)));
        } else if (Shape >= 10 && Shape <= 12) {
            if (Shape == 10) d = max(d, size.y * 0.34 - abs(c.y) * 0.66 - p.x);
            if (Shape == 12) d = max(d, abs(c.y) * 0.70 - p.x);
            ink = max(stroke(d + 1.6, 0.26), stroke(d + 2.8, 0.22));
        } else {
            ink = stroke(d + 1.55, 0.29);
        }
        relief += min(max(-d, 0.0), 1.4) * 1.25;
        color = flatBrassFallback(p, relief, lamp * filament, lampOn, moon, nightDark, fastMode);
        if (Shape == 26 || Shape == 28) {
            // Enamel midnight-navy center inset with cast brass bevel rim
            float innerPlate = box(c, size * 0.5 - 2.6, 0.9);
            vec3 enamel = mix(vec3(0.085, 0.135, 0.225), vec3(0.145, 0.215, 0.335), Scene.w) * mix(0.28, 1.0, lampOn);
            color = mix(color, enamel, aa(innerPlate) * 0.86);
        }
        color *= 1.0 - ink * 0.46;
    } else if (Shape == 21) {
        // Distressed dry-ink vermilion double-ring railway postmark + 4 wavy cancellation bars
        vec2 q = (uv - vec2(0.74, 0.50)) * size;
        float r = size.y * 0.39;
        float rings = max(stroke(length(q) - r, 0.58), stroke(length(q) - r * 0.84, 0.34));
        rings = max(rings, stroke(length(q) - r * 0.64, 0.24));
        float diamond = abs(q.x) + abs(q.y);
        rings = max(rings, max(stroke(diamond - r * 0.62, 0.38), stroke(diamond - r * 0.40, 0.28)));
        float crossLine = min(abs(q.x), abs(q.y));
        rings = max(rings, stroke(crossLine, 0.24) * step(diamond, r * 0.60));
        float wave = stroke(mod(q.y + sin(q.x * 0.18) * 1.65 + 1.9, 3.8) - 1.9, 0.33);
        rings = max(rings, wave * step(q.x, -r * 0.72) * step(abs(q.y), r * 0.46));
        float drySkip = fastMode ? 0.80 : smoothstep(0.20, 0.62, noise(p * 2.6) * 0.7 + noise(p * 8.5) * 0.3);
        vec3 postInk = vec3(0.58, 0.165, 0.135) * mix(vec3(0.16, 0.19, 0.28), vec3(1.0), lampOn);
        if (nightDark > 0.0001) {
            vec3 moonPostInk = vec3(0.58, 0.165, 0.135) * mix(vec3(0.46, 0.52, 0.68), vec3(0.96, 1.02, 1.12), clamp(moon.x, 0.0, 1.0));
            postInk = mix(postInk, moonPostInk, nightDark);
        }
        fragColor = vec4(postInk, vertexColor.a * rings * (0.45 + 0.52 * drySkip));
        return;
    } else if (Shape == 29) {
        float boundary = box(c, size * 0.5 - 0.8, 1.0);
        float dry = fastMode ? 0.86 : (0.52 + 0.48 * smoothstep(0.22, 0.68, noise(p * 2.2)));
        vec3 stampInk = vertexColor.rgb * mix(vec3(0.24, 0.28, 0.38), vec3(1.0), max(lampOn, clamp(Scene.w, 0.0, 1.0)));
        if (nightDark > 0.0001) {
            vec3 moonStampInk = vertexColor.rgb * mix(vec3(0.50, 0.56, 0.72), vec3(0.98, 1.03, 1.12), clamp(moon.x, 0.0, 1.0));
            stampInk = mix(stampInk, moonStampInk, nightDark);
        }
        fragColor = vec4(stampInk,
                         vertexColor.a * max(stroke(boundary, 0.46), stroke(boundary + 1.65, 0.24)) * dry);
        return;
    } else if (Shape == 22) {
        // 3D Embossed Sealing-Wax Medallion (melted wax rim + concave table + lamp highlight)
        float ang = atan(c.y, c.x);
        float radius = min(size.x, size.y) * 0.44 * (1.0 + 0.045 * cos(ang * 7.0 + 0.6) + 0.025 * sin(ang * 11.0));
        d = length(c) - radius;
        float normR = length(c) / max(radius, 0.001);
        float rimBead = exp(-pow((normR - 0.82) * 5.8, 2.0));
        vec2 waxGrad = normR > 0.01 ? normalize(c) * ((normR - 0.82) * rimBead * 3.2 - 0.35) : vec2(0.0);
        vec3 waxLightDir = (nightDark > 0.0001)
                ? normalize(mix(vec3(-0.52, -0.62, 0.58), vec3(moon.z * 0.68, -0.58, 0.62), nightDark))
                : normalize(vec3(-0.52, -0.62, 0.58));
        float waxSpec = pow(max(dot(normalize(vec3(-waxGrad, 1.0)), waxLightDir), 0.0), 22.0);
        float innerRing = stroke(length(c) - radius * 0.67, 0.32);
        float shade = 0.66 + 0.28 * rimBead - 0.18 * uv.y + 0.12 * innerRing;
        float waxSpecEnergy = docket ? (0.34 + 0.52 * Scene.z)
                : mix(0.5 + 0.5 * lamp, 0.26 + 0.80 * clamp(moon.x, 0.0, 1.0) + 0.28 * moon.y, nightDark);
        vec3 waxSpecTint = mix(vec3(0.45, 0.40, 0.34), vec3(0.44, 0.54, 0.74), nightDark);
        color = vec3(shade) + waxSpecTint * waxSpec * waxSpecEnergy;
    } else {
        bool ticket = Shape >= 14 && Shape <= 17;
        vec3 stock = vec3(0.935, 0.888, 0.792);
        rule = vec3(0.45, 0.34, 0.20);

        if (ticket) {
            if (Shape == 16) {
                // Pullman Sleeper Burgundy Red Cardstock + Champagne Gold Foil Linework
                stock = vec3(0.395, 0.155, 0.182);
                rule = vec3(0.86, 0.70, 0.42);
            } else if (Shape == 17) {
                // First-Class Selected Gilded Ticket
                stock = vec3(0.955, 0.862, 0.655);
                rule = vec3(0.50, 0.35, 0.14);
            } else if (Shape == 15) {
                stock = vec3(0.922, 0.865, 0.758);
            } else {
                stock = vec3(0.895, 0.822, 0.688);
            }

            // Die-cut serrated edges on all 4 sides + left/right semi-circular conductor notches
            float edgeX = min(p.x, size.x - p.x);
            float edgeY = min(p.y, size.y - p.y);
            float sideBite = length(vec2(edgeX, c.y));
            float toothX = 1.35 - edgeX + 0.54 * cos(p.y * 2.85);
            float toothY = 1.25 - edgeY + 0.46 * cos(p.x * 2.85);
            d = max(d, max(size.y * 0.118 - sideBite, max(toothX, toothY)));

            // 78% vertical tear perforation line + top/bottom semi-circular tear notches (frees main title area)
            float stubX = size.x * 0.78;
            float tearNotch = length(vec2(p.x - stubX, edgeY));
            d = max(d, size.y * 0.078 - tearNotch);
            float perf = length(vec2(p.x - stubX, mod(p.y, 2.5) - 1.25)) - 0.46;
            d = max(d, -perf);

            // Real pierced circular conductor punch hole strictly inside the right stub area (never pierces 3D item!)
            int holeMode = Variant & 3;
            vec2 holeCenter = (holeMode == 0) ? vec2(size.x * 0.88, size.y * 0.22)
                            : (holeMode == 1) ? vec2(size.x * 0.86, size.y * 0.24)
                            : (holeMode == 2) ? vec2(size.x * 0.88, size.y * 0.56)
                                              : vec2(size.x * 0.86, size.y * 0.58);
            float holeR = clamp(size.y * 0.052, 1.4, 2.5);
            float holeDist = length(p - holeCenter) - holeR;
            d = max(d, -holeDist);

            vec2 mainSize = vec2(stubX, size.y);
            vec2 stubSize = vec2(size.x - stubX, size.y);
            ink = (p.x < stubX)
                    ? decoTicketFrame(p, mainSize, 3.0, true)
                    : decoTicketFrame(p - vec2(stubX, 0.0), stubSize, 2.5, false);
            if (p.x < stubX) {
                ink = max(ink, cartouche(p, mainSize, 4.7));
            }
            // Darken paper fiber rim right around the punched conductor hole
            ink = max(ink, stroke(holeDist - 0.35, 0.28) * 0.55);
        } else if (Shape == 23) {
            // Perforated philatelic postage stamp paper
            float tooth = 1.45 + 0.72 * cos(min(p.x, size.x - p.x) * 2.15) - min(p.y, size.y - p.y);
            float toothV = 1.45 + 0.72 * cos(min(p.y, size.y - p.y) * 2.15) - min(p.x, size.x - p.x);
            d = max(d, max(tooth, toothV));
            ink = stroke(d + 2.3, 0.28);
        } else if (Shape == 25) {
            // 4-segment (or 2-segment compact) perforated & deckle-worn Art Deco supply coupon strip
            float cols = ((Variant & 255) == 2) ? 2.0 : 4.0;
            float segW = size.x / cols;
            float localX = mod(p.x, segW);
            float seamX = min(localX, segW - localX);
            float edgeY = min(p.y, size.y - p.y);
            // Scalloped notches at coupon corners & mid-edges
            float cornerNotch = 2.0 - length(vec2(seamX, edgeY));
            float midNotch = 1.55 - length(vec2(localX - segW * 0.5, edgeY));
            float sideScallop = 1.25 - min(p.x, size.x - p.x) + 0.45 * cos(p.y * 2.6);
            d = max(d, max(max(cornerNotch, midNotch), sideScallop));
            // Vertical perforation pinholes between the coupon stubs
            if (p.x > segW * 0.5 && p.x < size.x - segW * 0.5) {
                float seamDist = abs(mod(p.x + segW * 0.5, segW) - segW * 0.5);
                float pin = length(vec2(seamDist, mod(p.y, 2.3) - 1.15)) - 0.42;
                d = max(d, -pin);
                if (cols > 2.5 && !fastMode) {
                    // Organic subtle deckle tear fissure at stub seam 3
                    float tearSeam = abs(p.x - segW * 3.0 + (noise(vec2(p.y * 0.32, 4.1)) - 0.5) * 2.8);
                    if (p.y < size.y * 0.36 || p.y > size.y * 0.68) {
                        d = max(d, 0.55 - tearSeam);
                    }
                }
            }
            ink = decoTicketFrame(vec2(localX, p.y), vec2(segW, size.y), 2.35, false);
        } else if (Shape == 24) {
            // Thick 3D bevelled museum-mount Art Deco item specimen plaque
            d = box(c, size * 0.5 - 1.6, 1.3);
            ink = decoTicketFrame(p, size, 3.2, false);
            ink = max(ink, cartouche(p, size, 4.7) * 0.78);
            // Embossed top-left lit card bevel & bottom-right thickness edge
            float topLeftBevel = exp(-max(min(p.x - 1.6, p.y - 1.6), 0.0) * 1.35);
            float botRightBevel = exp(-max(min(size.x - 1.6 - p.x, size.y - 1.6 - p.y), 0.0) * 1.35);
            stock += vec3(0.048, 0.044, 0.036) * topLeftBevel - vec3(0.065, 0.058, 0.048) * botRightBevel;
        } else {
            // Shape 20: Dossier sheet; Shape 30: Shaped Dossier Decorative Border Clip Cap (prevents content overlap/clipping bleed)
            bool borderClipCap = (Shape == 30);
            float foldT = borderClipCap ? 0.0 : clamp(Scene.w, 0.0, 1.0);
            float stackSpread = borderClipCap ? 0.0 : (1.0 - smoothstep(0.04, 0.42, foldT));
            float faceMargin = mix(3.3, 1.5, foldT);
            float deckle = fastMode ? 0.0 : (noise(p * 0.22) - 0.5) * 0.42 * (1.0 - 0.65 * foldT);
            float face = box(c, size * 0.5 - faceMargin, 0.65) + deckle * 0.45;
            float middle = 999.0;
            float back = 999.0;
            if (stackSpread > 0.01) {
                float a1 = 0.022 * stackSpread;
                float a2 = 0.034 * stackSpread;
                float c1 = cos(a1), s1 = sin(a1);
                float c2 = cos(a2), s2 = sin(a2);
                vec2 cMid = mat2(c1, -s1, s1, c1) * (c - vec2(-0.8, 0.85) * stackSpread);
                vec2 cBack = mat2(c2, s2, -s2, c2) * (c - vec2(1.25, 1.75) * stackSpread);
                middle = box(cMid, size * 0.5 - mix(faceMargin, 2.2, stackSpread), 0.65);
                back = box(cBack, size * 0.5 - mix(faceMargin, 1.6, stackSpread), 0.65);
                d = min(face, min(middle, back));
            } else {
                d = face;
            }
            vec2 faceP = p - vec2(faceMargin);
            vec2 faceSize = size - vec2(faceMargin * 2.0);
            if (borderClipCap) {
                float dFrame = dossierTripleFrameBaseSdf(faceP, faceSize, 5.2);
                float capMask = aa(face) * smoothstep(-6.8, -4.1, dFrame);
                if (capMask <= 0.003) {
                    discard;
                }
                ink = dossierTripleFrame(faceP, faceSize, 5.2);
                float spineGutter = exp(-max(0.0, faceP.x) * 0.075) * 0.065;
                stock -= vec3(spineGutter, spineGutter * 0.95, spineGutter * 0.85);
                float pulpCap = 0.0;
                if (!fastMode) {
                    float seedOff = float(Variant & 31) * 7.13;
                    pulpCap = (noise(p * 4.2 + seedOff) - 0.5) * 0.042
                            + (noise(p * 0.24 + seedOff) - 0.5) * 0.030
                            + (noise(p * 0.055 + seedOff) - 0.5) * 0.036;
                }
                float edgeAgeCap = exp(-max(0.0, -face) * 0.52);
                vec3 agedCap = stock + pulpCap - edgeAgeCap * vec3(0.088, 0.092, 0.092);
                vec3 capCol = mix(agedCap, rule, clamp(ink, 0.0, 1.0) * 0.88);
                vec3 darkAmbCap = mix(vec3(0.105, 0.130, 0.198), vec3(0.66, 0.64, 0.67), lampOn);
                vec3 warmLitCap = vec3(1.07, 1.01, 0.94) * mix(0.90, 1.03, warmth);
                vec3 lightCap = mix(darkAmbCap, warmLitCap, smoothstep(0.04, 0.92, pow(lamp, 0.72)) * clamp(filament, 0.0, 1.35));
                float capLightWeight = mix(1.0, clamp(Scene.z * 1.15, 0.0, 1.0), lampOn);
                vec3 capFactor = mix(vec3(1.0), lightCap, capLightWeight);
                if (nightDark > 0.0001) {
                    vec3 moonShadowCap = vec3(0.45, 0.54, 0.70) + vec3(0.13, 0.16, 0.22) * moon.y;
                    vec3 moonPaneCap = vec3(0.99, 1.08, 1.24);
                    vec3 moonCapFactor = mix(moonShadowCap, moonPaneCap, clamp(moon.x, 0.0, 1.0));
                    capFactor = mix(capFactor, moonCapFactor, nightDark);
                }
                capCol *= capFactor;
                fragColor = vec4(capCol * vertexColor.rgb, capMask * vertexColor.a);
                return;
            }
            if (face <= 0.0) {
                if (docket) {
                    // Slim double stationery hairline rule (<= 3.3px from paper edge; zero inward alcoves or spine shadow)
                    vec2 dq = faceP - faceSize * 0.5;
                    vec2 dhOuter = max(vec2(4.0), faceSize * 0.5 - vec2(2.1));
                    vec2 dhInner = max(vec2(3.0), faceSize * 0.5 - vec2(3.3));
                    float dSlimOuter = box(dq, dhOuter, 0.9);
                    float dSlimInner = box(dq, dhInner, 0.7);
                    ink = max(softStroke(dSlimOuter, 0.21) * 0.84, softStroke(dSlimInner, 0.16) * 0.56);
                } else {
                    float frameReveal = 1.0 - smoothstep(0.32, 0.72, foldT);
                    ink = frameReveal > 0.01 ? dossierTripleFrame(faceP, faceSize, 5.2) * frameReveal : 0.0;
                    // Subtle book-spine gutter shadow along the left margin of the right dossier page
                    float spineGutter = exp(-max(0.0, faceP.x) * 0.075) * 0.065 * (1.0 - foldT);
                    stock -= vec3(spineGutter, spineGutter * 0.95, spineGutter * 0.85);
                }
            } else {
                stock *= (middle <= 0.0) ? 0.87 : 0.75;
                ink = 0.0;
            }
        }

        // Cotton-rag paper fibers, subtle tea-stain foxing patches & aged burnt-umber edge patina
        float pulp = 0.0;
        if (!fastMode) {
            float seedOff = float(Variant & 31) * 7.13;
            pulp = (noise(p * 4.2 + seedOff) - 0.5) * 0.042
                 + (noise(p * 0.24 + seedOff) - 0.5) * 0.030
                 + (noise(p * 0.055 + seedOff) - 0.5) * 0.036;
            if (ticket) {
                float crease = abs(p.y - size.y * 0.58 - p.x * 0.045 - 1.8 * noise(p * 0.08 + seedOff));
                pulp -= 0.032 * exp(-crease * 0.75);
                float stain = smoothstep(0.66, 0.86, noise(p * 0.065 + vec2(seedOff, 3.4)));
                pulp -= stain * (Shape == 16 ? 0.025 : 0.048);
            }
        }
        float edgeAge = exp(-max(0.0, -d) * 0.52);
        vec3 agedStock = stock + pulp - edgeAge * (Shape == 16 ? vec3(0.05, 0.04, 0.04) : vec3(0.088, 0.092, 0.092));
        color = mix(agedStock, rule, clamp(ink, 0.0, 1.0) * 0.88);
        if (Shape == 16 && ink > 0.01) {
            // Metallic gold-foil gleam on Pullman burgundy tickets under the top-left lamp
            color += vec3(0.18, 0.13, 0.05) * ink * lamp * filament;
        }
        if (Shape != 20) {
            color += Scene.w * mix(vec3(0.032, 0.044, 0.068), vec3(0.045, 0.038, 0.024), lampOn);
        }
    }

    float cover = aa(d);
    float shadowFalloff = (Shape == 24) ? 0.82 : (metal ? 0.88 : 1.32);
    float shadowStrength = (Shape == 17) ? 0.62 : (Shape == 24 ? 0.44 : 0.52);
    float shadow = (customShadow >= 0.0) ? customShadow : exp(-max(d, 0.0) * shadowFalloff) * shadowStrength;
    float opacity = cover + (1.0 - cover) * shadow;

    // Softly scattered incandescent reading-lamp illumination across the desk & dossier (plunges into deep nocturnal shadow when off)
    vec3 nocturnalOffAmb = (Shape == 16)
            ? vec3(0.145, 0.155, 0.235)
            : ((Shape >= 14 && Shape <= 17) ? vec3(0.092, 0.118, 0.185) : vec3(0.105, 0.130, 0.198));
    vec3 darkAmbient = mix(nocturnalOffAmb, vec3(0.66, 0.64, 0.67), lampOn);
    vec3 warmLit = vec3(1.07, 1.01, 0.94) * mix(0.90, 1.03, warmth);
    vec3 lighting = mix(darkAmbient, warmLit, smoothstep(0.04, 0.92, pow(lamp, 0.72)) * clamp(filament, 0.0, 1.35));
    float sceneLightWeight = mix(1.0, clamp(Scene.z * 1.15, 0.0, 1.0), lampOn);
    vec3 finalLightFactor = mix(vec3(1.0), lighting, sceneLightWeight);
    if (docket) {
        vec2 paperUV = (Bounds.xy + p) / max(vec2(1.0), Scene.xy);
        vec2 offset = (paperUV - vec2(0.30, 0.20)) / vec2(0.76, 0.78);
        float pool = exp(-dot(offset, offset));
        vec3 ambient = vec3(0.87, 0.875, 0.89);
        vec3 readingLight = vec3(0.955, 0.945, 0.925) + vec3(0.115, 0.095, 0.062) * pool;
        finalLightFactor = mix(ambient, readingLight, Scene.z);
    } else if (nightDark > 0.0001) {
        bool dossierPaperSurface = (Shape == 20 || Shape == 23 || Shape == 24 || Shape == 25);
        bool rosterTicketSurface = (Shape >= 14 && Shape <= 17);
        vec3 moonShadow;
        vec3 moonPane;
        if (dossierPaperSurface) {
            // High-contrast Pullman carriage window projection on dossier paper + directional handoff pre-glow/afterglow
            moonShadow = vec3(0.45, 0.54, 0.70) + vec3(0.13, 0.16, 0.22) * moon.y;
            moonPane = vec3(0.99, 1.08, 1.24);
        } else if (rosterTicketSurface) {
            moonShadow = ((Shape == 16) ? vec3(0.21, 0.23, 0.34) : vec3(0.14, 0.18, 0.28)) + vec3(0.05, 0.07, 0.11) * moon.y;
            moonPane = (Shape == 16) ? vec3(0.46, 0.52, 0.70) : vec3(0.32, 0.39, 0.54);
        } else if (Shape == 22) {
            moonShadow = vec3(0.36, 0.43, 0.58) + vec3(0.10, 0.13, 0.18) * moon.y;
            moonPane = vec3(0.86, 0.95, 1.10);
        } else {
            moonShadow = vec3(0.21, 0.27, 0.39) + vec3(0.08, 0.11, 0.17) * moon.y;
            moonPane = vec3(0.68, 0.78, 0.98);
        }
        vec3 moonFactor = mix(moonShadow, moonPane, clamp(moon.x, 0.0, 1.0));
        finalLightFactor = mix(finalLightFactor, moonFactor, nightDark);
    }
    color *= finalLightFactor;

    vec3 shadowTint = vec3(0.052, 0.034, 0.020);
    vec3 rgb = mix(shadowTint, color, cover / max(opacity, 0.0001));
    fragColor = vec4(rgb * vertexColor.rgb, opacity * vertexColor.a);
}
