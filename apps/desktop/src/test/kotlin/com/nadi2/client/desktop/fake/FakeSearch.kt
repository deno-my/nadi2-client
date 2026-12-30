package com.nadi2.client.desktop.fake

/** What a search for "Penang" finds, as `GET /search` answers for one space. */
object FakeSearch {
    fun answer(query: String, space: String, trip: Boolean = false): String {
        val hits = when {
            !query.contains("penang", ignoreCase = true) -> ""
            space == "work" ->
                """{"kind":"file","botId":"work-bot-3","botName":"Launch plan","title":"Penang launch.pdf","snippet":"application/pdf","messageId":"m9","artifactId":"a9"}"""
            else ->
                """{"kind":"message","botId":"${FakeBots.TRAVEL}","botName":"Travel planner","title":"Travel planner","snippet":"\u2026two nights in **Penang** with a morning at the jetties and lunch after","messageId":"m4","seq":4},
                {"kind":"link","botId":"${FakeBots.TRAVEL}","botName":"Travel planner","title":"penanghotels.example","snippet":"https://www.penanghotels.example/areca","messageId":"m5","url":"https://www.penanghotels.example/areca"},
                {"kind":"routine","botId":"${FakeBots.RESEARCHER}","botName":"Researcher","title":"Penang weather","snippet":"Check the weather in Penang each Friday","routineId":"r7"}""" + if (trip) ",$TRIP_HITS" else ""
        }
        return """{"hits":[$hits]}"""
    }

    private const val TRIP = """"groupId":"${FakeNadi2Server.TRIP}","groupName":"${FakeNadi2Server.TRIP}""""
    private const val TRIP_HITS = """{"kind":"message",$TRIP,"title":"${FakeNadi2Server.TRIP}","snippet":"Three hotels in **Penang** are close to the ferry.","messageId":"m3","seq":3},
                {"kind":"file",$TRIP,"title":"Penang budget.pdf","snippet":"application/pdf","messageId":"m2","artifactId":"a2","seq":2},
                {"kind":"link",$TRIP,"title":"penangferry.example","snippet":"https://penangferry.example/times","messageId":"m2","url":"https://penangferry.example/times","seq":2}"""
}
