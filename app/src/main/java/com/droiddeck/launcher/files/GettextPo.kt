package com.droiddeck.launcher.files

/**
 * Bounded gettext PO source catalog: only explicit Korean UTF-8, singular entries,
 * single-line untranslated sources, and empty msgstr slots. Never rewrite msgid,
 * context, existing translations, comments, header, or compile a MO.
 * Format reference: https://www.gnu.org/software/gettext/manual/html_node/PO-Files.html
 */
internal object GettextPo {
    private data class Line(val text: String,val start: Int)
    private data class Quoted(val value: String,val body: IntRange)
    private fun quoted(raw: String, start: Int): Quoted {
        require(raw.length >= 2 && raw.first() == '"' && raw.last() == '"')
        val text=StringBuilder()
        var i=1
        while (i < raw.lastIndex) {
            val c=raw[i++]
            require(c != '"' && !c.isISOControl())
            if (c != '\\') text.append(c)
            else {
                require(i < raw.lastIndex)
                text.append(when (val e=raw[i++]) {
                    '"','\\' -> e
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    else -> error("지원하지 않는 PO 이스케이프")
                })
            }
        }
        return Quoted(text.toString(),(start+1) until (start+raw.lastIndex))
    }
    fun read(text: String,targets: MutableMap<String,String>?): List<KoreanProperties.Entry> {
        require(text.length in 1..262144)
        val lines=mutableListOf<Line>()
        var p=0
        while (p<text.length) {
            val end=text.indexOf('\n',p).let { if(it<0) text.length else it }
            val line=text.substring(p,end).removeSuffix("\r")
            require('\r' !in line)
            lines += Line(line,p)
            p=end+1
        }
        val groups=mutableListOf<List<Line>>()
        var group=mutableListOf<Line>()
        fun flush() { if(group.isNotEmpty()) { groups+=group; group=mutableListOf() } }
        for (line in lines) if (line.text.isBlank()) flush() else group.add(line)
        flush()
        require(groups.isNotEmpty() && groups.size<=2049)
        var header=false
        val ids=hashSetOf<String>()
        val out=mutableListOf<KoreanProperties.Entry>()
        for (block in groups) {
            require(block.none { it.text.startsWith("#~") || it.text.startsWith("#|") ||
                (it.text.startsWith("#,") && it.text.removePrefix("#,").split(',').any { flag -> flag.trim()=="fuzzy" }) }) {
                "복수형·검토 중·폐기된 PO 항목은 자동 변경하지 않아요."
            }
            val body=block.dropWhile { it.text.startsWith("#") }
            require(body.isNotEmpty())
            var at=0
            fun take(prefix: String): Pair<Quoted,Int> {
                val first=body[at++]
                require(first.text.startsWith(prefix))
                val q=quoted(first.text.removePrefix(prefix),first.start+prefix.length)
                val parts=StringBuilder(q.value)
                var continuations=0
                while (at<body.size && body[at].text.startsWith('"')) {
                    val line=body[at++]
                    parts.append(quoted(line.text,line.start).value)
                    continuations++
                }
                return q.copy(value=parts.toString()) to continuations
            }
            val context=if(body[at].text.startsWith("msgctxt ")) take("msgctxt ").first.value else ""
            val (source,_)=take("msgid ")
            val (dest,continuations)=take("msgstr ")
            require(at==body.size)
            if(source.value.isEmpty()) {
                require(!header && ids.isEmpty() && context.isEmpty())
                val fields=dest.value.split('\n').filter { it.isNotBlank() }
                require(fields.count { it.startsWith("Language:",true) }==1)
                require(fields.single { it.startsWith("Language:",true) }.substringAfter(':').trim().lowercase() in setOf("ko","ko_kr","ko-kr"))
                require(fields.count { it.startsWith("Content-Type:",true) }==1)
                require(fields.single { it.startsWith("Content-Type:",true) }.substringAfter(':').trim()
                    .equals("text/plain; charset=UTF-8",true))
                header=true
                continue
            }
            require(header)
            require(context.length<=256 && context.none(Char::isISOControl))
            val id="po."+KoreanProperties.digest(context+"\u0000"+source.value)
            require(ids.add(id)&&ids.size<=2048)
            targets?.put(id,dest.value)
            if(dest.value.isNotEmpty()) continue
            require(continuations==0)
            require(source.value.length in 1..4096 && source.value.trim()==source.value &&
                source.value.none { it.isISOControl() || it=='\\' })
            out+=KoreanProperties.Entry(id,source.value,dest.body)
        }
        require(header && ids.isNotEmpty())
        return out
    }
}
