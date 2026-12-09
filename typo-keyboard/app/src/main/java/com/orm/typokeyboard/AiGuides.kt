package com.orm.typokeyboard

/** 설정 화면의 'AI별 연결 방법' 안내. 누르면 펼쳐지는 내용이다. */
data class AiGuide(
    val title: String,
    val steps: String,
    /** '키 만드는 페이지 열기' 버튼들: 이름 → 주소 */
    val links: List<Pair<String, String>>,
)

object AiGuides {
    val CLAUDE = AiGuide(
        title = "Claude (Anthropic) 연결 방법",
        steps = """
① 휴대폰이나 컴퓨터 브라우저에서 console.anthropic.com 에 들어가 가입·로그인해요.
   (claude.ai 채팅 계정과 따로 쓰는 개발자용 페이지예요)
② 왼쪽 메뉴 Settings → Billing 에서 카드를 등록하고 크레딧을 충전해요. (먼저 충전하고 쓴 만큼 빠지는 방식)
③ 메뉴 API Keys → Create Key → 이름(예: 키보드)을 넣고 만들기.
④ sk-ant- 로 시작하는 키가 한 번만 보여요. 바로 복사해 두세요.
⑤ 이 앱의 AI 목록에서 'Claude (Anthropic)'를 고르고, API 키 칸에 붙여 넣어요.
⑥ 모델 칸은 비워 두면 기본값을 써요.
⑦ '저장하고 이 AI 사용' → '연결 테스트'를 눌러 'Hello'가 나오면 끝!

※ Claude Pro·Max 월 구독으로는 쓸 수 없고, 위 개발자 크레딧에서 요금이 나가요.
        """.trimIndent(),
        links = listOf("Claude 키 만드는 페이지 열기" to "https://console.anthropic.com/settings/keys"),
    )

    val OPENAI = AiGuide(
        title = "ChatGPT (OpenAI) 연결 방법",
        steps = """
① 브라우저에서 platform.openai.com 에 들어가 로그인해요. (ChatGPT 계정으로 로그인할 수 있어요)
② 오른쪽 위 설정(톱니) → Billing 에서 카드를 등록하고 크레딧을 충전해요.
③ 메뉴 API keys → Create new secret key → 이름을 넣고 만들기.
④ sk- 로 시작하는 키가 한 번만 보여요. 바로 복사해 두세요.
⑤ 이 앱에서 'ChatGPT (OpenAI)'를 고르고, API 키 칸에 붙여 넣어요.
⑥ 모델 칸은 비워 두면 기본값을 써요.
⑦ '저장하고 이 AI 사용' → '연결 테스트'로 확인!

※ ChatGPT Plus·Pro 월 구독으로는 쓸 수 없어요. API 요금은 따로 나가요.
        """.trimIndent(),
        links = listOf("OpenAI 키 만드는 페이지 열기" to "https://platform.openai.com/api-keys"),
    )

    val GEMINI = AiGuide(
        title = "Gemini (Google) 연결 방법",
        steps = """
① 브라우저에서 aistudio.google.com 에 들어가 구글 계정으로 로그인해요.
② 왼쪽 아래(또는 위) 'Get API key' → 'API 키 만들기(Create API key)'.
③ AIza 로 시작하는 키를 복사해요.
④ 이 앱에서 'Gemini (Google)'를 고르고, API 키 칸에 붙여 넣어요.
⑤ 모델 칸은 비워 두면 기본값을 써요.
⑥ '저장하고 이 AI 사용' → '연결 테스트'로 확인!

※ 카드 등록 없이 쓸 수 있는 무료 사용량이 있어요. 하루 한도가 있고, 조건은 구글 정책에 따라 바뀔 수 있어요.
※ Gemini Advanced(구글 원) 월 구독과는 별개예요.
        """.trimIndent(),
        links = listOf("Gemini 키 만드는 페이지 열기" to "https://aistudio.google.com/apikey"),
    )

    val CUSTOM = AiGuide(
        title = "기타 AI (OpenRouter · DeepSeek · Grok 등) 연결 방법",
        steps = """
여러 AI를 한 키로 쓰려면 OpenRouter가 편해요.

① 아래 버튼으로 쓰려는 서비스의 키 페이지에 들어가 가입·로그인해요.
② 그 서비스에서 크레딧을 충전하고 API 키를 만들어 복사해요.
③ 이 앱에서 '기타 AI'를 고르고 API 키 칸에 붙여 넣어요.
④ '주소' 칸 아래 칩에서 같은 서비스(OpenRouter, DeepSeek, xAI…)를 눌러 주소를 채워요.
⑤ '모델' 칸에 그 서비스의 모델 이름을 넣어요. (서비스의 Models 페이지에 나와 있어요)
   예) OpenRouter: anthropic/claude-sonnet-… 처럼 '회사/모델' 형식
⑥ '저장하고 이 AI 사용' → '연결 테스트'로 확인!

※ OpenAI 방식(/chat/completions)을 지원하는 서비스면 대부분 연결돼요.
        """.trimIndent(),
        links = listOf(
            "OpenRouter 키 페이지" to "https://openrouter.ai/keys",
            "DeepSeek 키 페이지" to "https://platform.deepseek.com/api_keys",
            "xAI (Grok) 콘솔" to "https://console.x.ai",
        ),
    )

    fun of(p: Provider) = when (p) {
        Provider.CLAUDE -> CLAUDE
        Provider.OPENAI -> OPENAI
        Provider.GEMINI -> GEMINI
        Provider.CUSTOM -> CUSTOM
    }
}
