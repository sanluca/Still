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
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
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
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Snapshot di stato passato da Compose alla scena 3D Google Filament della clessidra.
 */
internal data class FilamentHourglassRenderState(
    val topSandFraction: Float,
    val isFlowing: Boolean,
    val hasGrainsInFlight: Boolean,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val isInitialState: Boolean,
    val flipValue: Float,
    val flipActive: Boolean,
    val dragAngleDeg: Float,
    val tickTimeSec: Float,
    val sandLightColor: Color,
    val sandDeepColor: Color,
    val overtimeColor: Color,
    val woodColor: Color,
    val glassAccentColor: Color
)

/**
 * Cache process-wide dei pacchetti binari .filamat della clessidra solo vetro compilati una sola volta.
 */
internal object FilamentHourglassMaterialCache {

    internal class CompiledPackages(
        val sand: ByteArray,
        val glass: ByteArray,
        val groundShadow: ByteArray
    )

    @Volatile
    private var cachedPackages: CompiledPackages? = null

    fun getOrCompilePackages(): CompiledPackages {
        cachedPackages?.let { return it }
        return FilamentCandleMaterialCache.withMaterialBuilder {
            cachedPackages?.let { return@withMaterialBuilder it }
            CompiledPackages(
                sand = buildSandMaterialPackage(),
                glass = buildGlassMaterialPackage(),
                groundShadow = buildGroundShadowMaterialPackage()
            ).also { cachedPackages = it }
        }
    }

    private fun extractBytes(pkg: MaterialPackage, label: String): ByteArray =
        extractFilamatBytes(pkg, label)

    private fun buildSandMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_hourglass_sand_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "sandLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "sandDeep")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "sparkleBoost")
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

                    // Grana minerale di quarzo caldo + fini strati sedimentari (nessuna tinta fredda)
                    float fineGrain = hash31(floor(wp * 135.0));
                    float medGrain = noise3(wp * 42.0);
                    float strata = 0.5 + 0.5 * sin(wp.y * 54.0 + medGrain * 3.8);

                    float3 warmHighlight = mix(materialParams.sandLight, float3(1.0, 0.94, 0.78), 0.34);
                    float3 warmShadow = materialParams.sandDeep * 0.56;

                    float3 sandCol = mix(materialParams.sandDeep, materialParams.sandLight, 0.35 + 0.45 * medGrain + 0.20 * strata);
                    // Micro-scintillio di quarzo sui singoli granelli
                    float glint = smoothstep(0.84, 0.99, fineGrain);
                    sandCol = mix(sandCol, warmHighlight, glint * 0.62);

                    // Ombreggiatura calda nella conca dell'imbuto superiore (uv.x < 0.35 quando uv.y > 0.5)
                    float funnelAO = mix(1.0, 0.74 + 0.26 * smoothstep(0.0, 0.65, uv.x), uv.y);
                    sandCol = mix(warmShadow, sandCol, funnelAO);

                    material.baseColor = float4(sandCol, 1.0);
                    material.metallic = 0.0;
                    material.roughness = clamp(0.68 - glint * 0.34, 0.28, 0.88);
                    material.reflectance = 0.34 + glint * 0.28;

                    // Leggerissimo bagliore caldo per granelli luminosi in volo o luce interna della sabbia
                    float3 emitCol = warmHighlight * (0.04 + glint * 0.10 + materialParams.sparkleBoost * 0.58);
                    material.emissive = float4(emitCol, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "sand")
    }

    private fun buildGlassMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_hourglass_crystal_glass")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "glassTint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "camPos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT2, "invRotCS")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "overtimeMix")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "isBackPass")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 wp = getWorldPosition();
                    float2 uv = getUV0(); // uv.x = componente radiale normale, uv.y = componente Y normale

                    // Riporta posizione nello spazio locale della clessidra (inverso rotazione Z)
                    float c = materialParams.invRotCS.x;
                    float s = materialParams.invRotCS.y;
                    float2 localXY = float2(wp.x * c - wp.y * s, wp.x * s + wp.y * c);
                    float3 localP = float3(localXY.x, localXY.y, wp.z);

                    // Ricostruzione analitica della normale esterna (esatta anche sui poli dove uv.x = 0, uv.y = +-1)
                    float2 radDir = normalize(float2(localP.x, localP.z) + float2(0.0, 1e-5));
                    float3 localN = normalize(float3(radDir.x * uv.x, uv.y, radDir.y * uv.x));

                    // Riporta la normale in world space (+angolo Z)
                    float3 worldN = normalize(float3(
                        localN.x * c + localN.y * s,
                        -localN.x * s + localN.y * c,
                        localN.z
                    ));

                    // Per backGlassEntity (CullingMode.FRONT) nega la normale verso l'interno/camera e usa abs(dot)
                    float isBack = materialParams.isBackPass;
                    float3 orientedN = mix(worldN, -worldN, isBack);
                    float3 viewDir = normalize(materialParams.camPos - wp);
                    float ndotv = clamp(abs(dot(orientedN, viewDir)), 0.0, 1.0);

                    // Fresnel fisico a doppia componente: bordo cristallo netto + curva parete morbida
                    float fresnelEdge = pow(1.0 - ndotv, 3.45);
                    float fresnelBody = pow(1.0 - ndotv, 1.85);
                    float fresnelFront = fresnelBody * 0.34 + fresnelEdge * 0.78;
                    float fresnelBack = pow(1.0 - ndotv, 2.35);

                    // Due fasce verticali morbide stile softbox da studio lungo la doppia curvatura del vetro
                    float3 softboxL = normalize(float3(-0.66, 0.26, 0.70));
                    float3 hL = normalize(softboxL + viewDir);
                    float3 diffL = orientedN - hL;
                    float3 scaledL = float3(diffL.x * 1.15, diffL.y * 0.42, diffL.z * 1.15);
                    float stripLeft = exp(-dot(scaledL, scaledL) * 22.0) * smoothstep(0.0, 0.25, dot(orientedN, hL));
                    float glintLeft = pow(max(dot(orientedN, hL), 0.0), 96.0) * 0.48;

                    float3 softboxR = normalize(float3(0.74, 0.18, 0.65));
                    float3 hR = normalize(softboxR + viewDir);
                    float3 diffR = orientedN - hR;
                    float3 scaledR = float3(diffR.x * 1.25, diffR.y * 0.48, diffR.z * 1.25);
                    float stripRight = exp(-dot(scaledR, scaledR) * 28.0) * smoothstep(0.0, 0.25, dot(orientedN, hR)) * 0.46;

                    // Spessore ottico del vetro borosilicato su collo, calotta e anello di appoggio
                    float absY = abs(localP.y);
                    float radialDist = length(localP.xz);
                    float neckBand = exp(-absY * 26.0) * 0.34;
                    float endCapBand = smoothstep(0.56, 0.69, absY) * (0.20 + 0.38 * fresnelEdge);
                    float flatRimRing = smoothstep(0.655, 0.690, absY) * smoothstep(0.11, 0.21, radialDist) * 0.34;

                    // Tinta cristallina leggibile su tutti i temi scuri (incluso Autumn #7AA88F)
                    float3 neutralCrystal = mix(materialParams.glassTint, float3(0.95, 0.98, 1.0), 0.62);
                    float3 rimColor = mix(neutralCrystal, mix(materialParams.glassTint, float3(1.0, 0.94, 0.86), 0.28) * 1.22, materialParams.overtimeMix);

                    // Pass frontale (CullingMode.BACK): centro pulitissimo, bordo netto, riflessi softbox
                    float frontAlpha = clamp(
                        0.022 + fresnelFront * 0.54 + stripLeft * 0.50 + stripRight * 0.26 +
                            glintLeft * 0.30 + neckBand * 0.24 + endCapBand * 0.32 + flatRimRing * 0.30,
                        0.0,
                        0.88
                    );
                    float3 frontBaseRgb = mix(
                        materialParams.glassTint * 0.38,
                        rimColor,
                        clamp(fresnelFront + neckBand + endCapBand * 0.65 + flatRimRing, 0.0, 1.0)
                    );
                    float3 frontEmissive = float3(1.0, 0.99, 0.98) * (stripLeft * 0.76 + stripRight * 0.34 + glintLeft * 0.52)
                        + rimColor * (fresnelEdge * 0.34 + neckBand * 0.16 + flatRimRing * 0.26);

                    // Pass posteriore (CullingMode.FRONT): parete interna molto soffusa per dare profondità al bulbo vuoto
                    float backAlpha = clamp(
                        0.014 + fresnelBack * 0.19 + neckBand * 0.13 + endCapBand * 0.14,
                        0.0,
                        0.30
                    );
                    float3 backBaseRgb = mix(materialParams.glassTint * 0.32, rimColor * 0.88, clamp(fresnelBack + endCapBand * 0.5, 0.0, 1.0));
                    float3 backEmissive = rimColor * (fresnelBack * 0.11 + neckBand * 0.06 + endCapBand * 0.08);

                    float alpha = mix(frontAlpha, backAlpha, isBack);
                    float3 baseRgb = mix(frontBaseRgb, backBaseRgb, isBack);
                    float3 emissiveRgb = mix(frontEmissive, backEmissive, isBack);

                    material.baseColor = float4(baseRgb * alpha, alpha);
                    material.metallic = 0.0;
                    material.roughness = mix(0.035, 0.22, isBack);
                    material.reflectance = mix(0.94, 0.20, isBack);
                    material.clearCoat = mix(1.0, 0.0, isBack);
                    material.clearCoatRoughness = 0.03;
                    material.emissive = float4(emissiveRgb, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "glass")
    }

    private fun buildGroundShadowMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_hourglass_ground_shadow")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(false)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "causticTint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "shadowOpacity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float normR = clamp(getUV0().x, 0.0, 1.0);

                    // Sfumatura netta fino a 0.0 prima del bordo del disco (nessun contorno visibile sul viewport)
                    float edgeFade = smoothstep(1.0, 0.64, normR);

                    // Ombra di contatto morbida sotto la base appiattita del vetro
                    float contactCore = exp(-normR * normR * 5.8) * 0.44;
                    float ambientHalo = exp(-normR * normR * 2.4) * 0.22;
                    float darkAlpha = (contactCore + ambientHalo) * edgeFade;

                    // Lieve accenno di caustica vetrosa lungo il profilo della base d'appoggio (r ~ 0.20 / 0.38 = 0.526)
                    float ringDist = (normR - 0.52) / 0.16;
                    float causticRing = exp(-ringDist * ringDist) * 0.16 * edgeFade;
                    float innerGlow = exp(-normR * normR * 7.0) * 0.05 * edgeFade;
                    float caustic = causticRing + innerGlow;

                    float opacity = clamp(materialParams.shadowOpacity, 0.0, 1.0);
                    float finalAlpha = clamp((darkAlpha + caustic * 0.42) * opacity, 0.0, 0.60);
                    float3 finalRgb = materialParams.causticTint * (caustic * 0.62 * opacity);

                    material.baseColor = float4(finalRgb, finalAlpha);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "groundShadow")
    }
}

/**
 * Contenitore per una mesh statica 3D della clessidra.
 */
private typealias HourglassMeshData = FilamentStaticMesh

/**
 * Contenitore riutilizzabile (zero allocazioni per frame) per le mesh dinamiche della sabbia 3D.
 */
private class DynamicSandMesh(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: Box,
    val radialSegments: Int,
    val wallRings: Int,
    val capRings: Int,
    val positions: FloatArray,
    val normals: FloatArray,
    val tangents: FloatArray,
    val indices: ShortArray,
    val posByteBuffer: ByteBuffer,
    val tanByteBuffer: ByteBuffer
)

/**
 * Profilo chiuso (raggio, quota Y, normale analitica esterna) per la doppia ampolla in vetro soffiato.
 */
internal class ClosedGlassProfile(
    val profileR: FloatArray,
    val profileY: FloatArray,
    val profileNr: FloatArray,
    val profileNy: FloatArray
)

/**
 * Profilo matematico condiviso tra vetro soffiato chiuso, volumi interni di sabbia e fisica dei 40 granelli.
 */
internal object HourglassGeometryProfile {
    const val BULB_HALF_HEIGHT = 0.69f
    const val WALL_THICKNESS = 0.018f
    const val BASE_GLASS_THICKNESS = 0.028f
    const val CAVITY_HALF_HEIGHT = BULB_HALF_HEIGHT - BASE_GLASS_THICKNESS // 0.662f
    const val NECK_OUTER_RADIUS = 0.044f
    const val BELLY_RADIUS = 0.352f
    const val BELLY_Y = 0.48f
    const val FLAT_CAP_RADIUS = 0.200f
    const val INNER_FLAT_RADIUS = FLAT_CAP_RADIUS - 0.014f // 0.186f
    const val POLE_RADIUS = 0.0005f
    const val UPPER_SAND_MIN_Y = 0.016f
    const val MAX_UPPER_SAND_Y = 0.575f
    const val LOWER_SAND_FLOOR_Y = -CAVITY_HALF_HEIGHT + 0.004f // -0.658f
    const val GROUND_SHADOW_Y = -BULB_HALF_HEIGHT - 0.008f // -0.698f
    const val GROUND_SHADOW_RADIUS = 0.38f

    private const val NECK_SMOOTH_K = 0.06f
    private val neckSmoothNorm = sqrt(1f + NECK_SMOOTH_K * NECK_SMOOTH_K) - NECK_SMOOTH_K
    private const val SHOULDER_A = BELLY_RADIUS - FLAT_CAP_RADIUS // 0.152f
    private const val SHOULDER_B = BULB_HALF_HEIGHT - BELLY_Y // 0.210f
    private const val INNER_SHOULDER_A = (BELLY_RADIUS - WALL_THICKNESS) - INNER_FLAT_RADIUS // 0.148f
    private const val INNER_SHOULDER_B = CAVITY_HALF_HEIGHT - BELLY_Y // 0.182f

    /**
     * Raggio esterno dell'ampolla monolitica chiusa a distanza verticale absY (0 = collo, BULB_HALF_HEIGHT = base/calotta).
     * Continuità C1 sul collo (dr/dy = 0), sulla pancia a BELLY_Y (dr/dy = 0) e sul raccordo con la base piatta (dy/dr = 0).
     */
    fun outerBulbRadius(absY: Float): Float {
        val y = absY.coerceIn(0f, BULB_HALF_HEIGHT)
        if (y <= BELLY_Y) {
            val t = y / BELLY_Y
            val u = ((sqrt(t * t + NECK_SMOOTH_K * NECK_SMOOTH_K) - NECK_SMOOTH_K) / neckSmoothNorm)
                .coerceIn(0f, 1f)
            val p0 = NECK_OUTER_RADIUS
            val p1 = 0.240f
            val p2 = BELLY_RADIUS
            val p3 = BELLY_RADIUS
            val inv = 1f - u
            return inv * inv * inv * p0 +
                3f * inv * inv * u * p1 +
                3f * inv * u * u * p2 +
                u * u * u * p3
        }
        val s = ((y - BELLY_Y) / SHOULDER_B).coerceIn(0f, 1f)
        val arc = sqrt((1f - s * s).coerceAtLeast(0f))
        return FLAT_CAP_RADIUS + SHOULDER_A * arc
    }

    /**
     * Raggio interno utilizzabile dalla sabbia e dai granelli.
     * Mantiene spessore laterale WALL_THICKNESS lungo pancia/collo e spessore pieno BASE_GLASS_THICKNESS sul fondello/calotta.
     */
    fun innerSandRadius(absY: Float): Float {
        val y = absY.coerceAtLeast(0f)
        if (y >= CAVITY_HALF_HEIGHT) return 0.012f
        if (y <= BELLY_Y) {
            return (outerBulbRadius(y) - WALL_THICKNESS).coerceAtLeast(0.012f)
        }
        val s = ((y - BELLY_Y) / INNER_SHOULDER_B).coerceIn(0f, 1f)
        val arc = sqrt((1f - s * s).coerceAtLeast(0f))
        return (INNER_FLAT_RADIUS + INNER_SHOULDER_A * arc).coerceAtLeast(0.012f)
    }

    /**
     * Costruisce il profilo chiuso simmetrico della clessidra solo vetro dal polo inferiore (-BULB_HALF_HEIGHT)
     * al polo superiore (+BULB_HALF_HEIGHT) con normali analitiche esatte (0, +-1) sui poli e campionamento angolare
     * uniforme sui raccordi arrotondati.
     */
    fun buildClosedGlassProfile(): ClosedGlassProfile {
        val capSteps = 5
        val shoulderSteps = 12
        val bulbSteps = 20

        val rList = ArrayList<Float>(128)
        val yList = ArrayList<Float>(128)
        val nrList = ArrayList<Float>(128)
        val nyList = ArrayList<Float>(128)

        fun addPoint(r: Float, y: Float, nr: Float, ny: Float) {
            rList.add(r)
            yList.add(y)
            nrList.add(nr)
            nyList.add(ny)
        }

        // 1. Base piatta inferiore: dal polo (POLE_RADIUS, -BULB_HALF_HEIGHT) al bordo piatto (FLAT_CAP_RADIUS, -BULB_HALF_HEIGHT)
        for (i in 0..capSteps) {
            val frac = i.toFloat() / capSteps
            val r = if (i == 0) POLE_RADIUS else FLAT_CAP_RADIUS * frac
            addPoint(r, -BULB_HALF_HEIGHT, 0f, -1f)
        }

        // 2. Raccordo inferiore ellittico C1 da alpha = PI/2 (base) a alpha = 0 (pancia inferiore)
        for (i in 1..shoulderSteps) {
            val alpha = ((shoulderSteps - i).toFloat() / shoulderSteps) * (PI * 0.5).toFloat()
            val r = FLAT_CAP_RADIUS + SHOULDER_A * cos(alpha)
            val y = -BELLY_Y - SHOULDER_B * sin(alpha)
            val rawNr = SHOULDER_B * cos(alpha)
            val rawNy = -SHOULDER_A * sin(alpha)
            val len = sqrt(rawNr * rawNr + rawNy * rawNy).coerceAtLeast(1e-5f)
            addPoint(r, y, rawNr / len, rawNy / len)
        }

        // 3. Parete dalla pancia inferiore (-BELLY_Y) attraverso il collo (0) fino alla pancia superiore (+BELLY_Y)
        val totalWallSteps = bulbSteps * 2
        val wallStartIdx = rList.size - 1 // include la pancia inferiore già aggiunta
        for (i in 1..totalWallSteps) {
            val frac = (i.toFloat() / totalWallSteps) * 2f - 1f // -1..+1
            val y = frac * BELLY_Y
            val r = outerBulbRadius(abs(y))
            addPoint(r, y, 1f, 0f) // normale raffinata sotto dal gradiente simmetrico
        }
        val wallEndIdx = rList.size - 1

        // 4. Raccordo superiore ellittico C1 da alpha = 0 (pancia superiore) a alpha = PI/2 (sommità piatta)
        for (i in 1..shoulderSteps) {
            val alpha = (i.toFloat() / shoulderSteps) * (PI * 0.5).toFloat()
            val r = FLAT_CAP_RADIUS + SHOULDER_A * cos(alpha)
            val y = BELLY_Y + SHOULDER_B * sin(alpha)
            val rawNr = SHOULDER_B * cos(alpha)
            val rawNy = SHOULDER_A * sin(alpha)
            val len = sqrt(rawNr * rawNr + rawNy * rawNy).coerceAtLeast(1e-5f)
            addPoint(r, y, rawNr / len, rawNy / len)
        }

        // 5. Calotta piatta superiore: da (FLAT_CAP_RADIUS, +BULB_HALF_HEIGHT) al polo superiore (POLE_RADIUS, +BULB_HALF_HEIGHT)
        for (i in 1..capSteps) {
            val frac = 1f - i.toFloat() / capSteps
            val r = if (i == capSteps) POLE_RADIUS else FLAT_CAP_RADIUS * frac
            addPoint(r, BULB_HALF_HEIGHT, 0f, 1f)
        }

        // Calcola le normali esterne esatte sulla sezione parete-collo-parete (dr/dy = 0 agli estremi e al collo)
        for (idx in (wallStartIdx + 1) until wallEndIdx) {
            val dr = rList[idx + 1] - rList[idx - 1]
            val dy = (yList[idx + 1] - yList[idx - 1]).coerceAtLeast(1e-5f)
            val len = sqrt(dy * dy + dr * dr).coerceAtLeast(1e-5f)
            nrList[idx] = dy / len
            nyList[idx] = -dr / len
        }
        // Fissa le normali radiali esatte sulle due pance (±BELLY_Y) e sul collo (y = 0)
        nrList[wallStartIdx] = 1f
        nyList[wallStartIdx] = 0f
        nrList[wallEndIdx] = 1f
        nyList[wallEndIdx] = 0f
        val neckIdx = wallStartIdx + bulbSteps
        nrList[neckIdx] = 1f
        nyList[neckIdx] = 0f

        return ClosedGlassProfile(
            profileR = rList.toFloatArray(),
            profileY = yList.toFloatArray(),
            profileNr = nrList.toFloatArray(),
            profileNy = nyList.toFloatArray()
        )
    }

    /**
     * Quota Y massima della sabbia superiore per una data frazione in [0, 1], mantenuta sotto la cupola.
     */
    fun computeUpperSandTopY(fraction: Float): Float {
        val f = fraction.coerceIn(0.005f, 1f)
        return (0.068f + (MAX_UPPER_SAND_Y - 0.068f) * f)
            .coerceIn(UPPER_SAND_MIN_Y + 0.024f, MAX_UPPER_SAND_Y)
    }

    /**
     * Quota Y del profilo conico inferiore della sabbia (~30° angolo di riposo) al raggio radiale r.
     */
    fun computeLowerSandHeights(bottomFraction: Float): Pair<Float, Float> {
        val bf = bottomFraction.coerceIn(0f, 1f)
        val glassBottom = LOWER_SAND_FLOOR_Y
        if (bf <= 0.004f) return glassBottom to glassBottom

        val maxRadius = innerSandRadius(BELLY_Y)
        val tan30 = 0.577f
        val maxConeDrop = maxRadius * tan30
        val coneSlopeDrop = maxConeDrop * (0.35f + 0.65f * sin(bf * PI * 0.85).toFloat())

        val sideWallY = (glassBottom + (CAVITY_HALF_HEIGHT * 0.64f) * bf).coerceAtMost(-0.18f)
        val moundPeakY = (sideWallY + coneSlopeDrop).coerceAtMost(-0.045f)
        return sideWallY to moundPeakY
    }

    fun coneSurfaceYAt(r: Float, sideWallY: Float, moundPeakY: Float): Float {
        val wallR = innerSandRadius(abs(sideWallY)).coerceAtLeast(0.05f)
        val normR = (r / wallR).coerceIn(0f, 1f)
        // Profilo leggermente parabolico-conico (~30°) con punta morbida arrotondata
        return moundPeakY - (moundPeakY - sideWallY) * (normR * normR * 0.55f + normR * 0.45f)
    }
}

/**
 * Generatore procedurale delle mesh 3D PBR della clessidra solo vetro (ampolla chiusa, disco ombra, sabbia dinamica e granelli).
 */
private object FilamentHourglassMeshBuilder {

    private fun packTangents(normals: FloatArray, tangentsOut: FloatArray) =
        packFilamentTangents(normals, tangentsOut)

    private fun createBuffers(
        engine: Engine,
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: ShortArray
    ): HourglassMeshData = createFilamentStaticMesh(engine, positions, normals, uvs, indices)

    private fun createLatheMesh(
        engine: Engine,
        profileR: FloatArray,
        profileY: FloatArray,
        profileU: FloatArray,
        profileV: FloatArray
    ): HourglassMeshData {
        val radialSegments = 56
        val rings = profileR.size
        val cols = radialSegments + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val rad = profileR[r].coerceAtLeast(0.0005f)
            val y = profileY[r]
            val uVal = profileU[r]
            val vVal = profileV[r]

            for (c in 0 until cols) {
                val theta = (c.toFloat() / radialSegments) * (2.0 * PI).toFloat()
                val vIdx = r * cols + c
                positions[vIdx * 3] = rad * cos(theta)
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sin(theta)
                uvs[vIdx * 2] = uVal
                uvs[vIdx * 2 + 1] = vVal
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

        accumulateSmoothNormals(positions, indices, normals)
        weldSeamNormals(normals, rings, radialSegments)
        if (rings >= 2) {
            val lastRowOffset = (rings - 1) * cols
            for (c in 0 until cols) {
                normals[c * 3] = 0f
                normals[c * 3 + 1] = -1f
                normals[c * 3 + 2] = 0f

                val topIdx = (lastRowOffset + c) * 3
                normals[topIdx] = 0f
                normals[topIdx + 1] = 1f
                normals[topIdx + 2] = 0f
            }
        }
        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 1. Doppia ampolla monolitica chiusa in vetro borosilicato soffiato 3D.
     * Salva in UV0 le componenti analitiche (nr, ny) della normale esterna per il Fresnel esatto nello shader.
     */
    fun createBlownGlassBulbs(engine: Engine): HourglassMeshData {
        val profile = HourglassGeometryProfile.buildClosedGlassProfile()
        return createLatheMesh(
            engine = engine,
            profileR = profile.profileR,
            profileY = profile.profileY,
            profileU = profile.profileNr,
            profileV = profile.profileNy
        )
    }

    /**
     * 2. Disco morbido in world space per ombra di contatto + tenue caustica sotto la base del vetro.
     * Orientato verso +Y (camera rialzata) con UV0.x = raggio normalizzato in [0, 1].
     */
    fun createGroundShadowDisc(engine: Engine): HourglassMeshData {
        val segments = 48
        val radius = HourglassGeometryProfile.GROUND_SHADOW_RADIUS
        val vertexCount = segments + 1
        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)
        val indices = ShortArray(segments * 3)

        // Vertice centrale
        positions[0] = 0f
        positions[1] = 0f
        positions[2] = 0f
        normals[0] = 0f
        normals[1] = 1f
        normals[2] = 0f
        uvs[0] = 0f
        uvs[1] = 0f

        for (i in 0 until segments) {
            val theta = (i.toFloat() / segments) * (2.0 * PI).toFloat()
            val vIdx = i + 1
            positions[vIdx * 3] = radius * cos(theta)
            positions[vIdx * 3 + 1] = 0f
            positions[vIdx * 3 + 2] = radius * sin(theta)
            normals[vIdx * 3] = 0f
            normals[vIdx * 3 + 1] = 1f
            normals[vIdx * 3 + 2] = 0f
            uvs[vIdx * 2] = 1f
            uvs[vIdx * 2 + 1] = i.toFloat() / segments

            val next = if (i == segments - 1) 1 else (i + 2)
            // Winding CCW visto da +Y: (centro, next, curr) -> normale (0, +1, 0)
            indices[i * 3] = 0
            indices[i * 3 + 1] = next.toShort()
            indices[i * 3 + 2] = vIdx.toShort()
        }

        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 3. Crea il buffer pre-allocato per un volume di sabbia 3D chiuso (superiore o inferiore).
     * Topologia chiusa: polo inferiore (r = 0) + anelli lungo la parete del vetro + anelli concentrici per imbuto/cono.
     */
    fun createDynamicSandMesh(engine: Engine, isUpper: Boolean): DynamicSandMesh {
        val radialSegments = 36
        val wallRings = if (isUpper) 13 else 15
        val capRings = 8
        val totalRings = wallRings + capRings
        val cols = radialSegments + 1
        val vertexCount = totalRings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val tangents = FloatArray(vertexCount * 4)
        val uvs = FloatArray(vertexCount * 2)

        // UV codifica raggio normalizzato (uv.x) e maschera superficie superiore (uv.y: 0 parete, 1 conca/cono)
        for (r in 0 until totalRings) {
            val isCap = r >= wallRings
            val capFrac = if (isCap) {
                1f - (r - wallRings).toFloat() / (capRings - 1).coerceAtLeast(1)
            } else {
                1f
            }
            val surfaceMask = if (isCap && isUpper) 1f else 0f
            for (c in 0 until cols) {
                val vIdx = r * cols + c
                uvs[vIdx * 2] = capFrac
                uvs[vIdx * 2 + 1] = surfaceMask
            }
        }

        val indices = ShortArray((totalRings - 1) * radialSegments * 6)
        var ptr = 0
        for (r in 0 until totalRings - 1) {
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

        val posByteBuffer = ByteBuffer.allocateDirect(positions.size * 4).order(ByteOrder.nativeOrder())
        val tanByteBuffer = ByteBuffer.allocateDirect(tangents.size * 4).order(ByteOrder.nativeOrder())

        val uvByteBuffer = ByteBuffer.allocateDirect(uvs.size * 4).order(ByteOrder.nativeOrder())
        uvByteBuffer.asFloatBuffer().put(uvs)
        uvByteBuffer.rewind()

        val idxByteBuffer = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder())
        idxByteBuffer.asShortBuffer().put(indices)
        idxByteBuffer.rewind()

        val vb = VertexBuffer.Builder()
            .bufferCount(3)
            .vertexCount(vertexCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            .attribute(VertexBuffer.VertexAttribute.UV0, 2, VertexBuffer.AttributeType.FLOAT2, 0, 8)
            .build(engine)
        vb.setBufferAt(engine, 2, uvByteBuffer)

        val ib = IndexBuffer.Builder()
            .indexCount(indices.size)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
        ib.setBuffer(engine, idxByteBuffer)

        val box = Box(0f, if (isUpper) 0.34f else -0.34f, 0f, 0.36f, 0.36f, 0.36f)
        val mesh = DynamicSandMesh(
            vertexBuffer = vb,
            indexBuffer = ib,
            indexCount = indices.size,
            boundingBox = box,
            radialSegments = radialSegments,
            wallRings = wallRings,
            capRings = capRings,
            positions = positions,
            normals = normals,
            tangents = tangents,
            indices = indices,
            posByteBuffer = posByteBuffer,
            tanByteBuffer = tanByteBuffer
        )
        // Popola subito i buffer con uno stato iniziale valido
        if (isUpper) {
            updateUpperSandGeometry(engine, mesh, 1f, false)
        } else {
            updateLowerSandGeometry(engine, mesh, 0.01f)
        }
        return mesh
    }

    /**
     * Aggiorna in-place (zero allocazioni) i vertici della sabbia superiore con imbuto concavo 3D.
     */
    fun updateUpperSandGeometry(
        engine: Engine,
        mesh: DynamicSandMesh,
        fraction: Float,
        isFlowing: Boolean
    ) {
        val f = fraction.coerceIn(0.005f, 1f)
        val yMin = HourglassGeometryProfile.UPPER_SAND_MIN_Y
        val sandTopY = HourglassGeometryProfile.computeUpperSandTopY(f)

        val emptyingCurve = sin(f * PI).toFloat()
        val funnelDepth = if (isFlowing) {
            (0.115f * emptyingCurve + 0.032f * (1f - f)).coerceAtMost(sandTopY - yMin - 0.008f).coerceAtLeast(0.014f)
        } else {
            (0.036f * (1f - f) * f).coerceAtLeast(0.008f)
        }

        val cols = mesh.radialSegments + 1
        val positions = mesh.positions
        val totalRings = mesh.wallRings + mesh.capRings

        // 1. Polo inferiore al collo (chiude la base durante il flip) + anelli lungo la parete interna
        val wallBodySteps = (mesh.wallRings - 2).coerceAtLeast(1)
        for (r in 0 until mesh.wallRings) {
            val y: Float
            val rad: Float
            if (r == 0) {
                y = yMin
                rad = HourglassGeometryProfile.POLE_RADIUS
            } else {
                val t = (r - 1).toFloat() / wallBodySteps
                y = yMin + (sandTopY - yMin) * t
                rad = HourglassGeometryProfile.innerSandRadius(y)
            }
            for (c in 0 until cols) {
                val theta = (c.toFloat() / mesh.radialSegments) * (2.0 * PI).toFloat()
                val vIdx = r * cols + c
                positions[vIdx * 3] = rad * cos(theta)
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sin(theta)
            }
        }

        // 2. Superficie concava a imbuto dal bordo esterno (capFrac = 1) fino al vortice centrale (capFrac = 0)
        val topRimRadius = HourglassGeometryProfile.innerSandRadius(sandTopY)
        for (k in 0 until mesh.capRings) {
            val rIdx = mesh.wallRings + k
            val capFrac = 1f - k.toFloat() / (mesh.capRings - 1).coerceAtLeast(1)
            // Profilo concavo morbido: scende verso il centro come un imbuto reale di sabbia
            val dip = (1f - capFrac * capFrac).pow(1.35f) * funnelDepth
            val y = sandTopY - dip
            val maxAllowedR = HourglassGeometryProfile.innerSandRadius(y) * 0.995f
            val rad = (topRimRadius * capFrac).coerceAtMost(maxAllowedR).coerceAtLeast(HourglassGeometryProfile.POLE_RADIUS)
            for (c in 0 until cols) {
                val theta = (c.toFloat() / mesh.radialSegments) * (2.0 * PI).toFloat()
                val vIdx = rIdx * cols + c
                positions[vIdx * 3] = rad * cos(theta)
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sin(theta)
            }
        }

        uploadDynamicSandBuffers(engine, mesh, totalRings)
    }

    /**
     * Aggiorna in-place (zero allocazioni) i vertici del cumulo conico inferiore (~30°) chiuso anche sul fondo.
     */
    fun updateLowerSandGeometry(
        engine: Engine,
        mesh: DynamicSandMesh,
        bottomFraction: Float
    ) {
        val bf = bottomFraction.coerceIn(0.005f, 1f)
        val glassBottom = HourglassGeometryProfile.LOWER_SAND_FLOOR_Y
        val (sideWallY, moundPeakY) = HourglassGeometryProfile.computeLowerSandHeights(bf)

        val cols = mesh.radialSegments + 1
        val positions = mesh.positions
        val totalRings = mesh.wallRings + mesh.capRings

        // 1. Polo inferiore sul fondello (chiude il fondo anche visto durante il flip) + parete aderente al vetro
        val wallBodySteps = (mesh.wallRings - 2).coerceAtLeast(1)
        for (r in 0 until mesh.wallRings) {
            val y: Float
            val rad: Float
            if (r == 0) {
                y = glassBottom
                rad = HourglassGeometryProfile.POLE_RADIUS
            } else {
                // Campionamento leggermente più denso vicino al raccordo curvo del fondello (t^1.35)
                val linearT = (r - 1).toFloat() / wallBodySteps
                val curvedT = linearT.pow(1.35f)
                y = glassBottom + (sideWallY - glassBottom) * curvedT
                rad = if (r == 1) {
                    HourglassGeometryProfile.innerSandRadius(abs(y)) * 0.985f
                } else {
                    HourglassGeometryProfile.innerSandRadius(abs(y))
                }
            }
            for (c in 0 until cols) {
                val theta = (c.toFloat() / mesh.radialSegments) * (2.0 * PI).toFloat()
                val vIdx = r * cols + c
                positions[vIdx * 3] = rad * cos(theta)
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sin(theta)
            }
        }

        // 2. Superficie conica superiore dal bordo parete (sideWallY) al picco centrale (moundPeakY)
        val rimR = HourglassGeometryProfile.innerSandRadius(abs(sideWallY))
        for (k in 0 until mesh.capRings) {
            val rIdx = mesh.wallRings + k
            val capFrac = 1f - k.toFloat() / (mesh.capRings - 1).coerceAtLeast(1)
            val rawRad = (rimR * capFrac).coerceAtLeast(HourglassGeometryProfile.POLE_RADIUS)
            val y = HourglassGeometryProfile.coneSurfaceYAt(rawRad, sideWallY, moundPeakY)
            val rad = rawRad
                .coerceAtMost(HourglassGeometryProfile.innerSandRadius(abs(y)) * 0.99f)
                .coerceAtLeast(HourglassGeometryProfile.POLE_RADIUS)
            for (c in 0 until cols) {
                val theta = (c.toFloat() / mesh.radialSegments) * (2.0 * PI).toFloat()
                val vIdx = rIdx * cols + c
                positions[vIdx * 3] = rad * cos(theta)
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sin(theta)
            }
        }

        uploadDynamicSandBuffers(engine, mesh, totalRings)
    }

    private fun uploadDynamicSandBuffers(engine: Engine, mesh: DynamicSandMesh, totalRings: Int) {
        accumulateSmoothNormals(mesh.positions, mesh.indices, mesh.normals)
        weldSeamNormals(mesh.normals, totalRings, mesh.radialSegments)
        packTangents(mesh.normals, mesh.tangents)

        mesh.posByteBuffer.rewind()
        mesh.posByteBuffer.asFloatBuffer().put(mesh.positions)
        mesh.posByteBuffer.rewind()

        mesh.tanByteBuffer.rewind()
        mesh.tanByteBuffer.asFloatBuffer().put(mesh.tangents)
        mesh.tanByteBuffer.rewind()

        mesh.vertexBuffer.setBufferAt(engine, 0, mesh.posByteBuffer)
        mesh.vertexBuffer.setBufferAt(engine, 1, mesh.tanByteBuffer)
    }

    /**
     * 5. Singolo granello di sabbia sfaccettato 3D (ottaedro unitario istanziato 40 volte).
     */
    fun createSandGrain(engine: Engine): HourglassMeshData {
        val positions = floatArrayOf(
            0f, 1.05f, 0f,
            1f, 0f, 0f,
            0f, 0f, 1f,
            -1f, 0f, 0f,
            0f, 0f, -1f,
            0f, -1.05f, 0f
        )
        val normals = floatArrayOf(
            0f, 1f, 0f,
            1f, 0f, 0f,
            0f, 0f, 1f,
            -1f, 0f, 0f,
            0f, 0f, -1f,
            0f, -1f, 0f
        )
        val uvs = floatArrayOf(
            0.5f, 0f,
            0.5f, 0f,
            0.5f, 0f,
            0.5f, 0f,
            0.5f, 0f,
            0.5f, 0f
        )
        val indices = shortArrayOf(
            0, 2, 1,
            0, 3, 2,
            0, 4, 3,
            0, 1, 4,
            5, 1, 2,
            5, 2, 3,
            5, 3, 4,
            5, 4, 1
        )
        return createBuffers(engine, positions, normals, uvs, indices)
    }
}

/**
 * Controller completo della scena 3D Google Filament per la clessidra.
 * Deve essere creato, aggiornato e distrutto esclusivamente sul Main Thread.
 */
internal class FilamentHourglassController(
    context: Context,
    private val textureView: TextureView
) : FilamentSceneController {
    companion object {
        const val GRAIN_COUNT = 40
        const val GRAIN_STRIDE = 8
    }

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
    private val sandMaterial: Material
    private val glassMaterial: Material
    private val groundShadowMaterial: Material

    private val sandBodyInstance: MaterialInstance
    private val sandBrightGrainInstance: MaterialInstance
    private val frontGlassInstance: MaterialInstance
    private val backGlassInstance: MaterialInstance
    private val groundShadowInstance: MaterialInstance

    // Mesh statiche e dinamiche
    private val staticMeshes = mutableListOf<HourglassMeshData>()
    private val upperSandMesh: DynamicSandMesh
    private val lowerSandMesh: DynamicSandMesh

    // Entità della scena
    @Entity private val rootEntity: Int
    @Entity private val groundShadowEntity: Int
    @Entity private val backGlassEntity: Int
    @Entity private val upperSandEntity: Int
    @Entity private val lowerSandEntity: Int
    @Entity private val frontGlassEntity: Int
    private val grainEntities = IntArray(GRAIN_COUNT)

    // Luci 3D
    @Entity private val keyLightEntity: Int
    @Entity private val rimLightEntity: Int
    @Entity private val warmFillLightEntity: Int

    // Stato cache per evitare ricalcoli inutili delle mesh sabbia
    private var lastUpperFraction = -1f
    private var lastUpperFlowing = false
    private var lastLowerFraction = -1f
    private var lastViewportWidth = 0
    private var lastViewportHeight = 0
    private var latestState: FilamentHourglassRenderState? = null
    private var latestGrainPool: FloatArray? = null
    private var isDestroyed = false

    private val tempMatrix = FloatArray(16)
    private val camPosX = 0.0f
    private val camPosY = 0.21f
    private val camPosZ = 2.86f

    init {
        val packages = FilamentHourglassMaterialCache.getOrCompilePackages()
        engine = Engine.Builder()
            .backend(Engine.Backend.OPENGL)
            .build()
        val guard = FilamentInitGuard(engine)
        try {
            renderer = guard.trackRenderer(engine.createRenderer())
            scene = guard.trackScene(engine.createScene())
            view = guard.trackView(engine.createView())

            val em = EntityManager.get()
            cameraEntity = em.create()
            camera = engine.createCamera(cameraEntity)
            guard.trackCamera(cameraEntity)
            colorGrading = configureTransparentFilamentView(engine, renderer, scene, view, camera, guard)

            // Compila/carica i 3 materiali dai pacchetti binari in cache (sabbia, vetro doppio pass, ombra d'appoggio)
            sandMaterial = guard.createMaterial(packages.sand)
            glassMaterial = guard.createMaterial(packages.glass)
            groundShadowMaterial = guard.createMaterial(packages.groundShadow)

            sandBodyInstance = guard.createInstance(sandMaterial)
            sandBrightGrainInstance = guard.createInstance(sandMaterial)
            frontGlassInstance = guard.createInstance(glassMaterial)
            backGlassInstance = guard.createInstance(glassMaterial)
            groundShadowInstance = guard.createInstance(groundShadowMaterial)

            sandBodyInstance.setParameter("sparkleBoost", 0.0f)
            sandBrightGrainInstance.setParameter("sparkleBoost", 1.0f)

            frontGlassInstance.setCullingMode(Material.CullingMode.BACK)
            frontGlassInstance.setParameter("camPos", camPosX, camPosY, camPosZ)
            frontGlassInstance.setParameter("isBackPass", 0.0f)

            backGlassInstance.setCullingMode(Material.CullingMode.FRONT)
            backGlassInstance.setParameter("camPos", camPosX, camPosY, camPosZ)
            backGlassInstance.setParameter("isBackPass", 1.0f)

            groundShadowInstance.setParameter("shadowOpacity", 1.0f)

            fun addMesh(mesh: HourglassMeshData): HourglassMeshData =
                guard.trackMesh(mesh).also { staticMeshes.add(it) }

            // Costruisce le mesh 3D procedurali solo vetro
            val glassMesh = addMesh(FilamentHourglassMeshBuilder.createBlownGlassBulbs(engine))
            val groundShadowMesh = addMesh(FilamentHourglassMeshBuilder.createGroundShadowDisc(engine))
            val grainMesh = addMesh(FilamentHourglassMeshBuilder.createSandGrain(engine))

            upperSandMesh = FilamentHourglassMeshBuilder.createDynamicSandMesh(engine, isUpper = true).also {
                guard.trackBuffers(it.vertexBuffer, it.indexBuffer)
            }
            lowerSandMesh = FilamentHourglassMeshBuilder.createDynamicSandMesh(engine, isUpper = false).also {
                guard.trackBuffers(it.vertexBuffer, it.indexBuffer)
            }

            // Nodo radice per ruotare l'intera clessidra in modo rigido (gesto manuale + capovolgimento 180°)
            val tm = engine.transformManager
            rootEntity = guard.trackEntity(em.create())
            tm.create(rootEntity)
            val rootInstance = tm.getInstance(rootEntity)

            // Sorting deterministico: ombra world-space (1) -> vetro posteriore (2) -> sabbia opaca (4) -> granelli (5) -> vetro frontale (6)
            groundShadowEntity = guard.trackEntity(
                buildRenderable(groundShadowMesh, groundShadowInstance, priority = 1, parent = 0)
            )
            backGlassEntity = guard.trackEntity(
                buildRenderable(glassMesh, backGlassInstance, priority = 2, parent = rootInstance)
            )
            upperSandEntity = guard.trackEntity(buildDynamicRenderable(upperSandMesh, sandBodyInstance, parent = rootInstance))
            lowerSandEntity = guard.trackEntity(buildDynamicRenderable(lowerSandMesh, sandBodyInstance, parent = rootInstance))
            frontGlassEntity = guard.trackEntity(
                buildRenderable(glassMesh, frontGlassInstance, priority = 6, parent = rootInstance)
            )

            for (i in 0 until GRAIN_COUNT) {
                val isBright = ((i * 89 + 11) % 100) / 100f >= 0.72f
                grainEntities[i] = guard.trackEntity(
                    buildRenderable(
                        grainMesh,
                        if (isBright) sandBrightGrainInstance else sandBodyInstance,
                        priority = 5,
                        parent = rootInstance
                    )
                )
                scene.addEntity(grainEntities[i])
            }

            scene.addEntity(groundShadowEntity)
            scene.addEntity(backGlassEntity)
            scene.addEntity(upperSandEntity)
            scene.addEntity(lowerSandEntity)
            scene.addEntity(frontGlassEntity)

            // Trasformazioni locali fisse dei componenti rigidi
            tm.openLocalTransformTransaction()
            try {
                Matrix.setIdentityM(tempMatrix, 0)
                Matrix.translateM(tempMatrix, 0, 0f, HourglassGeometryProfile.GROUND_SHADOW_Y, 0f)
                setEntityTransform(groundShadowEntity, tempMatrix)

                Matrix.setIdentityM(tempMatrix, 0)
                setEntityTransform(backGlassEntity, tempMatrix)

                Matrix.setIdentityM(tempMatrix, 0)
                setEntityTransform(frontGlassEntity, tempMatrix)
            } finally {
                tm.commitLocalTransformTransaction()
            }

            // Illuminazione da studio morbida per sabbia calda e riflessi sul vetro (nessuna entità proietta ombre)
            keyLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.94f, 0.84f)
                .intensity(2.05f)
                .direction(0.54f, -0.52f, -0.66f)
                .castShadows(false)
                .build(engine, keyLightEntity)
            scene.addEntity(keyLightEntity)

            rimLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.84f, 0.90f, 1.0f)
                .intensity(1.15f)
                .direction(-0.62f, -0.24f, -0.75f)
                .castShadows(false)
                .build(engine, rimLightEntity)
            scene.addEntity(rimLightEntity)

            warmFillLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.86f, 0.68f)
                .intensity(0.65f)
                .direction(0.10f, 0.58f, -0.80f)
                .castShadows(false)
                .build(engine, warmFillLightEntity)
            scene.addEntity(warmFillLightEntity)

            val shIrradiance = floatArrayOf(
                0.46f, 0.42f, 0.37f,
                0.03f, 0.03f, 0.04f,
                0.16f, 0.15f, 0.14f,
                0.06f, 0.05f, 0.04f,
                0.01f, 0.01f, 0.01f,
                0.02f, 0.02f, 0.01f,
                0.06f, 0.05f, 0.04f,
                0.01f, 0.01f, 0.01f,
                0.03f, 0.02f, 0.02f
            )
            indirectLight = IndirectLight.Builder()
                .irradiance(3, shIrradiance)
                .intensity(0.78f)
                .build(engine)
                .also {
                    guard.trackIndirectLight(it)
                    scene.indirectLight = it
                }

            // Collega UiHelper al TextureView in modalità trasparente (isOpaque = false PRIMA di attachTo!)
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
                            val st = latestState
                            val pool = latestGrainPool
                            if (st != null && pool != null) {
                                applyStateToScene(st, pool)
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
                            val st = latestState
                            val pool = latestGrainPool
                            if (st != null && pool != null) {
                                applyStateToScene(st, pool)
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
        mesh: HourglassMeshData,
        materialInstance: MaterialInstance,
        priority: Int,
        parent: Int
    ): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, materialInstance)
            .castShadows(false)
            .receiveShadows(false)
            .priority(priority)
            .culling(false)
            .build(engine, entity)
        val tm = engine.transformManager
        val inst = tm.getInstance(entity).let { if (it != 0) it else tm.create(entity) }
        if (parent != 0) {
            tm.setParent(inst, parent)
        }
        return entity
    }

    @Entity
    private fun buildDynamicRenderable(
        mesh: DynamicSandMesh,
        materialInstance: MaterialInstance,
        parent: Int
    ): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, materialInstance)
            .castShadows(false)
            .receiveShadows(false)
            .priority(4)
            .culling(false)
            .build(engine, entity)
        val tm = engine.transformManager
        val inst = tm.getInstance(entity).let { if (it != 0) it else tm.create(entity) }
        tm.setParent(inst, parent)
        return entity
    }

    private fun setEntityTransform(@Entity entity: Int, matrix: FloatArray) {
        val tm = engine.transformManager
        val inst = tm.getInstance(entity)
        if (inst != 0) {
            tm.setTransform(inst, matrix)
        } else {
            tm.create(entity, 0, matrix)
        }
    }

    private fun updateCameraProjection(width: Int, height: Int) {
        val aspect = width.toDouble() / height.toDouble().coerceAtLeast(1.0)
        // Inquadratura macro leggermente rialzata per mostrare imbuto, cono, base appiattita e ombra di contatto
        val verticalFov = if (aspect < 0.72) {
            (35.0 * (0.72 / aspect)).coerceAtMost(46.0)
        } else {
            35.0
        }
        camera.setProjection(verticalFov, aspect, 0.1, 12.0, Camera.Fov.VERTICAL)
        camera.lookAt(
            camPosX.toDouble(), camPosY.toDouble(), camPosZ.toDouble(),
            0.0, 0.0, 0.0,
            0.0, 1.0, 0.0
        )
    }

    fun updateAndRender(
        state: FilamentHourglassRenderState,
        grainPool: FloatArray,
        frameTimeNanos: Long
    ) {
        if (isDestroyed) return
        latestState = state
        latestGrainPool = grainPool
        applyStateToScene(state, grainPool)
        renderFrame(frameTimeNanos)
    }

    private fun applyStateToScene(
        state: FilamentHourglassRenderState,
        grainPool: FloatArray
    ) {
        // 1. Rotazione rigida della clessidra (gesto trascinamento + capovolgimento 180° all'avvio)
        val restingAtBottom = state.isInitialState || (state.flipActive && state.flipValue < 90f)
        val flipRotation = if (state.flipValue < 90f) state.flipValue else state.flipValue - 180f
        // OpenGL usa rotazione antioraria attorno a +Z, mentre Canvas.rotate è oraria -> segno negativo per identica direzione!
        val totalRotZDeg = -(flipRotation + state.dragAngleDeg)
        val flipSin = sin(Math.toRadians(state.flipValue.toDouble())).toFloat().coerceIn(0f, 1f)
        // Leggero rientro prospettico durante il capovolgimento a 180° per garantire ZERO ritagli laterali a 90°
        val flipScale = 1f - 0.21f * flipSin
        val flipYawDeg = 10f * flipSin

        val effectiveTop = if (restingAtBottom) 0f else state.topSandFraction.coerceIn(0f, 1f)
        val bottomFraction = if (state.isOvertime) 1f else (1f - effectiveTop).coerceIn(0f, 1f)
        val upperActiveFlow = state.isFlowing || state.hasGrainsInFlight

        // 2. Aggiorna le mesh 3D dinamiche di sabbia superiore (imbuto) e inferiore (cono 30°) solo quando cambiano
        if (effectiveTop > 0.004f) {
            if (abs(effectiveTop - lastUpperFraction) > 0.0008f || upperActiveFlow != lastUpperFlowing) {
                FilamentHourglassMeshBuilder.updateUpperSandGeometry(engine, upperSandMesh, effectiveTop, upperActiveFlow)
                lastUpperFraction = effectiveTop
                lastUpperFlowing = upperActiveFlow
            }
        }
        if (bottomFraction > 0.004f) {
            if (abs(bottomFraction - lastLowerFraction) > 0.0008f) {
                FilamentHourglassMeshBuilder.updateLowerSandGeometry(engine, lowerSandMesh, bottomFraction)
                lastLowerFraction = bottomFraction
            }
        }

        val (sideWallY, moundPeakY) = HourglassGeometryProfile.computeLowerSandHeights(bottomFraction)
        val maxBulbHalfSpan = HourglassGeometryProfile.innerSandRadius(HourglassGeometryProfile.BELLY_Y)

        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        try {
            // Root transform: yaw in world space prima di rotZ locale per continuità perfetta a 90° durante il capovolgimento
            Matrix.setIdentityM(tempMatrix, 0)
            if (flipSin > 0.001f) {
                Matrix.rotateM(tempMatrix, 0, flipYawDeg, 0f, 1f, 0f)
                Matrix.scaleM(tempMatrix, 0, flipScale, flipScale, flipScale)
            }
            Matrix.rotateM(tempMatrix, 0, totalRotZDeg, 0f, 0f, 1f)
            setEntityTransform(rootEntity, tempMatrix)

            // Mostra/nasconde volumi di sabbia superiore e inferiore
            Matrix.setIdentityM(tempMatrix, 0)
            if (effectiveTop <= 0.004f) {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(upperSandEntity, tempMatrix)

            Matrix.setIdentityM(tempMatrix, 0)
            if (bottomFraction <= 0.004f) {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(lowerSandEntity, tempMatrix)

            // 3. 40 granelli 3D indipendenti che cadono lenti e sparpagliati a ventaglio fino a scivolare sul cono a 30°
            val streamStartY = -0.008f
            val showGrains = state.isFlowing || state.hasGrainsInFlight
            val maxFanSpread = maxBulbHalfSpan * 0.54f
            val airSwayAmp = 0.026f
            val neckSpread = 0.018f
            val slideSpan = maxBulbHalfSpan * 0.34f

            for (i in 0 until GRAIN_COUNT) {
                val base = i * GRAIN_STRIDE
                val p = grainPool[base]
                Matrix.setIdentityM(tempMatrix, 0)
                if (showGrains && p >= 0f) {
                    val neckOffset = grainPool[base + 2] * neckSpread
                    val fanDir = grainPool[base + 3]
                    val swayPhase = grainPool[base + 4]
                    val swayFreq = grainPool[base + 5]
                    val radiusWorld = (0.0062f + (grainPool[base + 6] - 1.0f) * 0.0046f).coerceIn(0.0056f, 0.0128f)

                    // Azimuth 3D fisso per ciascun granello (leggera profondità Z nel cono, prevalentemente frontale)
                    val azim = ((i * 137.508) % 360.0) * (PI / 180.0)
                    val zFactor = (sin(azim).toFloat() * 0.55f)

                    val airProgress = p.coerceAtMost(1f)
                    val fallCurve = 0.45f * airProgress + 0.55f * airProgress * airProgress
                    val airSway = sin((state.tickTimeSec * swayFreq + swayPhase).toDouble()).toFloat() *
                        airSwayAmp * sin(airProgress * PI).toFloat()

                    val landingX = neckOffset + fanDir * maxFanSpread * airProgress + airSway
                    val landingZ = zFactor * abs(fanDir) * maxFanSpread * 0.55f * airProgress
                    val landingR = sqrt(landingX * landingX + landingZ * landingZ)
                    val landingSurfaceY = HourglassGeometryProfile.coneSurfaceYAt(landingR, sideWallY, moundPeakY)
                        .coerceAtMost(streamStartY - 0.045f)

                    val gx: Float
                    val rawGy: Float
                    val gz: Float
                    val scaleFactor: Float

                    if (p <= 1f) {
                        gx = landingX
                        rawGy = streamStartY + fallCurve * (landingSurfaceY - streamStartY)
                        gz = landingZ
                        scaleFactor = 1f
                    } else {
                        val slideProgress = ((p - 1f) / 0.35f).coerceIn(0f, 1f)
                        val slideDir = if (fanDir >= 0f) 1f else -1f
                        gx = landingX + slideDir * slideSpan * slideProgress
                        gz = landingZ + zFactor * slideSpan * 0.45f * slideProgress
                        val slideR = sqrt(gx * gx + gz * gz)
                        rawGy = HourglassGeometryProfile.coneSurfaceYAt(slideR, sideWallY, moundPeakY) + radiusWorld * 0.5f
                        scaleFactor = (1f - slideProgress).coerceAtLeast(0f)
                    }

                    val rScaled = radiusWorld * scaleFactor
                    if (rScaled > 0.0005f) {
                        // Clampa quota Y e raggio all'interno della cavità vitrea considerando il raggio stesso del granello
                        val minGrainY = HourglassGeometryProfile.LOWER_SAND_FLOOR_Y + rScaled
                        val gy = rawGy.coerceIn(minGrainY, streamStartY)
                        val maxRAtY = (HourglassGeometryProfile.innerSandRadius(abs(gy)) - rScaled)
                            .coerceAtLeast(0f) * 0.94f
                        val curR = sqrt(gx * gx + gz * gz)
                        val clampRatio = if (curR > maxRAtY && curR > 1e-4f) maxRAtY / curR else 1f
                        Matrix.translateM(tempMatrix, 0, gx * clampRatio, gy, gz * clampRatio)
                        Matrix.scaleM(tempMatrix, 0, rScaled, rScaled, rScaled)
                    } else {
                        Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
                    }
                } else {
                    Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
                }
                setEntityTransform(grainEntities[i], tempMatrix)
            }
        } finally {
            tm.commitLocalTransformTransaction()
        }

        // 4. Aggiorna i parametri PBR dei materiali (spazio lineare)
        val sandPrimaryLight = if (state.isOvertime) state.overtimeColor else state.sandLightColor
        val sandPrimaryDeep = if (state.isOvertime) state.sandLightColor else state.sandDeepColor

        val slR = srgbToLinear(sandPrimaryLight.red)
        val slG = srgbToLinear(sandPrimaryLight.green)
        val slB = srgbToLinear(sandPrimaryLight.blue)

        val sdR = srgbToLinear(sandPrimaryDeep.red)
        val sdG = srgbToLinear(sandPrimaryDeep.green)
        val sdB = srgbToLinear(sandPrimaryDeep.blue)

        sandBodyInstance.setParameter("sandLight", slR, slG, slB)
        sandBodyInstance.setParameter("sandDeep", sdR, sdG, sdB)

        sandBrightGrainInstance.setParameter("sandLight", slR, slG, slB)
        sandBrightGrainInstance.setParameter("sandDeep", sdR, sdG, sdB)

        val glassCol = if (state.isOvertime) state.overtimeColor else state.glassAccentColor
        val gR = srgbToLinear(glassCol.red)
        val gG = srgbToLinear(glassCol.green)
        val gB = srgbToLinear(glassCol.blue)
        val invRad = -Math.toRadians(totalRotZDeg.toDouble())
        val invCos = cos(invRad).toFloat()
        val invSin = sin(invRad).toFloat()
        val overtimeMix = if (state.isOvertime) 1.0f else 0.0f

        frontGlassInstance.setParameter("glassTint", gR, gG, gB)
        frontGlassInstance.setParameter("invRotCS", invCos, invSin)
        frontGlassInstance.setParameter("overtimeMix", overtimeMix)

        backGlassInstance.setParameter("glassTint", gR, gG, gB)
        backGlassInstance.setParameter("invRotCS", invCos, invSin)
        backGlassInstance.setParameter("overtimeMix", overtimeMix)

        // Ombra di contatto e caustica: attenuate fluidamente durante il flip a 180° e il trascinamento manuale
        val dragFade = (1f - abs(state.dragAngleDeg) / 45f).coerceIn(0f, 1f)
        val shadowOpacity = ((1f - flipSin) * dragFade).coerceIn(0f, 1f)
        val causticR = gR * 0.65f + slR * 0.35f
        val causticG = gG * 0.65f + slG * 0.35f
        val causticB = gB * 0.65f + slB * 0.35f
        groundShadowInstance.setParameter("causticTint", causticR, causticG, causticB)
        groundShadowInstance.setParameter("shadowOpacity", shadowOpacity)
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

    override fun destroy() {
        if (isDestroyed) return
        isDestroyed = true

        uiHelper.detach()
        displayHelper.detach()

        val entities = mutableListOf(
            groundShadowEntity,
            backGlassEntity,
            upperSandEntity,
            lowerSandEntity,
            frontGlassEntity,
            rootEntity,
            keyLightEntity,
            rimLightEntity,
            warmFillLightEntity
        )
        grainEntities.forEach { entities.add(it) }

        val entityArray = entities.toIntArray()
        scene.removeEntities(entityArray)
        val em = EntityManager.get()
        for (entity in entityArray) {
            engine.destroyEntity(entity)
            em.destroy(entity)
        }

        staticMeshes.forEach { mesh ->
            engine.destroyVertexBuffer(mesh.vertexBuffer)
            engine.destroyIndexBuffer(mesh.indexBuffer)
        }
        staticMeshes.clear()

        engine.destroyVertexBuffer(upperSandMesh.vertexBuffer)
        engine.destroyIndexBuffer(upperSandMesh.indexBuffer)
        engine.destroyVertexBuffer(lowerSandMesh.vertexBuffer)
        engine.destroyIndexBuffer(lowerSandMesh.indexBuffer)

        engine.destroyMaterialInstance(sandBodyInstance)
        engine.destroyMaterialInstance(sandBrightGrainInstance)
        engine.destroyMaterialInstance(frontGlassInstance)
        engine.destroyMaterialInstance(backGlassInstance)
        engine.destroyMaterialInstance(groundShadowInstance)

        engine.destroyMaterial(sandMaterial)
        engine.destroyMaterial(glassMaterial)
        engine.destroyMaterial(groundShadowMaterial)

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
