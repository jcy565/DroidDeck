package com.droiddeck.launcher.files

/** Only app-authored result roles can designate an undo target. No path is parsed from user or AI messages. */
internal object AgentFollowUp {
    private val approve=Regex("""(?:응|그래|좋아|알았어|그럼|그러면|이제|네|ㅇㅇ)*[,.]*(?:그렇게|그걸로|그대로|그거|아까거)?(?:해줘|적용해줘|진행해줘|진행해|해|적용|승인|진행)[.!]*""")
    private val undo=Regex("""(?:그럼|그러면|이제)?(?:아까|이전|마지막|방금|직전|최근)?(?:한거|한것|적용한거|거|그거|변경|작업|설정|꺼)?(?:를|을)?(?:복원|취소|되돌려|원복|롤백)(?:해줘|해|줘|시켜줘)?[.!]*""")
    private val result=Regex("""적용 완료 ([a-f0-9]{8})""")
    private val resource=Regex("""리소스 적용 ([a-f0-9]{8})""")
    private val backup=Regex("""(.+) · 백업 (ddpatch-[a-zA-Z0-9_-]+[.]bak)""")
    private val idPattern=Regex("""(?i)(?:작업\s*)?#?([a-f0-9]{8})\s*(?:번)?\s*(?:복원|취소|되돌려|원복|롤백)(?:해줘|해|줘)?[.!]*""")
    enum class Type { MOD, FPS, KOREAN, RESOURCE, UNKNOWN }
    data class Target(val id:String,val type:Type,val path:String="",val copy:String="")
    fun pending(text:String)=approve.matches(text.filterNot { it.isWhitespace() })
    fun undo(text:String,history:List<Pair<String,String>>):Target? {
        val requested=idPattern.matchEntire(text.trim())?.groupValues?.get(1)?.lowercase()
        if (requested==null && !undo.matches(text.filterNot { it.isWhitespace() })) return null
        val closed=mutableSetOf<String>()
        for ((role,body) in history.asReversed()) {
            if (role.startsWith("복원 완료 ")) closed+=role.removePrefix("복원 완료 ")
            val id=(result.matchEntire(role) ?: resource.matchEntire(role))?.groupValues?.get(1) ?: continue
            if (id in closed || requested!=null && id!=requested) continue
            if (role.startsWith("리소스 적용 ")) {
                val folder=body.substringBefore('\n')
                return if (folder.matches(Regex("change-[0-9]+"))) Target(id,Type.RESOURCE,copy=folder) else Target(id,Type.UNKNOWN)
            }
            if (body.matches(Regex("FPS 제한 [0-9]+ → [0-9]+"))) return Target(id,Type.FPS,copy=body)
            backup.matchEntire(body)?.let { m ->
                val path=m.groupValues[1]
                if (GameAgent.safe(path)) return Target(id,Type.MOD,path,m.groupValues[2])
            }
            val suffix=" · 파일 대조 완료 · 게임 내 표시는 미확인"
            if (body.endsWith(suffix) && GameAgent.safe(body.removeSuffix(suffix))) return Target(id,Type.KOREAN,body.removeSuffix(suffix))
            return Target(id,Type.UNKNOWN)
        }
        return Target(requested.orEmpty(),Type.UNKNOWN)
    }
}
