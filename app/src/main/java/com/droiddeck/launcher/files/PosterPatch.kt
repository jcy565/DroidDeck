package com.droiddeck.launcher.files

import android.graphics.*
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.*

internal object PosterPatch {
    data class Line(val area: Rect, val source: String, val korean: String)
    fun decode(bytes: ByteArray): Bitmap {
        require(bytes.size in 33..ContentTransactions.maxSize && bytes.take(8).toByteArray().contentEquals(
            byteArrayOf(-119,80,78,71,13,10,26,10))) { "PNG 파일을 선택하세요." }
        val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
        require(opts.outWidth in 2..4096 && opts.outHeight in 2..4096 &&
            opts.outWidth.toLong()*opts.outHeight<=6_000_000L) { "이미지는 최대 600만 픽셀까지 지원합니다." }
        return requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
    }
    fun encode(image: Bitmap): ByteArray = ByteArrayOutputStream().use { stream ->
        require(image.compress(Bitmap.CompressFormat.PNG,100,stream))
        stream.toByteArray().also { require(it.size<=ContentTransactions.maxSize) }
    }
    fun recognize(bitmap: Bitmap): List<Line> {
        val client=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val result=Tasks.await(client.process(InputImage.fromBitmap(bitmap,0)),45,TimeUnit.SECONDS)
            return result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                val area=line.boundingBox ?: return@mapNotNull null
                val content=line.text.trim()
                if (!area.intersect(0,0,bitmap.width,bitmap.height) || area.width()<5 || area.height()<5 ||
                    content.length !in 1..200 || content.none { it.isLetter() }) null
                else Line(Rect(area),content,"")
            }.take(32)
        } finally { client.close() }
    }
    fun render(image: Bitmap, lines: List<Line>): Bitmap {
        val result=requireNotNull(image.copy(Bitmap.Config.ARGB_8888,true))
        val canvas=Canvas(result)
        val used=mutableListOf<Rect>()
        for (line in lines.filter { it.korean.isNotBlank() }) {
            KoreanProperties.validate(line.source,line.korean)
            val box=Rect(line.area)
            require(box.width()>1 && box.height()>1 && Rect(0,0,image.width,image.height).contains(box))
            require(used.none { Rect.intersects(box,it) }) { "영역이 겹칩니다. 한쪽 번역을 비우세요." }
            used += box
            fun sample(x: Int, y: Int)=image.getPixel(x.coerceIn(0,image.width-1),y.coerceIn(0,image.height-1))
            fun blend(a: Int, b: Int, w: Float): Int {
                fun mix(x: Int,y: Int)=(x+(y-x)*w).roundToInt().coerceIn(0,255)
                return Color.argb(mix(Color.alpha(a),Color.alpha(b)),mix(Color.red(a),Color.red(b)),
                    mix(Color.green(a),Color.green(b)),mix(Color.blue(a),Color.blue(b)))
            }
            fun light(c: Int)=(Color.red(c)*299+Color.green(c)*587+Color.blue(c)*114)/1000
            var foreground=Color.WHITE
            var contrast=-1
            val pixels=IntArray(box.width()*box.height())
            for (y in 0 until box.height()) {
                val v=(y+1f)/(box.height()+1)
                for (x in 0 until box.width()) {
                    val u=(x+1f)/(box.width()+1)
                    val px=x+box.left
                    val py=y+box.top
                    val vertical=blend(sample(px,box.top-2),sample(px,box.bottom+1),v)
                    val horizontal=blend(sample(box.left-2,py),sample(box.right+1,py),u)
                    val nearX=min(u,1-u)*box.width()
                    val nearY=min(v,1-v)*box.height()
                    val background=blend(horizontal,vertical,nearX/(nearX+nearY))
                    pixels[y*box.width()+x]=background
                    val c=sample(px,py)
                    val score=abs(light(c)-light(background))+abs(Color.alpha(c)-Color.alpha(background))
                    if (score>contrast && Color.alpha(c)>160) { foreground=c; contrast=score }
                }
            }
            result.setPixels(pixels,0,box.width(),box.left,box.top,box.width(),box.height())
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface=Typeface.DEFAULT_BOLD
                textAlign=Paint.Align.CENTER
                textSize=box.height().toFloat()
                color=foreground
            }
            paint.textSize *= min(box.width()/paint.measureText(line.korean),box.height()/(paint.descent()-paint.ascent()))
            require(paint.textSize>=5f) { "번역문이 너무 깁니다. 짧게 수정하세요." }
            canvas.save()
            canvas.clipRect(box)
            val y=box.exactCenterY()-(paint.ascent()+paint.descent())/2
            if (contrast<96) {
                paint.style=Paint.Style.STROKE
                paint.strokeWidth=max(1f,paint.textSize/10)
                paint.color=if (light(foreground)>128) Color.BLACK else Color.WHITE
                canvas.drawText(line.korean,box.exactCenterX(),y,paint)
                paint.color=foreground
                paint.style=Paint.Style.FILL
            }
            canvas.drawText(line.korean,box.exactCenterX(),y,paint)
            canvas.restore()
        }
        require(used.isNotEmpty()) { "먼저 한국어 문구를 입력하세요." }
        return result
    }
}
