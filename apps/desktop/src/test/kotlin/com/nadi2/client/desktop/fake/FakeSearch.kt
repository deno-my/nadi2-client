package com.nadi2.client.desktop.fake

/** What a search for "Penang" finds, as `GET /search` answers for one space. */
object FakeSearch {
    fun answer(query: String, space: String): String {
        val hits = when {
            !query.contains("penang", ignoreCase = true) -> ""
            space == "work" ->
                """{"kind":"file","botId":"work-bot-3","botName":"Launch plan","title":"Penang launch.pdf","snippet":"application/pdf","messageId":"m9","artifactId":"a9"}"""
            else ->
                """{"kind":"message","botId":"${FakeBots.TRAVEL}","botName":"Travel planner","title":"Travel planner","snippet":"\u2026two nights in **Penang** with a morning at the jetties and lunch after","messageId":"m4","seq":4},
                {"kind":"link","botId":"${FakeBots.TRAVEL}","botName":"Travel planner","title":"penanghotels.example","snippet":"https://www.penanghotels.example/areca","messageId":"m5","url":"https://www.penanghotels.example/areca"},
                {"kind":"routine","botId":"${FakeBots.RESEARCHER}","botName":"Researcher","title":"Penang weather","snippet":"Check the weather in Penang each Friday","routineId":"r7"}"""
        }
        return """{"hits":[$hits]}"""
    }
}
