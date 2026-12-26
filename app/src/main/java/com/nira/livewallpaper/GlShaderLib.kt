package com.nira.livewallpaper

/**
 * 8-Shader OpenGL ES 2.0 Shader Library for NIRA 01 Modular Stage Engine (V3.1.2 / VC 12 — Stage-Locked Pedestal Edition).
 * Surgical Upgrade on V3.1.1 Master Baseline (Unified stage_uv across Layers 1, 2, 3.5 | <= 7 Texture Units):
 * 1. QUAD_VERT            : Shared full-screen / rect vertex shader (uRect, aPosition, aTexCoord)
 * 2. STAGE_FRAG           : Layer 1 — Unified stage_uv Cover + Gyro/Home Shift + Stage-Locked Obsidian Recess
 *                           (recess.enabled, inner=0.88, outer=1.07, darkness=0.92, desat=0.0) + Inner Bevel AO Shadow
 *                           (bevelShadowStrength=0.68, bevelShadowWidth=0.16) + Contact Shadow + Floor Bounce (0.26)
 * 3. PEDESTAL_FRAG        : Layer 2 — Unified stage_uv Back-Half Full-Rim 4-Layer Detail Ring (anchor=0.499,0.795,
 *                           RX=0.256, RY=0.0439, ringOuterScale=0.97, 60 Radial Ticks, ringGain=2.4, floorGlowCap=0.33)
 *                           + Vertical Pillar (0.10) + 18 Back Sparks + Tap/Greeting Ripple
 * 4. CHARACTER_FRAG       : Layer 3A — V3.1.1 Locked True Alpha 2.5D Everyday (<= 7 Texture Units 0..6) + Bottom-Center
 *                           Foot-Pivot 1.07x + foot-locked depth taper pinning shoes to Stage-UV pedestal center
 * 5. OES_CHAR_FRAG        : Layer 3B — Dormant Experimental 3D Filament Transparent OES Compositor (LOCKED)
 * 6. PEDESTAL_FRONT_FRAG  : Layer 3.5 — Unified stage_uv Split-Depth Front Arc using 100% identical Full-Rim 60-Tick
 *                           formula as PEDESTAL_FRAG + 14 Front Micro-Sparks (Face & Upper-Torso Clear Mask 100%)
 * 7. HOLO_HUD_FRAG        : Layer 4A — Frameless Digital Hologram HUD + Upper Unlock Greeting Strip Fade (LOCKED)
 * 8. ENERGY_BAR_FRAG      : Layer 4B — Raised Bottom Energy Bar (bottom_raised @ 2.2%, H=0.004) (LOCKED)
 */
object GlShaderLib {

    const val QUAD_VERT = """
attribute vec2 aPosition;
attribute vec2 aTexCoord;
uniform vec4 uRect;
varying vec2 vTexCoord;
void main() {
    vec2 pos = vec2(
        mix(uRect.x, uRect.z, aPosition.x),
        mix(uRect.y, uRect.w, aPosition.y)
    );
    vTexCoord = aTexCoord;
    gl_Position = vec4(pos, 0.0, 1.0);
}
"""

    // V3.2.0 -> V3.5.9 Hybrid OpenGL / Frame-Driven Fast Path Layer 1: External OES Video Stage (1 Sampler on Unit 7 <= 8)
    const val STAGE_VIDEO_OES_FRAG = """#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vTexCoord;
uniform samplerExternalOES uVideoTex;
uniform mat4 uVideoTexMatrix;
uniform vec2 uStageUvScale;
uniform vec2 uStageShift;
uniform vec2 uPedestalCenter;
uniform float uPedestalRadiusX;
uniform float uPedestalRadiusY;
uniform float uRecessEnabled;
uniform float uRecessInner;
uniform float uRecessOuter;
uniform float uRecessDarkness;
uniform float uRecessDesat;
uniform float uBevelShadowStrength;
uniform float uBevelShadowWidth;
uniform vec3 uAuraColor;
uniform float uChargeBlend;
uniform float uFloorBounce;
uniform float uContactShadowAlpha;
uniform float uShowCharacter;
uniform float uPedestalFxEnabled;
uniform float uStageRingDim;
uniform float uAmoledDim;
uniform float uNightDim;
uniform vec3 uFilterTint;
uniform float uFilterStrength;
uniform float uLoopSeamFade;
uniform float uReadabilityScrim;
uniform float uColorGradeMode;

void main() {
    vec2 stageUv = (vTexCoord - 0.5) * uStageUvScale + 0.5 + uStageShift;
    vec2 clampedUv = clamp(stageUv, 0.0, 1.0);
    vec2 vidUv = (uVideoTexMatrix * vec4(clampedUv.x, 1.0 - clampedUv.y, 0.0, 1.0)).xy;
    vec3 col = texture2D(uVideoTex, clamp(vidUv, 0.0, 1.0)).rgb;

    if (uFilterStrength > 0.005) {
        col = mix(col, col * 0.65 + uFilterTint * 0.45, clamp(uFilterStrength, 0.0, 0.55));
    }

    if (uPedestalFxEnabled > 0.5) {
        vec2 p = vec2(
            (stageUv.x - uPedestalCenter.x) / max(uPedestalRadiusX, 0.05),
            (stageUv.y - uPedestalCenter.y) / max(uPedestalRadiusY, 0.005)
        );
        float d = length(p);
        float luma = dot(col, vec3(0.299, 0.587, 0.114));

        // Gentle pedestal grounding strictly when overlaying active character on Hybrid Video
        if (uRecessEnabled > 0.5 && uShowCharacter > 0.5) {
            float recessMask = 1.0 - smoothstep(uRecessInner, uRecessOuter, d);
            vec3 recessBase = mix(col, vec3(luma), clamp(uRecessDesat, 0.0, 1.0));
            vec3 darkPad = recessBase * (1.0 - clamp(uRecessDarkness * 0.45, 0.0, 1.0));
            col = mix(col, darkPad, recessMask * 0.65);
        }
        if (uBevelShadowStrength > 0.005 && uShowCharacter > 0.5) {
            float bw = max(uBevelShadowWidth, 0.02);
            float rimBand = exp(-pow((d - 0.98) / bw, 2.0));
            col *= (1.0 - clamp(rimBand * uBevelShadowStrength * 0.42, 0.0, 0.60));
        }

        float outerDim = clamp(uStageRingDim, 0.0, 1.0);
        if (outerDim > 0.005) {
            col *= (1.0 - outerDim * 0.45);
        }

        vec2 footL = vec2((p.x + 0.16) / 0.24, (p.y + 0.04) / 0.20);
        vec2 footR = vec2((p.x - 0.16) / 0.24, (p.y + 0.04) / 0.20);
        float shadowL = exp(-dot(footL, footL) * 2.2);
        float shadowR = exp(-dot(footR, footR) * 2.2);
        float shadowCore = exp(-d * d * 5.2) * 0.62;
        float contactShadow = clamp(max(max(shadowL, shadowR), shadowCore), 0.0, 1.0) * uContactShadowAlpha * uShowCharacter;
        col *= (1.0 - contactShadow);

        float outerRimBounce = smoothstep(0.84, 1.08, d) * smoothstep(1.88, 1.04, d);
        float bounceBoost = 1.0 + 0.45 * uChargeBlend;
        col += uAuraColor * outerRimBounce * uFloorBounce * 0.65 * bounceBoost * uShowCharacter;
    }

    // Queue 9B-1 Live AMOLED Black Crush & Color Grade (0 samplers, 0 re-encoding)
    if (uColorGradeMode > 0.5) {
        float gLuma = dot(col, vec3(0.299, 0.587, 0.114));
        if (uColorGradeMode < 1.5) {
            // 1: AMOLED_NOIR — crush shadows to true #000000 with crisp highlight contrast
            float crush = smoothstep(0.06, 0.22, gLuma);
            col = clamp(col * crush * 1.08, 0.0, 1.0);
        } else if (uColorGradeMode < 2.5) {
            // 2: CYBER_CYAN — cool teal highlights + deep obsidian shadows
            col = mix(col, vec3(col.r * 0.80, col.g * 1.04 + 0.02, col.b * 1.14 + 0.03), 0.55);
        } else if (uColorGradeMode < 3.5) {
            // 3: WARM_SUNSET — warm golden amber highlights + twilight shadows
            col = mix(col, vec3(col.r * 1.14 + 0.03, col.g * 0.98 + 0.01, col.b * 0.82), 0.55);
        } else {
            // 4: MONOCHROME_FILM — crisp filmic monochrome S-curve
            float film = smoothstep(0.04, 0.96, gLuma);
            col = vec3(film * 0.96, film * 0.97, film);
        }
    }

    // Queue 9B-1 Independent Top/Bottom Readability Scrim (0..40%, keeps center subject untouched)
    float scrimAmt = clamp(uReadabilityScrim, 0.0, 0.40);
    if (scrimAmt > 0.002) {
        float topEdge = smoothstep(0.24, 0.0, vTexCoord.y);
        float botEdge = smoothstep(0.76, 1.0, vTexCoord.y);
        col *= (1.0 - max(topEdge, botEdge) * scrimAmt);
    }

    if (uLoopSeamFade > 0.005) {
        col *= (1.0 - clamp(uLoopSeamFade, 0.0, 0.45));
    }
    col *= mix(1.0, 0.68, uAmoledDim);
    col = mix(col, vec3(0.0), clamp(uNightDim, 0.0, 0.85));
    gl_FragColor = vec4(col, 1.0);
}
"""

    const val STAGE_FRAG = """
precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uStageTex;
uniform sampler2D uStageBlurTex;
uniform float uHomeBlurProgress;
uniform float uHomeDimAlpha;
uniform vec2 uStageUvScale;
uniform vec2 uStageShift;
uniform vec2 uPedestalCenter;
uniform float uPedestalRadiusX;
uniform float uPedestalRadiusY;
uniform float uRecessEnabled;
uniform float uRecessInner;
uniform float uRecessOuter;
uniform float uRecessDarkness;
uniform float uRecessDesat;
uniform float uBevelShadowStrength;
uniform float uBevelShadowWidth;
uniform vec3 uAuraColor;
uniform float uChargeBlend;
uniform float uFloorBounce;
uniform float uContactShadowAlpha;
uniform float uShowCharacter;
uniform float uPedestalFxEnabled;
uniform float uStageRingDim;
uniform float uAmoledDim;
uniform float uNightDim;
uniform vec3 uAmbientTint;
uniform float uAmbientStrength;
uniform float uReadabilityScrim;
uniform float uColorGradeMode;

void main() {
    // V3.1.2 Unified Stage-Texture UV Transform + V3.5.0 Pre-Blurred Home Crossfade (0% Real-Time Blur Cost)
    vec2 stageUv = (vTexCoord - 0.5) * uStageUvScale + 0.5 + uStageShift;
    vec2 clampedStageUv = clamp(stageUv, 0.0, 1.0);
    vec3 crispCol = texture2D(uStageTex, clampedStageUv).rgb;
    float blurMix = clamp(uHomeBlurProgress, 0.0, 1.0);
    vec3 col = crispCol;
    if (blurMix > 0.005) {
        vec3 blurCol = texture2D(uStageBlurTex, clampedStageUv).rgb;
        col = mix(crispCol, blurCol, blurMix);
        if (uHomeDimAlpha > 0.005) {
            col *= (1.0 - clamp(uHomeDimAlpha, 0.0, 0.85) * blurMix);
        }
    }

    if (uPedestalFxEnabled > 0.5) {
        vec2 p = vec2(
            (stageUv.x - uPedestalCenter.x) / max(uPedestalRadiusX, 0.05),
            (stageUv.y - uPedestalCenter.y) / max(uPedestalRadiusY, 0.005)
        );
        float d = length(p);
        float luma = dot(col, vec3(0.299, 0.587, 0.114));

        // Stage-Locked Obsidian Recess Mask driven by stage.json (recess.enabled, inner=0.88, outer=1.07, darkness=0.92, desat=0.0)
        float recessMask = 0.0;
        if (uRecessEnabled > 0.5) {
            recessMask = 1.0 - smoothstep(uRecessInner, uRecessOuter, d);
            vec3 recessBase = mix(col, vec3(luma), clamp(uRecessDesat, 0.0, 1.0));
            vec3 darkPad = recessBase * (1.0 - clamp(uRecessDarkness, 0.0, 1.0));
            vec3 obsidianPad = mix(darkPad, vec3(0.032, 0.036, 0.044), 0.25);
            col = mix(col, obsidianPad, recessMask);
        }

        // Inner Bevel AO Shadow (bevelShadowStrength=0.68, bevelShadowWidth=0.16) grounding pedestal pit into metal floor
        if (uBevelShadowStrength > 0.005) {
            float bw = max(uBevelShadowWidth, 0.02);
            float rimBand = exp(-pow((d - 0.98) / bw, 2.0));
            float innerLip = smoothstep(1.06, 0.88, d) * smoothstep(0.56, 0.98, d);
            float topBias = 0.72 + 0.28 * clamp(-p.y / max(d, 0.001), -0.4, 1.0);
            float bevelAo = clamp(max(rimBand * 0.88, innerLip * 0.95) * topBias * uBevelShadowStrength, 0.0, 0.92);
            col *= (1.0 - bevelAo);
        }

        // Optional Outer Gunmetal Stage Dimmer (Default 0% in 2.5D Everyday; 88% in AMOLED; 70% in 3D Lab)
        float outerMask = 1.0 - recessMask;
        float outerDim = clamp(uStageRingDim, 0.0, 1.0);
        if (outerDim > 0.005) {
            vec3 gunmetalOuter = vec3(0.036, 0.046, 0.064) * (0.45 + 0.55 * luma);
            vec3 desatOuter = mix(vec3(luma * 0.34), gunmetalOuter, 0.65);
            col = mix(col, desatOuter, outerDim * outerMask * 0.82);
        }

        // Dual-Foot Grounding Contact Shadow locked directly to pedestal center in stage_uv (contactShadowAlpha = 0.52)
        vec2 footL = vec2((p.x + 0.16) / 0.24, (p.y + 0.04) / 0.20);
        vec2 footR = vec2((p.x - 0.16) / 0.24, (p.y + 0.04) / 0.20);
        float shadowL = exp(-dot(footL, footL) * 2.2);
        float shadowR = exp(-dot(footR, footR) * 2.2);
        float shadowCore = exp(-d * d * 5.2) * 0.62;
        float contactShadow = clamp(max(max(shadowL, shadowR), shadowCore), 0.0, 1.0) * uContactShadowAlpha * uShowCharacter;
        col *= (1.0 - contactShadow);

        // Localized Pedestal Floor Bounce reflecting live battery color onto outer walkway rim (floorBounce = 0.26)
        float outerRimBounce = smoothstep(0.84, 1.08, d) * smoothstep(1.88, 1.04, d);
        float padInnerBounce = exp(-d * d * 2.1) * 0.42;
        float bounceBoost = 1.0 + 0.45 * uChargeBlend;
        col += uAuraColor * (outerRimBounce * 0.92 + padInnerBounce) * uFloorBounce * bounceBoost;

        // V3.4.4 Soft 4-Time-of-Day Ambient Tint strictly on Layer 1 Stage (never tints character face!)
        float ambMask = smoothstep(1.00, 0.05, vTexCoord.y) * clamp(uAmbientStrength, 0.0, 0.35);
        col = mix(col, col * (0.78 + 0.44 * uAmbientTint) + uAmbientTint * 0.06, ambMask);
    }

    // Queue 9B-1 Live AMOLED Black Crush & Color Grade (0 samplers)
    if (uColorGradeMode > 0.5) {
        float gLuma = dot(col, vec3(0.299, 0.587, 0.114));
        if (uColorGradeMode < 1.5) {
            float crush = smoothstep(0.06, 0.22, gLuma);
            col = clamp(col * crush * 1.08, 0.0, 1.0);
        } else if (uColorGradeMode < 2.5) {
            col = mix(col, vec3(col.r * 0.80, col.g * 1.04 + 0.02, col.b * 1.14 + 0.03), 0.55);
        } else if (uColorGradeMode < 3.5) {
            col = mix(col, vec3(col.r * 1.14 + 0.03, col.g * 0.98 + 0.01, col.b * 0.82), 0.55);
        } else {
            float film = smoothstep(0.04, 0.96, gLuma);
            col = vec3(film * 0.96, film * 0.97, film);
        }
    }

    // Queue 9B-1 Independent Top/Bottom Readability Scrim (0..40%, keeps center subject untouched)
    float scrimAmt = clamp(uReadabilityScrim, 0.0, 0.40);
    if (scrimAmt > 0.002) {
        float topEdge = smoothstep(0.24, 0.0, vTexCoord.y);
        float botEdge = smoothstep(0.76, 1.0, vTexCoord.y);
        col *= (1.0 - max(topEdge, botEdge) * scrimAmt);
    }

    // Optional AMOLED power-save & Auto Night True-Black #000000 dimming
    col *= mix(1.0, 0.68, uAmoledDim);
    col = mix(col, vec3(0.0), clamp(uNightDim, 0.0, 0.85));
    gl_FragColor = vec4(col, 1.0);
}
"""

    const val PEDESTAL_FRAG = """
precision highp float;
varying vec2 vTexCoord;
uniform float uTime;
uniform float uPhase;
uniform float uAspect;
uniform vec2 uStageUvScale;
uniform vec2 uStageShift;
uniform vec2 uPedestalCenter;
uniform float uPedestalRadiusX;
uniform float uPedestalRadiusY;
uniform float uRingOuterScale;
uniform float uTickCount;
uniform vec3 uAuraColor;
uniform float uChargeBlend;
uniform float uLowBatPulse;
uniform float uFloorGlowCap;
uniform float uRingGain;
uniform float uPillarStrength;
uniform float uSparkSize;
uniform float uSparkIntensity;
uniform float uTapAge;

float hash11(float p) {
    return fract(sin(p * 127.1 + 311.7) * 43758.5453123);
}

void main() {
    // V3.1.2 Unified Stage-Texture UV Transform (100% pixel-locked to STAGE_FRAG & PEDESTAL_FRONT_FRAG)
    vec2 stageUv = (vTexCoord - 0.5) * uStageUvScale + 0.5 + uStageShift;
    vec2 p = vec2(
        (stageUv.x - uPedestalCenter.x) / max(uPedestalRadiusX, 0.05),
        (stageUv.y - uPedestalCenter.y) / max(uPedestalRadiusY, 0.005)
    );
    float rRaw = length(p);
    float r = rRaw / max(uRingOuterScale, 0.50);
    float angle = atan(p.y, p.x);

    // Split-Depth Back Half Weighting (complements PEDESTAL_FRONT_FRAG seamlessly)
    float backMask = smoothstep(0.14, -0.04, p.y);
    float pulse = 0.92 + 0.08 * sin(uPhase * 1.15) - 0.14 * uLowBatPulse * (0.5 + 0.5 * sin(uTime * 5.2));
    float chargeMult = 1.0 + 0.40 * uChargeBlend;

    // V3.1.2 Full-Rim 4-Layer Procedural Detail Ring (ringOuterScale=0.97, tickCount=60, ringGain=2.4)
    // Layer A (r ~ 0.90-0.98): Outer Mechanical Bezel + 6/8 Counter-Rotating Segmented Arcs
    float outerBezel = exp(-pow((r - 0.968) / 0.017, 2.0));
    float seg6Mask = smoothstep(0.24, 0.40, sin(angle * 6.0 - uPhase * 0.45));
    float segOuterArc = exp(-pow((r - 0.928) / 0.018, 2.0)) * seg6Mask;
    float seg8Mask = smoothstep(0.42, 0.58, cos(angle * 8.0 + uPhase * 0.62));
    float segAccentArc = exp(-pow((r - 0.892) / 0.014, 2.0)) * seg8Mask;

    // Layer B (r ~ 0.66-0.84): Radial Tick-Mark Energy Scale (60 Crisp Ticks driven by uTickCount)
    float normAngle = fract((angle + 3.14159265) / 6.2831853);
    float tickPhase = fract(normAngle * max(uTickCount, 12.0));
    float tickLine = smoothstep(0.18, 0.32, tickPhase) * smoothstep(0.82, 0.68, tickPhase);
    float majorTick = smoothstep(0.84, 0.96, cos(normAngle * 6.2831853 * 12.0));
    float tickInnerR = mix(0.695, 0.660, majorTick);
    float tickOuterR = mix(0.822, 0.848, majorTick);
    float tickRadial = smoothstep(tickInnerR - 0.012, tickInnerR + 0.012, r) * smoothstep(tickOuterR + 0.012, tickOuterR - 0.012, r);
    float tickSweep = 0.80 + 0.20 * sin(angle * 2.0 - uPhase * 1.35) + 0.28 * uChargeBlend;
    float tickEnergy = tickLine * tickRadial * (0.72 + 0.38 * majorTick) * tickSweep;

    // Layer C (r ~ 0.30-0.56): Dual Inner Core Rings
    float innerOuterRing = exp(-pow((r - 0.545) / 0.019, 2.0)) * (0.84 + 0.16 * sin(angle * 4.0 + uPhase * 0.95));
    float innerCoreRing  = exp(-pow((r - 0.340) / 0.017, 2.0)) * (0.82 + 0.18 * cos(angle * 6.0 - uPhase * 1.25));

    float ringDetail = outerBezel * 0.92 + segOuterArc * 0.86 + segAccentArc * 0.62 + tickEnergy * 0.88 + innerOuterRing * 0.70 + innerCoreRing * 0.56;
    float ringEnergy = ringDetail * uRingGain * 0.44 * backMask * pulse * chargeMult;

    // Controlled Floor Glow (strictly capped by floorGlowCap = 0.33 so shoes stay sharp)
    float floorGlow = min(uFloorGlowCap, exp(-rRaw * rRaw * 2.15) * uFloorGlowCap * (0.78 + 0.25 * uChargeBlend));

    // Screen-space anchor derived directly from Stage-UV transform for vertical pillar & rising sparks
    vec2 pedScreenCenter = (uPedestalCenter - 0.5 - uStageShift) / max(uStageUvScale, vec2(0.05)) + 0.5;
    float screenRadiusX = uPedestalRadiusX / max(uStageUvScale.x, 0.05);
    vec2 dpScreen = vTexCoord - pedScreenCenter;

    // Subtle Vertical Aura Pillar behind Character (PILLAR_STRENGTH = 0.10)
    float xCol = abs(dpScreen.x) / max(screenRadiusX * 0.74, 0.05);
    float yAbove = smoothstep(0.03, -0.44, dpScreen.y) * smoothstep(0.06, 0.34, vTexCoord.y);
    float pillar = exp(-xCol * xCol * 1.90) * yAbove * uPillarStrength * (0.80 + 0.40 * uChargeBlend);

    // 18 Crisp Back Micro-Sparks (combined with 14 Front Sparks in Layer 3.5 = 32 Total)
    float sparks = 0.0;
    for (int i = 0; i < 18; i++) {
        float fi = float(i) + 1.0;
        float h1 = hash11(fi * 3.17);
        float h2 = hash11(fi * 7.53);
        float h3 = hash11(fi * 11.29);
        float spd = (0.11 + h1 * 0.15) * (1.0 + 0.75 * uChargeBlend);
        float life = fract(uTime * spd + h2);
        float sx = pedScreenCenter.x + (h3 - 0.5) * (screenRadiusX * 1.62) + sin(uTime * 1.65 + fi) * 0.011;
        float sy = pedScreenCenter.y - life * 0.52;
        vec2 sd = vec2((vTexCoord.x - sx) * uAspect, vTexCoord.y - sy);
        float sz = (0.0023 + 0.0022 * uSparkSize) * (0.68 + 0.50 * (1.0 - life));
        float dotSp = exp(-dot(sd, sd) / max(sz * sz, 0.000001));
        sparks += dotSp * sin(life * 3.14159) * uSparkIntensity;
    }

    // Pedestal Tap / Unlock Greeting Concentric Ripple locked to Stage-UV ellipse
    float tapRipple = 0.0;
    if (uTapAge < 1.0) {
        float waveR = 0.14 + uTapAge * 1.45;
        float env = (1.0 - uTapAge) * (1.0 - uTapAge);
        tapRipple = exp(-pow((rRaw - waveR) / 0.075, 2.0)) * env * 1.05;
    }

    vec3 ringCoreTint = mix(uAuraColor, vec3(1.0), 0.18 * clamp(outerBezel + tickEnergy * 0.5, 0.0, 1.0));
    vec3 rgb = ringCoreTint * ringEnergy + uAuraColor * (floorGlow + pillar + sparks * 0.90 + tapRipple);
    float alpha = clamp(ringEnergy * 0.88 + floorGlow * 0.85 + pillar * 0.85 + sparks * 0.78 + tapRipple * 0.85, 0.0, 0.96);
    if (alpha < 0.003) discard;
    gl_FragColor = vec4(rgb, alpha);
}
"""

    // V3.1.1 -> V3.1.2 2.5D CHARACTER_FRAG — Strictly 7 Texture Units (Units 0..6 <= GL_MAX_TEXTURE_IMAGE_UNITS >= 8)
    // True Alpha, Rim, Specular, LED, Smile, Blink, Tap, Scan 100% LOCKED from V3.1.1; adds foot-locked depth taper!
    const val CHARACTER_FRAG = """
precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uCharTex;       // Unit 0: Body RGBA
uniform sampler2D uBlinkTex;      // Unit 1: Optional Blink RGBA
uniform sampler2D uSwayMaskTex;   // Unit 2: Optional Sway Mask RGB
uniform sampler2D uDepthTex;      // Unit 3: Optional depth.png OR maps_packed.png (R=depth, G=emissive, B=sway)
uniform sampler2D uNormalTex;     // Unit 4: Optional normal.png
uniform sampler2D uEmissiveTex;   // Unit 5: Optional emissive.png
uniform sampler2D uSmileTex;      // Unit 6: Optional smile.png
uniform vec3 uAuraColor;
uniform vec2 uTexelSize;
uniform float uTime;
uniform float uBreathPhase;
uniform float uBreathAmp;
uniform float uFootAnchorY;
uniform float uOuterRimOnly;
uniform float uRimStrength;
uniform float uRimWidthPx;
uniform float uHairSwayAmp;
uniform float uClothSwayAmp;
uniform float uChargeBlend;
uniform float uChargeGlowBoost;
uniform float uBlinkWeight;
uniform float uHasBlinkTex;
uniform float uHasSwayMask;
uniform float uHasDepthMap;
uniform float uHasPackedMaps;
uniform float uHasNormalMap;
uniform float uHasEmissiveMap;
uniform float uHasSmileTex;
uniform vec2 uGyro;
uniform float uDepthStrength;
uniform float uSpecularStrength;
uniform float uLedSyncStrength;
uniform float uGreetBlend;
uniform vec2 uSpringOffset;
uniform vec2 uTapPos;
uniform float uTapAge;
uniform float uChargeScanDir;
uniform float uChargeScanProgress;
uniform float uNightDim;
uniform float uSilhouetteFactor;
uniform float uTapFxStyle;
uniform float uChargeFxStyle;

float proceduralDepth(vec2 uv) {
    float cx = abs(uv.x - 0.5);
    float faceDome = exp(-dot(vec2((uv.x - 0.5) * 3.8, (uv.y - 0.19) * 4.5), vec2((uv.x - 0.5) * 3.8, (uv.y - 0.19) * 4.5))) * 0.92;
    float chestDome = exp(-dot(vec2((uv.x - 0.5) * 2.8, (uv.y - 0.40) * 3.2), vec2((uv.x - 0.5) * 2.8, (uv.y - 0.40) * 3.2))) * 0.78;
    float legDepth = smoothstep(0.45, 0.78, uv.y) * smoothstep(0.32, 0.08, cx) * 0.65;
    float baseBody = smoothstep(0.46, 0.12, cx) * 0.42;
    return clamp(max(max(faceDome, chestDome), max(legDepth, baseBody)) + 0.12, 0.08, 1.0);
}

void main() {
    // Bottom-Center Foot-Pivot 3.5% Overscan Compensation (paired with 1.07x quad expansion in renderer):
    // Keeps shoes pinned precisely to Stage-UV pedestal center while giving 3.5% side margin for hair sway/tilt.
    vec2 footPivot = vec2(0.5, uFootAnchorY);
    vec2 uv = (vTexCoord - footPivot) * 1.07 + footPivot;

    // Foot-anchored Breathing + 2.5D Spring-Damped Head/Body Tap & Greeting Nod
    float aboveFeet = clamp((uFootAnchorY - uv.y) / max(uFootAnchorY, 0.1), 0.0, 1.0);
    float breathLift = sin(uBreathPhase) * uBreathAmp * aboveFeet;
    vec2 animUv = vec2(
        uv.x - uSpringOffset.x * aboveFeet * 0.42,
        uv.y + breathLift + uSpringOffset.y * aboveFeet * 0.32
    );

    // 2-Step 2.5D Depth-Map Parallax Mapping (tapered cleanly to 0 at soles so shoes stay nailed to pedestal!)
    float depthFootLock = smoothstep(0.0, 0.12, aboveFeet);
    float effDepthStrength = uDepthStrength * depthFootLock;
    float d1 = proceduralDepth(animUv);
    if (uHasDepthMap > 0.5) {
        d1 = texture2D(uDepthTex, clamp(animUv, 0.0, 1.0)).r;
    }
    vec2 pUv1 = animUv - uGyro * effDepthStrength * (d1 - 0.45);
    float d2 = proceduralDepth(clamp(pUv1, 0.0, 1.0));
    if (uHasDepthMap > 0.5) {
        d2 = texture2D(uDepthTex, clamp(pUv1, 0.0, 1.0)).r;
    }
    vec2 pUv = animUv - uGyro * effDepthStrength * (((d1 + d2) * 0.5) - 0.45);

    // Hair & Cloth Sway (sway_mask.png OR packed B channel OR UV Zone Gradient Auto-Fallback)
    vec2 cUv = clamp(pUv, 0.0, 1.0);
    float hairMask = smoothstep(0.54, 0.13, cUv.y) * smoothstep(0.07, 0.34, abs(cUv.x - 0.5));
    float clothMask = smoothstep(0.28, 0.72, cUv.y) * smoothstep(0.95, 0.64, cUv.y);
    if (uHasSwayMask > 0.5) {
        vec3 sm = texture2D(uSwayMaskTex, cUv).rgb;
        hairMask = sm.r;
        clothMask = sm.g;
    } else if (uHasPackedMaps > 0.5) {
        float sb = texture2D(uDepthTex, cUv).b;
        hairMask = sb * smoothstep(0.60, 0.15, cUv.y);
        clothMask = sb * smoothstep(0.35, 0.75, cUv.y);
    }
    float wind = 1.0 + 0.35 * uChargeBlend;
    float swayPhase = uTime * (1.85 * wind);
    pUv.x += sin(swayPhase + cUv.y * 6.5) * uHairSwayAmp * hairMask * wind;
    pUv.x += cos(swayPhase * 0.85 + cUv.y * 5.0) * uClothSwayAmp * clothMask * wind;

    // Cleanly discard pixels in the 3.5% overscan buffer outside [0..1] (prevents edge smearing)
    if (pUv.x <= 0.001 || pUv.x >= 0.999 || pUv.y <= 0.001 || pUv.y >= 0.999) discard;

    vec4 base = texture2D(uCharTex, pUv);

    // Unlock Greeting Smile Crossfade (when smile.png exists)
    if (uHasSmileTex > 0.5 && uGreetBlend > 0.01) {
        vec4 smTex = texture2D(uSmileTex, pUv);
        base = mix(base, smTex, uGreetBlend * step(0.05, smTex.a));
    }
    // Natural Smooth Crossfade Blink
    if (uHasBlinkTex > 0.5 && uBlinkWeight > 0.01) {
        vec4 blTex = texture2D(uBlinkTex, pUv);
        base = mix(base, blTex, uBlinkWeight * step(0.05, blTex.a));
    }
    if (base.a < 0.02) discard;

    // Tightened Outer Silhouette Rim Light (outerRimOnly = true prevents cyan bleed into dark suit interior/BFS cutouts)
    vec2 stepUv = uTexelSize * uRimWidthPx;
    float aL = texture2D(uCharTex, clamp(pUv - vec2(stepUv.x, 0.0), 0.0, 1.0)).a;
    float aR = texture2D(uCharTex, clamp(pUv + vec2(stepUv.x, 0.0), 0.0, 1.0)).a;
    float aU = texture2D(uCharTex, clamp(pUv - vec2(0.0, stepUv.y), 0.0, 1.0)).a;
    float aD = texture2D(uCharTex, clamp(pUv + vec2(0.0, stepUv.y), 0.0, 1.0)).a;
    float minN = min(min(aL, aR), min(aU, aD));
    float strictOuter = smoothstep(0.55, 0.94, base.a) * smoothstep(0.32, 0.02, minN);
    float rimMask = mix(clamp(1.0 - minN, 0.0, 1.0), strictOuter, uOuterRimOnly);

    vec3 col = base.rgb;

    // Normal Specular Sheen (normal.png OR screen-space luminance gradient fallback)
    vec3 surfN;
    if (uHasNormalMap > 0.5) {
        surfN = normalize(texture2D(uNormalTex, pUv).rgb * 2.0 - 1.0);
    } else {
        vec3 lumW = vec3(0.299, 0.587, 0.114);
        float lL = dot(texture2D(uCharTex, clamp(pUv - vec2(stepUv.x * 1.4, 0.0), 0.0, 1.0)).rgb, lumW);
        float lR = dot(texture2D(uCharTex, clamp(pUv + vec2(stepUv.x * 1.4, 0.0), 0.0, 1.0)).rgb, lumW);
        float lU = dot(texture2D(uCharTex, clamp(pUv - vec2(0.0, stepUv.y * 1.4), 0.0, 1.0)).rgb, lumW);
        float lD = dot(texture2D(uCharTex, clamp(pUv + vec2(0.0, stepUv.y * 1.4), 0.0, 1.0)).rgb, lumW);
        surfN = normalize(vec3((lL - lR) * 2.6 + (pUv.x - 0.5) * 1.8, (lD - lU) * 2.6, 1.0));
    }
    vec3 lightDir = normalize(vec3(-0.32 + uGyro.x * 0.95, 0.48 - uGyro.y * 0.72, 0.80));
    vec3 halfVec = normalize(lightDir + vec3(0.0, 0.0, 1.0));
    float spec = pow(max(dot(surfN, halfVec), 0.0), 22.0) * uSpecularStrength;
    float specMask = 0.25 + 0.75 * smoothstep(0.08, 0.65, dot(base.rgb, vec3(0.299, 0.587, 0.114)));
    col += mix(vec3(0.92, 0.97, 1.0), uAuraColor, 0.35) * spec * specMask * 0.52;

    // Battery LED Sync (emissive.png OR packed G channel OR Cyan-Hue Auto-Mask Fallback)
    float ledMask = 0.0;
    if (uHasEmissiveMap > 0.5) {
        ledMask = texture2D(uEmissiveTex, pUv).r;
    } else if (uHasPackedMaps > 0.5) {
        ledMask = texture2D(uDepthTex, pUv).g;
    } else {
        float cyanHit = step(0.55, base.b) * step(0.35, base.g) * step(base.r * 1.35, base.b);
        ledMask = cyanHit * clamp((base.b - base.r) * 1.8, 0.0, 1.0);
    }
    float ledPulse = 0.84 + 0.16 * sin(uTime * (2.0 + 3.0 * uChargeBlend)) + uGreetBlend * 0.36;
    float ledBlend = clamp(ledMask * uLedSyncStrength, 0.0, 1.0);
    col = mix(col, uAuraColor * (1.12 + 0.32 * uChargeBlend) * ledPulse, ledBlend * 0.88);
    col += uAuraColor * ledMask * uLedSyncStrength * 0.24 * ledPulse;

    // Subtle Warm Face Glow Fallback when smile.png is not loaded during Unlock Greeting
    if (uHasSmileTex < 0.5 && uGreetBlend > 0.01) {
        vec2 fd = vec2((pUv.x - 0.5) * 4.6, (pUv.y - 0.20) * 5.2);
        float faceWarm = exp(-dot(fd, fd) * 2.2) * uGreetBlend;
        col += vec3(1.0, 0.88, 0.72) * faceWarm * 0.16;
    }

    // Outer Silhouette Rim Light + Pedestal Up-Lit Bounce
    float upBounce = smoothstep(0.45, 0.96, pUv.y) * (0.28 + uChargeBlend * uChargeGlowBoost);
    col += uAuraColor * rimMask * (uRimStrength + uChargeBlend * uChargeGlowBoost + uGreetBlend * 0.26);
    col += uAuraColor * upBounce * 0.24;

    // Queue 9B-1 Charging FX 3 Styles (0: SCAN_UP, 1: VERTICAL_PILLAR, 2: MINIMAL_CORNER_PULSE)
    if (uChargeScanProgress >= 0.0 && abs(uChargeScanDir) > 0.1) {
        float yFromFeet = clamp(1.0 - pUv.y, 0.0, 1.0);
        if (uChargeFxStyle < 0.5) {
            float bandDist = abs(yFromFeet - uChargeScanProgress);
            float scanBand = exp(-bandDist * bandDist * 95.0);
            float dirDiff = (uChargeScanDir > 0.0) ? (uChargeScanProgress - yFromFeet) : (yFromFeet - uChargeScanProgress);
            float trail = step(0.0, dirDiff) * smoothstep(0.18, 0.0, dirDiff);
            col += uAuraColor * (scanBand * 0.95 + trail * 0.28);
        } else if (uChargeFxStyle < 1.5) {
            float spine = exp(-pow((pUv.x - 0.5) / 0.16, 2.0));
            float riseMask = smoothstep(0.0, 0.20, uChargeScanProgress) * smoothstep(1.0, 0.72, uChargeScanProgress);
            float surgeWave = 0.55 + 0.45 * sin(yFromFeet * 18.0 - uTime * 8.0);
            col += uAuraColor * spine * surgeWave * riseMask * 0.58;
        } else {
            float lowRim = smoothstep(0.55, 0.98, pUv.y) * rimMask;
            float env = sin(clamp(uChargeScanProgress, 0.0, 1.0) * 3.14159);
            col += uAuraColor * lowRim * env * 0.65;
        }
    }

    // Queue 9B-1 Interactive Tap FX 4 Styles (0: CYBER_RIPPLE, 1: STAR_SPARK_BURST, 2: HEX_PULSE, 3: SOFT_GLOW_BLOOM)
    if (uTapAge < 1.0) {
        vec2 td = pUv - uTapPos;
        float dist = length(td);
        float fade = (1.0 - uTapAge);
        if (uTapFxStyle < 0.5) {
            float waveR = 0.02 + uTapAge * 0.48;
            float pulse = exp(-pow((dist - waveR) / 0.032, 2.0)) * fade;
            col += uAuraColor * pulse * 0.85;
        } else if (uTapFxStyle < 1.5) {
            float ang = atan(td.y, td.x);
            float rays = pow(0.5 + 0.5 * cos(ang * 6.0 + uTapAge * 4.5), 4.0);
            float starWave = exp(-pow((dist - (0.04 + uTapAge * 0.36)) / 0.06, 2.0));
            col += uAuraColor * (rays * starWave * 1.15 + exp(-dist * dist * 42.0) * 0.45) * fade * fade;
        } else if (uTapFxStyle < 2.5) {
            vec2 qh = abs(td);
            float hexDist = max(qh.x * 0.866025 + qh.y * 0.5, qh.y);
            float hexWave = exp(-pow((hexDist - (0.03 + uTapAge * 0.40)) / 0.028, 2.0));
            col += uAuraColor * hexWave * fade * 0.92;
        } else {
            float bloomR = 0.09 + uTapAge * 0.34;
            float bloom = exp(-dot(td, td) / max(bloomR * bloomR, 0.001)) * fade * fade;
            col += uAuraColor * bloom * 0.72;
        }
    }

    // V3.4.0 Night AMOLED contrast balance & Dual-Scene Minimal Silhouette mode
    col *= (1.0 - clamp(uNightDim, 0.0, 0.85) * 0.28);
    if (uSilhouetteFactor > 0.01) {
        vec3 silCol = vec3(0.02, 0.03, 0.05) + uAuraColor * (rimMask * 0.72 + 0.10);
        col = mix(col, silCol, clamp(uSilhouetteFactor, 0.0, 1.0));
    }

    gl_FragColor = vec4(col, base.a);
}
"""

    const val OES_CHAR_FRAG = """#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vTexCoord;
uniform samplerExternalOES uOesTex;
uniform mat4 uTexMatrix;
uniform vec3 uAuraColor;
uniform vec2 uTapPos;
uniform float uTapAge;
uniform float uChargeScanDir;
uniform float uChargeScanProgress;

void main() {
    vec2 uv = (uTexMatrix * vec4(vTexCoord.x, 1.0 - vTexCoord.y, 0.0, 1.0)).xy;
    vec4 c = texture2D(uOesTex, uv);
    if (c.a < 0.008) discard;

    vec3 vfx = vec3(0.0);
    if (uChargeScanProgress >= 0.0 && abs(uChargeScanDir) > 0.1) {
        float yFromFeet = clamp((0.82 - vTexCoord.y) / 0.68, 0.0, 1.0);
        float bandDist = abs(yFromFeet - uChargeScanProgress);
        float scanLine = exp(-bandDist * bandDist * 115.0);
        float dirDiff = (uChargeScanDir > 0.0) ? (uChargeScanProgress - yFromFeet) : (yFromFeet - uChargeScanProgress);
        float trail = step(0.0, dirDiff) * exp(-dirDiff * 7.5) * 0.35;
        vfx += uAuraColor * (scanLine * 0.92 + trail);
    }

    if (uTapAge < 1.0) {
        vec2 td = vTexCoord - uTapPos;
        float dist = length(td);
        float waveR = 0.025 + uTapAge * 0.44;
        float ring = exp(-pow((dist - waveR) / 0.028, 2.0));
        float fade = (1.0 - uTapAge) * (1.0 - uTapAge);
        vfx += uAuraColor * ring * fade * 0.90;
    }

    gl_FragColor = vec4(c.rgb + vfx * c.a, c.a);
}
"""

    const val PEDESTAL_FRONT_FRAG = """
precision highp float;
varying vec2 vTexCoord;
uniform float uTime;
uniform float uPhase;
uniform float uAspect;
uniform vec2 uStageUvScale;
uniform vec2 uStageShift;
uniform vec2 uPedestalCenter;
uniform float uPedestalRadiusX;
uniform float uPedestalRadiusY;
uniform float uRingOuterScale;
uniform float uTickCount;
uniform vec3 uAuraColor;
uniform float uChargeBlend;
uniform float uLowBatPulse;
uniform float uRingGain;
uniform float uSparkSize;
uniform float uSparkIntensity;
uniform vec2 uTapPos;
uniform float uTapAge;
uniform float uShowCharacter;

float hashFront(float p) {
    return fract(sin(p * 173.3 + 419.1) * 43758.5453123);
}

void main() {
    // V3.1.2 Unified Stage-Texture UV Transform (100% identical to STAGE_FRAG & PEDESTAL_FRAG)
    vec2 stageUv = (vTexCoord - 0.5) * uStageUvScale + 0.5 + uStageShift;
    vec2 p = vec2(
        (stageUv.x - uPedestalCenter.x) / max(uPedestalRadiusX, 0.05),
        (stageUv.y - uPedestalCenter.y) / max(uPedestalRadiusY, 0.005)
    );
    float r = length(p) / max(uRingOuterScale, 0.50);
    float angle = atan(p.y, p.x);

    // Strict Front Arc (p.y >= 0 wrapping cleanly across ankles & shoes)
    float frontMask = smoothstep(-0.04, 0.14, p.y);
    float pulse = 0.92 + 0.08 * sin(uPhase * 1.15) - 0.14 * uLowBatPulse * (0.5 + 0.5 * sin(uTime * 5.2));
    float chargeMult = 1.0 + 0.40 * uChargeBlend;

    // 100% Identical Full-Rim 4-Layer + 60-Tick Formula as PEDESTAL_FRAG (Seamless Split-Depth)
    float outerBezel = exp(-pow((r - 0.968) / 0.017, 2.0));
    float seg6Mask = smoothstep(0.24, 0.40, sin(angle * 6.0 - uPhase * 0.45));
    float segOuterArc = exp(-pow((r - 0.928) / 0.018, 2.0)) * seg6Mask;
    float seg8Mask = smoothstep(0.42, 0.58, cos(angle * 8.0 + uPhase * 0.62));
    float segAccentArc = exp(-pow((r - 0.892) / 0.014, 2.0)) * seg8Mask;

    float normAngle = fract((angle + 3.14159265) / 6.2831853);
    float tickPhase = fract(normAngle * max(uTickCount, 12.0));
    float tickLine = smoothstep(0.18, 0.32, tickPhase) * smoothstep(0.82, 0.68, tickPhase);
    float majorTick = smoothstep(0.84, 0.96, cos(normAngle * 6.2831853 * 12.0));
    float tickInnerR = mix(0.695, 0.660, majorTick);
    float tickOuterR = mix(0.822, 0.848, majorTick);
    float tickRadial = smoothstep(tickInnerR - 0.012, tickInnerR + 0.012, r) * smoothstep(tickOuterR + 0.012, tickOuterR - 0.012, r);
    float tickSweep = 0.80 + 0.20 * sin(angle * 2.0 - uPhase * 1.35) + 0.28 * uChargeBlend;
    float tickEnergy = tickLine * tickRadial * (0.72 + 0.38 * majorTick) * tickSweep;

    float innerOuterRing = exp(-pow((r - 0.545) / 0.019, 2.0)) * (0.84 + 0.16 * sin(angle * 4.0 + uPhase * 0.95));
    float innerCoreRing  = exp(-pow((r - 0.340) / 0.017, 2.0)) * (0.82 + 0.18 * cos(angle * 6.0 - uPhase * 1.25));

    float ringDetail = outerBezel * 0.92 + segOuterArc * 0.86 + segAccentArc * 0.62 + tickEnergy * 0.88 + innerOuterRing * 0.70 + innerCoreRing * 0.56;
    float frontRings = ringDetail * uRingGain * 0.44 * frontMask * pulse * chargeMult;

    // 14 Crisp Front Micro-Sparks anchored to Stage-UV pedestal center (100% Face & Upper-Torso Clear Mask)
    vec2 pedScreenCenter = (uPedestalCenter - 0.5 - uStageShift) / max(uStageUvScale, vec2(0.05)) + 0.5;
    float screenRadiusX = uPedestalRadiusX / max(uStageUvScale.x, 0.05);
    float faceClearX = smoothstep(0.11, 0.22, abs(vTexCoord.x - pedScreenCenter.x));
    float faceClearY = smoothstep(0.50, 0.62, vTexCoord.y);
    float upperSafeMask = mix(1.0, clamp(max(faceClearX, faceClearY), 0.0, 1.0), uShowCharacter);

    float frontSparks = 0.0;
    for (int i = 0; i < 14; i++) {
        float fi = float(i) + 21.0;
        float h1 = hashFront(fi * 4.13);
        float h2 = hashFront(fi * 8.71);
        float h3 = hashFront(fi * 13.37);
        float spd = (0.14 + h1 * 0.17) * (1.0 + 0.85 * uChargeBlend);
        float life = fract(uTime * spd + h2);
        float sx = pedScreenCenter.x + (h3 - 0.5) * (screenRadiusX * 1.66) + sin(uTime * 2.1 + fi) * 0.013;
        float sy = (pedScreenCenter.y + 0.022) - life * 0.44;
        vec2 sd = vec2((vTexCoord.x - sx) * uAspect, vTexCoord.y - sy);
        float sz = (0.0021 + 0.0020 * uSparkSize) * (0.70 + 0.45 * (1.0 - life));
        float sp = exp(-dot(sd, sd) / max(sz * sz, 0.000001));
        frontSparks += sp * sin(life * 3.14159) * uSparkIntensity * upperSafeMask;
    }

    float tapGlow = 0.0;
    if (uTapAge < 1.0) {
        vec2 td = vec2((vTexCoord.x - uTapPos.x) * uAspect, vTexCoord.y - uTapPos.y);
        float d = length(td);
        float waveR = 0.02 + uTapAge * 0.36;
        float env = (1.0 - uTapAge) * (1.0 - uTapAge);
        tapGlow = exp(-pow((d - waveR) / 0.024, 2.0)) * env * 0.68;
    }

    vec3 ringCoreTint = mix(uAuraColor, vec3(1.0), 0.18 * clamp(outerBezel + tickEnergy * 0.5, 0.0, 1.0));
    vec3 rgb = ringCoreTint * frontRings + uAuraColor * (frontSparks * 0.95 + tapGlow);
    float alpha = clamp(frontRings * 0.88 + frontSparks * 0.85 + tapGlow * 0.72, 0.0, 0.94);
    if (alpha < 0.003) discard;
    gl_FragColor = vec4(rgb, alpha);
}
"""

    const val HOLO_HUD_FRAG = """
precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uHudTex;
uniform vec3 uAuraColor;
uniform float uTime;
uniform float uChargeBlend;
uniform float uHoloOpacity;
uniform float uHoloScanline;
uniform float uHoloGlow;
uniform float uHoloFlicker;
uniform float uHoloShadowBackdrop;
uniform float uLowBatPulse;
uniform float uGreetAlpha;
uniform float uNightDim;

void main() {
    float mask = texture2D(uHudTex, vTexCoord).a;
    // Upper Unlock Greeting strip (vTexCoord.y < 0.24) fades cleanly via uGreetAlpha (Zero-GC)
    float greetStrip = step(vTexCoord.y, 0.24);
    float effectiveMask = mask * mix(1.0, uGreetAlpha, greetStrip);

    float scan = 1.0 - uHoloScanline * 0.34 * (0.5 + 0.5 * sin(vTexCoord.y * 128.0 + uTime * 4.5));
    float flicker = 1.0 - uHoloFlicker * 0.10 * (0.5 + 0.5 * sin(uTime * 19.0) * sin(uTime * 7.3));
    float lowPulse = 1.0 - 0.16 * uLowBatPulse * (0.5 + 0.5 * sin(uTime * 6.0));

    vec2 centered = (vTexCoord - vec2(0.5, 0.60)) * vec2(2.0, 2.3);
    float backdrop = exp(-dot(centered, centered) * 2.6) * uHoloShadowBackdrop;

    vec3 hudRgb = mix(uAuraColor, vec3(1.0), 0.40) * (1.0 + uHoloGlow * 0.48 + 0.15 * uChargeBlend) * scan * flicker * lowPulse;
    float textAlpha = effectiveMask * uHoloOpacity * flicker;
    vec3 outRgb = mix(vec3(0.0), hudRgb, clamp(textAlpha / max(textAlpha + backdrop, 0.001), 0.0, 1.0));
    outRgb *= (1.0 - clamp(uNightDim, 0.0, 0.85) * 0.30);
    float outAlpha = clamp(max(backdrop, textAlpha), 0.0, 0.95);
    if (outAlpha < 0.003) discard;
    gl_FragColor = vec4(outRgb, outAlpha);
}
"""

    const val ENERGY_BAR_FRAG = """
precision highp float;
varying vec2 vTexCoord;
uniform vec3 uAuraColor;
uniform float uBatteryFill;
uniform float uChargeBlend;
uniform float uTime;

void main() {
    float filled = step(vTexCoord.x, clamp(uBatteryFill, 0.02, 1.0));
    float sweep = 0.86 + 0.14 * sin(vTexCoord.x * 16.0 - uTime * (2.6 + 4.8 * uChargeBlend));
    float edgeSoft = smoothstep(0.0, 0.18, vTexCoord.y) * smoothstep(1.0, 0.82, vTexCoord.y);
    vec3 bgCol = vec3(0.06, 0.12, 0.20);
    vec3 fgCol = uAuraColor * (1.15 + 0.35 * uChargeBlend) * sweep;
    vec3 col = mix(bgCol, fgCol, filled);
    float alpha = mix(0.28, 0.94, filled) * edgeSoft;
    if (alpha < 0.003) discard;
    gl_FragColor = vec4(col, alpha);
}
"""

    // V3.4.0 10th Shader: Procedural GLSL Rain / Storm / Sun / PM2.5 Overlay (0 Texture Samplers <= 7 Global Max)
    const val WEATHER_FX_FRAG = """precision mediump float;
varying vec2 vTexCoord;
uniform float uTime;
uniform vec2 uResolution;
uniform float uWeatherType;
uniform float uWeatherIntensity;
uniform float uPm25Normalized;
uniform float uStormFlash;
uniform float uNightDim;
uniform vec2 uParallaxOffset;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float rainLayer(vec2 uv, float cols, float speed, float slant, float streakWidth) {
    vec2 st = uv;
    st.x += st.y * slant;
    float colId = floor(st.x * cols);
    float colX = fract(st.x * cols) - 0.5;
    float h = hash21(vec2(colId, cols));
    float yScroll = fract(st.y * 2.4 - uTime * speed * (0.75 + 0.50 * h) + h * 17.3);
    float dropHead = smoothstep(0.0, 0.09, yScroll) * smoothstep(0.55, 0.06, yScroll);
    float lineCore = exp(-pow(colX / max(streakWidth, 0.02), 2.0));
    float activeCol = step(0.32, hash21(vec2(colId, floor(uTime * 0.35 + h * 10.0))));
    return dropHead * lineCore * activeCol;
}

void main() {
    float intensity = clamp(uWeatherIntensity, 0.0, 1.0);
    if (uWeatherType < 0.5 || intensity < 0.01) discard;

    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 uv = vTexCoord;
    vec2 pUv = uv + uParallaxOffset * 0.025;
    float nightAttn = 1.0 - clamp(uNightDim, 0.0, 0.85) * 0.35;

    vec3 fxCol = vec3(0.0);
    float fxAlpha = 0.0;

    if (uWeatherType < 1.5) {
        // Type 1: Sun / Clear — Warm upper-right volumetric sunbeams + gentle bokeh sparkles (face-clear)
        vec2 sunOrigin = vec2(0.86, 0.06) + uParallaxOffset * 0.03;
        vec2 dv = vec2((uv.x - sunOrigin.x) * aspect, uv.y - sunOrigin.y);
        float dist = length(dv);
        float ang = atan(dv.y, dv.x);
        float rays = 0.5 + 0.5 * sin(ang * 14.0 + uTime * 0.45) * cos(ang * 7.0 - uTime * 0.25);
        float beam = exp(-dist * 1.85) * (0.45 + 0.55 * rays);

        // Keep center-upper face zone clear of glare
        vec2 faceDist = vec2((uv.x - 0.50) * aspect, (uv.y - 0.36) * 1.15);
        float faceClear = smoothstep(0.11, 0.30, length(faceDist));

        float bokeh = 0.0;
        for (int i = 0; i < 8; i++) {
            float fi = float(i) + 1.0;
            float hx = hash21(vec2(fi, 3.7));
            float hy = hash21(vec2(fi, 9.1));
            vec2 bp = vec2(fract(hx + sin(uTime * 0.18 + fi) * 0.04), fract(hy - uTime * (0.025 + 0.015 * hx)));
            vec2 bd = vec2((uv.x - bp.x) * aspect, uv.y - bp.y);
            float bRad = 0.014 + 0.012 * hash21(vec2(fi, 5.2));
            bokeh += smoothstep(bRad, bRad * 0.25, length(bd)) * (0.45 + 0.55 * sin(uTime * 1.4 + fi * 2.1));
        }

        vec3 warmSun = vec3(1.00, 0.84, 0.52);
        vec3 bokehCol = vec3(1.00, 0.93, 0.72);
        fxCol = warmSun * beam * 0.38 * faceClear + bokehCol * bokeh * 0.22 * faceClear;
        fxAlpha = clamp((beam * 0.34 + bokeh * 0.20) * faceClear * intensity * nightAttn, 0.0, 0.48);
    } else if (uWeatherType < 3.5) {
        // Type 2: Rain / Type 3: Storm — 2-depth diagonal streaks + optional soft top-edge storm flash
        float isStorm = step(2.5, uWeatherType);
        float fgRain = rainLayer(pUv, 34.0, mix(1.35, 1.85, isStorm), mix(0.16, 0.24, isStorm), 0.075);
        float bgRain = rainLayer(pUv * vec2(1.0, 1.15) + vec2(0.37, 0.11), 62.0, mix(0.85, 1.20, isStorm), mix(0.13, 0.20, isStorm), 0.055);

        vec3 rainTint = mix(vec3(0.68, 0.90, 1.00), vec3(0.76, 0.88, 1.00), isStorm);
        float rainEnergy = fgRain * 0.68 + bgRain * 0.36;

        // Soft upper-edge storm flash (strictly gated by uStormFlash uniform from stormFlashEnabled)
        float topMask = smoothstep(0.52, 0.0, uv.y);
        float flashEnergy = isStorm * clamp(uStormFlash, 0.0, 1.0) * topMask * 0.42;

        fxCol = rainTint * rainEnergy + vec3(0.84, 0.93, 1.00) * flashEnergy;
        fxAlpha = clamp((rainEnergy * 0.58 + flashEnergy * 0.72) * intensity * nightAttn, 0.0, 0.65);
    } else {
        // Type 4: Haze / PM2.5 — Soft layered atmospheric fog (amber 37.6-75 -> orange-red >75 ug/m3)
        float pm = clamp(uPm25Normalized, 0.0, 1.0);
        float wave1 = 0.5 + 0.5 * sin(pUv.x * 5.2 + uTime * 0.32 + sin(pUv.y * 4.0));
        float wave2 = 0.5 + 0.5 * cos(pUv.x * 8.4 - uTime * 0.22 + pUv.y * 6.5);
        float fogNoise = wave1 * 0.60 + wave2 * 0.40;
        float lowerMidBand = smoothstep(0.05, 0.55, uv.y) * smoothstep(1.02, 0.78, uv.y);
        float dustLayer = lowerMidBand * (0.48 + 0.52 * fogNoise);

        vec3 amberCol = vec3(0.95, 0.72, 0.34);
        vec3 alertOrangeRed = vec3(0.96, 0.38, 0.22);
        vec3 hazeCol = mix(amberCol, alertOrangeRed, smoothstep(0.25, 0.65, pm));

        fxCol = hazeCol * dustLayer * (0.42 + 0.32 * pm);
        fxAlpha = clamp(dustLayer * (0.28 + 0.24 * pm) * intensity * nightAttn, 0.0, 0.52);
    }

    if (fxAlpha < 0.004) discard;
    gl_FragColor = vec4(fxCol, fxAlpha);
}
"""

    // V3.5.8 Queue 4A Local-Only Photo Studio Cutout Pass (1 Sampler on Unit 0 <= 8 Global Max)
    const val STUDIO_CUTOUT_FRAG = """precision mediump float;
varying vec2 vTexCoord;
uniform sampler2D uCutoutTex;
uniform vec2 uStageUvScale;
uniform vec2 uStageShift;
uniform float uCutoutAlphaScale;
uniform float uNightDim;
uniform float uAmoledDim;

void main() {
    vec2 stageUv = (vTexCoord - 0.5) * uStageUvScale + 0.5 + uStageShift;
    if (stageUv.x < 0.0 || stageUv.x > 1.0 || stageUv.y < 0.0 || stageUv.y > 1.0) discard;
    vec4 tex = texture2D(uCutoutTex, stageUv);
    float outAlpha = tex.a * clamp(uCutoutAlphaScale, 0.0, 1.0);
    if (outAlpha < 0.015) discard;
    vec3 col = tex.rgb;
    col *= mix(1.0, 0.78, clamp(uAmoledDim, 0.0, 1.0));
    col = mix(col, vec3(0.0), clamp(uNightDim, 0.0, 0.85) * 0.45);
    gl_FragColor = vec4(col, outAlpha);
}
"""
    // V3.5.9 Queue 4B Local-Only Procedural GLSL Background & Filter Pass (STRICTLY 0 Texture Samplers <= 8 Global Max)
    const val STUDIO_PROCEDURAL_BG_FRAG = """precision mediump float;
varying vec2 vTexCoord;
uniform float uTime;
uniform vec2 uResolution;
uniform vec2 uParallaxOffset;
uniform float uPresetId;
uniform vec4 uSeedVec;
uniform vec3 uColorA;
uniform vec3 uColorB;
uniform vec3 uColorC;
uniform vec3 uFilterTint;
uniform float uFilterStrength;
uniform float uSpeedScale;
uniform float uDensityScale;
uniform float uHomeBlurProgress;
uniform float uAmoledDim;
uniform float uNightDim;
uniform float uReadabilityScrim;
uniform float uColorGradeMode;

float hashProc21(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 34.5);
    return fract(p.x * p.y);
}

void main() {
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 uv = vTexCoord + uParallaxOffset * 0.018;
    float t = uTime * max(uSpeedScale, 0.25);
    float dens = max(uDensityScale, 0.45);
    float homeSoft = clamp(uHomeBlurProgress, 0.0, 1.0);

    vec3 col = mix(uColorA, uColorA * 0.45, uv.y);

    if (uPresetId < 0.5) {
        // Preset 0: CYBER_GRID — Perspective AMOLED neon horizon grid
        float horizon = 0.44 + uSeedVec.x * 0.10;
        float skyGlow = exp(-abs(uv.y - horizon) * mix(9.5, 4.5, homeSoft));
        col += mix(uColorB, uColorC, 0.35) * skyGlow * 0.46;
        if (uv.y > horizon) {
            float depth = max(uv.y - horizon, 0.015);
            float perspX = (uv.x - 0.5) / depth;
            float perspZ = (0.32 / depth) + t * 0.55;
            float gx = abs(fract(perspX * 1.45 * dens + uSeedVec.y) - 0.5);
            float gz = abs(fract(perspZ * 1.15 * dens) - 0.5);
            float lineW = mix(0.045, 0.14, homeSoft);
            float gridX = smoothstep(lineW, 0.0, gx);
            float gridZ = smoothstep(lineW, 0.0, gz);
            float grid = max(gridX, gridZ) * smoothstep(horizon, horizon + 0.14, uv.y) * smoothstep(1.08, 0.55, uv.y);
            col += mix(uColorB, uColorC, clamp(depth * 1.6, 0.0, 1.0)) * grid * mix(0.68, 0.34, homeSoft);
        }
    } else if (uPresetId < 1.5) {
        // Preset 1: NEON_AURORA — Layered vertical AMOLED plasma aurora curtains
        float w1 = sin(uv.x * (3.8 * dens) + t * 0.42 + uSeedVec.x * 6.2831);
        float w2 = cos(uv.x * (6.2 * dens) - t * 0.31 + uv.y * 2.6 + uSeedVec.y * 6.2831);
        float ribbon1 = exp(-pow((uv.y - (0.34 + 0.09 * w1)) / mix(0.14, 0.24, homeSoft), 2.0));
        float ribbon2 = exp(-pow((uv.y - (0.56 + 0.11 * w2)) / mix(0.18, 0.28, homeSoft), 2.0));
        float shimmer = 0.72 + 0.28 * sin(uv.x * 11.0 - t * 0.8 + uSeedVec.z * 6.2831);
        col += uColorB * ribbon1 * shimmer * 0.52;
        col += uColorC * ribbon2 * (0.68 + 0.32 * w1) * 0.46;
    } else if (uPresetId < 2.5) {
        // Preset 2: PLASMA_WAVE — Smooth trigonometric interference waves
        vec2 p = vec2((uv.x - 0.5) * aspect, uv.y - 0.5) * (3.4 * dens);
        float v1 = sin(p.x * 1.8 + t * 0.65 + uSeedVec.x * 6.2831);
        float v2 = cos(p.y * 2.1 - t * 0.50 + uSeedVec.y * 6.2831);
        float v3 = sin((p.x + p.y) * 1.4 + t * 0.40 + uSeedVec.z * 6.2831);
        float wave = 0.5 + 0.5 * sin((v1 + v2 + v3) * mix(1.5, 0.85, homeSoft));
        float crest = smoothstep(0.35, 0.95, wave);
        col += mix(uColorB, uColorC, wave) * crest * 0.54;
    } else if (uPresetId < 3.5) {
        // Preset 3: DEEP_STARFIELD — Multi-depth twinkling starfield on deep AMOLED void
        vec2 nebUv = vec2((uv.x - (0.42 + uSeedVec.x * 0.18)) * aspect, uv.y - 0.44);
        float nebula = exp(-dot(nebUv, nebUv) * 3.2);
        col += mix(uColorC, uColorB, 0.45) * nebula * 0.28;
        float stars = 0.0;
        for (int layer = 0; layer < 2; layer++) {
            float fl = float(layer) + 1.0;
            float scale = (14.0 + fl * 10.0) * dens;
            vec2 st = vec2(uv.x * aspect, uv.y) * scale + vec2(t * 0.04 * fl, -t * 0.06 * fl);
            vec2 cell = floor(st);
            vec2 f = fract(st) - 0.5;
            float rnd = hashProc21(cell + uSeedVec.xy * 19.0 + fl * 7.3);
            if (rnd > 0.78) {
                vec2 jitter = vec2(hashProc21(cell + 1.7) - 0.5, hashProc21(cell + 9.3) - 0.5) * 0.55;
                float d = length(f - jitter);
                float tw = 0.60 + 0.40 * sin(t * (2.2 + rnd * 3.0) + rnd * 25.0);
                float rad = mix(0.065, 0.14, homeSoft);
                stars += smoothstep(rad, 0.0, d) * tw * (1.15 - fl * 0.25);
            }
        }
        col += mix(vec3(0.86, 0.94, 1.0), uColorB, 0.45) * clamp(stars, 0.0, 1.0) * 0.72;
    } else {
        // Preset 4: OBSIDIAN_PULSE — Minimalist concentric AMOLED energy pulse rings
        vec2 c = vec2((uv.x - 0.5) * aspect, uv.y - (0.50 + (uSeedVec.w - 0.5) * 0.08));
        float r = length(c);
        float rings = 0.5 + 0.5 * sin(r * (22.0 * dens) - t * 1.8 + uSeedVec.x * 6.2831);
        float sharpRing = smoothstep(mix(0.84, 0.55, homeSoft), 0.99, rings) * exp(-r * 2.4);
        float coreGlow = exp(-r * r * 7.5) * (0.75 + 0.25 * sin(t * 1.4));
        col += uColorB * sharpRing * 0.56 + uColorC * coreGlow * 0.34;
    }

    if (uFilterStrength > 0.005) {
        col = mix(col, col * 0.62 + uFilterTint * 0.42, clamp(uFilterStrength, 0.0, 0.55));
    }

    // Queue 9B-1 Live AMOLED Black Crush & Color Grade (0 samplers)
    if (uColorGradeMode > 0.5) {
        float gLuma = dot(col, vec3(0.299, 0.587, 0.114));
        if (uColorGradeMode < 1.5) {
            float crush = smoothstep(0.06, 0.22, gLuma);
            col = clamp(col * crush * 1.08, 0.0, 1.0);
        } else if (uColorGradeMode < 2.5) {
            col = mix(col, vec3(col.r * 0.80, col.g * 1.04 + 0.02, col.b * 1.14 + 0.03), 0.55);
        } else if (uColorGradeMode < 3.5) {
            col = mix(col, vec3(col.r * 1.14 + 0.03, col.g * 0.98 + 0.01, col.b * 0.82), 0.55);
        } else {
            float film = smoothstep(0.04, 0.96, gLuma);
            col = vec3(film * 0.96, film * 0.97, film);
        }
    }

    // Queue 9B-1 Independent Top/Bottom Readability Scrim (0..40%, keeps center subject untouched)
    float scrimAmt = clamp(uReadabilityScrim, 0.0, 0.40);
    if (scrimAmt > 0.002) {
        float topEdge = smoothstep(0.24, 0.0, vTexCoord.y);
        float botEdge = smoothstep(0.76, 1.0, vTexCoord.y);
        col *= (1.0 - max(topEdge, botEdge) * scrimAmt);
    }

    // Strict AMOLED luminance safety ceiling + power-save & night dim
    float luma = dot(col, vec3(0.299, 0.587, 0.114));
    if (luma > 0.72) {
        col *= (0.72 / max(luma, 0.001));
    }
    col *= mix(1.0, 0.68, clamp(uAmoledDim, 0.0, 1.0));
    col = mix(col, vec3(0.0), clamp(uNightDim, 0.0, 0.85));
    gl_FragColor = vec4(col, 1.0);
}
"""

    // V3.6.0 -> V3.7.2 Queue 9B-1 Per-Character Procedural Aura & FX Pass (STRICTLY 0 Texture Samplers, Max Loop <= 16)
    // Styles (uAuraStyle): 0=TRIPLE_RING_CYBER, 1=ORBIT_HALO, 2=PULSE_HEX, 3=HEX_MATRIX, 4=AURORA_VEIL,
    //                      5=PLASMA_ARC, 6=COSMIC_ORBIT, 7=CHRONO_RING; uPassMode: 0.0=back, 1.0=front (face-clear)
    const val CHARACTER_AURA_FX_FRAG = """precision highp float;
varying vec2 vTexCoord;
uniform float uTime;
uniform float uPhase;
uniform float uAspect;
uniform vec2 uAnchor;
uniform float uTilt;
uniform float uRadiusScale;
uniform float uAuraStyle;
uniform float uPassMode;
uniform vec3 uAuraColor;
uniform vec3 uAuraSecondaryColor;
uniform float uFxIntensity;
uniform float uSparkDensity;
uniform float uChargeBlend;
uniform float uTapWave;
uniform float uUnlockWave;
uniform float uLowBatPulse;
uniform float uTapFxStyle;
uniform float uChargeFxStyle;
uniform float uFxSpeedScale;
uniform float uFxMaxSparks;

float hashCharFx(float p) {
    return fract(sin(p * 149.7 + 271.3) * 43758.5453123);
}

float sdHexagon(vec2 p, float r) {
    const vec3 k = vec3(-0.866025404, 0.5, 0.577350269);
    vec2 q = abs(p);
    q -= 2.0 * min(dot(k.xy, q), 0.0) * k.xy;
    q -= vec2(clamp(q.x, -k.z * r, k.z * r), r);
    return length(q) * sign(q.y);
}

void main() {
    float intensity = clamp(uFxIntensity, 0.0, 1.5);
    if (intensity < 0.005 || uAuraStyle < -0.5) discard;

    float spdScale = clamp(uFxSpeedScale, 0.40, 1.50);
    float animTime = uTime * spdScale;
    float animPhase = uPhase * spdScale;

    float baseRadX = 0.275 * clamp(uRadiusScale, 0.55, 1.60);
    float safeTilt = clamp(uTilt, 0.15, 0.75);
    float baseRadY = max(baseRadX * safeTilt * max(uAspect, 0.35), 0.014);

    vec2 p = vec2(
        (vTexCoord.x - uAnchor.x) / max(baseRadX, 0.05),
        (vTexCoord.y - uAnchor.y) / max(baseRadY, 0.008)
    );
    float r = length(p);
    float angle = atan(p.y, p.x);

    float isFront = step(0.5, uPassMode);
    float depthMask = mix(smoothstep(0.14, -0.05, p.y), smoothstep(-0.05, 0.14, p.y), isFront);
    float pulse = 0.90 + 0.10 * sin(animPhase * 1.20) - 0.14 * uLowBatPulse * (0.5 + 0.5 * sin(animTime * 5.0));
    float energyMult = (1.0 + 0.42 * uChargeBlend + 0.30 * uTapWave + 0.35 * uUnlockWave) * pulse;

    float shapeEnergy = 0.0;
    float coreWhiteMix = 0.0;
    float secondaryMix = 0.0;

    if (uAuraStyle < 0.5) {
        // Style 0: TRIPLE_RING_CYBER — 3 crisp counter-rotating cyber rings + 48 ticks
        float rOuter = exp(-pow((r - 0.96) / 0.022, 2.0));
        float seg6 = smoothstep(0.20, 0.38, sin(angle * 6.0 - animPhase * 0.55));
        float rMid = exp(-pow((r - 0.76) / 0.024, 2.0)) * (0.45 + 0.55 * seg6);
        float normAng = fract((angle + 3.14159265) / 6.2831853);
        float ticks = smoothstep(0.22, 0.36, fract(normAng * 48.0)) * smoothstep(0.78, 0.64, fract(normAng * 48.0));
        float tickBand = smoothstep(0.54, 0.58, r) * smoothstep(0.68, 0.64, r);
        float rInner = exp(-pow((r - 0.42) / 0.022, 2.0)) * (0.78 + 0.22 * cos(angle * 4.0 + animPhase * 1.1));
        shapeEnergy = (rOuter * 0.95 + rMid * 0.82 + ticks * tickBand * 0.78 + rInner * 0.62) * depthMask;
        coreWhiteMix = clamp(rOuter * 0.6 + ticks * tickBand * 0.4, 0.0, 1.0);
        secondaryMix = clamp(rMid * 0.45, 0.0, 0.55);
    } else if (uAuraStyle < 1.5) {
        // Style 1: ORBIT_HALO — Tilted dual-axis orbital arcs + 3 orbiting energy nodes (loop 3 <= 16)
        float ringA = exp(-pow((r - 0.92) / 0.026, 2.0)) * (0.65 + 0.35 * sin(angle * 3.0 - animPhase * 0.95));
        float rotA = animPhase * 0.45;
        vec2 pSkew = vec2(p.x * cos(rotA) - p.y * sin(rotA) * 0.75, p.x * sin(rotA) * 0.75 + p.y * cos(rotA));
        float rSkew = length(vec2(pSkew.x * 0.92, pSkew.y * 1.18));
        float ringB = exp(-pow((rSkew - 0.72) / 0.024, 2.0)) * (0.55 + 0.45 * cos(angle * 2.0 + animPhase * 1.25));
        float orbitNodes = 0.0;
        for (int n = 0; n < 3; n++) {
            float fn = float(n);
            float na = animPhase * (0.75 + fn * 0.15) + fn * 2.094395;
            vec2 nodePos = vec2(cos(na) * 0.92, sin(na) * 0.92);
            float nd = length(p - nodePos);
            orbitNodes += exp(-nd * nd * 36.0);
        }
        float innerMist = exp(-pow((r - 0.46) / 0.06, 2.0)) * 0.38;
        shapeEnergy = (ringA * 0.88 + ringB * 0.78 + orbitNodes * 0.95 + innerMist) * depthMask;
        coreWhiteMix = clamp(orbitNodes * 0.75 + ringA * 0.35, 0.0, 1.0);
        secondaryMix = clamp(ringB * 0.60, 0.0, 0.65);
    } else if (uAuraStyle < 2.5) {
        // Style 2: PULSE_HEX — Rotating hexagonal cyber rune grid + concentric pulse
        float rotH = animPhase * 0.18;
        float ch = cos(rotH);
        float sh = sin(rotH);
        vec2 hp = vec2(p.x * ch - p.y * sh, p.x * sh + p.y * ch);
        float hexOuter = exp(-pow(sdHexagon(hp, 0.86) / 0.026, 2.0));
        float hexMid = exp(-pow(sdHexagon(hp, 0.62) / 0.024, 2.0)) * (0.70 + 0.30 * sin(animPhase * 1.6 + angle * 3.0));
        float hexInner = exp(-pow(sdHexagon(hp, 0.36) / 0.022, 2.0)) * 0.65;
        float cornerGlow = smoothstep(0.82, 0.98, abs(cos(atan(hp.y, hp.x) * 3.0))) * exp(-pow((r - 0.96) / 0.055, 2.0));
        shapeEnergy = (hexOuter * 0.92 + hexMid * 0.76 + hexInner * 0.56 + cornerGlow * 0.70) * depthMask;
        coreWhiteMix = clamp(hexOuter * 0.55 + cornerGlow * 0.55, 0.0, 1.0);
        secondaryMix = clamp(hexMid * 0.50, 0.0, 0.55);
    } else if (uAuraStyle < 3.5) {
        // Style 3: HEX_MATRIX — Analytic hexagonal honeycomb lattice + travelling data pulse (0 loops)
        vec2 gp = p * 3.2;
        vec2 cellA = fract(vec2(gp.x * 0.866025, gp.y * 0.5)) - 0.5;
        vec2 cellB = fract(vec2(gp.x * 0.866025 + 0.5, gp.y * 0.5 + 0.5)) - 0.5;
        float hexLat = min(abs(sdHexagon(cellA, 0.36)), abs(sdHexagon(cellB, 0.36)));
        float latticeLine = exp(-pow(hexLat / 0.055, 2.0)) * smoothstep(1.04, 0.78, r);
        float scanWave = exp(-pow((r - fract(animPhase * 0.22) * 1.10) / 0.09, 2.0));
        float hexRim = exp(-pow(sdHexagon(p, 0.90) / 0.024, 2.0));
        shapeEnergy = (latticeLine * (0.48 + 0.75 * scanWave) + hexRim * 0.90 + scanWave * 0.35 * smoothstep(1.05, 0.82, r)) * depthMask;
        coreWhiteMix = clamp(hexRim * 0.55 + scanWave * latticeLine * 0.50, 0.0, 1.0);
        secondaryMix = clamp(scanWave * 0.70, 0.0, 0.75);
    } else if (uAuraStyle < 4.5) {
        // Style 4: AURORA_VEIL — Twin flowing dual-tone silk aurora curtains rising behind feet (0 loops)
        float xRel = (vTexCoord.x - uAnchor.x) / max(baseRadX * 1.35, 0.05);
        float yRise = clamp((uAnchor.y - vTexCoord.y) / 0.42, 0.0, 1.0);
        float veilMask = (1.0 - isFront) * smoothstep(1.35, 0.15, abs(xRel)) * smoothstep(0.0, 0.12, yRise) * smoothstep(1.0, 0.22, yRise);
        float curtainA = 0.5 + 0.5 * sin(xRel * 5.2 + animPhase * 0.75 + sin(yRise * 4.0));
        float curtainB = 0.5 + 0.5 * cos(xRel * 7.8 - animPhase * 0.58 + yRise * 3.2);
        float baseRing = exp(-pow((r - 0.88) / 0.036, 2.0)) * (0.65 + 0.35 * sin(angle * 2.0 + animPhase));
        float silk = (pow(curtainA, 2.2) * 0.72 + pow(curtainB, 2.6) * 0.58) * veilMask;
        shapeEnergy = baseRing * 0.80 * depthMask + silk * 0.88;
        coreWhiteMix = clamp(baseRing * 0.40 + silk * 0.25, 0.0, 1.0);
        secondaryMix = clamp(curtainB * veilMask * 0.85, 0.0, 0.90);
    } else if (uAuraStyle < 5.5) {
        // Style 5: PLASMA_ARC — High-voltage crackling electric plasma rings (analytic, 0 loops)
        float boltA = sin(angle * 11.0 + animTime * 7.5) * 0.036 + cos(angle * 19.0 - animTime * 11.2) * 0.022;
        float boltB = cos(angle * 13.0 - animTime * 8.8) * 0.032 + sin(angle * 23.0 + animTime * 12.6) * 0.018;
        float arcOuter = exp(-pow((r - (0.92 + boltA)) / 0.018, 2.0));
        float arcInner = exp(-pow((r - (0.64 + boltB)) / 0.020, 2.0));
        float flashNodes = pow(0.5 + 0.5 * sin(angle * 5.0 - animTime * 6.0), 6.0) * exp(-pow((r - 0.80) / 0.10, 2.0));
        shapeEnergy = (arcOuter * 0.98 + arcInner * 0.82 + flashNodes * 0.85) * depthMask;
        coreWhiteMix = clamp(arcOuter * 0.75 + flashNodes * 0.65, 0.0, 1.0);
        secondaryMix = clamp(arcInner * 0.65, 0.0, 0.70);
    } else if (uAuraStyle < 6.5) {
        // Style 6: COSMIC_ORBIT — Dual tilted celestial ellipses + 6 orbiting starlight bodies (loop 6 <= 16)
        float rot1 = animPhase * 0.28;
        vec2 e1 = vec2(p.x * cos(rot1) - p.y * sin(rot1), p.x * sin(rot1) + p.y * cos(rot1));
        float orbit1 = exp(-pow((length(vec2(e1.x * 0.94, e1.y * 1.15)) - 0.90) / 0.020, 2.0));
        float rot2 = -animPhase * 0.34 + 1.047;
        vec2 e2 = vec2(p.x * cos(rot2) - p.y * sin(rot2), p.x * sin(rot2) + p.y * cos(rot2));
        float orbit2 = exp(-pow((length(vec2(e2.x * 1.12, e2.y * 0.86)) - 0.70) / 0.020, 2.0));
        float stars = 0.0;
        for (int c = 0; c < 6; c++) {
            float fc = float(c);
            float sa = animPhase * (0.55 + mod(fc, 3.0) * 0.18) + fc * 1.0471975;
            float sr = mix(0.90, 0.68, mod(fc, 2.0));
            vec2 sp = vec2(cos(sa) * sr, sin(sa) * sr);
            float sd = length(p - sp);
            stars += exp(-sd * sd * 46.0);
        }
        shapeEnergy = (orbit1 * 0.82 + orbit2 * 0.74 + stars * 1.05) * depthMask;
        coreWhiteMix = clamp(stars * 0.85 + orbit1 * 0.30, 0.0, 1.0);
        secondaryMix = clamp(orbit2 * 0.70, 0.0, 0.75);
    } else {
        // Style 7: CHRONO_RING — Precision mechanical dial: 12 major markers, 60 ticks & sweeping chrono hand (0 loops)
        float normAng = fract((angle + 3.14159265) / 6.2831853);
        float fineTick = smoothstep(0.24, 0.38, fract(normAng * 60.0)) * smoothstep(0.76, 0.62, fract(normAng * 60.0));
        float hourTick = smoothstep(0.86, 0.97, cos(normAng * 6.2831853 * 12.0));
        float fineBand = smoothstep(0.74, 0.78, r) * smoothstep(0.88, 0.84, r);
        float hourBand = smoothstep(0.66, 0.70, r) * smoothstep(0.92, 0.88, r);
        float bezel = exp(-pow((r - 0.96) / 0.018, 2.0)) + exp(-pow((r - 0.56) / 0.018, 2.0)) * 0.72;
        float handAng = fract(animPhase * 0.16);
        float angDiff = abs(fract(normAng - handAng + 0.5) - 0.5);
        float sweepHand = exp(-pow(angDiff / 0.012, 2.0)) * smoothstep(0.18, 0.24, r) * smoothstep(0.96, 0.88, r);
        float vernier = exp(-pow((r - 0.42) / 0.020, 2.0)) * smoothstep(0.15, 0.35, sin(angle * 4.0 + animPhase * 0.8));
        shapeEnergy = (bezel * 0.88 + fineTick * fineBand * 0.68 + hourTick * hourBand * 0.92 + sweepHand * 1.05 + vernier * 0.62) * depthMask;
        coreWhiteMix = clamp(sweepHand * 0.80 + hourTick * hourBand * 0.55, 0.0, 1.0);
        secondaryMix = clamp(vernier * 0.65 + fineTick * fineBand * 0.35, 0.0, 0.70);
    }

    // Soft character foot grounding glow (strictly back pass only; never washes out shoes or face)
    float footGlow = (1.0 - isFront) * exp(-r * r * 2.25) * 0.24;

    // Queue 9B-1 Charging FX 3 Styles (0: SCAN_UP, 1: VERTICAL_PILLAR, 2: MINIMAL_CORNER_PULSE)
    float chargeFxEnergy = 0.0;
    if (uChargeBlend > 0.05) {
        if (uChargeFxStyle < 0.5) {
            float scanR = fract(animTime * 0.45) * 1.15;
            chargeFxEnergy = exp(-pow((r - scanR) / 0.06, 2.0)) * uChargeBlend * 0.48 * depthMask;
        } else if (uChargeFxStyle < 1.5) {
            float xCol = abs(vTexCoord.x - uAnchor.x) / max(baseRadX * 0.68, 0.05);
            float yCol = smoothstep(0.02, -0.42, vTexCoord.y - uAnchor.y) * smoothstep(0.08, 0.36, vTexCoord.y);
            chargeFxEnergy = (1.0 - isFront) * exp(-xCol * xCol * 2.1) * yCol * uChargeBlend * 0.52;
        } else {
            vec2 cornerD = vec2(min(vTexCoord.x, 1.0 - vTexCoord.x) * uAspect, 1.0 - vTexCoord.y);
            float cPulse = 0.60 + 0.40 * sin(animTime * 3.2);
            chargeFxEnergy = (1.0 - isFront) * exp(-dot(cornerD, cornerD) * 18.0) * cPulse * uChargeBlend * 0.65;
        }
    }

    // Queue 9B-1 Tap FX 4 Styles (0: CYBER_RIPPLE, 1: STAR_SPARK_BURST, 2: HEX_PULSE, 3: SOFT_GLOW_BLOOM) + Unlock Wave
    float reactionWave = 0.0;
    if (uTapWave > 0.01) {
        float wR = 0.25 + (1.0 - uTapWave) * 1.35;
        if (uTapFxStyle < 0.5) {
            reactionWave += exp(-pow((r - wR) / 0.08, 2.0)) * uTapWave * 0.95 * depthMask;
        } else if (uTapFxStyle < 1.5) {
            float starRays = pow(0.5 + 0.5 * cos(angle * 6.0 + animTime * 4.0), 4.0);
            reactionWave += exp(-pow((r - wR * 0.85) / 0.14, 2.0)) * (0.45 + 0.85 * starRays) * uTapWave * depthMask;
        } else if (uTapFxStyle < 2.5) {
            float hexW = exp(-pow(sdHexagon(p, wR * 0.82) / 0.075, 2.0));
            reactionWave += hexW * uTapWave * 1.05 * depthMask;
        } else {
            float bloomW = exp(-r * r / max(0.35 + (1.0 - uTapWave) * 0.95, 0.10));
            reactionWave += bloomW * uTapWave * 0.62 * depthMask;
        }
    }
    if (uUnlockWave > 0.01) {
        float uR = 0.15 + (1.0 - uUnlockWave) * 1.55;
        reactionWave += exp(-pow((r - uR) / 0.095, 2.0)) * uUnlockWave * 0.85 * depthMask;
    }

    // Rising procedural character micro-sparks (strictly <= 12 <= 16 iterations, face & upper-torso clear on front pass)
    float sparkDens = clamp(uSparkDensity, 0.0, 1.5);
    float sparks = 0.0;
    if (sparkDens > 0.02 && uFxMaxSparks > 0.5) {
        float faceClearX = smoothstep(0.11, 0.23, abs(vTexCoord.x - uAnchor.x));
        float faceClearY = smoothstep(0.50, 0.64, vTexCoord.y);
        float upperSafe = mix(1.0, clamp(max(faceClearX, faceClearY), 0.0, 1.0), isFront);
        for (int i = 0; i < 12; i++) {
            if (float(i) >= uFxMaxSparks) break;
            float fi = float(i) + 1.0 + isFront * 17.0;
            float h1 = hashCharFx(fi * 3.71);
            float h2 = hashCharFx(fi * 7.19);
            float h3 = hashCharFx(fi * 11.43);
            float spd = (0.12 + h1 * 0.16) * (1.0 + 0.65 * uChargeBlend) * spdScale;
            float life = fract(uTime * spd + h2);
            float sx = uAnchor.x + (h3 - 0.5) * (baseRadX * 1.65) + sin(animTime * 1.8 + fi) * 0.012;
            float sy = uAnchor.y - life * 0.46;
            vec2 sd = vec2((vTexCoord.x - sx) * uAspect, vTexCoord.y - sy);
            float sz = 0.0028 * (0.70 + 0.50 * (1.0 - life));
            sparks += exp(-dot(sd, sd) / max(sz * sz, 0.000001)) * sin(life * 3.14159) * upperSafe;
        }
        sparks *= sparkDens * 0.52;
    }

    float totalAura = (shapeEnergy * 0.92 + footGlow + chargeFxEnergy + reactionWave + sparks) * intensity * energyMult;
    vec3 dualTint = mix(uAuraColor, uAuraSecondaryColor, secondaryMix);
    vec3 coreRgb = mix(dualTint, vec3(1.0), 0.22 * coreWhiteMix);
    vec3 outRgb = coreRgb * (shapeEnergy * 0.92 * intensity * energyMult) +
        uAuraColor * ((footGlow + chargeFxEnergy + reactionWave + sparks) * intensity * energyMult);
    float outAlpha = clamp(totalAura * 0.88, 0.0, 0.94);
    if (outAlpha < 0.003) discard;
    gl_FragColor = vec4(outRgb, outAlpha);
}
"""
}
// EOF_VERIFIED: GlShaderLib.kt
