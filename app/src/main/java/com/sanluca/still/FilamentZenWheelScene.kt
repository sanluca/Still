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
 * Snapshot di stato passato da Compose alla scena 3D Google Filament della Ruota Zen.
 */
internal data class FilamentZenWheelRenderState(
    val isRunning: Boolean,
    val isInitialState: Boolean,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val isInfiniteMode: Boolean,
    val progress: Float,
    val awake: Float,
    val activeGlowBoost: Float,
    val startWave: Float,
    val accumulatedSeconds: Float,
    val pulseSeconds: Float,
    val tiltX: Float,
    val tiltY: Float,
    val mainLightColor: Color,
    val deepLightColor: Color,
    val skyBottomColor: Color,
    val skyTopColor: Color,
    val glassOutlineColor: Color
)

/**
 * Equazioni pure condivise per la fisica gravito-capillare dei cerchi d'acqua (allineate 1:1 allo shader).
 * Permette wrapping continuo in Double senza deriva di fase e verifica analitica nei test unitari.
 */
internal object ZenWheelWaveProfile {
    const val WAVE_PERIOD_SEC = 21.0
    const val BREEZE_PERIOD_SEC = 42.0
    const val WRAP_CYCLE_SEC = 420.0 // 20 * 21s = 10 * 42s (multiplo intero esatto di entrambi i periodi)
    const val RADIAL_DECAY_OFFSET = 0.14
    const val RADIAL_DECAY_SCALE = 0.42
    const val PRIMARY_WAVE_AMP = 0.022

    internal data class WaveSample(
        val height: Double,
        val dhdr: Double,
        val crestFocus: Double
    )

    fun advanceWrappedTime(currentSec: Double, deltaSec: Double): Double {
        if (!currentSec.isFinite() || !deltaSec.isFinite()) return 0.0
        val next = currentSec + deltaSec.coerceAtLeast(0.0)
        val wrapped = next % WRAP_CYCLE_SEC
        return if (wrapped < 0.0) wrapped + WRAP_CYCLE_SEC else wrapped
    }

    fun smoothstep(edge0: Double, edge1: Double, x: Double): Double {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    /**
     * Inviluppo temporale C1 che si annulla esattamente a phase = 0.0 e phase = 1.0 (zero scatti di loop).
     */
    fun waveTimeEnvelope(phase: Double): Double {
        val p = phase.coerceIn(0.0, 1.0)
        val fadeIn = smoothstep(0.0, 0.12, p)
        val fadeOut = 1.0 - smoothstep(0.72, 1.0, p)
        return fadeIn * fadeOut * (1.0 - 0.25 * p)
    }

    fun radialEnergyDecay(r: Double): Double {
        val safeR = r.coerceAtLeast(0.0)
        return RADIAL_DECAY_SCALE / sqrt(safeR + RADIAL_DECAY_OFFSET)
    }

    /**
     * Valuta un singolo treno d'onda gravito-capillare radiale (pacchetto dispersivo asimmetrico +
     * decadimento 1/sqrt(r + 0.14) + lieve eco sul bordo + anello elastico di rimbalzo centrale)
     * con la derivata analitica esatta dh/dr.
     */
    fun evaluatePrimaryTrain(rInput: Double, phaseInput: Double): WaveSample {
        val r = rInput.coerceIn(0.0, 1.0)
        val phase = phaseInput.coerceIn(0.0, 1.0)
        val timeEnv = waveTimeEnvelope(phase)

        val eased = phase * (1.35 - 0.35 * phase)
        val waveR = 0.02 + 0.94 * eased

        // Frequenza spaziale moderata e band-limited (lambda ~ 0.185..0.251 in UV) -> anti-moiré a 180dp
        val k = 34.0 - 9.0 * phase
        val w = 0.056 + 0.034 * phase
        val invW2 = 1.0 / (w * w)
        val envShift = 0.024 + 0.010 * phase

        val d = r - waveR
        val dEnv = d + envShift
        val g = kotlin.math.exp(-(dEnv * dEnv) * invW2)
        val cosKd = cos(k * d)
        val sinKd = sin(k * d)
        val packet = cosKd * g
        val dPacketDr = (-k * sinKd - 2.0 * dEnv * invW2 * cosKd) * g

        val decay = radialEnergyDecay(r)
        val dDecayDr = -0.5 * decay / (r + RADIAL_DECAY_OFFSET)

        var h = timeEnv * decay * packet
        var dhdr = timeEnv * (dDecayDr * packet + decay * dPacketDr)
        var crestFocus = (timeEnv * decay * packet).coerceAtLeast(0.0)

        // Lieve eco riflessa smorzata vicino all'anello di confine (metodo delle immagini a r = 0.98)
        val echoR = 1.96 - waveR
        val dEcho = r - echoR
        val wEcho = w * 1.12
        val invWEcho2 = 1.0 / (wEcho * wEcho)
        val kEcho = k * 0.92
        val gEcho = kotlin.math.exp(-(dEcho * dEcho) * invWEcho2)
        val cosEcho = cos(kEcho * dEcho)
        val sinEcho = sin(kEcho * dEcho)
        val echoPacket = cosEcho * gEcho
        val dEchoPacketDr = (-kEcho * sinEcho - 2.0 * dEcho * invWEcho2 * cosEcho) * gEcho

        val tMask = ((r - 0.60) / 0.34).coerceIn(0.0, 1.0)
        val echoMask = tMask * tMask * (3.0 - 2.0 * tMask)
        val dEchoMaskDr = if (r > 0.60 && r < 0.94) (6.0 * tMask * (1.0 - tMask) / 0.34) else 0.0
        val echoScale = timeEnv * 0.18
        h += echoScale * echoMask * echoPacket
        dhdr += echoScale * (dEchoMaskDr * echoPacket + echoMask * dEchoPacketDr)
        crestFocus += (echoScale * echoMask * echoPacket).coerceAtLeast(0.0) * 0.5

        // Anello elastico di rimbalzo all'impatto centrale (phase < 0.14)
        if (phase < 0.14) {
            val impPhase = phase / 0.14
            val impEnv = smoothstep(0.0, 0.18, impPhase) * (1.0 - smoothstep(0.18, 1.0, impPhase))
            val impR = 0.015 + 0.11 * impPhase
            val dImp = r - impR
            val wImp = 0.032 + 0.020 * impPhase
            val invWImp2 = 1.0 / (wImp * wImp)
            val kImp = 42.0
            val gImp = kotlin.math.exp(-(dImp * dImp) * invWImp2)
            val cosImp = cos(kImp * dImp)
            val sinImp = sin(kImp * dImp)
            val impScale = impEnv * 0.52
            h += impScale * cosImp * gImp
            dhdr += impScale * (-kImp * sinImp - 2.0 * dImp * invWImp2 * cosImp) * gImp
        }

        return WaveSample(
            height = h * PRIMARY_WAVE_AMP,
            dhdr = dhdr * PRIMARY_WAVE_AMP,
            crestFocus = crestFocus
        )
    }
}

/**
 * Cache process-wide dei pacchetti binari .filamat della Ruota Zen compilati una sola volta.
 */
internal object FilamentZenWheelMaterialCache {

    internal class CompiledPackages(
        val pond: ByteArray,
        val ring: ByteArray,
        val arc: ByteArray,
        val droplet: ByteArray,
        val halo: ByteArray
    )

    @Volatile
    private var cachedPackages: CompiledPackages? = null

    fun getOrCompilePackages(): CompiledPackages {
        cachedPackages?.let { return it }
        return FilamentCandleMaterialCache.withMaterialBuilder {
            cachedPackages?.let { return@withMaterialBuilder it }
            CompiledPackages(
                pond = buildPondMaterialPackage(),
                ring = buildRingMaterialPackage(),
                arc = buildArcMaterialPackage(),
                droplet = buildDropletMaterialPackage(),
                halo = buildHaloMaterialPackage()
            ).also { cachedPackages = it }
        }
    }

    private fun extractBytes(pkg: MaterialPackage, label: String): ByteArray =
        extractFilamatBytes(pkg, label)

    private fun buildPondMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_zen_pond_water_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "skyBottom")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "skyTop")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "glassOutline")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "mainLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "localCamPos")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT2, "dropletXY")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "dropletIntensity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, MaterialBuilder.ParameterPrecision.HIGH, "waveTime")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, MaterialBuilder.ParameterPrecision.HIGH, "breezeTime")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "awake")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "breathWave")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "startWave")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "isInitial")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "overtimeMix")
            .material(
                """
                void material(inout MaterialInputs material) {
                    // uv in [-1, 1] centrato sullo stagno circolare (allineato 1:1 al tangent frame T=+X, B=+Y, N=+Z)
                    float2 p = getUV0();
                    float r = length(p);
                    float safeR = max(r, 1e-4);
                    float2 radialDir = (r > 1e-4) ? (p / safeR) : float2(0.0, 0.0);

                    float awake = clamp(materialParams.awake, 0.0, 1.0);
                    float waveH = 0.0;
                    float dhdr = 0.0;
                    float crestFocus = 0.0;
                    float reboundRing = 0.0;

                    // 1. 3 treni d'onda gravito-capillari radiali sfalsati (periodo 21s, band-limited anti-moiré)
                    if (materialParams.isInitial < 0.5 && awake > 0.005) {
                        float decay = 0.42 * inversesqrt(r + 0.14);
                        float dDecayDr = -0.5 * decay / (r + 0.14);
                        float tMask = clamp((r - 0.60) / 0.34, 0.0, 1.0);
                        float echoMask = tMask * tMask * (3.0 - 2.0 * tMask);
                        float dEchoMaskDr = (r > 0.60 && r < 0.94) ? (6.0 * tMask * (1.0 - tMask) / 0.34) : 0.0;

                        for (int i = 0; i < 3; i++) {
                            float phase = fract(materialParams.waveTime / 21.0 + float(i) * 0.33333334);
                            float fadeIn = smoothstep(0.0, 0.12, phase);
                            float fadeOut = 1.0 - smoothstep(0.72, 1.0, phase);
                            float timeEnv = fadeIn * fadeOut * (1.0 - 0.25 * phase) * awake;

                            float eased = phase * (1.35 - 0.35 * phase);
                            float waveR = 0.02 + 0.94 * eased;
                            float k = 34.0 - 9.0 * phase;
                            float w = 0.056 + 0.034 * phase;
                            float invW2 = 1.0 / (w * w);
                            float d = r - waveR;
                            float dEnv = d + (0.024 + 0.010 * phase);

                            float g = exp(-(dEnv * dEnv) * invW2);
                            float cosKd = cos(k * d);
                            float sinKd = sin(k * d);
                            float packet = cosKd * g;
                            float dPacketDr = (-k * sinKd - 2.0 * dEnv * invW2 * cosKd) * g;

                            waveH += timeEnv * decay * packet * 0.022;
                            dhdr += timeEnv * (dDecayDr * packet + decay * dPacketDr) * 0.022;
                            crestFocus += max(timeEnv * decay * packet, 0.0);

                            // Lieve eco riflessa smorzata dal menisco del bordo (r -> 1.0)
                            float echoR = 1.96 - waveR;
                            float dEcho = r - echoR;
                            float wEcho = w * 1.12;
                            float invWEcho2 = 1.0 / (wEcho * wEcho);
                            float kEcho = k * 0.92;
                            float gEcho = exp(-(dEcho * dEcho) * invWEcho2);
                            float cosEcho = cos(kEcho * dEcho);
                            float sinEcho = sin(kEcho * dEcho);
                            float echoPacket = cosEcho * gEcho;
                            float dEchoPacketDr = (-kEcho * sinEcho - 2.0 * dEcho * invWEcho2 * cosEcho) * gEcho;

                            float echoScale = timeEnv * 0.18 * 0.022;
                            waveH += echoScale * echoMask * echoPacket;
                            dhdr += echoScale * (dEchoMaskDr * echoPacket + echoMask * dEchoPacketDr);
                            crestFocus += max(timeEnv * 0.18 * echoMask * echoPacket, 0.0) * 0.5;

                            // Impatto centrale con anello elastico di rimbalzo (phase < 0.14)
                            if (phase < 0.14) {
                                float impPhase = phase / 0.14;
                                float impEnv = smoothstep(0.0, 0.18, impPhase) * (1.0 - smoothstep(0.18, 1.0, impPhase)) * awake;
                                float impR = 0.015 + 0.11 * impPhase;
                                float dImp = r - impR;
                                float wImp = 0.032 + 0.020 * impPhase;
                                float invWImp2 = 1.0 / (wImp * wImp);
                                float kImp = 42.0;
                                float gImp = exp(-(dImp * dImp) * invWImp2);
                                float cosImp = cos(kImp * dImp);
                                float sinImp = sin(kImp * dImp);
                                float impScale = impEnv * 0.52 * 0.022;
                                waveH += impScale * cosImp * gImp;
                                dhdr += impScale * (-kImp * sinImp - 2.0 * dImp * invWImp2 * cosImp) * gImp;
                                reboundRing += impEnv * max(cosImp, 0.0) * gImp;
                            }
                        }
                    }

                    // 2. Onda di risveglio generata dal tocco / avvio della meditazione
                    float sw = materialParams.startWave;
                    if (sw > 0.005 && sw < 0.995) {
                        float swFade = smoothstep(0.0, 0.08, sw) * (1.0 - smoothstep(0.70, 1.0, sw));
                        float swEased = sw * (1.38 - 0.38 * sw);
                        float swR = 0.02 + 0.95 * swEased;
                        float swK = 36.0 - 8.0 * sw;
                        float swW = 0.062 + 0.030 * sw;
                        float invSwW2 = 1.0 / (swW * swW);
                        float dSw = r - swR;
                        float dSwEnv = dSw + 0.022;
                        float gSw = exp(-(dSwEnv * dSwEnv) * invSwW2);
                        float cosSw = cos(swK * dSw);
                        float sinSw = sin(swK * dSw);
                        float swDecay = 0.48 * inversesqrt(r + 0.14);
                        float dSwDecay = -0.5 * swDecay / (r + 0.14);
                        float swPacket = cosSw * gSw;
                        float dSwPacket = (-swK * sinSw - 2.0 * dSwEnv * invSwW2 * cosSw) * gSw;
                        float swAmp = swFade * 0.032;
                        waveH += swAmp * swDecay * swPacket;
                        dhdr += swAmp * (dSwDecay * swPacket + swDecay * dSwPacket);
                        crestFocus += max(swFade * swDecay * swPacket, 0.0) * 1.15;
                    }

                    // 3. Micro-brezza organica bassissima (3 onde piane con armoniche intere su 42s -> loop perfetto)
                    float breezeScale = (materialParams.isInitial > 0.5) ? (0.18 + 0.35 * awake) : (0.28 + 0.72 * awake);
                    float bt = materialParams.breezeTime;
                    float2 dirA = float2(0.86, 0.51);
                    float phA = dot(p, dirA) * 5.4 - bt * 0.44879895; // 2*pi*3 / 42
                    float2 dirB = float2(-0.42, 0.91);
                    float phB = dot(p, dirB) * 7.1 + bt * 0.74799825; // 2*pi*5 / 42
                    float2 dirC = float2(0.28, -0.96);
                    float phC = dot(p, dirC) * 8.8 - bt * 0.59839860; // 2*pi*4 / 42

                    float breezeH = (0.0020 * cos(phA) + 0.0014 * cos(phB) + 0.0010 * cos(phC)) * breezeScale;
                    float2 breezeGrad = (
                        -0.0020 * 5.4 * sin(phA) * dirA
                        -0.0014 * 7.1 * sin(phB) * dirB
                        -0.0010 * 8.8 * sin(phC) * dirC
                    ) * breezeScale;
                    waveH += breezeH;

                    // 4. Normale analitica esatta in tangent space con guardia singolarità a r = 0 e smorzamento bordo
                    float centerSlopeDamp = smoothstep(0.0, 0.06, r);
                    float edgeSlopeDamp = 1.0 - smoothstep(0.88, 1.0, r);
                    float2 gradH = radialDir * (dhdr * centerSlopeDamp * edgeSlopeDamp) + breezeGrad * edgeSlopeDamp;
                    // Scala pendenza per rilievo liquido naturale (~16°-28° sulle creste principali) senza saturare N.z
                    float2 normalSlope = gradH * 1.45;
                    float3 localN = normalize(float3(-normalSlope.x, -normalSlope.y, 1.0));
                    material.normal = localN;
                    prepareMaterial(material);

                    // 5. Vettore vista coerente nello spazio locale dello stagno (include tilt respiro/accelerometro)
                    float3 localP = float3(p.x * 0.728, p.y * 0.728, -0.020);
                    float3 localV = normalize(materialParams.localCamPos - localP);
                    float ndotv = clamp(dot(localN, localV), 0.0, 1.0);
                    float fresnel = pow(1.0 - ndotv, 3.2);
                    float3 reflDir = reflect(-localV, localN);

                    // Maschera di leggibilità centrale: attenua picchi speculari/caustiche sotto i numeri (r < 0.35)
                    float centerReadability = smoothstep(0.14, 0.42, r);
                    float causticBand = smoothstep(0.28, 0.46, r) * (1.0 - smoothstep(0.84, 0.96, r));
                    float diskMask = 1.0 - smoothstep(0.91, 1.0, r);

                    // 6. Corpo d'acqua profondo + fondale scuro rifratto (coerente anche su Autumn senza toni fangosi)
                    float2 pRefract = p - gradH * 0.045;
                    float rRefract = length(pRefract);
                    float3 deepAbyss = materialParams.skyBottom * 0.74;
                    float3 coolWaterTint = mix(materialParams.skyBottom, materialParams.glassOutline * 0.26, 0.34);
                    float3 waterBody = mix(deepAbyss, coolWaterTint, smoothstep(0.10, 0.85, rRefract));

                    // Chiaroscuro fisico cresta illuminata / valle in ombra
                    float chiaroscuro = clamp(1.0 + waveH * 17.5, 0.72, 1.24);
                    waterBody *= chiaroscuro;

                    // 7. Caustiche subacquee morbide guidate dalla convergenza delle creste nella corona medio-esterna
                    float causticLattice = 0.5 + 0.5 * sin(pRefract.x * 13.5 + pRefract.y * 11.0 + bt * 0.44879895)
                        * cos(pRefract.y * 14.0 - pRefract.x * 9.5 - bt * 0.29919930);
                    float causticNet = smoothstep(0.45, 0.96, causticLattice);
                    float causticStrength = (crestFocus * 0.26 + causticNet * 0.045 * awake) * causticBand;
                    float3 causticColor = mix(materialParams.glassOutline, materialParams.mainLight, 0.48 + 0.32 * materialParams.overtimeMix);

                    // 8. Riflesso cielo/softbox Fresnel analitico calibrato + speculare dinamico della goccia orbitante
                    float3 horizonTint = mix(coolWaterTint * 1.35, materialParams.skyTop * 0.95, 0.16);
                    float3 skyReflCol = mix(
                        horizonTint,
                        mix(materialParams.glassOutline, float3(0.88, 0.94, 1.0), 0.58),
                        smoothstep(-0.15, 0.78, reflDir.y)
                    );
                    float3 keyDir = normalize(float3(-0.38, 0.50, 0.78));
                    float3 hKey = normalize(keyDir + localV);
                    float specKey = pow(max(dot(localN, hKey), 0.0), 120.0) * 0.46;

                    float3 toDrop = float3(materialParams.dropletXY.x - localP.x, materialParams.dropletXY.y - localP.y, 0.18);
                    float dropDist = length(toDrop);
                    float3 dropDir = toDrop / max(dropDist, 1e-4);
                    float3 hDrop = normalize(dropDir + localV);
                    float dropAtten = 1.0 / (1.0 + dropDist * dropDist * 2.6);
                    float specDrop = pow(max(dot(localN, hDrop), 0.0), 76.0) * dropAtten * materialParams.dropletIntensity * 0.58;

                    // Sottile menisco riflettente lungo il confine con l'anello in cristallo
                    float meniscus = smoothstep(0.85, 0.96, r) * (1.0 - smoothstep(0.96, 1.0, r));
                    float meniscusBreath = meniscus * (0.14 + 0.10 * (0.5 + 0.5 * materialParams.breathWave)) * (0.35 + 0.65 * awake);

                    // Tocco discreto in idle sullo stagno (touchGlow -> awake quando isInitial > 0.5)
                    float idleTouchShimmer = 0.0;
                    if (materialParams.isInitial > 0.5 && awake > 0.005) {
                        float tr = (r - 0.34) / 0.18;
                        float touchRing = exp(-(tr * tr)) * 0.22;
                        float touchSoft = exp(-(r * r) / 0.26) * 0.10;
                        idleTouchShimmer = (touchRing + touchSoft) * awake;
                    }

                    // Composizione finale con centro pulito per la leggibilità delle cifre (anche su Autumn e Overtime)
                    float readabilityDamp = mix(0.30, 1.0, centerReadability);
                    float3 liquidColor = mix(waterBody, skyReflCol, clamp(fresnel * 0.62, 0.0, 0.62));
                    liquidColor += causticColor * (causticStrength * 0.55);

                    float baseAlpha = mix(0.76, 0.46, smoothstep(0.0, 0.86, r)) * diskMask;
                    float opticalBoost = (fresnel * 0.26 + (specKey + specDrop) * 0.35 * readabilityDamp + meniscusBreath * 0.45 + idleTouchShimmer * 0.35) * diskMask;
                    float totalAlpha = clamp(baseAlpha + opticalBoost, 0.0, 0.92);

                    material.baseColor = float4(liquidColor * totalAlpha, totalAlpha);
                    material.metallic = 0.0;
                    material.roughness = 0.06;
                    material.reflectance = 0.88;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.035;

                    // Emissive drasticamente ridotto: solo accenti ottici calibrati (nessun anello neon piatto)
                    float3 crestTint = mix(float3(0.92, 0.96, 1.0), materialParams.mainLight, 0.42 + 0.38 * materialParams.overtimeMix);
                    float3 specEmissive = crestTint * (specKey * 0.52)
                        + materialParams.mainLight * (specDrop * 0.58)
                        + causticColor * (causticStrength * 0.42)
                        + materialParams.mainLight * (reboundRing * 0.16 * mix(0.18, 0.85, centerReadability));
                    float3 rimEmissive = mix(materialParams.glassOutline, materialParams.mainLight, 0.45) * (meniscusBreath * 0.55 + idleTouchShimmer * 0.48);

                    material.emissive = float4((specEmissive * readabilityDamp + rimEmissive) * diskMask, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "pond")
    }

    private fun buildRingMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_zen_ring_glass_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "outlineColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "mainLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "awake")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "isDewdrop")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "isCardinal")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float awake = clamp(materialParams.awake, 0.0, 1.0);

                    float3 ringCol = mix(materialParams.outlineColor * 0.62, float3(0.88, 0.92, 0.96), 0.25 + 0.15 * awake);
                    float3 dewCol = mix(float3(0.82, 0.88, 0.94), materialParams.mainLight, materialParams.isCardinal * (0.65 + 0.35 * awake));
                    float3 albedo = mix(ringCol, dewCol, materialParams.isDewdrop);

                    material.baseColor = float4(albedo, 1.0);
                    material.metallic = mix(0.28, 0.12, materialParams.isDewdrop);
                    material.roughness = mix(0.24, 0.10, materialParams.isDewdrop);
                    material.reflectance = 0.82;
                    material.clearCoat = 0.92;
                    material.clearCoatRoughness = 0.06;

                    float cardinalEmit = materialParams.isDewdrop * materialParams.isCardinal * (0.16 + 0.36 * awake);
                    float ringEmit = (1.0 - materialParams.isDewdrop) * 0.06 * awake;
                    material.emissive = float4(materialParams.mainLight * (cardinalEmit + ringEmit), 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "ring")
    }

    private fun buildArcMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_zen_arc_luminous")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "mainLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "deepLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "awake")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "trailFade")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "glowBoost")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0(); // uv.x = 0 (coda/inizio) -> 1 (testa/goccia)
                    float awake = clamp(materialParams.awake, 0.0, 1.0);

                    // Se trailFade > 0.5 (orbita preparazione/infinito) sfuma dolcemente in coda; altrimenti arco pieno
                    float tailAlpha = mix(1.0, pow(clamp(uv.x, 0.0, 1.0), 1.85), materialParams.trailFade);
                    float alpha = clamp(tailAlpha * awake * 0.94, 0.0, 0.96);

                    float3 col = mix(materialParams.deepLight, materialParams.mainLight, smoothstep(0.0, 0.85, uv.x));
                    float3 hotTip = mix(col, float3(1.0, 0.98, 0.92), smoothstep(0.65, 1.0, uv.x) * 0.42);

                    material.baseColor = float4(hotTip * alpha, alpha);
                    material.metallic = 0.15;
                    material.roughness = 0.14;
                    material.reflectance = 0.82;
                    material.clearCoat = 0.9;
                    material.clearCoatRoughness = 0.05;

                    float emit = (0.48 + 0.52 * uv.x) * materialParams.glowBoost * alpha;
                    material.emissive = float4(hotTip * emit, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "arc")
    }

    private fun buildDropletMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_zen_droplet_pbr")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.OPAQUE)
            .flipUV(false)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "mainLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "outlineColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "awake")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "glowBoost")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float awake = clamp(materialParams.awake, 0.0, 1.0);
                    float3 restPearl = mix(materialParams.outlineColor, float3(0.92, 0.95, 0.98), 0.55);
                    float3 warmPearl = mix(materialParams.mainLight, float3(1.0, 0.98, 0.92), 0.62);
                    float3 albedo = mix(restPearl, warmPearl, awake);

                    material.baseColor = float4(albedo, 1.0);
                    material.metallic = 0.12;
                    material.roughness = 0.08;
                    material.reflectance = 0.92;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.03;

                    material.emissive = float4(warmPearl * awake * materialParams.glowBoost * 1.55, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "droplet")
    }

    private fun buildHaloMaterialPackage(): ByteArray {
        val pkg = MaterialBuilder()
            .name("still_zen_halo_glow")
            .platform(MaterialBuilder.Platform.MOBILE)
            .targetApi(MaterialBuilder.TargetApi.OPENGL)
            .optimization(MaterialBuilder.Optimization.NONE)
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .depthWrite(false)
            .flipUV(false)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "mainLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "deepLight")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "intensity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0() * 2.0 - 1.0;
                    float d = length(uv);
                    float window = 1.0 - smoothstep(0.12, 1.0, d);
                    float glow = exp(-d * 3.8) * window * materialParams.intensity;
                    float core = exp(-d * 9.5) * window * materialParams.intensity * 0.85;
                    float3 col = mix(materialParams.deepLight, materialParams.mainLight, 1.0 - smoothstep(0.1, 0.7, d));
                    float3 rgb = col * glow + float3(1.0, 0.98, 0.92) * core;
                    float alpha = clamp(glow * 0.72 + core * 0.55, 0.0, 0.92);
                    material.baseColor = float4(rgb, alpha);
                }
                """.trimIndent()
            )
            .build()
        return extractBytes(pkg, "halo")
    }
}

private typealias ZenMeshData = FilamentStaticMesh

private class DynamicZenArcMesh(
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
 * Generatore procedurale delle mesh 3D PBR per la Ruota Zen (stagno, anello, arco/scia, gocce di rugiada e particelle).
 */
private object FilamentZenWheelMeshBuilder {
    const val RING_RADIUS = 0.755f
    const val POND_RADIUS = 0.728f
    const val RING_TUBE_RADIUS = 0.017f
    const val ARC_TUBE_RADIUS = 0.023f
    const val ARC_Z_OFFSET = 0.014f

    private fun packTangents(normals: FloatArray, tangentsOut: FloatArray) =
        packFilamentTangents(normals, tangentsOut)

    private fun createBuffers(
        engine: Engine,
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: ShortArray
    ): ZenMeshData = createFilamentStaticMesh(engine, positions, normals, uvs, indices)

    /**
     * 1. Disco dello stagno d'acqua Zen 3D (nel piano XY a z = -0.020, UV in [-1, 1] per onde radiali).
     */
    fun createPondDisk(engine: Engine): ZenMeshData {
        val segs = 64
        val vertexCount = segs + 1
        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

        // Centro
        positions[0] = 0f
        positions[1] = 0f
        positions[2] = -0.020f
        normals[0] = 0f
        normals[1] = 0f
        normals[2] = 1f
        uvs[0] = 0f
        uvs[1] = 0f

        for (i in 0 until segs) {
            val angle = (i.toFloat() / segs) * (2.0 * PI).toFloat()
            val c = cos(angle)
            val s = sin(angle)
            val idx = i + 1
            positions[idx * 3] = POND_RADIUS * c
            positions[idx * 3 + 1] = POND_RADIUS * s
            positions[idx * 3 + 2] = -0.020f
            normals[idx * 3] = 0f
            normals[idx * 3 + 1] = 0f
            normals[idx * 3 + 2] = 1f
            uvs[idx * 2] = c
            uvs[idx * 2 + 1] = s
        }

        val indices = ShortArray(segs * 3)
        var ptr = 0
        for (i in 0 until segs) {
            val next = if (i + 1 < segs) i + 2 else 1
            indices[ptr++] = 0
            indices[ptr++] = (i + 1).toShort()
            indices[ptr++] = next.toShort()
        }
        return createBuffers(engine, positions, normals, uvs, indices)
    }

    /**
     * 2. Anello di fondo 3D sottile e pulito (cristallo satinato, senza legno né ingranaggi).
     */
    fun createZenRing(engine: Engine): ZenMeshData {
        val majorSegs = 96
        val minorSegs = 18
        val cols = minorSegs + 1
        val rings = majorSegs + 1
        val vertexCount = rings * cols

        val positions = FloatArray(vertexCount * 3)
        val normals = FloatArray(vertexCount * 3)
        val uvs = FloatArray(vertexCount * 2)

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
                positions[vIdx * 3] = cx + RING_TUBE_RADIUS * cosT * sinP
                positions[vIdx * 3 + 1] = cy + RING_TUBE_RADIUS * cosT * cosP
                positions[vIdx * 3 + 2] = RING_TUBE_RADIUS * sinT

                normals[vIdx * 3] = cosT * sinP
                normals[vIdx * 3 + 1] = cosT * cosP
                normals[vIdx * 3 + 2] = sinT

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
     * 3. Arco / scia luminosa 3D dinamica (zero allocazioni per frame).
     */
    fun createDynamicArc(engine: Engine): DynamicZenArcMesh {
        val bodySteps = 72
        val capSteps = 2
        val pathRings = bodySteps + 1 + capSteps * 2
        val tubeSegments = 14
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

        val mesh = DynamicZenArcMesh(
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
        updateArcGeometry(engine, mesh, 0f, (2.0 * PI).toFloat(), taperTail = false)
        return mesh
    }

    /**
     * Aggiorna in-place l'arco o la scia luminosa in senso orario da startAngleRad per sweepRad.
     */
    fun updateArcGeometry(
        engine: Engine,
        mesh: DynamicZenArcMesh,
        startAngleRad: Float,
        sweepRad: Float,
        taperTail: Boolean
    ) {
        val clampedSweep = sweepRad.coerceIn(0.01f, (2.0 * PI).toFloat())
        val isFullCircle = clampedSweep >= (2.0 * PI).toFloat() - 0.008f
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
                phi = startAngleRad + frac * (2.0 * PI).toFloat()
                radScale = 1f
                capTangentBias = 0f
            } else {
                when (r) {
                    0 -> {
                        phi = startAngleRad
                        radScale = 0.02f
                        capTangentBias = -1.0f
                    }
                    1 -> {
                        phi = startAngleRad
                        radScale = if (taperTail) 0.28f else 0.72f
                        capTangentBias = -0.68f
                    }
                    mesh.pathRings - 2 -> {
                        phi = startAngleRad + clampedSweep
                        radScale = 0.72f
                        capTangentBias = 0.68f
                    }
                    mesh.pathRings - 1 -> {
                        phi = startAngleRad + clampedSweep
                        radScale = 0.02f
                        capTangentBias = 1.0f
                    }
                    else -> {
                        val frac = (r - capSteps).toFloat() / bodySteps
                        phi = startAngleRad + frac * clampedSweep
                        radScale = if (taperTail) 0.30f + 0.70f * frac else 1f
                        capTangentBias = 0f
                    }
                }
            }

            val sinP = sin(phi)
            val cosP = cos(phi)
            val tanX = cosP
            val tanY = -sinP

            val cx = RING_RADIUS * sinP + tanX * (capTangentBias * rTube * radScale)
            val cy = RING_RADIUS * cosP + tanY * (capTangentBias * rTube * radScale)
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
     * 4. Sfera 3D unitaria liscia (istanziata per goccia di luce, 12 gocce di rugiada e 4 micro-particelle).
     */
    fun createUnitSphere(engine: Engine, latSegs: Int = 12, lonSegs: Int = 18): ZenMeshData {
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
                val nz = cosLat * sin(lon)
                val vIdx = r * cols + c
                positions[vIdx * 3] = nx
                positions[vIdx * 3 + 1] = sinLat
                positions[vIdx * 3 + 2] = nz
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
     * 5. Quad trasparente per l'alone radiale soffuso attorno alla goccia di luce.
     */
    fun createGlowQuad(engine: Engine, size: Float): ZenMeshData {
        val h = size * 0.5f
        val positions = floatArrayOf(
            -h, -h, 0f,
             h, -h, 0f,
             h,  h, 0f,
            -h,  h, 0f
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
 * Controller completo della scena 3D Google Filament per la Ruota Zen.
 * Deve essere creato, aggiornato e distrutto esclusivamente sul Main Thread.
 */
internal class FilamentZenWheelController(
    context: Context,
    private val textureView: TextureView
) : FilamentSceneController {
    // 4 micro-particelle di luce attorno alla goccia (angleOffset, speed, radialNorm, radiusScale)
    private val moteSeeds = floatArrayOf(
        -0.35f, 0.22f, -0.8f, 0.014f,
         0.28f, 0.17f,  0.9f, 0.011f,
        -0.14f, 0.26f,  0.5f, 0.016f,
         0.42f, 0.19f, -0.6f, 0.012f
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

    private val pondMaterial: Material
    private val ringMaterial: Material
    private val arcMaterial: Material
    private val dropletMaterial: Material
    private val haloMaterial: Material

    private val pondInstance: MaterialInstance
    private val ringInstance: MaterialInstance
    private val cardinalDewInstance: MaterialInstance
    private val minorDewInstance: MaterialInstance
    private val arcInstance: MaterialInstance
    private val dropletInstance: MaterialInstance
    private val haloInstance: MaterialInstance

    private val staticMeshes = mutableListOf<ZenMeshData>()
    private val dynamicArcMesh: DynamicZenArcMesh

    @Entity private val rootEntity: Int
    @Entity private val pondEntity: Int
    @Entity private val ringEntity: Int
    @Entity private val arcEntity: Int
    @Entity private val dropletEntity: Int
    @Entity private val haloEntity: Int
    private val dewdropEntities = IntArray(12)
    private val moteEntities = IntArray(4)

    @Entity private val keyLightEntity: Int
    @Entity private val rimLightEntity: Int
    @Entity private val dropletPointLightEntity: Int

    private val tempMatrix = FloatArray(16)
    private var continuousWaveTimeSec = 0.0
    private var lastPulseSeconds = -1f
    private var lastArcStart = Float.NaN
    private var lastArcSweep = -1f
    private var lastArcTaper = false
    private var lastViewportWidth = 0
    private var lastViewportHeight = 0
    private var latestState: FilamentZenWheelRenderState? = null
    private var isDestroyed = false

    init {
        val packages = FilamentZenWheelMaterialCache.getOrCompilePackages()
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

            pondMaterial = guard.createMaterial(packages.pond)
            ringMaterial = guard.createMaterial(packages.ring)
            arcMaterial = guard.createMaterial(packages.arc)
            dropletMaterial = guard.createMaterial(packages.droplet)
            haloMaterial = guard.createMaterial(packages.halo)

            pondInstance = guard.createInstance(pondMaterial)
            ringInstance = guard.createInstance(ringMaterial)
            cardinalDewInstance = guard.createInstance(ringMaterial)
            minorDewInstance = guard.createInstance(ringMaterial)
            arcInstance = guard.createInstance(arcMaterial)
            dropletInstance = guard.createInstance(dropletMaterial)
            haloInstance = guard.createInstance(haloMaterial)

            ringInstance.setParameter("isDewdrop", 0.0f)
            ringInstance.setParameter("isCardinal", 0.0f)
            cardinalDewInstance.setParameter("isDewdrop", 1.0f)
            cardinalDewInstance.setParameter("isCardinal", 1.0f)
            minorDewInstance.setParameter("isDewdrop", 1.0f)
            minorDewInstance.setParameter("isCardinal", 0.0f)

            fun addMesh(mesh: ZenMeshData): ZenMeshData =
                guard.trackMesh(mesh).also { staticMeshes.add(it) }

            val pondMesh = addMesh(FilamentZenWheelMeshBuilder.createPondDisk(engine))
            val ringMesh = addMesh(FilamentZenWheelMeshBuilder.createZenRing(engine))
            val sphereMesh = addMesh(FilamentZenWheelMeshBuilder.createUnitSphere(engine))
            val haloMesh = addMesh(FilamentZenWheelMeshBuilder.createGlowQuad(engine, size = 0.28f))
            dynamicArcMesh = FilamentZenWheelMeshBuilder.createDynamicArc(engine).also {
                guard.trackBuffers(it.vertexBuffer, it.indexBuffer)
            }

            val tm = engine.transformManager
            rootEntity = guard.trackEntity(em.create())
            tm.create(rootEntity)
            val rootInstance = tm.getInstance(rootEntity)

            pondEntity = guard.trackEntity(buildRenderable(pondMesh, pondInstance, priority = 3, parent = rootInstance))
            ringEntity = guard.trackEntity(buildRenderable(ringMesh, ringInstance, priority = 4, parent = rootInstance))
            arcEntity = guard.trackEntity(buildDynamicArcRenderable(dynamicArcMesh, arcInstance, parent = rootInstance))
            dropletEntity = guard.trackEntity(buildRenderable(sphereMesh, dropletInstance, priority = 6, parent = rootInstance))
            haloEntity = guard.trackEntity(buildRenderable(haloMesh, haloInstance, priority = 7, parent = rootInstance))

            val dewOrbitR = FilamentZenWheelMeshBuilder.RING_RADIUS + 0.070f
            tm.openLocalTransformTransaction()
            try {
                Matrix.setIdentityM(tempMatrix, 0)
                setEntityTransform(pondEntity, tempMatrix)
                setEntityTransform(ringEntity, tempMatrix)
                setEntityTransform(arcEntity, tempMatrix)

                for (i in 0 until 12) {
                    val isCardinal = i % 3 == 0
                    dewdropEntities[i] = guard.trackEntity(
                        buildRenderable(
                            sphereMesh,
                            if (isCardinal) cardinalDewInstance else minorDewInstance,
                            priority = 4,
                            parent = rootInstance
                        )
                    )
                    scene.addEntity(dewdropEntities[i])
                    val angle = (i * 30.0) * (PI / 180.0)
                    val dx = dewOrbitR * sin(angle).toFloat()
                    val dy = dewOrbitR * cos(angle).toFloat()
                    val rDew = if (isCardinal) 0.017f else 0.010f
                    Matrix.setIdentityM(tempMatrix, 0)
                    Matrix.translateM(tempMatrix, 0, dx, dy, 0.004f)
                    Matrix.scaleM(tempMatrix, 0, rDew, rDew, rDew)
                    setEntityTransform(dewdropEntities[i], tempMatrix)
                }

                for (m in 0 until 4) {
                    moteEntities[m] = guard.trackEntity(
                        buildRenderable(
                            sphereMesh,
                            dropletInstance,
                            priority = 6,
                            parent = rootInstance
                        )
                    )
                    scene.addEntity(moteEntities[m])
                    Matrix.setIdentityM(tempMatrix, 0)
                    Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
                    setEntityTransform(moteEntities[m], tempMatrix)
                }
            } finally {
                tm.commitLocalTransformTransaction()
            }

            scene.addEntity(pondEntity)
            scene.addEntity(ringEntity)
            scene.addEntity(arcEntity)
            scene.addEntity(dropletEntity)
            scene.addEntity(haloEntity)

            keyLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.96f, 0.90f)
                .intensity(1.75f)
                .direction(0.38f, -0.50f, -0.78f)
                .castShadows(false)
                .build(engine, keyLightEntity)
            scene.addEntity(keyLightEntity)

            rimLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.80f, 0.90f, 1.0f)
                .intensity(1.10f)
                .direction(-0.55f, 0.42f, -0.72f)
                .castShadows(false)
                .build(engine, rimLightEntity)
            scene.addEntity(rimLightEntity)

            dropletPointLightEntity = guard.trackEntity(em.create())
            LightManager.Builder(LightManager.Type.POINT)
                .color(1.0f, 0.90f, 0.72f)
                .intensity(0.0f)
                .falloff(2.2f)
                .position(0.0f, FilamentZenWheelMeshBuilder.RING_RADIUS, 0.16f)
                .build(engine, dropletPointLightEntity)
            scene.addEntity(dropletPointLightEntity)

            val shIrradiance = floatArrayOf(
                0.38f, 0.37f, 0.36f,
                0.02f, 0.03f, 0.04f,
                0.14f, 0.14f, 0.14f,
                0.03f, 0.03f, 0.02f,
                0.01f, 0.01f, 0.01f,
                0.02f, 0.02f, 0.02f,
                0.04f, 0.04f, 0.04f,
                0.01f, 0.01f, 0.01f,
                0.02f, 0.02f, 0.02f
            )
            indirectLight = IndirectLight.Builder()
                .irradiance(3, shIrradiance)
                .intensity(0.76f)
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
            )
            uiHelper.attachTo(textureView)
        } catch (t: Throwable) {
            guard.rollback()
            throw t
        }
    }

    @Entity
    private fun buildRenderable(
        mesh: ZenMeshData,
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
        tm.setParent(inst, parent)
        return entity
    }

    @Entity
    private fun buildDynamicArcRenderable(
        mesh: DynamicZenArcMesh,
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
            .priority(5)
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
            0.0, 0.0, 2.96,
            0.0, 0.0, 0.0,
            0.0, 1.0, 0.0
        )
    }

    fun updateAndRender(state: FilamentZenWheelRenderState, frameTimeNanos: Long) {
        if (isDestroyed) return
        latestState = state
        applyStateToScene(state)
        renderFrame(frameTimeNanos)
    }

    private fun applyStateToScene(state: FilamentZenWheelRenderState) {
        val awake = state.awake.coerceIn(0f, 1f)
        val breathWave = if (state.isInitialState) 0f else sin(state.pulseSeconds * (2.0 * PI / 9.0)).toFloat()
        val breathScale = 1f + 0.016f * breathWave * awake
        val wheelRotationPhase = (state.accumulatedSeconds / 60f).coerceIn(0f, 1f)
        val twoPi = (2.0 * PI).toFloat()

        // Calcolo posizione oraria della goccia (0 = ore 12, senso orario) + arco/scia identici alla Ruota Zen originale
        val dropletAngleRad: Float
        val showArc: Boolean
        val arcStartRad: Float
        val arcSweepRad: Float
        val isTrailMode: Boolean

        if (state.isInitialState) {
            dropletAngleRad = 0f
            showArc = false
            arcStartRad = 0f
            arcSweepRad = 0f
            isTrailMode = false
        } else if (state.isPreparing || state.isInfiniteMode) {
            dropletAngleRad = wheelRotationPhase * twoPi
            val trailLenRad = Math.toRadians(58.0).toFloat()
            arcStartRad = dropletAngleRad - trailLenRad
            arcSweepRad = trailLenRad
            showArc = awake > 0.01f
            isTrailMode = true
        } else if (state.isOvertime) {
            dropletAngleRad = wheelRotationPhase * twoPi
            arcStartRad = 0f
            arcSweepRad = twoPi
            showArc = awake > 0.01f
            isTrailMode = false
        } else {
            val elapsedFraction = (1f - state.progress.coerceIn(0f, 1f)).coerceIn(0f, 1f)
            val sweep = elapsedFraction * twoPi
            dropletAngleRad = sweep
            arcStartRad = 0f
            arcSweepRad = sweep
            showArc = sweep > 0.012f && awake > 0.01f
            isTrailMode = false
        }

        if (showArc) {
            val needsArcUpdate = lastArcStart.isNaN() ||
                abs(arcStartRad - lastArcStart) > 0.002f ||
                abs(arcSweepRad - lastArcSweep) > 0.002f ||
                isTrailMode != lastArcTaper
            if (needsArcUpdate) {
                FilamentZenWheelMeshBuilder.updateArcGeometry(engine, dynamicArcMesh, arcStartRad, arcSweepRad, isTrailMode)
                lastArcStart = arcStartRad
                lastArcSweep = arcSweepRad
                lastArcTaper = isTrailMode
            }
        }

        val dropletX = FilamentZenWheelMeshBuilder.RING_RADIUS * sin(dropletAngleRad)
        val dropletY = FilamentZenWheelMeshBuilder.RING_RADIUS * cos(dropletAngleRad)
        val dropletZ = FilamentZenWheelMeshBuilder.ARC_Z_OFFSET + 0.012f
        val dropletPulse = 1f + 0.08f * sin(state.pulseSeconds * 2.6f)

        // Leggera profondità 3D calma (respiro + micro-parallasse)
        val runningScale = if (state.isRunning) 1f else 0f
        val yawDeg = (sin(state.pulseSeconds * 0.42f) * 3.0f * runningScale + state.tiltX * 5.5f).coerceIn(-8.0f, 8.0f)
        val pitchDeg = (cos(state.pulseSeconds * 0.34f) * 2.4f * runningScale + state.tiltY * 4.5f - 2.2f).coerceIn(-8.5f, 7.0f)

        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        try {
            // Root: respiro morbido + lieve parallasse 3D
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.rotateM(tempMatrix, 0, pitchDeg, 1f, 0f, 0f)
            Matrix.rotateM(tempMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(tempMatrix, 0, breathScale, breathScale, breathScale)
            setEntityTransform(rootEntity, tempMatrix)

            // Arco / scia luminosa
            Matrix.setIdentityM(tempMatrix, 0)
            if (!showArc) {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(arcEntity, tempMatrix)

            // Goccia di luce 3D (quieta e piccola a riposo alle ore 12, luminosa e pulsante da attiva)
            val beadRadius = if (awake > 0.01f) {
                (0.024f + 0.015f * awake) * dropletPulse
            } else {
                0.022f
            }
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, dropletX, dropletY, dropletZ)
            Matrix.scaleM(tempMatrix, 0, beadRadius, beadRadius, beadRadius)
            setEntityTransform(dropletEntity, tempMatrix)

            // Alone radiale caldo dietro la goccia
            Matrix.setIdentityM(tempMatrix, 0)
            if (awake > 0.01f) {
                val haloScale = (0.55f + 0.45f * awake) * dropletPulse
                Matrix.translateM(tempMatrix, 0, dropletX, dropletY, dropletZ + 0.018f)
                Matrix.scaleM(tempMatrix, 0, haloScale, haloScale, 1f)
            } else {
                Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
            }
            setEntityTransform(haloEntity, tempMatrix)

            // 4 micro-particelle di luce 3D che galleggiano lente attorno alla goccia
            for (m in 0 until 4) {
                val b = m * 4
                val phase = (state.pulseSeconds * moteSeeds[b + 1] + m * 0.25f) % 1f
                val moteEnv = sin(phase * PI).toFloat() * awake
                Matrix.setIdentityM(tempMatrix, 0)
                if (moteEnv > 0.04f) {
                    val angleOff = moteSeeds[b] * (0.4f + 0.6f * phase)
                    val radialOff = moteSeeds[b + 2] * 0.075f * sin(phase * PI).toFloat()
                    val mAngle = dropletAngleRad + angleOff
                    val mr = FilamentZenWheelMeshBuilder.RING_RADIUS + radialOff
                    val mx = mr * sin(mAngle)
                    val my = mr * cos(mAngle)
                    val mz = dropletZ + 0.016f * cos(phase * PI * 2.0 + m).toFloat()
                    val rMote = moteSeeds[b + 3] * (0.45f + 0.65f * moteEnv)
                    Matrix.translateM(tempMatrix, 0, mx, my, mz)
                    Matrix.scaleM(tempMatrix, 0, rMote, rMote, rMote)
                } else {
                    Matrix.scaleM(tempMatrix, 0, 0f, 0f, 0f)
                }
                setEntityTransform(moteEntities[m], tempMatrix)
            }
        } finally {
            tm.commitLocalTransformTransaction()
        }

        // Aggiornamento uniform PBR in spazio lineare
        val mlR = srgbToLinear(state.mainLightColor.red)
        val mlG = srgbToLinear(state.mainLightColor.green)
        val mlB = srgbToLinear(state.mainLightColor.blue)

        val dlR = srgbToLinear(state.deepLightColor.red)
        val dlG = srgbToLinear(state.deepLightColor.green)
        val dlB = srgbToLinear(state.deepLightColor.blue)

        val sbR = srgbToLinear(state.skyBottomColor.red)
        val sbG = srgbToLinear(state.skyBottomColor.green)
        val sbB = srgbToLinear(state.skyBottomColor.blue)

        val stR = srgbToLinear(state.skyTopColor.red)
        val stG = srgbToLinear(state.skyTopColor.green)
        val stB = srgbToLinear(state.skyTopColor.blue)

        val olR = srgbToLinear(state.glassOutlineColor.red)
        val olG = srgbToLinear(state.glassOutlineColor.green)
        val olB = srgbToLinear(state.glassOutlineColor.blue)

        // Avanzamento continuo del tempo in Double con wrapping esatto su 420s (nessuno scatto dopo ore di sessione)
        if (lastPulseSeconds < 0f) {
            continuousWaveTimeSec = ZenWheelWaveProfile.advanceWrappedTime(0.0, state.pulseSeconds.toDouble())
        } else {
            var deltaPulse = state.pulseSeconds - lastPulseSeconds
            if (deltaPulse < -1800f) deltaPulse += 3600f
            if (deltaPulse > 0f && deltaPulse < 2.0f) {
                continuousWaveTimeSec = ZenWheelWaveProfile.advanceWrappedTime(continuousWaveTimeSec, deltaPulse.toDouble())
            }
        }
        lastPulseSeconds = state.pulseSeconds

        // Calcola la posizione camera nello spazio locale non scalato dello stagno (inverso di R_x(pitch) * R_y(yaw) * S(breath))
        val pitchRad = Math.toRadians(pitchDeg.toDouble())
        val yawRad = Math.toRadians(yawDeg.toDouble())
        val camDistLocal = 2.96 / breathScale.toDouble().coerceAtLeast(0.5)
        val camY1 = camDistLocal * sin(pitchRad)
        val camZ1 = camDistLocal * cos(pitchRad)
        val localCamX = (-camZ1 * sin(yawRad)).toFloat()
        val localCamY = camY1.toFloat()
        val localCamZ = (camZ1 * cos(yawRad)).toFloat()

        // Intensità speculare della goccia sullo stagno: 0 in idle/spenta, attenuata in pausa, piena in sessione attiva
        val dropletSpecularIntensity = if (state.isInitialState || awake <= 0.01f) {
            0.0f
        } else {
            val pauseScale = if (state.isRunning) 1.0f else 0.45f
            (awake * state.activeGlowBoost * pauseScale).coerceIn(0f, 1.35f)
        }

        pondInstance.setParameter("skyBottom", sbR, sbG, sbB)
        pondInstance.setParameter("skyTop", stR, stG, stB)
        pondInstance.setParameter("glassOutline", olR, olG, olB)
        pondInstance.setParameter("mainLight", mlR, mlG, mlB)
        pondInstance.setParameter("localCamPos", localCamX, localCamY, localCamZ)
        pondInstance.setParameter("dropletXY", dropletX, dropletY)
        pondInstance.setParameter("dropletIntensity", dropletSpecularIntensity)
        pondInstance.setParameter("waveTime", (continuousWaveTimeSec % ZenWheelWaveProfile.WAVE_PERIOD_SEC).toFloat())
        pondInstance.setParameter("breezeTime", (continuousWaveTimeSec % ZenWheelWaveProfile.BREEZE_PERIOD_SEC).toFloat())
        pondInstance.setParameter("awake", awake)
        pondInstance.setParameter("breathWave", breathWave)
        pondInstance.setParameter("startWave", state.startWave)
        pondInstance.setParameter("isInitial", if (state.isInitialState) 1.0f else 0.0f)
        pondInstance.setParameter("overtimeMix", if (state.isOvertime) 1.0f else 0.0f)

        ringInstance.setParameter("outlineColor", olR, olG, olB)
        ringInstance.setParameter("mainLight", mlR, mlG, mlB)
        ringInstance.setParameter("awake", awake)

        cardinalDewInstance.setParameter("outlineColor", olR, olG, olB)
        cardinalDewInstance.setParameter("mainLight", mlR, mlG, mlB)
        cardinalDewInstance.setParameter("awake", awake)

        minorDewInstance.setParameter("outlineColor", olR, olG, olB)
        minorDewInstance.setParameter("mainLight", mlR, mlG, mlB)
        minorDewInstance.setParameter("awake", awake)

        arcInstance.setParameter("mainLight", mlR, mlG, mlB)
        arcInstance.setParameter("deepLight", dlR, dlG, dlB)
        arcInstance.setParameter("awake", awake)
        arcInstance.setParameter("trailFade", if (isTrailMode) 1.0f else 0.0f)
        arcInstance.setParameter("glowBoost", state.activeGlowBoost)

        dropletInstance.setParameter("mainLight", mlR, mlG, mlB)
        dropletInstance.setParameter("outlineColor", olR, olG, olB)
        dropletInstance.setParameter("awake", awake)
        dropletInstance.setParameter("glowBoost", state.activeGlowBoost)

        haloInstance.setParameter("mainLight", mlR, mlG, mlB)
        haloInstance.setParameter("deepLight", dlR, dlG, dlB)
        haloInstance.setParameter("intensity", awake * state.activeGlowBoost)

        // La luce puntuale 3D segue la goccia e si bilancia con lo speculare analitico senza creare hot-spot bruciati
        val lm = engine.lightManager
        val pointInst = lm.getInstance(dropletPointLightEntity)
        if (pointInst != 0) {
            lm.setPosition(pointInst, dropletX * breathScale, dropletY * breathScale, dropletZ + 0.16f)
            lm.setColor(pointInst, mlR, mlG, mlB)
            lm.setIntensity(pointInst, 2.15f * dropletSpecularIntensity * dropletPulse)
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
            pondEntity,
            ringEntity,
            arcEntity,
            dropletEntity,
            haloEntity,
            rootEntity,
            keyLightEntity,
            rimLightEntity,
            dropletPointLightEntity
        )
        dewdropEntities.forEach { entities.add(it) }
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

        engine.destroyVertexBuffer(dynamicArcMesh.vertexBuffer)
        engine.destroyIndexBuffer(dynamicArcMesh.indexBuffer)

        engine.destroyMaterialInstance(pondInstance)
        engine.destroyMaterialInstance(ringInstance)
        engine.destroyMaterialInstance(cardinalDewInstance)
        engine.destroyMaterialInstance(minorDewInstance)
        engine.destroyMaterialInstance(arcInstance)
        engine.destroyMaterialInstance(dropletInstance)
        engine.destroyMaterialInstance(haloInstance)

        engine.destroyMaterial(pondMaterial)
        engine.destroyMaterial(ringMaterial)
        engine.destroyMaterial(arcMaterial)
        engine.destroyMaterial(dropletMaterial)
        engine.destroyMaterial(haloMaterial)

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
