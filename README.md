# Kotoba for Android
[Android APK 다운로드](https://github.com/H0neying/Kotoba/releases/latest/download/kotoba.apk) · [최신 배포](https://github.com/H0neying/Kotoba/releases/latest)

앱 이름은 **Kotoba**입니다. 기존 앱을 삭제하지 않고 APK를 덮어 설치하세요. 1.1.0 앱에서는 설정 → 앱 업데이트에 **H0neying/Kotoba**를 입력해 새 버전을 받을 수 있습니다. 앱 실행 시 하루 한 번 새 버전을 확인하며, 마지막 설치는 Android에서 확인합니다.

배포 APK는 기존 앱과 같은 패키지·서명을 유지합니다. 1.1.1을 실행한 휴대폰에도 앱을 삭제하지 않고 업데이트 설치하세요.

한국어 사용자를 위한 일본어 학습 앱. 1.4.0 APK는 Android 8.0 이상 **arm64 휴대폰**용이며 기본 학습은 로그인·인터넷 없이 동작합니다.

## 1.4.1 · 일본어 말하기 권한

- 회화나 기본 따라 말하기에서 처음 **말하기**를 누르면 Kotoba가 마이크 권한을 요청합니다. **앱 사용 중에만 허용**을 선택하면 일본어 받아쓰기가 시작됩니다.
- 휴대폰의 음성 인식 서비스를 일본어로 호출하며, 오프라인 인식을 우선하도록 강제하지 않습니다. 인식 서비스가 인터넷을 사용할 수 있습니다. 인식된 문장이 답변 칸에 들어가며, 확인한 뒤 보내기를 누릅니다.
- 권한 거부 시 Kotoba의 권한 설정을 열 수 있습니다. 음성 인식에 실패하면 원인별 안내와 재시도·시스템 음성 입력·직접 입력을 제공합니다.

## 1.4.0 · API 키 없이 ChatGPT 로그인

**1.3.1 이하에서는 이번 APK가 기존 100MB 제한보다 커 앱 내 업데이트가 실패합니다. [APK를 브라우저에서 직접 다운로드](https://github.com/H0neying/Kotoba/releases/download/v1.4.0/kotoba.apk)하여 기존 앱 위에 설치하세요. 앱은 삭제하지 마세요.** 1.4.0부터 업데이트 허용 크기는 256MB이며 동일 서명·SHA-256·패키지 확인을 유지합니다.

1. 회화 연습 → 새 연습 → **ChatGPT 로그인 · 계정 관리 → 브라우저로 ChatGPT 로그인**을 선택합니다.
2. 본인 ChatGPT 계정으로 로그인한 뒤 Kotoba로 돌아옵니다. 이전 버전에서 연결했어도 새로 로그인해야 합니다.
3. 브라우저 연결이 안 되면 **기기 코드로 로그인**을 선택하고 안내된 코드를 공식 로그인 화면에 입력합니다. 계정/워크스페이스에서 기기 코드 로그인이 허용돼야 합니다.
4. AI 연결을 ChatGPT로 선택하고 회화를 시작합니다. API 키는 필요하지 않습니다. 계정의 Codex 사용 권한·한도가 적용되며 SNU 기관 정책을 우회하지 않습니다. 무료 계정 제공 범위는 OpenAI의 현재 조건에 따라 달라집니다.

- [ETLAssistant](https://github.com/manig235/ETLAssistant)의 앱 내부 Codex 실행·로그인 구조를 참고해 Java로 구현했습니다. 공식 [Codex app-server](https://learn.chatgpt.com/docs/app-server)를 private stdio로 사용하며 토큰을 임의의 GPT 엔드포인트나 다른 서버에 전달하지 않습니다.
- 공식 OpenAI Codex **rust-v0.170.0** arm64 app-server·code-mode-host를 포함합니다. 이 때문에 APK는 약 123MB, 압축 해제한 실행 모듈은 약 300MB입니다. 설치 시 추가 여유 공간이 필요합니다.
- 원본 다운로드와 ELF의 SHA-256을 고정하고 검사합니다. Android 설치 라이브러리 경로에서 실행하기 위해 app-server의 읽기 전용 영역에 있는 helper 파일명 두 곳만 같은 길이로 변경합니다. 실행 코드는 바꾸지 않습니다. 빌드 스크립트에 검증값과 변경 위치를 공개합니다.
- 기존 Gemini는 선택 기능으로 유지합니다. 503 응답에만 짧은 대기 후 최대 두 번 재시도하며, 서버 혼잡으로 계속 실패하면 키를 유지하고 안내합니다. 400/401/403/429 또는 잘린 응답에는 자동 재시도를 적용하지 않습니다. [Google 오류 안내](https://aistudio.google.com/docs/api-errors).
- SQLite 스키마·문제 ID·한자 훈음·후리가나·일본어 직접 입력 문제와 JSON 백업·복원은 유지합니다.

## 1.3.1 · Gemini 키 입력 수정과 일본어 직접 쓰기

- Gemini 키를 20~256자의 영문·숫자·일부 기호로 제한하던 사전 검사를 제거했습니다. 새 키의 길이·기호를 임의로 판정하지 않고 Google의 실제 인증 결과로 확인합니다. HTTP 헤더에 넣을 수 있는 문자와 8KB 길이 한도만 보호하며, 서비스 계정 JSON·PEM 파일·URL 입력은 제외합니다.
- 붙여넣기 공백·줄바꿈·보이지 않는 복사 문자와 바깥 따옴표, `x-goog-api-key:` 표기를 정리합니다. 정리한 값은 Google 확인에 성공한 뒤에만 암호화 저장합니다. 확인 실패로 기존 저장 키를 덮어쓰지 않습니다.
- 키를 확인하는 동안 진행 상태를 표시하고 Google 거부는 HTTP 상태와 함께 구분합니다. 키 값은 오류 메시지나 로그에 표시하지 않습니다. 키 발급 화면을 열었다 돌아와도 입력 창을 유지합니다.
- **‘배운 예문을 완성하세요’ 문제를 일본어 직접 입력으로 변경했습니다.** 수업과 복습에서 입력 후 정답을 확인하며, 선택한 경우에만 섞인 단어 힌트를 보여줍니다.
- 예문에 제공된 읽기를 이용해 한자·히라가나·혼합 표기를 인정합니다. 띄어쓰기와 문장부호는 허용하되 잘못된 시제나 빠진 단어는 구분합니다. 후리가나·힌트 전환으로 작성한 문장이나 채점 결과를 지우지 않습니다.
- 기존 문제 ID·SQLite·백업과 1.3.0 학습 기능을 유지합니다.

## 1.3.0 · Gemini 무료 API와 다양한 학습

- 회화 시작 화면에서 **Gemini / ChatGPT**를 고릅니다. Gemini는 본인의 Google AI Studio 키를 휴대폰에서 직접 등록하며, 키를 APK·소스·학습 백업에 넣지 않습니다.
- **Gemini 3.1 Flash-Lite**를 사용합니다. 무료 제공량이 있는 모델이며 무료 프로젝트에도 한도가 있습니다. 앱이 유료 결제를 설정하거나 다른 유료 모델로 자동 전환하지 않습니다. 이미 결제를 연결한 프로젝트의 키를 사용하면 Google 과금이 적용될 수 있습니다. 앱은 키만으로 결제 상태를 확인할 수 없습니다.
- 무료 Gemini 서비스로 보낸 대화가 Google 서비스 개선에 사용될 수 있습니다. [요금·무료 제공 조건](https://aistudio.google.com/docs/pricing), [API 키 안내](https://aistudio.google.com/docs/api-key)를 확인하세요.
- SNU 로그인에서 보고된 `3p_delegated_access_policy_denied`는 외부 앱 권한 위임이 정책상 거부된 상태로 해석합니다. 기관 관리자에게 허용 여부를 확인해야 하며, 앱에서 기관 정책을 우회하지 않습니다. 앱 안에도 해당 오류 안내를 추가했습니다.
- 무료 ChatGPT 계정 로그인과 GPT 사용 권한은 다릅니다. Gemini API 연결은 별도 서비스이며 ChatGPT 계정의 유료 구독이 필요하지 않습니다. [ChatGPT 외부 앱 사용 안내](https://learn.chatgpt.com/docs/sign-in-with-chatgpt).
- 수업 문제는 **10문항 혼합 세션**으로 구성합니다. 문법·어휘 뜻·일본어 표현·단어 읽기·듣기·문장 조립·짧은 독해·상황 회화를 섞고, 완료한 수업이 있으면 2문항을 복습으로 포함합니다. 새 방문에서는 어휘 문항을 바꿔 냅니다.
- 전체 문제 은행은 **1,272문항**입니다. 기존 문제 순서와 복습 ID를 유지하고 독해·상황 회화 120문항을 뒤에 추가했습니다. 오답·복습 기록은 섞인 세션 순서가 아닌 원래 문제 ID에 저장합니다.
- 한자 5개 코너에서 한국식 훈(뜻)·음과 한국 대응 자형을 봅니다. 기존 한자 표시 토글로 켜고 끌 수 있습니다.
- 수업 소개·문제·기본 따라 말하기에 **후리가나 ON/OFF**를 추가했습니다. 예문·어휘·독해의 제공된 읽기를 표시하고, 읽기 정답을 묻는 문제에서는 제출 전 읽기를 숨깁니다. 설정은 SQLite와 백업에 포함합니다.
- 60개 수업 모두에 **한국어와 비교하기**를 추가했습니다. 예를 들어 ‘음악을 좋아합니다’와 音楽が好きです의 조사 차이, 한국어 ‘-아야 한다’와 일본어의 부정형 연결을 설명합니다.

### 휴대폰에서 Gemini 연결

1. 기존 앱을 삭제하지 않고 업데이트합니다.
2. 홈 → 회화 연습 → 새 연습 → **Gemini API 키 연결** → **무료 키 만들기**를 누릅니다.
3. Google AI Studio에서 본인의 개인 Google 계정으로 키를 만들고, 휴대폰의 앱 설정 창에 직접 붙여 넣어 **키 확인 후 저장**을 누릅니다. 무료 사용을 원하면 결제를 연결하지 않은 프로젝트를 사용하세요. 프로젝트 인증·국가·계정·할당량 조건은 Google 안내를 따릅니다.
4. 새 연습에서 Gemini를 선택하고 시작합니다. 대화의 제공자는 기록에 함께 저장하며, 옛 ChatGPT 대화를 자동으로 Gemini에 전송하지 않습니다.

키를 채팅·GitHub 등에 올리지 마세요. 휴대폰에서 입력한 키는 Android Keystore로 암호화한 별도 비백업 저장소에만 둡니다. **계정·설정 → 휴대폰의 Gemini 키 삭제**는 로컬 키만 제거하며, 원격 키 폐기는 AI Studio에서 합니다.

## 기존 1.2.0 회화

- 홈의 **회화 연습**, 수업의 **이 수업으로 회화 연습**에서 Android 네이티브 화면을 엽니다.
- 카페·여행·쇼핑·일상·직장·자유 회화와 입문~N1 연습 단계, 직접 입력하는 연습 규칙을 지원합니다.
- 연결한 본인 ChatGPT 계정·선택 모델로 대화하며, 한 번에 일본어 질문 하나를 기다립니다. 한국어 해석 ON/OFF, 핵심 오류 교정, 답변 힌트, 5차례마다 표현 복습을 요청합니다.
- 휴대폰 음성 인식 결과를 확인·수정한 뒤 보내고, 일본어 오프라인 음성으로 듣거나 자동 듣기를 켤 수 있습니다.
- 최근 대화 10개, 대화당 15차례 답변과 작성 중 문장을 기존 SQLite 스냅샷에 보관하고 학습 JSON 백업·복원에 포함합니다. 오래된 백업은 대화 없이 복원됩니다.
- 전송·응답 저장 실패 시 대화를 유지하고 재요청·내 답변 수정을 제공합니다. 뒤로 돌아가도 진행 중 응답은 앱 프로세스가 살아 있는 동안 저장하며, 앱이 종료되면 마지막 저장 지점에서 재요청합니다.
- ChatGPT의 기존 대화·메모리·맞춤 GPT는 자동으로 가져오지 않습니다. 기존 규칙은 시작 화면의 **원하는 연습 규칙**에 넣을 수 있습니다. 말하기·듣기는 Android 음성 기능을 사용하며 ChatGPT 실시간 음성 세션과는 다릅니다.

계정의 권한·요금제·사용 한도가 적용됩니다. 계정 연결·사용 권한이 없는 경우에도 기존 오프라인 학습과 따라 말하기는 유지됩니다. 대화 내용은 보내기를 누를 때 해당 연습의 문맥과 함께 OpenAI로 전송됩니다. 음성 인식 앱은 별도로 인터넷을 사용할 수 있습니다.

## 기존 기능

- 상용한자 2,136자 전체의 한국어 뜻·한자음과 한국 대응 자형.
- 国 → 國, 学 → 學, 読 → 讀처럼 비교하고 弁 → 辨·辯·瓣 등 복수 대응자도 표시합니다.
- 한국 한자 / 한국 뜻 / 한국 음 / 일본 음독 / 일본 훈독의 터치 ON/OFF. 설정은 SQLite·JSON 백업에 포함합니다.
- 기본 문제 192개 → 1,152개. 기존 문제 순서를 보존해 이전 복습 ID를 유지했습니다.
- 각자의 ChatGPT 계정 연결과 모델 선택, 앱 내 GPT 퀴즈 생성·풀이·최근 10개 저장.
- GitHub 새 버전 자동 확인, APK 무결성·패키지·버전·서명 검증 후 Android 설치 안내.

60개 핵심 수업과 24개 진단 문항을 제공합니다. 공식 JLPT 종합 교재 또는 합격 판정은 아닙니다.

## 일본어 음성 설치

일본어 오프라인 음성이 없으면 듣기에서 설치 안내를 표시합니다. 음성 엔진의 ACTION_INSTALL_TTS_DATA 화면을 열고 지원하지 않으면 Android TTS 설정으로 안내합니다. 돌아오면 엔진을 다시 초기화하고 음성이 설치됐으면 요청했던 문장을 다시 재생합니다. 설정에도 설치·확인 버튼이 있습니다. 실제 다운로드는 사용자가 시스템 화면에서 승인합니다.

## ChatGPT 계정과 기본 학습

기본 문제·한자·복습·음성 읽기·저장·백업은 로그인 없이 사용합니다. ChatGPT 생성 기능만 계정의 지원 요금제와 사용 권한이 필요합니다. 권한 거절·접속 실패·사용 한도 초과가 기본 학습을 막지 않습니다.

설정의 **ChatGPT 로그인 · 계정 관리**에서 시스템 브라우저로 로그인합니다. 연결 계정 하나를 보관하며 다른 계정으로 로그인하면 교체합니다. 계정 변경·로그아웃으로 기기의 학습 기록을 지우지 않습니다. Gemini 대화는 제공자를 자동 변경하지 않으며 ChatGPT도 이전 대화·메모리·맞춤 GPT를 가져오지 않습니다.

공식 Codex의 브라우저 PKCE 로그인 또는 기기 코드 로그인을 사용합니다. [Codex 인증](https://learn.chatgpt.com/docs/auth), [app-server 인증 계약](https://learn.chatgpt.com/docs/app-server)을 따릅니다. 예전 Sign in with ChatGPT 위임 토큰과 혼용하지 않습니다.

- 초기 OAuth·PKCE·콜백 검증은 공식 app-server가 담당합니다. 새 로그인으로 받은 토큰만 저장하며 PC의 Codex 인증 파일이나 브라우저 쿠키는 읽지 않습니다.
- 로그인 완료 시 임시 private auth.json을 Android Keystore의 AES-GCM 보관소로 옮긴 뒤 실행 프로세스·임시 디렉터리를 닫습니다. 로그인 중에는 Codex가 자체 토큰 파일을 앱의 비백업 영역에 잠시 사용합니다. 앱이 비정상 종료돼 남은 임시 파일은 다음 시작 때 제거합니다.
- 회화 실행은 ephemeral credentials와 외부 토큰 계약을 사용합니다. 갱신은 OpenAI에서 수행하고 계정 ID가 바뀌면 거부합니다. WebView·학습 백업에는 토큰을 전달하지 않습니다.
- private stdio·임시 읽기 전용 세션을 사용하고 shell·브라우저·연결 앱·플러그인 기능을 끄고 쓰기 권한이나 MCP 설정을 제공하지 않습니다. 모델 조회와 회화의 최종 완료 응답만 사용하며 서버 오류 원문은 사용자에게 노출하지 않습니다.
- musl DNS 연결에는 무작위 인증을 요구하는 loopback CONNECT 프록시를 사용합니다. 허용된 OpenAI 호스트의 공개 IP/443만 연결하며 TLS 검증을 끄지 않습니다. 인증서는 Android 기본 신뢰 저장소에서 가져옵니다.
- 생성 버튼을 누를 때 선택한 수업 내용을, 회화에서는 해당 대화·연습 규칙만 전송. 전체 학습 기록은 전송하지 않음.
- GPT 문제의 형식·보기·정답을 검사하지만 생성 내용에는 오류가 있을 수 있음.
- 브라우저 로그인 동안만 전경 서비스를 사용하고 완료·취소·시간 초과 후 종료.

## SQLite와 백업

learning-progress.db는 앱 내부 SQLite이며 캐시가 아닙니다. 저장 트랜잭션이 완료된 뒤 성공을 알리고 최근 5개 스냅샷을 유지합니다. 기존 데이터베이스 스키마·버전은 변경하지 않았습니다.

문서 선택기로 JSON 백업을 저장·복원하고 이전 1.0 백업도 지원합니다. 복원은 미리보기와 확인 후 수행합니다. ChatGPT 로그인 정보와 업데이트 설정은 학습 백업에 포함하지 않습니다. 앱 삭제·데이터 초기화 전에는 먼저 백업하세요. 자동 클라우드 백업은 비활성화돼 있습니다.

학습 WebView는 허용된 번들 파일만 로컬 HTTPS 출처에서 읽으며 브라우저 저장소·파일 접근·외부 네트워크 콘텐츠를 허용하지 않습니다. 인터넷 권한은 네이티브 Gemini API·ChatGPT 연결과 GitHub 업데이트에 사용합니다. 회화 UI는 Android 뷰이며 Gemini 키나 ChatGPT 로그인 정보는 WebView에 전달하지 않습니다. 학습 UI의 지연 저장이 최신 회화 기록을 덮어쓰지 않도록 저장 시 SQLite의 회화를 병합하며, 명시적 백업 복원·초기화만 회화 기록을 교체합니다.

## Windows 빌드·테스트

고정 도구: JDK 17–23(21 권장), Node.js 24 LTS, AGP 8.9.2, Gradle 8.11.1, SDK 35, Build-Tools 35.0.0, Java 17 소스, AndroidX WebKit 1.12.1.

Node가 별도 경로에 있다면 KOTOBA_NODE에 node.exe 경로를 설정합니다. scripts/windows.ps1은 빌드 전 scripts/prepare-codex.mjs를 실행해 공식 모듈 약 122MB를 프로젝트 옆 .tools에 다운로드·검증합니다. 생성된 jniLibs와 원본 모듈은 Git에 넣지 않습니다. Android Studio에서 직접 빌드할 때는 먼저 `node scripts/prepare-codex.mjs`를 실행하세요. 재현 가능한 원본 해시·패치 후 해시는 생성된 jniLibs/arm64-v8a/receipt.json에 기록됩니다. 원본·참고 프로젝트의 Apache-2.0 고지와 라이선스는 APK의 assets/licenses에 포함합니다.

프로젝트 옆 .tools/jdk와 .tools/android-sdk를 인식합니다. 다른 PC에서는 해당 도구를 설치하거나 JAVA_HOME·ANDROID_HOME을 설정합니다. Gradle wrapper와 배포본은 고정 SHA-256으로 확인합니다.

~~~powershell
.\BUILD-APK.cmd
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\windows.ps1 -Task Verify -NoOpen
node --test tests/*.test.mjs
# 개발 기기 한 대를 연결한 뒤 실제 SQLite 테스트
.\TEST-DEVICE.cmd
~~~

APK: app/build/outputs/apk/distribution/app-distribution.apk
콘텐츠 재생성: node scripts/expand-content.mjs (Node.js 22 이상)
원본 수업·한국어 자료: scripts/data

## 서명·자동 업데이트·게시

version.properties에서 versionCode를 매번 증가시키고 versionName을 변경합니다.

distribution 빌드는 원래 1.0 앱의 app.kotobapath.offline.debug ID와 로컬 서명 키를 유지하면서 WebView 개발자 디버깅을 끕니다. 기본 서명 파일은 Windows 사용자 폴더의 .android/debug.keystore입니다. 이 키를 잃거나 바꾸면 기존 설치 위로 업데이트할 수 없으므로 별도로 안전하게 보관하세요.

앱 실행 시 하루 한 번 확인하며 수동 확인·자동 확인 해제·저장소 변경을 지원합니다. 앱이 닫힌 동안의 검사나 무인 설치는 구현하지 않았습니다.

1. 공개 GitHub Releases의 releases/latest/download/update.json 조회.
2. 더 높은 versionCode를 발견하면 안내.
3. 동의 후 다운로드하여 크기·SHA-256·패키지·버전·현재 앱과 같은 서명 검증.
4. Android 설치 출처 허용과 최종 설치 확인 후 업데이트.

공식 공개 저장소는 https://github.com/H0neying/Kotoba 입니다. 앱은 이 저장소의 최신 Release를 조회합니다. 1.1.0에 예전 주소를 직접 저장했던 경우에는 1.1.1 설치 시 공식 주소로 전환하며, 다른 사용자 지정 주소는 유지합니다.

공개 저장소를 만들고 공식 GitHub CLI에 로그인한 뒤 PC에서 게시할 수 있습니다. Node.js 22 이상이 필요합니다.

~~~powershell
.\PUBLISH-UPDATE.cmd GitHubAccount/kotoba-path
~~~

검사·빌드를 통과한 APK·update.json·SHA256SUMS를 Release에 올립니다. 서명 개인 키와 휴대폰 학습 기록은 업로드하지 않습니다. 기존 Release는 덮어쓰지 않으므로 버전을 올려 게시합니다.

### 서명한 APK 자동 게시

.github/workflows/publish-prebuilt.yml은 main에 release-assets/current 묶음을 반영하면 자동 실행됩니다. APK 해시·버전·저장소, 기본 학습 테스트, Android 소스 빌드·lint·JVM 테스트, 기존 서명과 Kotoba 앱 이름을 확인한 뒤 GitHub Release를 게시합니다. 서명 개인 키는 PC에만 보관하고 이미 서명한 APK만 GitHub에 올립니다. 서버에서 확인용으로 빌드한 APK는 게시하지 않습니다.

새 버전에서는 version.properties를 올려 로컬 빌드·검사를 실행한 뒤 다음으로 게시 묶음을 준비합니다.

~~~powershell
node scripts/create-update.mjs H0neying/Kotoba app/build/outputs/apk/distribution/app-distribution.apk release-assets/current
node scripts/stage-apk.mjs split
node scripts/verify-release.mjs H0neying/Kotoba
~~~

소스 변경과 release-assets/current를 함께 main에 반영하면 게시가 시작됩니다. 이미 공개한 버전은 교체하지 않습니다.

.github/workflows/release.yml은 별도 수동 실행용입니다. GitHub에서 직접 서명 빌드할 때만 KOTOBA_KEYSTORE_BASE64, KOTOBA_STORE_PASSWORD, KOTOBA_KEY_ALIAS, KOTOBA_KEY_PASSWORD를 비공개 Actions secrets에 등록해야 합니다. 현재 기본 게시 방식은 이 비밀 설정을 요구하지 않습니다.

## 검증 범위

2026-12-07 Windows에서 JavaScript 테스트 37개, JVM 테스트 32개를 통과했습니다. 60개 수업의 혼합 세션·원래 복습 ID, 한국어 비교 문법, 후리가나 정답 노출 방지·백업, 한자 표시 토글, 직접 쓰기의 한자·히라가나·혼합 표기 채점과 입력 유지, Gemini 키 복사·길이·기호·헤더 안전성 및 기존 회화 호환을 확인합니다. APK 빌드·Android lint·SQLite 기기 테스트 APK 컴파일도 검사합니다. 보고서는 app/build/reports/lint-results-distribution.html에 있습니다.

실제 SQLite 테스트 5개와 Codex 기기 테스트 2개는 연결 기기가 없어 실행하지 못했습니다. 사용자는 기존 휴대폰 업데이트가 정상임을 확인했습니다. 1.4.0의 실제 ChatGPT 로그인·토큰 갱신·회화와 Gemini 생성 응답·키보드·음성은 기기에서 확인해야 합니다. 별도의 빈 임시 홈으로 공식 Windows app-server의 초기화, 로그인 준비(PKCE URL), 취소, 비로그인 상태, ephemeral 읽기 전용 세션 생성까지 통과했습니다. 사용자 키를 수집하거나 출력하지 않았으며, 작업 환경에 키가 없어 실제 API 생성을 실행하지 않았습니다. 자동 검사와 실제 계정 검증은 구분하며 DEVICE-TEST.md에 절차가 있습니다.

## 데이터 출처

일본 상용한자·음훈은 kanji.json의 기존 문화청 출처를 유지합니다. 한국어 뜻·음은 libhangul(BSD 3-Clause), 자형 대응은 OpenCC(Apache 2.0)와 Unihan(Unicode 3.0)을 사용했습니다. 일부 일본 국자의 한국어 뜻풀이는 별도 편집했습니다.

원본 URL·해시·이용 고지는 scripts/data/korean-hanja.json과 앱 설정의 **한국 한자 데이터 출처·라이선스**에 포함합니다. 복수 대응자는 단어 문맥에 따라 구별해야 합니다.
