// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeRenderEffect

internal const val BURN_CARD_MS = 2_200
internal const val BURN_PAGE_MS = 2_800
internal const val BURN_FADE_MS = 200
internal const val BURN_CLOSES_AT = 0.6f
private const val ALIGHT = 0.14f
private const val LAST_MS = 300f

private const val FIRE = """
uniform shader paper;
uniform float2 size;
uniform float done;
uniform float seed;

float grain(float2 p) {
    float2 q = fract(p * float2(0.1031, 0.1030));
    q += dot(q, q.yx + 33.33);
    return fract((q.x + q.y) * q.x);
}

float cloud(float2 p) {
    float2 cell = floor(p);
    float2 f = fract(p);
    float2 s = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(grain(cell), grain(cell + float2(1.0, 0.0)), s.x),
        mix(grain(cell + float2(0.0, 1.0)), grain(cell + float2(1.0, 1.0)), s.x),
        s.y
    );
}

float fbm(float2 p) {
    return 0.5 * cloud(p) + 0.25 * cloud(p * 2.03 + 17.0) + 0.15 * cloud(p * 4.01 + 41.0) + 0.1 * cloud(p * 8.05 + 73.0);
}

half4 main(float2 at) {
    half4 here = paper.eval(at);
    float2 rim = min(at, size - at);
    float inside = clamp(min(rim.x, rim.y) / (0.5 * min(size.x, size.y)), 0.0, 1.0);
    float stays = 0.5 * inside + 0.5 * fbm(at / max(size.x, size.y) * 6.0 + seed);
    float left = stays - (done * 1.16 - 0.1);
    if (left < 0.0) return half4(0.0);
    if (left < 0.05) {
        float heat = left / 0.05;
        half3 glow = heat < 0.5
            ? mix(half3(1.0, 0.824, 0.478), half3(0.91, 0.337, 0.165), half(heat * 2.0))
            : mix(half3(0.91, 0.337, 0.165), half3(0.227, 0.165, 0.141), half(heat * 2.0 - 1.0));
        return half4(glow * here.a, here.a);
    }
    float scorch = smoothstep(0.05, 0.12, left);
    return half4(here.rgb * half(mix(0.35, 1.0, scorch)), here.a);
}
"""

private val Catching = CubicBezierEasing(0.35f, 0.05f, 0.8f, 0.85f)

internal class PaperFire(private val seed: Float = 5f) {
    private val shader = runCatching { RuntimeShader(FIRE) }.getOrNull()

    fun at(clock: Float, size: Size) = shader?.takeIf { size.width >= 1f && size.height >= 1f }?.let {
        it.setFloatUniform("size", size.width, size.height)
        it.setFloatUniform("seed", seed)
        it.setFloatUniform("done", ALIGHT + (1f - ALIGHT) * Catching.transform(clock.coerceIn(0f, 1f)))
        RenderEffect.createRuntimeShaderEffect(it, "paper").asComposeRenderEffect()
    }

    fun alpha(clock: Float, lengthMs: Int): Float =
        if (shader == null) 1f - clock.coerceIn(0f, 1f) else ((1f - clock) * lengthMs / LAST_MS).coerceIn(0f, 1f)
}
