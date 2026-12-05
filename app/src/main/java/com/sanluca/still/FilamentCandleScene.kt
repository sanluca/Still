package com.sanluca.still

import android.content.Context
import android.opengl.Matrix
import android.view.Surface
import android.view.TextureView
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.Entity
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.MathUtils
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.filamat.MaterialBuilder
import com.google.android.filament.filamat.MaterialPackage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Snapshot di stato passato da Compose alla scena 3D Google Filament della candela.
 */
internal data class FilamentCandleRenderState(
    val waxFraction: Float,
    val litFactor: Float,
    val flameTimeSec: Float,
    val swayWave: Float,
    val stretchWave: Float,
    val tiltX: Float,
    val motionIntensity: Float,
    val smokeProgress: Float,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val flameOuterColor: Color,
    val flameMidColor: Color,
    val woodColor: Color,
    val glassAccentColor: Color
)

/**
 * Cache process-wide dei pacchetti binari .filamat compilati una sola volta tramite MaterialBuilder.
 * Evita ricompilazioni GPU su rotazione schermo o cambio stile timer.
 */
internal object FilamentCandleMaterialCache {

    internal class CompiledPackages(
        val wax: ByteArray,
        val saucer: ByteArray,
        val wick: ByteArray,
        val flame: ByteArray,
        val smoke: ByteArray
    )

    @Volatile
    private var cachedPackages: CompiledPackages? = null

    @Volatile
    private var filamentInitialized = false

    private val materialBuilderLock = Any()

    fun ensureFilamentInitialized() {
        if (!filamentInitialized) {
            synchronized(this) {
                if (!filamentInitialized) {
                    Filament.init()
                    filamentInitialized = true
                }
            }
        }
    }

    internal fun <T> withMaterialBuilder(block: () -> T): T {
        synchronized(materialBuilderLock) {
            ensureFilamentInitialized()
            MaterialBuilder.init()
            return try {
                block()
            } finally {
                MaterialBuilder.shutdown()
            }
        }
    }

    fun getOrCompilePackages(): CompiledPackages {
        cachedPackages?.let { return it }
        return withMaterialBuilder {
            cachedPackages?.let { return@withMaterialBuilder it }
            CompiledPackages(
                wax = buildWaxMaterialPackage(),
                saucer = buildSaucerMaterialPackage(),
                wick = buildWickMaterialPackage(),
                flame = buildFlameMaterialPackage(),
                smoke = buildSmokeMaterialPackage()
            ).also { cachedPackages = it }
        }
    }

    private fun extractBytes(pkg: MaterialPackage, label: String): ByteArray {
        check(pkg.isValid) { "Impossibile compilare il materiale Filament: $label" }
        val buf = pkg.buffer
        val out = ByteArray(buf.remaining())
        buf.get(out)
        return out
    }

    private fun buildWaxMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_candle_wax_sss")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.SUBSURFACE)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "subsurfaceColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "flamePos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "flameColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "flicker")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "topY")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "poolMode")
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
                    float3 wp = getWorldPosition();
                    float2 uv = getUV0();

                    // Micro-grana organica della cera d'api naturale (zero effetto plastica)
                    float grainCoarse = noise3(wp * 14.0);
                    float grainFine = noise3(wp * 42.0);
                    float waxGrain = grainCoarse * 0.65 + grainFine * 0.35;

                    float3 waxAlbedo = materialParams.baseColor.rgb * (0.93 + 0.11 * waxGrain);
                    float roughness = 0.44 + 0.18 * waxGrain;
                    float thickness = 0.68;

                    // Pozzetto superiore di cera liquida fusa (poolMode == 1.0) vs colature/gocce lucide (poolMode == 2.0)
                    float meltPoolMask = 0.0;
                    float dripGlossMask = 0.0;
                    if (materialParams.poolMode > 1.5) {
                        // Cera colata e solidificata: leggermente più chiara, cremosa e lucida rispetto al fusto opaco
                        dripGlossMask = 1.0;
                        waxAlbedo = materialParams.baseColor.rgb * (1.02 + 0.07 * waxGrain);
                        roughness = 0.16 + 0.09 * waxGrain;
                        thickness = 0.22;
                    } else if (materialParams.poolMode > 0.5) {
                        float radial = uv.x;
                        meltPoolMask = 1.0 - smoothstep(0.36, 0.76, radial);
                        float wetFactor = meltPoolMask * (0.25 + 0.75 * materialParams.litFactor);
                        // Cera liquida più scura, profonda e lucida al centro del pozzetto
                        float3 liquidAmber = mix(float3(0.32, 0.16, 0.05), materialParams.flameColor * 0.72, materialParams.litFactor);
                        waxAlbedo = mix(waxAlbedo, liquidAmber, wetFactor * 0.68);
                        roughness = mix(roughness, 0.07, wetFactor);
                        thickness = mix(0.24, 0.16, meltPoolMask);
                    } else {
                        // Bordo alto del fusto più sottile e traslucido vicino alla cima
                        float depthBelowTop = clamp(materialParams.topY - wp.y, 0.0, 0.75);
                        thickness = mix(0.24, 0.85, smoothstep(0.0, 0.42, depthBelowTop));
                        // Leggero scurimento naturale verso la base a contatto con il piattino
                        float baseAO = smoothstep(0.0, 0.14, wp.y);
                        waxAlbedo *= mix(0.74, 1.0, baseAO);
                    }

                    material.baseColor = float4(waxAlbedo, 1.0);
                    material.metallic = 0.0;
                    material.roughness = clamp(roughness, 0.06, 0.88);
                    material.reflectance = mix(mix(0.36, 0.62, meltPoolMask), 0.68, dripGlossMask);
                    material.subsurfaceColor = materialParams.subsurfaceColor;
                    material.subsurfacePower = mix(7.5, 5.5, dripGlossMask);
                    material.thickness = thickness;

                    // Subsurface Scattering volumetrico interno guidato dalla distanza 3D reale dalla fiamma
                    float distToFlame = length(wp - materialParams.flamePos);
                    float depthFromRim = max(0.0, materialParams.topY - wp.y);
                    float sssFalloff = exp(-distToFlame * 4.35) * exp(-depthFromRim * 3.10);
                    float rimHighlight = exp(-abs(wp.y - materialParams.topY) * 14.0) * 0.48;
                    float poolGlow = meltPoolMask * 0.62;
                    float internalGlow = (sssFalloff * 1.15 + rimHighlight * sssFalloff + poolGlow * exp(-distToFlame * 2.4))
                        * materialParams.litFactor * materialParams.flicker;

                    float3 scatterHue = mix(
                        float3(0.95, 0.34, 0.05),
                        materialParams.flameColor,
                        clamp(sssFalloff * 0.85 + poolGlow * 0.5, 0.0, 1.0)
                    );
                    material.emissive = float4(scatterHue * internalGlow * 1.35, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "wax")
    }

    private fun buildSaucerMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_candle_chamberstick_brass_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "woodColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "rimAccent")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "flameColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "flamePos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "flicker")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "isHandle")
            .material(
                """
                float hash21(highp float2 p) {
                    highp float3 p3 = fract(float3(p.xyx) * 0.1031);
                    p3 += dot(p3, p3.yzx + 33.33);
                    return fract((p3.x + p3.y) * p3.z);
                }

                float noise2(highp float2 p) {
                    highp float2 i = floor(p);
                    float2 f = fract(p);
                    float2 u = f * f * (3.0 - 2.0 * f);
                    return mix(
                        mix(hash21(i), hash21(i + float2(1.0, 0.0)), u.x),
                        mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), u.x),
                        u.y
                    );
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 wp = getWorldPosition();
                    float2 uv = getUV0();

                    float radial = length(wp.xz);
                    float nCoarse = noise2(wp.xz * 22.0 + float2(wp.y * 14.0, 0.0));
                    float nFine = noise2(wp.xz * 64.0 + float2(0.0, wp.y * 38.0));
                    float grainNoise = nCoarse * 0.62 + nFine * 0.38;

                    // Spazzolatura direzionale: tornitura circolare sulla bugia, striatura longitudinale sul manico
                    float brushLines;
                    float anisoSheen;
                    if (materialParams.isHandle > 0.5) {
                        brushLines = 0.5 + 0.5 * sin(uv.y * 220.0 + grainNoise * 3.0);
                        anisoSheen = pow(0.5 + 0.5 * sin(uv.y * 6.28318 + 0.8), 1.8) * (0.55 + 0.45 * uv.x);
                    } else {
                        float latheFine = 0.5 + 0.5 * sin(radial * 190.0 + grainNoise * 3.4);
                        float latheMicro = 0.5 + 0.5 * sin(radial * 410.0 + nFine * 4.5);
                        brushLines = latheFine * 0.65 + latheMicro * 0.35;
                        float theta = atan(wp.z, wp.x + 1e-5);
                        anisoSheen = pow(0.5 + 0.5 * cos(theta * 2.0 + 0.70), 2.1);
                    }

                    // Palette ottone spazzolato satinato classico (spazio lineare) con lieve armonia cromatica del tema
                    float3 brassPatina = float3(0.24, 0.145, 0.045);
                    float3 brassBody = float3(0.57, 0.38, 0.125);
                    float3 brassBright = float3(0.79, 0.58, 0.23);

                    float3 themeTint = mix(materialParams.woodColor, materialParams.rimAccent, 0.55);
                    brassBody = mix(brassBody, brassBody * (0.82 + 0.36 * themeTint), 0.16);
                    brassBright = mix(brassBright, mix(brassBright, themeTint, 0.20), 0.14);

                    // uv.x codifica il rilievo tornito: 0.0 = incavo/patina, 0.5 = corpo spazzolato, 1.0 = bordi/creste lucide
                    float crestMask = smoothstep(0.55, 0.98, uv.x);
                    float creviceAO = mix(0.60, 1.0, smoothstep(0.05, 0.48, uv.x));

                    float3 albedo = mix(brassPatina, brassBody, smoothstep(0.08, 0.56, uv.x));
                    albedo = mix(albedo, brassBright, crestMask * (0.58 + 0.28 * brushLines));
                    albedo *= (0.90 + 0.15 * brushLines + 0.11 * anisoSheen);
                    albedo *= creviceAO;

                    // Leggero scurimento naturale dentro la conca alla base del colletto porta-candela
                    if (materialParams.isHandle < 0.5) {
                        float troughMask = exp(-pow((radial - 0.335) * 14.0, 2.0)) * (1.0 - smoothstep(-0.01, 0.04, wp.y));
                        albedo *= mix(1.0, 0.72, troughMask);
                    }

                    material.baseColor = float4(albedo, 1.0);
                    // Metallic calibrato per PBR mobile con IBL SH: riflessi metallici veri senza incupirsi a candela spenta
                    material.metallic = mix(0.56, 0.68, crestMask);
                    material.roughness = clamp(0.25 + 0.13 * (1.0 - brushLines) - 0.05 * crestMask, 0.19, 0.44);
                    material.reflectance = 0.72;
                    material.clearCoat = 0.24;
                    material.clearCoatRoughness = 0.25 + 0.10 * grainNoise;

                    // Riflesso caldo morbido della fiamma sulla conca, sul bordo della boccola e sul manico + lucentezza da studio
                    float distFlame = length(wp - materialParams.flamePos);
                    float studioSheen = (0.022 + 0.032 * crestMask) * (0.45 + 0.55 * anisoSheen) * creviceAO;
                    float flameCatch = exp(-distFlame * 2.55) * (0.48 + 0.52 * crestMask) * (0.65 + 0.35 * anisoSheen)
                        * materialParams.litFactor * materialParams.flicker;
                    float3 emissiveCol = brassBright * studioSheen
                        + mix(brassBright, materialParams.flameColor, 0.55) * flameCatch * 0.24;
                    material.emissive = float4(emissiveCol, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "saucer")
    }

    private fun buildWickMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_candle_wick_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "emberIntensity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();

                    // Intreccio del cotone carbonizzato lungo lo stoppino
                    float braid = 0.5 + 0.5 * sin((uv.x * 12.56637) + uv.y * 28.0);
                    float3 charColor = mix(float3(0.025, 0.018, 0.014), float3(0.08, 0.055, 0.04), braid * (1.0 - uv.y * 0.7));
                    material.baseColor = float4(charColor, 1.0);
                    material.metallic = 0.0;
                    material.roughness = 0.94;
                    material.reflectance = 0.15;

                    // Punta di brace incandescente sulla sommità dello stoppino
                    float tipMask = smoothstep(0.70, 0.98, uv.y);
                    float glowStrength = max(materialParams.litFactor * 0.95, materialParams.emberIntensity);
                    float3 emberCol = mix(float3(1.4, 0.16, 0.01), float3(2.8, 0.95, 0.18), smoothstep(0.84, 1.0, uv.y));
                    material.emissive = float4(emberCol * tipMask * glowStrength, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "wick")
    }

    private fun buildFlameMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_candle_flame_volumetric")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, MaterialBuilder.ParameterPrecision.HIGH, "time")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "sway")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "stretch")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "litFactor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "outerColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "midColor")
            .material(
                """
                float hash21(highp float2 p) {
                    highp float3 p3 = fract(float3(p.xyx) * 0.1031);
                    p3 += dot(p3, p3.yzx + 33.33);
                    return fract((p3.x + p3.y) * p3.z);
                }

                float noise(highp float2 p) {
                    highp float2 i = floor(p);
                    float2 f = fract(p);
                    float2 u = f * f * (3.0 - 2.0 * f);
                    return mix(
                        mix(hash21(i), hash21(i + float2(1.0, 0.0)), u.x),
                        mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), u.x),
                        u.y
                    );
                }

                float fbm(highp float2 p) {
                    float v = 0.0;
                    float a = 0.5;
                    for (int i = 0; i < 4; i++) {
                        v += a * noise(p);
                        p = p * 2.04 + float2(1.7, -2.3);
                        a *= 0.5;
                    }
                    return v;
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float lit = clamp(materialParams.litFactor, 0.0, 1.0);
                    if (lit <= 0.004) {
                        material.baseColor = float4(0.0);
                    } else {
                        // Coordinate della fiamma dentro il quad (uv.y = 0 in basso, uv.y = 1 in alto)
                        // Margine superiore generoso così punta, alone e micro-scintille non vengono mai tagliati
                        float baseY = 0.19;
                        float flameH = (0.45 + 0.045 * materialParams.stretch) * (0.28 + 0.72 * lit);
                        float h = (uv.y - baseY) / max(flameH, 0.05);
                        float hClamped = clamp(h, 0.0, 1.0);

                        // Domain-warped fBm per moti convettivi reali dell'aria calda (in highp per evitare overflow fp16 su Mali)
                        highp float t = materialParams.time;
                        highp float2 flowUv = float2(uv.x * 5.2, uv.y * 4.4 - t * 3.1);
                        float warp = fbm(flowUv) - 0.5;
                        float turb = fbm(flowUv * 1.45 + float2(warp * 1.1, -t * 1.4)) - 0.5;

                        // Asse centrale che si piega progressivamente verso la punta seguendo vento/inclinazione
                        float xCenter = 0.5 + materialParams.sway * pow(hClamped, 1.65) * 0.16
                            + turb * 0.050 * pow(hClamped, 0.95);
                        float dx = abs(uv.x - xCenter);

                        // Profilo fisico a goccia: base panciuta morbida -> punta sottile affusolata
                        float halfW = pow(max(hClamped, 0.0001), 0.42) * pow(max(1.0 - hClamped, 0.0001), 0.82)
                            * 0.290 * (0.45 + 0.55 * lit);
                        float dist = dx / max(halfW, 0.0012);

                        float verticalMask = smoothstep(-0.02, 0.06, h) * (1.0 - smoothstep(0.82, 1.04, h));
                        float outerMask = (1.0 - smoothstep(0.24, 1.12, dist)) * verticalMask;

                        // 1) Zona scura interna (cono di vapore non ancora combusto attorno allo stoppino)
                        float darkCone = (1.0 - smoothstep(0.12, 0.46, dist))
                            * smoothstep(0.01, 0.09, h)
                            * (1.0 - smoothstep(0.12, 0.32, h));

                        // 2) Guaina blu cobalto di combustione completa alla base della fiamma
                        float blueSheath = (1.0 - smoothstep(0.42, 1.06, dist))
                            * smoothstep(0.0, 0.05, h)
                            * (1.0 - smoothstep(0.06, 0.27, h));

                        // 3) Nucleo bianco-crema incandescente (zona luminosa di radiazione termica)
                        float hotCore = (1.0 - smoothstep(0.08, 0.68, dist))
                            * smoothstep(0.14, 0.34, h)
                            * (1.0 - smoothstep(0.44, 0.86, h));

                        // 4) Curva cromatica fisica blackbody fusa delicatamente col tema
                        float3 amberOuter = mix(float3(1.05, 0.34, 0.03), materialParams.outerColor * 1.15, 0.28);
                        float3 goldenMid = mix(float3(1.35, 0.78, 0.18), materialParams.midColor * 1.25, 0.24);
                        float3 hotWhite = float3(2.15, 1.92, 1.42);
                        float3 cobaltBlue = float3(0.10, 0.48, 1.45);

                        float heat = clamp(hClamped * 0.72 + (1.0 - dist) * 0.58 + turb * 0.16, 0.0, 1.0);
                        float3 flameCol = mix(amberOuter, goldenMid, smoothstep(0.15, 0.75, heat));
                        flameCol = mix(flameCol, hotWhite, hotCore);
                        flameCol = mix(flameCol, cobaltBlue, blueSheath * 0.82);
                        flameCol *= (1.0 - darkCone * 0.72);

                        // 5) Alone atmosferico radiale soffuso (si azzera ben prima dei bordi del quad!)
                        float2 haloCenter = float2(0.5 + materialParams.sway * 0.05, baseY + flameH * 0.44);
                        float haloDist = length((uv - haloCenter) * float2(1.0, 0.94));
                        float haloWindow = 1.0 - smoothstep(0.10, 0.45, haloDist);
                        float halo = exp(-haloDist * 7.0) * haloWindow * 0.56 * lit;
                        float3 haloCol = mix(amberOuter, goldenMid, 0.42);

                        // 6) Micro-scintille calde ascendenti sopra la punta della fiamma (come la candela originale)
                        float sparkAlpha = 0.0;
                        float sparkTopFade = 1.0 - smoothstep(0.90, 0.99, uv.y);
                        for (int s = 0; s < 8; s++) {
                            float fs = float(s);
                            highp float life = fract(t * (0.20 + 0.045 * fs) + fs * 0.371);
                            float sx = 0.5 + materialParams.sway * 0.14 * (0.6 + life * 0.65)
                                + sin(life * 5.6 + fs * 2.4) * (0.030 + 0.055 * life);
                            float sy = baseY + flameH * 0.72 + life * 0.43;
                            float dSpark = length((uv - float2(sx, sy)) * float2(1.0, 1.12));
                            float sparkFade = sin(life * 3.14159265) * (1.0 - life * 0.35);
                            sparkAlpha += (1.0 - smoothstep(0.002, 0.014, dSpark)) * sparkFade * 0.68 * lit;
                        }
                        sparkAlpha = clamp(sparkAlpha * sparkTopFade, 0.0, 0.85);

                        float bodyAlpha = clamp(outerMask * (1.0 - darkCone * 0.52) + blueSheath * 0.35, 0.0, 1.0) * lit;
                        float totalAlpha = clamp(bodyAlpha + halo * 0.65 + sparkAlpha, 0.0, 1.0);
                        float3 finalRgb = flameCol * bodyAlpha + haloCol * halo + goldenMid * 1.45 * sparkAlpha;

                        // Filament TRANSPARENT richiede premultiplied alpha
                        material.baseColor = float4(finalRgb, totalAlpha);
                    }
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "flame")
    }

    private fun buildSmokeMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_candle_smoke_volumetric")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "smokeProgress")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "time")
            .material(
                """
                float hash21(highp float2 p) {
                    highp float3 p3 = fract(float3(p.xyx) * 0.1031);
                    p3 += dot(p3, p3.yzx + 33.33);
                    return fract((p3.x + p3.y) * p3.z);
                }

                float noise(highp float2 p) {
                    highp float2 i = floor(p);
                    float2 f = fract(p);
                    float2 u = f * f * (3.0 - 2.0 * f);
                    return mix(
                        mix(hash21(i), hash21(i + float2(1.0, 0.0)), u.x),
                        mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), u.x),
                        u.y
                    );
                }

                float fbm(highp float2 p) {
                    float v = 0.0;
                    float a = 0.5;
                    for (int i = 0; i < 4; i++) {
                        v += a * noise(p);
                        p = p * 2.02 + float2(2.1, -1.9);
                        a *= 0.5;
                    }
                    return v;
                }

                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float p = clamp(materialParams.smokeProgress, 0.0, 1.0);
                    if (p <= 0.002 || p >= 0.998) {
                        material.baseColor = float4(0.0);
                    } else {
                        float2 uv = getUV0();
                        float h = uv.y; // 0 in basso (stoppino) -> 1 in alto

                        // Finestra di salita del pennacchio: parte dallo stoppino e si stacca in dissolvenza
                        float head = clamp(p / 0.58, 0.0, 1.0);
                        head = 1.0 - (1.0 - head) * (1.0 - head);
                        float tail = clamp((p - 0.28) / 0.72, 0.0, 1.0);
                        float envelope = smoothstep(tail - 0.04, tail + 0.14, h) * (1.0 - smoothstep(head - 0.16, head + 0.05, h));

                        // Transizione laminare -> turbolenta tipica del fumo reale di candela
                        float curl = (fbm(float2(uv.x * 3.8, h * 4.5 - p * 4.2)) - 0.5);
                        float sway = sin(h * 10.0 - p * 7.5) * (0.018 + 0.085 * h) + curl * (0.025 + 0.16 * h * h);
                        float centerX = 0.5 + sway + 0.055 * h * h;

                        float halfWidth = 0.014 + 0.125 * pow(h, 1.35) + 0.045 * p;
                        float dx = abs(uv.x - centerX);
                        float filament = 1.0 - smoothstep(halfWidth * 0.15, halfWidth, dx);

                        float wisps = 0.55 + 0.45 * fbm(float2((uv.x - centerX) * 9.0, h * 7.0 - p * 5.0));
                        float fadeIn = smoothstep(0.0, 0.08, p);
                        float fadeOut = pow(1.0 - p, 1.35);
                        float edgeFade = smoothstep(0.0, 0.08, uv.x) * (1.0 - smoothstep(0.92, 1.0, uv.x)) * (1.0 - smoothstep(0.86, 1.0, h));

                        float alpha = clamp(filament * envelope * wisps * fadeIn * fadeOut * edgeFade * 0.52, 0.0, 0.55);
                        float3 smokeCol = float3(0.76, 0.80, 0.86);
                        material.baseColor = float4(smokeCol * alpha, alpha);
                    }
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "smoke")
    }
}

/**
 * Struttura container per una mesh 3D Filament e le sue risorse native.
 */
private class CandleMeshData(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: Box
)

/**
 * Generatore procedurale di mesh 3D ad alta definizione con normali analitiche e tangent quaternion.
 */
private object FilamentCandleMeshBuilder {

    private fun createBuffers(
        engine: Engine,
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: ShortArray
    ): CandleMeshData {
        val vertexCount = positions.size / 3
        val tangents = FloatArray(vertexCount * 4)
        val quat = FloatArray(4)

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        for (i in 0 until vertexCount) {
            val px = positions[i * 3]
            val py = positions[i * 3 + 1]
            val pz = positions[i * 3 + 2]
            if (px < minX) minX = px
            if (py < minY) minY = py
            if (pz < minZ) minZ = pz
            if (px > maxX) maxX = px
            if (py > maxY) maxY = py
            if (pz > maxZ) maxZ = pz

            var nx = normals[i * 3]
            var ny = normals[i * 3 + 1]
            var nz = normals[i * 3 + 2]
            val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            nx /= nLen
            ny /= nLen
            nz /= nLen

            // Costruisce una base ortonormale destrorsa (T, B, N) per packTangentFrame
            val upX = if (abs(ny) < 0.95f) 0f else 1f
            val upY = if (abs(ny) < 0.95f) 1f else 0f
            val upZ = 0f

            var tx = upY * nz - upZ * ny
            var ty = upZ * nx - upX * nz
            var tz = upX * ny - upY * nx
            val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-6f)
            tx /= tLen
            ty /= tLen
            tz /= tLen

            val bx = ny * tz - nz * ty
            val by = nz * tx - nx * tz
            val bz = nx * ty - ny * tx

            MathUtils.packTangentFrame(tx, ty, tz, bx, by, bz, nx, ny, nz, quat)
            tangents[i * 4] = quat[0]
            tangents[i * 4 + 1] = quat[1]
            tangents[i * 4 + 2] = quat[2]
            tangents[i * 4 + 3] = quat[3]
        }

        val posBuffer = ByteBuffer.allocateDirect(positions.size * 4).order(ByteOrder.nativeOrder())
        posBuffer.asFloatBuffer().put(positions)
        posBuffer.rewind()

        val tanBuffer = ByteBuffer.allocateDirect(tangents.size * 4).order(ByteOrder.nativeOrder())
        tanBuffer.asFloatBuffer().put(tangents)
        tanBuffer.rewind()

        val uvBuffer = ByteBuffer.allocateDirect(uvs.size * 4).order(ByteOrder.nativeOrder())
        uvBuffer.asFloatBuffer().put(uvs)
        uvBuffer.rewind()

        val idxBuffer = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder())
        idxBuffer.asShortBuffer().put(indices)
        idxBuffer.rewind()

        val vb = VertexBuffer.Builder()
            .bufferCount(3)
            .vertexCount(vertexCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            .attribute(VertexBuffer.VertexAttribute.UV0, 2, VertexBuffer.AttributeType.FLOAT2, 0, 8)
            .build(engine)
        vb.setBufferAt(engine, 0, posBuffer)
        vb.setBufferAt(engine, 1, tanBuffer)
        vb.setBufferAt(engine, 2, uvBuffer)

        val ib = IndexBuffer.Builder()
            .indexCount(indices.size)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
        ib.setBuffer(engine, idxBuffer)

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val hx = ((maxX - minX) * 0.5f).coerceAtLeast(0.05f)
        val hy = ((maxY - minY) * 0.5f).coerceAtLeast(0.05f)
        val hz = ((maxZ - minZ) * 0.5f).coerceAtLeast(0.05f)

        return CandleMeshData(vb, ib, indices.size, Box(cx, cy, cz, hx, hy, hz))
    }

    /**
     * Genera un solido di rivoluzione 3D con profilo (r, y) e normali lisce.
     * L'ordine dei punti del profilo va dal centro/fondo verso l'esterno/alto in senso antiorario.
     */
    private fun createLatheMesh(
        engine: Engine,
        radialSegments: Int,
        profileR: FloatArray,
        profileY: FloatArray,
        profileU: FloatArray,
        heightModulation: ((theta: Float, ringIdx: Int) -> Float)? = null,
        radiusModulation: ((theta: Float, ringIdx: Int) -> Float)? = null
    ): CandleMeshData {
        val rings = profileR.size
        val cols = radialSegments + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val baseR = profileR[r]
            val baseY = profileY[r]
            val uVal = profileU[r]
            val vFrac = r.toFloat() / (rings - 1).coerceAtLeast(1)

            for (c in 0 until cols) {
                val theta = (c.toFloat() / radialSegments) * (2.0 * PI).toFloat()
                val cosT = cos(theta)
                val sinT = sin(theta)
                val rad = (baseR + (radiusModulation?.invoke(theta, r) ?: 0f)).coerceAtLeast(0.0005f)
                val y = baseY + (heightModulation?.invoke(theta, r) ?: 0f)

                val vIdx = r * cols + c
                positions[vIdx * 3] = rad * cosT
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sinT

                uvs[vIdx * 2] = uVal
                uvs[vIdx * 2 + 1] = vFrac
            }
        }

        val indices = ShortArray((rings - 1) * radialSegments * 6)
        var ptr = 0
        for (r in 0 until rings - 1) {
            for (c in 0 until radialSegments) {
                val a = r * cols + c
                val b = a + 1
                val d = (r + 1) * cols + c
                val e = d + 1

                // Triangoli con winding CCW verso l'esterno
                indices[ptr++] = a.toShort()
                indices[ptr++] = d.toShort()
                indices[ptr++] = b.toShort()

                indices[ptr++] = b.toShort()
                indices[ptr++] = d.toShort()
                indices[ptr++] = e.toShort()
            }
        }

        accumulateSmoothNormals(positions, indices, normals)
        // Salda le normali lungo la cucitura c = 0 e c = radialSegments
        for (r in 0 until rings) {
            val i0 = (r * cols) * 3
            val i1 = (r * cols + radialSegments) * 3
            val nx = normals[i0] + normals[i1]
            val ny = normals[i0 + 1] + normals[i1 + 1]
            val nz = normals[i0 + 2] + normals[i1 + 2]
            normals[i0] = nx
            normals[i0 + 1] = ny
            normals[i0 + 2] = nz
            normals[i1] = nx
            normals[i1 + 1] = ny
            normals[i1 + 2] = nz
        }

        return createBuffers(engine, positions, normals, uvs, indices)
    }

    private fun accumulateSmoothNormals(
        positions: FloatArray,
        indices: ShortArray,
        normals: FloatArray
    ) {
        var i = 0
        while (i < indices.size) {
            val ia = (indices[i].toInt() and 0xFFFF) * 3
            val ib = (indices[i + 1].toInt() and 0xFFFF) * 3
            val ic = (indices[i + 2].toInt() and 0xFFFF) * 3

            val abx = positions[ib] - positions[ia]
            val aby = positions[ib + 1] - positions[ia + 1]
            val abz = positions[ib + 2] - positions[ia + 2]

            val acx = positions[ic] - positions[ia]
            val acy = positions[ic + 1] - positions[ia + 1]
            val acz = positions[ic + 2] - positions[ia + 2]

            val nx = aby * acz - abz * acy
            val ny = abz * acx - abx * acz
            val nz = abx * acy - aby * acx

            normals[ia] += nx
            normals[ia + 1] += ny
            normals[ia + 2] += nz
            normals[ib] += nx
            normals[ib + 1] += ny
            normals[ib + 2] += nz
            normals[ic] += nx
            normals[ic + 1] += ny
            normals[ic + 2] += nz

            i += 3
        }
    }

    /**
     * 1. Bugia classica da camera in ottone spazzolato: base tornita con piedino, bacinella concava
     * con bordo arrotolato e boccola centrale bassa e svasata che abbraccia la base della candela.
     */
    fun createSaucer(engine: Engine): CandleMeshData {
        // Profilo continuo CCW dal centro inferiore -> piedino -> bacinella -> bordo -> conca -> boccola -> fondo candela
        val profileR = floatArrayOf(
            0.001f, 0.280f, 0.315f, 0.350f, 0.365f,
            0.425f, 0.468f, 0.492f, 0.506f, 0.502f, 0.486f, 0.470f,
            0.445f, 0.400f, 0.345f,
            0.320f, 0.314f, 0.300f, 0.290f, 0.286f,
            0.296f, 0.304f, 0.296f, 0.280f, 0.270f, 0.268f, 0.001f
        )
        val profileY = floatArrayOf(
            -0.070f, -0.070f, -0.076f, -0.076f, -0.064f,
            -0.044f, -0.012f, 0.028f, 0.050f, 0.062f, 0.064f, 0.052f,
            0.022f, 0.000f, -0.006f,
            -0.002f, 0.010f, 0.018f, 0.026f, 0.050f,
            0.066f, 0.076f, 0.082f, 0.080f, 0.068f, -0.002f, -0.002f
        )
        // uv.x codifica patina/incavo (0.0..0.3) vs corpo spazzolato (0.5) vs creste tornite lucide (0.85..1.0)
        val profileU = floatArrayOf(
            0.05f, 0.12f, 0.28f, 0.52f, 0.34f,
            0.52f, 0.62f, 0.78f, 0.94f, 1.00f, 0.96f, 0.72f,
            0.46f, 0.30f, 0.18f,
            0.24f, 0.86f, 0.36f, 0.50f, 0.62f,
            0.84f, 0.98f, 1.00f, 0.88f, 0.34f, 0.10f, 0.05f
        )
        return createLatheMesh(
            engine = engine,
            radialSegments = 64,
            profileR = profileR,
            profileY = profileY,
            profileU = profileU
        )
    }

    /**
     * 1b. Manico laterale ad anello con poggia-pollice a voluta della bugia in ottone spazzolato.
     * Costruito tramite due nastri/tubi ellittici estrusi lungo spline fluide nel piano XY.
     */
    fun createChamberstickHandle(engine: Engine): CandleMeshData {
        data class SpinePt(val x: Float, val y: Float, val rx: Float, val rz: Float, val sheen: Float)

        fun evalCatmullRom(pts: List<SpinePt>, tGlobal: Float): SpinePt {
            val n = pts.size - 1
            val scaled = (tGlobal * n).coerceIn(0f, n.toFloat())
            val seg = scaled.toInt().coerceAtMost(n - 1)
            val t = scaled - seg
            val p0 = pts[(seg - 1).coerceAtLeast(0)]
            val p1 = pts[seg]
            val p2 = pts[(seg + 1).coerceAtMost(n)]
            val p3 = pts[(seg + 2).coerceAtMost(n)]
            val t2 = t * t
            val t3 = t2 * t
            fun cr(v0: Float, v1: Float, v2: Float, v3: Float): Float =
                0.5f * (
                    (2f * v1) +
                        (-v0 + v2) * t +
                        (2f * v0 - 5f * v1 + 4f * v2 - v3) * t2 +
                        (-v0 + 3f * v1 - 3f * v2 + v3) * t3
                    )
            return SpinePt(
                x = cr(p0.x, p1.x, p2.x, p3.x),
                y = cr(p0.y, p1.y, p2.y, p3.y),
                rx = cr(p0.rx, p1.rx, p2.rx, p3.rx).coerceAtLeast(0.002f),
                rz = cr(p0.rz, p1.rz, p2.rz, p3.rz).coerceAtLeast(0.002f),
                sheen = cr(p0.sheen, p1.sheen, p2.sheen, p3.sheen).coerceIn(0f, 1f)
            )
        }

        // Anello porta-dito ancorato tra la parete inferiore della bacinella e il bordo superiore
        val ringControl = listOf(
            SpinePt(0.455f, -0.014f, 0.016f, 0.028f, 0.45f),
            SpinePt(0.526f, -0.036f, 0.015f, 0.026f, 0.65f),
            SpinePt(0.616f, -0.026f, 0.014f, 0.024f, 0.80f),
            SpinePt(0.660f, 0.028f, 0.014f, 0.024f, 0.94f),
            SpinePt(0.634f, 0.092f, 0.014f, 0.025f, 0.96f),
            SpinePt(0.562f, 0.114f, 0.015f, 0.028f, 0.92f),
            SpinePt(0.506f, 0.086f, 0.015f, 0.030f, 0.78f),
            SpinePt(0.486f, 0.052f, 0.016f, 0.030f, 0.55f)
        )

        // Poggia-pollice classico a piccola voluta sopra l'innesto del bordo
        val thumbControl = listOf(
            SpinePt(0.492f, 0.054f, 0.012f, 0.030f, 0.55f),
            SpinePt(0.514f, 0.096f, 0.011f, 0.033f, 0.82f),
            SpinePt(0.538f, 0.130f, 0.010f, 0.036f, 0.98f),
            SpinePt(0.522f, 0.145f, 0.008f, 0.028f, 1.00f),
            SpinePt(0.506f, 0.140f, 0.004f, 0.014f, 0.90f)
        )

        val radialSegs = 16
        val cols = radialSegs + 1
        val ringSteps = 36
        val thumbSteps = 16

        val posList = ArrayList<Float>((ringSteps + thumbSteps + 4) * cols * 3)
        val uvList = ArrayList<Float>((ringSteps + thumbSteps + 4) * cols * 2)
        val idxList = ArrayList<Short>((ringSteps + thumbSteps) * radialSegs * 6)

        fun appendSweptRibbon(control: List<SpinePt>, steps: Int, closeEndTip: Boolean) {
            val baseVertexOffset = posList.size / 3
            val samples = (0..steps).map { s -> evalCatmullRom(control, s.toFloat() / steps) }

            for (s in 0..steps) {
                val cur = samples[s]
                val prev = samples[(s - 1).coerceAtLeast(0)]
                val next = samples[(s + 1).coerceAtMost(steps)]
                val tx = next.x - prev.x
                val ty = next.y - prev.y
                val tLen = hypot(tx, ty).coerceAtLeast(1e-5f)
                // Normale nel piano XY: T x (0, 0, 1) = (ty, -tx, 0)
                val nx = ty / tLen
                val ny = -tx / tLen

                val vFrac = s.toFloat() / steps
                val tipShrink = if (closeEndTip && s == steps) 0.12f else 1.0f

                for (c in 0..radialSegs) {
                    val phi = (c.toFloat() / radialSegs) * (2.0 * PI).toFloat()
                    val cosP = cos(phi)
                    val sinP = sin(phi)
                    val px = cur.x + nx * (cur.rx * tipShrink * cosP)
                    val py = cur.y + ny * (cur.rx * tipShrink * cosP)
                    val pz = cur.rz * tipShrink * sinP

                    posList.add(px)
                    posList.add(py)
                    posList.add(pz)

                    // Crea lieve brillantezza sugli spigoli esterni del nastro di ottone
                    val rimU = (cur.sheen * (0.68f + 0.32f * abs(cosP))).coerceIn(0.15f, 1.0f)
                    uvList.add(rimU)
                    uvList.add(vFrac)
                }
            }

            for (s in 0 until steps) {
                for (c in 0 until radialSegs) {
                    val a = baseVertexOffset + s * cols + c
                    val b = a + 1
                    val d = baseVertexOffset + (s + 1) * cols + c
                    val e = d + 1
                    idxList.add(a.toShort())
                    idxList.add(d.toShort())
                    idxList.add(b.toShort())
                    idxList.add(b.toShort())
                    idxList.add(d.toShort())
                    idxList.add(e.toShort())
                }
            }
        }

        appendSweptRibbon(ringControl, ringSteps, closeEndTip = false)
        appendSweptRibbon(thumbControl, thumbSteps, closeEndTip = true)

        val positions = posList.toFloatArray()
        val uvs = uvList.toFloatArray()
        val indices = idxList.toShortArray()
        val normals = FloatArray(positions.size)
        accumulateSmoothNormals(positions, indices, normals)

        // Salda le normali lungo la cucitura c = 0 e c = radialSegs
        val totalRings = (ringSteps + 1) + (thumbSteps + 1)
        for (r in 0 until totalRings) {
            val i0 = (r * cols) * 3
            val i1 = (r * cols + radialSegs) * 3
            val sx = normals[i0] + normals[i1]
            val sy = normals[i0 + 1] + normals[i1 + 1]
            val sz = normals[i0 + 2] + normals[i1 + 2]
            normals[i0] = sx
            normals[i0 + 1] = sy
            normals[i0 + 2] = sz
            normals[i1] = sx
            normals[i1 + 1] = sy
            normals[i1 + 2] = sz
        }

        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 2. Fusto cilindrico organico della candela in cera d'api (altezza unitaria 0..1 scalata via TransformManager).
     */
    fun createWaxShaft(engine: Engine): CandleMeshData {
        val rings = 22
        val profileR = FloatArray(rings)
        val profileY = FloatArray(rings)
        val profileU = FloatArray(rings)
        for (i in 0 until rings) {
            val t = i.toFloat() / (rings - 1)
            // Leggerissima rastremazione artigianale e arrotondamento alla base
            val baseTaper = if (i == 0) 0.250f else 0.264f - 0.006f * t
            profileR[i] = baseTaper
            profileY[i] = t
            profileU[i] = 1.0f
        }
        return createLatheMesh(
            engine = engine,
            radialSegments = 64,
            profileR = profileR,
            profileY = profileY,
            profileU = profileU,
            radiusModulation = { theta, ringIdx ->
                val t = ringIdx.toFloat() / (rings - 1)
                // Micro-ondulazione organica fatta a mano
                val handPourWave = 0.0038f * sin(theta * 3f + 0.7f) +
                    0.0024f * cos(theta * 5f - 1.1f)
                handPourWave * sin(t * PI.toFloat())
            }
        )
    }

    /**
     * 3. Corona superiore scolpita + pozzetto concavo di cera fusa.
     * Si sposta verso il basso al consumo della candela mantenendo intatta la profondità 3D della conca.
     */
    fun createSculptedWaxCrown(engine: Engine): CandleMeshData {
        // Profilo dal raccordo con il fusto esterno -> labbro arrotondato -> parete interna -> fondo del pozzetto liquido
        val profileR = floatArrayOf(
            0.258f, 0.264f, 0.260f, 0.244f, 0.215f, 0.175f, 0.125f, 0.068f, 0.001f
        )
        val profileY = floatArrayOf(
            -0.050f, -0.006f, 0.016f, 0.022f, 0.002f, -0.026f, -0.044f, -0.052f, -0.055f
        )
        // uv.x codifica il raggio normalizzato (0 al centro dello stoppino, 1 sul bordo esterno) per il shader del pozzetto liquido
        val profileU = floatArrayOf(
            1.0f, 1.0f, 0.96f, 0.88f, 0.74f, 0.56f, 0.36f, 0.18f, 0.0f
        )
        return createLatheMesh(
            engine = engine,
            radialSegments = 64,
            profileR = profileR,
            profileY = profileY,
            profileU = profileU,
            heightModulation = { theta, ringIdx ->
                // Il bordo superiore (ring 1..4) ha una lieve ondulazione naturale più bassa verso la camera (+Z, sin(theta) > 0)
                // così lo sguardo entra nella conca liquida lucida e illumina la parete posteriore come una culla
                val rimWeight = when (ringIdx) {
                    1 -> 0.55f
                    2 -> 1.00f
                    3 -> 0.92f
                    4 -> 0.52f
                    5 -> 0.18f
                    else -> 0f
                }
                val organicRim = -0.022f * sin(theta) +
                    0.011f * cos(theta * 2f + 0.5f) +
                    0.007f * sin(theta * 3f - 0.8f)
                organicRim * rimWeight
            }
        )
    }

    /**
     * 4. Singola colatura di cera 3D a goccia/cordone allungato (istanziazione multipla via TransformManager).
     * Origine in cima (y = 0), scende verso y = -1.0, con rilievo pieno rivolto verso +Z e retro ancorato alla parete.
     */
    fun createWaxDrip(engine: Engine): CandleMeshData {
        val rings = 18
        val radialSegments = 16
        val cols = radialSegments + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val t = r.toFloat() / (rings - 1) // 0 in cima -> 1 sulla punta arrotondata
            val y = -t
            // Forma scultorea a lacrima: imbocco morbido sul bordo, vita sottile, goccia panciuta e lucida in punta
            val profileWidth = when {
                t < 0.08f -> 0.025f * sin((t / 0.08f) * (PI * 0.5).toFloat()).coerceAtLeast(0.08f)
                t > 0.82f -> {
                    val u = (t - 0.82f) / 0.18f
                    0.029f * sqrt((1f - u * u).coerceAtLeast(0.002f))
                }
                else -> {
                    val waist = 0.022f - 0.0065f * sin(((t - 0.08f) / 0.74f) * PI.toFloat())
                    val tipBulge = 0.0115f * ((t - 0.45f) / 0.37f).coerceIn(0f, 1f).pow(1.8f)
                    waist + tipBulge
                }
            }
            val depthFront = profileWidth * 0.96f
            val depthBack = 0.006f

            for (c in 0 until cols) {
                val theta = (c.toFloat() / radialSegments) * (2.0 * PI).toFloat()
                val sinT = sin(theta)
                val x = profileWidth * cos(theta)
                val z = if (sinT >= 0f) depthFront * sinT else depthBack * sinT

                val vIdx = r * cols + c
                positions[vIdx * 3] = x
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = z
                uvs[vIdx * 2] = 0.95f
                uvs[vIdx * 2 + 1] = t
            }
        }

        val indices = ShortArray((rings - 1) * radialSegments * 6)
        var ptr = 0
        for (r in 0 until rings - 1) {
            for (c in 0 until radialSegments) {
                val a = r * cols + c
                val b = a + 1
                val d = (r + 1) * cols + c
                val e = d + 1

                indices[ptr++] = a.toShort()
                indices[ptr++] = b.toShort()
                indices[ptr++] = d.toShort()

                indices[ptr++] = b.toShort()
                indices[ptr++] = e.toShort()
                indices[ptr++] = d.toShort()
            }
        }

        accumulateSmoothNormals(positions, indices, normals)
        for (r in 0 until rings) {
            val i0 = (r * cols) * 3
            val i1 = (r * cols + radialSegments) * 3
            val nx = normals[i0] + normals[i1]
            val ny = normals[i0 + 1] + normals[i1 + 1]
            val nz = normals[i0 + 2] + normals[i1 + 2]
            normals[i0] = nx
            normals[i0 + 1] = ny
            normals[i0 + 2] = nz
            normals[i1] = nx
            normals[i1 + 1] = ny
            normals[i1 + 2] = nz
        }
        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 5. Anello organico di cera fusa raccolta nella conca della bugia attorno alla base della boccola.
     * Profilo dall'esterno verso l'interno per normali CCW rivolte verso l'alto (+Y).
     */
    fun createWaxFootPuddle(engine: Engine): CandleMeshData {
        val profileR = floatArrayOf(0.405f, 0.382f, 0.354f, 0.328f, 0.304f)
        val profileY = floatArrayOf(-0.003f, 0.004f, 0.012f, 0.018f, 0.016f)
        val profileU = floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f, 1.0f)
        return createLatheMesh(
            engine = engine,
            radialSegments = 48,
            profileR = profileR,
            profileY = profileY,
            profileU = profileU,
            radiusModulation = { theta, ringIdx ->
                val outerW = 1f - ringIdx.toFloat() / (profileR.size - 1)
                (0.022f * sin(theta * 3f + 0.4f) + 0.014f * cos(theta * 5f - 0.9f)) * outerW
            }
        )
    }

    /**
     * 5b. Piccola goccia di cera caduta sul piattino (schizzo organico schiacciato).
     */
    fun createWaxDroplet(engine: Engine): CandleMeshData {
        val profileR = floatArrayOf(1.0f, 0.92f, 0.72f, 0.42f, 0.001f)
        val profileY = floatArrayOf(0.0f, 0.16f, 0.34f, 0.46f, 0.50f)
        val profileU = floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f, 1.0f)
        return createLatheMesh(
            engine = engine,
            radialSegments = 18,
            profileR = profileR,
            profileY = profileY,
            profileU = profileU,
            radiusModulation = { theta, ringIdx ->
                val outerW = 1f - ringIdx.toFloat() / (profileR.size - 1)
                0.08f * sin(theta * 2f + 0.7f) * outerW
            }
        )
    }

    /**
     * 6. Stoppino 3D curvo in cotone intrecciato.
     * Origine alla base nel pozzetto (y = 0), punta piegata a y = 0.098.
     */
    fun createCurvedWick(engine: Engine): CandleMeshData {
        val rings = 14
        val radialSegments = 10
        val cols = radialSegments + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        val wickHeight = 0.098f
        for (r in 0 until rings) {
            val t = r.toFloat() / (rings - 1)
            val cy = t * wickHeight
            // Curva naturale dello stoppino bruciato verso destra/avanti
            val cx = 0.014f * t * t
            val cz = 0.006f * t * t
            val radius = (0.0095f - 0.0028f * t) * if (r == rings - 1) 0.35f else 1f

            // Tangente lungo la curva dello stoppino per orientare le sezioni
            val dxdt = 0.028f * t
            val dzdt = 0.012f * t
            val len = sqrt(dxdt * dxdt + wickHeight * wickHeight + dzdt * dzdt).coerceAtLeast(1e-5f)
            val tx = dxdt / len
            val ty = wickHeight / len
            val tz = dzdt / len

            // Due assi ortogonali destrorsi (u, v, t) con v = u x t verso +Z per winding CCW verso l'esterno
            var ux = ty
            var uy = -tx
            val uz = 0f
            val uLen = hypot(ux, uy).coerceAtLeast(1e-5f)
            ux /= uLen
            uy /= uLen

            val vx = uy * tz - uz * ty
            val vy = uz * tx - ux * tz
            val vz = ux * ty - uy * tx

            for (c in 0 until cols) {
                val theta = (c.toFloat() / radialSegments) * (2.0 * PI).toFloat()
                val cosT = cos(theta)
                val sinT = sin(theta)

                val nx = ux * cosT + vx * sinT
                val ny = uy * cosT + vy * sinT
                val nz = uz * cosT + vz * sinT

                val vIdx = r * cols + c
                positions[vIdx * 3] = cx + radius * nx
                positions[vIdx * 3 + 1] = cy + radius * ny
                positions[vIdx * 3 + 2] = cz + radius * nz
                normals[vIdx * 3] = nx
                normals[vIdx * 3 + 1] = ny
                normals[vIdx * 3 + 2] = nz
                uvs[vIdx * 2] = c.toFloat() / radialSegments
                uvs[vIdx * 2 + 1] = t
            }
        }

        val indices = ShortArray((rings - 1) * radialSegments * 6)
        var ptr = 0
        for (r in 0 until rings - 1) {
            for (c in 0 until radialSegments) {
                val a = r * cols + c
                val b = a + 1
                val d = (r + 1) * cols + c
                val e = d + 1

                indices[ptr++] = a.toShort()
                indices[ptr++] = d.toShort()
                indices[ptr++] = b.toShort()

                indices[ptr++] = b.toShort()
                indices[ptr++] = d.toShort()
                indices[ptr++] = e.toShort()
            }
        }

        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 7. Quad 3D verticale centrato in X (da -width/2 a +width/2) e da yBottom a yTop, front-facing (+Z).
     */
    fun createBillboardQuad(
        engine: Engine,
        width: Float,
        yBottom: Float,
        yTop: Float
    ): CandleMeshData {
        val hw = width * 0.5f
        val positions = floatArrayOf(
            -hw, yBottom, 0f,
             hw, yBottom, 0f,
             hw, yTop,    0f,
            -hw, yTop,    0f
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
        return createBuffers(engine, positions, normals, uvs, indices)
    }
}

/**
 * Controller completo della scena 3D Google Filament per la candela.
 * Deve essere creato, aggiornato e distrutto esclusivamente sul Main Thread.
 */
internal class FilamentCandleController(
    context: Context,
    private val textureView: TextureView
) {
    private data class DripSpec(
        val angleRad: Float,
        val reach: Float,
        val scaleWidth: Float,
        val threshold: Float
    )

    private data class WaxSpeckSpec(
        val x: Float,
        val z: Float,
        val radius: Float,
        val threshold: Float
    )

    // 10 colature frontali con le stesse soglie e progressione della candela originale
    private val dripSpecs = listOf(
        DripSpec(angleRad = 2.08f, reach = 1.00f, scaleWidth = 1.16f, threshold = 0.02f),
        DripSpec(angleRad = 1.12f, reach = 1.00f, scaleWidth = 1.06f, threshold = 0.07f),
        DripSpec(angleRad = 1.66f, reach = 0.62f, scaleWidth = 0.92f, threshold = 0.13f),
        DripSpec(angleRad = 2.48f, reach = 1.00f, scaleWidth = 1.12f, threshold = 0.20f),
        DripSpec(angleRad = 0.72f, reach = 1.00f, scaleWidth = 1.04f, threshold = 0.28f),
        DripSpec(angleRad = 1.40f, reach = 0.78f, scaleWidth = 0.90f, threshold = 0.36f),
        DripSpec(angleRad = 1.88f, reach = 1.00f, scaleWidth = 1.08f, threshold = 0.45f),
        DripSpec(angleRad = 0.94f, reach = 0.58f, scaleWidth = 0.94f, threshold = 0.54f),
        DripSpec(angleRad = 2.28f, reach = 1.00f, scaleWidth = 1.10f, threshold = 0.63f),
        DripSpec(angleRad = 1.24f, reach = 1.00f, scaleWidth = 0.98f, threshold = 0.72f)
    )

    // 6 gocce di cera sul piattino con le stesse soglie della candela originale
    private val waxSpeckSpecs = listOf(
        WaxSpeckSpec(x = -0.28f, z = 0.28f, radius = 0.026f, threshold = 0.10f),
        WaxSpeckSpec(x = 0.26f, z = 0.29f, radius = 0.023f, threshold = 0.22f),
        WaxSpeckSpec(x = -0.10f, z = 0.36f, radius = 0.020f, threshold = 0.38f),
        WaxSpeckSpec(x = 0.12f, z = 0.34f, radius = 0.025f, threshold = 0.50f),
        WaxSpeckSpec(x = -0.35f, z = 0.16f, radius = 0.021f, threshold = 0.62f),
        WaxSpeckSpec(x = 0.35f, z = 0.17f, radius = 0.022f, threshold = 0.78f)
    )

    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val camera: Camera
    @Entity private val cameraEntity: Int
    private val uiHelper: UiHelper
    private val displayHelper: DisplayHelper
    private var swapChain: SwapChain? = null
    private var colorGrading: ColorGrading? = null
    private var indirectLight: IndirectLight? = null

    // Materiali e istanze
    private val waxMaterial: Material
    private val saucerMaterial: Material
    private val wickMaterial: Material
    private val flameMaterial: Material
    private val smokeMaterial: Material

    private val waxShaftInstance: MaterialInstance
    private val waxCrownInstance: MaterialInstance
    private val waxDripInstance: MaterialInstance
    private val saucerInstance: MaterialInstance
    private val handleInstance: MaterialInstance
    private val wickInstance: MaterialInstance
    private val flameInstance: MaterialInstance
    private val smokeInstance: MaterialInstance

    // Mesh
    private val allMeshes = mutableListOf<CandleMeshData>()

    // Entità della scena
    @Entity private val saucerEntity: Int
    @Entity private val handleEntity: Int
    @Entity private val waxShaftEntity: Int
    @Entity private val waxCrownEntity: Int
    @Entity private val waxFootEntity: Int
    @Entity private val wickEntity: Int
    @Entity private val flameEntity: Int
    @Entity private val smokeEntity: Int
    private val dripEntities = IntArray(dripSpecs.size)
    private val waxSpeckEntities = IntArray(waxSpeckSpecs.size)

    // Luci 3D
    @Entity private val flamePointLightEntity: Int
    @Entity private val rimLightEntity: Int
    @Entity private val fillLightEntity: Int

    // Matrice temporanea riutilizzata per zero allocazioni per frame
    private val tempMatrix = FloatArray(16)
    private var lastViewportWidth = 0
    private var lastViewportHeight = 0
    private var latestState: FilamentCandleRenderState? = null
    private var isDestroyed = false

    init {
        val packages = FilamentCandleMaterialCache.getOrCompilePackages()
        engine = Engine.Builder()
            .backend(Engine.Backend.OPENGL)
            .build()

        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()

        val entityManager = EntityManager.get()
        cameraEntity = entityManager.create()
        camera = engine.createCamera(cameraEntity)
        // Esposizione unitaria per lavorare direttamente in lumen/lux calibrati e ACES pulito
        camera.setExposure(1.0f)

        view.scene = scene
        view.camera = camera
        // Configurazione obbligatoria per sfondo trasparente sopra StillAtmosphericBackground
        view.blendMode = View.BlendMode.TRANSLUCENT
        view.isPostProcessingEnabled = true
        view.antiAliasing = View.AntiAliasing.FXAA
        view.dithering = View.Dithering.TEMPORAL
        view.setShadowingEnabled(true)
        view.bloomOptions = View.BloomOptions().apply { enabled = false }

        colorGrading = ColorGrading.Builder()
            .toneMapper(ToneMapper.Agx())
            .build(engine)
            .also { view.colorGrading = it }

        scene.skybox = null
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
            clear = true
        }

        // Compila/carica i 5 materiali PBR dai pacchetti binari in cache
        waxMaterial = createMaterial(packages.wax)
        saucerMaterial = createMaterial(packages.saucer)
        wickMaterial = createMaterial(packages.wick)
        flameMaterial = createMaterial(packages.flame)
        smokeMaterial = createMaterial(packages.smoke)

        waxShaftInstance = waxMaterial.createInstance()
        waxCrownInstance = waxMaterial.createInstance()
        waxDripInstance = waxMaterial.createInstance()
        saucerInstance = saucerMaterial.createInstance()
        handleInstance = saucerMaterial.createInstance()
        wickInstance = wickMaterial.createInstance()
        flameInstance = flameMaterial.createInstance()
        smokeInstance = smokeMaterial.createInstance()

        saucerInstance.setParameter("isHandle", 0.0f)
        handleInstance.setParameter("isHandle", 1.0f)

        // Parametri fissi per distinguere fusto (0), pozzetto liquido (1) e colature/gocce lucide (2)
        waxShaftInstance.setParameter("baseColor", 0.86f, 0.77f, 0.60f, 1.0f)
        waxShaftInstance.setParameter("subsurfaceColor", 0.96f, 0.34f, 0.06f)
        waxShaftInstance.setParameter("poolMode", 0.0f)

        waxCrownInstance.setParameter("baseColor", 0.89f, 0.80f, 0.63f, 1.0f)
        waxCrownInstance.setParameter("subsurfaceColor", 1.0f, 0.42f, 0.08f)
        waxCrownInstance.setParameter("poolMode", 1.0f)

        waxDripInstance.setParameter("baseColor", 0.95f, 0.89f, 0.74f, 1.0f)
        waxDripInstance.setParameter("subsurfaceColor", 1.0f, 0.45f, 0.10f)
        waxDripInstance.setParameter("poolMode", 2.0f)

        // Costruisce le mesh 3D procedurali
        val saucerMesh = FilamentCandleMeshBuilder.createSaucer(engine).also { allMeshes.add(it) }
        val handleMesh = FilamentCandleMeshBuilder.createChamberstickHandle(engine).also { allMeshes.add(it) }
        val waxShaftMesh = FilamentCandleMeshBuilder.createWaxShaft(engine).also { allMeshes.add(it) }
        val waxCrownMesh = FilamentCandleMeshBuilder.createSculptedWaxCrown(engine).also { allMeshes.add(it) }
        val waxDripMesh = FilamentCandleMeshBuilder.createWaxDrip(engine).also { allMeshes.add(it) }
        val waxFootMesh = FilamentCandleMeshBuilder.createWaxFootPuddle(engine).also { allMeshes.add(it) }
        val waxDropletMesh = FilamentCandleMeshBuilder.createWaxDroplet(engine).also { allMeshes.add(it) }
        val wickMesh = FilamentCandleMeshBuilder.createCurvedWick(engine).also { allMeshes.add(it) }
        val flameMesh = FilamentCandleMeshBuilder.createBillboardQuad(
            engine = engine,
            width = 0.64f,
            yBottom = -0.14f,
            yTop = 0.54f
        ).also { allMeshes.add(it) }
        val smokeMesh = FilamentCandleMeshBuilder.createBillboardQuad(
            engine = engine,
            width = 0.60f,
            yBottom = -0.02f,
            yTop = 0.68f
        ).also { allMeshes.add(it) }

        // Registra i renderable nella scena
        saucerEntity = buildRenderable(saucerMesh, saucerInstance, castShadows = true, receiveShadows = true, priority = 4)
        handleEntity = buildRenderable(handleMesh, handleInstance, castShadows = true, receiveShadows = true, priority = 4)
        waxShaftEntity = buildRenderable(waxShaftMesh, waxShaftInstance, castShadows = true, receiveShadows = true, priority = 4)
        waxCrownEntity = buildRenderable(waxCrownMesh, waxCrownInstance, castShadows = true, receiveShadows = true, priority = 4)
        waxFootEntity = buildRenderable(waxFootMesh, waxDripInstance, castShadows = false, receiveShadows = true, priority = 4)
        wickEntity = buildRenderable(wickMesh, wickInstance, castShadows = false, receiveShadows = true, priority = 4)
        flameEntity = buildRenderable(flameMesh, flameInstance, castShadows = false, receiveShadows = false, priority = 6)
        smokeEntity = buildRenderable(smokeMesh, smokeInstance, castShadows = false, receiveShadows = false, priority = 7)

        for (i in dripSpecs.indices) {
            dripEntities[i] = buildRenderable(
                waxDripMesh,
                waxDripInstance,
                castShadows = true,
                receiveShadows = true,
                priority = 4
            )
            scene.addEntity(dripEntities[i])
        }

        for (i in waxSpeckSpecs.indices) {
            waxSpeckEntities[i] = buildRenderable(
                waxDropletMesh,
                waxDripInstance,
                castShadows = false,
                receiveShadows = true,
                priority = 4
            )
            scene.addEntity(waxSpeckEntities[i])
        }

        scene.addEntity(saucerEntity)
        scene.addEntity(handleEntity)
        scene.addEntity(waxShaftEntity)
        scene.addEntity(waxCrownEntity)
        scene.addEntity(waxFootEntity)
        scene.addEntity(wickEntity)
        scene.addEntity(flameEntity)
        scene.addEntity(smokeEntity)

        // Illuminazione 3D fisica: PointLight dinamica nella fiamma + Rim & Fill da studio + IBL SH morbida
        flamePointLightEntity = entityManager.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.66f, 0.28f)
            .intensity(0.0f)
            .falloff(3.2f)
            .position(0.0f, 1.0f, 0.02f)
            .build(engine, flamePointLightEntity)
        scene.addEntity(flamePointLightEntity)

        rimLightEntity = entityManager.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.76f, 0.84f, 1.0f)
            .intensity(0.95f)
            .direction(0.42f, -0.68f, -0.60f)
            .castShadows(true)
            .build(engine, rimLightEntity)
        scene.addEntity(rimLightEntity)

        fillLightEntity = entityManager.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.90f, 0.78f)
            .intensity(0.38f)
            .direction(-0.55f, -0.35f, -0.76f)
            .castShadows(false)
            .build(engine, fillLightEntity)
        scene.addEntity(fillLightEntity)

        // Luce indiretta ambientale a 3 bande Spherical Harmonics (stanza da meditazione soffusa)
        val shIrradiance = floatArrayOf(
            0.34f, 0.30f, 0.27f,
            0.02f, 0.02f, 0.03f,
            0.14f, 0.13f, 0.12f,
            0.03f, 0.02f, 0.01f,
            0.00f, 0.00f, 0.00f,
            0.02f, 0.01f, 0.01f,
            0.05f, 0.04f, 0.03f,
            0.01f, 0.01f, 0.01f,
            0.03f, 0.02f, 0.01f
        )
        indirectLight = IndirectLight.Builder()
            .irradiance(3, shIrradiance)
            .intensity(0.68f)
            .build(engine)
            .also { scene.indirectLight = it }

        // Posiziona la bugia sull'origine e orienta il manico di 14° in prospettiva 3/4 destra
        Matrix.setIdentityM(tempMatrix, 0)
        setEntityTransform(saucerEntity, tempMatrix)

        Matrix.setIdentityM(tempMatrix, 0)
        Matrix.rotateM(tempMatrix, 0, 14f, 0f, 1f, 0f)
        setEntityTransform(handleEntity, tempMatrix)

        // Collega UiHelper al TextureView in modalità trasparente (setOpaque(false) PRIMA di attachTo!)
        displayHelper = DisplayHelper(context)
        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            isOpaque = false
            renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (isDestroyed) return
                    swapChain?.let { engine.destroySwapChain(it) }
                    swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
                    textureView.display?.let { displayHelper.attach(renderer, it) }
                    // Render immediato del frame corrente non appena la surface è pronta
                    latestState?.let {
                        applyStateToScene(it)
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
                    latestState?.let {
                        applyStateToScene(it)
                        renderFrame(System.nanoTime())
                    }
                }
            }
        }
        uiHelper.attachTo(textureView)
    }

    private fun createMaterial(bytes: ByteArray): Material {
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes)
        buf.rewind()
        return Material.Builder()
            .payload(buf, buf.remaining())
            .build(engine)
    }

    @Entity
    private fun buildRenderable(
        mesh: CandleMeshData,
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
        // Inquadratura macro con margine superiore e laterale generoso: fiamma, fumo e manico della bugia non vengono mai tagliati
        val verticalFov = if (aspect < 0.78) {
            (37.0 * (0.78 / aspect)).coerceAtMost(48.0)
        } else {
            37.0
        }
        camera.setProjection(verticalFov, aspect, 0.1, 12.0, Camera.Fov.VERTICAL)
        camera.lookAt(
            0.0, 0.92, 2.90,
            0.0, 0.60, 0.0,
            0.0, 1.0, 0.0
        )
    }

    fun updateAndRender(state: FilamentCandleRenderState, frameTimeNanos: Long) {
        if (isDestroyed) return
        latestState = state
        applyStateToScene(state)
        renderFrame(frameTimeNanos)
    }

    private fun applyStateToScene(state: FilamentCandleRenderState) {
        val effectiveWax = if (state.isOvertime) 0.10f else state.waxFraction.coerceIn(0.10f, 1.0f)
        val burnProgress = ((1f - effectiveWax) / 0.90f).coerceIn(0f, 1f)
        val lit = state.litFactor.coerceIn(0f, 1f)

        val minTopY = 0.16f
        val maxTopY = 0.78f
        val candleTopY = minTopY + (maxTopY - minTopY) * ((effectiveWax - 0.10f) / 0.90f)

        val wickBaseY = candleTopY - 0.050f
        val wickTipX = 0.014f
        val wickTipY = wickBaseY + 0.098f
        val wickTipZ = 0.006f

        val combinedSway = (state.swayWave * state.motionIntensity + state.tiltX * 0.85f).coerceIn(-1.5f, 1.5f)
        val flicker = 0.92f + 0.10f * state.stretchWave * state.motionIntensity
        val flameScale = when {
            state.isPreparing -> 0.78f
            state.isOvertime -> 1.12f
            else -> 1.0f
        }
        val smokeT = state.smokeProgress.coerceIn(0f, 1f)

        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        try {
            // 1. Scala verticale del fusto cera + traslazione della corona concava superiore
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.scaleM(tempMatrix, 0, 1f, candleTopY, 1f)
            setEntityTransform(waxShaftEntity, tempMatrix)

            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, 0f, candleTopY, 0f)
            setEntityTransform(waxCrownEntity, tempMatrix)

            // 2. Stoppino 3D nel centro del pozzetto fuso
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, 0f, wickBaseY, 0f)
            setEntityTransform(wickEntity, tempMatrix)

            // 3. Colature 3D progressive lungo la parete esterna della candela (identiche alla candela originale)
            var groundedSum = 0f
            var groundedCount = 0
            for (i in dripSpecs.indices) {
                val spec = dripSpecs[i]
                val raw = ((burnProgress - spec.threshold) / 0.28f).coerceIn(0f, 1f)
                val growth = raw * raw * (3f - 2f * raw)
                if (spec.reach >= 0.95f) {
                    groundedCount++
                    groundedSum += growth
                }

                val birthTopY = maxTopY - (maxTopY - minTopY) * spec.threshold
                val dripTopY = minOf(birthTopY, candleTopY - 0.004f)
                val dripBottomY = (birthTopY - birthTopY * spec.reach * growth).coerceAtLeast(0.056f)
                val dripLen = (dripTopY - dripBottomY).coerceAtLeast(0f)

                Matrix.setIdentityM(tempMatrix, 0)
                if (dripLen > 0.015f) {
                    val shaftRadius = 0.264f - 0.006f * (dripTopY / maxTopY).coerceIn(0f, 1f)
                    val dx = shaftRadius * cos(spec.angleRad)
                    val dz = shaftRadius * sin(spec.angleRad)
                    val rotYDeg = Math.toDegrees((PI * 0.5 - spec.angleRad)).toFloat()
                    Matrix.translateM(tempMatrix, 0, dx, dripTopY, dz)
                    Matrix.rotateM(tempMatrix, 0, rotYDeg, 0f, 1f, 0f)
                    val wScale = spec.scaleWidth * (0.68f + 0.32f * growth)
                    Matrix.scaleM(tempMatrix, 0, wScale, dripLen, wScale)
                } else {
                    Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
                }
                setEntityTransform(dripEntities[i], tempMatrix)
            }

            // 4. Piede di cera fusa nella conca della bugia attorno alla boccola man mano che la candela brucia
            val footFrac = if (groundedCount > 0) (groundedSum / groundedCount).coerceIn(0f, 1f) else 0f
            Matrix.setIdentityM(tempMatrix, 0)
            if (footFrac > 0.01f) {
                val xzScale = 0.92f + 0.12f * footFrac
                val yScale = 0.30f + 0.85f * footFrac
                Matrix.translateM(tempMatrix, 0, 0f, 0.001f, 0f)
                Matrix.scaleM(tempMatrix, 0, xzScale, yScale, xzScale)
            } else {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(waxFootEntity, tempMatrix)

            // 4b. Gocce di cera cadute nella bacinella della bugia
            for (i in waxSpeckSpecs.indices) {
                val speck = waxSpeckSpecs[i]
                val sRaw = ((burnProgress - speck.threshold) / 0.14f).coerceIn(0f, 1f)
                val sGrow = sRaw * sRaw * (3f - 2f * sRaw)
                Matrix.setIdentityM(tempMatrix, 0)
                if (sGrow > 0.02f) {
                    val distFromCenter = hypot(speck.x, speck.z)
                    // Segue esattamente la curvatura interna della bacinella in ottone
                    val dishY = when {
                        distFromCenter <= 0.345f -> -0.005f
                        distFromCenter <= 0.400f -> -0.005f + ((distFromCenter - 0.345f) / 0.055f) * 0.006f
                        else -> 0.001f + ((distFromCenter - 0.400f) / 0.045f) * 0.021f
                    }
                    val rScale = speck.radius * sGrow
                    Matrix.translateM(tempMatrix, 0, speck.x, dishY, speck.z)
                    Matrix.scaleM(tempMatrix, 0, rScale, rScale * 0.72f, rScale)
                } else {
                    Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
                }
                setEntityTransform(waxSpeckEntities[i], tempMatrix)
            }

            // 5. Fiamma volumetrica 3D centrata sulla punta dello stoppino (allineata al pitch della camera)
            Matrix.setIdentityM(tempMatrix, 0)
            if (lit > 0.005f) {
                Matrix.translateM(tempMatrix, 0, wickTipX, wickTipY - 0.014f, wickTipZ + 0.008f)
                Matrix.rotateM(tempMatrix, 0, -6.2f, 1f, 0f, 0f)
                Matrix.scaleM(tempMatrix, 0, flameScale, flameScale, 1f)
            } else {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(flameEntity, tempMatrix)

            // 6. Pennacchio di fumo volumetrico allo spegnimento
            Matrix.setIdentityM(tempMatrix, 0)
            if (smokeT in 0.002f..0.998f && lit < 0.25f) {
                Matrix.translateM(tempMatrix, 0, wickTipX, wickTipY - 0.005f, wickTipZ + 0.01f)
                Matrix.rotateM(tempMatrix, 0, -6.2f, 1f, 0f, 0f)
            } else {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(smokeEntity, tempMatrix)
        } finally {
            tm.commitLocalTransformTransaction()
        }

        // 7. Aggiornamento uniform materiali PBR (spazio lineare!)
        val outerR = srgbToLinear(state.flameOuterColor.red)
        val outerG = srgbToLinear(state.flameOuterColor.green)
        val outerB = srgbToLinear(state.flameOuterColor.blue)

        val midR = srgbToLinear(state.flameMidColor.red)
        val midG = srgbToLinear(state.flameMidColor.green)
        val midB = srgbToLinear(state.flameMidColor.blue)

        val flameLightR = (0.72f * 1.0f + 0.28f * midR).coerceIn(0f, 1.2f)
        val flameLightG = (0.72f * 0.62f + 0.28f * midG).coerceIn(0f, 1.2f)
        val flameLightB = (0.72f * 0.22f + 0.28f * midB).coerceIn(0f, 1.2f)

        val flamePosX = wickTipX + combinedSway * 0.032f
        val flamePosY = wickTipY + 0.14f * flameScale
        val flamePosZ = wickTipZ + 0.015f

        waxShaftInstance.setParameter("flamePos", flamePosX, flamePosY, flamePosZ)
        waxShaftInstance.setParameter("flameColor", flameLightR, flameLightG, flameLightB)
        waxShaftInstance.setParameter("litFactor", lit)
        waxShaftInstance.setParameter("flicker", flicker)
        waxShaftInstance.setParameter("topY", candleTopY)

        waxCrownInstance.setParameter("flamePos", flamePosX, flamePosY, flamePosZ)
        waxCrownInstance.setParameter("flameColor", flameLightR, flameLightG, flameLightB)
        waxCrownInstance.setParameter("litFactor", lit)
        waxCrownInstance.setParameter("flicker", flicker)
        waxCrownInstance.setParameter("topY", candleTopY)

        waxDripInstance.setParameter("flamePos", flamePosX, flamePosY, flamePosZ)
        waxDripInstance.setParameter("flameColor", flameLightR, flameLightG, flameLightB)
        waxDripInstance.setParameter("litFactor", lit)
        waxDripInstance.setParameter("flicker", flicker)
        waxDripInstance.setParameter("topY", candleTopY)

        val woodR = srgbToLinear(state.woodColor.red)
        val woodG = srgbToLinear(state.woodColor.green)
        val woodB = srgbToLinear(state.woodColor.blue)
        val accentR = srgbToLinear(state.glassAccentColor.red)
        val accentG = srgbToLinear(state.glassAccentColor.green)
        val accentB = srgbToLinear(state.glassAccentColor.blue)

        saucerInstance.setParameter("woodColor", woodR, woodG, woodB)
        saucerInstance.setParameter("rimAccent", accentR, accentG, accentB)
        saucerInstance.setParameter("flameColor", flameLightR, flameLightG, flameLightB)
        saucerInstance.setParameter("flamePos", flamePosX, flamePosY, flamePosZ)
        saucerInstance.setParameter("litFactor", lit)
        saucerInstance.setParameter("flicker", flicker)

        handleInstance.setParameter("woodColor", woodR, woodG, woodB)
        handleInstance.setParameter("rimAccent", accentR, accentG, accentB)
        handleInstance.setParameter("flameColor", flameLightR, flameLightG, flameLightB)
        handleInstance.setParameter("flamePos", flamePosX, flamePosY, flamePosZ)
        handleInstance.setParameter("litFactor", lit)
        handleInstance.setParameter("flicker", flicker)

        val emberNorm = if (smokeT in 0.002f..0.48f) {
            val e = (1f - smokeT / 0.48f).coerceIn(0f, 1f)
            e * e
        } else {
            0f
        }
        wickInstance.setParameter("emberIntensity", emberNorm)
        wickInstance.setParameter("litFactor", lit)

        flameInstance.setParameter("time", state.flameTimeSec)
        flameInstance.setParameter("sway", combinedSway)
        flameInstance.setParameter("stretch", state.stretchWave * state.motionIntensity)
        flameInstance.setParameter("litFactor", lit)
        flameInstance.setParameter("outerColor", outerR, outerG, outerB)
        flameInstance.setParameter("midColor", midR, midG, midB)

        smokeInstance.setParameter("smokeProgress", smokeT)
        smokeInstance.setParameter("time", state.flameTimeSec)

        // 8. Aggiorna la luce dinamica 3D della fiamma e la luce ambientale di studio
        val lm = engine.lightManager
        val flameLightInst = lm.getInstance(flamePointLightEntity)
        if (flameLightInst != 0) {
            lm.setPosition(flameLightInst, flamePosX, flamePosY + 0.03f, flamePosZ + 0.04f)
            lm.setColor(flameLightInst, flameLightR, flameLightG, flameLightB)
            // Luce fisica calda che tremola insieme alla fiamma (e si spegne dolcemente a candela spenta)
            val pointIntensity = 5.4f * lit * flicker * flameScale
            lm.setIntensity(flameLightInst, pointIntensity)
        }

        val rimInst = lm.getInstance(rimLightEntity)
        if (rimInst != 0) {
            // Quando è spenta, leggero boost alla luce di taglio per far risaltare comunque i volumi 3D
            lm.setIntensity(rimInst, if (lit < 0.1f) 1.25f else 0.72f)
        }
    }

    private fun renderFrame(frameTimeNanos: Long) {
        if (isDestroyed || !uiHelper.isReadyToRender) return
        val activeSwapChain = swapChain ?: return
        if (lastViewportWidth <= 0 || lastViewportHeight <= 0) return

        if (renderer.beginFrame(activeSwapChain, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true

        uiHelper.detach()
        displayHelper.detach()

        val entities = mutableListOf(
            saucerEntity,
            handleEntity,
            waxShaftEntity,
            waxCrownEntity,
            waxFootEntity,
            wickEntity,
            flameEntity,
            smokeEntity,
            flamePointLightEntity,
            rimLightEntity,
            fillLightEntity
        )
        dripEntities.forEach { entities.add(it) }
        waxSpeckEntities.forEach { entities.add(it) }

        val entityArray = entities.toIntArray()
        scene.removeEntities(entityArray)
        val em = EntityManager.get()
        for (entity in entityArray) {
            engine.destroyEntity(entity)
            em.destroy(entity)
        }

        allMeshes.forEach { mesh ->
            engine.destroyVertexBuffer(mesh.vertexBuffer)
            engine.destroyIndexBuffer(mesh.indexBuffer)
        }
        allMeshes.clear()

        engine.destroyMaterialInstance(waxShaftInstance)
        engine.destroyMaterialInstance(waxCrownInstance)
        engine.destroyMaterialInstance(waxDripInstance)
        engine.destroyMaterialInstance(saucerInstance)
        engine.destroyMaterialInstance(handleInstance)
        engine.destroyMaterialInstance(wickInstance)
        engine.destroyMaterialInstance(flameInstance)
        engine.destroyMaterialInstance(smokeInstance)

        engine.destroyMaterial(waxMaterial)
        engine.destroyMaterial(saucerMaterial)
        engine.destroyMaterial(wickMaterial)
        engine.destroyMaterial(flameMaterial)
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

    private fun srgbToLinear(c: Float): Float {
        val clamped = c.coerceIn(0f, 1f)
        return if (clamped <= 0.04045f) {
            clamped / 12.92f
        } else {
            ((clamped + 0.055f) / 1.055f).pow(2.4f)
        }
    }
}
