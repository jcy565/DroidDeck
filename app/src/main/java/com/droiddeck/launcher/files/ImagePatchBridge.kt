package com.droiddeck.launcher.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.util.zip.CRC32
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Explicit static image handoff. No API requests, game capture or runtime overlays. */
internal object ImagePatchBridge {
    const val MAX_BYTES = 1024 * 1024
    private const val MAX_PIXELS = 4_194_304L
    data class Info(val width: Int, val height: Int, val alpha: Boolean)
    data class Draft(val path: String, val original: ByteArray, val replacement: ByteArray)

    // Strict non-animated PNG subset. CRC and bounds checked before Android decodes it.
    fun inspect(data: ByteArray): Info {
        require(data.size in 45..MAX_BYTES)
        val b = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        require(b.long == -8552249625308161526L) { "PNG 파일만 지원합니다." }
        var width = 0
        var height = 0
        var idat = false
        var end = false
        var chunks = 0
        while (b.remaining() >= 12 && !end) {
            require(++chunks <= 4096)
            val n = b.int
            require(n >= 0 && n <= b.remaining() - 8)
            val start = b.position()
            val typeBytes = ByteArray(4).also { b.get(it) }
            val type = String(typeBytes, Charsets.US_ASCII)
            require(type.matches(Regex("[A-Za-z]{4}")) && type !in setOf("acTL","fcTL","fdAT"))
            if (chunks == 1) require(type == "IHDR")
            if (type == "IHDR") {
                require(chunks == 1 && n == 13)
                width = b.int
                height = b.int
                require(width in 1..4096 && height in 1..4096 && width.toLong()*height <= MAX_PIXELS)
            }
            if (type == "IDAT") idat = true
            if (type == "IEND") { require(n == 0 && idat); end = true }
            b.position(start + 4 + n)
            val crc = CRC32().also { it.update(data,start,4+n) }
            require((b.int.toLong() and 0xffffffffL) == crc.value) { "PNG 데이터 손상" }
        }
        require(end && !b.hasRemaining())
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(data,0,data.size,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }))
        try {
            require(bitmap.width == width && bitmap.height == height)
            val row = IntArray(width)
            var alpha = false
            if (bitmap.hasAlpha()) for (y in 0 until height) {
                bitmap.getPixels(row,0,width,0,y,width,1)
                if (row.any { (it ushr 24) != 255 }) { alpha = true; break }
            }
            return Info(width,height,alpha)
        } finally { bitmap.recycle() }
    }

    fun validate(original: ByteArray, replacement: ByteArray): Info {
        val a = inspect(original)
        val b = inspect(replacement)
        require(a.width == b.width && a.height == b.height) { "원본과 이미지 크기가 다릅니다." }
        require(a.alpha == b.alpha) { "투명 배경이 원본과 다릅니다." }
        require(!MessageDigest.isEqual(original,replacement)) { "원본과 동일한 이미지입니다." }
        return b
    }

    fun candidates(root: File, checkpoint: () -> Unit): List<String> {
        require(root.isDirectory && !Files.isSymbolicLink(root.toPath()))
        val paths = mutableListOf<String>()
        val base = root.canonicalFile.toPath()
        var count = 0
        Files.walk(base,32).use { stream ->
            val it = stream.iterator()
            while (it.hasNext() && count++ < 20000) {
                checkpoint()
                val f = it.next()
                val path = base.relativize(f).toString()
                if (!GameAgent.safe(path) || !path.endsWith(".png",true) ||
                    !Files.isRegularFile(f,NOFOLLOW_LINKS) || Files.size(f) !in 45L..MAX_BYTES.toLong()) continue
                paths += path
                if (paths.size >= 200) break
            }
        }
        val rank = Regex("ui|menu|title|lang|button|text|tutorial|banner",RegexOption.IGNORE_CASE)
        return paths.sortedWith(compareByDescending<String> { rank.containsMatchIn(it) }.thenBy { it }).take(50)
    }

    fun prompt(info: Info): String = "첨부한 게임 UI 이미지의 문자만 자연스러운 한국어로 교체해 주세요. " +
        "원본 배경, 그림, 버튼 위치, 색상, 테두리, 글꼴 느낌, 여백과 비율을 최대한 보존하고 " +
        "원문 글자를 깨끗하게 지운 뒤 한글이 잘 읽히도록 크기와 정렬을 맞춰 주세요. " +
        "출력은 원본과 동일한 " + info.width + "×" + info.height + " 픽셀의 PNG 한 장. " +
        (if (info.alpha) "투명 영역을 보존하세요. " else "불투명 배경을 유지하세요. ") +
        "새 문구, 워터마크, 그림, 장식을 추가하지 마세요. 게임 파일용 이미지입니다."
}
