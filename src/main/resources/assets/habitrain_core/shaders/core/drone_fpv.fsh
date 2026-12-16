#version 150

uniform vec4 ColorModulator;
uniform float Time;
uniform float SignalNoise;
uniform float DangerPulse;
uniform float BootProgress;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

void main() {
    vec2 uv = texCoord0;
    vec2 centered = uv * 2.0 - 1.0;
    float r2 = dot(centered, centered);

    // Clear central piloting aperture (0..0.55) with nocturnal brass periscope optical glass vignette at edges
    float vignette = smoothstep(0.54, 1.84, r2);

    // Subtle brass optical calibration frame ticks in peripheral visor corners
    vec2 absC = abs(centered);
    float cornerBand = step(0.865, max(absC.x, absC.y)) * (1.0 - step(0.878, max(absC.x, absC.y)));
    float cornerMask = cornerBand * step(0.73, min(absC.x, absC.y)) * 0.34;

    // Fine 2700K tungsten-phosphor optical scanlines (calm at zero noise, intensify smoothly with RF SignalNoise)
    float scanline = 0.5 + 0.5 * sin(gl_FragCoord.y * 2.2 - Time * 10.0);
    float scanAlpha = scanline * (0.020 + 0.075 * SignalNoise);

    // Weak-signal / low-battery / signal-lost RF band tear & grain (clamped to 0 by Java caller under F6 lowMotion)
    float frame = floor(Time * 24.0);
    float band = floor(uv.y * 44.0);
    float bandHit = step(1.0 - SignalNoise * 0.64, hash12(vec2(band, frame)));
    float snow = hash12(floor(gl_FragCoord.xy * 0.5) + vec2(frame * 13.7, frame * 5.3));
    float staticAlpha = SignalNoise * (0.14 * snow + 0.32 * bandHit * snow);

    // Boot / recall horizontal mechanical brass iris shutter
    float openHalf = max(0.002, BootProgress * 0.52);
    float distY = abs(uv.y - 0.5);
    float shutterMask = smoothstep(openHalf - 0.018, openHalf + 0.004, distY) * (1.0 - step(0.995, BootProgress));
    float beamLine = exp(-abs(distY - openHalf) * 110.0) * (1.0 - step(0.995, BootProgress));

    vec3 brassTint = vec3(0.816, 0.651, 0.345);     // #D0A658 Antique Brushed Brass
    vec3 champagneTint = vec3(0.957, 0.847, 0.580); // #F4D894 Champagne Brass Hi
    vec3 dangerTint = vec3(0.910, 0.416, 0.392);    // #E86A64 Signal Vermilion
    vec3 midnightGlass = vec3(0.024, 0.039, 0.078); // #060A14 Midnight Obsidian Glass
    vec3 baseCol = mix(midnightGlass, dangerTint * 0.44, DangerPulse * vignette);

    vec3 rgb = baseCol * vignette * 0.58;
    rgb += brassTint * (scanAlpha * 0.38 + cornerMask * 0.92);
    rgb += champagneTint * (beamLine * 0.88 + staticAlpha * 0.82);
    rgb += dangerTint * (DangerPulse * smoothstep(0.62, 1.62, r2) * 0.42);
    rgb = mix(rgb, vec3(0.016, 0.024, 0.048), shutterMask * 0.94);

    float alpha = clamp(
            vignette * 0.44 + scanAlpha + staticAlpha + cornerMask * 0.52
            + shutterMask * 0.94 + beamLine * 0.68 + DangerPulse * vignette * 0.34,
            0.0, 0.95
    );
    fragColor = vec4(rgb, alpha * vertexColor.a) * ColorModulator;
}
