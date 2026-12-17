mod gemini;
mod openai_compatible;
mod storage;

use std::sync::{Arc, Mutex};
use std::time::Duration;
use storage::Storage;
use tokio::sync::watch;

uniffi::setup_scaffolding!();

pub const DEFAULT_CONVERSATION_TITLE: &str = "Cuộc trò chuyện mới";

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum OpenMiniError {
    #[error("Storage error: {details}")]
    Storage { details: String },
    #[error("Network error: {details}")]
    Network { details: String },
    #[error("API error ({status}): {details}")]
    Api { status: u16, details: String },
    #[error("Invalid configuration: {details}")]
    InvalidConfig { details: String },
    #[error("Request cancelled")]
    Cancelled,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum ThinkingMode {
    Dynamic,
    Level,
    Budget,
    Off,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum ThinkingLevel {
    Minimal,
    Low,
    Medium,
    High,
}

impl ThinkingLevel {
    pub fn as_api_str(&self) -> &'static str {
        match self {
            ThinkingLevel::Minimal => "minimal",
            ThinkingLevel::Low => "low",
            ThinkingLevel::Medium => "medium",
            ThinkingLevel::High => "high",
        }
    }
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct GenerationSettings {
    pub api_key: String,
    pub base_url: String,
    pub model: String,
    pub system_instruction: String,
    pub temperature: f32,
    pub top_p: f32,
    pub top_k: u32,
    pub max_output_tokens: u32,
    pub thinking_mode: ThinkingMode,
    pub thinking_level: ThinkingLevel,
    pub thinking_budget: u32,
    pub include_thoughts: bool,
    pub enable_google_search: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct ConversationSummary {
    pub id: String,
    pub title: String,
    pub updated_at_ms: i64,
    pub message_count: u32,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct ChatMessage {
    pub id: String,
    pub conversation_id: String,
    pub role: String,
    pub thought: String,
    pub content: String,
    pub model: String,
    pub created_at_ms: i64,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct Preset {
    pub id: String,
    pub name: String,
    pub description: String,
    pub model: String,
    pub system_instruction: String,
    pub temperature: f32,
    pub thinking_mode: ThinkingMode,
    pub thinking_level: ThinkingLevel,
    pub thinking_budget: u32,
    pub include_thoughts: bool,
    pub enable_google_search: bool,
}

#[uniffi::export(callback_interface)]
pub trait StreamCallback: Send + Sync {
    fn on_thought_delta(&self, text: String);
    fn on_text_delta(&self, text: String);
    fn on_usage(&self, prompt_tokens: u32, thought_tokens: u32, output_tokens: u32);
    fn on_complete(&self, full_thought: String, full_text: String);
    fn on_error(&self, error_message: String);
}

#[derive(uniffi::Object)]
pub struct OpenMiniEngine {
    storage: Storage,
    http_client: reqwest::Client,
    runtime: tokio::runtime::Runtime,
    cancel_tx: Mutex<Option<watch::Sender<bool>>>,
}

#[uniffi::export]
impl OpenMiniEngine {
    #[uniffi::constructor]
    pub fn new(db_path: String) -> Result<Arc<Self>, OpenMiniError> {
        let storage = Storage::open(&db_path)?;
        let http_client = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(20))
            .pool_idle_timeout(Duration::from_secs(90))
            .tcp_nodelay(true)
            .build()
            .map_err(|e| OpenMiniError::Network {
                details: format!("HTTP client init failed: {e}"),
            })?;

        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .map_err(|e| OpenMiniError::Storage {
                details: format!("Failed to initialize async runtime: {e}"),
            })?;

        Ok(Arc::new(Self {
            storage,
            http_client,
            runtime,
            cancel_tx: Mutex::new(None),
        }))
    }

    pub fn list_conversations(&self) -> Result<Vec<ConversationSummary>, OpenMiniError> {
        self.storage.list_conversations()
    }

    pub fn create_conversation(&self, title: String) -> Result<ConversationSummary, OpenMiniError> {
        self.storage.create_conversation(&title)
    }

    pub fn rename_conversation(
        &self,
        conversation_id: String,
        title: String,
    ) -> Result<(), OpenMiniError> {
        self.storage.rename_conversation(&conversation_id, &title)
    }

    pub fn delete_conversation(&self, conversation_id: String) -> Result<(), OpenMiniError> {
        self.storage.delete_conversation(&conversation_id)
    }

    pub fn get_messages(&self, conversation_id: String) -> Result<Vec<ChatMessage>, OpenMiniError> {
        self.storage.get_messages(&conversation_id)
    }

    pub fn clear_messages(&self, conversation_id: String) -> Result<(), OpenMiniError> {
        self.storage.clear_messages(&conversation_id)
    }

    pub fn list_models(&self, config: GenerationSettings) -> Result<Vec<String>, OpenMiniError> {
        if config.api_key.trim().is_empty() {
            return Err(OpenMiniError::InvalidConfig {
                details: "Cần API key để tải danh sách model.".to_string(),
            });
        }

        if gemini::is_gemini_endpoint(&config.base_url) {
            let _ = gemini::normalize_base_url(&config.base_url)?;
            self.runtime
                .block_on(gemini::list_models(&self.http_client, &config.api_key))
        } else {
            let base = openai_compatible::normalize_base_url(&config.base_url)?;
            self.runtime.block_on(openai_compatible::list_models(
                &self.http_client,
                &base,
                &config.api_key,
            ))
        }
    }

    pub fn list_presets(&self) -> Result<Vec<Preset>, OpenMiniError> {
        self.storage.list_presets()
    }

    pub fn save_preset(&self, preset: Preset) -> Result<(), OpenMiniError> {
        self.storage.save_preset(&preset)
    }

    pub fn delete_preset(&self, preset_id: String) -> Result<(), OpenMiniError> {
        self.storage.delete_preset(&preset_id)
    }

    pub fn cancel_active_stream(&self) {
        if let Ok(guard) = self.cancel_tx.lock() {
            if let Some(tx) = guard.as_ref() {
                let _ = tx.send(true);
            }
        }
    }

    pub fn build_request_preview_json(
        &self,
        conversation_id: String,
        user_text: String,
        config: GenerationSettings,
    ) -> Result<String, OpenMiniError> {
        let mut history = self.storage.get_messages(&conversation_id)?;
        if !user_text.trim().is_empty() {
            history.push(ChatMessage {
                id: "preview".to_string(),
                conversation_id,
                role: "user".to_string(),
                thought: String::new(),
                content: user_text.trim().to_string(),
                model: config.model.clone(),
                created_at_ms: 0,
            });
        }
        let payload = if gemini::is_gemini_endpoint(&config.base_url) {
            gemini::build_request_body(&history, &config)?
        } else {
            openai_compatible::build_request_body(&history, &config)?
        };
        serde_json::to_string_pretty(&payload).map_err(|e| OpenMiniError::InvalidConfig {
            details: format!("JSON serialization error: {e}"),
        })
    }

    pub fn send_message_stream(
        &self,
        conversation_id: String,
        user_text: String,
        config: GenerationSettings,
        callback: Box<dyn StreamCallback>,
    ) -> Result<(), OpenMiniError> {
        let trimmed = user_text.trim();
        if trimmed.is_empty() {
            return Err(OpenMiniError::InvalidConfig {
                details: "Tin nhắn không được để trống.".to_string(),
            });
        }
        if config.api_key.trim().is_empty() {
            return Err(OpenMiniError::InvalidConfig {
                details: "Chưa nhập API key trong Cài đặt.".to_string(),
            });
        }
        if config.model.trim().is_empty() {
            return Err(OpenMiniError::InvalidConfig {
                details: "Model ID không được để trống.".to_string(),
            });
        }

        // Validate endpoint and payload before persisting user turn.
        validate_provider_config(&config)?;
        let existing_history = self.storage.get_messages(&conversation_id)?;
        let mut preview_history = existing_history.clone();
        preview_history.push(ChatMessage {
            id: "pending".to_string(),
            conversation_id: conversation_id.clone(),
            role: "user".to_string(),
            thought: String::new(),
            content: trimmed.to_string(),
            model: config.model.clone(),
            created_at_ms: 0,
        });
        if gemini::is_gemini_endpoint(&config.base_url) {
            let _ = gemini::build_request_body(&preview_history, &config)?;
        } else {
            let _ = openai_compatible::build_request_body(&preview_history, &config)?;
        }

        // Persist user turn
        self.storage
            .insert_message(&conversation_id, "user", "", trimmed, &config.model)?;

        // Auto-title only if conversation still has default title
        if existing_history.is_empty() {
            if let Ok(Some(current_title)) = self.storage.get_conversation_title(&conversation_id) {
                if current_title == DEFAULT_CONVERSATION_TITLE {
                    let snippet: String = trimmed.chars().take(42).collect();
                    let _ = self.storage.rename_conversation(&conversation_id, &snippet);
                }
            }
        }

        let history = self.storage.get_messages(&conversation_id)?;
        self.run_stream_for_history(
            &conversation_id,
            &history,
            &config,
            callback.as_ref(),
            false,
        )
    }

    pub fn regenerate_last_response(
        &self,
        conversation_id: String,
        config: GenerationSettings,
        callback: Box<dyn StreamCallback>,
    ) -> Result<(), OpenMiniError> {
        validate_provider_config(&config)?;

        let mut history = self.storage.get_messages(&conversation_id)?;
        if history
            .last()
            .is_some_and(|message| message.role == "model")
        {
            history.pop();
        }
        if history.is_empty() {
            return Err(OpenMiniError::InvalidConfig {
                details: "Chưa có tin nhắn nào để tạo lại.".to_string(),
            });
        }

        // Keep the previous model response until the replacement has produced content.
        self.run_stream_for_history(&conversation_id, &history, &config, callback.as_ref(), true)
    }
}

fn validate_provider_config(config: &GenerationSettings) -> Result<(), OpenMiniError> {
    if config.api_key.trim().is_empty() {
        return Err(OpenMiniError::InvalidConfig {
            details: "Chưa nhập API key trong Cài đặt.".to_string(),
        });
    }
    if config.model.trim().is_empty() {
        return Err(OpenMiniError::InvalidConfig {
            details: "Model ID không được để trống.".to_string(),
        });
    }
    if gemini::is_gemini_endpoint(&config.base_url) {
        let _ = gemini::normalize_base_url(&config.base_url)?;
        let _ = gemini::build_request_body(&[], config)?;
    } else {
        let _ = openai_compatible::normalize_base_url(&config.base_url)?;
        let _ = openai_compatible::build_request_body(&[], config)?;
    }
    Ok(())
}

impl OpenMiniEngine {
    fn run_stream_for_history(
        &self,
        conversation_id: &str,
        history: &[ChatMessage],
        config: &GenerationSettings,
        callback: &dyn StreamCallback,
        replace_previous_model: bool,
    ) -> Result<(), OpenMiniError> {
        let (tx, rx) = watch::channel(false);
        if let Ok(mut guard) = self.cancel_tx.lock() {
            *guard = Some(tx);
        }

        let outcome = self.runtime.block_on(async {
            if gemini::is_gemini_endpoint(&config.base_url) {
                gemini::stream_generate_content(&self.http_client, history, config, callback, rx)
                    .await
            } else {
                openai_compatible::stream_chat_completions(
                    &self.http_client,
                    history,
                    config,
                    callback,
                    rx,
                )
                .await
            }
        });

        if let Ok(mut guard) = self.cancel_tx.lock() {
            *guard = None;
        }

        match outcome {
            Ok(out) => {
                if !out.full_text.is_empty() || !out.full_thought.is_empty() {
                    if replace_previous_model {
                        self.storage.replace_trailing_model_message(
                            conversation_id,
                            &out.full_thought,
                            &out.full_text,
                            &config.model,
                        )?;
                    } else {
                        self.storage.insert_message(
                            conversation_id,
                            "model",
                            &out.full_thought,
                            &out.full_text,
                            &config.model,
                        )?;
                    }
                }
                if out.cancelled {
                    callback.on_error("Đã dừng phản hồi (đã lưu phần đã nhận).".to_string());
                    Err(OpenMiniError::Cancelled)
                } else {
                    callback.on_complete(out.full_thought, out.full_text);
                    Ok(())
                }
            }
            Err(e) => {
                callback.on_error(e.to_string());
                Err(e)
            }
        }
    }
}
