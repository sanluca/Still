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
 * Snapshot di stato passato da Compose alla scena 3D Google Filament del timer Essenziale.
 */
internal data class FilamentEssentialRenderState(
    val progress: Float,
    val isRunning: Boolean,
    val isInitialState: Boolean,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val isInfiniteMode: Boolean,
    val timeSec: Float,
    val tiltX: Float,
    val tiltY: Float,
    val trackColor: Color,
    val accentColor: Color
)

/**
 * Cache process-wide dei pacchetti binari .filamat del timer Essenziale compilati una sola volta.
 */
internal object FilamentEssentialMaterialCache {

    internal class CompiledPackages(
        val track: ByteArray,
        val arc: ByteArray,
        val bead: ByteArray
    )

    @Volatile
    private var cachedPackages: CompiledPackages? = null

    fun getOrCompilePackages(): CompiledPackages {
        cachedPackages?.let { return it }
        return FilamentCandleMaterialCache.withMaterialBuilder {
            cachedPackages?.let { return@withMaterialBuilder it }
            CompiledPackages(
                track = buildTrackMaterialPackage(),
                arc = buildArcMaterialPackage(),
                bead = buildBeadMaterialPackage()
            ).also { cachedPackages = it }
        }
    }

    private fun extractBytes(pkg: MaterialPackage, label: String): ByteArray {
        check(pkg.isValid) { "Impossibile compilare il materiale Filament del timer essenziale: $label" }
        val buf = pkg.buffer
        val out = ByteArray(buf.remaining())
        buf.get(out)
        return out
    }

    private fun buildTrackMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_essential_track_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "trackColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "accentColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "isTick")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();

                    // Spazzolatura circolare micrometrica stile metallo satinato / ceramica tornita
                    float brushed = 0.5 + 0.5 * sin(uv.x * 380.0) * 0.35 + 0.5 * cos(uv.y * 90.0) * 0.25;
                    float3 satinBase = mix(materialParams.trackColor * 0.52, materialParams.trackColor * 0.92, brushed);
                    float3 finalAlbedo = mix(satinBase, mix(satinBase, materialParams.accentColor, 0.35), materialParams.isTick);

                    material.baseColor = float4(finalAlbedo, 1.0);
                    material.metallic = mix(0.46, 0.72, materialParams.isTick);
                    material.roughness = mix(0.32 + 0.08 * brushed, 0.22, materialParams.isTick);
                    material.reflectance = 0.62;
                    material.clearCoat = 0.38;
                    material.clearCoatRoughness = 0.14;
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "track")
    }

    private fun buildArcMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_essential_arc_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "accentColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "glowIntensity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "pulse")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0(); // uv.x = avanzamento lungo l'arco (0 = 12:00, 1 = punta attiva)

                    float headGrad = smoothstep(0.0, 1.0, uv.x);
                    float3 brightHead = mix(materialParams.accentColor, float3(1.0, 0.97, 0.90), 0.32);
                    float3 albedo = mix(materialParams.accentColor * 0.78, brightHead, headGrad * 0.65);

                    material.baseColor = float4(albedo, 1.0);
                    material.metallic = 0.38;
                    material.roughness = 0.18;
                    material.reflectance = 0.72;
                    material.clearCoat = 0.78;
                    material.clearCoatRoughness = 0.08;

                    // Bagliore delicato e pulito che si intensifica verso la punta attiva dell'arco
                    float emitStrength = materialParams.glowIntensity * (0.28 + 0.52 * headGrad) * materialParams.pulse;
                    material.emissive = float4(brightHead * emitStrength, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "arc")
    }

    private fun buildBeadMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_essential_bead_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "accentColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "glowIntensity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 pearl = mix(materialParams.accentColor, float3(1.0, 0.98, 0.94), 0.55);
                    material.baseColor = float4(pearl, 1.0);
                    material.metallic = 0.20;
                    material.roughness = 0.10;
                    material.reflectance = 0.85;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.04;
                    material.emissive = float4(pearl * materialParams.glowIntensity * 1.15, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "bead")
    }
}

private class EssentialMeshData(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: Box
)

private class DynamicArcMesh(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: Box,
    val pathRings: Int,
    val tubeSegments: Int,
    val positions: FloatArray,
    val normals: FloatArray,
    val tangents: FloatArray,
    val posByteBuffer: ByteBuffer,
    val tanByteBuffer: ByteBuffer
)

/**
 * Generatore procedurale delle mesh 3D PBR per il timer Essenziale.
 */
private object FilamentEssentialMeshBuilder {
    const val RING_RADIUS = 0.78f
    const val TRACK_TUBE_RADIUS = 0.029f
    const val ARC_TUBE_RADIUS = 0.025f
    const val ARC_Z_OFFSET = 0.017f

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
    ): EssentialMeshData {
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
        return EssentialMeshData(vb, ib, indices.size, Box(cx, cy, cz, hx, hy, hz))
    }

    /**
     * 1. Anello 3D tornito di base (binario minimalista leggermente schiacciato per riflessi puliti).
     */
    fun createTrackRing(engine: Engine): EssentialMeshData {
        val majorSegs = 96
        val minorSegs = 20
        val cols = minorSegs + 1
        val rings = majorSegs + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        val rx = TRACK_TUBE_RADIUS * 1.20f
        val rz = TRACK_TUBE_RADIUS * 0.88f

        for (i in 0 until rings) {
            val phi = (i.toFloat() / majorSegs) * (2.0 * PI).toFloat()
            val sinP = sin(phi)
            val cosP = cos(phi)
            val cx = RING_RADIUS * sinP
            val cy = RING_RADIUS * cosP

            for (j in 0 until cols) {
                val theta = (j.toFloat() / minorSegs) * (2.0 * PI).toFloat()
                val cosT = cos(theta)
                val sinT = sin(theta)

                val vIdx = i * cols + j
                positions[vIdx * 3] = cx + rx * cosT * sinP
                positions[vIdx * 3 + 1] = cy + rx * cosT * cosP
                positions[vIdx * 3 + 2] = rz * sinT

                // Normale analitica esterna dell'ellisse di sezione
                val nr = cosT / rx
                val nz = sinT / rz
                val nLen = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-5f)
                normals[vIdx * 3] = (nr / nLen) * sinP
                normals[vIdx * 3 + 1] = (nr / nLen) * cosP
                normals[vIdx * 3 + 2] = nz / nLen

                uvs[vIdx * 2] = i.toFloat() / majorSegs
                uvs[vIdx * 2 + 1] = j.toFloat() / minorSegs
            }
        }

        val indices = ShortArray(majorSegs * minorSegs * 6)
        var ptr = 0
        for (i in 0 until majorSegs) {
            for (j in 0 until minorSegs) {
                val a = i * cols + j
                val b = a + 1
                val d = (i + 1) * cols + j
                val e = d + 1

                // Winding CCW esterno: (a, b, d) e (b, e, d) -> dP/dTheta x dP/dPhi = +N
                indices[ptr++] = a.toShort()
                indices[ptr++] = b.toShort()
                indices[ptr++] = d.toShort()

                indices[ptr++] = b.toShort()
                indices[ptr++] = e.toShort()
                indices[ptr++] = d.toShort()
            }
        }

        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 2. Arco di progresso 3D dinamico (aggiornato in-place senza allocazioni) con estremità semisferiche arrotondate.
     */
    fun createDynamicProgressArc(engine: Engine): DynamicArcMesh {
        val bodySteps = 72
        val capSteps = 2 // 2 anelli di chiusura semisferica per ciascuna estremità
        val pathRings = bodySteps + 1 + capSteps * 2
        val tubeSegments = 16
        val cols = tubeSegments + 1
        val vertexCount = pathRings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val tangents = FloatArray(vertexCount * 4)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until pathRings) {
            val u = ((r - capSteps).toFloat() / bodySteps).coerceIn(0f, 1f)
            for (c in 0 until cols) {
                val vIdx = r * cols + c
                uvs[vIdx * 2] = u
                uvs[vIdx * 2 + 1] = c.toFloat() / tubeSegments
            }
        }

        val indices = ShortArray((pathRings - 1) * tubeSegments * 6)
        var ptr = 0
        for (r in 0 until pathRings - 1) {
            for (c in 0 until tubeSegments) {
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

        val mesh = DynamicArcMesh(
            vertexBuffer = vb,
            indexBuffer = ib,
            indexCount = indices.size,
            boundingBox = Box(0f, 0f, ARC_Z_OFFSET, RING_RADIUS + 0.06f, RING_RADIUS + 0.06f, 0.08f),
            pathRings = pathRings,
            tubeSegments = tubeSegments,
            positions = positions,
            normals = normals,
            tangents = tangents,
            posByteBuffer = posByteBuffer,
            tanByteBuffer = tanByteBuffer
        )
        updateProgressArcGeometry(engine, mesh, 1.0f)
        return mesh
    }

    /**
     * Aggiorna in-place la geometria 3D dell'arco di progresso da ore 12 in senso orario.
     */
    fun updateProgressArcGeometry(engine: Engine, mesh: DynamicArcMesh, progress: Float) {
        val p = progress.coerceIn(0.002f, 1.0f)
        val isFullCircle = p >= 0.998f
        val sweepRad = (2.0 * PI).toFloat() * p
        val capSteps = 2
        val bodySteps = mesh.pathRings - 1 - capSteps * 2
        val cols = mesh.tubeSegments + 1
        val rTube = ARC_TUBE_RADIUS

        for (r in 0 until mesh.pathRings) {
            val phi: Float
            val radScale: Float
            val capTangentBias: Float

            if (isFullCircle) {
                val frac = r.toFloat() / (mesh.pathRings - 1)
                phi = frac * (2.0 * PI).toFloat()
                radScale = 1f
                capTangentBias = 0f
            } else {
                when (r) {
                    0 -> {
                        phi = 0f
                        radScale = 0.02f
                        capTangentBias = -1.0f
                    }
                    1 -> {
                        phi = 0f
                        radScale = 0.72f
                        capTangentBias = -0.68f
                    }
                    mesh.pathRings - 2 -> {
                        phi = sweepRad
                        radScale = 0.72f
                        capTangentBias = 0.68f
                    }
                    mesh.pathRings - 1 -> {
                        phi = sweepRad
                        radScale = 0.02f
                        capTangentBias = 1.0f
                    }
                    else -> {
                        val bodyIdx = r - capSteps
                        phi = (bodyIdx.toFloat() / bodySteps) * sweepRad
                        radScale = 1f
                        capTangentBias = 0f
                    }
                }
            }

            val sinP = sin(phi)
            val cosP = cos(phi)
            // Tangente lungo la circonferenza in senso orario: (cosP, -sinP, 0)
            val tanX = cosP
            val tanY = -sinP

            val cx = RING_RADIUS * sinP + tanX * (capTangentBias * rTube)
            val cy = RING_RADIUS * cosP + tanY * (capTangentBias * rTube)
            val cz = ARC_Z_OFFSET
            val localR = rTube * radScale

            for (c in 0 until cols) {
                val theta = (c.toFloat() / mesh.tubeSegments) * (2.0 * PI).toFloat()
                val cosT = cos(theta)
                val sinT = sin(theta)

                val vIdx = r * cols + c
                mesh.positions[vIdx * 3] = cx + localR * cosT * sinP
                mesh.positions[vIdx * 3 + 1] = cy + localR * cosT * cosP
                mesh.positions[vIdx * 3 + 2] = cz + localR * sinT

                // Normale esterna analitica liscia anche sulle calotte semisferiche
                var nx = radScale * cosT * sinP + capTangentBias * tanX
                var ny = radScale * cosT * cosP + capTangentBias * tanY
                var nz = radScale * sinT
                val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                nx /= nLen
                ny /= nLen
                nz /= nLen

                mesh.normals[vIdx * 3] = nx
                mesh.normals[vIdx * 3 + 1] = ny
                mesh.normals[vIdx * 3 + 2] = nz
            }
        }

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
     * 3. Sfera 3D liscia (per la perla luminosa in testa all'arco e le micro-tacche cardinali).
     */
    fun createSphere(engine: Engine, radius: Float, latSegs: Int = 14, lonSegs: Int = 20): EssentialMeshData {
        val cols = lonSegs + 1
        val rings = latSegs + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            // phi da -pi/2 (polo sud) a +pi/2 (polo nord) per winding coerente
            val v = r.toFloat() / latSegs
            val lat = (v - 0.5f) * PI.toFloat()
            val cosLat = cos(lat)
            val sinLat = sin(lat)
            for (c in 0 until cols) {
                val u = c.toFloat() / lonSegs
                val lon = u * (2.0 * PI).toFloat()
                val nx = cosLat * cos(lon)
                val nz = cosLat * sin(lon)

                val vIdx = r * cols + c
                positions[vIdx * 3] = radius * nx
                positions[vIdx * 3 + 1] = radius * sinLat
                positions[vIdx * 3 + 2] = radius * nz
                normals[vIdx * 3] = nx
                normals[vIdx * 3 + 1] = sinLat
                normals[vIdx * 3 + 2] = nz
                uvs[vIdx * 2] = u
                uvs[vIdx * 2 + 1] = v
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
        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 4. Micro-tacca cardinale minimalista (capsula sottile orientata radialmente lungo +Y).
     */
    fun createCardinalTick(engine: Engine): EssentialMeshData {
        val hw = 0.0085f
        val hh = 0.022f
        val hd = 0.010f
        // Sfera stirata in capsula per riflessi morbidi senza spigoli vivi
        val base = createSphereRaw()
        val count = base.positions.size / 3
        val pos = FloatArray(base.positions.size)
        val norm = FloatArray(base.normals.size)
        for (i in 0 until count) {
            val sx = base.positions[i * 3] * hw
            val sy = base.positions[i * 3 + 1] * hh
            val sz = base.positions[i * 3 + 2] * hd
            pos[i * 3] = sx
            pos[i * 3 + 1] = sy
            pos[i * 3 + 2] = sz

            val nx = base.normals[i * 3] / hw
            val ny = base.normals[i * 3 + 1] / hh
            val nz = base.normals[i * 3 + 2] / hd
            val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            norm[i * 3] = nx / nLen
            norm[i * 3 + 1] = ny / nLen
            norm[i * 3 + 2] = nz / nLen
        }
        return createBuffers(engine, pos, norm, base.uvs, base.indices)
    }

    private class RawMesh(
        val positions: FloatArray,
        val normals: FloatArray,
        val uvs: FloatArray,
        val indices: ShortArray
    )

    private fun createSphereRaw(): RawMesh {
        val latSegs = 10
        val lonSegs = 14
        val cols = lonSegs + 1
        val rings = latSegs + 1
        val vertexCount = rings * cols
        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        for (r in 0 until rings) {
            val v = r.toFloat() / latSegs
            val lat = (v - 0.5f) * PI.toFloat()
            val cosLat = cos(lat)
            val sinLat = sin(lat)
            for (c in 0 until cols) {
                val u = c.toFloat() / lonSegs
                val lon = u * (2.0 * PI).toFloat()
                val nx = cosLat * cos(lon)
                val ny = sinLat
                val nz = cosLat * sin(lon)
                val vIdx = r * cols + c
                positions[vIdx * 3] = nx
                positions[vIdx * 3 + 1] = ny
                positions[vIdx * 3 + 2] = nz
                normals[vIdx * 3] = nx
                normals[vIdx * 3 + 1] = ny
                normals[vIdx * 3 + 2] = nz
                uvs[vIdx * 2] = u
                uvs[vIdx * 2 + 1] = v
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
        return RawMesh(positions, normals, uvs, indices)
    }
}

/**
 * Controller completo della scena 3D Google Filament per il timer Essenziale.
 * Deve essere creato, aggiornato e distrutto esclusivamente sul Main Thread.
 */
internal class FilamentEssentialController(
    context: Context,
    private val textureView: TextureView
) {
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

    private val trackMaterial: Material
    private val arcMaterial: Material
    private val beadMaterial: Material

    private val trackInstance: MaterialInstance
    private val tickInstance: MaterialInstance
    private val arcInstance: MaterialInstance
    private val beadInstance: MaterialInstance

    private val staticMeshes = mutableListOf<EssentialMeshData>()
    private val progressArcMesh: DynamicArcMesh

    @Entity private val rootEntity: Int
    @Entity private val trackEntity: Int
    @Entity private val progressArcEntity: Int
    @Entity private val headBeadEntity: Int
    private val cardinalTickEntities = IntArray(4)

    @Entity private val keyLightEntity: Int
    @Entity private val rimLightEntity: Int
    @Entity private val beadPointLightEntity: Int

    private val tempMatrix = FloatArray(16)
    private var lastArcProgress = -1f
    private var lastViewportWidth = 0
    private var lastViewportHeight = 0
    private var latestState: FilamentEssentialRenderState? = null
    private var isDestroyed = false

    init {
        val packages = FilamentEssentialMaterialCache.getOrCompilePackages()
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

        trackMaterial = createMaterial(packages.track)
        arcMaterial = createMaterial(packages.arc)
        beadMaterial = createMaterial(packages.bead)

        trackInstance = trackMaterial.createInstance()
        tickInstance = trackMaterial.createInstance()
        arcInstance = arcMaterial.createInstance()
        beadInstance = beadMaterial.createInstance()

        trackInstance.setParameter("isTick", 0.0f)
        tickInstance.setParameter("isTick", 1.0f)

        val trackMesh = FilamentEssentialMeshBuilder.createTrackRing(engine).also { staticMeshes.add(it) }
        val beadMesh = FilamentEssentialMeshBuilder.createSphere(engine, radius = 0.036f).also { staticMeshes.add(it) }
        val tickMesh = FilamentEssentialMeshBuilder.createCardinalTick(engine).also { staticMeshes.add(it) }
        progressArcMesh = FilamentEssentialMeshBuilder.createDynamicProgressArc(engine)

        val tm = engine.transformManager
        rootEntity = em.create()
        tm.create(rootEntity)
        val rootInstance = tm.getInstance(rootEntity)

        trackEntity = buildRenderable(trackMesh, trackInstance, receiveShadows = true, priority = 3, parent = rootInstance)
        progressArcEntity = buildDynamicArcRenderable(progressArcMesh, arcInstance, parent = rootInstance)
        headBeadEntity = buildRenderable(beadMesh, beadInstance, receiveShadows = false, priority = 5, parent = rootInstance)

        val tickAnglesDeg = floatArrayOf(0f, -90f, 180f, 90f)
        val tickRadius = FilamentEssentialMeshBuilder.RING_RADIUS + 0.062f
        tm.openLocalTransformTransaction()
        try {
            Matrix.setIdentityM(tempMatrix, 0)
            setEntityTransform(trackEntity, tempMatrix)
            setEntityTransform(progressArcEntity, tempMatrix)

            for (i in cardinalTickEntities.indices) {
                cardinalTickEntities[i] = buildRenderable(
                    tickMesh,
                    tickInstance,
                    receiveShadows = true,
                    priority = 3,
                    parent = rootInstance
                )
                scene.addEntity(cardinalTickEntities[i])
                Matrix.setIdentityM(tempMatrix, 0)
                Matrix.rotateM(tempMatrix, 0, tickAnglesDeg[i], 0f, 0f, 1f)
                Matrix.translateM(tempMatrix, 0, 0f, tickRadius, 0.004f)
                setEntityTransform(cardinalTickEntities[i], tempMatrix)
            }
        } finally {
            tm.commitLocalTransformTransaction()
        }

        scene.addEntity(trackEntity)
        scene.addEntity(progressArcEntity)
        scene.addEntity(headBeadEntity)

        // Illuminazione da studio morbida + luce puntuale che scorre con la perla sull'anello 3D
        keyLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.96f, 0.90f)
            .intensity(1.95f)
            .direction(0.42f, -0.54f, -0.73f)
            .castShadows(false)
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        rimLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.84f, 0.90f, 1.0f)
            .intensity(1.20f)
            .direction(-0.56f, 0.40f, -0.72f)
            .castShadows(false)
            .build(engine, rimLightEntity)
        scene.addEntity(rimLightEntity)

        beadPointLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.92f, 0.78f)
            .intensity(1.8f)
            .falloff(1.4f)
            .position(0.0f, FilamentEssentialMeshBuilder.RING_RADIUS, 0.14f)
            .build(engine, beadPointLightEntity)
        scene.addEntity(beadPointLightEntity)

        val shIrradiance = floatArrayOf(
            0.44f, 0.42f, 0.40f,
            0.03f, 0.03f, 0.04f,
            0.16f, 0.16f, 0.15f,
            0.04f, 0.04f, 0.03f,
            0.01f, 0.01f, 0.01f,
            0.02f, 0.02f, 0.02f,
            0.05f, 0.05f, 0.04f,
            0.01f, 0.01f, 0.01f,
            0.03f, 0.03f, 0.02f
        )
        indirectLight = IndirectLight.Builder()
            .irradiance(3, shIrradiance)
            .intensity(0.82f)
            .build(engine)
            .also { scene.indirectLight = it }

        displayHelper = DisplayHelper(context)
        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            isOpaque = false
            renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (isDestroyed) return
                    swapChain?.let { engine.destroySwapChain(it) }
                    swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
                    textureView.display?.let { displayHelper.attach(renderer, it) }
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
        mesh: EssentialMeshData,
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
    private fun buildDynamicArcRenderable(
        mesh: DynamicArcMesh,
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
        val verticalFov = if (aspect < 1.0) (36.0 / aspect).coerceAtMost(48.0) else 36.0
        camera.setProjection(verticalFov, aspect, 0.1, 10.0, Camera.Fov.VERTICAL)
        camera.lookAt(
            0.0, 0.0, 2.90,
            0.0, 0.0, 0.0,
            0.0, 1.0, 0.0
        )
    }

    fun updateAndRender(state: FilamentEssentialRenderState, frameTimeNanos: Long) {
        if (isDestroyed) return
        latestState = state
        applyStateToScene(state)
        renderFrame(frameTimeNanos)
    }

    private fun applyStateToScene(state: FilamentEssentialRenderState) {
        val arcProgress = state.progress.coerceIn(0f, 1f)
        if (arcProgress > 0.002f && abs(arcProgress - lastArcProgress) > 0.0006f) {
            FilamentEssentialMeshBuilder.updateProgressArcGeometry(engine, progressArcMesh, arcProgress)
            lastArcProgress = arcProgress
        }

        // Micro-inclinazione 3D sobria e meditativa (respiro lento + delicata parallasse fisica)
        val breathScale = if (state.isRunning) 1.0f else 0.0f
        val yawDeg = (sin(state.timeSec * 0.45f) * 3.8f * breathScale + state.tiltX * 6.5f).coerceIn(-9.5f, 9.5f)
        val pitchDeg = (cos(state.timeSec * 0.35f) * 2.8f * breathScale + state.tiltY * 5.0f - 2.5f).coerceIn(-10.0f, 8.0f)

        // Posizione della perla luminosa 3D: in testa all'arco (o in orbita lenta 16s in modalità infinita/overtime)
        val beadAngleRad = when {
            (state.isInfiniteMode || state.isOvertime) && state.isRunning -> {
                ((state.timeSec / 16.0f) * (2.0 * PI)).toFloat()
            }
            else -> (2.0 * PI).toFloat() * arcProgress
        }
        val showBead = !state.isInitialState && (arcProgress > 0.004f || state.isInfiniteMode || state.isOvertime)
        val beadX = FilamentEssentialMeshBuilder.RING_RADIUS * sin(beadAngleRad)
        val beadY = FilamentEssentialMeshBuilder.RING_RADIUS * cos(beadAngleRad)
        val beadZ = FilamentEssentialMeshBuilder.ARC_Z_OFFSET + 0.008f

        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        try {
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.rotateM(tempMatrix, 0, pitchDeg, 1f, 0f, 0f)
            Matrix.rotateM(tempMatrix, 0, yawDeg, 0f, 1f, 0f)
            setEntityTransform(rootEntity, tempMatrix)

            Matrix.setIdentityM(tempMatrix, 0)
            if (arcProgress <= 0.002f) {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(progressArcEntity, tempMatrix)

            Matrix.setIdentityM(tempMatrix, 0)
            if (showBead) {
                val beadPulse = 1.0f + 0.08f * sin(state.timeSec * 2.2f) * breathScale
                Matrix.translateM(tempMatrix, 0, beadX, beadY, beadZ)
                Matrix.scaleM(tempMatrix, 0, beadPulse, beadPulse, beadPulse)
            } else {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(headBeadEntity, tempMatrix)
        } finally {
            tm.commitLocalTransformTransaction()
        }

        // Aggiornamento colori PBR in spazio lineare
        val trR = srgbToLinear(state.trackColor.red)
        val trG = srgbToLinear(state.trackColor.green)
        val trB = srgbToLinear(state.trackColor.blue)

        val acR = srgbToLinear(state.accentColor.red)
        val acG = srgbToLinear(state.accentColor.green)
        val acB = srgbToLinear(state.accentColor.blue)

        trackInstance.setParameter("trackColor", trR, trG, trB)
        trackInstance.setParameter("accentColor", acR, acG, acB)

        tickInstance.setParameter("trackColor", trR, trG, trB)
        tickInstance.setParameter("accentColor", acR, acG, acB)

        val glowIntensity = when {
            state.isInitialState -> 0.20f
            state.isOvertime -> 0.85f
            state.isPreparing -> 0.72f
            state.isRunning -> 0.68f
            else -> 0.36f
        }
        val pulse = if (state.isRunning) {
            0.90f + 0.14f * (0.5f + 0.5f * sin(state.timeSec * 1.8f))
        } else {
            1.0f
        }

        arcInstance.setParameter("accentColor", acR, acG, acB)
        arcInstance.setParameter("glowIntensity", glowIntensity)
        arcInstance.setParameter("pulse", pulse)

        beadInstance.setParameter("accentColor", acR, acG, acB)
        beadInstance.setParameter("glowIntensity", if (showBead) glowIntensity * pulse else 0.0f)

        val lm = engine.lightManager
        val pointInst = lm.getInstance(beadPointLightEntity)
        if (pointInst != 0) {
            lm.setPosition(pointInst, beadX, beadY, beadZ + 0.14f)
            lm.setColor(pointInst, acR, acG, acB)
            lm.setIntensity(pointInst, if (showBead) 2.2f * glowIntensity * pulse else 0.0f)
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
            trackEntity,
            progressArcEntity,
            headBeadEntity,
            rootEntity,
            keyLightEntity,
            rimLightEntity,
            beadPointLightEntity
        )
        cardinalTickEntities.forEach { entities.add(it) }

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

        engine.destroyVertexBuffer(progressArcMesh.vertexBuffer)
        engine.destroyIndexBuffer(progressArcMesh.indexBuffer)

        engine.destroyMaterialInstance(trackInstance)
        engine.destroyMaterialInstance(tickInstance)
        engine.destroyMaterialInstance(arcInstance)
        engine.destroyMaterialInstance(beadInstance)

        engine.destroyMaterial(trackMaterial)
        engine.destroyMaterial(arcMaterial)
        engine.destroyMaterial(beadMaterial)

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
