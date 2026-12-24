package com.sanluca.still

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Box as FilamentBox
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.Entity
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndirectLight
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.MathUtils
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.ToneMapper
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.filamat.MaterialPackage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

internal interface FilamentSceneController {
    fun destroy()

    /**
     * Indica se l'ultimo tentativo di rendering è stato effettivamente accettato da `Renderer.beginFrame(...)`.
     * Permette a [FilamentTextureHost] di ritentare un frame statico finale se il VSync corrente era già occupato.
     */
    fun didLastFramePresent(): Boolean = true
}

/**
 * Mostra o nasconde un renderable Filament tramite layer mask (`0x01` visibile, `0x00` nascosto),
 * evitando matrici singolari `scale(0, 0, 0)` su mesh illuminate o che proiettano ombre.
 */
internal fun setRenderableVisible(engine: Engine, @Entity entity: Int, visible: Boolean) {
    val rm = engine.renderableManager
    val instance = rm.getInstance(entity)
    if (instance != 0) {
        rm.setLayerMask(instance, 0xFF, if (visible) 0x01 else 0x00)
    }
}

/**
 * Container condiviso per una mesh statica 3D Filament e le relative risorse native.
 */
internal class FilamentStaticMesh(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: FilamentBox
)

/**
 * Guardia transazionale per il costruttore `init` dei controller Filament:
 * se una qualunque allocazione nativa o chiamata `attachTo` lancia un'eccezione a metà `init`,
 * `rollback()` distrugge in ordine inverso tutte le risorse già create e l'`Engine` C++/EGL,
 * evitando leak nativi prima di passare al fallback Canvas 2D.
 */
internal class FilamentInitGuard(val engine: Engine) {
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var cameraEntity: Int = 0
    private var hasCamera: Boolean = false
    private var colorGrading: ColorGrading? = null
    private var indirectLight: IndirectLight? = null
    private var displayHelper: DisplayHelper? = null
    private var uiHelper: UiHelper? = null
    private val materials = ArrayList<Material>(6)
    private val materialInstances = ArrayList<MaterialInstance>(10)
    private val vertexBuffers = ArrayList<VertexBuffer>(12)
    private val indexBuffers = ArrayList<IndexBuffer>(12)
    private val entities = ArrayList<Int>(48)

    fun trackRenderer(r: Renderer): Renderer = r.also { renderer = it }
    fun trackScene(s: Scene): Scene = s.also { scene = it }
    fun trackView(v: View): View = v.also { view = it }
    fun trackCamera(entity: Int) {
        cameraEntity = entity
        hasCamera = true
    }

    fun trackColorGrading(cg: ColorGrading): ColorGrading = cg.also { colorGrading = it }
    fun trackIndirectLight(ibl: IndirectLight): IndirectLight = ibl.also { indirectLight = it }
    fun trackDisplayHelper(dh: DisplayHelper): DisplayHelper = dh.also { displayHelper = it }
    fun trackUiHelper(uh: UiHelper): UiHelper = uh.also { uiHelper = it }

    fun createMaterial(bytes: ByteArray): Material =
        createFilamentMaterial(engine, bytes).also { materials.add(it) }

    fun createInstance(material: Material): MaterialInstance =
        material.createInstance().also { materialInstances.add(it) }

    fun trackMesh(mesh: FilamentStaticMesh): FilamentStaticMesh = mesh.also {
        vertexBuffers.add(it.vertexBuffer)
        indexBuffers.add(it.indexBuffer)
    }

    fun trackBuffers(vb: VertexBuffer, ib: IndexBuffer) {
        vertexBuffers.add(vb)
        indexBuffers.add(ib)
    }

    fun trackEntity(entity: Int): Int = entity.also {
        if (it != 0) entities.add(it)
    }

    fun rollback() {
        runCatching { uiHelper?.detach() }
        runCatching { displayHelper?.detach() }
        val em = EntityManager.get()
        if (entities.isNotEmpty()) {
            val arr = entities.toIntArray()
            runCatching { scene?.removeEntities(arr) }
            for (e in arr) {
                runCatching { engine.destroyEntity(e) }
                runCatching { em.destroy(e) }
            }
        }
        for (vb in vertexBuffers) runCatching { engine.destroyVertexBuffer(vb) }
        for (ib in indexBuffers) runCatching { engine.destroyIndexBuffer(ib) }
        for (mi in materialInstances) runCatching { engine.destroyMaterialInstance(mi) }
        for (mat in materials) runCatching { engine.destroyMaterial(mat) }
        indirectLight?.let { runCatching { engine.destroyIndirectLight(it) } }
        colorGrading?.let { runCatching { engine.destroyColorGrading(it) } }
        if (hasCamera) {
            runCatching { engine.destroyCameraComponent(cameraEntity) }
            runCatching { em.destroy(cameraEntity) }
        }
        view?.let { runCatching { engine.destroyView(it) } }
        scene?.let { runCatching { engine.destroyScene(it) } }
        renderer?.let { runCatching { engine.destroyRenderer(it) } }
        runCatching { engine.flushAndWait() }
        runCatching { engine.destroy() }
    }
}

/**
 * Configura `Camera`, `View` trasparente (`TRANSLUCENT` + `FXAA` + `TEMPORAL` + `Agx`) e `Renderer`
 * in modo uniforme per tutte e 4 le scene 3D di Still sopra `StillAtmosphericBackground`.
 */
internal fun configureTransparentFilamentView(
    engine: Engine,
    renderer: Renderer,
    scene: Scene,
    view: View,
    camera: Camera,
    guard: FilamentInitGuard
): ColorGrading {
    camera.setExposure(1.0f)
    view.scene = scene
    view.camera = camera
    view.blendMode = View.BlendMode.TRANSLUCENT
    view.isPostProcessingEnabled = true
    view.antiAliasing = View.AntiAliasing.FXAA
    view.dithering = View.Dithering.TEMPORAL
    view.setShadowingEnabled(true)
    view.bloomOptions = View.BloomOptions().apply { enabled = false }

    val grading = ColorGrading.Builder()
        .toneMapper(ToneMapper.Agx())
        .build(engine)
        .also {
            guard.trackColorGrading(it)
            view.colorGrading = it
        }

    scene.skybox = null
    renderer.clearOptions = Renderer.ClearOptions().apply {
        clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        clear = true
    }
    return grading
}

internal fun extractFilamatBytes(pkg: MaterialPackage, label: String): ByteArray {
    check(pkg.isValid) { "Compilazione shader Filament fallita per materiale: $label" }
    val buffer = pkg.buffer
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    buffer.rewind()
    return bytes
}

internal fun createFilamentMaterial(engine: Engine, bytes: ByteArray): Material {
    val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
    buf.put(bytes)
    buf.rewind()
    return Material.Builder()
        .payload(buf, buf.remaining())
        .build(engine)
}

private val tangentQuatScratch = object : ThreadLocal<FloatArray>() {
    override fun initialValue(): FloatArray = FloatArray(4)
}

internal fun packFilamentTangents(normals: FloatArray, tangentsOut: FloatArray) {
    val vertexCount = normals.size / 3
    val quat = tangentQuatScratch.get() ?: FloatArray(4)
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

internal fun createFilamentStaticMesh(
    engine: Engine,
    positions: FloatArray,
    normals: FloatArray,
    uvs: FloatArray,
    indices: ShortArray
): FilamentStaticMesh {
    val vertexCount = positions.size / 3
    val tangents = FloatArray(vertexCount * 4)
    packFilamentTangents(normals, tangents)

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
    return FilamentStaticMesh(vb, ib, indices.size, FilamentBox(cx, cy, cz, hx, hy, hz))
}

internal fun accumulateSmoothNormals(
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

internal fun weldSeamNormals(normals: FloatArray, rings: Int, radialSegments: Int) {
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

internal fun srgbToLinear(c: Float): Float {
    val clamped = c.coerceIn(0f, 1f)
    return if (clamped <= 0.04045f) {
        clamped / 12.92f
    } else {
        ((clamped + 0.055f) / 1.055f).pow(2.4f)
    }
}

@Immutable
internal data class AccelerometerTilt(
    val x: Float = 0f,
    val y: Float = 0f
)

/**
 * Listener condiviso per parallasse/inclinazione fisica 3D tramite accelerometro:
 * nessun permesso richiesto, attivo solo in foreground con timer in esecuzione e fuori dalle Preview.
 */
@Composable
internal fun rememberAccelerometerTilt(
    isRunning: Boolean,
    smoothing: Float = 0.12f
): AccelerometerTilt {
    val isInspectionMode = LocalInspectionMode.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var smoothedTiltX by remember { mutableFloatStateOf(0f) }
    var smoothedTiltY by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, lifecycleOwner, isRunning, isInspectionMode, smoothing) {
        if (isInspectionMode || !isRunning) {
            smoothedTiltX = 0f
            smoothedTiltY = 0f
            onDispose { }
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            var isRegistered = false

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val normX = (event.values[0] / 9.81f).coerceIn(-0.85f, 0.85f)
                    val normY = ((event.values[1] - 5.0f) / 9.81f).coerceIn(-0.85f, 0.85f)
                    smoothedTiltX += (normX - smoothedTiltX) * smoothing
                    smoothedTiltY += (normY - smoothedTiltY) * smoothing
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            fun registerIfPossible() {
                if (!isRegistered && sensorManager != null && accelSensor != null) {
                    isRegistered = sensorManager.registerListener(
                        listener,
                        accelSensor,
                        SensorManager.SENSOR_DELAY_UI
                    )
                }
            }

            fun unregisterIfNeeded() {
                if (isRegistered && sensorManager != null) {
                    sensorManager.unregisterListener(listener)
                    isRegistered = false
                }
            }

            val lifecycleObserver = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> registerIfPossible()
                    Lifecycle.Event.ON_PAUSE -> unregisterIfNeeded()
                    else -> Unit
                }
            }

            lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                registerIfPossible()
            }

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                unregisterIfNeeded()
            }
        }
    }

    return AccelerometerTilt(x = smoothedTiltX, y = smoothedTiltY)
}

/**
 * Host Compose condiviso per tutte le scene 3D Filament su `TextureView` trasparente:
 * gestisce ciclo di vita/distruzione nativa, loop GPU throttled configurabile (default ~40 fps,
 * `25_000_000L` ns), ridisegno a frame singolo negli stati statici e fallback automatico a Canvas 2D su errore.
 */
@Composable
internal fun <C : FilamentSceneController, I> FilamentTextureHost(
    currentInput: I,
    isAnimating: Boolean,
    isRenderingPaused: Boolean,
    modifier: Modifier = Modifier,
    minFrameIntervalNanos: Long = 25_000_000L,
    createController: (Context, TextureView) -> C,
    renderStaticFrame: (controller: C, input: I, frameNanos: Long) -> Unit,
    renderAnimatedFrame: (controller: C, input: I, deltaNanos: Long, frameNanos: Long) -> Unit,
    onFilamentFailed: () -> Unit
) {
    var controller by remember { mutableStateOf<C?>(null) }
    val latestInputState = rememberUpdatedState(currentInput)
    val latestRenderStatic = rememberUpdatedState(renderStaticFrame)
    val latestRenderAnimated = rememberUpdatedState(renderAnimatedFrame)

    LaunchedEffect(controller, isAnimating, minFrameIntervalNanos) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isAnimating) return@LaunchedEffect

        var lastFrameNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos < 0L) {
                    lastFrameNanos = frameNanos
                    latestRenderAnimated.value(
                        activeController,
                        latestInputState.value,
                        0L,
                        frameNanos
                    )
                } else if (frameNanos - lastFrameNanos >= minFrameIntervalNanos) {
                    val deltaNanos = (frameNanos - lastFrameNanos).coerceAtLeast(0L)
                    lastFrameNanos = frameNanos
                    latestRenderAnimated.value(
                        activeController,
                        latestInputState.value,
                        deltaNanos,
                        frameNanos
                    )
                }
            }
        }
    }

    LaunchedEffect(controller, currentInput, isAnimating, isRenderingPaused) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isAnimating && !isRenderingPaused) {
            // Allinea il frame statico finale al VSync e riprova per pochi VSync se beginFrame scarta il frame
            var attempts = 0
            while (attempts < 3) {
                attempts++
                withFrameNanos { frameNanos ->
                    latestRenderStatic.value(
                        activeController,
                        latestInputState.value,
                        frameNanos
                    )
                }
                if (activeController.didLastFramePresent()) break
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller?.destroy()
            controller = null
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    isClickable = false
                    isFocusable = false
                    try {
                        val created = createController(ctx, this)
                        controller = created
                        latestRenderStatic.value(
                            created,
                            latestInputState.value,
                            System.nanoTime()
                        )
                    } catch (_: Throwable) {
                        onFilamentFailed()
                    }
                }
            },
            onRelease = {
                controller?.destroy()
                controller = null
            }
        )
    }
}
