package com.orm.typokeyboard

/**
 * 인터넷 없이 동작하는 규칙 기반 오타/맞춤법 검사기.
 * 메신저에서 자주 틀리는 표현 위주로 찾고, 고칠 말을 제안한다.
 */
object TypoChecker {

    data class Issue(
        val start: Int,
        val end: Int,
        val original: String,
        val replacement: String,
        val reason: String,
    )

    private class Rule(
        val regex: Regex,
        val reason: String,
        val fix: (MatchResult) -> String?,
    )

    private fun jongOf(c: Char): Int = if (c in '가'..'힣') (c - '가') % 28 else -1
    private const val JONG_RIEUL = 8
    private fun hasRieul(c: Char) = jongOf(c) == JONG_RIEUL

    private fun rule(pattern: String, replacement: String, reason: String) =
        Rule(Regex(pattern), reason) { m ->
            var out = replacement
            for (i in m.groupValues.indices.reversed()) out = out.replace("$$i", m.groupValues[i])
            out
        }

    private fun word(from: String, to: String, reason: String) =
        Rule(Regex(Regex.escape(from)), reason) { to }

    /** 앞에 오는 규칙일수록 우선한다(겹치면 앞 규칙 채택). */
    private val rules: List<Rule> = listOf(
        // ── 되/돼 ─────────────────────────────
        rule("(?<![가-힣])(?:안|않)(?:되|돼)(요|서|야)", "안 돼$1", "'안 돼'로 띄어 쓰고, '되어'의 준말은 '돼'예요"),
        rule("(?<![가-힣])(?:안|않)(?:됬|됐)", "안 됐", "'안 됐'으로 띄어 써요"),
        rule("(?<![가-힣])(?:안|않)(?:되|돼)(?=[\\s.,!?~ㅠㅜㅋㅎ]|$)", "안 돼", "문장 끝에서는 '안 돼'예요"),
        rule("(?<![가-힣])(?:안|않)돼", "안 돼", "'안'은 띄어 써요"),
        rule("(?<![가-힣])않되", "안 되", "부정은 '안 되'예요"),
        rule("(?<![가-힣])않(해|하|할|한|가|갈|와|먹|봐|보|줘|주)", "안 $1", "동사 앞 부정은 '안'이에요"),
        rule("됬", "됐", "'되었'의 준말은 '됐'이에요"),
        rule("되(요|서|써|야)", "돼$1", "'되어'의 준말은 '돼'예요 (되어요→돼요)"),
        rule("뵈요", "봬요", "'뵈어요'의 준말은 '봬요'예요"),
        rule("뵜", "뵀", "'뵈었'의 준말은 '뵀'이에요"),
        rule("됄", "될", "'될'이 맞아요"),

        // ── ㄹ게 / ㄹ걸 / ㄹ 거 / ㄹ 때 ─────────
        Rule(Regex("([가-힣])께(?=요|[\\s.,!?~ㅋㅎㅠㅜ^]|$)"), "'-ㄹ게'는 '께'가 아니라 '게'예요") { m ->
            val p = m.groupValues[1][0]
            if (hasRieul(p) && p != '들') "${p}게" else null
        },
        Rule(Regex("([가-힣])껄"), "'-ㄹ걸'은 '껄'이 아니라 '걸'이에요") { m ->
            val p = m.groupValues[1][0]
            if (hasRieul(p) && p != '들') "${p}걸" else null
        },
        Rule(Regex("([가-힣])꺼(?=[가-힣\\s.,!?~]|$)"), "'-ㄹ 거'는 '거'로 쓰고 띄어 써요") { m ->
            val p = m.groupValues[1][0]
            if (hasRieul(p) && p != '들') "$p 거" else null
        },
        Rule(Regex("([가-힣])(것|거)(?![리벗품])(같)?"), "의존 명사 '것/거'는 띄어 써요") { m ->
            val p = m.groupValues[1][0]
            val tail = if (m.groupValues[3].isNotEmpty()) " 같" else ""
            if (hasRieul(p) && p != '들') "$p ${m.groupValues[2]}$tail" else null
        },
        Rule(Regex("([가-힣])때(?!문)"), "'때'는 띄어 써요 (갈때→갈 때)") { m ->
            val p = m.groupValues[1][0]
            if (hasRieul(p) && p != '들' && p != '물') "$p 때" else null
        },
        Rule(Regex("([가-힣])수(\\s?)(있|없)"), "'수'는 띄어 써요 (할수있다→할 수 있다)") { m ->
            val p = m.groupValues[1][0]
            if (hasRieul(p)) "$p 수 ${m.groupValues[3]}" else null
        },
        rule("(?<=\\s)수(있|없)", "수 $1", "'수 있다/없다'는 띄어 써요"),
        rule("(것|거)같", "$1 같", "'것 같다'는 띄어 써요"),

        // ── -려고 ──────────────────────────────
        word("할려고", "하려고", "'하려고'가 맞아요"),
        word("할려면", "하려면", "'하려면'이 맞아요"),
        word("갈려고", "가려고", "'가려고'가 맞아요"),
        word("볼려고", "보려고", "'보려고'가 맞아요"),
        word("줄려고", "주려고", "'주려고'가 맞아요"),
        word("올려고", "오려고", "'오려고'가 맞아요"),
        word("먹을려고", "먹으려고", "'먹으려고'가 맞아요"),
        word("될려고", "되려고", "'되려고'가 맞아요"),

        // ── 자주 틀리는 단어 ────────────────────
        word("몇일", "며칠", "'며칠'이 표준어예요"),
        word("몇 일", "며칠", "'며칠'이 표준어예요"),
        word("몇칠", "며칠", "'며칠'이 표준어예요"),
        word("어떻해", "어떡해", "'어떻게 해'의 준말은 '어떡해'예요"),
        word("어떻하", "어떡하", "'어떡하다'가 맞아요"),
        word("어떡게", "어떻게", "'어떻게'가 맞아요"),
        word("웬지", "왠지", "'왜인지'의 준말은 '왠지'예요"),
        word("왠만", "웬만", "'웬만하다'가 맞아요"),
        word("왠일", "웬일", "'웬일'이 맞아요"),
        word("왠걸", "웬걸", "'웬걸'이 맞아요"),
        word("금새", "금세", "'금시에'의 준말은 '금세'예요"),
        word("오랫만", "오랜만", "'오랜만'이 맞아요"),
        word("오랜동안", "오랫동안", "'오랫동안'이 맞아요"),
        word("일일히", "일일이", "'일일이'가 맞아요"),
        word("깨끗히", "깨끗이", "'깨끗이'가 맞아요"),
        word("틈틈히", "틈틈이", "'틈틈이'가 맞아요"),
        word("곰곰히", "곰곰이", "'곰곰이'가 맞아요"),
        word("꼼꼼이", "꼼꼼히", "'꼼꼼히'가 맞아요"),
        word("솔직이", "솔직히", "'솔직히'가 맞아요"),
        word("희안", "희한", "'희한하다'가 맞아요"),
        word("설겆이", "설거지", "'설거지'가 맞아요"),
        word("역활", "역할", "'역할'이 맞아요"),
        word("문안하", "무난하", "'무난하다'가 맞아요"),
        word("어의없", "어이없", "'어이없다'가 맞아요"),
        word("어의가 없", "어이가 없", "'어이가 없다'가 맞아요"),
        word("구지", "굳이", "'굳이'가 맞아요"),
        word("궂이", "굳이", "'굳이'가 맞아요"),
        word("닥달", "닦달", "'닦달'이 맞아요"),
        word("가르키", "가리키", "방향은 '가리키다', 지식은 '가르치다'예요"),
        word("설레임", "설렘", "'설렘'이 맞아요"),
        word("있슴", "있음", "'있음'이 맞아요"),
        word("없슴", "없음", "'없음'이 맞아요"),
        word("했슴", "했음", "'했음'이 맞아요"),
        word("읍니다", "습니다", "'-습니다'가 맞아요"),
        word("제작년", "재작년", "'재작년'이 맞아요"),
        word("내노라", "내로라", "'내로라하다'가 맞아요"),
        word("일부로", "일부러", "'일부러'가 맞아요"),
        word("쉽상", "십상", "'십상'이 맞아요"),
        word("어줍잖", "어쭙잖", "'어쭙잖다'가 맞아요"),
        word("통채", "통째", "'통째로'가 맞아요"),
        word("윗어른", "웃어른", "'웃어른'이 맞아요"),
        word("윗층", "위층", "'위층'이 맞아요"),
        word("바램", "바람", "'바라다'의 명사형은 '바람'이에요"),
        word("아니예요", "아니에요", "'아니에요'가 맞아요"),
        word("거에요", "거예요", "'거예요'가 맞아요"),
        word("꺼에요", "거예요", "'거예요'가 맞아요"),
        word("들어나", "드러나", "'드러나다'가 맞아요"),
        word("알맞는", "알맞은", "'알맞은'이 맞아요"),
        word("되물림", "대물림", "'대물림'이 맞아요"),
        word("애띤", "앳된", "'앳되다'가 맞아요"),
        word("곱배기", "곱빼기", "'곱빼기'가 맞아요"),
        word("육계장", "육개장", "'육개장'이 맞아요"),
        word("찌게", "찌개", "'찌개'가 맞아요"),
        word("떡볶기", "떡볶이", "'떡볶이'가 맞아요"),
        word("트름", "트림", "'트림'이 맞아요"),
        word("희노애락", "희로애락", "'희로애락'이 맞아요"),
        word("폐쇠", "폐쇄", "'폐쇄'가 맞아요"),
        word("추스리", "추스르", "'추스르다'가 맞아요"),
        word("주구장창", "주야장천", "'주야장천'이 표준어예요"),
        word("건들이", "건드리", "'건드리다'가 맞아요"),
        word("삼가해", "삼가", "'삼가다'가 기본형이에요 (삼가 주세요)"),

        // ── 영어 오타 ──────────────────────────
        rule("(?i)\\bteh\\b", "the", "영어 오타"),
        rule("(?i)\\badn\\b", "and", "영어 오타"),
        rule("(?i)\\brecieve", "receive", "영어 오타"),
        rule("(?i)\\bthier\\b", "their", "영어 오타"),
        rule("(?i)\\bwich\\b", "which", "영어 오타"),
        rule("(?i)\\bbecuase\\b", "because", "영어 오타"),
        rule("(?i)\\bdefinately\\b", "definitely", "영어 오타"),
        rule("(?i)\\bseperate", "separate", "영어 오타"),
        rule("(?i)\\boccured\\b", "occurred", "영어 오타"),
        rule("(?i)\\buntill\\b", "until", "영어 오타"),
        rule("(?i)\\balot\\b", "a lot", "영어 오타"),
        rule("(?i)\\btommorow\\b", "tomorrow", "영어 오타"),
        rule("(?i)\\btomorow\\b", "tomorrow", "영어 오타"),
        rule("(?<![A-Za-z'])i(?=\\s|'m|'ll|'ve|'d)", "I", "영어 'I'는 대문자예요"),

        // ── 띄어쓰기/중복 ───────────────────────
        rule("(?<![가-힣A-Za-z])([가-힣A-Za-z]{2,}) \\1(?![가-힣A-Za-z])", "$1", "같은 단어가 두 번 쓰였어요"),
        rule("(?<=\\S) {2,}(?=\\S)", " ", "공백이 여러 개예요"),
        rule(" +(?=[.,!?])", "", "문장부호 앞 공백"),
    )

    fun check(text: String): List<Issue> {
        val accepted = mutableListOf<Issue>()
        for (r in rules) {
            for (m in r.regex.findAll(text)) {
                val rep = r.fix(m) ?: continue
                if (rep == m.value) continue
                val s = m.range.first
                val e = m.range.last + 1
                if (accepted.any { s < it.end && it.start < e }) continue
                accepted.add(Issue(s, e, m.value, rep, r.reason))
            }
        }
        return accepted.sortedBy { it.start }
    }

    /** 주어진 수정들을 적용한 새 문자열 */
    fun apply(text: String, issues: List<Issue>): String {
        val sb = StringBuilder()
        var pos = 0
        for (i in issues.sortedBy { it.start }) {
            if (i.start < pos) continue
            sb.append(text, pos, i.start).append(i.replacement)
            pos = i.end
        }
        sb.append(text, pos, text.length)
        return sb.toString()
    }
}
