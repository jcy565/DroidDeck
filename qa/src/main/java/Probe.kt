package com.droiddeck.launcher.files

import android.graphics.*
import android.util.Log

// Only the size ceiling is referenced by the production PNG codec.
internal object ContentTransactions { const val maxSize=16*1024*1024 }

class Probe: android.app.Activity() {
    override fun onCreate(state:android.os.Bundle?) {
        super.onCreate(state)
        Thread {
            try {
                val bitmap=Bitmap.createBitmap(900,300,Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                Canvas(bitmap).drawText("Start Game",80f,190f,Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize=108f
                    color=Color.BLACK
                    typeface=Typeface.DEFAULT_BOLD
                })
                val input=PosterPatch.decode(PosterPatch.encode(bitmap))
                val lines=PosterPatch.recognize(input)
                Log.i("OcrQA",lines.toString())
                val line=lines.single { it.source.equals("start game",true) }
                val ko=requireNotNull(KoreanDrafts.suggest(line.source,KoreanProperties.Project("menu",emptyMap())))
                check(ko=="게임 시작")
                val output=PosterPatch.decode(PosterPatch.encode(PosterPatch.render(input,listOf(line.copy(korean=ko)))))
                var n=0
                var ink=0
                for (y in 0 until input.height) for (x in 0 until input.width) {
                    if (input.getPixel(x,y)!=output.getPixel(x,y)) { check(line.area.contains(x,y)); n++ }
                    if (output.getPixel(x,y)==Color.BLACK && line.area.contains(x,y)) ink++
                }
                check(n>500 && ink>200)
                Log.i("OcrQA","OCR_PNG_OK ${line.source} -> $ko changed=$n ink=$ink")
            } catch (e:Throwable) { Log.e("OcrQA","QA_FAILURE",e) }
        }.start()
    }
}
