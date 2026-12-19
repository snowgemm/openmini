# Thinking animation sources

OpenMini's live thinking indicator uses an offline, bundled Lottie composition. The composition is authored for this project; it is not a downloaded third-party asset.

Visual references:
- LottieFiles — [AI Thinking Loader](https://lottiefiles.com/free-animation/ai-thinking-loader-D8jxJfOgTs), a subtle sparkle indicator.
- LottieFiles — [Simple loading & AI thinking](https://lottiefiles.com/free-animation/simple-loading-ai-thinking-O283a21B9W), a minimal loading/thinking animation.
- LottieFiles — [AI thinking animation collection](https://lottiefiles.com/free-animations/ai-thinking).

Renderer:
- [Airbnb Lottie Android](https://github.com/airbnb/lottie-android), Apache-2.0; Compose runtime pinned to 6.7.1.
- The animation JSON is stored in `android/app/src/main/assets/animations/ai_thinking_sparkle.json` and works offline.
