package com.droiddeck.launcher.files

import java.util.Locale

/** Edit only the exact XUnity [Service] endpoint, preserving generated/user fields. */
internal object UnityOnlineConfig {
    data class Value(val enabled: Boolean, val start: Int, val end: Int)
    fun inspect(bytes: ByteArray, source: UnitySetup.Source): Value {
        require(bytes.size in 1..65536)
        val text=bytes.decodeToString(throwOnInvalidSequence=true)
        require('\u0000' !in text)
        var section=""
        val values=mutableMapOf<String,Pair<String,IntRange>>()
        val assignment=Regex("""^[ \t]*([A-Za-z]+)[ \t]*=[ \t]*([^ \t\r\n]*)[ \t]*$""")
        for (line in Regex("[^\\r\\n]+|\\r\\n|\\r|\\n").findAll(text)) {
            val raw=line.value
            val clean=raw.trim().removePrefix("\uFEFF")
            if (clean.startsWith("[") && clean.endsWith("]")) {
                section=clean.drop(1).dropLast(1).lowercase(Locale.ROOT)
                continue
            }
            if (section !in setOf("service","general")) continue
            val key=clean.substringBefore('=',"").trim().lowercase(Locale.ROOT)
            val qualified="$section/$key"
            if (qualified !in setOf("service/endpoint","service/fallbackendpoint","general/language","general/fromlanguage")) continue
            val match=assignment.matchEntire(raw) ?: error("Unrecognized setting")
            val value=requireNotNull(match.groups[2])
            require(values.put(qualified,value.value to (line.range.first+value.range.first..line.range.first+value.range.last))==null)
        }
        require(values["service/fallbackendpoint"]?.first=="")
        require(values["general/language"]?.first=="ko" && values["general/fromlanguage"]?.first==source.name)
        val endpoint=requireNotNull(values["service/endpoint"])
        require(endpoint.first in setOf("","GoogleTranslateV2"))
        return Value(endpoint.first=="GoogleTranslateV2",endpoint.second.first,endpoint.second.last+1)
    }
    fun changed(bytes: ByteArray, source: UnitySetup.Source, enable: Boolean): ByteArray {
        val state=inspect(bytes,source)
        require(state.enabled!=enable)
        val text=bytes.decodeToString(throwOnInvalidSequence=true)
        return text.replaceRange(state.start,state.end,if(enable) "GoogleTranslateV2" else "").toByteArray().also {
            require(inspect(it,source).enabled==enable)
        }
    }
}
