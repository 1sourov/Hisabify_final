package com.example.scanner

import com.example.data.local.ShopProductEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class PixelGrid(
    val width: Int,
    val height: Int,
    val argbPixels: IntArray
)

data class ViewDescriptor(
    val hsvColorBins: IntArray, // 40 bins summing to ~1000
    val valueBins: IntArray,    // 8 bins summing to ~1000
    val spatialRgb: IntArray,   // 48 ints (4x4 grid * RGB 0..255)
    val lumaGrid: IntArray,     // 64 ints (8x8 grid 0..255)
    val dHash: Long
) {
    fun encode(): String {
        return buildString {
            append(hsvColorBins.joinToString(","))
            append(';')
            append(valueBins.joinToString(","))
            append(';')
            append(spatialRgb.joinToString(","))
            append(';')
            append(lumaGrid.joinToString(","))
            append(';')
            append(dHash.toString(16))
        }
    }

    companion object {
        fun decode(raw: String): ViewDescriptor? {
            val parts = raw.split(';')
            if (parts.size != 5) return null
            return runCatching {
                val hsv = parts[0].split(',').map { it.toInt() }.toIntArray()
                val valBins = parts[1].split(',').map { it.toInt() }.toIntArray()
                val rgb = parts[2].split(',').map { it.toInt() }.toIntArray()
                val luma = parts[3].split(',').map { it.toInt() }.toIntArray()
                val hash = parts[4].toLong(16)
                if (hsv.size != 40 || valBins.size != 8 || rgb.size != 48 || luma.size != 64) {
                    return null
                }
                ViewDescriptor(hsv, valBins, rgb, luma, hash)
            }.getOrNull()
        }
    }
}

data class VisualSignature(
    val full: ViewDescriptor,
    val center: ViewDescriptor
) {
    fun encode(): String = "v1|${full.encode()}|${center.encode()}"

    companion object {
        fun decode(encoded: String): VisualSignature? {
            if (!encoded.startsWith("v1|")) return null
            val parts = encoded.split('|')
            if (parts.size != 3) return null
            val full = ViewDescriptor.decode(parts[1]) ?: return null
            val center = ViewDescriptor.decode(parts[2]) ?: return null
            return VisualSignature(full, center)
        }
    }
}

data class PhotoMatchCandidate(
    val product: ShopProductEntity,
    val score: Double
)

sealed class PhotoMatchResult {
    data class Matched(
        val product: ShopProductEntity,
        val confidence: Double,
        val alternateCandidates: List<PhotoMatchCandidate> = emptyList()
    ) : PhotoMatchResult()

    data class NotConfidentlyMatched(
        val bestScore: Double = 0.0,
        val candidatesCompared: Int = 0
    ) : PhotoMatchResult()
}

object ProductPhotoMatcher {

    const val MIN_CONFIDENT_SCORE = 0.72
    private const val UNAMBIGUOUS_HIGH_SCORE = 0.80
    private const val AMBIGUITY_MARGIN = 0.03

    fun computeSignature(grid: PixelGrid): String {
        if (grid.width <= 0 || grid.height <= 0 || grid.argbPixels.isEmpty()) return ""
        val full64 = resample(grid, 0f, 0f, 1f, 1f, 64, 64)
        val center64 = resample(grid, 0.15f, 0.15f, 0.85f, 0.85f, 64, 64)
        return VisualSignature(
            full = describe64x64(full64),
            center = describe64x64(center64)
        ).encode()
    }

    fun matchPhoto(
        querySignatureEncoded: String,
        queryOcrText: String = "",
        products: List<ShopProductEntity>,
        signatureResolver: (ShopProductEntity) -> String = { it.photoSignature }
    ): PhotoMatchResult {
        val querySig = VisualSignature.decode(querySignatureEncoded)
            ?: return PhotoMatchResult.NotConfidentlyMatched(bestScore = 0.0, candidatesCompared = 0)

        val normalizedOcr = queryOcrText.lowercase(Locale.US)
        val scored = mutableListOf<PhotoMatchCandidate>()

        for (product in products) {
            val encoded = signatureResolver(product)
            if (encoded.isBlank()) continue
            val targetSig = VisualSignature.decode(encoded) ?: continue

            var score = compareSignatures(querySig, targetSig)

            // Secondary optional text boost ONLY if readable label text happens to corroborate a decent visual match
            if (score >= 0.58 && normalizedOcr.isNotBlank()) {
                val prodName = product.productName.trim().lowercase(Locale.US)
                val regNo = product.registrationNumber.trim().lowercase(Locale.US)
                if ((prodName.length >= 3 && normalizedOcr.contains(prodName)) ||
                    (regNo.length >= 4 && normalizedOcr.contains(regNo))
                ) {
                    score = min(1.0, score + 0.08)
                }
            }
            scored += PhotoMatchCandidate(product, score)
        }

        if (scored.isEmpty()) {
            return PhotoMatchResult.NotConfidentlyMatched(bestScore = 0.0, candidatesCompared = 0)
        }

        val sorted = scored.sortedByDescending { it.score }
        val best = sorted.first()
        if (best.score < MIN_CONFIDENT_SCORE) {
            return PhotoMatchResult.NotConfidentlyMatched(
                bestScore = best.score,
                candidatesCompared = sorted.size
            )
        }

        if (sorted.size >= 2 && best.score < UNAMBIGUOUS_HIGH_SCORE) {
            val second = sorted[1]
            if ((best.score - second.score) < AMBIGUITY_MARGIN) {
                return PhotoMatchResult.NotConfidentlyMatched(
                    bestScore = best.score,
                    candidatesCompared = sorted.size
                )
            }
        }

        return PhotoMatchResult.Matched(
            product = best.product,
            confidence = best.score,
            alternateCandidates = sorted.drop(1).filter { it.score >= MIN_CONFIDENT_SCORE }.take(3)
        )
    }

    fun compareSignatures(a: VisualSignature, b: VisualSignature): Double {
        val centerToCenter = compareDescriptors(a.center, b.center)
        val fullToFull = compareDescriptors(a.full, b.full)
        val centerToFull = 0.96 * compareDescriptors(a.center, b.full)
        val fullToCenter = 0.96 * compareDescriptors(a.full, b.center)
        return max(max(centerToCenter, fullToFull), max(centerToFull, fullToCenter))
    }

    fun compareDescriptors(a: ViewDescriptor, b: ViewDescriptor): Double {
        val colorBhatt = bhattacharyya(a.hsvColorBins, b.hsvColorBins)
        val valueBhatt = bhattacharyya(a.valueBins, b.valueBins)
        val hsvSim = 0.82 * colorBhatt + 0.18 * valueBhatt

        val rawRgbL1 = l1Similarity(a.spatialRgb, b.spatialRgb, 255.0)
        val shiftedRgbL1 = meanShiftedRgbSimilarity(a.spatialRgb, b.spatialRgb)
        val spatialSim = 0.50 * rawRgbL1 + 0.50 * shiftedRgbL1

        val zncc = zeroMeanNormalizedCrossCorrelation(a.lumaGrid, b.lumaGrid)
        val dHashSim = 1.0 - (java.lang.Long.bitCount(a.dHash xor b.dHash) / 64.0)
        val structSim = 0.60 * zncc + 0.40 * dHashSim

        return (0.35 * hsvSim + 0.35 * spatialSim + 0.30 * structSim).coerceIn(0.0, 1.0)
    }

    private fun resample(
        src: PixelGrid,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float,
        dstW: Int,
        dstH: Int
    ): IntArray {
        val out = IntArray(dstW * dstH)
        val x0 = (leftFrac * src.width).coerceIn(0f, (src.width - 1).toFloat())
        val y0 = (topFrac * src.height).coerceIn(0f, (src.height - 1).toFloat())
        val spanW = max(1f, rightFrac * src.width - x0)
        val spanH = max(1f, bottomFrac * src.height - y0)

        for (dy in 0 until dstH) {
            val sy = (y0 + (dy + 0.5f) / dstH * spanH).toInt().coerceIn(0, src.height - 1)
            val rowOff = sy * src.width
            val dstOff = dy * dstW
            for (dx in 0 until dstW) {
                val sx = (x0 + (dx + 0.5f) / dstW * spanW).toInt().coerceIn(0, src.width - 1)
                out[dstOff + dx] = src.argbPixels[rowOff + sx]
            }
        }
        return out
    }

    private fun describe64x64(pixels: IntArray): ViewDescriptor {
        val colorRaw = IntArray(40)
        val valueRaw = IntArray(8)
        val spatialRgbSum = IntArray(48)
        val spatialCount = IntArray(16)
        val lumaSum = IntArray(64)
        val lumaCount = IntArray(64)
        val dHashGridSum = IntArray(72) // 9 x 8
        val dHashGridCount = IntArray(72)

        for (y in 0 until 64) {
            val cellY4 = y / 16
            val cellY8 = y / 8
            val hashY = (y * 8) / 64
            for (x in 0 until 64) {
                val argb = pixels[y * 64 + x]
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF

                val rf = r / 255.0
                val gf = g / 255.0
                val bf = b / 255.0
                val maxC = max(rf, max(gf, bf))
                val minC = min(rf, min(gf, bf))
                val delta = maxC - minC

                val v = maxC
                val s = if (maxC <= 0.0001) 0.0 else delta / maxC
                val hDeg = when {
                    delta <= 0.0001 -> 0.0
                    maxC == rf -> 60.0 * (((gf - bf) / delta) % 6.0)
                    maxC == gf -> 60.0 * (((bf - rf) / delta) + 2.0)
                    else -> 60.0 * (((rf - gf) / delta) + 4.0)
                }.let { if (it < 0.0) it + 360.0 else it }

                if (s < 0.16) {
                    val neutralBin = (v * 4.0).toInt().coerceIn(0, 3)
                    colorRaw[36 + neutralBin]++
                } else {
                    val hBin = (hDeg / 30.0).toInt().coerceIn(0, 11)
                    val sBin = when {
                        s < 0.45 -> 0
                        s < 0.75 -> 1
                        else -> 2
                    }
                    colorRaw[hBin * 3 + sBin]++
                }
                val vBin = (v * 8.0).toInt().coerceIn(0, 7)
                valueRaw[vBin]++

                val idx4 = cellY4 * 4 + (x / 16)
                spatialRgbSum[idx4 * 3] += r
                spatialRgbSum[idx4 * 3 + 1] += g
                spatialRgbSum[idx4 * 3 + 2] += b
                spatialCount[idx4]++

                val luma = (0.299 * r + 0.587 * g + 0.114 * b).toInt().coerceIn(0, 255)
                val idx8 = cellY8 * 8 + (x / 8)
                lumaSum[idx8] += luma
                lumaCount[idx8]++

                val hashX = (x * 9) / 64
                val hIdx = hashY * 9 + hashX
                dHashGridSum[hIdx] += luma
                dHashGridCount[hIdx]++
            }
        }

        val totalPx = 64 * 64
        val colorNorm = IntArray(40) { i -> (colorRaw[i] * 1000) / totalPx }
        val valueNorm = IntArray(8) { i -> (valueRaw[i] * 1000) / totalPx }
        val spatialRgb = IntArray(48) { i ->
            val cnt = max(1, spatialCount[i / 3])
            (spatialRgbSum[i] / cnt).coerceIn(0, 255)
        }
        val lumaGrid = IntArray(64) { i ->
            val cnt = max(1, lumaCount[i])
            (lumaSum[i] / cnt).coerceIn(0, 255)
        }

        val dHashLuma = IntArray(72) { i ->
            val cnt = max(1, dHashGridCount[i])
            dHashGridSum[i] / cnt
        }
        var hash = 0L
        var bit = 0
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val left = dHashLuma[row * 9 + col]
                val right = dHashLuma[row * 9 + col + 1]
                if (left > right) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }

        return ViewDescriptor(
            hsvColorBins = colorNorm,
            valueBins = valueNorm,
            spatialRgb = spatialRgb,
            lumaGrid = lumaGrid,
            dHash = hash
        )
    }

    private fun bhattacharyya(a: IntArray, b: IntArray): Double {
        var sumA = 0.0
        var sumB = 0.0
        for (i in a.indices) {
            sumA += a[i]
            sumB += b[i]
        }
        if (sumA <= 0.0 || sumB <= 0.0) return 0.0
        var coeff = 0.0
        for (i in a.indices) {
            coeff += sqrt((a[i] / sumA) * (b[i] / sumB))
        }
        return coeff.coerceIn(0.0, 1.0)
    }

    private fun l1Similarity(a: IntArray, b: IntArray, maxVal: Double): Double {
        if (a.isEmpty() || a.size != b.size) return 0.0
        var diffSum = 0.0
        for (i in a.indices) {
            diffSum += abs(a[i] - b[i])
        }
        return (1.0 - diffSum / (a.size * maxVal)).coerceIn(0.0, 1.0)
    }

    private fun meanShiftedRgbSimilarity(a: IntArray, b: IntArray): Double {
        if (a.size != 48 || b.size != 48) return 0.0
        val meanA = DoubleArray(3)
        val meanB = DoubleArray(3)
        for (cell in 0 until 16) {
            for (c in 0 until 3) {
                meanA[c] += a[cell * 3 + c]
                meanB[c] += b[cell * 3 + c]
            }
        }
        for (c in 0 until 3) {
            meanA[c] /= 16.0
            meanB[c] /= 16.0
        }
        var diffSum = 0.0
        for (cell in 0 until 16) {
            for (c in 0 until 3) {
                val da = a[cell * 3 + c] - meanA[c]
                val db = b[cell * 3 + c] - meanB[c]
                diffSum += abs(da - db)
            }
        }
        return (1.0 - diffSum / (48.0 * 128.0)).coerceIn(0.0, 1.0)
    }

    private fun zeroMeanNormalizedCrossCorrelation(a: IntArray, b: IntArray): Double {
        if (a.isEmpty() || a.size != b.size) return 0.0
        val meanA = a.average()
        val meanB = b.average()
        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in a.indices) {
            val da = a[i] - meanA
            val db = b[i] - meanB
            num += da * db
            denA += da * da
            denB += db * db
        }
        val denom = sqrt(denA * denB)
        if (denom < 1e-6) {
            // Both grids nearly uniform (flat color): compare brightness difference directly
            return (1.0 - abs(meanA - meanB) / 255.0).coerceIn(0.0, 1.0)
        }
        val ncc = (num / denom).coerceIn(-1.0, 1.0)
        return ((ncc + 1.0) * 0.5).coerceIn(0.0, 1.0)
    }
}
