# miki_core

MIKI 개인 LLM 위키 프로젝트의 **Android(JVM) · Web(JS/TypeScript)** 공용 핵심 라이브러리 (Kotlin Multiplatform).

## 포함 모듈 (`com.codigigo.miki.core`)

- **`wiki`**: `WikiPage`, `Frontmatter`, `WikiUtils` (`sanitize`, `slugify`, `mergeLogs`), `WikiSearch` (BM25 + 한글 바이그램 + 그래프 확장), `KnowledgeGraph` & `GraphLayout` (Fruchterman-Reingold 클러스터/방사형 배치, 2촌 탐색, 연결 유형), `DashboardStats` & `InsightFinder`
- **`llm`**: `ProviderType`, `ChatMessage`, `CloudModels` (Grok/OpenAI/Claude/Gemini 모델 후보 및 최신 버전 판별)
- **`ports`**: 플랫폼 어댑터 인터페이스 (`WikiStorage`, `HttpTransport`, `LlmTransport`)
- **`theme`**: MIKI 10종 컬러 테마 프리셋 토큰 (Android Compose / Web CSS 공용)
- **`jsMain`**: TypeScript `.d.ts` 타입 정의가 자동 생성되는 `@JsExport` 웹 퍼사드 (`MikiCoreJs`)

## 빌드 및 테스트

```bash
./gradlew jvmTest                                 # JVM / Android 공용 단위 테스트
./gradlew jsNodeTest                              # JS(Node.js) 단위 테스트
./gradlew jsProductionLibraryCompileSync          # Web npm 라이브러리 + .d.ts 빌드
./gradlew publishToMavenLocal                     # 로컬 Maven(~/.m2) 배포
```

## 프로젝트 연동

- **Android (`miki/settings.gradle.kts`)**:
  ```kotlin
  if (file("../miki_core").exists()) {
      includeBuild("../miki_core")
  }
  ```
- **Web (`miki_web/package.json`)**:
  ```json
  "@codigigo/miki-core": "file:../miki_core/build/dist/js/productionLibrary"
  ```
