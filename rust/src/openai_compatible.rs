use crate::gemini::{ByteSseLineReader, StreamOutcome};
use crate::{ChatMessage, GenerationSettings, OpenMiniError, StreamCallback};
use futures_util::StreamExt;
use serde_json::{json, Value};
use tokio::sync::watch;

pub fn normalize_base_url(base_url: &str) -> Result<String, OpenMiniError> {
    let candidate = base_url.trim().trim_end_matches('/');
    let parsed = reqwest::Url::parse(candidate).map_err(|_| OpenMiniError::InvalidConfig {
        details: "OpenAI-compatible API Base URL không hợp lệ.".to_string(),
    })?;
    if parsed.scheme() != "https"
        || parsed.host_str().is_none()
        || !parsed.username().is_empty()
        || parsed.password().is_some()
        || parsed.query().is_some()
        || parsed.fragment().is_some()
        || parsed.path().contains("..")
    {
        return Err(OpenMiniError::InvalidConfig {
            details: "Base URL phải dùng HTTPS, không chứa thông tin đăng nhập hoặc query."
                .to_string(),
        });
    }
    Ok(candidate.to_string())
}

fn endpoint_url(base: &str) -> String {
    let base = base.trim_end_matches('/');
    if base.ends_with("/chat/completions") {
        base.to_string()
    } else if base == "https://api.deepseek.com" {
        format!("{base}/chat/completions")
    } else if base.ends_with("/v1") {
        format!("{base}/chat/completions")
    } else {
        format!("{base}/v1/chat/completions")
    }
}

pub fn build_request_body(
    history: &[ChatMessage],
    config: &GenerationSettings,
) -> Result<Value, OpenMiniError> {
    normalize_base_url(&config.base_url)?;
    let model = config.model.trim();
    if model.is_empty() || model.len() > 200 || model.chars().any(char::is_control) {
        return Err(OpenMiniError::InvalidConfig {
            details: "Model ID không hợp lệ.".to_string(),
        });
    }

    let mut messages = Vec::with_capacity(history.len() + 1);
    let mut system_instruction = config.system_instruction.trim().to_string();
    if is_openrouter && config.thinking_mode != crate::ThinkingMode::Off {
        if !system_instruction.is_empty() {
            system_instruction.push_str("\n\n");
        }
        system_instruction.push_str(
            "OpenMini response format: Before the answer, provide one concise, user-facing              high-level explanation of the approach in 1-3 sentences, enclosed exactly in              <openmini-summary>...</openmini-summary>. This is a brief explanation for the user,              not private chain-of-thought. Do not reveal hidden analysis or detailed internal              deliberation. Then provide the answer normally. Do not repeat these tags."
        );
    }
    if !system_instruction.trim().is_empty() {
        messages.push(json!({
            "role": "system",
            "content": system_instruction.trim()
        }));
    }
    for message in history.iter().filter(|message| !message.content.is_empty()) {
        messages.push(json!({
            "role": if message.role == "model" { "assistant" } else { "user" },
            "content": message.content
        }));
    }

    if !config.temperature.is_finite() || !(0.0..=2.0).contains(&config.temperature) {
        return Err(OpenMiniError::InvalidConfig {
            details: "Temperature phải nằm trong khoảng 0 đến 2.".to_string(),
        });
    }
    if !config.top_p.is_finite() || !(0.0..=1.0).contains(&config.top_p) {
        return Err(OpenMiniError::InvalidConfig {
            details: "Top-P phải nằm trong khoảng 0 đến 1.".to_string(),
        });
    }
    if config.max_output_tokens == 0 {
        return Err(OpenMiniError::InvalidConfig {
            details: "Max output tokens phải lớn hơn 0.".to_string(),
        });
    }

    let is_openrouter = reqwest::Url::parse(&config.base_url)
        .ok()
        .and_then(|url| {
            url.host_str()
                .map(|host| host == "openrouter.ai" || host.ends_with(".openrouter.ai"))
        })
        .unwrap_or(false);

    let mut body = json!({
        "model": model,
        "messages": messages,
        "temperature": config.temperature,
        "top_p": config.top_p,
        "stream": true
    });

    if let Some(object) = body.as_object_mut() {
        if is_openrouter {
            // OpenRouter recommends max_completion_tokens over deprecated max_tokens.
            object.insert(
                "max_completion_tokens".to_string(),
                json!(config.max_output_tokens),
            );
            // top_k is opt-in: many routed providers do not support it.
            if config.top_k > 0 {
                object.insert("top_k".to_string(), json!(config.top_k));
            }

            // Never request raw reasoning text. Only map the control level/budget.
            let reasoning = match config.thinking_mode {
                crate::ThinkingMode::Level => Some(json!({
                    "effort": config.thinking_level.as_api_str()
                })),
                crate::ThinkingMode::Budget if config.thinking_budget > 0 => Some(json!({
                    "max_tokens": config.thinking_budget
                })),
                crate::ThinkingMode::Budget => {
                    return Err(OpenMiniError::InvalidConfig {
                        details: "Thinking budget phải lớn hơn 0.".to_string(),
                    });
                }
                crate::ThinkingMode::Dynamic | crate::ThinkingMode::Off => None,
            };
            if let Some(reasoning) = reasoning {
                object.insert("reasoning".to_string(), reasoning);
            }
        } else {
            object.insert("max_tokens".to_string(), json!(config.max_output_tokens));
        }
    }

    Ok(body)
}

fn emit_visible_content(content: String, text: &mut String, callback: &dyn StreamCallback) {
    if !content.is_empty() {
        text.push_str(&content);
        callback.on_text_delta(content);
    }
}

fn safe_prefix_len(value: &str, max_len: usize) -> usize {
    let mut end = max_len.min(value.len());
    while !value.is_char_boundary(end) {
        end -= 1;
    }
    end
}

fn append_summary_content(content: &str, full_summary: &mut String, callback: &dyn StreamCallback) {
    if content.is_empty() || full_summary.chars().count() >= 8_000 {
        return;
    }
    let remaining = 8_000usize.saturating_sub(full_summary.chars().count());
    let bounded: String = content.chars().take(remaining).collect();
    if bounded.is_empty() {
        return;
    }
    full_summary.push_str(&bounded);
    callback.on_thought_delta(bounded);
}

fn append_filtered_content(
    content: &str,
    inside_thought: &mut bool,
    inside_summary: &mut bool,
    pending: &mut String,
    text: &mut String,
    full_summary: &mut String,
    callback: &dyn StreamCallback,
) {
    const OPEN_THOUGHT: &str = "<think>";
    const CLOSE_THOUGHT: &str = "</think>";
    const OPEN_SUMMARY: &str = "<openmini-summary>";
    const CLOSE_SUMMARY: &str = "</openmini-summary>";

    pending.push_str(content);

    loop {
        let marker = if *inside_thought {
            pending
                .find(CLOSE_THOUGHT)
                .map(|index| (index, CLOSE_THOUGHT, false))
        } else if *inside_summary {
            pending
                .find(CLOSE_SUMMARY)
                .map(|index| (index, CLOSE_SUMMARY, false))
        } else {
            let thought = pending
                .find(OPEN_THOUGHT)
                .map(|index| (index, OPEN_THOUGHT, true));
            let summary = pending
                .find(OPEN_SUMMARY)
                .map(|index| (index, OPEN_SUMMARY, true));
            match (thought, summary) {
                (Some(left), Some(right)) => Some(if left.0 <= right.0 { left } else { right }),
                (Some(found), None) | (None, Some(found)) => Some(found),
                (None, None) => None,
            }
        };

        if let Some((marker_start, marker_text, opening)) = marker {
            let prefix: String = pending.drain(..marker_start).collect();
            if *inside_summary {
                append_summary_content(&prefix, full_summary, callback);
            } else if !*inside_thought {
                emit_visible_content(prefix, text, callback);
            }
            pending.drain(..marker_text.len());
            if marker_text == OPEN_THOUGHT || marker_text == CLOSE_THOUGHT {
                *inside_thought = opening;
            } else {
                *inside_summary = opening;
            }
            continue;
        }

        let keep_len = if *inside_thought {
            CLOSE_THOUGHT.len() - 1
        } else if *inside_summary {
            CLOSE_SUMMARY.len() - 1
        } else {
            OPEN_THOUGHT.len().max(OPEN_SUMMARY.len()) - 1
        };
        let ready_len = safe_prefix_len(pending, pending.len().saturating_sub(keep_len));
        if ready_len > 0 {
            let ready: String = pending.drain(..ready_len).collect();
            if *inside_summary {
                append_summary_content(&ready, full_summary, callback);
            } else if !*inside_thought {
                emit_visible_content(ready, text, callback);
            }
        }
        break;
    }
}
fn flush_filtered_content(
    inside_thought: bool,
    inside_summary: bool,
    pending: &mut String,
    text: &mut String,
    full_summary: &mut String,
    callback: &dyn StreamCallback,
) {
    if inside_summary {
        let remaining = std::mem::take(pending);
        append_summary_content(&remaining, full_summary, callback);
    } else if !inside_thought && !pending.is_empty() {
        emit_visible_content(std::mem::take(pending), text, callback);
    } else {
        pending.clear();
    }
}

fn append_safe_reasoning_summary(
    delta: &Value,
    full_summary: &mut String,
    callback: &dyn StreamCallback,
) {
    let mut chunks = Vec::new();

    if let Some(summary) = delta.get("reasoning_summary").and_then(Value::as_str) {
        chunks.push(summary);
    }
    if let Some(details) = delta.get("reasoning_details").and_then(Value::as_array) {
        for detail in details {
            let kind = detail.get("type").and_then(Value::as_str).unwrap_or("");
            if kind == "reasoning.summary" || kind == "reasoning_summary" {
                if let Some(summary) = detail.get("summary").and_then(Value::as_str) {
                    chunks.push(summary);
                }
            }
        }
    }

    for chunk in chunks {
        let clean = chunk.trim();
        if clean.is_empty() {
            continue;
        }
        if !full_summary.is_empty()
            && !full_summary.ends_with(' ')
            && !full_summary.ends_with('\n')
            && !full_summary.ends_with('\t')
        {
            append_summary_content(" ", full_summary, callback);
        }
        append_summary_content(clean, full_summary, callback);
    }
}

fn dispatch_chunk(
    raw: &str,
    text: &mut String,
    inside_thought: &mut bool,
    inside_summary: &mut bool,
    pending_content: &mut String,
    full_summary: &mut String,
    callback: &dyn StreamCallback,
) -> Result<(), OpenMiniError> {
    let raw = raw.trim();
    if raw.is_empty() || raw == "[DONE]" {
        return Ok(());
    }

    let value: Value = serde_json::from_str(raw).map_err(|error| OpenMiniError::Network {
        details: format!("OpenAI-compatible SSE JSON không hợp lệ: {error}"),
    })?;
    if let Some(error) = value.get("error") {
        let message = error
            .get("message")
            .and_then(Value::as_str)
            .unwrap_or("Provider trả về lỗi không xác định.");
        return Err(OpenMiniError::Api {
            status: 400,
            details: message.to_string(),
        });
    }

    if let Some(delta) = value.pointer("/choices/0/delta") {
        append_safe_reasoning_summary(delta, full_summary, callback);
        let content = delta.get("content").and_then(Value::as_str).unwrap_or("");
        if !content.is_empty() {
            append_filtered_content(
                content,
                inside_thought,
                inside_summary,
                pending_content,
                text,
                full_summary,
                callback,
            );
        }
    }

    if let Some(usage) = value.get("usage") {
        let prompt = usage
            .get("prompt_tokens")
            .and_then(Value::as_u64)
            .unwrap_or(0) as u32;
        let completion = usage
            .get("completion_tokens")
            .and_then(Value::as_u64)
            .unwrap_or(0) as u32;
        let reasoning = usage
            .pointer("/completion_tokens_details/reasoning_tokens")
            .or_else(|| usage.get("reasoning_tokens"))
            .and_then(Value::as_u64)
            .unwrap_or(0) as u32;
        if prompt > 0 || completion > 0 || reasoning > 0 {
            callback.on_usage(prompt, reasoning, completion);
        }
    }
    Ok(())
}

pub fn models_endpoint(base: &str) -> String {
    let base = base.trim_end_matches('/');
    let base = base.strip_suffix("/chat/completions").unwrap_or(base);
    if base == "https://api.deepseek.com" {
        format!("{base}/models")
    } else if base.ends_with("/v1") {
        format!("{base}/models")
    } else {
        format!("{base}/v1/models")
    }
}

pub fn parse_models_response(value: &Value) -> Vec<String> {
    let Some(models) = value.get("data").and_then(Value::as_array) else {
        return Vec::new();
    };

    let mut ids = Vec::new();
    for item in models {
        let Some(id) = item.get("id").and_then(Value::as_str) else {
            continue;
        };
        let id = id.trim();
        if id.is_empty() || id.len() > 200 || id.chars().any(char::is_control) {
            continue;
        }
        if !ids.iter().any(|existing| existing == id) {
            ids.push(id.to_string());
        }
    }
    ids
}

pub async fn list_models(
    client: &reqwest::Client,
    base_url: &str,
    api_key: &str,
) -> Result<Vec<String>, OpenMiniError> {
    let base = normalize_base_url(base_url)?;
    let response = client
        .get(models_endpoint(&base))
        .bearer_auth(api_key.trim())
        .timeout(std::time::Duration::from_secs(15))
        .send()
        .await
        .map_err(|error| OpenMiniError::Network {
            details: format!("Không thể tải model catalog: {error}"),
        })?;

    let status = response.status();
    let body = response.text().await.unwrap_or_default();
    if !status.is_success() {
        let details = serde_json::from_str::<Value>(&body)
            .ok()
            .and_then(|value| {
                value
                    .pointer("/error/message")
                    .or_else(|| value.pointer("/error"))
                    .or_else(|| value.get("message"))
                    .and_then(|message| {
                        message
                            .as_str()
                            .or_else(|| message.get("message").and_then(Value::as_str))
                    })
                    .map(str::to_string)
            })
            .unwrap_or_else(|| body.chars().take(320).collect());
        return Err(OpenMiniError::Api {
            status: status.as_u16(),
            details,
        });
    }

    let value: Value = serde_json::from_str(&body).map_err(|error| OpenMiniError::Network {
        details: format!("Model catalog trả JSON không hợp lệ: {error}"),
    })?;
    Ok(parse_models_response(&value))
}

pub async fn stream_chat_completions(
    client: &reqwest::Client,
    history: &[ChatMessage],
    config: &GenerationSettings,
    callback: &dyn StreamCallback,
    mut cancel_rx: watch::Receiver<bool>,
) -> Result<StreamOutcome, OpenMiniError> {
    let base = normalize_base_url(&config.base_url)?;
    let request = client
        .post(endpoint_url(&base))
        .bearer_auth(config.api_key.trim())
        .header("Content-Type", "application/json")
        .json(&build_request_body(history, config)?);

    let response = tokio::select! {
        cancel = cancel_rx.wait_for(|value| *value) => {
            if cancel.is_ok() {
                return Ok(StreamOutcome {
                    full_thought: String::new(),
                    full_text: String::new(),
                    cancelled: true,
                });
            }
            return Err(OpenMiniError::Network {
                details: "Kênh hủy stream đã đóng ngoài dự kiến.".to_string(),
            });
        }
        result = request.send() => {
            result.map_err(|error| OpenMiniError::Network {
                details: format!("Không thể kết nối AI provider: {error}"),
            })?
        }
    };

    let status = response.status();
    if !status.is_success() {
        let body = response.text().await.unwrap_or_default();
        let details = serde_json::from_str::<Value>(&body)
            .ok()
            .and_then(|value| {
                value
                    .pointer("/error/message")
                    .or_else(|| value.get("message"))
                    .and_then(Value::as_str)
                    .map(str::to_string)
            })
            .unwrap_or_else(|| body.chars().take(400).collect());
        return Err(OpenMiniError::Api {
            status: status.as_u16(),
            details,
        });
    }

    let mut text = String::new();
    let mut full_summary = String::new();
    let mut inside_thought = false;
    let mut inside_summary = false;
    let mut pending_content = String::new();
    let mut reader = ByteSseLineReader::new();
    let mut stream = response.bytes_stream();

    loop {
        tokio::select! {
            cancel = cancel_rx.wait_for(|value| *value) => {
                if cancel.is_ok() {
                    flush_filtered_content(
                        inside_thought,
                        inside_summary,
                        &mut pending_content,
                        &mut text,
                        &mut full_summary,
                        callback,
                    );
                    return Ok(StreamOutcome {
                        full_thought: full_summary.clone(),
                        full_text: text,
                        cancelled: true,
                    });
                }
                return Err(OpenMiniError::Network {
                    details: "Kênh hủy stream đã đóng ngoài dự kiến.".to_string(),
                });
            }
            next = stream.next() => match next {
                Some(Ok(bytes)) => {
                    for line in reader.push_bytes(&bytes) {
                        if let Some(data) = line.strip_prefix("data:") {
                            dispatch_chunk(
                                data,
                                &mut text,
                                &mut inside_thought,
                                &mut inside_summary,
                                &mut pending_content,
                                &mut full_summary,
                                callback,
                            )?;
                        }
                    }
                }
                Some(Err(error)) => {
                    return Err(OpenMiniError::Network {
                        details: format!("Lỗi đọc stream từ AI provider: {error}"),
                    });
                }
                None => {
                    if let Some(line) = reader.flush_remaining() {
                        if let Some(data) = line.strip_prefix("data:") {
                            dispatch_chunk(
                                data,
                                &mut text,
                                &mut inside_thought,
                                &mut inside_summary,
                                &mut pending_content,
                                &mut full_summary,
                                callback,
                            )?;
                        }
                    }
                    break;
                }
            }
        }
    }

    flush_filtered_content(
        inside_thought,
        inside_summary,
        &mut pending_content,
        &mut text,
        &mut full_summary,
        callback,
    );

    Ok(StreamOutcome {
        full_thought: full_summary,
        full_text: text,
        cancelled: false,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::{ThinkingLevel, ThinkingMode};

    fn config() -> GenerationSettings {
        GenerationSettings {
            api_key: "test-key".into(),
            base_url: "https://openrouter.ai/api/v1".into(),
            model: "openai/gpt-4.1-mini".into(),
            system_instruction: "Be concise".into(),
            temperature: 0.7,
            top_p: 0.95,
            top_k: 40,
            max_output_tokens: 2048,
            thinking_mode: ThinkingMode::Dynamic,
            thinking_level: ThinkingLevel::Medium,
            thinking_budget: 1024,
            include_thoughts: false,
            enable_google_search: false,
        }
    }

    #[test]
    fn openrouter_endpoint_uses_chat_completions_path() {
        assert_eq!(
            endpoint_url("https://openrouter.ai/api/v1"),
            "https://openrouter.ai/api/v1/chat/completions"
        );
    }

    #[test]
    fn root_endpoint_adds_v1_path() {
        assert_eq!(
            endpoint_url("https://api.example.com"),
            "https://api.example.com/v1/chat/completions"
        );
    }

    #[test]
    fn deepseek_root_uses_native_chat_completions_path() {
        assert_eq!(
            endpoint_url("https://api.deepseek.com"),
            "https://api.deepseek.com/chat/completions"
        );
    }

    #[test]
    fn model_catalog_endpoint_respects_provider_base_path() {
        assert_eq!(
            models_endpoint("https://openrouter.ai/api/v1"),
            "https://openrouter.ai/api/v1/models"
        );
        assert_eq!(
            models_endpoint("https://api.mistral.ai/openai/v1"),
            "https://api.mistral.ai/openai/v1/models"
        );
        assert_eq!(
            models_endpoint("https://api.deepseek.com"),
            "https://api.deepseek.com/models"
        );
        assert_eq!(
            models_endpoint("https://api.example.com/v1/chat/completions"),
            "https://api.example.com/v1/models"
        );
    }

    #[test]
    fn model_catalog_parser_returns_unique_safe_ids() {
        let value = json!({
            "data": [
                {"id": "model-a"},
                {"id": "model-a"},
                {"id": "model-b"},
                {"id": ""},
                {"id": "bad\nmodel"},
                {"name": "missing-id"}
            ]
        });
        assert_eq!(
            parse_models_response(&value),
            vec!["model-a".to_string(), "model-b".to_string()]
        );
    }

    #[test]
    fn payload_maps_system_and_conversation_roles() {
        let history = vec![
            ChatMessage {
                id: "1".into(),
                conversation_id: "c".into(),
                role: "user".into(),
                thought: "".into(),
                content: "Hi".into(),
                model: "".into(),
                created_at_ms: 0,
            },
            ChatMessage {
                id: "2".into(),
                conversation_id: "c".into(),
                role: "model".into(),
                thought: "".into(),
                content: "Hello".into(),
                model: "".into(),
                created_at_ms: 0,
            },
        ];
        let body = build_request_body(&history, &config()).unwrap();
        assert_eq!(body["messages"][0]["role"], "system");
        assert_eq!(body["messages"][1]["role"], "user");
        assert_eq!(body["messages"][2]["role"], "assistant");
        assert_eq!(body["stream"], true);
    }

    #[test]
    fn rejects_insecure_or_credential_bearing_urls() {
        assert!(normalize_base_url("http://api.example.com/v1").is_err());
        assert!(normalize_base_url("https://user:pass@api.example.com/v1").is_err());
        assert!(normalize_base_url("https://api.example.com/v1?key=secret").is_err());
    }

    #[derive(Default)]
    struct RecordingCallback {
        text: std::sync::Mutex<String>,
    }

    impl StreamCallback for RecordingCallback {
        fn on_thought_delta(&self, _text: String) {
            panic!("raw reasoning must never be forwarded to the UI");
        }

        fn on_text_delta(&self, text: String) {
            self.text.lock().unwrap().push_str(&text);
        }

        fn on_usage(&self, _prompt_tokens: u32, _thought_tokens: u32, _output_tokens: u32) {}

        fn on_complete(&self, _full_thought: String, _full_text: String) {}

        fn on_error(&self, _error_message: String) {}
    }

    #[test]
    fn reasoning_deltas_are_ignored_while_visible_content_is_forwarded() {
        let callback = RecordingCallback::default();
        let mut visible_text = String::new();

        let mut inside_thought = false;
        let mut inside_summary = false;
        let mut pending_content = String::new();
        let mut full_summary = String::new();
        dispatch_chunk(
            r#"{"choices":[{"delta":{"reasoning_content":"private reasoning","content":"visible answer"}}]}"#,
            &mut visible_text,
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut full_summary,
            &callback,
        )
        .unwrap();
        flush_filtered_content(
            inside_thought,
            inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );

        assert_eq!(visible_text, "visible answer");
        assert_eq!(*callback.text.lock().unwrap(), "visible answer");
    }

    #[derive(Default)]
    struct SummaryRecordingCallback {
        summary: std::sync::Mutex<String>,
        text: std::sync::Mutex<String>,
    }

    impl StreamCallback for SummaryRecordingCallback {
        fn on_thought_delta(&self, text: String) {
            self.summary.lock().unwrap().push_str(&text);
        }
        fn on_text_delta(&self, text: String) {
            self.text.lock().unwrap().push_str(&text);
        }
        fn on_usage(&self, _prompt_tokens: u32, _thought_tokens: u32, _output_tokens: u32) {}
        fn on_complete(&self, _full_thought: String, _full_text: String) {}
        fn on_error(&self, _error_message: String) {}
    }

    #[test]
    fn only_reasoning_summary_details_are_forwarded_to_ui() {
        let callback = SummaryRecordingCallback::default();
        let mut visible_text = String::new();
        let mut inside_thought = false;
        let mut inside_summary = false;
        let mut pending_content = String::new();
        let mut full_summary = String::new();

        dispatch_chunk(
            r#"{"choices":[{"delta":{
                "reasoning":"private raw reasoning",
                "reasoning_content":"private raw reasoning alias",
                "reasoning_details":[
                    {"type":"reasoning.text","text":"private detailed reasoning"},
                    {"type":"reasoning.summary","summary":"Compared the available options."}
                ],
                "content":"The answer."
            }}]}"#,
            &mut visible_text,
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut full_summary,
            &callback,
        )
        .unwrap();
        flush_filtered_content(
            inside_thought,
            inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );

        assert_eq!(full_summary, "Compared the available options.");
        assert_eq!(
            *callback.summary.lock().unwrap(),
            "Compared the available options."
        );
        assert_eq!(visible_text, "The answer.");
        assert_eq!(*callback.text.lock().unwrap(), "The answer.");
    }

    #[test]
    fn generated_user_facing_summary_is_extracted_from_streamed_content() {
        let callback = SummaryRecordingCallback::default();
        let mut visible_text = String::new();
        let mut inside_thought = false;
        let mut inside_summary = false;
        let mut pending_content = String::new();
        let mut full_summary = String::new();

        append_filtered_content(
            "Lead-in <openmini-sum",
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );
        append_filtered_content(
            "mary>Brief user-facing explanation.</openmini-summary>Final answer.",
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );
        flush_filtered_content(
            inside_thought,
            inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );

        assert_eq!(full_summary, "Brief user-facing explanation.");
        assert_eq!(
            *callback.summary.lock().unwrap(),
            "Brief user-facing explanation."
        );
        assert_eq!(visible_text, "Lead-in Final answer.");
        assert_eq!(*callback.text.lock().unwrap(), "Lead-in Final answer.");
    }

    #[test]
    fn think_tags_split_across_chunks_are_filtered_from_visible_content() {
        let callback = RecordingCallback::default();
        let mut visible_text = String::new();
        let mut inside_thought = false;
        let mut inside_summary = false;
        let mut pending_content = String::new();
        let mut full_summary = String::new();

        append_filtered_content(
            "Answer: <thi",
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );
        append_filtered_content(
            "nk>private thought</thi",
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );
        append_filtered_content(
            "nk> visible text",
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );
        flush_filtered_content(
            inside_thought,
            inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );

        assert_eq!(visible_text, "Answer:  visible text");
        assert_eq!(*callback.text.lock().unwrap(), "Answer:  visible text");
        assert!(!inside_thought);
    }

    #[test]
    fn think_filter_keeps_utf8_character_boundaries_between_chunks() {
        let callback = RecordingCallback::default();
        let mut visible_text = String::new();
        let mut inside_thought = false;
        let mut inside_summary = false;
        let mut pending_content = String::new();
        let mut full_summary = String::new();

        append_filtered_content(
            "àaaaaa",
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );
        append_filtered_content(
            "b",
            &mut inside_thought,
            &mut inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );
        flush_filtered_content(
            inside_thought,
            inside_summary,
            &mut pending_content,
            &mut visible_text,
            &mut full_summary,
            &callback,
        );

        assert_eq!(visible_text, "àaaaaab");
        assert_eq!(*callback.text.lock().unwrap(), "àaaaaab");
    }

    #[test]
    fn openrouter_payload_uses_completion_tokens_top_k_and_reasoning_effort() {
        let mut cfg = config();
        cfg.thinking_mode = ThinkingMode::Level;
        cfg.thinking_level = ThinkingLevel::High;

        let body = build_request_body(&[], &cfg).unwrap();

        assert_eq!(body["max_completion_tokens"], 2048);
        assert!(body.get("max_tokens").is_none());
        assert_eq!(body["top_k"], 40);
        assert_eq!(body["reasoning"]["effort"], "high");
        assert!(body.get("include_reasoning").is_none());
        assert!(body["messages"][0]["content"]
            .as_str()
            .unwrap()
            .contains("<openmini-summary>...</openmini-summary>"));
    }

    #[test]
    fn openrouter_budget_is_forwarded_as_reasoning_max_tokens() {
        let mut cfg = config();
        cfg.thinking_mode = ThinkingMode::Budget;
        cfg.thinking_budget = 4096;

        let body = build_request_body(&[], &cfg).unwrap();

        assert_eq!(body["reasoning"]["max_tokens"], 4096);
        assert!(body["reasoning"].get("effort").is_none());
    }

    #[test]
    fn non_openrouter_payload_omits_openrouter_specific_options() {
        let mut cfg = config();
        cfg.base_url = "https://api.deepseek.com".into();
        cfg.thinking_mode = ThinkingMode::Level;
        cfg.top_k = 40;

        let body = build_request_body(&[], &cfg).unwrap();

        assert!(body.get("top_k").is_none());
        assert!(body.get("reasoning").is_none());
        assert_eq!(body["max_tokens"], 2048);
    }
}
