#version 150

// Analytic PBR surfaces for Midnight Sleeper Conductor Confidential Dossier.
// Signed distances are in GUI units; negative distances lie inside the solid.
uniform int Shape;
uniform int Variant;
uniform vec4 Bounds;
uniform vec4 Scene;      // (screenW, screenH, lightStrength, hoverBoost)
uniform vec4 LampState;  // (lampX, lampY, filamentIntensity, warmth)
uniform vec4 BeamDir;    // (beamDirX, beamDirY, baseDesignX, baseDesignY)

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

// Topologically closed continuous 2D SDF triple Art Deco dossier border with Cove Fillets & smooth midpoint indents.
float dossierTripleFrame(vec2 p, vec2 size, float inset) {
    vec2 q = p - size * 0.5;
    vec2 h = max(vec2(8.0), size * 0.5 - vec2(inset));
    float rCove = clamp(min(size.x, size.y) * 0.060, 6.8, 12.8);
    float peakR = clamp(min(size.x, size.y) * 0.042, 4.8, 9.0);
    vec2 aq = abs(q);
    float dCorner = length(aq - h);

    // Bottom center inward rounded 45-deg alcove (top border stays clean for 3D brass clipboard clamp)
    vec2 bOff = vec2(q.x, q.y - h.y);
    vec2 bRot = vec2(bOff.x + bOff.y, bOff.x - bOff.y) * 0.70710678;
    float dBotIndent = box(bRot, vec2(peakR), 1.35);

    // Left & right midpoint inward rounded 45-deg alcoves
    vec2 sOff = vec2(aq.x - h.x, q.y);
    vec2 sRot = vec2(sOff.x + sOff.y, sOff.x - sOff.y) * 0.70710678;
    float dSideIndent = box(sRot, vec2(peakR * 0.90), 1.35);

    // Single closed continuous distance field -> all 3 parallel level-set contours bend seamlessly with zero breaks
    float dBase = box(q, h, 0.95);
    dBase = smax(dBase, rCove - dCorner, 0.65);
    dBase = smax(dBase, -dBotIndent, 0.65);
    dBase = smax(dBase, -dSideIndent, 0.65);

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

// Wide-angle directional reading-lamp spotlight (55-deg half-angle cosine feather) + 92%-diagonal diffuse pool (~70% screen lit).
float evalLampBeamField(vec2 screenPos, vec2 lampOrigin, vec2 beamDir, vec2 screenSize) {
    float diag = max(200.0, length(screenSize));
    float reachRadius = diag * 0.92;
    vec2 delta = screenPos - lampOrigin;
    float dist = length(delta);
    vec2 dir = dist > 0.5 ? (delta / dist) : beamDir;
    float cosTheta = dot(dir, beamDir);

    float cone = pow(smoothstep(0.36, 0.88, cosTheta), 1.08);
    float normD = dist / reachRadius;
    float spotFalloff = (1.0 / (1.0 + normD * normD * 2.25)) * (1.0 - smoothstep(0.62, 1.00, normD));
    float diffusePool = pow(1.0 - smoothstep(0.0, 0.96, normD), 1.65) * (0.20 + 0.80 * smoothstep(0.24, 0.80, cosTheta));
    return clamp(cone * spotFalloff * 0.84 + diffusePool * 0.30, 0.0, 1.0);
}

vec3 walnutDesk(vec2 designPos, vec2 lampDesign, float lampCone, float filament, float warmth) {
    // Horizontal American walnut planks with cathedral heartwood grain and fine dark pores
    float bend = 18.0 * noise(designPos * vec2(0.0018, 0.0075))
               + 5.4 * noise(designPos * vec2(0.0065, 0.028));
    float grainY = designPos.y + bend + 1.4 * sin(designPos.x * 0.006 + designPos.y * 0.017);
    float cathedral = noise(vec2(designPos.x * 0.0026, grainY * 0.044));
    float latewood = smoothstep(0.42, 0.85, noise(vec2(designPos.x * 0.011, grainY * 0.26)));
    float fiber = noise(vec2(designPos.x * 0.055, grainY * 0.92));
    float pores = smoothstep(0.64, 0.91, noise(vec2(designPos.x * 0.19, grainY * 1.45)));

    vec3 darkWalnut = vec3(0.145, 0.076, 0.044);
    vec3 warmHeart = vec3(0.355, 0.196, 0.114);
    vec3 wood = mix(darkWalnut, warmHeart, cathedral);
    wood = mix(wood, wood * vec3(0.66, 0.60, 0.56), latewood * 0.62);
    wood += (fiber - 0.5) * vec3(0.055, 0.038, 0.024);
    wood -= pores * vec3(0.045, 0.030, 0.020);

    // Subtle plank seam line near bottom/top edges
    float plankSeam = exp(-abs(mod(designPos.y + 42.0, 290.0) - 145.0) * 1.6);
    wood *= 1.0 - 0.16 * plankSeam;

    // Physical incandescent reading-lamp illumination & satin varnish wood reflection
    float directPool = pow(lampCone, 1.35) * filament;
    float widePool = pow(lampCone, 0.65) * filament;
    vec3 warmBeam = vec3(0.58, 0.39, 0.19) * warmth;
    float varnish = pow(lampCone, 2.4) * (0.72 + 0.55 * fiber) * filament;

    vec3 litWood = wood * (0.24 + 0.92 * widePool)
                 + warmBeam * directPool * (0.76 + 0.24 * cathedral)
                 + vec3(0.36, 0.24, 0.11) * varnish;

    // Double-layer elliptical contact umbra + directional penumbra directly beneath the 3D brass lamp base
    vec2 baseCenter = BeamDir.zw;
    vec2 baseDelta = (designPos - baseCenter) / vec2(104.0, 82.0);
    float baseContact = 1.0 - smoothstep(0.86, 1.06, length(baseDelta));
    vec2 penOffset = normalize(vec2(max(0.25, BeamDir.x), max(0.25, BeamDir.y))) * 26.0;
    vec2 penDelta = (designPos - (baseCenter + penOffset)) / vec2(138.0, 110.0);
    float basePenumbra = 1.0 - smoothstep(0.68, 1.28, length(penDelta));
    litWood *= clamp(1.0 - 0.66 * baseContact - 0.29 * basePenumbra, 0.08, 1.0);

    // Far-plane 4-corner walnut-desk vignette reinforcing 3-layer spatial depth
    vec2 normUv = clamp(designPos / vec2(1600.0, 900.0), 0.0, 1.0);
    vec2 cornerVec = (normUv - vec2(0.50, 0.50)) * vec2(2.06, 2.04);
    float fourCornerDark = smoothstep(0.66, 1.48, length(cornerVec));
    float farEdgeDark = smoothstep(0.30, 1.22, length((normUv - vec2(0.16, 0.16)) * vec2(1.04, 0.96)));
    litWood *= 1.0 - 0.30 * fourCornerDark - 0.20 * farEdgeDark;
    return litWood;
}

vec3 flatBrassFallback(vec2 p, float height, float lamp) {
    vec3 n = normalize(vec3(-dFdx(height) / max(fwidth(p.x), 0.08), dFdy(height) / max(fwidth(p.y), 0.08), 1.0));
    float tarnish = noise(p * 0.07) * 0.62 + noise(p * 0.44) * 0.38;
    float scratches = noise(p * vec2(0.46, 4.7));
    vec3 base = mix(vec3(0.39, 0.28, 0.14), vec3(0.68, 0.52, 0.28), tarnish);
    vec3 r = reflect(vec3(0.0, 0.0, -1.0), n);
    float shine = exp(-2.2 * pow((r.x + 0.34) / 0.72, 2.0) - 2.4 * pow((r.y + 0.68) / 0.58, 2.0));
    float diffuse = 0.55 + 0.52 * max(dot(n, normalize(vec3(-0.48, -0.70, 0.78))), 0.0);
    return base * diffuse + shine * vec3(0.74, 0.60, 0.34) * (0.45 + 0.55 * lamp)
            + (scratches - 0.5) * 0.045 + Scene.w * 0.11;
}

void main() {
    vec2 size = Bounds.zw;
    vec2 uv = texCoord0;
    vec2 p = uv * size;
    vec2 c = p - size * 0.5;
    vec2 screen = deskPosition;
    float scale = max(0.05, min(Scene.x / 1600.0, Scene.y / 900.0));

    // Unified physical lamp vector & 70%-screen-coverage directional spotlight cone from the live 3D brass desk lamp
    vec2 lampOrigin = LampState.xy;
    float filament = max(0.15, LampState.z);
    float warmth = clamp(LampState.w, 0.6, 1.4);
    vec2 beamDir = length(BeamDir.xy) > 0.01 ? normalize(BeamDir.xy) : vec2(0.84, 0.54);
    float lamp = evalLampBeamField(screen, lampOrigin, beamDir, Scene.xy);
    vec2 lightDir2D = length(screen - lampOrigin) > 0.5 ? normalize(lampOrigin - screen) : -beamDir;

    if (Shape == 0) {
        vec2 designPos = screen / scale;
        vec2 lampDesign = lampOrigin / scale;
        vec3 wood = walnutDesk(designPos, lampDesign, lamp, filament, warmth);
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
        vec2 hide = p + 1.5 * vec2(noise(p * 0.52), noise(p * 0.61 + 19.0));
        float p0 = 0.54 * noise(hide * vec2(1.45, 2.75)) + 0.29 * noise(hide * 0.85) + 0.17 * noise(p * 4.2);
        float px = 0.54 * noise((hide + vec2(0.45, 0.0)) * vec2(1.45, 2.75)) + 0.29 * noise((hide + vec2(0.45, 0.0)) * 0.85);
        float py = 0.54 * noise((hide + vec2(0.0, 0.45)) * vec2(1.45, 2.75)) + 0.29 * noise((hide + vec2(0.0, 0.45)) * 0.85);
        vec2 pebbleGrad = vec2(p0 - px, p0 - py) * 3.4;
        float bump = clamp(dot(pebbleGrad, lightDir2D), -0.35, 0.45);

        color = mix(vec3(0.068, 0.102, 0.164), vec3(0.168, 0.226, 0.318), p0);
        color += bump * vec3(0.055, 0.062, 0.072) * (0.45 + 0.75 * lamp * filament);
        color += pow(lamp, 1.5) * filament * vec3(0.072, 0.054, 0.032) * (0.6 + 0.6 * p0);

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
            fragColor = vec4(color * mix(vec3(0.62, 0.61, 0.64), vec3(1.14, 1.06, 0.96), lamp * filament),
                             vertexColor.a * (0.55 + 0.45 * edgeFade));
            return;
        } else if (Shape == 13) {
            // Active category Royal Navy ribbed grosgrain swallowtail silk ribbon bookmark
            d = max(d, abs(c.y) * -0.68 + size.y * 0.34 - p.x);
            float ribs = 0.84 + 0.22 * sin(p.x * 5.2);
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
                float rib = 0.80 + 0.16 * sin(p.y * 5.8) + 0.05 * cos(p.x * 4.0);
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
        color = flatBrassFallback(p, relief, lamp * filament);
        if (Shape == 26 || Shape == 28) {
            // Enamel midnight-navy center inset with cast brass bevel rim
            float innerPlate = box(c, size * 0.5 - 2.6, 0.9);
            vec3 enamel = mix(vec3(0.085, 0.135, 0.225), vec3(0.145, 0.215, 0.335), Scene.w);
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
        float drySkip = smoothstep(0.20, 0.62, noise(p * 2.6) * 0.7 + noise(p * 8.5) * 0.3);
        fragColor = vec4(0.58, 0.165, 0.135, vertexColor.a * rings * (0.45 + 0.52 * drySkip));
        return;
    } else if (Shape == 29) {
        float boundary = box(c, size * 0.5 - 0.8, 1.0);
        float dry = 0.52 + 0.48 * smoothstep(0.22, 0.68, noise(p * 2.2));
        fragColor = vec4(vertexColor.rgb,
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
        float waxSpec = pow(max(dot(normalize(vec3(-waxGrad, 1.0)), normalize(vec3(-0.52, -0.62, 0.58))), 0.0), 22.0);
        float innerRing = stroke(length(c) - radius * 0.67, 0.32);
        float shade = 0.66 + 0.28 * rimBead - 0.18 * uv.y + 0.12 * innerRing;
        color = vec3(shade) + vec3(0.45, 0.40, 0.34) * waxSpec * (0.5 + 0.5 * lamp);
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

            // 70% vertical tear perforation line + top/bottom semi-circular tear notches
            float stubX = size.x * 0.70;
            float tearNotch = length(vec2(p.x - stubX, edgeY));
            d = max(d, size.y * 0.078 - tearNotch);
            float perf = length(vec2(p.x - stubX, mod(p.y, 2.5) - 1.25)) - 0.46;
            d = max(d, -perf);

            // Real pierced circular conductor punch hole (reveals leather/tickets underneath!)
            int holeMode = Variant & 3;
            vec2 holeCenter = (holeMode == 0) ? vec2(size.x * 0.81, size.y * 0.25)
                            : (holeMode == 1) ? vec2(size.x * 0.78, size.y * 0.30)
                            : (holeMode == 2) ? vec2(size.x * 0.17, size.y * 0.24)
                                              : vec2(size.x * 0.84, size.y * 0.72);
            float holeR = clamp(size.y * 0.056, 1.6, 2.8);
            float holeDist = length(p - holeCenter) - holeR;
            d = max(d, -holeDist);

            vec2 mainSize = vec2(stubX, size.y);
            vec2 stubSize = vec2(size.x - stubX, size.y);
            ink = (p.x < stubX)
                    ? decoTicketFrame(p, mainSize, 3.0, true)
                    : decoTicketFrame(p - vec2(stubX, 0.0), stubSize, 2.7, false);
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
            // 4-segment perforated & deckle-worn Art Deco supply coupon strip
            float segW = size.x * 0.25;
            float localX = mod(p.x, segW);
            float seamX = min(localX, segW - localX);
            float edgeY = min(p.y, size.y - p.y);
            // Scalloped notches at coupon corners & mid-edges
            float cornerNotch = 2.0 - length(vec2(seamX, edgeY));
            float midNotch = 1.55 - length(vec2(localX - segW * 0.5, edgeY));
            float sideScallop = 1.25 - min(p.x, size.x - p.x) + 0.45 * cos(p.y * 2.6);
            d = max(d, max(max(cornerNotch, midNotch), sideScallop));
            // Vertical perforation pinholes between the 4 coupon stubs
            if (p.x > segW * 0.5 && p.x < size.x - segW * 0.5) {
                float seamDist = abs(mod(p.x + segW * 0.5, segW) - segW * 0.5);
                float pin = length(vec2(seamDist, mod(p.y, 2.3) - 1.15)) - 0.42;
                d = max(d, -pin);
                // Organic subtle deckle tear fissure at stub seam 3 (echoing reference right-bottom torn stub)
                float tearSeam = abs(p.x - segW * 3.0 + (noise(vec2(p.y * 0.32, 4.1)) - 0.5) * 2.8);
                if (p.y < size.y * 0.36 || p.y > size.y * 0.68) {
                    d = max(d, 0.55 - tearSeam);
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
            // Shape 20: Three stacked cotton-rag dossier sheets with worn deckle nicks & triple Greek-key frame
            float deckle = (noise(p * 0.22) - 0.5) * 0.42;
            float face = box(c, size * 0.5 - 3.3, 0.65) + deckle * 0.45;
            vec2 cMid = mat2(0.9997, -0.022, 0.022, 0.9997) * (c - vec2(-0.8, 0.85));
            vec2 cBack = mat2(0.9994, 0.034, -0.034, 0.9994) * (c - vec2(1.25, 1.75));
            float middle = box(cMid, size * 0.5 - 2.2, 0.65);
            float back = box(cBack, size * 0.5 - 1.6, 0.65);
            d = min(face, min(middle, back));
            if (face <= 0.0) {
                vec2 faceP = p - vec2(3.3);
                vec2 faceSize = size - vec2(6.6);
                ink = dossierTripleFrame(faceP, faceSize, 5.2);
                // Subtle book-spine gutter shadow along the left margin of the right dossier page
                float spineGutter = exp(-max(0.0, faceP.x) * 0.075) * 0.065;
                stock -= vec3(spineGutter, spineGutter * 0.95, spineGutter * 0.85);
            } else {
                stock *= (middle <= 0.0) ? 0.87 : 0.75;
                ink = 0.0;
            }
        }

        // Cotton-rag paper fibers, subtle tea-stain foxing patches & aged burnt-umber edge patina
        float seedOff = float(Variant & 31) * 7.13;
        float pulp = (noise(p * 4.2 + seedOff) - 0.5) * 0.042
                   + (noise(p * 0.24 + seedOff) - 0.5) * 0.030
                   + (noise(p * 0.055 + seedOff) - 0.5) * 0.036;
        if (ticket) {
            float crease = abs(p.y - size.y * 0.58 - p.x * 0.045 - 1.8 * noise(p * 0.08 + seedOff));
            pulp -= 0.032 * exp(-crease * 0.75);
            float stain = smoothstep(0.66, 0.86, noise(p * 0.065 + vec2(seedOff, 3.4)));
            pulp -= stain * (Shape == 16 ? 0.025 : 0.048);
        }
        float edgeAge = exp(-max(0.0, -d) * 0.52);
        vec3 agedStock = stock + pulp - edgeAge * (Shape == 16 ? vec3(0.05, 0.04, 0.04) : vec3(0.088, 0.092, 0.092));
        color = mix(agedStock, rule, clamp(ink, 0.0, 1.0) * 0.88);
        if (Shape == 16 && ink > 0.01) {
            // Metallic gold-foil gleam on Pullman burgundy tickets under the top-left lamp
            color += vec3(0.18, 0.13, 0.05) * ink * lamp * filament;
        }
        color += Scene.w * vec3(0.045, 0.038, 0.024);
    }

    float cover = aa(d);
    float shadowFalloff = (Shape == 24) ? 0.82 : (metal ? 0.88 : 1.32);
    float shadowStrength = (Shape == 17) ? 0.62 : (Shape == 24 ? 0.44 : 0.52);
    float shadow = (customShadow >= 0.0) ? customShadow : exp(-max(d, 0.0) * shadowFalloff) * shadowStrength;
    float opacity = cover + (1.0 - cover) * shadow;

    // Wide-angle physical incandescent reading-lamp illumination across ~70% of the desk & dossier
    vec3 darkAmbient = vec3(0.60, 0.58, 0.62);
    vec3 warmLit = vec3(1.13, 1.05, 0.94) * mix(0.88, 1.04, warmth);
    vec3 lighting = mix(darkAmbient, warmLit, smoothstep(0.06, 0.88, pow(lamp, 0.78)) * clamp(filament, 0.2, 1.35));
    color *= mix(vec3(1.0), lighting, clamp(Scene.z * 1.25, 0.0, 1.0));

    vec3 shadowTint = vec3(0.052, 0.034, 0.020);
    vec3 rgb = mix(shadowTint, color, cover / max(opacity, 0.0001));
    fragColor = vec4(rgb * vertexColor.rgb, opacity * vertexColor.a);
}

