package com.nortch.two

/** The colors to be. All light enough for dark words on top. */
val COLORS = listOf(
    "Coral" to 0xFFFF806C.toInt(), "Tangerine" to 0xFFFFA544.toInt(), "Sunflower" to 0xFFFFD447.toInt(), "Leaf" to 0xFF86CF63.toInt(),
    "Lagoon" to 0xFF3FC9BA.toInt(), "Sky" to 0xFF6BB5FF.toInt(), "Violet" to 0xFFAE94FF.toInt(), "Pink" to 0xFFFF93CB.toInt(),
)
fun argb(i: Int) = COLORS[Math.floorMod(i, COLORS.size)].second
/** Two colors on top of each other, like ink: the third one, that's only theirs. */
fun mixed(a: Int, b: Int): Int {
    val x = FloatArray(3)
    fun ch(c: Int, s: Int) = (c shr s and 255) / 255f
    val p = argb(a); val q = argb(b)
    // Between multiplying (deep) and the middle (light).
    fun one(s: Int): Int { val u = ch(p, s); val v = ch(q, s); return ((u * v * 0.55f + (u + v) / 2 * 0.45f) * 255).toInt().coerceIn(0, 255) }
    val c = (0xFF shl 24) or (one(16) shl 16) or (one(8) shl 8) or one(0)
    // A bit more alive: opposite colors would go gray.
    hsv(c, x); x[1] = (x[1] * 1.25f + 0.08f).coerceAtMost(0.72f); x[2] = maxOf(x[2], 0.7f)
    // And light enough to read dark words on.
    var out = rgb(x)
    while (light(out) < 0.27f) { x[2] = minOf(1f, x[2] + 0.02f); x[1] = x[1] * 0.96f; out = rgb(x) }
    return out
}
/** How light it looks, 0 to 1. */
fun light(c: Int): Float {
    fun k(s: Int): Double = Math.pow((c shr s and 255) / 255.0, 2.2)
    return (0.2126 * k(16) + 0.7152 * k(8) + 0.0722 * k(0)).toFloat()
}
private fun hsv(c: Int, o: FloatArray) {
    val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
    val hi = maxOf(r, g, b); val d = hi - minOf(r, g, b)
    o[0] = if (d == 0f) 0f else 60 * (if (hi == r) ((g - b) / d + 6) % 6 else if (hi == g) (b - r) / d + 2 else (r - g) / d + 4)
    o[1] = if (hi == 0f) 0f else d / hi; o[2] = hi
}
private fun rgb(o: FloatArray): Int {
    val c = o[2] * o[1]; val h = o[0] / 60; val x = c * (1 - Math.abs(h % 2 - 1)); val m = o[2] - c
    val (r, g, b) = when (h.toInt()) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
    fun k(v: Float) = ((v + m) * 255).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (k(r) shl 16) or (k(g) shl 8) or k(b)
}
