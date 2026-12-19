package de.sprobst.laermwerk.dsp.level

import de.sprobst.laermwerk.dsp.util.powerToDb
import kotlin.math.roundToInt

/**
 * Streaming level accumulator on an A-weighted signal (plan 2.4.4).
 * The first [discardSeconds] are dropped for LAeq and LAF; the Fast detector still runs during that time.
 * LAF is sampled every 100 ms, block LAeq every 10 s; [unstable] if block LAeq spread exceeds 3 dB.
 */
class LevelAccumulator(
    private val fs: Double,
    discardSeconds: Double = 1.0,
    lafIntervalSeconds: Double = 0.1,
    blockSeconds: Double = 10.0,
) {
    private val fast = FastDetector(fs)
    private val discardSamples = (discardSeconds * fs).roundToInt()
    private val lafInterval = (lafIntervalSeconds * fs).roundToInt()
    private val blockSamples = (blockSeconds * fs).roundToInt()

    private var index = 0L
    private var sumSq = 0.0
    private var count = 0L
    private var blockSum = 0.0
    private var blockCount = 0
    private var sinceLaf = 0

    private val laf = ArrayList<Double>()
    private val blocks = ArrayList<Double>()

    fun push(xA: DoubleArray, from: Int = 0, to: Int = xA.size) {
        for (i in from until to) {
            val x = xA[i]
            val p = fast.process(x)
            index++
            if (index <= discardSamples) continue
            val sq = x * x
            sumSq += sq; count++
            blockSum += sq; blockCount++
            if (blockCount == blockSamples) {
                blocks += powerToDb(blockSum / blockCount)
                blockSum = 0.0; blockCount = 0
            }
            if (++sinceLaf == lafInterval) {
                laf += powerToDb(p)
                sinceLaf = 0
            }
        }
    }

    /** Current Fast-weighted level in dB (also during the discard period); -Infinity before any input. */
    fun currentLafDb(): Double = powerToDb(fast.power)

    /** Number of samples counted after the discard period. */
    val sampleCount: Long get() = count

    /** LAeq in dB over all counted samples; NaN if none. */
    fun laeq(): Double = if (count == 0L) Double.NaN else powerToDb(sumSq / count)

    /** LAF samples (dB) taken every 100 ms. */
    fun lafSeries(): DoubleArray = laf.toDoubleArray()

    /** LAeq of each complete 10 s block. */
    fun blockLaeq(): DoubleArray = blocks.toDoubleArray()

    fun lafMax(): Double = lafSeries().maxOrNull() ?: Double.NaN
    fun lafMin(): Double = lafSeries().minOrNull() ?: Double.NaN

    fun exceedance(): ExceedanceLevels? = if (laf.isEmpty()) null else exceedanceLevels(lafSeries())

    /** True if max - min of the block LAeq values exceeds 3 dB. */
    fun unstable(): Boolean = blocks.size >= 2 && (blocks.max() - blocks.min()) > 3.0
}
