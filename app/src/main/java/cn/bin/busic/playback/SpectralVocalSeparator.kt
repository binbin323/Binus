package cn.bin.busic.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-dependency, zero-allocation-per-hop real-time STFT spectral vocal / accompaniment separator.
 *
 * Algorithm:
 * - 2048-point STFT with 75% overlap (hop = 512, periodic Sqrt-Hann window -> exact COLA unity).
 * - 2-for-1 real stereo FFT packing (1 forward FFT + 1 inverse FFT per hop).
 * - Smoothed cross-spectral Wiener center-coherence ratio (`max(0, P_mid - P_side) / P_mid`).
 *   Side suppression is restricted to the estimated vocal share rather than dropping all stereo information.
 * - Two direction-specific masks, picked by the sign of `vocalGain - accompanimentGain`:
 *   - Accompaniment direction: an aggressive mid mask (`ratio^0.7`, band up to 16 kHz) plus a
 *     side-channel vocal estimate, so the vocal's stereo part (reverb, widening, delays) is
 *     removed together with its dry centre. A separate, non-feedback mid-tail mask catches
 *     diffuse centre reverb after its L/R coherence drops.
 *   - Vocal direction: a conservative mid mask (`ratio^1.5`) gated by the pan gain of the
 *     dominant coherent source, so partially panned instruments are not kept as "vocals".
 * - Raised-cosine frequency band envelopes protect sub-bass & kick drums (<130 Hz).
 * - Lightweight broadband transient guard so center-panned snare hits retain punch.
 * - Asymmetric attack/release mask smoothing reduces watery "musical noise" artifacts.
 *   All temporal coefficients are sample-rate adjusted to retain the 44.1 kHz time constants.
 *
 * Parameters were tuned on the MUSDB18 7 s train excerpts and checked on the test excerpts.
 *
 * Algorithmic latency: `FFT_SIZE` samples (~46 ms at 44.1 kHz, ~43 ms at 48 kHz).
 */
class SpectralVocalSeparator(sampleRateHz: Int = 44_100) {

    companion object {
        const val FFT_SIZE = 2048
        const val LOG2_N = 11
        const val HOP_SIZE = 512
        const val NUM_BINS = FFT_SIZE / 2 + 1 // 1025

        private const val EPS = 1e-10f
        private const val STAT_ALPHA = 0.65f     // fast cross-spectral power smoothing (~16ms)
        private const val MASK_ATTACK = 0.68f    // fast vocal lock-on (~14ms)
        private const val MASK_RELEASE = 0.36f   // smooth vocal tail (~30ms)
        private const val ACC_MASK_POWER = 0.7f  // <1: removes vocal-dominant bins more fully
        private const val VOCAL_MASK_POWER = 1.5f // >1: keeps only clearly centred bins

        // Vocal-direction pan gate: full pass within 1 dB of centre, closed beyond 4 dB
        private const val PAN_GATE_START_DB = 1f
        private const val PAN_GATE_END_DB = 4f

        // Side-channel vocal model: P_sideVocal = DIRECT * P_vocal + TAIL * reverbTail(P_vocal)
        private const val SIDE_DIRECT_RATIO = 0.3f
        private const val SIDE_TAIL_RATIO = 0.6f
        private const val MID_TAIL_RATIO = 0.6f   // keep suppressing diffuse centre reverb after the dry vocal ends
        private const val SIDE_TAIL_DECAY = 0.95f  // per hop (~0.26 s energy time constant)
        private const val SIDE_ATTACK = 0.7f
        private const val SIDE_RELEASE = 0.4f

        // Shared immutable lookup tables (computed once for all instances)
        private val bitRev = IntArray(FFT_SIZE).also { tbl ->
            for (i in 0 until FFT_SIZE) {
                var r = 0
                var x = i
                for (b in 0 until LOG2_N) {
                    r = (r shl 1) or (x and 1)
                    x = x ushr 1
                }
                tbl[i] = r
            }
        }

        private val twiddleCos = FloatArray(FFT_SIZE / 2).also { tbl ->
            for (k in 0 until FFT_SIZE / 2) {
                tbl[k] = cos(-2.0 * PI * k / FFT_SIZE).toFloat()
            }
        }

        private val twiddleSin = FloatArray(FFT_SIZE / 2).also { tbl ->
            for (k in 0 until FFT_SIZE / 2) {
                tbl[k] = sin(-2.0 * PI * k / FFT_SIZE).toFloat()
            }
        }

        // Periodic Sqrt-Hann window: sum of 4 overlapped w^2 at hop=512 equals EXACTLY 2.0
        private val sqrtHann = FloatArray(FFT_SIZE).also { w ->
            for (n in 0 until FFT_SIZE) {
                val hann = 0.5 * (1.0 - cos(2.0 * PI * n / FFT_SIZE))
                w[n] = sqrt(hann.coerceAtLeast(0.0)).toFloat()
            }
        }
    }

    var sampleRate: Int = sampleRateHz.coerceIn(8_000, 192_000)
        private set

    // Sliding input frame & overlap-add output buffers
    private val inBufL = FloatArray(FFT_SIZE)
    private val inBufR = FloatArray(FFT_SIZE)
    private val olaBufL = FloatArray(FFT_SIZE)
    private val olaBufR = FloatArray(FFT_SIZE)
    private var hopCursor = 0

    // Reusable FFT work buffers (packed Z = L + j*R)
    private val fftRe = FloatArray(FFT_SIZE)
    private val fftIm = FloatArray(FFT_SIZE)

    // Per-bin spectral statistics & envelopes
    private val vocalBandWeight = FloatArray(NUM_BINS)
    private val accBandWeight = FloatArray(NUM_BINS)
    private val rawPm = FloatArray(NUM_BINS)
    private val rawPs = FloatArray(NUM_BINS)
    private val rawDiff = FloatArray(NUM_BINS) // |R|^2 - |L|^2
    private val smoothPm = FloatArray(NUM_BINS)
    private val smoothPs = FloatArray(NUM_BINS)
    private val smoothDiff = FloatArray(NUM_BINS)
    private val runningMagM = FloatArray(NUM_BINS)
    private val smoothAccMask = FloatArray(NUM_BINS)
    private val smoothVocalMask = FloatArray(NUM_BINS)
    private val vocalPowerTail = FloatArray(NUM_BINS)
    private val smoothMidTailGain = FloatArray(NUM_BINS)
    private val smoothSideGain = FloatArray(NUM_BINS)

    // Precomputed snare-band bin bounds
    private var snareLoBin = 12
    private var snareHiBin = 280

    // Coefficients below are calibrated at 44.1 kHz; preserve their time constants at other rates.
    private var statAlpha = STAT_ALPHA
    private var maskAttack = MASK_ATTACK
    private var maskRelease = MASK_RELEASE
    private var sideAttack = SIDE_ATTACK
    private var sideRelease = SIDE_RELEASE
    private var sideTailDecay = SIDE_TAIL_DECAY
    private var magnitudeDecay = 0.72f
    private var faderAlpha = 0.45f

    // Smoothed real-time faders (updated per hop for zipper-free mixing)
    private var curVocalGain = 1f
    private var curAccGain = 1f

    init {
        configure(sampleRate)
    }

    fun configure(newSampleRate: Int) {
        sampleRate = newSampleRate.coerceIn(8_000, 192_000)
        val hopTimeRatio = 44_100f / sampleRate
        fun decayAtRate(decay: Float) = decay.pow(hopTimeRatio)
        statAlpha = 1f - decayAtRate(1f - STAT_ALPHA)
        maskAttack = 1f - decayAtRate(1f - MASK_ATTACK)
        maskRelease = 1f - decayAtRate(1f - MASK_RELEASE)
        sideAttack = 1f - decayAtRate(1f - SIDE_ATTACK)
        sideRelease = 1f - decayAtRate(1f - SIDE_RELEASE)
        sideTailDecay = decayAtRate(SIDE_TAIL_DECAY)
        magnitudeDecay = decayAtRate(0.72f)
        faderAlpha = 1f - decayAtRate(1f - 0.45f)
        rebuildBandWeights()
        reset()
    }

    fun reset() {
        inBufL.fill(0f)
        inBufR.fill(0f)
        olaBufL.fill(0f)
        olaBufR.fill(0f)
        smoothPm.fill(0f)
        smoothPs.fill(0f)
        smoothDiff.fill(0f)
        runningMagM.fill(0f)
        smoothAccMask.fill(0f)
        smoothVocalMask.fill(0f)
        vocalPowerTail.fill(0f)
        smoothMidTailGain.fill(0f)
        smoothSideGain.fill(0f)
        hopCursor = 0
    }

    fun setGainsImmediate(vocalGain: Float, accompanimentGain: Float) {
        curVocalGain = vocalGain.coerceIn(0f, 1.5f)
        curAccGain = accompanimentGain.coerceIn(0f, 1.5f)
    }

    val latencyMs: Int
        get() = ((FFT_SIZE * 1000L) / sampleRate.coerceAtLeast(1)).toInt()

    /**
     * Processes `frameCount` interleaved stereo float frames in-place (`samples.size >= frameCount * 2`).
     */
    fun processStereoInterleaved(
        samples: FloatArray,
        frameCount: Int,
        targetVocalGain: Float,
        targetAccGain: Float
    ) {
        val clampedVoc = targetVocalGain.coerceIn(0f, 1.5f)
        val clampedAcc = targetAccGain.coerceIn(0f, 1.5f)
        val writeBase = FFT_SIZE - HOP_SIZE

        for (i in 0 until frameCount) {
            val idx = i shl 1
            val inL = samples[idx]
            val inR = samples[idx + 1]

            // Read previously synthesized COLA output for this sample
            samples[idx] = olaBufL[hopCursor].coerceIn(-1f, 1f)
            samples[idx + 1] = olaBufR[hopCursor].coerceIn(-1f, 1f)

            // Queue incoming sample at the tail of the analysis window
            inBufL[writeBase + hopCursor] = inL
            inBufR[writeBase + hopCursor] = inR
            hopCursor++

            if (hopCursor == HOP_SIZE) {
                processHop(clampedVoc, clampedAcc)
                hopCursor = 0
            }
        }
    }

    /**
     * Processes one stereo sample pair and writes separated `(outL, outR)` into [outPair] (`FloatArray(2)`).
     */
    fun processStereoSample(
        inL: Float,
        inR: Float,
        targetVocalGain: Float,
        targetAccGain: Float,
        outPair: FloatArray
    ) {
        val writeBase = FFT_SIZE - HOP_SIZE
        outPair[0] = olaBufL[hopCursor].coerceIn(-1f, 1f)
        outPair[1] = olaBufR[hopCursor].coerceIn(-1f, 1f)

        inBufL[writeBase + hopCursor] = inL
        inBufR[writeBase + hopCursor] = inR
        hopCursor++

        if (hopCursor == HOP_SIZE) {
            processHop(targetVocalGain.coerceIn(0f, 1.5f), targetAccGain.coerceIn(0f, 1.5f))
            hopCursor = 0
        }
    }

    private fun processHop(targetVocalGain: Float, targetAccGain: Float) {
        // 1. Shift OLA buffer left by HOP_SIZE and zero-fill fresh tail
        System.arraycopy(olaBufL, HOP_SIZE, olaBufL, 0, FFT_SIZE - HOP_SIZE)
        System.arraycopy(olaBufR, HOP_SIZE, olaBufR, 0, FFT_SIZE - HOP_SIZE)
        olaBufL.fill(0f, FFT_SIZE - HOP_SIZE, FFT_SIZE)
        olaBufR.fill(0f, FFT_SIZE - HOP_SIZE, FFT_SIZE)

        // 2. Smooth fader transitions across hops (~20ms smooth response)
        curVocalGain += (targetVocalGain - curVocalGain) * faderAlpha
        curAccGain += (targetAccGain - curAccGain) * faderAlpha
        val gVoc = curVocalGain
        val gAcc = curAccGain
        val deltaGain = gVoc - gAcc

        // 3. Window & pack L (real) + j*R (imag) into one complex 2048-pt FFT
        for (n in 0 until FFT_SIZE) {
            val w = sqrtHann[n]
            fftRe[n] = inBufL[n] * w
            fftIm[n] = inBufR[n] * w
        }
        fft2048(fftRe, fftIm, inverse = false)

        // 4. First spectral pass: compute per-bin Mid & Side instantaneous powers + broadband onset flux
        var fluxAcc = 0f
        var activeSnareBins = 0
        for (k in 0 until NUM_BINS) {
            val lRe: Float
            val lIm: Float
            val rRe: Float
            val rIm: Float
            if (k == 0 || k == FFT_SIZE / 2) {
                lRe = fftRe[k]
                lIm = 0f
                rRe = fftIm[k]
                rIm = 0f
            } else {
                val mirror = FFT_SIZE - k
                val zkRe = fftRe[k]
                val zkIm = fftIm[k]
                val zmRe = fftRe[mirror]
                val zmIm = fftIm[mirror]
                lRe = 0.5f * (zkRe + zmRe)
                lIm = 0.5f * (zkIm - zmIm)
                rRe = 0.5f * (zkIm + zmIm)
                rIm = 0.5f * (zmRe - zkRe)
            }

            val mRe = 0.5f * (lRe + rRe)
            val mIm = 0.5f * (lIm + rIm)
            val sRe = 0.5f * (lRe - rRe)
            val sIm = 0.5f * (lIm - rIm)

            val pm = mRe * mRe + mIm * mIm
            val ps = sRe * sRe + sIm * sIm
            rawPm[k] = pm
            rawPs[k] = ps
            rawDiff[k] = (rRe * rRe + rIm * rIm) - (lRe * lRe + lIm * lIm)

            val magM = sqrt(pm)
            val prevMag = runningMagM[k]
            if (k in snareLoBin..snareHiBin && magM > 1e-4f) {
                val ratio = if (prevMag > 1e-5f) (magM / prevMag).coerceAtMost(6f) else 1f
                if (ratio > 1.35f) {
                    fluxAcc += ratio
                    activeSnareBins++
                }
            }
            runningMagM[k] = prevMag * magnitudeDecay + magM * (1f - magnitudeDecay)
        }

        // Detect sharp broadband snare-like percussive onset across >45% of mid-band bins
        val snareSpan = (snareHiBin - snareLoBin + 1).coerceAtLeast(1)
        val onsetCoverage = activeSnareBins.toFloat() / snareSpan.toFloat()
        val meanFlux = if (activeSnareBins > 0) fluxAcc / activeSnareBins else 1f
        val percussiveGuard = if (onsetCoverage > 0.45f && meanFlux > 2.3f) {
            val excess = ((meanFlux - 2.3f) * 0.22f).coerceIn(0f, 0.42f)
            1f - excess
        } else {
            1f
        }

        // Turning vocals down (deltaGain < 0) uses the removal masks, turning them up the
        // extraction mask. Both are tracked every hop so moving the slider never re-primes,
        // and the switch happens at deltaGain == 0 where the masks have no effect.
        val useAccMasks = deltaGain < 0f

        // 5. Second spectral pass: 3-bin freq + temporal smoothed Wiener masks & unity-consistent remix
        for (k in 0 until NUM_BINS) {
            val pmFreq = smoothAcrossBins(rawPm, k)
            val psFreq = smoothAcrossBins(rawPs, k)
            val diffFreq = smoothAcrossBins(rawDiff, k)

            val smPm = smoothPm[k] * (1f - statAlpha) + pmFreq * statAlpha
            val smPs = smoothPs[k] * (1f - statAlpha) + psFreq * statAlpha
            val smDiff = smoothDiff[k] * (1f - statAlpha) + diffFreq * statAlpha
            smoothPm[k] = smPm
            smoothPs[k] = smPs
            smoothDiff[k] = smDiff

            // Exact Wiener center-excess ratio: 1.0 for dead-center vocal, 0.0 for hard-panned/stereo instruments
            val centerRatio = ((smPm - smPs).coerceAtLeast(0f) / (smPm + EPS)).coerceIn(0f, 1f)
            val guard = if (k in snareLoBin..snareHiBin) percussiveGuard else 1f

            val accShaped = if (centerRatio > 0f) centerRatio.pow(ACC_MASK_POWER) else 0f
            val accTarget = (accShaped * accBandWeight[k] * guard).coerceIn(0f, 1f)
            val accMask = smoothTowards(smoothAccMask[k], accTarget, maskAttack, maskRelease)
            smoothAccMask[k] = accMask

            val vocalShaped = if (centerRatio > 0f) {
                centerRatio.pow(VOCAL_MASK_POWER) * panGate(smPm - smPs, smDiff)
            } else {
                0f
            }
            val vocalTarget = (vocalShaped * vocalBandWeight[k] * guard).coerceIn(0f, 1f)
            val vocalMask = smoothTowards(smoothVocalMask[k], vocalTarget, maskAttack, maskRelease)
            smoothVocalMask[k] = vocalMask

            // Side-channel vocal power: a direct share of the extracted centre vocal plus a decaying
            // reverb tail of it. Its Wiener share of the side power is removed with the centre vocal.
            val pVocal = accMask * accMask * rawPm[k]
            val pSideVocal = SIDE_DIRECT_RATIO * pVocal + SIDE_TAIL_RATIO * vocalPowerTail[k]
            vocalPowerTail[k] = vocalPowerTail[k] * sideTailDecay + (1f - sideTailDecay) * pVocal
            val sideTarget = (pSideVocal / (smPs + EPS)).coerceAtMost(1f) * accBandWeight[k]
            val sideGain = smoothTowards(smoothSideGain[k], sideTarget, sideAttack, sideRelease)
            smoothSideGain[k] = sideGain

            // Diffuse centre reverb may have no positive L/R correlation after the dry vocal
            // stops. Use the same finite tail estimate to cover it, without feeding this extra
            // suppression back into pVocal (which would keep a false vocal estimate alive).
            val midTailTarget = (MID_TAIL_RATIO * vocalPowerTail[k] / (smPm + EPS)).coerceAtMost(1f) * accBandWeight[k]
            val midTailGain = smoothTowards(smoothMidTailGain[k], midTailTarget, maskAttack, maskRelease)
            smoothMidTailGain[k] = midTailGain

            val mask = if (useAccMasks) maxOf(accMask, midTailGain) else vocalMask
            val sideMask = if (useAccMasks) sideGain else 0f

            if (k == 0 || k == FFT_SIZE / 2) {
                val lRe = fftRe[k]
                val rRe = fftIm[k]
                val vRe = 0.5f * (lRe + rRe) * mask
                val vsRe = 0.5f * (lRe - rRe) * sideMask
                fftRe[k] = gAcc * lRe + deltaGain * (vRe + vsRe)
                fftIm[k] = gAcc * rRe + deltaGain * (vRe - vsRe)
            } else {
                val mirror = FFT_SIZE - k
                val zkRe = fftRe[k]
                val zkIm = fftIm[k]
                val zmRe = fftRe[mirror]
                val zmIm = fftIm[mirror]

                val lRe = 0.5f * (zkRe + zmRe)
                val lIm = 0.5f * (zkIm - zmIm)
                val rRe = 0.5f * (zkIm + zmIm)
                val rIm = 0.5f * (zmRe - zkRe)

                val vRe = 0.5f * (lRe + rRe) * mask
                val vIm = 0.5f * (lIm + rIm) * mask
                val vsRe = 0.5f * (lRe - rRe) * sideMask
                val vsIm = 0.5f * (lIm - rIm) * sideMask

                // Vocal estimate: V_L = V + Vs, V_R = V - Vs
                // Y_L = gAcc * L + (gVoc - gAcc) * V_L ;  Y_R = gAcc * R + (gVoc - gAcc) * V_R
                val yLRe = gAcc * lRe + deltaGain * (vRe + vsRe)
                val yLIm = gAcc * lIm + deltaGain * (vIm + vsIm)
                val yRRe = gAcc * rRe + deltaGain * (vRe - vsRe)
                val yRIm = gAcc * rIm + deltaGain * (vIm - vsIm)

                // Pack back into W = Y_L + j*Y_R (with Hermitian conjugates at mirror)
                fftRe[k] = yLRe - yRIm
                fftIm[k] = yLIm + yRRe
                fftRe[mirror] = yLRe + yRIm
                fftIm[mirror] = -yLIm + yRRe
            }
        }

        // 6. Single 2048-pt inverse FFT -> unpack L (real) and R (imag) with exact COLA 0.5 normalization
        fft2048(fftRe, fftIm, inverse = true)
        val normScale = 0.5f / FFT_SIZE.toFloat()
        for (n in 0 until FFT_SIZE) {
            val w = sqrtHann[n] * normScale
            olaBufL[n] += fftRe[n] * w
            olaBufR[n] += fftIm[n] * w
        }

        // 7. Advance input sliding window by HOP_SIZE
        System.arraycopy(inBufL, HOP_SIZE, inBufL, 0, FFT_SIZE - HOP_SIZE)
        System.arraycopy(inBufR, HOP_SIZE, inBufR, 0, FFT_SIZE - HOP_SIZE)
    }

    private fun smoothAcrossBins(values: FloatArray, k: Int): Float = when (k) {
        0 -> 0.75f * values[0] + 0.25f * values[1]
        NUM_BINS - 1 -> 0.25f * values[k - 1] + 0.75f * values[k]
        else -> 0.20f * values[k - 1] + 0.60f * values[k] + 0.20f * values[k + 1]
    }

    private fun smoothTowards(prev: Float, target: Float, attack: Float, release: Float): Float {
        val alpha = if (target > prev) attack else release
        return prev + (target - prev) * alpha
    }

    /**
     * Pan gain `a` of the dominant coherent source under `L = s + nL, R = a*s + nR` with equal,
     * uncorrelated residuals: `a - 1/a = (P_R - P_L) / Re(L R*)`. Returns 1 near centre and
     * fades to 0 as `|20 log10 a|` goes from [PAN_GATE_START_DB] to [PAN_GATE_END_DB].
     */
    private fun panGate(crossPower: Float, powerDiff: Float): Float {
        val c = crossPower.coerceAtLeast(1e-12f)
        val root = sqrt(powerDiff * powerDiff + 4f * c * c)
        // Rationalised branch for negative diffs avoids cancellation in (diff + root)
        val gain = if (powerDiff >= 0f) (powerDiff + root) / (2f * c) else (2f * c) / (root - powerDiff)
        val devDb = abs(20f * log10(gain.coerceAtLeast(1e-6f)))
        val t = ((devDb - PAN_GATE_START_DB) / (PAN_GATE_END_DB - PAN_GATE_START_DB)).coerceIn(0f, 1f)
        return when (t) {
            0f -> 1f
            1f -> 0f
            else -> raisedCosineDown(t)
        }
    }

    private fun rebuildBandWeights() {
        val binHz = sampleRate.toFloat() / FFT_SIZE.toFloat()
        snareLoBin = (240f / binHz).toInt().coerceIn(1, NUM_BINS - 2)
        snareHiBin = (6000f / binHz).toInt().coerceIn(snareLoBin, NUM_BINS - 1)

        for (k in 0 until NUM_BINS) {
            val f = k * binHz
            vocalBandWeight[k] = when {
                f < 130f -> 0f
                f < 230f -> raisedCosineUp((f - 130f) / 100f)
                f <= 7200f -> 1f
                f < 11500f -> 0.12f + 0.88f * raisedCosineDown((f - 7200f) / 4300f)
                else -> 0.12f
            }
            // Removal keeps working through sibilance & breath; centred cymbal air keeps 40%
            accBandWeight[k] = when {
                f < 130f -> 0f
                f < 230f -> raisedCosineUp((f - 130f) / 100f)
                f <= 12000f -> 1f
                f < 16000f -> 0.6f + 0.4f * raisedCosineDown((f - 12000f) / 4000f)
                else -> 0.6f
            }
        }
    }

    private fun raisedCosineUp(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return (0.5 * (1.0 - cos(PI * c))).toFloat()
    }

    private fun raisedCosineDown(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return (0.5 * (1.0 + cos(PI * c))).toFloat()
    }

    private fun fft2048(re: FloatArray, im: FloatArray, inverse: Boolean) {
        // Bit-reversal permutation
        for (i in 0 until FFT_SIZE) {
            val j = bitRev[i]
            if (i < j) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        val sinSign = if (inverse) -1f else 1f
        var len = 2
        while (len <= FFT_SIZE) {
            val half = len ushr 1
            val step = FFT_SIZE / len
            var i = 0
            while (i < FFT_SIZE) {
                var tw = 0
                for (j in 0 until half) {
                    val wr = twiddleCos[tw]
                    val wi = twiddleSin[tw] * sinSign
                    tw += step

                    val u = i + j
                    val v = u + half
                    val vr = re[v]
                    val vi = im[v]
                    val tr = vr * wr - vi * wi
                    val ti = vr * wi + vi * wr

                    re[v] = re[u] - tr
                    im[v] = im[u] - ti
                    re[u] = re[u] + tr
                    im[u] = im[u] + ti
                }
                i += len
            }
            len = len shl 1
        }
    }
}
