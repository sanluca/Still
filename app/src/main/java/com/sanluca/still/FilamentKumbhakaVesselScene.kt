package com.sanluca.still

import android.content.Context
import android.opengl.Matrix
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import com.google.android.filament.Box as FilamentBox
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
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingEngine
import com.sanluca.still.core.BreathingPhase
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.ui.theme.LocalStillColors
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Profilo geometrico analitico del Vaso di Quiete (*Kumbhaka*) in coordinate 3D Filament.
 * Curva continua C1 dal piede alla pancia, collo slanciato e bocca aperta leggermente svasata.
 */
private object KumbhakaVesselProfile {
    const val VESSEL_BOTTOM_Y = -0.55f
    const val VESSEL_TOP_Y = 0.55f
    const val INNER_BOTTOM_Y = -0.522f
    const val LIQUID_MIN_Y = -0.42f
    const val LIQUID_MAX_Y = 0.36f
    const val WALL_THICKNESS = 0.024f

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Raggio esterno del vaso in funzione di `y` in `[VESSEL_BOTTOM_Y .. VESSEL_TOP_Y]`.
     */
    fun outerRadius(y: Float): Float {
        val u = ((y - VESSEL_BOTTOM_Y) / (VESSEL_TOP_Y - VESSEL_BOTTOM_Y)).coerceIn(0f, 1f)
        // Piede -> pancia morbida (picco intorno a u = 0.36) -> collo stretto (u = 0.80) -> labbro svasato (u = 1.0)
        val bellyRise = smoothStep(0.0f, 0.38f, u)
        val bellyTaper = smoothStep(0.36f, 0.82f, u)
        val lipFlare = smoothStep(0.76f, 1.0f, u)

        val baseFoot = 0.215f
        val bellyPeak = 0.435f
        val neckMin = 0.205f
        val lipOuter = 0.268f

        val rToBelly = baseFoot + (bellyPeak - baseFoot) * bellyRise
        val rToNeck = rToBelly + (neckMin - bellyPeak) * bellyTaper
        return (rToNeck + (lipOuter - neckMin) * lipFlare).coerceAtLeast(0.08f)
    }

    fun innerLiquidRadius(y: Float): Float =
        (outerRadius(y) - WALL_THICKNESS).coerceAtLeast(0.055f)
}

/**
 * Snapshot di stato passato ad ogni frame al controller 3D Filament del Vaso Kumbhaka.
 */
internal data class FilamentKumbhakaRenderState(
    val expansion: Float,
    val holdBlend: Float,
    val breathDirection: Float, // +1f inhale, 0f hold, -1f exhale
    val rippleEnergy: Float,
    val tiltX: Float,
    val tiltY: Float,
    val timeSec: Float,
    val motePhase: Float,
    val accentColor: Color,
    val tertiaryColor: Color,
    val rimLightColor: Color,
    val plinthColor: Color
)

/**
 * Cache process-wide dei pacchetti binari `.filamat` per il Vaso 3D Kumbhaka.
 * Usa il lock condiviso [FilamentCandleMaterialCache.withMaterialBuilder] per serializzare `MaterialBuilder`.
 */
internal object FilamentKumbhakaMaterialCache {

    internal class CompiledPackages(
        val plinth: ByteArray,
        val liquid: ByteArray,
        val glass: ByteArray,
        val mote: ByteArray
    )

    @Volatile
    private var cachedPackages: CompiledPackages? = null

    fun getOrCompilePackages(): CompiledPackages {
        cachedPackages?.let { return it }
        return FilamentCandleMaterialCache.withMaterialBuilder {
            cachedPackages?.let { return@withMaterialBuilder it }
            CompiledPackages(
                plinth = buildPlinthMaterialPackage(),
                liquid = buildLiquidMaterialPackage(),
                glass = buildVesselGlassMaterialPackage(),
                mote = buildMoteMaterialPackage()
            ).also { cachedPackages = it }
        }
    }

    private fun extractBytes(pkg: MaterialPackage, label: String): ByteArray =
        extractFilamatBytes(pkg, label)

    private fun buildPlinthMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_kumbhaka_plinth_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "plinthColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "accentColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "glowIntensity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 wp = getWorldPosition();
                    float2 uv = getUV0();

                    // Gres scuro satinato tornito con leggera riflessione radiale calda dal vaso
                    float radialDist = length(wp.xz);
                    float latheRing = 0.5 + 0.5 * sin(radialDist * 95.0);
                    float rimBevel = smoothstep(0.68, 0.98, uv.x);
                    float3 stoneBase = mix(materialParams.plinthColor * 0.28, materialParams.plinthColor * 0.54, latheRing * 0.45 + rimBevel * 0.55);

                    // Riflesso ambientale discreto sul piatto sotto il fondo luminoso del vaso
                    float innerBounce = exp(-radialDist * 5.2) * materialParams.glowIntensity;
                    material.baseColor = float4(stoneBase, 1.0);
                    material.metallic = 0.10;
                    material.roughness = 0.42 - rimBevel * 0.14;
                    material.reflectance = 0.48;
                    material.emissive = float4(materialParams.accentColor * innerBounce * 0.18, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "kumbhaka_plinth")
    }

    private fun buildLiquidMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_kumbhaka_liquid_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "primaryColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "tertiaryColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "rimLightColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "holdBlend")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "expansion")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, MaterialBuilder.ParameterPrecision.HIGH, "timeSec")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 wp = getWorldPosition();
                    float2 uv = getUV0(); // uv.x = raggio norm (0 centro -> 1 bordo), uv.y = 1 superficie, 0 parete

                    float isTopSurface = step(0.5, uv.y);
                    float verticalGrad = clamp((wp.y + 0.52) / 0.90, 0.0, 1.0);

                    // Profondità calda sul corpo del liquido: base terziaria profonda -> cuore primario luminoso
                    float3 wallColor = mix(materialParams.tertiaryColor * 0.46, materialParams.primaryColor * 0.92, pow(verticalGrad, 0.78));

                    // Lieve caustica interna morbida che si placa durante Kumbhaka
                    float causticWave = 0.5 + 0.5 * sin(wp.y * 16.0 - materialParams.timeSec * 1.45 + atan(wp.z, wp.x) * 3.0);
                    float causticMix = (1.0 - materialParams.holdBlend * 0.85) * 0.14 * causticWave;
                    wallColor += materialParams.rimLightColor * causticMix * verticalGrad;

                    // Superficie superiore: menisco lucido e sereno, specchio calmo durante Kumbhaka
                    float meniscusRim = smoothstep(0.62, 0.99, uv.x);
                    float coreCalm = exp(-uv.x * uv.x * 2.8);
                    float3 topColor = mix(materialParams.primaryColor * 0.96, materialParams.rimLightColor, meniscusRim * 0.58 + coreCalm * (0.18 + 0.24 * materialParams.holdBlend));

                    float3 finalCol = mix(wallColor, topColor, isTopSurface);
                    material.baseColor = float4(finalCol, 1.0);
                    material.metallic = 0.0;
                    material.roughness = mix(
                        0.32,
                        mix(0.16, 0.035, materialParams.holdBlend),
                        isTopSurface
                    );
                    material.reflectance = mix(0.45, 0.88, isTopSurface);
                    material.clearCoat = isTopSurface * (0.65 + 0.35 * materialParams.holdBlend);
                    material.clearCoatRoughness = mix(0.10, 0.02, materialParams.holdBlend);

                    // Bagliore interno caldo che respira con il volume e si stabilizza in Kumbhaka
                    float wallEmit = (0.16 + 0.18 * verticalGrad) * (0.55 + 0.45 * materialParams.expansion);
                    float topEmit = (0.30 + 0.28 * meniscusRim + 0.22 * coreCalm) * (0.72 + 0.36 * materialParams.holdBlend);
                    float3 emitColor = mix(materialParams.primaryColor, materialParams.rimLightColor, meniscusRim * 0.5 + materialParams.holdBlend * 0.22);
                    material.emissive = float4(emitColor * mix(wallEmit, topEmit, isTopSurface), 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "kumbhaka_liquid")
    }

    private fun buildVesselGlassMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_kumbhaka_vessel_glass")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(false)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "glassTint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "rimLightColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "camPos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "expansion")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "holdBlend")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 wp = getWorldPosition();
                    float2 uv = getUV0(); // uv.x = componente radiale normale, uv.y = componente Y normale

                    // Normale esterna analitica del vaso tornito per riflessi Fresnel cristallini
                    float2 radDir = normalize(float2(wp.x, wp.z) + float2(0.0, 1e-5));
                    float3 worldN = normalize(float3(radDir.x * uv.x, uv.y, radDir.y * uv.x));
                    float3 viewDir = normalize(materialParams.camPos - wp);
                    float ndotv = clamp(abs(dot(worldN, viewDir)), 0.0, 1.0);

                    // Vetro soffiato fumé: centro pulito per rivelare la luce interna, profilo scultoreo sui bordi
                    float fresnel = pow(1.0 - ndotv, 2.35);

                    // Doppio riflesso da studio morbido lungo i fianchi del vaso
                    float3 keyDir = normalize(float3(-0.60, 0.46, 0.65));
                    float3 rimDir = normalize(float3(0.70, 0.28, 0.65));
                    float3 hKey = normalize(keyDir + viewDir);
                    float3 hRim = normalize(rimDir + viewDir);
                    float specKey = pow(max(dot(worldN, hKey), 0.0), 52.0) * 0.88;
                    float specRim = pow(max(dot(worldN, hRim), 0.0), 30.0) * 0.38;

                    // Spessore ottico del labbro aperto in alto e dell'inflessione sul collo
                    float lipBand = exp(-abs(wp.y - 0.545) * 28.0) * 0.52;
                    float neckBand = exp(-abs(wp.y - 0.34) * 14.0) * 0.16;

                    float3 rimTint = mix(materialParams.glassTint, materialParams.rimLightColor, 0.46);
                    float alpha = clamp(
                        0.045 + fresnel * 0.54 + specKey * 0.56 + specRim * 0.30 + lipBand * 0.42 + neckBand * 0.18,
                        0.0,
                        0.88
                    );
                    float3 baseRgb = mix(materialParams.glassTint * 0.38, rimTint, clamp(fresnel + lipBand, 0.0, 1.0));

                    material.baseColor = float4(baseRgb * alpha, alpha);
                    material.metallic = 0.0;
                    material.roughness = 0.045;
                    material.reflectance = 0.90;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.035;

                    float breathGlow = 0.18 + 0.14 * materialParams.expansion + 0.10 * materialParams.holdBlend;
                    float3 specGlow = float3(1.0, 0.99, 0.96) * (specKey * 0.92 + specRim * 0.38)
                        + rimTint * (fresnel * breathGlow + lipBand * 0.32 + neckBand * 0.14);
                    material.emissive = float4(specGlow, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "kumbhaka_glass")
    }

    private fun buildMoteMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_kumbhaka_anicca_mote")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "moteColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "moteAlpha")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float alpha = clamp(materialParams.moteAlpha, 0.0, 1.0);
                    material.baseColor = float4(materialParams.moteColor * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "kumbhaka_mote")
    }
}

/**
 * Contenitore riutilizzabile (zero allocazioni per frame) per la mesh 3D dinamica del liquido luminoso.
 */
private class DynamicLiquidMesh(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: FilamentBox,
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

private object FilamentKumbhakaMeshBuilder {

    private fun createLatheMesh(
        engine: Engine,
        radialSegments: Int,
        profileR: FloatArray,
        profileY: FloatArray,
        profileU: FloatArray,
        profileV: FloatArray? = null
    ): FilamentStaticMesh {
        val rings = profileR.size
        val cols = radialSegments + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val rad = profileR[r]
            val y = profileY[r]
            val uVal = profileU[r]
            val vVal = profileV?.get(r) ?: (r.toFloat() / (rings - 1).coerceAtLeast(1))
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
        return createFilamentStaticMesh(engine, positions, normals, uvs, indices)
    }

    /**
     * 1. Base / piattino tornito in gres scuro satinato su cui poggia il vaso.
     */
    fun createPlinth(engine: Engine): FilamentStaticMesh {
        val profileR = floatArrayOf(
            0.001f, 0.305f, 0.355f, 0.365f, 0.350f, 0.255f, 0.230f, 0.001f
        )
        val profileY = floatArrayOf(
            -0.618f, -0.618f, -0.602f, -0.576f, -0.558f, -0.552f, -0.546f, -0.548f
        )
        val profileU = floatArrayOf(
            0.0f, 0.72f, 0.94f, 1.0f, 0.88f, 0.56f, 0.42f, 0.0f
        )
        return createLatheMesh(engine, 52, profileR, profileY, profileU)
    }

    /**
     * 2. Guscio esterno del Vaso di Quiete in vetro soffiato fumé.
     * Salva in UV0 le componenti analitiche `(nr, ny)` della normale esterna per il Fresnel esatto.
     */
    fun createVesselGlassShell(engine: Engine): FilamentStaticMesh {
        val rings = 44
        val profileR = FloatArray(rings)
        val profileY = FloatArray(rings)
        val profileNr = FloatArray(rings)
        val profileNy = FloatArray(rings)

        val y0 = KumbhakaVesselProfile.VESSEL_BOTTOM_Y
        val y1 = KumbhakaVesselProfile.VESSEL_TOP_Y
        for (i in 0 until rings) {
            val frac = i.toFloat() / (rings - 1)
            val y = y0 + (y1 - y0) * frac
            profileY[i] = y
            profileR[i] = KumbhakaVesselProfile.outerRadius(y)
        }

        for (i in 0 until rings) {
            val iPrev = (i - 1).coerceAtLeast(0)
            val iNext = (i + 1).coerceAtMost(rings - 1)
            val dr = profileR[iNext] - profileR[iPrev]
            val dy = (profileY[iNext] - profileY[iPrev]).coerceAtLeast(1e-4f)
            val len = sqrt(dy * dy + dr * dr).coerceAtLeast(1e-5f)
            profileNr[i] = dy / len
            profileNy[i] = -dr / len
        }

        return createLatheMesh(
            engine = engine,
            radialSegments = 56,
            profileR = profileR,
            profileY = profileY,
            profileU = profileNr,
            profileV = profileNy
        )
    }

    /**
     * 3. Mesh pre-allocata per il volume di liquido luminoso interno (parete aderente al vetro + superficie).
     */
    fun createDynamicLiquidMesh(engine: Engine): DynamicLiquidMesh {
        val radialSegments = 40
        val wallRings = 14
        val capRings = 7
        val totalRings = wallRings + capRings
        val cols = radialSegments + 1
        val vertexCount = totalRings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val tangents = FloatArray(vertexCount * 4)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until totalRings) {
            val isCap = r >= wallRings
            val capFrac = if (isCap) {
                1f - (r - wallRings).toFloat() / (capRings - 1).coerceAtLeast(1)
            } else {
                1f
            }
            val surfaceFlag = if (isCap) 1f else 0f
            for (c in 0 until cols) {
                val vIdx = r * cols + c
                uvs[vIdx * 2] = capFrac
                uvs[vIdx * 2 + 1] = surfaceFlag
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

        val mesh = DynamicLiquidMesh(
            vertexBuffer = vb,
            indexBuffer = ib,
            indexCount = indices.size,
            boundingBox = FilamentBox(0f, -0.05f, 0f, 0.44f, 0.56f, 0.44f),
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
        updateLiquidGeometry(
            engine = engine,
            mesh = mesh,
            expansion = 0.5f,
            holdBlend = 0f,
            rippleEnergy = 0f,
            tiltX = 0f,
            tiltZ = 0f,
            timeSec = 0f
        )
        return mesh
    }

    /**
     * Aggiorna in-place (zero allocazioni) i vertici della luce liquida interna:
     * - Livello continuo legato all'espansione respiratoria
     * - Inclinazione gravimetrica delicata guidata dall'accelerometro
     * - Increspatura morbida in movimento, specchio immobile durante *Kumbhaka* (`holdBlend -> 1f`)
     */
    fun updateLiquidGeometry(
        engine: Engine,
        mesh: DynamicLiquidMesh,
        expansion: Float,
        holdBlend: Float,
        rippleEnergy: Float,
        tiltX: Float,
        tiltZ: Float,
        timeSec: Float
    ): Float {
        val fillFrac = (0.08f + 0.88f * expansion.coerceIn(0f, 1f)).coerceIn(0.06f, 0.98f)
        val yMin = KumbhakaVesselProfile.INNER_BOTTOM_Y
        val baseSurfaceY = KumbhakaVesselProfile.LIQUID_MIN_Y +
            (KumbhakaVesselProfile.LIQUID_MAX_Y - KumbhakaVesselProfile.LIQUID_MIN_Y) * fillFrac

        // Durante Kumbhaka l'increspatura si annulla e il tilt si attenua con grande calma
        val calmDamp = (1f - holdBlend.coerceIn(0f, 1f))
        val effectiveTiltX = tiltX * (0.14f - 0.05f * holdBlend)
        val effectiveTiltZ = tiltZ * (0.10f - 0.04f * holdBlend)
        val rippleAmp = calmDamp * rippleEnergy.coerceIn(0f, 1f) * 0.0085f

        val cols = mesh.radialSegments + 1
        val positions = mesh.positions
        val totalRings = mesh.wallRings + mesh.capRings

        // 1. Parete del liquido aderente al profilo interno del vaso
        for (r in 0 until mesh.wallRings) {
            val t = r.toFloat() / (mesh.wallRings - 1)
            for (c in 0 until cols) {
                val theta = (c.toFloat() / mesh.radialSegments) * (2.0 * PI).toFloat()
                val cosT = cos(theta)
                val sinT = sin(theta)
                val approxRimR = KumbhakaVesselProfile.innerLiquidRadius(baseSurfaceY)
                val tiltAtRim = (cosT * effectiveTiltX + sinT * effectiveTiltZ) * approxRimR
                val localTopY = (baseSurfaceY + tiltAtRim)
                    .coerceIn(yMin + 0.03f, KumbhakaVesselProfile.VESSEL_TOP_Y - 0.06f)

                val y = yMin + (localTopY - yMin) * t
                val rad = if (r == 0) {
                    (KumbhakaVesselProfile.innerLiquidRadius(y) * 0.88f).coerceAtLeast(0.04f)
                } else {
                    KumbhakaVesselProfile.innerLiquidRadius(y)
                }
                val vIdx = r * cols + c
                positions[vIdx * 3] = rad * cosT
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sinT
            }
        }

        // 2. Superficie superiore (menisco + increspatura concentrica che si placa in Kumbhaka)
        val meniscusLift = 0.006f * (0.65f + 0.35f * holdBlend)
        for (k in 0 until mesh.capRings) {
            val rIdx = mesh.wallRings + k
            val capFrac = 1f - k.toFloat() / (mesh.capRings - 1).coerceAtLeast(1)
            val rippleWave = if (rippleAmp > 1e-5f) {
                val wave1 = sin((capFrac * 7.2f - timeSec * 3.1f).toDouble()).toFloat()
                val wave2 = cos((capFrac * 4.4f + timeSec * 1.9f).toDouble()).toFloat() * 0.45f
                (wave1 + wave2) * rippleAmp * (1f - capFrac * 0.65f)
            } else {
                0f
            }
            // Lieve menisco capillare ai bordi del vetro
            val meniscusEdge = meniscusLift * capFrac * capFrac * capFrac

            for (c in 0 until cols) {
                val theta = (c.toFloat() / mesh.radialSegments) * (2.0 * PI).toFloat()
                val cosT = cos(theta)
                val sinT = sin(theta)
                val approxRimR = KumbhakaVesselProfile.innerLiquidRadius(baseSurfaceY)
                val tiltAtRim = (cosT * effectiveTiltX + sinT * effectiveTiltZ) * approxRimR
                val localTopY = (baseSurfaceY + tiltAtRim)
                    .coerceIn(yMin + 0.03f, KumbhakaVesselProfile.VESSEL_TOP_Y - 0.06f)
                val rimR = KumbhakaVesselProfile.innerLiquidRadius(localTopY)
                val rad = (rimR * capFrac).coerceAtLeast(0.0006f)
                val localTilt = (cosT * effectiveTiltX + sinT * effectiveTiltZ) * rad

                val y = (baseSurfaceY + localTilt + rippleWave + meniscusEdge)
                    .coerceIn(yMin + 0.025f, KumbhakaVesselProfile.VESSEL_TOP_Y - 0.045f)
                val vIdx = rIdx * cols + c
                positions[vIdx * 3] = rad * cosT
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = rad * sinT
            }
        }

        accumulateSmoothNormals(mesh.positions, mesh.indices, mesh.normals)
        weldSeamNormals(mesh.normals, totalRings, mesh.radialSegments)
        packFilamentTangents(mesh.normals, mesh.tangents)

        mesh.posByteBuffer.rewind()
        mesh.posByteBuffer.asFloatBuffer().put(mesh.positions)
        mesh.posByteBuffer.rewind()

        mesh.tanByteBuffer.rewind()
        mesh.tanByteBuffer.asFloatBuffer().put(mesh.tangents)
        mesh.tanByteBuffer.rewind()

        mesh.vertexBuffer.setBufferAt(engine, 0, mesh.posByteBuffer)
        mesh.vertexBuffer.setBufferAt(engine, 1, mesh.tanByteBuffer)
        return baseSurfaceY
    }

    /**
     * 4. Piccola sfera morbida 3D per le particelle di luce *Anicca* attorno alla bocca del vaso.
     */
    fun createMoteOrb(engine: Engine): FilamentStaticMesh {
        val latSegs = 6
        val lonSegs = 10
        val rings = latSegs + 1
        val cols = lonSegs + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val phi = (r.toFloat() / latSegs) * PI.toFloat()
            val y = cos(phi)
            val sinPhi = sin(phi)
            for (c in 0 until cols) {
                val theta = (c.toFloat() / lonSegs) * (2.0 * PI).toFloat()
                val x = sinPhi * cos(theta)
                val z = sinPhi * sin(theta)
                val vIdx = r * cols + c
                positions[vIdx * 3] = x
                positions[vIdx * 3 + 1] = y
                positions[vIdx * 3 + 2] = z
                normals[vIdx * 3] = x
                normals[vIdx * 3 + 1] = y
                normals[vIdx * 3 + 2] = z
                uvs[vIdx * 2] = c.toFloat() / lonSegs
                uvs[vIdx * 2 + 1] = r.toFloat() / latSegs
            }
        }

        val indices = ShortArray(latSegs * lonSegs * 6)
        var ptr = 0
        for (r in 0 until latSegs) {
            for (c in 0 until lonSegs) {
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
        return createFilamentStaticMesh(engine, positions, normals, uvs, indices)
    }
}

/**
 * Controller completo della scena 3D Google Filament per il Vaso di Quiete (*Kumbhaka*).
 * Creato, aggiornato e distrutto esclusivamente sul Main Thread.
 */
internal class FilamentKumbhakaVesselController(
    context: Context,
    private val textureView: TextureView
) : FilamentSceneController {
    companion object {
        const val MOTE_COUNT = 10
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

    private val plinthMaterial: Material
    private val liquidMaterial: Material
    private val glassMaterial: Material
    private val moteMaterial: Material

    private val plinthInstance: MaterialInstance
    private val liquidInstance: MaterialInstance
    private val glassInstance: MaterialInstance
    private val moteWarmInstance: MaterialInstance
    private val moteSoftInstance: MaterialInstance

    private val staticMeshes = mutableListOf<FilamentStaticMesh>()
    private val liquidMesh: DynamicLiquidMesh

    @Entity private val rootEntity: Int
    @Entity private val plinthEntity: Int
    @Entity private val liquidEntity: Int
    @Entity private val glassEntity: Int
    private val moteEntities = IntArray(MOTE_COUNT)

    @Entity private val innerGlowLightEntity: Int
    @Entity private val keyLightEntity: Int
    @Entity private val rimLightEntity: Int

    private var lastExpansion = -1f
    private var lastHoldBlend = -1f
    private var lastTiltX = 0f
    private var lastTiltY = 0f
    private var lastRippleTime = -1f
    private var lastViewportWidth = 0
    private var lastViewportHeight = 0
    private var latestState: FilamentKumbhakaRenderState? = null
    private var isDestroyed = false

    private val tempMatrix = FloatArray(16)
    private val camPosX = 0.0f
    private val camPosY = 0.34f
    private val camPosZ = 3.02f

    init {
        val packages = FilamentKumbhakaMaterialCache.getOrCompilePackages()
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

            plinthMaterial = guard.createMaterial(packages.plinth)
            liquidMaterial = guard.createMaterial(packages.liquid)
            glassMaterial = guard.createMaterial(packages.glass)
            moteMaterial = guard.createMaterial(packages.mote)

            plinthInstance = guard.createInstance(plinthMaterial)
            liquidInstance = guard.createInstance(liquidMaterial)
            glassInstance = guard.createInstance(glassMaterial)
            moteWarmInstance = guard.createInstance(moteMaterial)
            moteSoftInstance = guard.createInstance(moteMaterial)

            glassInstance.setParameter("camPos", camPosX, camPosY, camPosZ)

            fun addMesh(mesh: FilamentStaticMesh): FilamentStaticMesh =
                guard.trackMesh(mesh).also { staticMeshes.add(it) }

            val plinthMesh = addMesh(FilamentKumbhakaMeshBuilder.createPlinth(engine))
            val glassMesh = addMesh(FilamentKumbhakaMeshBuilder.createVesselGlassShell(engine))
            val moteMesh = addMesh(FilamentKumbhakaMeshBuilder.createMoteOrb(engine))
            liquidMesh = FilamentKumbhakaMeshBuilder.createDynamicLiquidMesh(engine).also {
                guard.trackBuffers(it.vertexBuffer, it.indexBuffer)
            }

            val tm = engine.transformManager
            rootEntity = guard.trackEntity(em.create())
            tm.create(rootEntity)
            val rootInstance = tm.getInstance(rootEntity)

            plinthEntity = guard.trackEntity(
                buildRenderable(plinthMesh, plinthInstance, receiveShadows = true, priority = 3, parent = rootInstance)
            )
            liquidEntity = guard.trackEntity(
                buildDynamicLiquidRenderable(liquidMesh, liquidInstance, parent = rootInstance)
            )
            glassEntity = guard.trackEntity(
                buildRenderable(glassMesh, glassInstance, receiveShadows = false, priority = 6, parent = rootInstance)
            )

            for (i in 0 until MOTE_COUNT) {
                val instance = if (i % 2 == 0) moteWarmInstance else moteSoftInstance
                moteEntities[i] = guard.trackEntity(
                    buildRenderable(moteMesh, instance, receiveShadows = false, priority = 5, parent = rootInstance)
                )
                scene.addEntity(moteEntities[i])
            }

            scene.addEntity(plinthEntity)
            scene.addEntity(liquidEntity)
            scene.addEntity(glassEntity)

            // Luce puntiforme interna calda che illumina il vaso dal suo respiro luminoso
            innerGlowLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.POINT)
                .color(1.0f, 0.88f, 0.68f)
                .intensity(2.2f)
                .falloff(2.4f)
                .position(0.0f, 0.05f, 0.05f)
                .build(engine, innerGlowLightEntity)
            scene.addEntity(innerGlowLightEntity)

            keyLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.95f, 0.86f)
                .intensity(1.85f)
                .direction(0.50f, -0.58f, -0.64f)
                .castShadows(false)
                .build(engine, keyLightEntity)
            scene.addEntity(keyLightEntity)

            rimLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.84f, 0.91f, 1.0f)
                .intensity(1.10f)
                .direction(-0.64f, -0.26f, -0.72f)
                .castShadows(false)
                .build(engine, rimLightEntity)
            scene.addEntity(rimLightEntity)

            val shIrradiance = floatArrayOf(
                0.42f, 0.39f, 0.36f,
                0.03f, 0.03f, 0.04f,
                0.15f, 0.14f, 0.13f,
                0.05f, 0.04f, 0.03f,
                0.01f, 0.01f, 0.01f,
                0.02f, 0.02f, 0.01f,
                0.05f, 0.04f, 0.03f,
                0.01f, 0.01f, 0.01f,
                0.03f, 0.02f, 0.02f
            )
            indirectLight = IndirectLight.Builder()
                .irradiance(3, shIrradiance)
                .intensity(0.74f)
                .build(engine)
                .also {
                    guard.trackIndirectLight(it)
                    scene.indirectLight = it
                }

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
                            latestState?.let { st ->
                                applyStateToScene(st)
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
                            latestState?.let { st ->
                                applyStateToScene(st)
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
        receiveShadows: Boolean,
        priority: Int,
        parent: Int
    ): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, materialInstance)
            .castShadows(false)
            .receiveShadows(receiveShadows)
            .priority(priority)
            .culling(false)
            .build(engine, entity)
        val tm = engine.transformManager
        val inst = tm.getInstance(entity).let { if (it != 0) it else tm.create(entity) }
        tm.setParent(inst, parent)
        return entity
    }

    @Entity
    private fun buildDynamicLiquidRenderable(
        mesh: DynamicLiquidMesh,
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
        val verticalFov = if (aspect < 0.78) {
            (35.0 * (0.78 / aspect)).coerceAtMost(46.0)
        } else {
            35.0
        }
        camera.setProjection(verticalFov, aspect, 0.1, 12.0, Camera.Fov.VERTICAL)
        camera.lookAt(
            camPosX.toDouble(), camPosY.toDouble(), camPosZ.toDouble(),
            0.0, 0.01, 0.0,
            0.0, 1.0, 0.0
        )
    }

    fun updateAndRender(state: FilamentKumbhakaRenderState, frameTimeNanos: Long) {
        if (isDestroyed) return
        latestState = state
        applyStateToScene(state)
        renderFrame(frameTimeNanos)
    }

    private fun applyStateToScene(state: FilamentKumbhakaRenderState) {
        val exp = state.expansion.coerceIn(0f, 1f)
        val hold = state.holdBlend.coerceIn(0f, 1f)

        // Aggiorna la mesh dinamica del liquido solo se i parametri variano o c'è increspatura attiva
        val needsLiquidUpload = lastExpansion < 0f ||
            abs(exp - lastExpansion) > 0.0005f ||
            abs(hold - lastHoldBlend) > 0.004f ||
            abs(state.tiltX - lastTiltX) > 0.003f ||
            abs(state.tiltY - lastTiltY) > 0.003f ||
            (state.rippleEnergy > 0.02f && abs(state.timeSec - lastRippleTime) > 0.018f)

        val surfaceY = if (needsLiquidUpload) {
            lastExpansion = exp
            lastHoldBlend = hold
            lastTiltX = state.tiltX
            lastTiltY = state.tiltY
            lastRippleTime = state.timeSec
            FilamentKumbhakaMeshBuilder.updateLiquidGeometry(
                engine = engine,
                mesh = liquidMesh,
                expansion = exp,
                holdBlend = hold,
                rippleEnergy = state.rippleEnergy,
                tiltX = -state.tiltX,
                tiltZ = state.tiltY * 0.65f,
                timeSec = state.timeSec
            )
        } else {
            val fillFrac = (0.08f + 0.88f * exp).coerceIn(0.06f, 0.98f)
            KumbhakaVesselProfile.LIQUID_MIN_Y +
                (KumbhakaVesselProfile.LIQUID_MAX_Y - KumbhakaVesselProfile.LIQUID_MIN_Y) * fillFrac
        }

        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        try {
            // Lievissima parallasse 3D guidata dall'accelerometro + respiro verticale appena percettibile
            Matrix.setIdentityM(tempMatrix, 0)
            val parallaxYawDeg = (state.tiltX * 5.2f).coerceIn(-6.5f, 6.5f)
            val parallaxPitchDeg = (state.tiltY * 3.6f).coerceIn(-4.5f, 4.5f)
            Matrix.rotateM(tempMatrix, 0, parallaxYawDeg, 0f, 1f, 0f)
            Matrix.rotateM(tempMatrix, 0, parallaxPitchDeg, 1f, 0f, 0f)
            setEntityTransform(rootEntity, tempMatrix)

            // 10 particelle 3D Anicca sopra il menisco e attorno alla bocca aperta del vaso
            val mouthY = KumbhakaVesselProfile.VESSEL_TOP_Y
            val travelBottom = (surfaceY + 0.04f).coerceAtMost(mouthY - 0.02f)
            val travelTop = mouthY + 0.22f
            val travelSpan = (travelTop - travelBottom).coerceAtLeast(0.18f)

            for (i in 0 until MOTE_COUNT) {
                val seed = (i * 0.173f) % 1f
                // Direzione dolce: verso il vaso in inspiro, sospese in Kumbhaka, in salita in espiro/riposo
                val rawT = (state.motePhase + seed) % 1f
                val progress = if (state.breathDirection > 0.3f) {
                    1f - rawT // rientro delicato verso la bocca durante l'inspiro
                } else {
                    rawT // ascesa calma verso l'alto in espiro e idle
                }
                val y = travelBottom + progress * travelSpan
                val azim = (i * 2.399963f) + state.timeSec * (0.28f - 0.16f * hold) + progress * 1.4f
                val maxRAtY = if (y < mouthY) {
                    KumbhakaVesselProfile.innerLiquidRadius(y) * 0.72f
                } else {
                    0.16f + (y - mouthY) * 0.35f
                }
                val radialWave = (0.35f + 0.55f * ((i * 37 % 100) / 100f)) * maxRAtY
                val mx = radialWave * cos(azim)
                val mz = radialWave * sin(azim)

                val lifeEnvelope = sin(progress * PI).toFloat().coerceIn(0f, 1f)
                val baseRadius = (0.0085f + (i % 3) * 0.0028f) * (0.85f + 0.30f * hold)
                val radius = baseRadius * lifeEnvelope

                Matrix.setIdentityM(tempMatrix, 0)
                if (radius > 0.0008f) {
                    Matrix.translateM(tempMatrix, 0, mx, y, mz)
                    Matrix.scaleM(tempMatrix, 0, radius, radius, radius)
                } else {
                    Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
                }
                setEntityTransform(moteEntities[i], tempMatrix)
            }
        } finally {
            tm.commitLocalTransformTransaction()
        }

        // Aggiorna colori PBR in spazio lineare
        val accR = srgbToLinear(state.accentColor.red)
        val accG = srgbToLinear(state.accentColor.green)
        val accB = srgbToLinear(state.accentColor.blue)

        val terR = srgbToLinear(state.tertiaryColor.red)
        val terG = srgbToLinear(state.tertiaryColor.green)
        val terB = srgbToLinear(state.tertiaryColor.blue)

        val rimR = srgbToLinear(state.rimLightColor.red)
        val rimG = srgbToLinear(state.rimLightColor.green)
        val rimB = srgbToLinear(state.rimLightColor.blue)

        val plR = srgbToLinear(state.plinthColor.red)
        val plG = srgbToLinear(state.plinthColor.green)
        val plB = srgbToLinear(state.plinthColor.blue)

        plinthInstance.setParameter("plinthColor", plR, plG, plB)
        plinthInstance.setParameter("accentColor", accR, accG, accB)
        plinthInstance.setParameter("glowIntensity", 0.45f + 0.40f * exp + 0.25f * hold)

        liquidInstance.setParameter("primaryColor", accR, accG, accB)
        liquidInstance.setParameter("tertiaryColor", terR, terG, terB)
        liquidInstance.setParameter("rimLightColor", rimR, rimG, rimB)
        liquidInstance.setParameter("holdBlend", hold)
        liquidInstance.setParameter("expansion", exp)
        liquidInstance.setParameter("timeSec", state.timeSec)

        glassInstance.setParameter("glassTint", accR, accG, accB)
        glassInstance.setParameter("rimLightColor", rimR, rimG, rimB)
        glassInstance.setParameter("expansion", exp)
        glassInstance.setParameter("holdBlend", hold)

        moteWarmInstance.setParameter("moteColor", rimR, rimG, rimB)
        moteWarmInstance.setParameter("moteAlpha", (0.62f + 0.22f * hold).coerceIn(0f, 0.90f))
        moteSoftInstance.setParameter("moteColor", accR, accG, accB)
        moteSoftInstance.setParameter("moteAlpha", (0.48f + 0.18f * exp).coerceIn(0f, 0.80f))

        // Luce interna dinamica che segue l'altezza del menisco luminoso
        val lm = engine.lightManager
        val glowInst = lm.getInstance(innerGlowLightEntity)
        if (glowInst != 0) {
            lm.setPosition(glowInst, 0f, surfaceY + 0.08f, 0.12f)
            lm.setColor(
                glowInst,
                (accR * 0.65f + rimR * 0.35f).coerceIn(0f, 1f),
                (accG * 0.65f + rimG * 0.35f).coerceIn(0f, 1f),
                (accB * 0.65f + rimB * 0.35f).coerceIn(0f, 1f)
            )
            lm.setIntensity(glowInst, 1.8f + 2.4f * exp + 1.3f * hold)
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

    override fun destroy() {
        if (isDestroyed) return
        isDestroyed = true

        uiHelper.detach()
        displayHelper.detach()

        val entities = mutableListOf(
            plinthEntity,
            liquidEntity,
            glassEntity,
            rootEntity,
            innerGlowLightEntity,
            keyLightEntity,
            rimLightEntity
        )
        moteEntities.forEach { entities.add(it) }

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

        engine.destroyVertexBuffer(liquidMesh.vertexBuffer)
        engine.destroyIndexBuffer(liquidMesh.indexBuffer)

        engine.destroyMaterialInstance(plinthInstance)
        engine.destroyMaterialInstance(liquidInstance)
        engine.destroyMaterialInstance(glassInstance)
        engine.destroyMaterialInstance(moteWarmInstance)
        engine.destroyMaterialInstance(moteSoftInstance)

        engine.destroyMaterial(plinthMaterial)
        engine.destroyMaterial(liquidMaterial)
        engine.destroyMaterial(glassMaterial)
        engine.destroyMaterial(moteMaterial)

        indirectLight?.let { engine.destroyIndirectLight(it) }
        indirectLight = null
        colorGrading?.let { engine.destroyColorGrading(it) }
        colorGrading = null

        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = null

        engine.destroyCameraComponent(cameraEntity)
        em.destroy(cameraEntity)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }
}

private data class KumbhakaVesselHostInput(
    val config: BreathingConfig,
    val snapshot: BreathingSnapshot?,
    val isRunning: Boolean,
    val isInitialState: Boolean,
    val isPreparing: Boolean,
    val isOvertime: Boolean,
    val tiltX: Float,
    val tiltY: Float,
    val accentColor: Color,
    val tertiaryColor: Color,
    val rimLightColor: Color,
    val plinthColor: Color
)

/**
 * Grafica 3D PBR Google Filament per la Respirazione Guidata: **Il Vaso di Quiete (*Kumbhaka*)**.
 * - Stesso motore PBR trasparente di Candela e Clessidra su OLED nero `#000000`.
 * - Orologio continuo ancorato a `BreathingEngine` dentro il loop `withFrameNanos` (zero scatti a 100ms).
 * - Superficie liquida luminosa che risponde dolcemente all'accelerometro e si placa a specchio in *Kumbhaka*.
 * - Fallback automatico a [GuidedBreathingGraphic2DFallback] nelle Preview o su dispositivi senza Filament/EGL.
 */
@Composable
internal fun KumbhakaVessel3DGraphic(
    config: BreathingConfig,
    snapshot: BreathingSnapshot?,
    isRunning: Boolean,
    isInitialState: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    isRenderingPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val stillColors = LocalStillColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.outline
    val rimLightColor = stillColors.titleColor
    val overtimeColor = stillColors.overtime
    val plinthColor = stillColors.woodFrame
    val isInspectionMode = LocalInspectionMode.current

    var filamentFailed by remember { mutableStateOf(false) }

    if (isInspectionMode || filamentFailed) {
        GuidedBreathingGraphic2DFallback(
            snapshot = snapshot,
            isRunning = isRunning,
            isInitialState = isInitialState,
            isPreparing = isPreparing,
            isOvertime = isOvertime,
            isRenderingPaused = isRenderingPaused,
            modifier = modifier
        )
        return
    }

    val accentColor = when {
        isPreparing -> tertiaryColor
        isOvertime -> overtimeColor
        else -> primaryColor
    }

    // Accelerometro attivo solo a sessione in corso (zero permessi, pausa automatica in background)
    val tilt = rememberAccelerometerTilt(
        isRunning = isRunning && !isPreparing && !isRenderingPaused,
        smoothing = 0.10f
    )

    // Ancora temporale continua per valutare BreathingEngine a frame rate nativo senza scatti da 100ms
    // [0] = snapshot.elapsedMs, [1] = System.nanoTime() dell'ultimo aggancio
    val clockAnchor = remember { LongArray(2) }
    val lastSnapshotElapsed = remember { LongArray(1) { Long.MIN_VALUE } }
    SideEffect {
        val snapElapsed = snapshot?.elapsedMs
        if (snapElapsed != null && snapElapsed != lastSnapshotElapsed[0]) {
            lastSnapshotElapsed[0] = snapElapsed
            clockAnchor[0] = snapElapsed
            clockAnchor[1] = System.nanoTime()
        }
    }

    // Stato continuo locale del motore di animazione 3D (mutato in-place per zero allocazioni/ricomposizioni)
    // [0] timeSec, [1] motePhase, [2] smoothedHoldBlend, [3] smoothedExpansion, [4] smoothedDirection
    val animState = remember {
        floatArrayOf(0f, 0.25f, 0f, 0.45f, 0f)
    }

    val targetProgress = when {
        isInitialState || isPreparing || isOvertime -> 1f
        snapshot == null || snapshot.isUnlimited -> 1f
        else -> (1f - snapshot.sessionProgress).coerceIn(0f, 1f)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 180, easing = LinearEasing),
        label = "kumbhaka_3d_session_progress"
    )

    val hostInput = KumbhakaVesselHostInput(
        config = config,
        snapshot = snapshot,
        isRunning = isRunning,
        isInitialState = isInitialState,
        isPreparing = isPreparing,
        isOvertime = isOvertime,
        tiltX = tilt.x,
        tiltY = tilt.y,
        accentColor = accentColor,
        tertiaryColor = tertiaryColor,
        rimLightColor = rimLightColor,
        plinthColor = plinthColor
    )

    val isAnimating = !isRenderingPaused && (isInitialState || isRunning || isPreparing || isOvertime)

    fun evaluateRenderState(
        input: KumbhakaVesselHostInput,
        dtSec: Float,
        frameNanos: Long
    ): FilamentKumbhakaRenderState {
        animState[0] += dtSec

        val liveSnap: BreathingSnapshot? = if (
            input.isRunning && !input.isPreparing && !input.isOvertime && input.snapshot != null && clockAnchor[1] > 0L
        ) {
            val extraMs = ((frameNanos - clockAnchor[1]) / 1_000_000L).coerceIn(0L, 180L)
            BreathingEngine.evaluate(input.config, clockAnchor[0] + extraMs)
        } else {
            input.snapshot
        }

        val targetExpansion = when {
            input.isInitialState -> {
                // Respiro d'attesa sinusoidale calmo (~5.4s per semionda)
                0.26f + 0.50f * (0.5f - 0.5f * cos(animState[0] * 1.16f))
            }
            input.isPreparing -> 0.30f + 0.06f * sin(animState[0] * 2.1f)
            input.isOvertime -> 0.58f + 0.08f * sin(animState[0] * 0.9f)
            liveSnap != null -> liveSnap.smoothExpansion.coerceIn(0f, 1f)
            else -> 0.48f
        }

        val isHold = !input.isInitialState && !input.isPreparing && !input.isOvertime &&
            (liveSnap?.phase == BreathingPhase.HOLD_IN || liveSnap?.phase == BreathingPhase.HOLD_OUT)

        val targetDirection = when {
            input.isInitialState || input.isPreparing || input.isOvertime -> -0.6f
            liveSnap?.phase == BreathingPhase.INHALE -> 1f
            liveSnap?.phase == BreathingPhase.EXHALE -> -1f
            else -> 0f
        }

        // Smoothing esponenziale frame-rate indipendente per evitare transizioni brusche
        val expAlpha = if (dtSec <= 0f) 1f else (1f - kotlin.math.exp((-dtSec * 14f).toDouble()).toFloat()).coerceIn(0.05f, 1f)
        val holdAlpha = if (dtSec <= 0f) 1f else (1f - kotlin.math.exp((-dtSec * 5.2f).toDouble()).toFloat()).coerceIn(0.03f, 1f)

        val prevExp = animState[3]
        animState[3] = prevExp + (targetExpansion - prevExp) * expAlpha
        animState[2] = animState[2] + ((if (isHold) 1f else 0f) - animState[2]) * holdAlpha
        animState[4] = animState[4] + (targetDirection - animState[4]) * holdAlpha

        // Velocità particelle Anicca: rallentano quasi a fermarsi in Kumbhaka, fluiscono calme in movimento
        val moteSpeed = when {
            isHold -> 0.022f
            liveSnap?.phase == BreathingPhase.EXHALE -> 0.17f
            liveSnap?.phase == BreathingPhase.INHALE -> 0.14f
            else -> 0.11f
        }
        animState[1] = (animState[1] + dtSec * moteSpeed) % 1f

        val expVelocity = if (dtSec > 1e-4f) abs(animState[3] - prevExp) / dtSec else 0f
        val rippleEnergy = when {
            isHold -> 0f
            input.isInitialState -> 0.42f
            input.isPreparing || input.isOvertime -> 0.25f
            else -> (0.28f + expVelocity * 1.4f).coerceIn(0.18f, 1f)
        }

        return FilamentKumbhakaRenderState(
            expansion = animState[3],
            holdBlend = animState[2],
            breathDirection = animState[4],
            rippleEnergy = rippleEnergy,
            tiltX = input.tiltX,
            tiltY = input.tiltY,
            timeSec = animState[0],
            motePhase = animState[1],
            accentColor = input.accentColor,
            tertiaryColor = input.tertiaryColor,
            rimLightColor = input.rimLightColor,
            plinthColor = input.plinthColor
        )
    }

    val activePhases = remember(config.pattern) { config.pattern.activePhases() }
    val activePhase = snapshot?.phase

    Box(modifier = modifier) {
        FilamentTextureHost(
            currentInput = hostInput,
            isAnimating = isAnimating,
            isRenderingPaused = isRenderingPaused,
            modifier = Modifier.fillMaxSize(),
            createController = { ctx, textureView -> FilamentKumbhakaVesselController(ctx, textureView) },
            renderStaticFrame = { ctrl, input, frameNanos ->
                ctrl.updateAndRender(evaluateRenderState(input, 0f, frameNanos), frameNanos)
            },
            renderAnimatedFrame = { ctrl, input, deltaNanos, frameNanos ->
                val dtSec = if (deltaNanos == 0L) {
                    0f
                } else {
                    (deltaNanos.coerceAtMost(100_000_000L).toFloat() / 1_000_000_000f)
                }
                ctrl.updateAndRender(evaluateRenderState(input, dtSec, frameNanos), frameNanos)
            },
            onFilamentFailed = { filamentFailed = true }
        )

        // Anello perimetrale sottile in Compose (progresso sessione + tacche ritmiche delle fasi del pattern)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val diameter = size.minDimension
            if (diameter <= 0f) return@Canvas
            val center = Offset(size.width / 2f, size.height / 2f)
            val ringStroke = (diameter * 0.014f).coerceIn(1.8.dp.toPx(), 3.6.dp.toPx())
            val outerRadius = diameter * 0.472f
            val arcTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
            val arcSize = Size(outerRadius * 2f, outerRadius * 2f)

            drawArc(
                color = trackColor.copy(alpha = 0.24f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = ringStroke, cap = StrokeCap.Round)
            )

            if (animatedProgress > 0.002f) {
                drawArc(
                    color = accentColor.copy(alpha = 0.78f),
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = ringStroke, cap = StrokeCap.Round)
                )
                if (!isInitialState && !isOvertime && animatedProgress < 0.995f) {
                    val tipRad = ((-90f + 360f * animatedProgress) * PI / 180.0)
                    drawCircle(
                        color = rimLightColor.copy(alpha = 0.90f),
                        radius = ringStroke * 0.95f,
                        center = Offset(
                            x = center.x + (outerRadius * cos(tipRad)).toFloat(),
                            y = center.y + (outerRadius * sin(tipRad)).toFloat()
                        )
                    )
                }
            }

            // Piccoli nodi perimetrali proporzionali alle fasi del pattern respiratorio (es. 4-4-4-4 o 4-7-8)
            val totalCycleSec = config.pattern.cycleDurationSec.coerceAtLeast(1).toFloat()
            var accSec = 0f
            for (step in activePhases) {
                val angleRad = ((-90f + (accSec / totalCycleSec) * 360f) * PI / 180.0)
                val isCurrentPhase = !isInitialState && !isPreparing && !isOvertime && activePhase == step.phase
                val dotR = if (isCurrentPhase) ringStroke * 0.85f else ringStroke * 0.52f
                drawCircle(
                    color = if (isCurrentPhase) {
                        rimLightColor.copy(alpha = 0.92f)
                    } else {
                        trackColor.copy(alpha = 0.45f)
                    },
                    radius = dotR,
                    center = Offset(
                        x = center.x + (outerRadius * cos(angleRad)).toFloat(),
                        y = center.y + (outerRadius * sin(angleRad)).toFloat()
                    )
                )
                accSec += step.durationSec
            }
        }
    }
}
