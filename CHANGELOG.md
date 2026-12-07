# Changelog

형식은 [Keep a Changelog](https://keepachangelog.com/ko/1.1.0/)를 따른다. 버전은 iOS와 독립된
semver다. `0.x`에서는 minor 버전에서도 공개 API가 바뀔 수 있다.

## [Unreleased]

### Not yet

- Maven Central 실제 발행(사용자 승인), commonmark-java upstream PR(D3a ③).

## [0.4.3] - 2026-12-07

### 추가

- Compose에 `RichMarkdown(markdown, revisionId = …, onDisplay = …)`를 추가했다. 같은 응답의 최종본을 파싱하는 동안 직전 서식을 유지한다. 재시도에 새 ID를 주면 이전 응답을 즉시 숨긴다.
- `onDisplay`는 현재 본문의 파싱 결과가 Compose에 반영되면 호출된다. 수식 이미지와 다이어그램은 이후에도 준비될 수 있다.

### 호환성

- 저수준 `RichMarkdownRenderModel.Request` 또는 `ParseIdentity`를 생성하거나 복사하는 사전 컴파일 모듈은 재컴파일이 필요하다. `Request.of`로 생성하는 경우도 포함한다.

## [0.4.2] - 2026-12-04

### 추가

- `RichMarkdownTheme.linkBadge`와 `RichMarkdownLinkBadge`. 호스트가 일치하는 링크를 Compose와 View에서 둥근 배지로 표시한다. 배지와 일반 링크는 기존 링크 열기 경로를 사용한다.

### 변경

- SSE 데모에서 사용자가 답변을 스크롤하면 자동 추적을 멈춘다. 답변 하단으로 이동하는 버튼과 읽는 위치를 확인하는 회귀 검사를 추가했다.

## [0.4.1] - 2026-12-02

블록 표시 확장 릴리스다. 소비 앱이 최상위 블록마다 조작 UI를 덧붙일 수 있게 하고, 받는 중인 코드 블록과 문단 중간 표시 수식의 표시를 iOS 0.10.1과 맞췄다.

### 추가

- `RichMarkdown(presentingBlocks = …)`: 최상위 블록마다 `RichMarkdownBlockInfo`(index·isLast·UTF-16 원문 범위·종류·펜스 상태·
  `source`·`codeSource`)와 블록 컴포저블을 넘겨, 소비 앱이 다시 파싱하지 않고 블록 주변에 컨트롤을 더한다 (iOS `presentingBlocks`).
- 코어 `ParsedDocument.blockSourceRanges`와 `ParsedBlock.CodeBlock.fence`(`Open`·`Closed`·`Indented`).
- `RichMarkdownCodeBlockOptions(showsDiagramControls = true)`: Compose 다이어그램 블록 헤더에 원문 복사와 코드·미리 보기 전환 버튼을
  둔다. 기본은 미리 보기이고, 받는 중인 코드 블록에는 표시하지 않는다. View 렌더러는 이 값을 쓰지 않는다 (iOS SwiftUI 전용과 같다).

### 변경

- 스트리밍으로 받는 중인 코드 블록(열린 펜스 + 스트리밍 tail)은 Compose·View 모두 다이어그램·하이라이트 없이 원문으로 그리고,
  펜스가 닫히거나 스트림이 끝나면 바꾼다. 정적 문서의 닫히지 않은 펜스는 지금처럼 다이어그램·하이라이트를 쓴다.
  View는 받는 중 tick 사이에 코드 뷰를 다시 만들지 않는다.
- `\[...\]`가 문단 중간에 있어도 같은 문단 안에서 닫히면 표시 수식으로 조판한다. 앞뒤 본문은 별도 문단으로 나눠 보존하며,
  이전처럼 원문 텍스트와 `nonParagraphDisplayDelimiter` 진단으로 남기지 않는다. opt-in `$$...$$`는 지금처럼 문단 전체를 감쌀 때만 블록이다 (iOS와 같다).
- Compose 최상위 블록이 원문 시작 위치를 key로 써서, 인덱스가 밀려도 블록 상태가 다른 블록으로 옮겨 가지 않는다.
- 수식이 없는 문서는 Markdown을 한 번만 파싱한다.
- 20 Hz 스트리밍 경로의 재구성을 줄였다. 스트리밍 append는 parse 게시 전에 fallback만 바꾼 상태를 내보내지 않고,
  `RichMarkdown`은 렌더 문맥을 입력별로 remember해 문서가 그대로인 재구성에서 블록 열을 건너뛰며,
  parse 게시 전에 이전 문서와 같은 블록은 이전 인스턴스로 바꿔 끼운다.
- SSE 데모 부하를 빌드 속도와 무관한 절대 일정으로 바꾸고, 트레이스 구간이 스트림 종료 렌더링까지 포함하며,
  벤치마크 요약에 반복별 프레임 백분위를 넣는다.

### 수정

- 코드 블록 원문이 바뀌는 동안 이전 하이라이트 색을 유지하고, 취소를 무시한 하이라이터의 늦은 결과가 새 원문의 색을 덮지 않는다.

## [0.4.0] - 2026-10-14

검증 보강 릴리스다. iOS 저장소와 같은 공용 fixture·퍼즈로 두 구현을 비교하고, 검증이 찾은 결함을 모두 고쳤다.

### 추가

- iOS 공용 fixture 코퍼스 동기화(`scripts/sync-ios-fixtures.sh`, SHA-256 대조)와 core fixture·병리 입력·퍼즈 러너(iOS와 같은 입력열).
- 계측 테스트: Mermaid 공격 입력 18종·WebView 설정 기준 5종, 하이라이트 언어 전수, 스트리밍 동등성(Compose·View), 데모 접근성(ATF 4.1.1, API 33 이상),
  편집기 스크롤 회귀.
- 성능 하네스 `:benchmark-micro`(Jetpack Microbenchmark)·`:benchmark-macro`(Macrobenchmark), `scripts/run-benchmarks.sh`·`measure-sizes.sh`.
- `scripts/gradle-env.sh`: 빌드 산출물을 저장소 밖에 두고 Gradle 실행을 직렬화한다. 기기별 경로·볼륨 검증은 gitignore된 `scripts/gradle-env.local.sh`에서 읽는다.
- 커버리지: Kover(JVM 단위, core 90% 기준)와 계측 테스트 JaCoCo(`enableAndroidTestCoverage`).
- GitHub Actions 워크플로(단위 테스트·fixture 해시·Kover·lint·semgrep, 계측은 수동 job, 액션은 커밋 SHA 고정).

### 수정

- 편집기: 아래 패딩 구간에 글자를 그리지 않아 스크롤 중 줄이 잘리던 문제, 드래그 스크롤 뒤 캐럿이 옮겨져 수식 블록이 원문으로 바뀌던 문제.
- core: 수식 4 KiB 초과 진단, 기호 반복 입력 O(n²), 중첩 목록 들여쓰기 48열 상한, 선두 BOM·NUL, 링크 참조 정의 줄 노출,
  줄바꿈 앞 끝 공백, 조각의 두 번째 `#`, 표 셀 이스케이프 세로선 뒤 글자 손실, 보이지 않는 서식 문자가 있는 링크.
- Mermaid: System WebView 93 미만(API 30 기본 이미지)에서 번들이 로드되지 않던 문제(iOS 공용 번들의 polyfill 반영).
- 데모: View 채팅 글자 대비.

## [0.3.0] - 2026-10-08

### Added

- opt-in `richmarkdown-editor` 모듈(D1a): iOS `RichMarkdownBlockEditor`의 순수 Kotlin 모델·코덱 이식 —
  `EditorBlock`·`EditorBlockKind`·`EditorRange`·`BlockSelection`·`InlineMark`·`InlineMarkdownCodec`·
  `BlockEditorModel`(연속 문서 좌표, 분할·병합·변환·이동, undo/redo 100)·`BlockDocumentPasteboardPayload`(version 1 JSON).
- iOS와 다른 점: grapheme 경계는 `BreakIterator`, surrogate pair 중간 범위는 거절, Markdown 입력·문서 교체의
  CRLF·CR은 LF로 정규화, fence 트림은 Swift `.whitespaces`(Zs + 탭) 규칙.
- `richmarkdown-editor` 편집 뷰: `BlockDocumentEditText`(EditText, iOS `BlockDocumentUITextView` + Coordinator)·
  `MarkdownStyler`·`BlockAlignmentConfiguration`·`EditorToolbarAction`·`BlockEditorInputAccessory`와 Compose 래퍼
  `compose.BlockDocumentTextEditor`. 목록 마커·체크박스·인용 바·인라인 코드 칩, 인라인·블록 수식(raster),
  IME 조합 확정 시 한 번만 모델에 전달, 전체 문서 복사·붙여넣기 블록 payload(`ClipDescription` extras), Ctrl+Z/Ctrl+Shift+Z → 모델 undo/redo.
- 편집 뷰의 iOS와 다른 점: 표시 문자열이 `documentText`와 같다(U+2063 보충 문자 없음, 수식은 원문 위 span),
  모델이 무시·변형한 편집 뒤에도 최신 상태로 다시 그려 화면 == 모델, `InputConnection`을 감싸 IME 확정을 감지,
  trailing indent(인용·코드·수식 오른쪽 여백)는 적용하지 않는다.
- 데모 `BlockEditorActivity`(iOS `BlockEditorDemoView`): 앱이 소유한 `BlockEditorModel`과 `BlockDocumentTextEditor`,
  키보드 위 가로 스크롤 도구 모음(블록 추가·종류 바꾸기·서식·들여쓰기·실행 취소·더보기·완료, `BlockEditorInputAccessory`),
  `$ 수식 파싱`·내보낸 Markdown 보기 옵션. 홈 목록·`capture-demo-screens.sh`·`verify-demo-ui.py`에 추가.

### Changed

- `richmarkdown`: 편집기가 재사용하는 `InlineCodeChipSpan`·`TypefaceStyleSpan`·`MathAttachmentSpan`·
  `RichMarkdownFont.resolveTypeface()`·`RichMarkdownFont.textSizePx(context)`·`RichMarkdownTheme.resolvedTextColor(isDark)`와
  칩 그리기(`InlineCodeChipPainter`)를 `@InternalRichMarkdownApi`(opt-in)로 공개한다. 뷰어 동작은 그대로다.

### Fixed

- `richmarkdown-editor`: IME 조합 중 도구 모음 명령을 무시하던 동작을 고친다. 조합을 확정해 모델에 한 번 전달하고 IME를 다시 시작한 뒤
  확정 선택으로 명령을 보낸다. Gboard 등 라틴 키보드는 입력 중 단어 전체를 조합 영역으로 두어 영문 입력 중 도구 모음이 막혔다.
  iOS는 marked text 중 명령을 무시한다(의도적 차이).
- `richmarkdown-editor`: 한글 줄에 굵게·기울임을 걸면 줄 높이가 커지던 문제를 고친다(SM-G988N 실측 제목 137→149px).
  `BlockDocumentEditText`의 `isFallbackLineSpacing`을 끈다. span이 줄을 여러 run으로 나눌 때 한글 fallback 글꼴 metrics가 줄 높이에 더해졌다.

### Compatibility

- artifact는 `richmarkdown-editor`를 더해 다섯 개다. 편집기는 opt-in이며 렌더 모듈은 편집기에 의존하지 않으므로 기존 네 artifact만 쓰는 앱에는 영향이 없다.
- 선언된 minSdk 30과 native RaTeX 0.1.14는 유지한다. 버전은 iOS 0.9.1과 독립된 Android 0.3.0이다.
- `@InternalRichMarkdownApi`로 공개한 span·서체 해석·칩 그리기는 편집기용 opt-in 내부 API다. 공개 API 계약이 아니며 minor 버전에서도 바뀔 수 있으므로 `richmarkdown-editor`는 `richmarkdown`과 같은 버전으로 함께 쓴다.
- 최초 Maven Central 발행은 이번 GitHub Release 배포와 구분한다.

## [0.2.0] - 2026-10-07

### Fixed

- 직접 `BoundedInput`·`Request` 생성의 입력 제한 우회를 막고 시작 전/실행 중 취소에서도 worker idle 상태를 해제한다.
- Compose의 코드 색·수식 vector 결과를 요청별 state로 분리하고 View 하이라이트의 범위 밖·겹침 입력을 안전하게 제외한다.
- native diagram의 영구 교체·제거에서 기존 공급자에게 dispose를 전달한다. 일반 detach/reuse는 구분한다.
- Mermaid의 최신 request ID·JS staging·deadline·취소 후 페이지 복구·명시 dark 전달·WebView 생성 실패·영구 폐기·bounded fallback을 보완한다.
- Mermaid HTML/sanitizer 설정 잠금과 CSP bootstrap hash로 inline 이벤트를 제한하고, 전이 의존성 DOMPurify 3.4.16·JavaScript KaTeX 0.18.2 patch 번들을 공유한다.

### Added

- Core·모델·Compose·View·native 엔진의 입력/수명 회귀와 모듈별 architecture·spec·ADR·개선 기록을 추가한다.
- diagram 공급자에 기본 구현을 가진 dark 전달 overload와 `disposeView`를 추가한다. 기존 공급자 소스는 기존 메서드를 계속 구현할 수 있다.

### Removed

- 선택지가 하나뿐인 `LatexMathFont`와 `RichMarkdownTheme.mathFont`, `RichMarkdownRenderModel.Request`·`Request.of`·`MathRenderKey`의 `mathFont` 인자를 제거한다. 수식은 RaTeX의 KaTeX 서체를 자동으로 사용한다.

### Compatibility

- 네 artifact와 선언된 minSdk 30은 유지한다. 버전은 iOS 0.9.0과 독립된 Android 0.2.0이다.
- native RaTeX 0.1.14는 유지하며 최초 Maven Central 발행은 이번 GitHub Release 배포와 구분한다.
- 0.1.0에서 옮길 때 기존 `mathFont` 인자와 `LatexMathFont` import를 삭제한다. 해당 프로퍼티·생성자·자동 생성되는 `copy` 등도 바뀌므로 소비 라이브러리를 다시 컴파일한다. 수식 크기·색·정렬·비트맵/벡터 표시 방식은 유지한다.

## [0.1.0] - 2026-10-06

### Added

- 저장소 골격: Gradle 9.6.0 + AGP 9.4.0 + Kotlin 2.4.20, compileSdk 37 / minSdk 24, 모듈 4개
  (`richmarkdown-core`, `richmarkdown`, `richmarkdown-highlight`, `richmarkdown-mermaid`),
  `-Prichmarkdown.buildRoot` 산출물 리다이렉트.
- `richmarkdown-core` 모델 타입: `Utf16Range`, `MathKind`, `DollarMathOptions`,
  `ProtectedMathSpan`, `MathDiagnostic`, `ParsedDocument`/`ParsedBlock`/`InlineRun`, `LinkPolicy`,
  `MathProtector`(길이 보존 mask), `String.unescapingMarkdownPunctuation()`,
  `@InternalRichMarkdownApi`.
- `richmarkdown-core` 파이프라인 — iOS `RichMarkdownCore` 이식(UTF-8 byte → UTF-16 code unit):
  `MathScanner`(hard/soft barrier·block/inline 구분자 규칙·diagnostic), `RichMarkdownParser`
  (commonmark-java 2-pass: 1차 범위 수집 → 원문 수식 스캔 → mask → 2차 파싱 → 모델 변환,
  entity/escape 경로 포함), `InputLimits`(256 KiB·64 KiB·block quote 깊이 64·표 32열/512셀),
  `StreamingTail`(미닫힘 opener 숨김·꼬리 페이드), `CoalescingWorker`(latest-wins, 실행 1 + 대기 1).
- 코어 JVM 테스트 101건(iOS fixture 이식): `MathScannerFixtureTest` 35, `RichMarkdownParserFixtureTest` 29,
  `RichMarkdownParserTest` 15, `StreamingTailTest` 12, `MaskRoundTripTest` 5, `CoalescingWorkerTest` 5.
- `richmarkdown` 공개 API 값 타입(렌더러 미포함): `RichMarkdownTheme`/`RichMarkdownSyntaxColors`,
  `RichMarkdownColor`, `RichMarkdownFont`/`RichMarkdownTextStyle`/`RichMarkdownFontWeight`,
  `LatexMathFont`, `LatexDollarMathOptions`, `RichMarkdownStreamingOptions`,
  `RichMarkdownCodeBlockOptions` + `RichMarkdownSyntaxHighlighting`/`RichMarkdownDiagramRendering`.
- opt-in 모듈 assets: iOS와 동일한 Prism 1.30.0 번들 22파일(`richmarkdown-highlight`), Mermaid 11.17.2
  번들·`index.html`·고지(`richmarkdown-mermaid`). 각 모듈 루트 `SYNC-MANIFEST.txt`에 SHA-256 기록.
- 설계 문서 `DEVELOPMENT.md`(결정 D0~D9·D3a), `README.md`, `THIRD_PARTY_NOTICES.md`.
- `scripts/sync-ios-assets.sh`: iOS 저장소의 Prism·Mermaid 번들을 복사하고 iOS Docs의 SHA-256 표와 대조한다.

- P0 spike: host `spikes/prism-quickjs`(QuickJS + Prism 번들), instrumented `RaTeXSpikeTest`·`PrismQuickJsAndroidSpikeTest`·
  `MermaidWebViewSpikeTest`. 결과는 DEVELOPMENT.md §8. D4(RaTeX) 확정.
- 빌드: `compileSdk` 37 (Compose BOM 2026.09.00 요구), androidx.test 1.7.0 / ext-junit 1.3.0.

- P1: `MathRenderService`(RaTeX 격리, LruCache 64 MiB, iOS preflight), `ParseCache`, `RichMarkdownRenderModel`
  (generation·latest-wins·2단계 게시·스트리밍 append 유지, D3a fail-open catch), `RichMarkdownStreamingTextBuffer`.
- P1: Compose 렌더러 `RichMarkdown()`과 View 렌더러 `RichMarkdownView` — 블록 9종, 인라인 수식 baseline,
  코드 칩, 표, 코드 블록 헤더·복사, 블록 수식 벡터, 스트리밍 tail(미닫힘 opener 숨김·12 grapheme 페이드).
- P1: `richmarkdown-highlight` `PrismHighlighter`(QuickJS, iOS 번들 공유, 역할 7종), `richmarkdown-mermaid`
  `MermaidDiagramRenderer`(WebViewAssetLoader, attach 후 렌더, fail-open). instrumented 테스트 통과.

- P2: `demo` 앱(쇼케이스 Compose/View 토글, AI 챗봇 Compose·RecyclerView, SSE 실시간 렌더링), README 스크린샷·SSE GIF,
  `scripts/capture-demo-screens.sh`. API 24 에뮬레이터에서 coreLibraryDesugaring 동작 실측(D3a).
- 발행 설정: `com.vanniktech.maven.publish` 0.37.0, 좌표 `io.github.jimmy-jung:richmarkdown{,-core,-highlight,-mermaid}`,
  POM 메타데이터(MIT). `publishToMavenLocal` 검증. Central 발행은 자격 증명·서명 키 준비 후.

### Changed

- minSdk 24 → 30 (D9a, 2026-09-16). commonmark-java `List.of`를 desugaring 없이 쓰기 위한 하한. 소비 앱의
  `coreLibraryDesugaring` 요건과 README 필수 설정 절을 제거했다. 데모 앱도 desugaring을 끈다.

### Fixed

- View 렌더러 표 셀 높이가 행에 맞지 않아 테두리가 어긋나던 결함.
- `array`·`\underbrace` 복합 수식이 원문 byte × 폰트 크기 예상폭 상한에 걸려 거부되던 결함.
  parse 전에는 4 KiB 원문과 1–1024 px 폰트만 검사하고, parse 후 실제 layout 크기로
  각 변 8192 px·4,194,304 pixel을 raster·벡터 공통 경계에서 제한한다.

[Unreleased]: https://github.com/Jimmy-Jung/RichMarkdown-Android/compare/0.4.3...HEAD
[0.4.3]: https://github.com/Jimmy-Jung/RichMarkdown-Android/releases/tag/0.4.3
[0.4.2]: https://github.com/Jimmy-Jung/RichMarkdown-Android/releases/tag/0.4.2
[0.4.1]: https://github.com/Jimmy-Jung/RichMarkdown-Android/releases/tag/0.4.1
[0.4.0]: https://github.com/Jimmy-Jung/RichMarkdown-Android/releases/tag/0.4.0
[0.3.0]: https://github.com/Jimmy-Jung/RichMarkdown-Android/releases/tag/0.3.0
[0.2.0]: https://github.com/Jimmy-Jung/RichMarkdown-Android/releases/tag/0.2.0
[0.1.0]: https://github.com/Jimmy-Jung/RichMarkdown-Android/releases/tag/0.1.0
