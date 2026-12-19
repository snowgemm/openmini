package com.snowgemm.openmini.ui.state

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.snowgemm.openmini.core.ChatMessage
import com.snowgemm.openmini.core.ConversationSummary
import com.snowgemm.openmini.core.GenerationSettings
import com.snowgemm.openmini.core.OpenMiniEngine
import com.snowgemm.openmini.core.Preset
import com.snowgemm.openmini.core.StreamCallback
import com.snowgemm.openmini.core.ThinkingLevel
import com.snowgemm.openmini.core.ThinkingMode
import com.snowgemm.openmini.security.SecureKeyStore
import com.snowgemm.openmini.ui.glass.AppSurfaceStyle
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.LiquidGlassMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.URI
import java.security.MessageDigest
import org.json.JSONObject

data class UsageStats(
    val promptTokens: Int = 0,
    val thoughtTokens: Int = 0,
    val outputTokens: Int = 0
)

/**
 * Isolated high-frequency streaming state so token deltas only recompose the single live bubble
 * instead of the entire chat LazyColumn.
 */
data class StreamingState(
    val isStreaming: Boolean = false,
    val isThinking: Boolean = false,
    val thought: String = "",
    val text: String = "",
    val conversationId: String? = null
)

data class OpenMiniUiState(
    val conversations: List<ConversationSummary> = emptyList(),
    val activeConversationId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val presets: List<Preset> = emptyList(),
    val lastUsage: UsageStats = UsageStats(),
    val errorBanner: String? = null,
    val generation: GenerationSettings = defaultGenerationSettings(""),
    val glass: LiquidGlassConfig = LiquidGlassConfig(),
    val appearance: ChatAppearanceConfig = ChatAppearanceConfig(),
    val modelCatalog: List<String> = emptyList(),
    val modelCatalogBaseUrl: String? = null,
    val isLoadingModelCatalog: Boolean = false,
    val modelCatalogError: String? = null
)

fun defaultGenerationSettings(apiKey: String): GenerationSettings = GenerationSettings(
    apiKey = apiKey,
    baseUrl = "https://generativelanguage.googleapis.com",
    model = "gemini-3.8-flash",
    systemInstruction = "Trả lời rõ ràng, trực tiếp và tự nhiên bằng tiếng Việt.",
    temperature = 0.7f,
    topP = 0.95f,
    topK = 40u,
    maxOutputTokens = 8192u,
    thinkingMode = ThinkingMode.DYNAMIC,
    thinkingLevel = ThinkingLevel.MEDIUM,
    thinkingBudget = 4096u,
    includeThoughts = false,
    enableGoogleSearch = false
)

class OpenMiniViewModel(application: Application) : AndroidViewModel(application) {
    private val keyStore = SecureKeyStore(application)
    private val keyStoreWriteMutex = Mutex()
    private val prefs = application.getSharedPreferences("openmini_ui_prefs", Context.MODE_PRIVATE)
    private val dbPath = File(application.filesDir, "openmini.db").absolutePath
    private val engine: OpenMiniEngine = OpenMiniEngine(dbPath)

    private val _uiState = MutableStateFlow(
        OpenMiniUiState(
            generation = loadGenerationSettings(),
            glass = loadGlassConfig(),
            appearance = loadAppearanceSettings()
        )
    )
    val uiState: StateFlow<OpenMiniUiState> = _uiState.asStateFlow()

    private val _streamingState = MutableStateFlow(StreamingState())
    val streamingState: StateFlow<StreamingState> = _streamingState.asStateFlow()

    init {
        refreshAll()
    }

    private fun loadGenerationSettings(): GenerationSettings {
        val savedBaseUrl = prefs.getString("base_url", "https://generativelanguage.googleapis.com")
            ?: "https://generativelanguage.googleapis.com"
        val base = defaultGenerationSettings(
            loadApiKeyFor(savedBaseUrl, migrateLegacyCustom = true)
        )
        val storedModel = prefs.getString("model", base.model) ?: base.model
        val migratedModel = when {
            storedModel.startsWith("gemini-2.5") -> "gemini-3.8-flash"
            providerIdFor(savedBaseUrl) == "openrouter" && storedModel == "openrouter/auto" -> "openrouter/free"
            else -> storedModel
        }
        val storedThinkingMode = runCatching {
            ThinkingMode.valueOf(
                prefs.getString("thinking_mode", base.thinkingMode.name) ?: base.thinkingMode.name
            )
        }.getOrDefault(ThinkingMode.DYNAMIC)
        val migratedThinkingMode = if (
            migratedModel != storedModel &&
            (storedThinkingMode == ThinkingMode.BUDGET || storedThinkingMode == ThinkingMode.OFF)
        ) {
            ThinkingMode.LEVEL
        } else {
            storedThinkingMode
        }
        if (migratedModel != storedModel || migratedThinkingMode != storedThinkingMode) {
            prefs.edit()
                .putString("model", migratedModel)
                .putString("thinking_mode", migratedThinkingMode.name)
                .apply()
        }
        return base.copy(
            baseUrl = savedBaseUrl,
            model = migratedModel,
            systemInstruction = prefs.getString("system_instruction", base.systemInstruction) ?: base.systemInstruction,
            temperature = prefs.getFloat("temperature", base.temperature),
            topP = prefs.getFloat("top_p", base.topP),
            topK = prefs.getInt("top_k", base.topK.toInt()).coerceAtLeast(0).toUInt(),
            maxOutputTokens = prefs.getInt("max_output_tokens", base.maxOutputTokens.toInt()).coerceAtLeast(128).toUInt(),
            thinkingMode = migratedThinkingMode,
            thinkingLevel = runCatching {
                ThinkingLevel.valueOf(prefs.getString("thinking_level", base.thinkingLevel.name) ?: base.thinkingLevel.name)
            }.getOrDefault(ThinkingLevel.MEDIUM),
            thinkingBudget = prefs.getInt("thinking_budget", base.thinkingBudget.toInt()).coerceAtLeast(0).toUInt(),
            includeThoughts = false,
            enableGoogleSearch = prefs.getBoolean("enable_google_search", base.enableGoogleSearch)
        )
    }

    private fun loadAppearanceSettings(): ChatAppearanceConfig {
        val defaults = ChatAppearanceConfig()
        return defaults.copy(
            layout = runCatching {
                ChatLayoutMode.valueOf(prefs.getString("chat_layout", defaults.layout.name) ?: defaults.layout.name)
            }.getOrDefault(defaults.layout),
            thinkingStyle = runCatching {
                ThinkingCardStyle.valueOf(prefs.getString("thinking_style", defaults.thinkingStyle.name) ?: defaults.thinkingStyle.name)
            }.getOrDefault(defaults.thinkingStyle),
            thinkingDisplayMode = runCatching {
                ThinkingDisplayMode.valueOf(prefs.getString("thinking_display", defaults.thinkingDisplayMode.name) ?: defaults.thinkingDisplayMode.name)
            }.getOrDefault(defaults.thinkingDisplayMode),
            fontPreset = runCatching {
                ChatFontPreset.valueOf(prefs.getString("font_preset", defaults.fontPreset.name) ?: defaults.fontPreset.name)
            }.getOrDefault(defaults.fontPreset),
            fontSizeSp = prefs.getFloat("font_size_sp", defaults.fontSizeSp).coerceIn(12f, 22f),
            lineHeightMultiplier = prefs.getFloat("line_height", defaults.lineHeightMultiplier).coerceIn(1.3f, 2f),
            messageGapDp = prefs.getFloat("message_gap", defaults.messageGapDp).coerceIn(8f, 40f),
            cornerRadiusDp = prefs.getFloat("message_radius", defaults.cornerRadiusDp).coerceIn(0f, 28f),
            reduceMotion = prefs.getBoolean("reduce_motion", defaults.reduceMotion)
        )
    }

    private fun loadGlassConfig(): LiquidGlassConfig {
        val defaults = LiquidGlassConfig()
        return defaults.copy(
            mode = runCatching {
                LiquidGlassMode.valueOf(prefs.getString("glass_mode", defaults.mode.name) ?: defaults.mode.name)
            }.getOrDefault(defaults.mode),
            blurRadiusDp = prefs.getFloat("glass_blur", defaults.blurRadiusDp),
            refraction = prefs.getFloat("glass_refraction", defaults.refraction),
            chromaticAberration = prefs.getFloat("glass_dispersion", defaults.chromaticAberration),
            tintAlpha = prefs.getFloat("glass_tint_alpha", defaults.tintAlpha),
            rimGlow = prefs.getFloat("glass_rim_glow", defaults.rimGlow),
            accentHex = prefs.getLong("glass_accent", defaults.accentHex),
            surfaceStyle = runCatching {
                AppSurfaceStyle.valueOf(prefs.getString("surface_style", defaults.surfaceStyle.name) ?: defaults.surfaceStyle.name)
            }.getOrDefault(defaults.surfaceStyle)
        )
    }

    fun selectProvider(baseUrl: String, model: String) {
        val provider = providerIdFor(baseUrl)
        val providerKey = loadApiKeyFor(baseUrl)
        updateGeneration { current ->
            current.copy(
                baseUrl = baseUrl,
                model = model,
                apiKey = providerKey,
                topK = if (provider == "gemini") current.topK else 0u,
                thinkingMode = when (provider) {
                    "gemini" -> current.thinkingMode
                    "openrouter" -> if (current.thinkingMode == ThinkingMode.OFF) ThinkingMode.DYNAMIC else current.thinkingMode
                    else -> ThinkingMode.OFF
                },
                includeThoughts = false,
                enableGoogleSearch = false
            )
        }
    }
    fun loadModelCatalog() {
        val config = _uiState.value.generation
        if (config.apiKey.isBlank()) {
            _uiState.update {
                it.copy(
                    modelCatalog = emptyList(),
                    modelCatalogBaseUrl = config.baseUrl,
                    isLoadingModelCatalog = false,
                    modelCatalogError = "Nhập API key trước khi tải danh sách model."
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                modelCatalog = emptyList(),
                modelCatalogBaseUrl = config.baseUrl,
                isLoadingModelCatalog = true,
                modelCatalogError = null
            )
        }

        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    engine.listModels(config)
                }
            }.onSuccess { models ->
                _uiState.update { current ->
                    if (current.generation.baseUrl != config.baseUrl ||
                        current.generation.apiKey != config.apiKey
                    ) {
                        current
                    } else {
                        current.copy(
                            modelCatalog = models,
                            modelCatalogBaseUrl = config.baseUrl,
                            isLoadingModelCatalog = false,
                            modelCatalogError = if (models.isEmpty()) {
                                "Provider chưa trả về model nào. Bạn vẫn có thể nhập Model ID thủ công."
                            } else {
                                null
                            }
                        )
                    }
                }
            }.onFailure { error ->
                _uiState.update { current ->
                    if (current.generation.baseUrl != config.baseUrl ||
                        current.generation.apiKey != config.apiKey
                    ) {
                        current
                    } else {
                        current.copy(
                            isLoadingModelCatalog = false,
                            modelCatalogError = error.message
                                ?: "Không thể tải danh sách model từ provider."
                        )
                    }
                }
            }
        }
    }


    private fun providerIdFor(baseUrl: String): String {
        val uri = runCatching { URI(baseUrl.trim()) }.getOrNull()
        val host = uri?.host?.lowercase().orEmpty()
        if (uri?.scheme?.equals("https", ignoreCase = true) != true ||
            (uri.port != -1 && uri.port != 443) ||
            uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null
        ) {
            return "custom"
        }
        return when (host) {
            "generativelanguage.googleapis.com" -> "gemini"
            "openrouter.ai" -> "openrouter"
            "api.openai.com" -> "openai"
            "api.groq.com" -> "groq"
            "api.together.ai" -> "together"
            "api.deepseek.com" -> "deepseek"
            "api.mistral.ai" -> "mistral"
            "api.x.ai" -> "xai"
            else -> "custom"
        }
    }

    private fun providerKeyIdFor(baseUrl: String): String {
        val providerId = providerIdFor(baseUrl)
        if (providerId != "custom") return providerId

        val trimmedBaseUrl = baseUrl.trim()
        val uri = runCatching { URI(trimmedBaseUrl).normalize() }.getOrNull()
        val canonicalBaseUrl = if (uri?.host != null && uri.rawUserInfo == null &&
            uri.rawQuery == null && uri.rawFragment == null
        ) {
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host.lowercase()
            val port = if (uri.port == -1 ||
                (scheme == "https" && uri.port == 443) ||
                (scheme == "http" && uri.port == 80)
            ) "" else ":${uri.port}"
            val path = uri.rawPath.orEmpty().trimEnd('/')
            "$scheme://$host$port$path"
        } else {
            trimmedBaseUrl.trimEnd('/')
        }

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalBaseUrl.toByteArray(Charsets.UTF_8))
            .take(20)
            .joinToString("") { byte ->
                (byte.toInt() and 0xff).toString(16).padStart(2, '0')
            }
        // SecureKeyStore stores at most 48 characters; this remains unique to this endpoint.
        return "custom_$digest"
    }

    private fun loadApiKeyFor(baseUrl: String, migrateLegacyCustom: Boolean = false): String {
        val keyId = providerKeyIdFor(baseUrl)
        val storedKey = keyStore.loadApiKey(keyId)
        if (!migrateLegacyCustom) return storedKey
        if (providerIdFor(baseUrl) != "custom") {
            // Keep the legacy custom key until the active endpoint is known to be custom.
            return storedKey
        }

        val legacyKey = keyStore.loadApiKey("custom")
        if (legacyKey.isBlank()) return storedKey

        val migrated = storedKey.isNotBlank() || runCatching {
            keyStore.saveApiKey(keyId, legacyKey)
        }.isSuccess
        if (migrated) runCatching { keyStore.saveApiKey("custom", "") }
        return storedKey.ifBlank { legacyKey }
    }

    fun exportSettingsJson(): String {
        val current = _uiState.value
        val generation = current.generation
        val appearance = current.appearance
        val glass = current.glass

        val generationJson = JSONObject()
            .put("base_url", generation.baseUrl)
            .put("model", generation.model)
            .put("system_instruction", generation.systemInstruction)
            .put("temperature", generation.temperature.toDouble())
            .put("top_p", generation.topP.toDouble())
            .put("top_k", generation.topK.toInt())
            .put("max_output_tokens", generation.maxOutputTokens.toInt())
            .put("thinking_mode", generation.thinkingMode.name)
            .put("thinking_level", generation.thinkingLevel.name)
            .put("thinking_budget", generation.thinkingBudget.toInt())
            .put("enable_google_search", generation.enableGoogleSearch)

        val appearanceJson = JSONObject()
            .put("layout", appearance.layout.name)
            .put("thinking_style", appearance.thinkingStyle.name)
            .put("thinking_display_mode", appearance.thinkingDisplayMode.name)
            .put("font_preset", appearance.fontPreset.name)
            .put("font_size_sp", appearance.fontSizeSp.toDouble())
            .put("line_height_multiplier", appearance.lineHeightMultiplier.toDouble())
            .put("message_gap_dp", appearance.messageGapDp.toDouble())
            .put("corner_radius_dp", appearance.cornerRadiusDp.toDouble())
            .put("reduce_motion", appearance.reduceMotion)

        val glassJson = JSONObject()
            .put("mode", glass.mode.name)
            .put("blur_radius_dp", glass.blurRadiusDp.toDouble())
            .put("refraction", glass.refraction.toDouble())
            .put("chromatic_aberration", glass.chromaticAberration.toDouble())
            .put("tint_alpha", glass.tintAlpha.toDouble())
            .put("rim_glow", glass.rimGlow.toDouble())
            .put("accent_hex", glass.accentHex.toString())
            .put("surface_style", glass.surfaceStyle.name)

        // API keys and conversations are deliberately excluded from backups.
        return JSONObject()
            .put("schema_version", 1)
            .put("generation", generationJson)
            .put("appearance", appearanceJson)
            .put("glass", glassJson)
            .toString(2)
    }

    fun importSettingsJson(rawJson: String): String? {
        return runCatching {
            require(rawJson.length <= 256 * 1024) { "File cấu hình quá lớn." }
            val root = JSONObject(rawJson)
            require(root.optInt("schema_version", -1) == 1) {
                "Phiên bản file cấu hình không được hỗ trợ."
            }

            val current = _uiState.value
            val generationJson = root.optJSONObject("generation") ?: JSONObject()
            val appearanceJson = root.optJSONObject("appearance") ?: JSONObject()
            val glassJson = root.optJSONObject("glass") ?: JSONObject()

            val importedBaseUrl = generationJson
                .optString("base_url", current.generation.baseUrl)
                .trim()
            val parsedBaseUrl = runCatching { URI(importedBaseUrl) }
                .getOrElse {
                    throw IllegalArgumentException("API Base URL phải là HTTPS hợp lệ.")
                }
            require(parsedBaseUrl.scheme.equals("https", ignoreCase = true) &&
                !parsedBaseUrl.host.isNullOrBlank() &&
                parsedBaseUrl.rawUserInfo == null &&
                parsedBaseUrl.rawQuery == null &&
                parsedBaseUrl.rawFragment == null &&
                parsedBaseUrl.path.orEmpty().split('/').none { it == ".." }
            ) {
                "API Base URL phải là HTTPS hợp lệ."
            }

            val provider = providerIdFor(importedBaseUrl)
            require(provider != "gemini" || parsedBaseUrl.path.isNullOrEmpty() || parsedBaseUrl.path == "/") {
                "Gemini API Base URL không được chứa đường dẫn tùy chỉnh."
            }
            val importedKeyId = providerKeyIdFor(importedBaseUrl)
            val apiKey = if (importedKeyId == providerKeyIdFor(current.generation.baseUrl)) {
                current.generation.apiKey
            } else {
                loadApiKeyFor(importedBaseUrl)
            }
            val importedModel = generationJson
                .optString("model", current.generation.model)
                .trim()
            require(importedModel.isNotEmpty() && importedModel.length <= 200) {
                "Model ID không hợp lệ."
            }

            val importedGeneration = current.generation.copy(
                apiKey = apiKey,
                baseUrl = importedBaseUrl,
                model = importedModel,
                systemInstruction = generationJson
                    .optString("system_instruction", current.generation.systemInstruction)
                    .take(16_000),
                temperature = generationJson
                    .optDouble("temperature", current.generation.temperature.toDouble())
                    .toFloat().coerceIn(0f, 2f),
                topP = generationJson
                    .optDouble("top_p", current.generation.topP.toDouble())
                    .toFloat().coerceIn(0f, 1f),
                topK = generationJson
                    .optInt("top_k", current.generation.topK.toInt())
                    .coerceIn(0, 128).toUInt(),
                maxOutputTokens = generationJson
                    .optInt("max_output_tokens", current.generation.maxOutputTokens.toInt())
                    .coerceIn(128, 32_768).toUInt(),
                thinkingMode = runCatching {
                    ThinkingMode.valueOf(generationJson.optString(
                        "thinking_mode", current.generation.thinkingMode.name
                    ))
                }.getOrDefault(current.generation.thinkingMode),
                thinkingLevel = runCatching {
                    ThinkingLevel.valueOf(generationJson.optString(
                        "thinking_level", current.generation.thinkingLevel.name
                    ))
                }.getOrDefault(current.generation.thinkingLevel),
                thinkingBudget = generationJson
                    .optInt("thinking_budget", current.generation.thinkingBudget.toInt())
                    .coerceIn(0, 32_768).toUInt(),
                includeThoughts = false,
                enableGoogleSearch = provider == "gemini" &&
                    generationJson.optBoolean("enable_google_search", current.generation.enableGoogleSearch)
            )

            val importedAppearance = current.appearance.copy(
                layout = runCatching {
                    ChatLayoutMode.valueOf(appearanceJson.optString("layout", current.appearance.layout.name))
                }.getOrDefault(current.appearance.layout),
                thinkingStyle = runCatching {
                    ThinkingCardStyle.valueOf(appearanceJson.optString(
                        "thinking_style", current.appearance.thinkingStyle.name
                    ))
                }.getOrDefault(current.appearance.thinkingStyle),
                thinkingDisplayMode = runCatching {
                    ThinkingDisplayMode.valueOf(appearanceJson.optString(
                        "thinking_display_mode", current.appearance.thinkingDisplayMode.name
                    ))
                }.getOrDefault(current.appearance.thinkingDisplayMode),
                fontPreset = runCatching {
                    ChatFontPreset.valueOf(appearanceJson.optString(
                        "font_preset", current.appearance.fontPreset.name
                    ))
                }.getOrDefault(current.appearance.fontPreset),
                fontSizeSp = appearanceJson
                    .optDouble("font_size_sp", current.appearance.fontSizeSp.toDouble())
                    .toFloat().coerceIn(12f, 22f),
                lineHeightMultiplier = appearanceJson
                    .optDouble("line_height_multiplier", current.appearance.lineHeightMultiplier.toDouble())
                    .toFloat().coerceIn(1.3f, 2f),
                messageGapDp = appearanceJson
                    .optDouble("message_gap_dp", current.appearance.messageGapDp.toDouble())
                    .toFloat().coerceIn(8f, 40f),
                cornerRadiusDp = appearanceJson
                    .optDouble("corner_radius_dp", current.appearance.cornerRadiusDp.toDouble())
                    .toFloat().coerceIn(0f, 28f),
                reduceMotion = appearanceJson.optBoolean("reduce_motion", current.appearance.reduceMotion)
            )

            val importedGlass = current.glass.copy(
                mode = runCatching {
                    LiquidGlassMode.valueOf(glassJson.optString("mode", current.glass.mode.name))
                }.getOrDefault(current.glass.mode),
                blurRadiusDp = glassJson
                    .optDouble("blur_radius_dp", current.glass.blurRadiusDp.toDouble())
                    .toFloat().coerceIn(0f, 30f),
                refraction = glassJson
                    .optDouble("refraction", current.glass.refraction.toDouble())
                    .toFloat().coerceIn(0f, 1f),
                chromaticAberration = glassJson
                    .optDouble("chromatic_aberration", current.glass.chromaticAberration.toDouble())
                    .toFloat().coerceIn(0f, 1f),
                tintAlpha = glassJson
                    .optDouble("tint_alpha", current.glass.tintAlpha.toDouble())
                    .toFloat().coerceIn(0.08f, 0.65f),
                rimGlow = glassJson
                    .optDouble("rim_glow", current.glass.rimGlow.toDouble())
                    .toFloat().coerceIn(0f, 1f),
                accentHex = glassJson.optString("accent_hex", current.glass.accentHex.toString())
                    .toLongOrNull()?.coerceIn(0xFF000000L, 0xFFFFFFFFL) ?: current.glass.accentHex,
                surfaceStyle = runCatching {
                    AppSurfaceStyle.valueOf(glassJson.optString(
                        "surface_style", current.glass.surfaceStyle.name
                    ))
                }.getOrDefault(current.glass.surfaceStyle)
            )

            updateGeneration { importedGeneration }
            updateAppearance { importedAppearance }
            updateGlass { importedGlass }
        }.fold(
            onSuccess = { null },
            onFailure = { it.message ?: "Không thể đọc file cấu hình." }
        )
    }

    fun updateGeneration(transform: (GenerationSettings) -> GenerationSettings) {
        val current = _uiState.value.generation
        val updated = transform(current).copy(includeThoughts = false)
        prefs.edit()
            .putString("base_url", updated.baseUrl)
            .putString("model", updated.model)
            .putString("system_instruction", updated.systemInstruction)
            .putFloat("temperature", updated.temperature)
            .putFloat("top_p", updated.topP)
            .putInt("top_k", updated.topK.toInt())
            .putInt("max_output_tokens", updated.maxOutputTokens.toInt())
            .putString("thinking_mode", updated.thinkingMode.name)
            .putString("thinking_level", updated.thinkingLevel.name)
            .putInt("thinking_budget", updated.thinkingBudget.toInt())
            .putBoolean("include_thoughts", updated.includeThoughts)
            .putBoolean("enable_google_search", updated.enableGoogleSearch)
            .apply()
        _uiState.update { current ->
            if (updated.baseUrl != current.generation.baseUrl ||
                updated.apiKey != current.generation.apiKey
            ) {
                current.copy(
                    generation = updated,
                    modelCatalog = emptyList(),
                    modelCatalogBaseUrl = null,
                    isLoadingModelCatalog = false,
                    modelCatalogError = null
                )
            } else {
                current.copy(generation = updated)
            }
        }
        if (updated.apiKey != current.apiKey) {
            viewModelScope.launch(Dispatchers.IO) {
                keyStoreWriteMutex.withLock {
                    // Skip stale keystroke writes; the latest value wins.
                    if (_uiState.value.generation.baseUrl == updated.baseUrl &&
                        _uiState.value.generation.apiKey == updated.apiKey
                    ) {
                        val saveError = runCatching {
                            keyStore.saveApiKey(providerKeyIdFor(updated.baseUrl), updated.apiKey)
                        }.exceptionOrNull()
                        if (saveError != null) {
                            withContext(Dispatchers.Main) {
                                _uiState.update {
                                    it.copy(errorBanner = "Không thể lưu API key: ${saveError.message}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun updateGlass(transform: (LiquidGlassConfig) -> LiquidGlassConfig) {
        val updated = transform(_uiState.value.glass)
        prefs.edit()
            .putString("glass_mode", updated.mode.name)
            .putFloat("glass_blur", updated.blurRadiusDp)
            .putFloat("glass_refraction", updated.refraction)
            .putFloat("glass_dispersion", updated.chromaticAberration)
            .putFloat("glass_tint_alpha", updated.tintAlpha)
            .putFloat("glass_rim_glow", updated.rimGlow)
            .putLong("glass_accent", updated.accentHex)
            .putString("surface_style", updated.surfaceStyle.name)
            .apply()
        _uiState.update { it.copy(glass = updated) }
    }

    fun updateAppearance(transform: (ChatAppearanceConfig) -> ChatAppearanceConfig) {
        val updated = transform(_uiState.value.appearance).let { value ->
            value.copy(
                fontSizeSp = value.fontSizeSp.coerceIn(12f, 22f),
                lineHeightMultiplier = value.lineHeightMultiplier.coerceIn(1.3f, 2f),
                messageGapDp = value.messageGapDp.coerceIn(8f, 40f),
                cornerRadiusDp = value.cornerRadiusDp.coerceIn(0f, 28f)
            )
        }
        prefs.edit()
            .putString("chat_layout", updated.layout.name)
            .putString("thinking_style", updated.thinkingStyle.name)
            .putString("thinking_display", updated.thinkingDisplayMode.name)
            .putString("font_preset", updated.fontPreset.name)
            .putFloat("font_size_sp", updated.fontSizeSp)
            .putFloat("line_height", updated.lineHeightMultiplier)
            .putFloat("message_gap", updated.messageGapDp)
            .putFloat("message_radius", updated.cornerRadiusDp)
            .putBoolean("reduce_motion", updated.reduceMotion)
            .apply()
        _uiState.update { it.copy(appearance = updated) }
    }

    fun buildPayloadPreview(): String {
        val convId = _uiState.value.activeConversationId ?: return "{}"
        return runCatching {
            engine.buildRequestPreviewJson(convId, "Xin chào Gemini", _uiState.value.generation)
        }.getOrElse { "Lỗi tạo JSON preview: ${it.message}" }
    }

    fun refreshAll() {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val convs = engine.listConversations().ifEmpty {
                        listOf(engine.createConversation("Cuộc trò chuyện mới"))
                    }
                    val activeId = _uiState.value.activeConversationId
                        ?.takeIf { id -> convs.any { it.id == id } }
                        ?: convs.first().id
                    val msgs = engine.getMessages(activeId)
                    val presets = engine.listPresets()
                    Triple(convs, Pair(activeId, msgs), presets)
                }
            }.onSuccess { (convs, activePair, presets) ->
                _uiState.update {
                    it.copy(
                        conversations = convs,
                        activeConversationId = activePair.first,
                        messages = activePair.second,
                        presets = presets
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorBanner = err.message) }
            }
        }
    }

    fun createNewConversation() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val created = engine.createConversation("Cuộc trò chuyện mới")
                val convs = engine.listConversations()
                Pair(created.id, convs)
            }.let { (id, convs) ->
                _uiState.update {
                    it.copy(
                        conversations = convs,
                        activeConversationId = id,
                        messages = emptyList(),
                        errorBanner = null
                    )
                }
            }
        }
    }

    fun renameConversation(id: String, title: String) {
        val normalizedTitle = title.trim().take(120)
        if (normalizedTitle.isEmpty()) {
            _uiState.update { it.copy(errorBanner = "Tên cuộc trò chuyện không được để trống.") }
            return
        }

        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    engine.renameConversation(id, normalizedTitle)
                    engine.listConversations()
                }
            }.onSuccess { conversations ->
                _uiState.update { it.copy(conversations = conversations) }
            }.onFailure { error ->
                _uiState.update { it.copy(errorBanner = error.message) }
            }
        }
    }

    fun selectConversation(id: String) {
        viewModelScope.launch {
            val msgs = withContext(Dispatchers.IO) { engine.getMessages(id) }
            _uiState.update {
                it.copy(
                    activeConversationId = id,
                    messages = msgs,
                    errorBanner = null
                )
            }
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { engine.deleteConversation(id) }
            refreshAll()
        }
    }

    fun clearActiveConversation() {
        val id = _uiState.value.activeConversationId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { engine.clearMessages(id) }
            _uiState.update { it.copy(messages = emptyList()) }
        }
    }

    fun applyPreset(preset: Preset) {
        updateGeneration { current ->
            val migratedModel = if (preset.model.startsWith("gemini-2.5")) {
                "gemini-3.8-flash"
            } else {
                preset.model
            }
            val migratedThinkingMode = if (
                migratedModel != preset.model &&
                (preset.thinkingMode == ThinkingMode.BUDGET || preset.thinkingMode == ThinkingMode.OFF)
            ) {
                ThinkingMode.LEVEL
            } else {
                preset.thinkingMode
            }
            current.copy(
                model = migratedModel,
                systemInstruction = preset.systemInstruction,
                temperature = preset.temperature,
                thinkingMode = migratedThinkingMode,
                thinkingLevel = preset.thinkingLevel,
                thinkingBudget = preset.thinkingBudget,
                includeThoughts = preset.includeThoughts,
                enableGoogleSearch = preset.enableGoogleSearch
            )
        }
    }

    fun saveCurrentAsPreset(name: String, description: String) {
        val g = _uiState.value.generation
        val preset = Preset(
            id = "",
            name = name.ifBlank { "Preset tùy chỉnh" },
            description = description.ifBlank { "${g.model} • ${g.thinkingMode.name}" },
            model = g.model,
            systemInstruction = g.systemInstruction,
            temperature = g.temperature,
            thinkingMode = g.thinkingMode,
            thinkingLevel = g.thinkingLevel,
            thinkingBudget = g.thinkingBudget,
            includeThoughts = g.includeThoughts,
            enableGoogleSearch = g.enableGoogleSearch
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { engine.savePreset(preset) }
            refreshAll()
        }
    }

    fun deletePreset(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { engine.deletePreset(id) }
            refreshAll()
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun stopStreaming() {
        engine.cancelActiveStream()
    }

    fun sendMessage(text: String) {
        val convId = _uiState.value.activeConversationId ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _streamingState.value.isStreaming) return

        val optimisticUserMsg = ChatMessage(
            id = "pending_user_${System.currentTimeMillis()}",
            conversationId = convId,
            role = "user",
            thought = "",
            content = trimmed,
            model = _uiState.value.generation.model,
            createdAtMs = System.currentTimeMillis()
        )
        _uiState.update {
            it.copy(
                messages = it.messages + optimisticUserMsg,
                errorBanner = null
            )
        }

        launchStream(convId) { configSnapshot, callback ->
            engine.sendMessageStream(convId, trimmed, configSnapshot, callback)
        }
    }

    fun regenerateLast() {
        val convId = _uiState.value.activeConversationId ?: return
        if (_streamingState.value.isStreaming || _uiState.value.messages.isEmpty()) return

        _uiState.update { state ->
            val trimmedList = if (state.messages.lastOrNull()?.role == "model") {
                state.messages.dropLast(1)
            } else {
                state.messages
            }
            state.copy(messages = trimmedList, errorBanner = null)
        }

        launchStream(convId) { configSnapshot, callback ->
            engine.regenerateLastResponse(convId, configSnapshot, callback)
        }
    }

    private fun launchStream(
        convId: String,
        action: (GenerationSettings, StreamCallback) -> Unit
    ) {
        val configSnapshot = _uiState.value.generation
        var isThinking = configSnapshot.thinkingMode != ThinkingMode.OFF
        _streamingState.value = StreamingState(
            isStreaming = true,
            isThinking = isThinking,
            conversationId = convId
        )

        viewModelScope.launch(Dispatchers.IO) {
            val thoughtBuf = StringBuilder()
            val textBuf = StringBuilder()
            var lastEmitMs = 0L

            fun flushIfDue(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (force || now - lastEmitMs >= 32L) {
                    lastEmitMs = now
                    _streamingState.value = StreamingState(
                        isStreaming = true,
                        isThinking = isThinking,
                        thought = thoughtBuf.toString(),
                        text = textBuf.toString(),
                        conversationId = convId
                    )
                }
            }

            val callback = object : StreamCallback {
                override fun onThoughtDelta(text: String) {
                    // OpenAI-compatible adapters forward only reasoning.summary, never raw reasoning.
                    val remaining = 8_000 - thoughtBuf.length
                    if (remaining > 0) {
                        thoughtBuf.append(text.take(remaining))
                        flushIfDue()
                    }
                }

                override fun onTextDelta(text: String) {
                    if (textBuf.isEmpty()) isThinking = false
                    textBuf.append(text)
                    flushIfDue()
                }

                override fun onUsage(promptTokens: UInt, thoughtTokens: UInt, outputTokens: UInt) {
                    _uiState.update {
                        it.copy(
                            lastUsage = UsageStats(
                                promptTokens = promptTokens.toInt(),
                                thoughtTokens = thoughtTokens.toInt(),
                                outputTokens = outputTokens.toInt()
                            )
                        )
                    }
                }

                override fun onComplete(fullThought: String, fullText: String) {
                    if (fullThought.isNotBlank()) {
                        thoughtBuf.setLength(0)
                        thoughtBuf.append(fullThought.take(8_000))
                    }
                    isThinking = false
                    flushIfDue(force = true)
                }

                override fun onError(errorMessage: String) {
                    _uiState.update { current ->
                        if (current.activeConversationId == convId) current.copy(errorBanner = errorMessage) else current
                    }
                }
            }

            runCatching {
                action(configSnapshot, callback)
            }.onFailure { err ->
                _uiState.update { current ->
                    if (current.activeConversationId == convId && current.errorBanner == null) {
                        current.copy(errorBanner = err.message ?: "Lỗi gọi Gemini API")
                    } else {
                        current
                    }
                }
            }

            val updatedMsgs = runCatching { engine.getMessages(convId) }.getOrDefault(_uiState.value.messages)
            val updatedConvs = runCatching { engine.listConversations() }.getOrDefault(_uiState.value.conversations)
            _streamingState.value = StreamingState(isStreaming = false)
            _uiState.update { current ->
                current.copy(
                    conversations = updatedConvs,
                    messages = if (current.activeConversationId == convId) updatedMsgs else current.messages
                )
            }
        }
    }
}
