package com.snowgemm.openmini.ui.state

enum class ChatLayoutMode(val label: String) {
    STREAM("Stream"),
    BUBBLE("Bubble"),
    DOCUMENT("Document")
}

enum class ThinkingCardStyle(val label: String) {
    CARD("Card"),
    TIMELINE("Timeline"),
    TERMINAL("Terminal"),
    MINIMAL("Minimal")
}

enum class ThinkingDisplayMode(val label: String) {
    COLLAPSED("Thu gọn"),
    EXPANDED("Luôn mở"),
    PILL("Pill")
}

enum class ChatFontPreset(val label: String) {
    SYSTEM("System UI"),
    SERIF("Serif"),
    MONOSPACE("Monospace")
}

data class ChatAppearanceConfig(
    val layout: ChatLayoutMode = ChatLayoutMode.STREAM,
    val thinkingStyle: ThinkingCardStyle = ThinkingCardStyle.CARD,
    val thinkingDisplayMode: ThinkingDisplayMode = ThinkingDisplayMode.COLLAPSED,
    val fontPreset: ChatFontPreset = ChatFontPreset.SYSTEM,
    val fontSizeSp: Float = 15f,
    val lineHeightMultiplier: Float = 1.55f,
    val messageGapDp: Float = 12f,
    val cornerRadiusDp: Float = 18f,
    val reduceMotion: Boolean = false
)
