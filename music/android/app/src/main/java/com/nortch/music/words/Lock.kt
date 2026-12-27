package com.nortch.music.words

import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// What the Google sign-in page sends back is locked with a key only this app knows.

private const val ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
fun b64(b: ByteArray): String = buildString {
    for (i in b.indices step 3) {
        val n = (b[i].toInt() and 255 shl 16) or ((b.getOrElse(i + 1) { 0 }.toInt() and 255) shl 8) or (b.getOrElse(i + 2) { 0 }.toInt() and 255)
        for (k in 0..minOf(3, b.size - i)) append(ABC[n shr (18 - 6 * k) and 63])
    }
}
fun unb64(s: String): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    var n = 0
    var bits = 0
    for (c in s) { val v = ABC.indexOf(c); require(v >= 0); n = (n shl 6 or v) and 0xFFFFFF; bits += 6; if (bits >= 8) { bits -= 8; out.write(n shr bits and 255) } }
    return out.toByteArray()
}
fun unlock(box: String, key: String): String {
    val b = unb64(box)
    return Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(unb64(key), "AES"), GCMParameterSpec(128, b, 0, 12)); doFinal(b, 12, b.size - 12) }.decodeToString()
}
