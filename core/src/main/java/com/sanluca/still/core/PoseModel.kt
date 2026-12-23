package com.sanluca.still.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Punto normalizzato nello spazio bidimensionale [0f..1f] x [0f..1f]
 * con origine in alto a sinistra (compatibile direttamente con Compose Canvas).
 */
data class PosePoint(
    val x: Float,
    val y: Float
) {
    fun offset(dx: Float, dy: Float): PosePoint = PosePoint(
        x = (x + dx).coerceIn(0f, 1f),
        y = (y + dy).coerceIn(0f, 1f)
    )
}

/**
 * Catena articolare di un arto:
 * - Braccio: root = spalla, mid = gomito, end = mano, tip = null
 * - Gamba:   root = anca,   mid = ginocchio, end = caviglia, tip = punta piede
 */
data class PoseLimb(
    val root: PosePoint,
    val mid: PosePoint,
    val end: PosePoint,
    val tip: PosePoint? = null
) {
    fun points(): List<PosePoint> = if (tip != null) {
        listOf(root, mid, end, tip)
    } else {
        listOf(root, mid, end)
    }
}

/**
 * Silhouette anatomica 2D normalizzata con colonna vertebrale curva a 4 nodi
 * (bacino -> lombare -> torace -> spalle) e separazione di profondità (arti `far` vs `near`)
 * per viste di profilo e rotazione 3D proiettata del Rito 1.
 */
data class BodySilhouettePose(
    val pelvis: PosePoint,
    val lowerBack: PosePoint,
    val upperBack: PosePoint,
    val shoulders: PosePoint,
    val neck: PosePoint,
    val headCenter: PosePoint,
    val headRadius: Float,
    val farArm: PoseLimb,
    val nearArm: PoseLimb,
    val farLeg: PoseLimb,
    val nearLeg: PoseLimb,
    val groundY: Float,
    val farLayerAlpha: Float = 0.56f,
    val torsoWidthScale: Float = 0.78f
) {
    val spine: List<PosePoint>
        get() = listOf(pelvis, lowerBack, upperBack, shoulders)

    fun allPoints(): List<PosePoint> = buildList(22) {
        add(pelvis)
        add(lowerBack)
        add(upperBack)
        add(shoulders)
        add(neck)
        add(headCenter)
        addAll(farArm.points())
        addAll(nearArm.points())
        addAll(farLeg.points())
        addAll(nearLeg.points())
    }
}

object PoseLibrary {

    private const val DEFAULT_HEAD_RADIUS = 0.048f

    /**
     * Posa eretta neutra di recupero/pausa tra un rito e il successivo,
     * con lieve espansione toracica guidata da `breathWave` in [0f..1f].
     */
    fun neutralStandingPose(breathWave: Float = 0f): BodySilhouettePose {
        val breath = sanitizeUnit(breathWave)
        val chestLift = breath * 0.007f
        val armBreath = breath * 0.008f
        return BodySilhouettePose(
            pelvis = PosePoint(0.50f, 0.51f),
            lowerBack = PosePoint(0.50f, 0.43f - chestLift * 0.3f),
            upperBack = PosePoint(0.50f, 0.34f - chestLift * 0.7f),
            shoulders = PosePoint(0.50f, 0.26f - chestLift),
            neck = PosePoint(0.50f, 0.22f - chestLift),
            headCenter = PosePoint(0.50f, 0.165f - chestLift),
            headRadius = DEFAULT_HEAD_RADIUS,
            farArm = PoseLimb(
                root = PosePoint(0.455f, 0.27f - chestLift),
                mid = PosePoint(0.435f - armBreath, 0.39f),
                end = PosePoint(0.445f - armBreath * 0.5f, 0.51f)
            ),
            nearArm = PoseLimb(
                root = PosePoint(0.545f, 0.27f - chestLift),
                mid = PosePoint(0.565f + armBreath, 0.39f),
                end = PosePoint(0.555f + armBreath * 0.5f, 0.51f)
            ),
            farLeg = PoseLimb(
                root = PosePoint(0.475f, 0.515f),
                mid = PosePoint(0.470f, 0.675f),
                end = PosePoint(0.465f, 0.835f),
                tip = PosePoint(0.430f, 0.845f)
            ),
            nearLeg = PoseLimb(
                root = PosePoint(0.525f, 0.515f),
                mid = PosePoint(0.530f, 0.675f),
                end = PosePoint(0.535f, 0.835f),
                tip = PosePoint(0.570f, 0.845f)
            ),
            groundY = 0.85f,
            farLayerAlpha = 0.90f,
            torsoWidthScale = 0.96f
        )
    }

    /**
     * Posa tradizionale di riposo tra un Rito Tibetano e il successivo
     * (da *The Eye of Revelation*, 1939): in piedi eretti con le mani appoggiate
     * sui fianchi e respiro profondo, guidato da `breathWave` in [0f..1f].
     */
    fun restHandsOnHipsPose(breathWave: Float = 0f): BodySilhouettePose {
        val breath = sanitizeUnit(breathWave)
        val chestLift = breath * 0.008f
        val elbowFlare = breath * 0.010f
        return BodySilhouettePose(
            pelvis = PosePoint(0.50f, 0.51f),
            lowerBack = PosePoint(0.50f, 0.43f - chestLift * 0.35f),
            upperBack = PosePoint(0.50f, 0.34f - chestLift * 0.75f),
            shoulders = PosePoint(0.50f, 0.26f - chestLift),
            neck = PosePoint(0.50f, 0.22f - chestLift),
            headCenter = PosePoint(0.50f, 0.165f - chestLift),
            headRadius = DEFAULT_HEAD_RADIUS,
            farArm = PoseLimb(
                root = PosePoint(0.452f, 0.272f - chestLift),
                mid = PosePoint(0.365f - elbowFlare, 0.395f - chestLift * 0.4f),
                end = PosePoint(0.456f, 0.495f)
            ),
            nearArm = PoseLimb(
                root = PosePoint(0.548f, 0.272f - chestLift),
                mid = PosePoint(0.635f + elbowFlare, 0.395f - chestLift * 0.4f),
                end = PosePoint(0.544f, 0.495f)
            ),
            farLeg = PoseLimb(
                root = PosePoint(0.474f, 0.515f),
                mid = PosePoint(0.468f, 0.675f),
                end = PosePoint(0.464f, 0.835f),
                tip = PosePoint(0.428f, 0.846f)
            ),
            nearLeg = PoseLimb(
                root = PosePoint(0.526f, 0.515f),
                mid = PosePoint(0.532f, 0.675f),
                end = PosePoint(0.536f, 0.835f),
                tip = PosePoint(0.572f, 0.846f)
            ),
            groundY = 0.85f,
            farLayerAlpha = 0.92f,
            torsoWidthScale = 0.96f
        )
    }

    /**
     * Valuta la posa 2D normalizzata per uno qualsiasi dei 5 Riti Tibetani.
     * - Per Rito 1: `movementPhase` in [0f..1f] rappresenta l'angolo di rotazione oraria (0..360°).
     * - Per Riti 2..5: `movementPhase` in [0f..1f] interpola fra posa iniziale (0f) e picco (1f).
     */
    fun evaluateRitePose(rite: TibetanRite, movementPhase: Float): BodySilhouettePose {
        val phase = sanitizeUnit(movementPhase)
        return when (rite) {
            TibetanRite.RITE_1 -> evaluateRite1SpinPose(phase)
            TibetanRite.RITE_2 -> interpolatePose(RITE_2_START, RITE_2_PEAK, phase)
            TibetanRite.RITE_3 -> evaluateRite3Pose(phase)
            TibetanRite.RITE_4 -> evaluateRite4Pose(phase)
            TibetanRite.RITE_5 -> interpolatePose(RITE_5_START, RITE_5_PEAK, phase)
        }
    }

    /**
     * Rito 3 — In ginocchio (mento al petto -> spinta del bacino in avanti e arco dorsale aperto):
     * - Ginocchia, tibie e punte dei piedi puntate restano 100% fisse sul tappetino.
     * - Le cosce ruotano in avanti attorno alle ginocchia fisse guidando una chiara spinta del bacino.
     * - La colonna usa cinematica diretta a lunghezze fisse (arco fluido della testa senza effetto rotazione).
     * - Le mani restano ancorate sul retro delle cosce (sotto i glutei) con IK a 2 ossa.
     */
    private fun evaluateRite3Pose(tRaw: Float): BodySilhouettePose {
        val t = sanitizeUnit(tRaw)
        val groundY = 0.85f

        val nearKnee = PosePoint(0.450f, 0.836f)
        val nearAnkle = PosePoint(0.275f, 0.788f)
        val nearToe = PosePoint(0.270f, 0.844f)

        val farKnee = PosePoint(0.474f, 0.828f)
        val farAnkle = PosePoint(0.299f, 0.782f)
        val farToe = PosePoint(0.294f, 0.838f)

        val thighLen = 0.195f
        val thighAngle = lerpFloat(0f, 34f, t)
        val nearHip = stepFromUpDeg(nearKnee, thighLen, thighAngle)
        val farHip = stepFromUpDeg(farKnee, thighLen, thighAngle)

        val pelvis = PosePoint(
            x = (nearHip.x + farHip.x) * 0.5f,
            y = (nearHip.y + farHip.y) * 0.5f
        )

        val lowerBackAngle = lerpFloat(0f, 14f, t)
        val upperBackAngle = lerpFloat(2f, -10f, t)
        val shouldersAngle = lerpFloat(6f, -34f, t)
        val neckAngle = lerpFloat(36f, -58f, t)
        val headAngle = lerpFloat(58f, -78f, t)

        val lowerBack = stepFromUpDeg(pelvis, 0.088f, lowerBackAngle)
        val upperBack = stepFromUpDeg(lowerBack, 0.094f, upperBackAngle)
        val shoulders = stepFromUpDeg(upperBack, 0.084f, shouldersAngle)
        val neck = stepFromUpDeg(shoulders, 0.044f, neckAngle)
        val headCenter = stepFromUpDeg(neck, 0.056f, headAngle)

        val thighRad = thighAngle * (PI / 180.0)
        val backNormalX = -cos(thighRad).toFloat()
        val backNormalY = -sin(thighRad).toFloat()

        val nearHand = PosePoint(
            x = (nearKnee.x + (nearHip.x - nearKnee.x) * 0.80f + backNormalX * 0.026f).coerceIn(0.02f, 0.98f),
            y = (nearKnee.y + (nearHip.y - nearKnee.y) * 0.80f + backNormalY * 0.026f).coerceIn(0.02f, 0.98f)
        )
        val farHand = PosePoint(
            x = (farKnee.x + (farHip.x - farKnee.x) * 0.80f + backNormalX * 0.026f).coerceIn(0.02f, 0.98f),
            y = (farKnee.y + (farHip.y - farKnee.y) * 0.80f + backNormalY * 0.026f).coerceIn(0.02f, 0.98f)
        )

        val nearShoulder = shoulders.offset(-0.008f, 0.006f)
        val farShoulder = shoulders.offset(0.012f, -0.006f)

        val nearElbow = solveTwoBoneIk(nearShoulder, nearHand, upperLen = 0.165f, lowerLen = 0.155f, preferMinX = true)
        val farElbow = solveTwoBoneIk(farShoulder, farHand, upperLen = 0.165f, lowerLen = 0.155f, preferMinX = true)

        return BodySilhouettePose(
            pelvis = pelvis,
            lowerBack = lowerBack,
            upperBack = upperBack,
            shoulders = shoulders,
            neck = neck,
            headCenter = headCenter,
            headRadius = DEFAULT_HEAD_RADIUS,
            farArm = PoseLimb(root = farShoulder, mid = farElbow, end = farHand),
            nearArm = PoseLimb(root = nearShoulder, mid = nearElbow, end = nearHand),
            farLeg = PoseLimb(root = farHip, mid = farKnee, end = farAnkle, tip = farToe),
            nearLeg = PoseLimb(root = nearHip, mid = nearKnee, end = nearAnkle, tip = nearToe),
            groundY = groundY,
            farLayerAlpha = 0.50f,
            torsoWidthScale = 0.66f
        )
    }

    /**
     * Rito 4 — Seduto con gambe tese -> Tavolo inverso (Ponte):
     * - Mani e caviglie restano ancorate sul tappetino per l'intero arco di movimento.
     * - Il busto ruota attorno alle spalle mantenendo lunghezze vertebrali costanti.
     * - Ginocchia risolte tramite IK a 2 ossa tra anca e caviglia fissa fino al tavolo a 90°.
     */
    private fun evaluateRite4Pose(tRaw: Float): BodySilhouettePose {
        val t = sanitizeUnit(tRaw)
        val groundY = 0.84f

        val nearHand = PosePoint(0.362f, 0.826f)
        val farHand = PosePoint(0.342f, 0.814f)

        val nearAnkle = PosePoint(0.760f, 0.818f)
        val farAnkle = PosePoint(0.742f, 0.806f)

        // Piedi: a t=0 punte rivolte verso l'alto (seduto), a t=1 piante ben appoggiate a terra
        val toeAngleFromRightDeg = lerpFloat(-55f, 10f, t)
        val footLen = 0.056f
        val nearToe = stepFromRightDeg(nearAnkle, footLen, toeAngleFromRightDeg)
        val farToe = stepFromRightDeg(farAnkle, footLen, toeAngleFromRightDeg)

        // Braccia ancorate alle mani fisse a terra: spalle ruotano leggermente all'indietro
        val armAngleFromUpDeg = lerpFloat(0f, -5f, t)
        val armTotalLen = lerpFloat(0.262f, 0.250f, t)
        val nearShoulder = stepFromUpDeg(nearHand, armTotalLen, armAngleFromUpDeg)
        val farShoulder = stepFromUpDeg(farHand, armTotalLen, armAngleFromUpDeg)

        val nearElbow = PosePoint(
            x = (nearShoulder.x + nearHand.x) * 0.5f - 0.004f,
            y = (nearShoulder.y + nearHand.y) * 0.5f
        )
        val farElbow = PosePoint(
            x = (farShoulder.x + farHand.x) * 0.5f - 0.004f,
            y = (farShoulder.y + farHand.y) * 0.5f
        )

        val shoulders = PosePoint(
            x = (nearShoulder.x + farShoulder.x) * 0.5f,
            y = (nearShoulder.y + farShoulder.y) * 0.5f
        )

        // Colonna a lunghezze fisse dalle spalle al bacino: da verticale in giù (+90°) a tavolo orizzontale (+5°)
        val upperAngle = lerpFloat(90f, 3f, t)
        val lowerAngle = lerpFloat(90f, 5f, t)
        val pelvisAngle = lerpFloat(90f, 7f, t)

        val upperBack = stepFromRightDeg(shoulders, 0.080f, upperAngle)
        val lowerBack = stepFromRightDeg(upperBack, 0.082f, lowerAngle)
        val pelvis = stepFromRightDeg(lowerBack, 0.082f, pelvisAngle)

        // Collo e testa: da mento allo sterno (+32°/+56°) ad apertura dolce indietro (-94°/-108°)
        val neckAngle = lerpFloat(32f, -94f, t)
        val headAngle = lerpFloat(56f, -108f, t)
        val neck = stepFromUpDeg(shoulders, 0.044f, neckAngle)
        val headCenter = stepFromUpDeg(neck, 0.056f, headAngle)

        val nearHip = pelvis.offset(0.010f, 0.004f)
        val farHip = pelvis.offset(-0.010f, -0.006f)

        val nearKnee = solveTwoBoneIk(nearHip, nearAnkle, upperLen = 0.202f, lowerLen = 0.200f, preferMinY = true)
        val farKnee = solveTwoBoneIk(farHip, farAnkle, upperLen = 0.202f, lowerLen = 0.200f, preferMinY = true)

        return BodySilhouettePose(
            pelvis = pelvis,
            lowerBack = lowerBack,
            upperBack = upperBack,
            shoulders = shoulders,
            neck = neck,
            headCenter = headCenter,
            headRadius = DEFAULT_HEAD_RADIUS,
            farArm = PoseLimb(root = farShoulder, mid = farElbow, end = farHand),
            nearArm = PoseLimb(root = nearShoulder, mid = nearElbow, end = nearHand),
            farLeg = PoseLimb(root = farHip, mid = farKnee, end = farAnkle, tip = farToe),
            nearLeg = PoseLimb(root = nearHip, mid = nearKnee, end = nearAnkle, tip = nearToe),
            groundY = groundY,
            farLayerAlpha = 0.54f,
            torsoWidthScale = 0.74f
        )
    }

    /** Avanza di [length] partendo da [origin] con angolo in gradi rispetto alla verticale verso l'alto (0°=su, +=destra). */
    private fun stepFromUpDeg(origin: PosePoint, length: Float, angleDegFromUp: Float): PosePoint {
        val rad = angleDegFromUp * (PI / 180.0)
        return PosePoint(
            x = (origin.x + length * sin(rad).toFloat()).coerceIn(0f, 1f),
            y = (origin.y - length * cos(rad).toFloat()).coerceIn(0f, 1f)
        )
    }

    /** Avanza di [length] partendo da [origin] con angolo in gradi rispetto all'asse +X (0°=destra, +90°=giù). */
    private fun stepFromRightDeg(origin: PosePoint, length: Float, angleDegFromRight: Float): PosePoint {
        val rad = angleDegFromRight * (PI / 180.0)
        return PosePoint(
            x = (origin.x + length * cos(rad).toFloat()).coerceIn(0f, 1f),
            y = (origin.y + length * sin(rad).toFloat()).coerceIn(0f, 1f)
        )
    }

    /**
     * Risolve il giunto intermedio (gomito o ginocchio) di una catena a 2 ossa tra [root] e [target].
     * Sceglie la soluzione coerente con la piega anatomica (`preferMinX` per gomiti indietro, `preferMinY` per ginocchia in alto).
     */
    private fun solveTwoBoneIk(
        root: PosePoint,
        target: PosePoint,
        upperLen: Float,
        lowerLen: Float,
        preferMinX: Boolean = false,
        preferMinY: Boolean = false
    ): PosePoint {
        val dx = target.x - root.x
        val dy = target.y - root.y
        val maxReach = (upperLen + lowerLen) * 0.996f
        val minReach = abs(upperLen - lowerLen).coerceAtLeast(0.01f)
        val dist = hypot(dx, dy).coerceIn(minReach, maxReach)
        val a = ((upperLen * upperLen - lowerLen * lowerLen + dist * dist) / (2f * dist))
            .coerceIn(0f, upperLen)
        val h = sqrt((upperLen * upperLen - a * a).coerceAtLeast(0f))
        val ux = dx / dist
        val uy = dy / dist
        val midX = root.x + a * ux
        val midY = root.y + a * uy

        val p1 = PosePoint(
            x = (midX - h * uy).coerceIn(0f, 1f),
            y = (midY + h * ux).coerceIn(0f, 1f)
        )
        val p2 = PosePoint(
            x = (midX + h * uy).coerceIn(0f, 1f),
            y = (midY - h * ux).coerceIn(0f, 1f)
        )
        return when {
            preferMinX -> if (p1.x <= p2.x) p1 else p2
            preferMinY -> if (p1.y <= p2.y) p1 else p2
            else -> p1
        }
    }

    /**
     * Rito 1 — Rotazione oraria in piedi con braccia aperte:
     * proiezione ortografica con separazione dinamica profondità (`far` dietro, `near` davanti)
     * e leggero restringimento prospettico del busto durante il giro.
     */
    private fun evaluateRite1SpinPose(spinFraction: Float): BodySilhouettePose {
        val angle = sanitizeUnit(spinFraction).toDouble() * 2.0 * PI
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()
        val absCos = abs(cosA)

        val shoulderHalf = 0.052f * cosA
        val elbowReach = 0.165f * cosA
        val handReach = 0.285f * cosA
        val depthLift = 0.014f * sinA
        val stanceHalf = 0.042f * cosA
        val footTipHalf = 0.072f * cosA

        val rightArm = PoseLimb(
            root = PosePoint((0.50f + shoulderHalf).coerceIn(0.08f, 0.92f), 0.27f + depthLift * 0.2f),
            mid = PosePoint((0.50f + elbowReach).coerceIn(0.08f, 0.92f), 0.282f + depthLift * 0.6f),
            end = PosePoint((0.50f + handReach).coerceIn(0.08f, 0.92f), 0.275f + depthLift)
        )
        val leftArm = PoseLimb(
            root = PosePoint((0.50f - shoulderHalf).coerceIn(0.08f, 0.92f), 0.27f - depthLift * 0.2f),
            mid = PosePoint((0.50f - elbowReach).coerceIn(0.08f, 0.92f), 0.282f - depthLift * 0.6f),
            end = PosePoint((0.50f - handReach).coerceIn(0.08f, 0.92f), 0.275f - depthLift)
        )

        val rightLeg = PoseLimb(
            root = PosePoint((0.50f + stanceHalf * 0.7f).coerceIn(0.10f, 0.90f), 0.515f),
            mid = PosePoint((0.50f + stanceHalf * 0.9f).coerceIn(0.10f, 0.90f), 0.675f + depthLift * 0.25f),
            end = PosePoint((0.50f + stanceHalf).coerceIn(0.10f, 0.90f), 0.835f + depthLift * 0.35f),
            tip = PosePoint((0.50f + footTipHalf).coerceIn(0.10f, 0.90f), 0.845f + depthLift * 0.35f)
        )
        val leftLeg = PoseLimb(
            root = PosePoint((0.50f - stanceHalf * 0.7f).coerceIn(0.10f, 0.90f), 0.515f),
            mid = PosePoint((0.50f - stanceHalf * 0.9f).coerceIn(0.10f, 0.90f), 0.675f - depthLift * 0.25f),
            end = PosePoint((0.50f - stanceHalf).coerceIn(0.10f, 0.90f), 0.835f - depthLift * 0.35f),
            tip = PosePoint((0.50f - footTipHalf).coerceIn(0.10f, 0.90f), 0.845f - depthLift * 0.35f)
        )

        val rightIsNear = sinA >= 0f
        return BodySilhouettePose(
            pelvis = PosePoint(0.50f, 0.51f),
            lowerBack = PosePoint(0.50f, 0.43f),
            upperBack = PosePoint(0.50f, 0.34f),
            shoulders = PosePoint(0.50f, 0.26f),
            neck = PosePoint(0.50f, 0.22f),
            headCenter = PosePoint(0.50f, 0.165f),
            headRadius = DEFAULT_HEAD_RADIUS,
            farArm = if (rightIsNear) leftArm else rightArm,
            nearArm = if (rightIsNear) rightArm else leftArm,
            farLeg = if (rightIsNear) leftLeg else rightLeg,
            nearLeg = if (rightIsNear) rightLeg else leftLeg,
            groundY = 0.85f,
            farLayerAlpha = (0.54f + 0.32f * absCos).coerceIn(0.50f, 0.90f),
            torsoWidthScale = (0.66f + 0.34f * absCos).coerceIn(0.65f, 1.0f)
        )
    }

    /**
     * Interpola fluidamente due pose anatomiche:
     * - Colonna vertebrale e testa: interpolazione morbida in spazio normalizzato.
     * - Arti (`farArm`, `nearArm`, `farLeg`, `nearLeg`): interpolazione angolare delle ossa
     *   (angolo minimo + lunghezza osso) attorno al giunto padre, per evitare accorciamenti
     *   artificiali durante rotazioni ampie (es. sollevamento gambe 90° nel Rito 2).
     */
    fun interpolatePose(
        start: BodySilhouettePose,
        end: BodySilhouettePose,
        rawT: Float
    ): BodySilhouettePose {
        val t = sanitizeUnit(rawT)
        return BodySilhouettePose(
            pelvis = lerpPoint(start.pelvis, end.pelvis, t),
            lowerBack = lerpPoint(start.lowerBack, end.lowerBack, t),
            upperBack = lerpPoint(start.upperBack, end.upperBack, t),
            shoulders = lerpPoint(start.shoulders, end.shoulders, t),
            neck = lerpPoint(start.neck, end.neck, t),
            headCenter = lerpPoint(start.headCenter, end.headCenter, t),
            headRadius = lerpFloat(start.headRadius, end.headRadius, t),
            farArm = interpolateLimbAngular(start.farArm, end.farArm, t),
            nearArm = interpolateLimbAngular(start.nearArm, end.nearArm, t),
            farLeg = interpolateLimbAngular(start.farLeg, end.farLeg, t),
            nearLeg = interpolateLimbAngular(start.nearLeg, end.nearLeg, t),
            groundY = lerpFloat(start.groundY, end.groundY, t),
            farLayerAlpha = lerpFloat(start.farLayerAlpha, end.farLayerAlpha, t),
            torsoWidthScale = lerpFloat(start.torsoWidthScale, end.torsoWidthScale, t)
        )
    }

    private fun interpolateLimbAngular(
        start: PoseLimb,
        end: PoseLimb,
        t: Float
    ): PoseLimb {
        val root = lerpPoint(start.root, end.root, t)
        val mid = interpolateBoneEndpoint(
            parent = root,
            startParent = start.root,
            startChild = start.mid,
            endParent = end.root,
            endChild = end.mid,
            t = t
        )
        val endPoint = interpolateBoneEndpoint(
            parent = mid,
            startParent = start.mid,
            startChild = start.end,
            endParent = end.mid,
            endChild = end.end,
            t = t
        )
        val tip = if (start.tip != null && end.tip != null) {
            interpolateBoneEndpoint(
                parent = endPoint,
                startParent = start.end,
                startChild = start.tip,
                endParent = end.end,
                endChild = end.tip,
                t = t
            )
        } else {
            null
        }
        return PoseLimb(root = root, mid = mid, end = endPoint, tip = tip)
    }

    private fun interpolateBoneEndpoint(
        parent: PosePoint,
        startParent: PosePoint,
        startChild: PosePoint,
        endParent: PosePoint,
        endChild: PosePoint,
        t: Float
    ): PosePoint {
        val sdx = (startChild.x - startParent.x).toDouble()
        val sdy = (startChild.y - startParent.y).toDouble()
        val edx = (endChild.x - endParent.x).toDouble()
        val edy = (endChild.y - endParent.y).toDouble()

        val startLen = hypot(sdx, sdy)
        val endLen = hypot(edx, edy)
        if (startLen < 1e-5 && endLen < 1e-5) {
            return parent
        }

        val startAngle = if (startLen < 1e-5) atan2(edy, edx) else atan2(sdy, sdx)
        val endAngle = if (endLen < 1e-5) startAngle else atan2(edy, edx)

        var delta = endAngle - startAngle
        while (delta > PI) delta -= 2.0 * PI
        while (delta < -PI) delta += 2.0 * PI

        val angle = startAngle + delta * t.toDouble()
        val length = startLen + (endLen - startLen) * t.toDouble()

        val x = (parent.x + length * cos(angle)).toFloat().coerceIn(0f, 1f)
        val y = (parent.y + length * sin(angle)).toFloat().coerceIn(0f, 1f)
        return PosePoint(x, y)
    }

    private fun lerpFloat(a: Float, b: Float, t: Float): Float {
        val safeA = if (a.isFinite()) a else 0f
        val safeB = if (b.isFinite()) b else safeA
        return safeA + (safeB - safeA) * t
    }

    private fun lerpPoint(a: PosePoint, b: PosePoint, t: Float): PosePoint = PosePoint(
        x = lerpFloat(a.x, b.x, t).coerceIn(0f, 1f),
        y = lerpFloat(a.y, b.y, t).coerceIn(0f, 1f)
    )

    private fun sanitizeUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

    // --- RITO 2: Supino -> Sollevamento gambe a 90° e mento allo sterno ---

    private val RITE_2_START = BodySilhouettePose(
        pelvis = PosePoint(0.495f, 0.790f),
        lowerBack = PosePoint(0.415f, 0.785f),
        upperBack = PosePoint(0.335f, 0.788f),
        shoulders = PosePoint(0.255f, 0.788f),
        neck = PosePoint(0.215f, 0.784f),
        headCenter = PosePoint(0.160f, 0.770f),
        headRadius = DEFAULT_HEAD_RADIUS,
        farArm = PoseLimb(
            root = PosePoint(0.255f, 0.775f),
            mid = PosePoint(0.375f, 0.788f),
            end = PosePoint(0.495f, 0.794f)
        ),
        nearArm = PoseLimb(
            root = PosePoint(0.265f, 0.796f),
            mid = PosePoint(0.385f, 0.808f),
            end = PosePoint(0.505f, 0.812f)
        ),
        farLeg = PoseLimb(
            root = PosePoint(0.490f, 0.778f),
            mid = PosePoint(0.652f, 0.782f),
            end = PosePoint(0.815f, 0.782f),
            tip = PosePoint(0.848f, 0.742f)
        ),
        nearLeg = PoseLimb(
            root = PosePoint(0.500f, 0.794f),
            mid = PosePoint(0.665f, 0.796f),
            end = PosePoint(0.830f, 0.796f),
            tip = PosePoint(0.865f, 0.754f)
        ),
        groundY = 0.83f,
        farLayerAlpha = 0.54f,
        torsoWidthScale = 0.76f
    )

    private val RITE_2_PEAK = BodySilhouettePose(
        pelvis = PosePoint(0.495f, 0.792f),
        lowerBack = PosePoint(0.415f, 0.794f),
        upperBack = PosePoint(0.335f, 0.772f),
        shoulders = PosePoint(0.268f, 0.722f),
        neck = PosePoint(0.238f, 0.674f),
        headCenter = PosePoint(0.246f, 0.618f),
        headRadius = DEFAULT_HEAD_RADIUS,
        farArm = PoseLimb(
            root = PosePoint(0.268f, 0.735f),
            mid = PosePoint(0.382f, 0.784f),
            end = PosePoint(0.500f, 0.796f)
        ),
        nearArm = PoseLimb(
            root = PosePoint(0.278f, 0.752f),
            mid = PosePoint(0.392f, 0.802f),
            end = PosePoint(0.510f, 0.812f)
        ),
        farLeg = PoseLimb(
            root = PosePoint(0.486f, 0.782f),
            mid = PosePoint(0.484f, 0.620f),
            end = PosePoint(0.484f, 0.456f),
            tip = PosePoint(0.526f, 0.436f)
        ),
        nearLeg = PoseLimb(
            root = PosePoint(0.500f, 0.794f),
            mid = PosePoint(0.500f, 0.630f),
            end = PosePoint(0.500f, 0.464f),
            tip = PosePoint(0.545f, 0.444f)
        ),
        groundY = 0.83f,
        farLayerAlpha = 0.54f,
        torsoWidthScale = 0.76f
    )

    // --- RITO 5: Cane a testa in su (Urdhva Mukha) -> Cane a testa in giù (Adho Mukha) ---

    private val RITE_5_START = BodySilhouettePose(
        pelvis = PosePoint(0.445f, 0.744f),
        lowerBack = PosePoint(0.368f, 0.712f),
        upperBack = PosePoint(0.296f, 0.654f),
        shoulders = PosePoint(0.236f, 0.586f),
        neck = PosePoint(0.214f, 0.542f),
        headCenter = PosePoint(0.194f, 0.488f),
        headRadius = DEFAULT_HEAD_RADIUS,
        farArm = PoseLimb(
            root = PosePoint(0.226f, 0.584f),
            mid = PosePoint(0.212f, 0.698f),
            end = PosePoint(0.198f, 0.814f)
        ),
        nearArm = PoseLimb(
            root = PosePoint(0.242f, 0.594f),
            mid = PosePoint(0.228f, 0.710f),
            end = PosePoint(0.214f, 0.826f)
        ),
        farLeg = PoseLimb(
            root = PosePoint(0.438f, 0.734f),
            mid = PosePoint(0.602f, 0.774f),
            end = PosePoint(0.768f, 0.782f),
            tip = PosePoint(0.798f, 0.818f)
        ),
        nearLeg = PoseLimb(
            root = PosePoint(0.448f, 0.748f),
            mid = PosePoint(0.616f, 0.786f),
            end = PosePoint(0.784f, 0.792f),
            tip = PosePoint(0.814f, 0.830f)
        ),
        groundY = 0.84f,
        farLayerAlpha = 0.54f,
        torsoWidthScale = 0.76f
    )

    private val RITE_5_PEAK = BodySilhouettePose(
        pelvis = PosePoint(0.540f, 0.486f),
        lowerBack = PosePoint(0.482f, 0.542f),
        upperBack = PosePoint(0.424f, 0.598f),
        shoulders = PosePoint(0.366f, 0.654f),
        neck = PosePoint(0.340f, 0.684f),
        headCenter = PosePoint(0.312f, 0.722f),
        headRadius = DEFAULT_HEAD_RADIUS,
        farArm = PoseLimb(
            root = PosePoint(0.354f, 0.646f),
            mid = PosePoint(0.276f, 0.730f),
            end = PosePoint(0.198f, 0.814f)
        ),
        nearArm = PoseLimb(
            root = PosePoint(0.368f, 0.658f),
            mid = PosePoint(0.290f, 0.742f),
            end = PosePoint(0.214f, 0.826f)
        ),
        farLeg = PoseLimb(
            root = PosePoint(0.528f, 0.480f),
            mid = PosePoint(0.640f, 0.630f),
            end = PosePoint(0.748f, 0.800f),
            tip = PosePoint(0.718f, 0.820f)
        ),
        nearLeg = PoseLimb(
            root = PosePoint(0.542f, 0.490f),
            mid = PosePoint(0.656f, 0.642f),
            end = PosePoint(0.766f, 0.812f),
            tip = PosePoint(0.736f, 0.832f)
        ),
        groundY = 0.84f,
        farLayerAlpha = 0.54f,
        torsoWidthScale = 0.76f
    )
}
