package app.phazr.data

import okhttp3.Request
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.RSAPublicKeySpec

/** New versions of yt-dlp, the second reader. It is code that this app runs, so it is only taken over when the project's own key has signed it: a stolen account or a false server is not enough. */
object Reader {
    const val AT = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/"
    /** The yt-dlp signing key, fingerprint AC0CBBE6848D6A873464AF4E57CF65933B5A7581, RSA with 4096 bits. */
    private val key by lazy { KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(BigInteger(1, java.util.Base64.getDecoder().decode(N)), BigInteger.valueOf(65537))) }
    private const val N = "9Kxfc4xjwLdLYZbeQtXm83HAFV+zW9b/nqkI5PlhGXUxE1QoN1gDOZ4AK5R3Zv32as1IDvqQGKwetBinoO331A3/ktFxShGXXkS2HgGqqioUom" +
        "1WpQ47zgTs7bt1utOxyxE0AKgO8Ez7iLdlqpqS+tDSHMq9uy8apoHTd5jb2doizvmz9Jykfwvj4BPR+MrcsA2tdszMej5mQp1Tjjrul2RBZnVM" +
        "cXUPXxQ6nfS3ASmNiwznEmKNbGmNGFomVh7c1aGbtZDs450uRY6v8gRySyJgx+6TcR5u7Pz52rq6ZkBbQxa7pLftpYQ56SlJhq/yP9yB6h/1/v" +
        "Zz6EuLoqkOR6W5QfASvuFn6WohIO+S577jj32SDymMl2v9AO0KIzMIDqw/PKM0/lQpCpJCfoo12e4BzY5nAWlHSiu3wyBDmCOty8nOkFpBkE4o" +
        "BX30lF1hwwjvWlzYT93o6hVoBjLQlLK25HCZFrlmO6uQEcv9OR20jNyuA1PXqrZ8ZoldVkPJ17iPSYCUEb4eT05J8uS7cas3Jqr1jvU4xwW67N" +
        "eATxDvX3F8Si/whQW81w0r7wIAK3aqpTKJ3EP8onE5Xy+qsyfBChYqlteEDE3QJ+krrmU6HVwk4iJ8KE+1o47hTyinb3x9Rj+G56nc058y8Qkg" +
        "yBLX8nz7CF/vRiOyZJP82Y0="

    /** Checks an OpenPGP signature (version 4, RSA, over the bytes as they are) and gives the second it was made in; null when it does not hold. */
    fun signedAt(data: ByteArray, sig: ByteArray): Long? = runCatching {
        var i = 0
        fun byte(): Int = sig[i++].toInt() and 255
        fun two(): Int = (byte() shl 8) or byte()
        val head = byte(); require(head and 0x80 != 0)
        val tag: Int
        val size: Int
        if (head and 0x40 != 0) { tag = head and 63; val a = byte(); size = when { a < 192 -> a; a < 224 -> ((a - 192) shl 8) + byte() + 192; else -> { require(a == 255); (two() shl 16) or two() } } }
        else { tag = (head shr 2) and 15; size = when (head and 3) { 0 -> byte(); 1 -> two(); else -> { require(head and 3 == 2); (two() shl 16) or two() } } }
        require(tag == 2 && size > 0 && i + size <= sig.size); val from = i
        require(byte() == 4); val kind = byte(); require(kind == 0); require(byte() in listOf(1, 3)); val hash = when (byte()) { 8 -> "SHA256withRSA"; 9 -> "SHA384withRSA"; 10 -> "SHA512withRSA"; else -> error("hash") }
        val length = two(); val end = i + length; require(end <= from + size); var made = 0L
        // Only what stands in the signed part counts.
        while (i < end) { val a = byte(); val n = when { a < 192 -> a; a < 255 -> ((a - 192) shl 8) + byte() + 192; else -> (two() shl 16) or two() }; require(n >= 1 && i + n <= end); if (sig[i].toInt() and 127 == 2 && n == 5) { val at = i; i++; made = (two().toLong() shl 16) or two().toLong(); i = at }; i += n }
        val signed = sig.copyOfRange(from, end); i = end; val rest = two(); i += rest; i += 2; val bits = two(); val bytes = (bits + 7) / 8; require(bytes <= 512 && i + bytes <= from + size)
        val value = ByteArray(512); sig.copyInto(value, 512 - bytes, i, i + bytes); val n = signed.size
        val ok = Signature.getInstance(hash).run { initVerify(key); update(data); update(signed); update(byteArrayOf(4, 0xFF.toByte(), (n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())); verify(value) }
        if (ok && made > 0) made else null
    }.getOrNull()
    fun sumOf(list: String, name: String = "yt-dlp"): String? = list.lineSequence().map { it.trim() }.firstOrNull { it.substringAfter(' ').trim().removePrefix("*") == name }?.substringBefore(' ')?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }
    fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun load(name: String, most: Long): ByteArray = Net.media.newCall(Request.Builder().url(AT + name).header("User-Agent", Net.APP).build()).execute().use { r -> if (!r.isSuccessful) throw HttpError(r.code, AT); if (!r.request.url.isHttps) throw IOException("Not a safe address"); val s = r.body.source(); if (s.request(most + 1)) throw IOException("Too large"); s.readByteArray() }
    /** Puts the newest signed version in the place of [file]. [last] is when the present one was signed: an older one, even if genuine, is not taken. Returns when the one now in place was signed. */
    fun update(file: File, last: Long): Long {
        val list = load("SHA2-256SUMS", 200_000); val made = signedAt(list, load("SHA2-256SUMS.sig", 20_000)) ?: throw IOException("The signature of yt-dlp does not hold")
        if (made < last) throw IOException("An older yt-dlp was offered")
        val sum = sumOf(list.decodeToString()) ?: throw IOException("yt-dlp is missing from its own list"); if (file.exists() && sha(file.readBytes()) == sum) return made
        val b = load("yt-dlp", 40_000_000); if (sha(b) != sum) throw IOException("yt-dlp arrived changed")
        file.parentFile?.mkdirs(); val part = File(file.path + ".new"); part.writeBytes(b); if (!part.renameTo(file)) { part.copyTo(file, true); part.delete() }; return made }
}
