package com.sanluca.still

import android.content.Context
import android.opengl.Matrix
import android.view.Surface
import android.view.TextureView
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.Entity
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.filamat.MaterialBuilder
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Snapshot di stato riutilizzabile (zero allocazioni per-frame) passato alla scena 3D Filament dell'incenso.
 */
internal class FilamentIncenseRenderState(
    var burnProgress: Float = 0f,
    var litFactor: Float = 0f,
    var smokeAlpha: Float = 0f,
    var smokeTimeSec: Float = 0f,
    var emberPulse: Float = 0.92f,
    var tiltX: Float = 0f,
    var isPreparing: Boolean = false,
    var woodColor: Color = Color.Unspecified,
    var sandLight: Color = Color.Unspecified,
    var glassOutline: Color = Color.Unspecified
)

/**
 * Cache process-wide dei pacchetti binari `.filamat` per l'incenso, compilati una sola volta
 * tramite [MaterialBuilder] (sotto il lock condiviso [FilamentCandleMaterialCache.withMaterialBuilder]).
 */
internal object FilamentIncenseMaterialCache {

    internal class CompiledPackages(
        val tray: ByteArray,
        val ash: ByteArray,
        val stick: ByteArray,
        val ember: ByteArray,
        val smoke: ByteArray
    )

    @Volatile
    private var cachedPackages: CompiledPackages? = null

    fun getOrCompilePackages(): CompiledPackages {
        cachedPackages?.let { return it }
        return FilamentCandleMaterialCache.withMaterialBuilder {
            cachedPackages?.let { return@withMaterialBuilder it }
            CompiledPackages(
                tray = buildTrayMaterialPackage(),
                ash = buildAshMaterialPackage(),
                stick = buildStickMaterialPackage(),
                ember = buildEmberMaterialPackage(),
                smoke = buildSmokeMaterialPackage()
            ).also { cachedPackages = it }
        }
    }

    private fun buildTrayMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_incense_tray_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "rimTint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "emberPos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "emberPulse")
            .material(
                """
                float hash31(float3 p) {
                    p = fract(p * 0.1031);
                    p += dot(p, p.yzx + 33.33);
                    return fract((p.x + p.y) * p.z);
                }

                float noise3(float3 p) {
                    float3 i = floor(p);
                    float3 f = fract(p);
                    float3 u = f * f * (3.0 - 2.0 * f);
                    float n000 = hash31(i + float3(0.0, 0.0, 0.0));
                    float n100 = hash31(i + float3(1.0, 0.0, 0.0));
                    float n010 = hash31(i + float3(0.0, 1.0, 0.0));
                    float n110 = hash31(i + float3(1.0, 1.0, 0.0));
                    float n001 = hash31(i + float3(0.0, 0.0, 1.0));
                    float n101 = hash31(i + float3(1.0, 0.0, 1.0));
                    float n011 = hash31(i + float3(0.0, 1.0, 1.0));
                    float n111 = hash31(i + float3(1.0, 1.0, 1.0));
                    float nx00 = mix(n000, n100, u.x);
                    float nx10 = mix(n010, n110, u.x);
                    float nx01 = mix(n001, n101, u.x);
                    float nx11 = mix(n011, n111, u.x);
                    float nxy0 = mix(nx00, nx10, u.y);
                    float nxy1 = mix(nx01, nx11, u.y);
                    return mix(nxy0, nxy1, u.z);
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 worldPos = getWorldPosition();

                    // Micro-grana minerale / ceramica naturale opaca
                    float coarse = noise3(worldPos * 22.0 + float3(3.1, 1.7, 5.4));
                    float fine = noise3(worldPos * 68.0 + float3(9.2, 4.3, 2.1));
                    float grain = coarse * 0.65 + fine * 0.35;

                    // Leggero chiaroscuro naturale tra base e labbro superiore per staccare discretamente dallo sfondo
                    float heightMask = smoothstep(0.0, 0.112, worldPos.y);
                    float baseAo = mix(0.76, 1.0, heightMask);
                    float rimHighlight = smoothstep(0.088, 0.118, worldPos.y) * 0.16;

                    float3 col = materialParams.baseColor.rgb * (0.91 + 0.16 * grain) * baseAo;
                    col = mix(col, materialParams.rimTint, rimHighlight);

                    // Riflesso caldo locale molto discreto sul bordo vicino alla brace (zero da spento)
                    float emberDist = length(worldPos - materialParams.emberPos);
                    float emberBounce = exp(-emberDist * 7.5) * materialParams.litFactor * materialParams.emberPulse;

                    material.baseColor = float4(col, 1.0);
                    material.metallic = 0.0;
                    material.roughness = clamp(0.80 + 0.09 * fine, 0.78, 0.91);
                    material.reflectance = 0.22;
                    material.emissive = float4(float3(0.95, 0.36, 0.10) * emberBounce * 0.12, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractFilamatBytes(pkg, "still_incense_tray_pbr")
    }

    private fun buildAshMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_incense_ash_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "emberPos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "emberPulse")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "trailMode")
            .material(
                """
                float hash31(float3 p) {
                    p = fract(p * 0.1031);
                    p += dot(p, p.yzx + 33.33);
                    return fract((p.x + p.y) * p.z);
                }

                float noise3(float3 p) {
                    float3 i = floor(p);
                    float3 f = fract(p);
                    float3 u = f * f * (3.0 - 2.0 * f);
                    float n000 = hash31(i + float3(0.0, 0.0, 0.0));
                    float n100 = hash31(i + float3(1.0, 0.0, 0.0));
                    float n010 = hash31(i + float3(0.0, 1.0, 0.0));
                    float n110 = hash31(i + float3(1.0, 1.0, 0.0));
                    float n001 = hash31(i + float3(0.0, 0.0, 1.0));
                    float n101 = hash31(i + float3(1.0, 0.0, 1.0));
                    float n011 = hash31(i + float3(0.0, 1.0, 1.0));
                    float n111 = hash31(i + float3(1.0, 1.0, 1.0));
                    float nx00 = mix(n000, n100, u.x);
                    float nx10 = mix(n010, n110, u.x);
                    float nx01 = mix(n001, n101, u.x);
                    float nx11 = mix(n011, n111, u.x);
                    float nxy0 = mix(nx00, nx10, u.y);
                    float nxy1 = mix(nx01, nx11, u.y);
                    return mix(nxy0, nxy1, u.z);
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 worldPos = getWorldPosition();
                    float2 uv = getUV0();

                    // Cenere fine, polverosa e opaca (doppia frequenza per micro-granulometria naturale)
                    float nMed = noise3(worldPos * 46.0 + float3(1.4, 2.7, 0.8));
                    float nFine = noise3(worldPos * 128.0 + float3(6.3, 1.2, 4.9));
                    float grain = nMed * 0.55 + nFine * 0.45;

                    float3 col = materialParams.baseColor.rgb * (0.90 + 0.19 * grain);

                    // Sul letto di cenere (trailMode == 0) sfuma leggermente il perimetro dove tocca il braciere
                    float perimeterAo = mix(1.0, 1.0 - smoothstep(0.72, 1.0, uv.x) * 0.24, 1.0 - materialParams.trailMode);
                    col *= perimeterAo;

                    // Sulla scia di cenere spenta (trailMode == 1) leggero gradiente più chiaro vicino alla brace
                    float trailDist = length(worldPos.xz - materialParams.emberPos.xz);
                    float freshAsh = (1.0 - smoothstep(0.0, 0.22, trailDist)) * materialParams.trailMode;
                    col *= (1.0 + 0.08 * freshAsh);

                    // Bagliore caldo locale proiettato SOLO sulla cenere vicina alla brace (0 quando spento)
                    float emberDist = length(worldPos - materialParams.emberPos);
                    float localGlow = exp(-emberDist * 9.5) * materialParams.litFactor * materialParams.emberPulse;
                    float3 glowColor = mix(float3(0.96, 0.34, 0.08), float3(1.0, 0.62, 0.22), clamp(localGlow, 0.0, 1.0));

                    material.baseColor = float4(col, 1.0);
                    material.metallic = 0.0;
                    material.roughness = clamp(0.94 + 0.04 * nFine, 0.93, 0.98);
                    material.reflectance = 0.12;
                    material.emissive = float4(glowColor * localGlow * 0.52, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractFilamatBytes(pkg, "still_incense_ash_pbr")
    }

    private fun buildStickMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_incense_stick_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "emberPos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "emberPulse")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "hasBurned")
            .material(
                """
                float hash31(float3 p) {
                    p = fract(p * 0.1031);
                    p += dot(p, p.yzx + 33.33);
                    return fract((p.x + p.y) * p.z);
                }

                float noise3(float3 p) {
                    float3 i = floor(p);
                    float3 f = fract(p);
                    float3 u = f * f * (3.0 - 2.0 * f);
                    float n000 = hash31(i + float3(0.0, 0.0, 0.0));
                    float n100 = hash31(i + float3(1.0, 0.0, 0.0));
                    float n010 = hash31(i + float3(0.0, 1.0, 0.0));
                    float n110 = hash31(i + float3(1.0, 1.0, 0.0));
                    float n001 = hash31(i + float3(0.0, 0.0, 1.0));
                    float n101 = hash31(i + float3(1.0, 0.0, 1.0));
                    float n011 = hash31(i + float3(0.0, 1.0, 1.0));
                    float n111 = hash31(i + float3(1.0, 1.0, 1.0));
                    float nx00 = mix(n000, n100, u.x);
                    float nx10 = mix(n010, n110, u.x);
                    float nx01 = mix(n001, n101, u.x);
                    float nx11 = mix(n011, n111, u.x);
                    float nxy0 = mix(nx00, nx10, u.y);
                    float nxy1 = mix(nx01, nx11, u.y);
                    return mix(nxy0, nxy1, u.z);
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 worldPos = getWorldPosition();

                    // Fibra naturale longitudinale opaca del bastoncino
                    float fiber = noise3(float3(worldPos.x * 16.0, worldPos.y * 115.0, worldPos.z * 115.0));
                    float speck = noise3(worldPos * 95.0);
                    float3 woodCol = materialParams.baseColor.rgb * (0.88 + 0.22 * fiber);

                    // Sottile anello carbonizzato sul fronte di combustione
                    float dx = max(worldPos.x - materialParams.emberPos.x, 0.0);
                    float charMask = (1.0 - smoothstep(0.004, 0.040, dx)) * materialParams.hasBurned;
                    float3 charCol = float3(0.07, 0.06, 0.06);
                    float3 col = mix(woodCol, charCol, charMask * 0.88);

                    // Lievissimo calore al bordo del fronte solo quando la brace è accesa
                    float frontHeat = (1.0 - smoothstep(0.0, 0.022, dx)) * materialParams.litFactor * materialParams.emberPulse;

                    material.baseColor = float4(col, 1.0);
                    material.metallic = 0.0;
                    material.roughness = clamp(0.84 + 0.08 * speck, 0.82, 0.94);
                    material.reflectance = 0.18;
                    material.emissive = float4(float3(0.95, 0.30, 0.07) * frontHeat * 0.85, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractFilamatBytes(pkg, "still_incense_stick_pbr")
    }

    private fun buildEmberMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_incense_ember_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "emberPulse")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "smokeTime")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "emberOuter")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "emberCore")
            .material(
                """
                float hash21(float2 p) {
                    p = fract(p * float2(123.34, 456.21));
                    p += dot(p, p + 45.32);
                    return fract(p.x * p.y);
                }

                float noise2(float2 p) {
                    float2 i = floor(p);
                    float2 f = fract(p);
                    float2 u = f * f * (3.0 - 2.0 * f);
                    float a = hash21(i);
                    float b = hash21(i + float2(1.0, 0.0));
                    float c = hash21(i + float2(0.0, 1.0));
                    float d = hash21(i + float2(1.0, 1.0));
                    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();

                    // uv.x == 0 è la punta anteriore (più calda), uv.x == 1 è il raccordo col bastoncino
                    float n = noise2(uv * float2(9.0, 12.0) + float2(materialParams.smokeTime * 0.25, 0.0));
                    float tipHeat = clamp(1.0 - smoothstep(0.18, 0.96, uv.x) + (n - 0.5) * 0.28, 0.0, 1.0);
                    float hotCore = smoothstep(0.45, 0.95, tipHeat);

                    float3 glowCol = mix(materialParams.emberOuter, materialParams.emberCore, hotCore);
                    float intensity = materialParams.litFactor * materialParams.emberPulse * (0.45 + 1.45 * tipHeat);

                    material.baseColor = float4(float3(0.09, 0.08, 0.08), 1.0);
                    material.metallic = 0.0;
                    material.roughness = 0.93;
                    material.reflectance = 0.12;
                    material.emissive = float4(glowCol * intensity * 1.85, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractFilamatBytes(pkg, "still_incense_ember_pbr")
    }

    private fun buildSmokeMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_incense_smoke_volumetric")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "smokeTime")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "smokeAlpha")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "tiltX")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "smokeTint")
            .material(
                """
                float hash21(highp float2 p) {
                    p = fract(p * float2(127.1, 311.7));
                    p += dot(p, p + 34.53);
                    return fract(p.x * p.y);
                }

                float noise2(highp float2 p) {
                    highp float2 i = floor(p);
                    highp float2 f = fract(p);
                    highp float2 u = f * f * (3.0 - 2.0 * f);
                    float a = hash21(i);
                    float b = hash21(i + float2(1.0, 0.0));
                    float c = hash21(i + float2(0.0, 1.0));
                    float d = hash21(i + float2(1.0, 1.0));
                    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
                }

                float fbmSmoke(highp float2 p) {
                    float v = 0.0;
                    float amp = 0.56;
                    for (int i = 0; i < 3; i++) {
                        v += amp * noise2(p);
                        p = p * 2.04 + float2(11.3, 7.1);
                        amp *= 0.48;
                    }
                    return v;
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    highp float2 uv = getUV0();
                    highp float t = materialParams.smokeTime;

                    // uv.y = 0 vicino alla brace, uv.y = 1 in cima al quad
                    highp float y = clamp(uv.y, 0.0, 1.0);
                    float tiltBend = clamp(materialParams.tiltX, -0.5, 0.5) * 0.22 * pow(y, 1.35);

                    // Moto laminare alla base che si apre in lente volute morbide salendo
                    float curlAmp = smoothstep(0.06, 0.65, y);
                    float wave1 = sin(y * 7.2 - t * 1.15) * 0.075 * curlAmp;
                    float wave2 = sin(y * 13.5 - t * 1.85 + 1.4) * 0.032 * smoothstep(0.18, 0.82, y);
                    float driftNoise = (fbmSmoke(float2(y * 2.2 - t * 0.26, 1.7)) - 0.5) * 0.13 * smoothstep(0.14, 0.85, y);

                    float centerX = 0.5 + tiltBend + wave1 + wave2 + driftNoise;
                    float dx = uv.x - centerX;

                    // Filamento principale sottile alla radice, più vaporoso in alto
                    float coreWidth = mix(0.022, 0.115, pow(y, 1.12));
                    float veilWidth = mix(0.050, 0.210, pow(y, 0.95));

                    float coreBand = exp(-(dx * dx) / max(coreWidth * coreWidth, 0.0002));
                    float veilBand = exp(-(dx * dx) / max(veilWidth * veilWidth, 0.0006));

                    // Modulazione organica di densità lungo la salita (niente bande uniformi o rigide)
                    float wispy = fbmSmoke(float2((uv.x - 0.5) * 3.8 - wave1 * 2.0, y * 4.4 - t * 0.62));
                    float ribbon = coreBand * (0.64 + 0.46 * wispy) + veilBand * (0.28 + 0.34 * wispy) * smoothstep(0.08, 0.45, y);

                    // Secondo filo leggero sfasato per naturalezza (si fonde dolcemente salendo)
                    float secCenter = 0.5 + tiltBend * 0.85 - wave1 * 0.65 + sin(y * 10.2 - t * 1.45 + 2.6) * 0.048 * curlAmp;
                    float dxSec = uv.x - secCenter;
                    float secWidth = mix(0.030, 0.145, y);
                    float secBand = exp(-(dxSec * dxSec) / max(secWidth * secWidth, 0.0004)) * smoothstep(0.16, 0.55, y) * 0.34 * wispy;

                    float density = ribbon + secBand;

                    // Contenimento rigoroso dentro il quad: alpha a 0 ben prima dei 4 bordi (zero ritagli netti)
                    float edgeX = smoothstep(0.04, 0.22, uv.x) * smoothstep(0.96, 0.78, uv.x);
                    float edgeBottom = smoothstep(0.015, 0.085, y);
                    float edgeTop = smoothstep(0.96, 0.48, y);

                    float alpha = clamp(density * edgeX * edgeBottom * edgeTop * materialParams.smokeAlpha * 0.54, 0.0, 0.64);

                    // Tinta neutra grigio-perla morbida con leggerissimo riflesso caldo solo alla radice quando acceso
                    float rootWarmth = (1.0 - smoothstep(0.0, 0.16, y)) * materialParams.litFactor;
                    float3 coolSmoke = mix(float3(0.72, 0.71, 0.69), materialParams.smokeTint, 0.24);
                    float3 warmTint = float3(0.95, 0.72, 0.54);
                    float3 smokeRgb = mix(coolSmoke, warmTint, rootWarmth * 0.28);

                    // Alpha premoltiplicato per blending pulito su qualunque tema senza bordi bianchi
                    material.baseColor = float4(smokeRgb * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return extractFilamatBytes(pkg, "still_incense_smoke_volumetric")
    }
}

/**
 * Generatore procedurale delle mesh statiche 3D dell'incenso:
 * - braciere orizzontale rettangolare-ovale dal profilo essenziale e basso;
 * - letto interno di cenere morbido e leggermente bombato;
 * - cilindro unitario `[0..1]` lungo `+X` riutilizzato sia dal bastoncino che dalla scia di cenere;
 * - punta di brace arrotondata sul fronte di combustione;
 * - quad billboard singolo per il nastro di fumo volumetrico.
 * Tutte le mesh vengono costruite una sola volta all'inizializzazione (zero rebuild per-frame).
 */
internal object FilamentIncenseMeshBuilder {

    // Contorno C-infinito rettangolare-ovale morbido e strettamente convesso (nessuno spigolo vivo)
    private fun trayContourX(theta: Float): Float =
        0.89f * cos(theta) + 0.036f * cos(3f * theta)

    private fun trayContourZ(theta: Float): Float =
        0.27f * sin(theta) - 0.014f * sin(3f * theta)

    fun createBurnerTray(engine: Engine): FilamentStaticMesh {
        val radialSegments = 48
        // Profilo sezionale (scala radiale, quota Y) dal centro base -> parete esterna -> bordo morbido -> cavità interna
        val profile = arrayOf(
            floatArrayOf(0.001f, 0.000f),
            floatArrayOf(0.740f, 0.000f),
            floatArrayOf(0.840f, 0.008f),
            floatArrayOf(0.930f, 0.032f),
            floatArrayOf(0.985f, 0.068f),
            floatArrayOf(1.005f, 0.098f),
            floatArrayOf(0.995f, 0.112f),
            floatArrayOf(0.960f, 0.118f),
            floatArrayOf(0.920f, 0.111f),
            floatArrayOf(0.890f, 0.084f),
            floatArrayOf(0.855f, 0.046f),
            floatArrayOf(0.790f, 0.024f),
            floatArrayOf(0.001f, 0.022f)
        )
        val rings = profile.size
        val cols = radialSegments + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val s = profile[r][0]
            val y = profile[r][1]
            val v = r.toFloat() / (rings - 1).toFloat()
            for (c in 0 until cols) {
                val u = c.toFloat() / radialSegments.toFloat()
                val theta = (u * 2.0 * PI).toFloat()
                val idx = r * cols + c
                positions[idx * 3] = s * trayContourX(theta)
                positions[idx * 3 + 1] = y
                positions[idx * 3 + 2] = s * trayContourZ(theta)
                uvs[idx * 2] = u
                uvs[idx * 2 + 1] = v
            }
        }

        val indices = ShortArray((rings - 1) * radialSegments * 6)
        var ptr = 0
        for (r in 0 until rings - 1) {
            for (c in 0 until radialSegments) {
                val a = (r * cols + c).toShort()
                val b = ((r + 1) * cols + c).toShort()
                val cIdx = ((r + 1) * cols + c + 1).toShort()
                val d = (r * cols + c + 1).toShort()
                // Avvolgimento CCW verso l'esterno (d/dr x d/dtheta)
                indices[ptr++] = a
                indices[ptr++] = b
                indices[ptr++] = d
                indices[ptr++] = b
                indices[ptr++] = cIdx
                indices[ptr++] = d
            }
        }

        accumulateSmoothNormals(positions, indices, normals)
        weldSeamNormals(normals, rings, radialSegments)
        return createFilamentStaticMesh(engine, positions, normals, uvs, indices)
    }

    fun createAshBed(engine: Engine): FilamentStaticMesh {
        val radialSegments = 48
        // Anelli concentrici dal bordo incastrato nella parete interna (s = 1) verso il centro (s = 0)
        val profile = arrayOf(
            floatArrayOf(1.000f, 0.056f),
            floatArrayOf(0.955f, 0.068f),
            floatArrayOf(0.875f, 0.077f),
            floatArrayOf(0.750f, 0.0815f),
            floatArrayOf(0.580f, 0.0835f),
            floatArrayOf(0.380f, 0.0845f),
            floatArrayOf(0.180f, 0.0850f),
            floatArrayOf(0.001f, 0.0852f)
        )
        val bedScale = 0.898f
        val rings = profile.size
        val cols = radialSegments + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val s = profile[r][0]
            val baseY = profile[r][1]
            for (c in 0 until cols) {
                val u = c.toFloat() / radialSegments.toFloat()
                val theta = (u * 2.0 * PI).toFloat()
                val px = s * bedScale * trayContourX(theta)
                val pz = s * bedScale * trayContourZ(theta)
                // Micro-ondulazione organica molto delicata (niente superficie rigidamente piatta)
                val ripple = (1f - s * s) * (
                    0.0014f * sin(px * 7.5f + pz * 5.2f) +
                        0.0009f * cos(px * 13.0f - pz * 9.0f)
                    )
                val idx = r * cols + c
                positions[idx * 3] = px
                positions[idx * 3 + 1] = baseY + ripple
                positions[idx * 3 + 2] = pz
                // uv.x = fattore radiale [0..1] usato dallo shader per l'AO perimetrale morbida
                uvs[idx * 2] = s
                uvs[idx * 2 + 1] = u
            }
        }

        val indices = ShortArray((rings - 1) * radialSegments * 6)
        var ptr = 0
        for (r in 0 until rings - 1) {
            for (c in 0 until radialSegments) {
                val a = (r * cols + c).toShort()
                val b = ((r + 1) * cols + c).toShort()
                val cIdx = ((r + 1) * cols + c + 1).toShort()
                val d = (r * cols + c + 1).toShort()
                // d/dr punta verso il centro (-X), d/dtheta verso +Z -> (-X) x (+Z) = +Y (verso l'alto)
                indices[ptr++] = a
                indices[ptr++] = b
                indices[ptr++] = d
                indices[ptr++] = b
                indices[ptr++] = cIdx
                indices[ptr++] = d
            }
        }

        accumulateSmoothNormals(positions, indices, normals)
        weldSeamNormals(normals, rings, radialSegments)
        return createFilamentStaticMesh(engine, positions, normals, uvs, indices)
    }

    /**
     * Cilindro orizzontale unitario da `x = 0.0` a `x = 1.0` lungo `+X` con tappi smussati.
     * Con `scaleX = unburnedLen` e `translateX = emberX`, l'estremità destra `emberX + unburnedLen`
     * resta matematicamente fissa mentre il bastoncino si accorcia solo dal fronte di combustione.
     */
    fun createHorizontalStickMesh(engine: Engine, radius: Float = 0.0175f): FilamentStaticMesh {
        val profile = arrayOf(
            floatArrayOf(0.000f, 0.0005f),
            floatArrayOf(0.002f, radius * 0.88f),
            floatArrayOf(0.012f, radius),
            floatArrayOf(0.350f, radius),
            floatArrayOf(0.650f, radius),
            floatArrayOf(0.988f, radius),
            floatArrayOf(0.998f, radius * 0.88f),
            floatArrayOf(1.000f, 0.0005f)
        )
        return createAxialTubeMesh(engine, profile)
    }

    /**
     * Piccola punta di brace arrotondata centrata sull'origine lungo X (`[-0.024, +0.020]`).
     */
    fun createEmberTipMesh(engine: Engine, radius: Float = 0.0182f): FilamentStaticMesh {
        val profile = arrayOf(
            floatArrayOf(-0.024f, 0.0005f),
            floatArrayOf(-0.021f, radius * 0.56f),
            floatArrayOf(-0.014f, radius * 0.88f),
            floatArrayOf(-0.004f, radius * 1.02f),
            floatArrayOf(0.008f, radius * 0.98f),
            floatArrayOf(0.018f, radius * 0.86f),
            floatArrayOf(0.020f, 0.0005f)
        )
        return createAxialTubeMesh(engine, profile)
    }

    private fun createAxialTubeMesh(
        engine: Engine,
        profile: Array<FloatArray>
    ): FilamentStaticMesh {
        val radialSegments = 16
        val rings = profile.size
        val cols = radialSegments + 1
        val vertexCount = rings * cols
        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val x = profile[r][0]
            val rad = profile[r][1]
            val uAxial = r.toFloat() / (rings - 1).toFloat()
            for (c in 0 until cols) {
                val vRad = c.toFloat() / radialSegments.toFloat()
                val theta = (vRad * 2.0 * PI).toFloat()
                val idx = r * cols + c
                positions[idx * 3] = x
                positions[idx * 3 + 1] = rad * cos(theta)
                positions[idx * 3 + 2] = rad * sin(theta)
                uvs[idx * 2] = uAxial
                uvs[idx * 2 + 1] = vRad
            }
        }

        val indices = ShortArray((rings - 1) * radialSegments * 6)
        var ptr = 0
        for (r in 0 until rings - 1) {
            for (c in 0 until radialSegments) {
                val a = (r * cols + c).toShort()
                val b = ((r + 1) * cols + c).toShort()
                val cIdx = ((r + 1) * cols + c + 1).toShort()
                val d = (r * cols + c + 1).toShort()
                // Avvolgimento CCW verso l'esterno (d/dtheta x d/dx)
                indices[ptr++] = a
                indices[ptr++] = d
                indices[ptr++] = b
                indices[ptr++] = d
                indices[ptr++] = cIdx
                indices[ptr++] = b
            }
        }

        accumulateSmoothNormals(positions, indices, normals)
        weldSeamNormals(normals, rings, radialSegments)
        return createFilamentStaticMesh(engine, positions, normals, uvs, indices)
    }

    fun createSmokeBillboardQuad(
        engine: Engine,
        width: Float,
        yBottom: Float,
        yTop: Float
    ): FilamentStaticMesh {
        val halfW = width * 0.5f
        val positions = floatArrayOf(
            -halfW, yBottom, 0f,
            halfW, yBottom, 0f,
            halfW, yTop, 0f,
            -halfW, yTop, 0f
        )
        val normals = floatArrayOf(
            0f, 0f, 1f,
            0f, 0f, 1f,
            0f, 0f, 1f,
            0f, 0f, 1f
        )
        val uvs = floatArrayOf(
            0f, 0f,
            1f, 0f,
            1f, 1f,
            0f, 1f
        )
        val indices = shortArrayOf(0, 1, 2, 0, 2, 3)
        return createFilamentStaticMesh(engine, positions, normals, uvs, indices)
    }
}

/**
 * Controller nativo Google Filament per lo stile "Incenso":
 * - zero ricostruzioni di mesh e zero allocazioni di heap nel loop di rendering;
 * - accorciamento lineare 0..100% del bastoncino dalla sola punta sinistra verso l'estremità destra fissa;
 * - scia di cenere progressiva dietro la brace, luce locale discreta sulla cenere vicina e nastro di fumo leggero.
 */
internal class FilamentIncenseController(
    context: Context,
    private val textureView: TextureView
) : FilamentSceneController {

    companion object {
        private const val STICK_START_X = -0.64f
        private const val STICK_END_X = 0.64f
        private const val STICK_TOTAL_LEN = STICK_END_X - STICK_START_X
        private const val STICK_Y = 0.097f
        private const val ASH_TRAIL_Y = 0.091f
    }

    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val camera: Camera
    @Entity
    private val cameraEntity: Int
    private var swapChain: SwapChain? = null
    private val displayHelper: DisplayHelper
    private val uiHelper: UiHelper
    private var indirectLight: IndirectLight? = null
    private var colorGrading: ColorGrading? = null

    private val trayMaterial: Material
    private val ashMaterial: Material
    private val stickMaterial: Material
    private val emberMaterial: Material
    private val smokeMaterial: Material

    private val trayInstance: MaterialInstance
    private val ashBedInstance: MaterialInstance
    private val ashTrailInstance: MaterialInstance
    private val stickInstance: MaterialInstance
    private val emberInstance: MaterialInstance
    private val smokeInstance: MaterialInstance

    private val allMeshes = mutableListOf<FilamentStaticMesh>()

    @Entity
    private val trayEntity: Int
    @Entity
    private val ashBedEntity: Int
    @Entity
    private val ashTrailEntity: Int
    @Entity
    private val stickEntity: Int
    @Entity
    private val emberEntity: Int
    @Entity
    private val smokeEntity: Int

    @Entity
    private val emberPointLightEntity: Int
    @Entity
    private val keyLightEntity: Int
    @Entity
    private val fillLightEntity: Int

    private val tempMatrix = FloatArray(16)
    private val stateScratch = FilamentIncenseRenderState()
    private var hasState = false
    private var lastViewportWidth = 0
    private var lastViewportHeight = 0
    private var lastFramePresented = true
    private var isDestroyed = false

    override fun didLastFramePresent(): Boolean = lastFramePresented

    init {
        FilamentCandleMaterialCache.ensureFilamentInitialized()
        val packages = FilamentIncenseMaterialCache.getOrCompilePackages()

        engine = Engine.Builder()
            .backend(Engine.Backend.OPENGL)
            .build()
        val guard = FilamentInitGuard(engine)
        try {
            renderer = guard.trackRenderer(engine.createRenderer())
            scene = guard.trackScene(engine.createScene())
            view = guard.trackView(engine.createView())

            val entityManager = EntityManager.get()
            cameraEntity = entityManager.create()
            guard.trackCamera(cameraEntity)
            camera = engine.createCamera(cameraEntity)

            colorGrading = configureTransparentFilamentView(
                engine = engine,
                renderer = renderer,
                scene = scene,
                view = view,
                camera = camera,
                guard = guard
            )

            // Materiali PBR + fumo volumetrico UNLIT trasparente
            trayMaterial = guard.createMaterial(packages.tray)
            ashMaterial = guard.createMaterial(packages.ash)
            stickMaterial = guard.createMaterial(packages.stick)
            emberMaterial = guard.createMaterial(packages.ember)
            smokeMaterial = guard.createMaterial(packages.smoke)

            trayInstance = guard.createInstance(trayMaterial)
            ashBedInstance = guard.createInstance(ashMaterial)
            ashTrailInstance = guard.createInstance(ashMaterial)
            stickInstance = guard.createInstance(stickMaterial)
            emberInstance = guard.createInstance(emberMaterial)
            smokeInstance = guard.createInstance(smokeMaterial)

            ashBedInstance.setParameter("trailMode", 0.0f)
            ashTrailInstance.setParameter("trailMode", 1.0f)

            fun addMesh(mesh: FilamentStaticMesh): FilamentStaticMesh {
                guard.trackMesh(mesh)
                allMeshes.add(mesh)
                return mesh
            }

            val trayMesh = addMesh(FilamentIncenseMeshBuilder.createBurnerTray(engine))
            val ashBedMesh = addMesh(FilamentIncenseMeshBuilder.createAshBed(engine))
            val stickUnitMesh = addMesh(FilamentIncenseMeshBuilder.createHorizontalStickMesh(engine))
            val emberMesh = addMesh(FilamentIncenseMeshBuilder.createEmberTipMesh(engine))
            val smokeMesh = addMesh(
                FilamentIncenseMeshBuilder.createSmokeBillboardQuad(
                    engine = engine,
                    width = 0.90f,
                    yBottom = -0.02f,
                    yTop = 1.12f
                )
            )

            trayEntity = guard.trackEntity(buildRenderable(trayMesh, trayInstance, castShadows = true, receiveShadows = true, priority = 4))
            ashBedEntity = guard.trackEntity(buildRenderable(ashBedMesh, ashBedInstance, castShadows = false, receiveShadows = true, priority = 4))
            ashTrailEntity = guard.trackEntity(buildRenderable(stickUnitMesh, ashTrailInstance, castShadows = false, receiveShadows = true, priority = 4))
            stickEntity = guard.trackEntity(buildRenderable(stickUnitMesh, stickInstance, castShadows = true, receiveShadows = true, priority = 4))
            emberEntity = guard.trackEntity(buildRenderable(emberMesh, emberInstance, castShadows = false, receiveShadows = false, priority = 5))
            smokeEntity = guard.trackEntity(buildRenderable(smokeMesh, smokeInstance, castShadows = false, receiveShadows = false, priority = 7))

            scene.addEntity(trayEntity)
            scene.addEntity(ashBedEntity)
            scene.addEntity(ashTrailEntity)
            scene.addEntity(stickEntity)
            scene.addEntity(emberEntity)
            scene.addEntity(smokeEntity)

            // Illuminazione 3D sobria: PointLight locale ravvicinata sulla brace + luce chiave/fill morbida + SH
            emberPointLightEntity = guard.trackEntity(entityManager.create())
            LightManager.Builder(LightManager.Type.POINT)
                .color(1.0f, 0.46f, 0.14f)
                .intensity(0.0f)
                .falloff(0.82f)
                .position(STICK_START_X, STICK_Y + 0.02f, 0.03f)
                .build(engine, emberPointLightEntity)
            scene.addEntity(emberPointLightEntity)

            keyLightEntity = guard.trackEntity(entityManager.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.96f, 0.93f, 0.89f)
                .intensity(0.68f)
                .direction(0.42f, -0.78f, -0.46f)
                .castShadows(true)
                .build(engine, keyLightEntity)
            scene.addEntity(keyLightEntity)

            fillLightEntity = guard.trackEntity(entityManager.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.76f, 0.82f, 0.92f)
                .intensity(0.36f)
                .direction(-0.62f, -0.34f, -0.70f)
                .castShadows(false)
                .build(engine, fillLightEntity)
            scene.addEntity(fillLightEntity)

            // IBL SH morbida e bilanciata (stacca il braciere scuro da OLED senza bruciare la cenere chiara)
            val shIrradiance = floatArrayOf(
                0.34f, 0.33f, 0.32f,
                0.02f, 0.02f, 0.03f,
                0.08f, 0.08f, 0.075f,
                0.02f, 0.015f, 0.01f,
                0.00f, 0.00f, 0.00f,
                0.015f, 0.015f, 0.01f,
                0.035f, 0.035f, 0.03f,
                0.01f, 0.01f, 0.01f,
                0.015f, 0.015f, 0.01f
            )
            indirectLight = IndirectLight.Builder()
                .irradiance(3, shIrradiance)
                .intensity(0.66f)
                .build(engine)
                .also {
                    guard.trackIndirectLight(it)
                    scene.indirectLight = it
                }

            // Braciere e letto di cenere statici sull'origine
            Matrix.setIdentityM(tempMatrix, 0)
            setEntityTransform(trayEntity, tempMatrix)
            setEntityTransform(ashBedEntity, tempMatrix)

            displayHelper = guard.trackDisplayHelper(DisplayHelper(context))
            uiHelper = guard.trackUiHelper(
                UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
                    isOpaque = false
                    renderCallback = object : UiHelper.RendererCallback {
                        override fun onNativeWindowChanged(surface: Surface) {
                            if (isDestroyed) return
                            swapChain?.let { engine.destroySwapChain(it) }
                            swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
                            textureView.display?.let { displayHelper.attach(renderer, it) }
                            if (hasState) {
                                applyStateToScene(stateScratch)
                                renderFrame(System.nanoTime())
                            }
                        }

                        override fun onDetachedFromSurface() {
                            displayHelper.detach()
                            swapChain?.let {
                                engine.destroySwapChain(it)
                                engine.flushAndWait()
                                swapChain = null
                            }
                        }

                        override fun onResized(width: Int, height: Int) {
                            if (isDestroyed || width <= 0 || height <= 0) return
                            lastViewportWidth = width
                            lastViewportHeight = height
                            view.viewport = Viewport(0, 0, width, height)
                            updateCameraProjection(width, height)
                            if (hasState) {
                                applyStateToScene(stateScratch)
                                renderFrame(System.nanoTime())
                            }
                        }
                    }
                }
            )
            uiHelper.attachTo(textureView)
        } catch (t: Throwable) {
            guard.rollback()
            throw t
        }
    }

    @Entity
    private fun buildRenderable(
        mesh: FilamentStaticMesh,
        materialInstance: MaterialInstance,
        castShadows: Boolean,
        receiveShadows: Boolean,
        priority: Int
    ): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, materialInstance)
            .castShadows(castShadows)
            .receiveShadows(receiveShadows)
            .priority(priority)
            .culling(false)
            .build(engine, entity)
        val tm = engine.transformManager
        if (tm.getInstance(entity) == 0) {
            tm.create(entity)
        }
        return entity
    }

    private fun setEntityTransform(@Entity entity: Int, matrix: FloatArray) {
        val tm = engine.transformManager
        val instance = tm.getInstance(entity)
        if (instance != 0) {
            tm.setTransform(instance, matrix)
        } else {
            tm.create(entity, 0, matrix)
        }
    }

    private fun updateCameraProjection(width: Int, height: Int) {
        val aspect = width.toDouble() / height.toDouble().coerceAtLeast(1.0)
        // Inquadratura 3/4 leggermente rialzata: mostra chiaramente letto di cenere, bastoncino,
        // scia di cenere, brace e un ampio spazio superiore per il nastro di fumo senza mai tagliare i bordi.
        val camDist = 2.74
        val minHorizontalHalf = 1.12
        val requiredTanHalfY = minHorizontalHalf / (camDist * aspect)
        val requiredFovY = Math.toDegrees(2.0 * atan(requiredTanHalfY))
        val verticalFov = max(33.5, requiredFovY).coerceAtMost(50.0)
        camera.setProjection(verticalFov, aspect, 0.1, 20.0, Camera.Fov.VERTICAL)
        camera.lookAt(
            0.0, 0.96, 2.68,
            0.0, 0.40, 0.0,
            0.0, 1.0, 0.0
        )
    }

    fun updateAndRender(
        burnProgress: Float,
        litFactor: Float,
        smokeAlpha: Float,
        smokeTimeSec: Float,
        emberPulse: Float,
        tiltX: Float,
        isPreparing: Boolean,
        woodColor: Color,
        sandLight: Color,
        glassOutline: Color,
        frameTimeNanos: Long
    ) {
        if (isDestroyed) return
        stateScratch.burnProgress = burnProgress
        stateScratch.litFactor = litFactor
        stateScratch.smokeAlpha = smokeAlpha
        stateScratch.smokeTimeSec = smokeTimeSec
        stateScratch.emberPulse = emberPulse
        stateScratch.tiltX = tiltX
        stateScratch.isPreparing = isPreparing
        stateScratch.woodColor = woodColor
        stateScratch.sandLight = sandLight
        stateScratch.glassOutline = glassOutline
        hasState = true
        applyStateToScene(stateScratch)
        renderFrame(frameTimeNanos)
    }

    private fun applyStateToScene(state: FilamentIncenseRenderState) {
        val burn = state.burnProgress.coerceIn(0f, 1f)
        val lit = state.litFactor.coerceIn(0f, 1f)
        val smoke = state.smokeAlpha.coerceIn(0f, 1f)
        val pulse = state.emberPulse.coerceIn(0.6f, 1.15f)
        val emberX = STICK_START_X + STICK_TOTAL_LEN * burn
        val unburnedLen = (STICK_END_X - emberX).coerceAtLeast(0f)
        val ashTrailLen = (emberX - STICK_START_X).coerceAtLeast(0f)
        val hasBurned = if (burn > 0.002f || lit > 0.01f) 1.0f else 0.0f

        val showStick = unburnedLen > 0.004f
        val showAshTrail = ashTrailLen > 0.004f
        val showEmber = (lit > 0.008f) || (burn in 0.004f..0.992f)
        val showSmoke = smoke > 0.005f

        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        try {
            // 1. Bastoncino integro rimanente: si accorcia SOLO dalla punta sinistra (emberX -> STICK_END_X fissa)
            if (showStick) {
                Matrix.setIdentityM(tempMatrix, 0)
                Matrix.translateM(tempMatrix, 0, emberX, STICK_Y, 0f)
                Matrix.scaleM(tempMatrix, 0, unburnedLen, 1f, 1f)
                setEntityTransform(stickEntity, tempMatrix)
            }

            // 2. Scia sottile di cenere spenta dietro la brace (STICK_START_X -> emberX)
            if (showAshTrail) {
                Matrix.setIdentityM(tempMatrix, 0)
                Matrix.translateM(tempMatrix, 0, STICK_START_X, ASH_TRAIL_Y, 0f)
                Matrix.scaleM(tempMatrix, 0, ashTrailLen, 0.70f, 0.86f)
                setEntityTransform(ashTrailEntity, tempMatrix)
            }

            // 3. Punta di brace ancorata esattamente al fronte di combustione
            if (showEmber) {
                val endFadeScale = if (burn >= 0.992f) (lit / 0.25f).coerceIn(0.05f, 1f) else 1f
                Matrix.setIdentityM(tempMatrix, 0)
                Matrix.translateM(tempMatrix, 0, emberX, STICK_Y, 0f)
                Matrix.scaleM(tempMatrix, 0, endFadeScale, endFadeScale, endFadeScale)
                setEntityTransform(emberEntity, tempMatrix)
            }

            // 4. Nastro di fumo ancorato precisamente alla brace corrente
            if (showSmoke) {
                Matrix.setIdentityM(tempMatrix, 0)
                Matrix.translateM(tempMatrix, 0, emberX, STICK_Y + 0.008f, 0.006f)
                Matrix.rotateM(tempMatrix, 0, -13f, 1f, 0f, 0f)
                setEntityTransform(smokeEntity, tempMatrix)
            }
        } finally {
            tm.commitLocalTransformTransaction()
        }

        // Visibilità gestita tramite layer mask (zero matrici singolari scale(0) e zero draw call quando nascosti)
        setRenderableVisible(engine, stickEntity, showStick)
        setRenderableVisible(engine, ashTrailEntity, showAshTrail)
        setRenderableVisible(engine, emberEntity, showEmber)
        setRenderableVisible(engine, smokeEntity, showSmoke)

        // 5. Palette naturale neutra derivata dai colori già presenti nel tema (nessun tema dedicato)
        val woodR = srgbToLinear(state.woodColor.red)
        val woodG = srgbToLinear(state.woodColor.green)
        val woodB = srgbToLinear(state.woodColor.blue)

        val sandLightR = srgbToLinear(state.sandLight.red)
        val sandLightG = srgbToLinear(state.sandLight.green)
        val sandLightB = srgbToLinear(state.sandLight.blue)

        val glassR = srgbToLinear(state.glassOutline.red)
        val glassG = srgbToLinear(state.glassOutline.green)
        val glassB = srgbToLinear(state.glassOutline.blue)

        // Braciere: pietra/ceramica scura opaca armonizzata col legno del tema
        val trayR = lerpFloat(0.055f, woodR, 0.30f).coerceIn(0.038f, 0.14f)
        val trayG = lerpFloat(0.048f, woodG, 0.30f).coerceIn(0.034f, 0.13f)
        val trayB = lerpFloat(0.044f, woodB, 0.30f).coerceIn(0.032f, 0.12f)
        val rimR = (trayR * 1.65f + 0.030f).coerceIn(0.07f, 0.24f)
        val rimG = (trayG * 1.65f + 0.028f).coerceIn(0.065f, 0.23f)
        val rimB = (trayB * 1.65f + 0.026f).coerceIn(0.06f, 0.22f)

        trayInstance.setParameter("baseColor", trayR, trayG, trayB, 1.0f)
        trayInstance.setParameter("rimTint", rimR, rimG, rimB)
        trayInstance.setParameter("emberPos", emberX, STICK_Y, 0.0f)
        trayInstance.setParameter("litFactor", lit)
        trayInstance.setParameter("emberPulse", pulse)

        // Letto di cenere: grigio-cenere fine opaco; scia leggermente più chiara per leggibilità
        ashBedInstance.setParameter("baseColor", 0.39f, 0.37f, 0.345f, 1.0f)
        ashBedInstance.setParameter("emberPos", emberX, STICK_Y, 0.0f)
        ashBedInstance.setParameter("litFactor", lit)
        ashBedInstance.setParameter("emberPulse", pulse)

        ashTrailInstance.setParameter("baseColor", 0.56f, 0.535f, 0.505f, 1.0f)
        ashTrailInstance.setParameter("emberPos", emberX, STICK_Y, 0.0f)
        ashTrailInstance.setParameter("litFactor", lit)
        ashTrailInstance.setParameter("emberPulse", pulse)

        // Bastoncino naturale opaco armonizzato col legno caldo del tema (alto contrasto contro la cenere anche in Inverno)
        val stickR = lerpFloat(0.20f, woodR, 0.24f).coerceIn(0.16f, 0.32f)
        val stickG = lerpFloat(0.125f, woodG, 0.24f).coerceIn(0.095f, 0.21f)
        val stickB = lerpFloat(0.072f, woodB, 0.24f).coerceIn(0.048f, 0.12f)

        stickInstance.setParameter("baseColor", stickR, stickG, stickB, 1.0f)
        stickInstance.setParameter("emberPos", emberX, STICK_Y, 0.0f)
        stickInstance.setParameter("litFactor", lit)
        stickInstance.setParameter("emberPulse", pulse)
        stickInstance.setParameter("hasBurned", hasBurned)

        // Brace calda: arancio-brace naturale indipendente da tinte fredde del tema + nucleo ambrato morbido
        val emberOuterR = 0.96f
        val emberOuterG = 0.22f
        val emberOuterB = 0.035f
        val emberCoreR = lerpFloat(1.00f, sandLightR, 0.14f)
        val emberCoreG = lerpFloat(0.70f, sandLightG, 0.14f)
        val emberCoreB = lerpFloat(0.28f, sandLightB, 0.14f)

        val prepScale = if (state.isPreparing) 0.72f else 1.0f
        emberInstance.setParameter("litFactor", lit * prepScale)
        emberInstance.setParameter("emberPulse", pulse)
        emberInstance.setParameter("smokeTime", state.smokeTimeSec)
        emberInstance.setParameter("emberOuter", emberOuterR, emberOuterG, emberOuterB)
        emberInstance.setParameter("emberCore", emberCoreR, emberCoreG, emberCoreB)

        // Fumo: tinta neutra morbida leggermente armonizzata con l'accento del tema
        smokeInstance.setParameter("smokeTime", state.smokeTimeSec)
        smokeInstance.setParameter("smokeAlpha", smoke * (if (state.isPreparing) 0.68f else 1.0f))
        smokeInstance.setParameter("litFactor", lit)
        smokeInstance.setParameter("tiltX", state.tiltX)
        smokeInstance.setParameter("smokeTint", glassR, glassG, glassB)

        // 6. PointLight locale sulla cenere vicina alla brace (0 assoluto quando spento)
        val lm = engine.lightManager
        val emberLightInst = lm.getInstance(emberPointLightEntity)
        if (emberLightInst != 0) {
            lm.setPosition(emberLightInst, emberX, STICK_Y + 0.025f, 0.035f)
            lm.setIntensity(emberLightInst, 0.85f * lit * pulse * prepScale)
        }
    }

    private fun renderFrame(frameTimeNanos: Long) {
        if (isDestroyed || !uiHelper.isReadyToRender) {
            lastFramePresented = true
            return
        }
        val activeSwapChain = swapChain ?: run {
            lastFramePresented = true
            return
        }
        if (lastViewportWidth <= 0 || lastViewportHeight <= 0) {
            lastFramePresented = true
            return
        }

        if (renderer.beginFrame(activeSwapChain, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
            lastFramePresented = true
        } else {
            lastFramePresented = false
        }
    }

    private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    override fun destroy() {
        if (isDestroyed) return
        isDestroyed = true

        uiHelper.detach()
        displayHelper.detach()

        val entities = intArrayOf(
            trayEntity,
            ashBedEntity,
            ashTrailEntity,
            stickEntity,
            emberEntity,
            smokeEntity,
            emberPointLightEntity,
            keyLightEntity,
            fillLightEntity
        )
        scene.removeEntities(entities)
        val em = EntityManager.get()
        for (entity in entities) {
            engine.destroyEntity(entity)
            em.destroy(entity)
        }

        allMeshes.forEach { mesh ->
            engine.destroyVertexBuffer(mesh.vertexBuffer)
            engine.destroyIndexBuffer(mesh.indexBuffer)
        }
        allMeshes.clear()

        engine.destroyMaterialInstance(trayInstance)
        engine.destroyMaterialInstance(ashBedInstance)
        engine.destroyMaterialInstance(ashTrailInstance)
        engine.destroyMaterialInstance(stickInstance)
        engine.destroyMaterialInstance(emberInstance)
        engine.destroyMaterialInstance(smokeInstance)

        engine.destroyMaterial(trayMaterial)
        engine.destroyMaterial(ashMaterial)
        engine.destroyMaterial(stickMaterial)
        engine.destroyMaterial(emberMaterial)
        engine.destroyMaterial(smokeMaterial)

        indirectLight?.let { engine.destroyIndirectLight(it) }
        indirectLight = null
        colorGrading?.let { engine.destroyColorGrading(it) }
        colorGrading = null

        engine.destroyCameraComponent(cameraEntity)
        em.destroy(cameraEntity)

        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)

        swapChain?.let {
            engine.destroySwapChain(it)
            swapChain = null
        }

        engine.flushAndWait()
        engine.destroy()
    }
}
