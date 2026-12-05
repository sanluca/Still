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
 * Cache process-wide dei pacchetti binari .filamat della clessidra compilati una sola volta.
 */
internal object FilamentHourglassMaterialCache {

    internal class CompiledPackages(
        val wood: ByteArray,
        val sand: ByteArray,
        val glass: ByteArray
    )

    @Volatile
    private var cachedPackages: CompiledPackages? = null

    fun getOrCompilePackages(): CompiledPackages {
        cachedPackages?.let { return it }
        return FilamentCandleMaterialCache.withMaterialBuilder {
            cachedPackages?.let { return@withMaterialBuilder it }
            CompiledPackages(
                wood = buildWoodMaterialPackage(),
                sand = buildSandMaterialPackage(),
                glass = buildGlassMaterialPackage()
            ).also { cachedPackages = it }
        }
    }

    private fun extractBytes(pkg: MaterialPackage, label: String): ByteArray {
        check(pkg.isValid) { "Impossibile compilare il materiale Filament della clessidra: $label" }
        val buf = pkg.buffer
        val out = ByteArray(buf.remaining())
        buf.get(out)
        return out
    }

    private fun buildWoodMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_hourglass_wood_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "woodColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "isPillar")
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

                    // Venatura calda di legno tornito e lucidato a cera d'api
                    float n = noise3(wp * 16.0) * 0.65 + noise3(wp * 44.0) * 0.35;
                    float ringCoord = mix(length(wp.xz) * 42.0, wp.y * 28.0, materialParams.isPillar);
                    float grain = 0.5 + 0.5 * sin(ringCoord + n * 4.5);

                    float3 warmHighlight = mix(materialParams.woodColor, float3(0.85, 0.62, 0.32), 0.22);
                    float3 baseWood = mix(materialParams.woodColor * 0.42, warmHighlight * 0.92, grain);

                    // Leggero accento lucido sui bordi torniti (anelli/collari)
                    float bevelGlow = smoothstep(0.70, 0.98, uv.x);
                    baseWood = mix(baseWood, warmHighlight * 1.05, bevelGlow * 0.24);

                    material.baseColor = float4(baseWood, 1.0);
                    material.metallic = 0.06;
                    material.roughness = 0.28 + 0.16 * n;
                    material.reflectance = 0.55;
                    material.clearCoat = 0.46;
                    material.clearCoatRoughness = 0.16 + 0.08 * n;
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "wood")
    }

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
            .doubleSided(false)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "glassTint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "camPos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT2, "invRotCS")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "overtimeMix")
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

                    // Ricostruzione esatta della normale esterna del vetro soffiato
                    float2 radDir = normalize(float2(localP.x, localP.z) + float2(0.0, 1e-5));
                    float3 localN = normalize(float3(radDir.x * uv.x, uv.y, radDir.y * uv.x));

                    // Riporta la normale in world space (+angolo Z)
                    float3 worldN = normalize(float3(
                        localN.x * c + localN.y * s,
                        -localN.x * s + localN.y * c,
                        localN.z
                    ));
                    float3 viewDir = normalize(materialParams.camPos - wp);
                    float ndotv = clamp(abs(dot(worldN, viewDir)), 0.0, 1.0);

                    // Effetto Fresnel fisico del cristallo soffiato: centro trasparentissimo, bordi luminosi
                    float fresnel = pow(1.0 - ndotv, 2.55);

                    // Due riflessi morbidi da softbox da studio lungo la curvatura sinistra e destra delle ampolle
                    float3 keyLightDir = normalize(float3(-0.62, 0.42, 0.66));
                    float3 rimLightDir = normalize(float3(0.72, 0.25, 0.64));
                    float3 hKey = normalize(keyLightDir + viewDir);
                    float3 hRim = normalize(rimLightDir + viewDir);
                    float specKey = pow(max(dot(worldN, hKey), 0.0), 56.0) * 0.85;
                    float specRim = pow(max(dot(worldN, hRim), 0.0), 34.0) * 0.34;

                    // Anello di spessore ottico attorno alla strozzatura centrale (collo)
                    float neckBand = exp(-abs(localP.y) * 28.0) * 0.38;

                    float3 rimColor = mix(
                        mix(materialParams.glassTint, float3(0.96, 0.98, 1.0), 0.48),
                        materialParams.glassTint * 1.25,
                        materialParams.overtimeMix
                    );

                    float alpha = clamp(0.035 + fresnel * 0.56 + specKey * 0.55 + specRim * 0.28 + neckBand * 0.32, 0.0, 0.86);
                    float3 baseRgb = mix(materialParams.glassTint * 0.45, rimColor, clamp(fresnel + neckBand, 0.0, 1.0));

                    material.baseColor = float4(baseRgb * alpha, alpha);
                    material.metallic = 0.0;
                    material.roughness = 0.04;
                    material.reflectance = 0.92;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.03;

                    float3 specGlow = float3(1.0, 0.99, 0.97) * (specKey * 0.90 + specRim * 0.36)
                        + rimColor * (fresnel * 0.22 + neckBand * 0.20);
                    material.emissive = float4(specGlow, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "glass")
    }
}

/**
 * Contenitore per una mesh statica 3D della clessidra.
 */
private class HourglassMeshData(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: Box
)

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
 * Profilo matematico condiviso tra vetro soffiato, volumi interni di sabbia e fisica dei 40 granelli.
 */
private object HourglassGeometryProfile {
    const val BULB_HALF_HEIGHT = 0.62f
    const val WALL_THICKNESS = 0.015f
    const val NECK_OUTER_RADIUS = 0.044f
    const val PILLAR_X = 0.398f

    /**
     * Raggio esterno dell'ampolla di vetro a distanza verticale absY (0 = collo, BULB_HALF_HEIGHT = appoggio sul legno).
     * Riproduce fedelmente la curva a goccia soffiata della clessidra originale.
     */
    fun outerBulbRadius(absY: Float): Float {
        val u = (absY / BULB_HALF_HEIGHT).coerceIn(0f, 1f)
        // Curva smooth Bezier-like: collo stretto (0.044) -> pancia generosa a u=0.64 (0.352) -> spalla morbida (0.315)
        val p0 = NECK_OUTER_RADIUS
        val p1 = 0.365f
        val p2 = 0.398f
        val p3 = 0.312f
        val inv = 1f - u
        return inv * inv * inv * p0 +
            3f * inv * inv * u * p1 +
            3f * inv * u * u * p2 +
            u * u * u * p3
    }

    /**
     * Raggio interno utilizzabile dalla sabbia (lascia spessore reale al vetro ed evita z-fighting).
     */
    fun innerSandRadius(absY: Float): Float {
        return (outerBulbRadius(absY) - WALL_THICKNESS).coerceAtLeast(0.012f)
    }

    /**
     * Quota Y del profilo conico inferiore della sabbia (~30° angolo di riposo) al raggio radiale r.
     */
    fun computeLowerSandHeights(bottomFraction: Float): Pair<Float, Float> {
        val bf = bottomFraction.coerceIn(0f, 1f)
        val glassBottom = -BULB_HALF_HEIGHT + 0.008f
        if (bf <= 0.004f) return glassBottom to glassBottom

        val maxRadius = innerSandRadius(BULB_HALF_HEIGHT * 0.65f)
        val tan30 = 0.577f
        val maxConeDrop = maxRadius * tan30
        val coneSlopeDrop = maxConeDrop * (0.35f + 0.65f * sin(bf * PI * 0.85).toFloat())

        val sideWallY = (glassBottom + BULB_HALF_HEIGHT * (bf * 0.66f)).coerceAtMost(-0.075f)
        val moundPeakY = (sideWallY + coneSlopeDrop).coerceAtMost(-0.032f)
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
 * Generatore procedurale delle mesh 3D PBR della clessidra (basi tornite, colonnine, vetro soffiato, sabbia dinamica e granelli).
 */
private object FilamentHourglassMeshBuilder {

    private fun packTangents(normals: FloatArray, tangentsOut: FloatArray) {
        val vertexCount = normals.size / 3
        val quat = FloatArray(4)
        for (i in 0 until vertexCount) {
            var nx = normals[i * 3]
            var ny = normals[i * 3 + 1]
            var nz = normals[i * 3 + 2]
            val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            nx /= nLen
            ny /= nLen
            nz /= nLen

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
            tangentsOut[i * 4] = quat[0]
            tangentsOut[i * 4 + 1] = quat[1]
            tangentsOut[i * 4 + 2] = quat[2]
            tangentsOut[i * 4 + 3] = quat[3]
        }
    }

    private fun createBuffers(
        engine: Engine,
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: ShortArray
    ): HourglassMeshData {
        val vertexCount = positions.size / 3
        val tangents = FloatArray(vertexCount * 4)
        packTangents(normals, tangents)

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
        return HourglassMeshData(vb, ib, indices.size, Box(cx, cy, cz, hx, hy, hz))
    }

    private fun accumulateSmoothNormals(
        positions: FloatArray,
        indices: ShortArray,
        normals: FloatArray
    ) {
        normals.fill(0f)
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

    private fun weldSeamNormals(normals: FloatArray, rings: Int, radialSegments: Int) {
        val cols = radialSegments + 1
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
    }

    private fun createLatheMesh(
        engine: Engine,
        radialSegments: Int,
        profileR: FloatArray,
        profileY: FloatArray,
        profileU: FloatArray,
        profileV: FloatArray? = null
    ): HourglassMeshData {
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
        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 1. Base in legno tornito a doppio gradino 3D (usata in basso e capovolta in alto).
     * Origine sul piano di appoggio del vetro (y = 0), base principale verso -Y, collare interno verso +Y.
     */
    fun createWoodCap(engine: Engine): HourglassMeshData {
        val profileR = floatArrayOf(
            0.001f, 0.435f, 0.455f, 0.455f, 0.440f, 0.365f, 0.355f, 0.345f, 0.315f, 0.001f
        )
        val profileY = floatArrayOf(
            -0.115f, -0.115f, -0.095f, -0.025f, -0.008f, -0.004f, 0.022f, 0.032f, 0.026f, 0.018f
        )
        val profileU = floatArrayOf(
            0.0f, 0.85f, 1.0f, 1.0f, 0.92f, 0.80f, 0.88f, 0.82f, 0.68f, 0.0f
        )
        return createLatheMesh(engine, 56, profileR, profileY, profileU)
    }

    /**
     * 2. Colonnina laterale tornita 3D con i 3 anelli decorativi (alto, centro, basso) come la clessidra originale.
     */
    fun createTurnedPillar(engine: Engine): HourglassMeshData {
        val h = HourglassGeometryProfile.BULB_HALF_HEIGHT + 0.045f
        val rShaft = 0.021f
        val rRing = 0.033f
        val yRingTop = HourglassGeometryProfile.BULB_HALF_HEIGHT - 0.06f
        val yRingBot = -yRingTop

        val profileY = floatArrayOf(
            -h,
            yRingBot - 0.030f, yRingBot - 0.012f, yRingBot, yRingBot + 0.012f, yRingBot + 0.030f,
            -0.032f, -0.014f, 0.0f, 0.014f, 0.032f,
            yRingTop - 0.030f, yRingTop - 0.012f, yRingTop, yRingTop + 0.012f, yRingTop + 0.030f,
            h
        )
        val profileR = floatArrayOf(
            rShaft,
            rShaft, rRing * 0.92f, rRing, rRing * 0.92f, rShaft,
            rShaft, rRing * 0.94f, rRing * 1.05f, rRing * 0.94f, rShaft,
            rShaft, rRing * 0.92f, rRing, rRing * 0.92f, rShaft,
            rShaft
        )
        val profileU = FloatArray(profileR.size) { idx ->
            if (profileR[idx] > rShaft * 1.15f) 0.96f else 0.45f
        }
        return createLatheMesh(engine, 24, profileR, profileY, profileU)
    }

    /**
     * 3. Doppia ampolla in cristallo soffiato 3D.
     * Salva in UV0 le componenti analitiche (nr, ny) della normale esterna per il Fresnel esatto nello shader.
     */
    fun createBlownGlassBulbs(engine: Engine): HourglassMeshData {
        val halfRings = 28
        val totalRings = halfRings * 2 + 1
        val profileR = FloatArray(totalRings)
        val profileY = FloatArray(totalRings)
        val profileNr = FloatArray(totalRings)
        val profileNy = FloatArray(totalRings)

        val h = HourglassGeometryProfile.BULB_HALF_HEIGHT + 0.012f
        for (i in 0 until totalRings) {
            val frac = (i.toFloat() / (totalRings - 1)) * 2f - 1f // -1 (fondo) -> +1 (cima)
            val y = frac * h
            profileY[i] = y
            profileR[i] = HourglassGeometryProfile.outerBulbRadius(abs(y))
        }

        // Calcola la normale esterna (nr, ny) dal gradiente del profilo (dr/dy)
        for (i in 0 until totalRings) {
            val iPrev = (i - 1).coerceAtLeast(0)
            val iNext = (i + 1).coerceAtMost(totalRings - 1)
            val dr = profileR[iNext] - profileR[iPrev]
            val dy = (profileY[iNext] - profileY[iPrev]).coerceAtLeast(1e-4f)
            // Tangente profilo = (dr, dy) -> normale esterna (+r) = (dy, -dr)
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
     * 4. Crea il buffer pre-allocato per un volume di sabbia 3D (superiore o inferiore).
     * Topologia chiusa: wallRings anelli lungo la parete del vetro + capRings anelli concentrici per imbuto/cono.
     */
    fun createDynamicSandMesh(engine: Engine, isUpper: Boolean): DynamicSandMesh {
        val radialSegments = 36
        val wallRings = 12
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

        val box = Box(0f, if (isUpper) 0.31f else -0.31f, 0f, 0.36f, 0.32f, 0.36f)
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
        val h = HourglassGeometryProfile.BULB_HALF_HEIGHT
        val yMin = 0.014f
        val sandTopY = (h * (0.10f + 0.85f * f)).coerceIn(yMin + 0.025f, h - 0.012f)

        val emptyingCurve = sin(f * PI).toFloat()
        val funnelDepth = if (isFlowing) {
            (0.115f * emptyingCurve + 0.032f * (1f - f)).coerceAtMost(sandTopY - yMin - 0.008f).coerceAtLeast(0.014f)
        } else {
            (0.036f * (1f - f) * f).coerceAtLeast(0.008f)
        }

        val cols = mesh.radialSegments + 1
        val positions = mesh.positions
        val totalRings = mesh.wallRings + mesh.capRings

        // 1. Anelli lungo la parete interna del vetro (dal collo yMin fino al bordo superiore sandTopY)
        for (r in 0 until mesh.wallRings) {
            val t = r.toFloat() / (mesh.wallRings - 1)
            val y = yMin + (sandTopY - yMin) * t
            val rad = HourglassGeometryProfile.innerSandRadius(y)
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
            val rad = (topRimRadius * capFrac).coerceAtLeast(0.0005f)
            // Profilo concavo morbido: scende verso il centro come un imbuto reale di sabbia
            val dip = (1f - capFrac * capFrac).pow(1.35f) * funnelDepth
            val y = sandTopY - dip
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
     * Aggiorna in-place (zero allocazioni) i vertici del cumulo conico inferiore (~30°).
     */
    fun updateLowerSandGeometry(
        engine: Engine,
        mesh: DynamicSandMesh,
        bottomFraction: Float
    ) {
        val bf = bottomFraction.coerceIn(0.005f, 1f)
        val glassBottom = -HourglassGeometryProfile.BULB_HALF_HEIGHT + 0.008f
        val (sideWallY, moundPeakY) = HourglassGeometryProfile.computeLowerSandHeights(bf)

        val cols = mesh.radialSegments + 1
        val positions = mesh.positions
        val totalRings = mesh.wallRings + mesh.capRings

        // 1. Parete del cumulo aderente al vetro inferiore dal fondo fino a sideWallY
        for (r in 0 until mesh.wallRings) {
            val t = r.toFloat() / (mesh.wallRings - 1)
            val y = glassBottom + (sideWallY - glassBottom) * t
            val rad = if (r == 0) {
                (HourglassGeometryProfile.innerSandRadius(abs(y)) * 0.96f).coerceAtLeast(0.01f)
            } else {
                HourglassGeometryProfile.innerSandRadius(abs(y))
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
            val rad = (rimR * capFrac).coerceAtLeast(0.0005f)
            val y = HourglassGeometryProfile.coneSurfaceYAt(rad, sideWallY, moundPeakY)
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
) {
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
    private val woodMaterial: Material
    private val sandMaterial: Material
    private val glassMaterial: Material

    private val woodCapInstance: MaterialInstance
    private val woodPillarInstance: MaterialInstance
    private val sandBodyInstance: MaterialInstance
    private val sandBrightGrainInstance: MaterialInstance
    private val glassInstance: MaterialInstance

    // Mesh statiche e dinamiche
    private val staticMeshes = mutableListOf<HourglassMeshData>()
    private val upperSandMesh: DynamicSandMesh
    private val lowerSandMesh: DynamicSandMesh

    // Entità della scena
    @Entity private val rootEntity: Int
    @Entity private val topCapEntity: Int
    @Entity private val bottomCapEntity: Int
    @Entity private val leftPillarEntity: Int
    @Entity private val rightPillarEntity: Int
    @Entity private val upperSandEntity: Int
    @Entity private val lowerSandEntity: Int
    @Entity private val glassEntity: Int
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
    private val camPosY = 0.24f
    private val camPosZ = 3.05f

    init {
        val packages = FilamentHourglassMaterialCache.getOrCompilePackages()
        engine = Engine.Builder()
            .backend(Engine.Backend.OPENGL)
            .build()

        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()

        val em = EntityManager.get()
        cameraEntity = em.create()
        camera = engine.createCamera(cameraEntity)
        camera.setExposure(1.0f)

        view.scene = scene
        view.camera = camera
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

        // Compila/carica i 3 materiali PBR dai pacchetti binari in cache
        woodMaterial = createMaterial(packages.wood)
        sandMaterial = createMaterial(packages.sand)
        glassMaterial = createMaterial(packages.glass)

        woodCapInstance = woodMaterial.createInstance()
        woodPillarInstance = woodMaterial.createInstance()
        sandBodyInstance = sandMaterial.createInstance()
        sandBrightGrainInstance = sandMaterial.createInstance()
        glassInstance = glassMaterial.createInstance()

        woodCapInstance.setParameter("isPillar", 0.0f)
        woodPillarInstance.setParameter("isPillar", 1.0f)
        sandBodyInstance.setParameter("sparkleBoost", 0.0f)
        sandBrightGrainInstance.setParameter("sparkleBoost", 1.0f)
        glassInstance.setParameter("camPos", camPosX, camPosY, camPosZ)

        // Costruisce le mesh 3D procedurali
        val woodCapMesh = FilamentHourglassMeshBuilder.createWoodCap(engine).also { staticMeshes.add(it) }
        val pillarMesh = FilamentHourglassMeshBuilder.createTurnedPillar(engine).also { staticMeshes.add(it) }
        val glassMesh = FilamentHourglassMeshBuilder.createBlownGlassBulbs(engine).also { staticMeshes.add(it) }
        val grainMesh = FilamentHourglassMeshBuilder.createSandGrain(engine).also { staticMeshes.add(it) }

        upperSandMesh = FilamentHourglassMeshBuilder.createDynamicSandMesh(engine, isUpper = true)
        lowerSandMesh = FilamentHourglassMeshBuilder.createDynamicSandMesh(engine, isUpper = false)

        // Nodo radice per ruotare l'intera clessidra in modo rigido (gesto manuale + capovolgimento 180°)
        val tm = engine.transformManager
        rootEntity = em.create()
        tm.create(rootEntity)
        val rootInstance = tm.getInstance(rootEntity)

        // Crea le entità figlie con ordine di priorità corretto (opachi -> granelli sparpagliati -> vetro trasparente)
        topCapEntity = buildRenderable(woodCapMesh, woodCapInstance, castShadows = true, receiveShadows = true, priority = 3, parent = rootInstance)
        bottomCapEntity = buildRenderable(woodCapMesh, woodCapInstance, castShadows = true, receiveShadows = true, priority = 3, parent = rootInstance)
        leftPillarEntity = buildRenderable(pillarMesh, woodPillarInstance, castShadows = true, receiveShadows = true, priority = 3, parent = rootInstance)
        rightPillarEntity = buildRenderable(pillarMesh, woodPillarInstance, castShadows = true, receiveShadows = true, priority = 3, parent = rootInstance)
        upperSandEntity = buildDynamicRenderable(upperSandMesh, sandBodyInstance, parent = rootInstance)
        lowerSandEntity = buildDynamicRenderable(lowerSandMesh, sandBodyInstance, parent = rootInstance)
        glassEntity = buildRenderable(glassMesh, glassInstance, castShadows = false, receiveShadows = false, priority = 6, parent = rootInstance)

        for (i in 0 until GRAIN_COUNT) {
            val isBright = ((i * 89 + 11) % 100) / 100f >= 0.72f
            grainEntities[i] = buildRenderable(
                grainMesh,
                if (isBright) sandBrightGrainInstance else sandBodyInstance,
                castShadows = false,
                receiveShadows = false,
                priority = 5,
                parent = rootInstance
            )
            scene.addEntity(grainEntities[i])
        }

        scene.addEntity(topCapEntity)
        scene.addEntity(bottomCapEntity)
        scene.addEntity(leftPillarEntity)
        scene.addEntity(rightPillarEntity)
        scene.addEntity(upperSandEntity)
        scene.addEntity(lowerSandEntity)
        scene.addEntity(glassEntity)

        // Trasformazioni locali fisse dei componenti rigidi rispetto a rootEntity
        val h = HourglassGeometryProfile.BULB_HALF_HEIGHT
        tm.openLocalTransformTransaction()
        try {
            // Base inferiore a y = -h
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, 0f, -h, 0f)
            setEntityTransform(bottomCapEntity, tempMatrix)

            // Base superiore a y = +h, capovolta di 180° attorno all'asse X
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, 0f, h, 0f)
            Matrix.rotateM(tempMatrix, 0, 180f, 1f, 0f, 0f)
            setEntityTransform(topCapEntity, tempMatrix)

            // Colonnina sinistra e destra
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, -HourglassGeometryProfile.PILLAR_X, 0f, 0f)
            setEntityTransform(leftPillarEntity, tempMatrix)

            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, HourglassGeometryProfile.PILLAR_X, 0f, 0f)
            setEntityTransform(rightPillarEntity, tempMatrix)

            // Vetro centrato sull'origine
            Matrix.setIdentityM(tempMatrix, 0)
            setEntityTransform(glassEntity, tempMatrix)
        } finally {
            tm.commitLocalTransformTransaction()
        }

        // Illuminazione da studio morbida per far risaltare legno tornito, sabbia calda e riflessi cristallo
        keyLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.94f, 0.84f)
            .intensity(2.05f)
            .direction(0.54f, -0.52f, -0.66f)
            .castShadows(true)
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        rimLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.84f, 0.90f, 1.0f)
            .intensity(1.15f)
            .direction(-0.62f, -0.24f, -0.75f)
            .castShadows(false)
            .build(engine, rimLightEntity)
        scene.addEntity(rimLightEntity)

        warmFillLightEntity = em.create()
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
            .also { scene.indirectLight = it }

        // Collega UiHelper al TextureView in modalità trasparente (isOpaque = false PRIMA di attachTo!)
        displayHelper = DisplayHelper(context)
        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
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
        mesh: HourglassMeshData,
        materialInstance: MaterialInstance,
        castShadows: Boolean,
        receiveShadows: Boolean,
        priority: Int,
        parent: Int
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
        val inst = tm.getInstance(entity).let { if (it != 0) it else tm.create(entity) }
        tm.setParent(inst, parent)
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
            .receiveShadows(true)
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
        // Inquadratura macro leggermente dall'alto per mostrare la profondità 3D delle basi tornite, dell'imbuto e del cono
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
        // Leggero rientro prospettico durante il capovolgimento a 180° per garantire ZERO ritagli agli angoli
        val flipScale = 1f - 0.19f * flipSin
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
        val maxBulbHalfSpan = HourglassGeometryProfile.innerSandRadius(HourglassGeometryProfile.BULB_HALF_HEIGHT * 0.62f)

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
            val maxFanSpread = maxBulbHalfSpan * 0.56f
            val airSwayAmp = 0.028f
            val neckSpread = 0.020f
            val slideSpan = maxBulbHalfSpan * 0.36f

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
                    val gy: Float
                    val gz: Float
                    val scaleFactor: Float

                    if (p <= 1f) {
                        gx = landingX
                        gy = streamStartY + fallCurve * (landingSurfaceY - streamStartY)
                        gz = landingZ
                        scaleFactor = 1f
                    } else {
                        val slideProgress = ((p - 1f) / 0.35f).coerceIn(0f, 1f)
                        val slideDir = if (fanDir >= 0f) 1f else -1f
                        gx = landingX + slideDir * slideSpan * slideProgress
                        gz = landingZ + zFactor * slideSpan * 0.45f * slideProgress
                        val slideR = sqrt(gx * gx + gz * gz)
                        gy = HourglassGeometryProfile.coneSurfaceYAt(slideR, sideWallY, moundPeakY) + radiusWorld * 0.5f
                        scaleFactor = (1f - slideProgress).coerceAtLeast(0f)
                    }

                    val rScaled = radiusWorld * scaleFactor
                    if (rScaled > 0.0005f) {
                        // Clampa all'interno dell'ampolla di vetro per sicurezza
                        val maxRAtY = HourglassGeometryProfile.innerSandRadius(abs(gy)) * 0.94f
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

        // 5. Aggiorna i parametri PBR dei materiali (spazio lineare)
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

        val wR = srgbToLinear(state.woodColor.red)
        val wG = srgbToLinear(state.woodColor.green)
        val wB = srgbToLinear(state.woodColor.blue)
        woodCapInstance.setParameter("woodColor", wR, wG, wB)
        woodPillarInstance.setParameter("woodColor", wR, wG, wB)

        val glassCol = if (state.isOvertime) state.overtimeColor else state.glassAccentColor
        glassInstance.setParameter(
            "glassTint",
            srgbToLinear(glassCol.red),
            srgbToLinear(glassCol.green),
            srgbToLinear(glassCol.blue)
        )
        val invRad = -Math.toRadians(totalRotZDeg.toDouble())
        glassInstance.setParameter("invRotCS", cos(invRad).toFloat(), sin(invRad).toFloat())
        glassInstance.setParameter("overtimeMix", if (state.isOvertime) 1.0f else 0.0f)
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
            topCapEntity,
            bottomCapEntity,
            leftPillarEntity,
            rightPillarEntity,
            upperSandEntity,
            lowerSandEntity,
            glassEntity,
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

        engine.destroyMaterialInstance(woodCapInstance)
        engine.destroyMaterialInstance(woodPillarInstance)
        engine.destroyMaterialInstance(sandBodyInstance)
        engine.destroyMaterialInstance(sandBrightGrainInstance)
        engine.destroyMaterialInstance(glassInstance)

        engine.destroyMaterial(woodMaterial)
        engine.destroyMaterial(sandMaterial)
        engine.destroyMaterial(glassMaterial)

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
