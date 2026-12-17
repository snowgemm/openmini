use crate::{ChatMessage, GenerationSettings, OpenMiniError, StreamCallback, ThinkingMode};
use futures_util::StreamExt;
use serde_json::{json, Value};
use tokio::sync::watch;

const DEFAULT_BASE_URL: &str = "https://generativelanguage.googleapis.com";

pub fn is_gemini_endpoint(base_url: &str) -> bool {
    let candidate = if base_url.trim().is_empty() {
        DEFAULT_BASE_URL
    } else {
        base_url.trim()
    };
    reqwest::Url::parse(candidate)
        .ok()
        .and_then(|url| {
            url.host_str()
                .map(|host| host.eq_ignore_ascii_case("generativelanguage.googleapis.com"))
        })
        .unwrap_or(false)
}

pub struct StreamOutcome {
    pub full_thought: String,
    pub full_text: String,
    pub cancelled: bool,
}

pub fn normalize_base_url(base_url: &str) -> Result<String, OpenMiniError> {
    let trimmed = base_url.trim().trim_end_matches('/');
    let candidate = if trimmed.is_empty() {
        DEFAULT_BASE_URL
    } else {
        trimmed
    };
    let parsed = reqwest::Url::parse(candidate).map_err(|_| OpenMiniError::InvalidConfig {
        details: "API Base URL không hợp lệ.".to_string(),
    })?;
    if parsed.scheme() != "https"
        || parsed.host_str().is_none()
        || !parsed.username().is_empty()
        || parsed.password().is_some()
        || parsed.path() != "/"
        || parsed.query().is_some()
        || parsed.fragment().is_some()
    {
        return Err(OpenMiniError::InvalidConfig {
            details: "API Base URL phải dùng HTTPS và không chứa thông tin đăng nhập.".to_string(),
        });
    }
    Ok(candidate.to_string())
}

fn validate_model_settings(config: &GenerationSettings) -> Result<(), OpenMiniError> {
    let model = config.model.trim().trim_start_matches("models/");
    let model_is_safe = !model.is_empty()
        && model.split('/').all(|segment| {
            !segment.is_empty()
                && segment != "."
                && segment != ".."
                && segment
                    .chars()
                    .all(|ch| ch.is_ascii_alphanumeric() || matches!(ch, '-' | '_' | '.'))
        });
    if !model_is_safe {
        return Err(OpenMiniError::InvalidConfig {
            details: "Model ID chứa ký tự hoặc đường dẫn không hợp lệ.".to_string(),
        });
    }
    if (model.starts_with("gemini-3") || model.starts_with("gemini-4"))
        && matches!(
            config.thinking_mode,
            ThinkingMode::Budget | ThinkingMode::Off
        )
    {
        return Err(OpenMiniError::InvalidConfig {
            details: "Model Gemini 3/4 dùng Thinking Level hoặc Dynamic, không hỗ trợ Budget/Off."
                .to_string(),
        });
    }
    Ok(())
}

pub fn build_request_body(
    history: &[ChatMessage],
    config: &GenerationSettings,
) -> Result<Value, OpenMiniError> {
    validate_model_settings(config)?;

    let contents: Vec<Value> = history
        .iter()
        .filter(|m| !m.content.is_empty())
        .map(|msg| {
            let role = if msg.role == "model" { "model" } else { "user" };
            json!({
                "role": role,
                "parts": [{ "text": msg.content }]
            })
        })
        .collect();

    let mut generation_config = serde_json::Map::new();
    generation_config.insert("temperature".to_string(), json!(config.temperature));
    generation_config.insert("topP".to_string(), json!(config.top_p));
    if config.top_k > 0 {
        generation_config.insert("topK".to_string(), json!(config.top_k));
    }
    if config.max_output_tokens > 0 {
        generation_config.insert(
            "maxOutputTokens".to_string(),
            json!(config.max_output_tokens),
        );
    }

    // Strict Gemini API mutual exclusion:
    // Never send both thinkingLevel and thinkingBudget in the same request.
    let mut thinking_cfg = serde_json::Map::new();
    if config.include_thoughts && config.thinking_mode != ThinkingMode::Off {
        thinking_cfg.insert("includeThoughts".to_string(), json!(true));
    }

    match config.thinking_mode {
        ThinkingMode::Dynamic => {
            // Omit both thinkingLevel and thinkingBudget so model auto-scales
        }
        ThinkingMode::Level => {
            thinking_cfg.insert(
                "thinkingLevel".to_string(),
                json!(config.thinking_level.as_api_str()),
            );
        }
        ThinkingMode::Budget => {
            thinking_cfg.insert("thinkingBudget".to_string(), json!(config.thinking_budget));
        }
        ThinkingMode::Off => {
            thinking_cfg.insert("thinkingBudget".to_string(), json!(0));
        }
    }

    if !thinking_cfg.is_empty() {
        generation_config.insert("thinkingConfig".to_string(), Value::Object(thinking_cfg));
    }

    let mut body = serde_json::Map::new();
    body.insert("contents".to_string(), Value::Array(contents));
    body.insert(
        "generationConfig".to_string(),
        Value::Object(generation_config),
    );

    if !config.system_instruction.trim().is_empty() {
        body.insert(
            "systemInstruction".to_string(),
            json!({
                "parts": [{ "text": config.system_instruction.trim() }]
            }),
        );
    }

    if config.enable_google_search {
        body.insert("tools".to_string(), json!([{ "googleSearch": {} }]));
    }

    Ok(Value::Object(body))
}

#[derive(Debug, Default, PartialEq, Eq)]
pub struct ParsedChunk {
    pub thought_delta: String,
    pub text_delta: String,
    pub usage: Option<(u32, u32, u32)>,
}

pub fn parse_sse_json_payload(raw_json: &str) -> Option<ParsedChunk> {
    let value: Value = serde_json::from_str(raw_json).ok()?;
    let mut chunk = ParsedChunk::default();

    if let Some(parts) = value
        .pointer("/candidates/0/content/parts")
        .and_then(|v| v.as_array())
    {
        for part in parts {
            let text = part.get("text").and_then(|t| t.as_str()).unwrap_or("");
            if text.is_empty() {
                continue;
            }
            let is_thought = part
                .get("thought")
                .and_then(|b| b.as_bool())
                .unwrap_or(false);
            if is_thought {
                chunk.thought_delta.push_str(text);
            } else {
                chunk.text_delta.push_str(text);
            }
        }
    }

    if let Some(usage) = value.get("usageMetadata") {
        let prompt = usage
            .get("promptTokenCount")
            .and_then(|v| v.as_u64())
            .unwrap_or(0) as u32;
        let thought = usage
            .get("thoughtsTokenCount")
            .and_then(|v| v.as_u64())
            .unwrap_or(0) as u32;
        let output = usage
            .get("candidatesTokenCount")
            .and_then(|v| v.as_u64())
            .unwrap_or(0) as u32;
        if prompt > 0 || thought > 0 || output > 0 {
            chunk.usage = Some((prompt, thought, output));
        }
    }

    Some(chunk)
}

/// Byte-level SSE line extractor that is safe across multi-byte UTF-8 chunk boundaries
/// (critical for Vietnamese text and emojis).
pub struct ByteSseLineReader {
    buf: Vec<u8>,
}

impl ByteSseLineReader {
    pub fn new() -> Self {
        Self {
            buf: Vec::with_capacity(4096),
        }
    }

    pub fn push_bytes(&mut self, bytes: &[u8]) -> Vec<String> {
        self.buf.extend_from_slice(bytes);
        let mut lines = Vec::new();
        while let Some(pos) = self.buf.iter().position(|&b| b == b'\n') {
            let mut line_bytes: Vec<u8> = self.buf.drain(..=pos).collect();
            if line_bytes.last() == Some(&b'\n') {
                line_bytes.pop();
            }
            if line_bytes.last() == Some(&b'\r') {
                line_bytes.pop();
            }
            lines.push(String::from_utf8_lossy(&line_bytes).into_owned());
        }
        lines
    }

    pub fn flush_remaining(&mut self) -> Option<String> {
        if self.buf.is_empty() {
            return None;
        }
        let mut line_bytes = std::mem::take(&mut self.buf);
        if line_bytes.last() == Some(&b'\n') {
            line_bytes.pop();
        }
        if line_bytes.last() == Some(&b'\r') {
            line_bytes.pop();
        }
        Some(String::from_utf8_lossy(&line_bytes).into_owned())
    }
}

#[derive(Default)]
struct SseEventBuffer {
    data: String,
    has_data: bool,
}

impl SseEventBuffer {
    fn push_line(&mut self, line: &str) -> Option<String> {
        if line.is_empty() {
            return self.take();
        }
        if let Some(data) = line.strip_prefix("data:") {
            if self.has_data {
                self.data.push('\n');
            }
            self.data.push_str(data.strip_prefix(' ').unwrap_or(data));
            self.has_data = true;
        }
        None
    }

    fn take(&mut self) -> Option<String> {
        if !self.has_data {
            return None;
        }
        self.has_data = false;
        Some(std::mem::take(&mut self.data))
    }
}

fn dispatch_sse_event(
    data: &str,
    full_thought: &mut String,
    full_text: &mut String,
    callback: &dyn StreamCallback,
) {
    let data_trimmed = data.trim();
    if data_trimmed.is_empty() || data_trimmed == "[DONE]" {
        return;
    }
    if let Some(parsed) = parse_sse_json_payload(data_trimmed) {
        if !parsed.thought_delta.is_empty() {
            full_thought.push_str(&parsed.thought_delta);
            callback.on_thought_delta(parsed.thought_delta);
        }
        if !parsed.text_delta.is_empty() {
            full_text.push_str(&parsed.text_delta);
            callback.on_text_delta(parsed.text_delta);
        }
        if let Some((p, th, o)) = parsed.usage {
            callback.on_usage(p, th, o);
        }
    }
}

pub fn parse_models_response(value: &Value) -> Vec<String> {
    let Some(models) = value.get("models").and_then(Value::as_array) else {
        return Vec::new();
    };

    let mut ids = Vec::new();
    for item in models {
        let supports_generate = item
            .get("supportedGenerationMethods")
            .and_then(Value::as_array)
            .is_some_and(|methods| {
                methods
                    .iter()
                    .any(|method| method.as_str() == Some("generateContent"))
            });
        if !supports_generate {
            continue;
        }

        let Some(name) = item.get("name").and_then(Value::as_str) else {
            continue;
        };
        let id = name.trim().trim_start_matches("models/");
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
    api_key: &str,
) -> Result<Vec<String>, OpenMiniError> {
    let response = client
        .get(format!("{DEFAULT_BASE_URL}/v1beta/models"))
        .header("x-goog-api-key", api_key.trim())
        .timeout(std::time::Duration::from_secs(15))
        .send()
        .await
        .map_err(|error| OpenMiniError::Network {
            details: format!("Không thể tải Gemini model catalog: {error}"),
        })?;

    let status = response.status();
    let body = response.text().await.unwrap_or_default();
    if !status.is_success() {
        let details = serde_json::from_str::<Value>(&body)
            .ok()
            .and_then(|value| {
                value
                    .pointer("/error/message")
                    .and_then(Value::as_str)
                    .map(str::to_string)
            })
            .unwrap_or_else(|| body.chars().take(320).collect());
        return Err(OpenMiniError::Api {
            status: status.as_u16(),
            details,
        });
    }

    let value: Value = serde_json::from_str(&body).map_err(|error| OpenMiniError::Network {
        details: format!("Gemini model catalog trả JSON không hợp lệ: {error}"),
    })?;
    Ok(parse_models_response(&value))
}

pub async fn stream_generate_content(
    client: &reqwest::Client,
    history: &[ChatMessage],
    config: &GenerationSettings,
    callback: &dyn StreamCallback,
    mut cancel_rx: watch::Receiver<bool>,
) -> Result<StreamOutcome, OpenMiniError> {
    let base = normalize_base_url(&config.base_url)?;
    let payload = build_request_body(history, config)?;
    let model = config.model.trim().trim_start_matches("models/");
    let url = format!("{base}/v1beta/models/{model}:streamGenerateContent?alt=sse");

    let request = client
        .post(&url)
        .header("x-goog-api-key", config.api_key.trim())
        .header("Content-Type", "application/json")
        .json(&payload);

    // Cancellation must also work while waiting for response headers, not only during SSE reads.
    let response = tokio::select! {
        cancel_result = cancel_rx.wait_for(|cancelled| *cancelled) => {
            if cancel_result.is_ok() {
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
            result.map_err(|e| OpenMiniError::Network {
                details: format!("Không thể kết nối Gemini API: {e}"),
            })?
        }
    };

    let status = response.status();
    if !status.is_success() {
        let err_body = response.text().await.unwrap_or_default();
        let detail = serde_json::from_str::<Value>(&err_body)
            .ok()
            .and_then(|v| {
                v.pointer("/error/message")
                    .and_then(|m| m.as_str())
                    .map(String::from)
            })
            .unwrap_or_else(|| err_body.chars().take(300).collect());
        return Err(OpenMiniError::Api {
            status: status.as_u16(),
            details: detail,
        });
    }

    let mut full_thought = String::new();
    let mut full_text = String::new();
    let mut reader = ByteSseLineReader::new();
    let mut event_buffer = SseEventBuffer::default();
    let mut byte_stream = response.bytes_stream();

    loop {
        tokio::select! {
            cancel_result = cancel_rx.wait_for(|cancelled| *cancelled) => {
                if cancel_result.is_ok() {
                    return Ok(StreamOutcome {
                        full_thought,
                        full_text,
                        cancelled: true,
                    });
                }
                return Err(OpenMiniError::Network {
                    details: "Kênh hủy stream đã đóng ngoài dự kiến.".to_string(),
                });
            }
            next_item = byte_stream.next() => {
                match next_item {
                    Some(Ok(bytes)) => {
                        for line in reader.push_bytes(&bytes) {
                            if let Some(data) = event_buffer.push_line(&line) {
                                dispatch_sse_event(&data, &mut full_thought, &mut full_text, callback);
                            }
                        }
                    }
                    Some(Err(e)) => {
                        return Err(OpenMiniError::Network {
                            details: format!("Lỗi đọc stream: {e}"),
                        });
                    }
                    None => {
                        if let Some(last_line) = reader.flush_remaining() {
                            if let Some(data) = event_buffer.push_line(&last_line) {
                                dispatch_sse_event(&data, &mut full_thought, &mut full_text, callback);
                            }
                        }
                        if let Some(data) = event_buffer.take() {
                            dispatch_sse_event(&data, &mut full_thought, &mut full_text, callback);
                        }
                        break;
                    }
                }
            }
        }
    }

    Ok(StreamOutcome {
        full_thought,
        full_text,
        cancelled: false,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::ThinkingLevel;

    fn sample_settings(mode: ThinkingMode) -> GenerationSettings {
        GenerationSettings {
            api_key: "test-key".into(),
            base_url: "".into(),
            model: "gemini-2.5-flash".into(),
            system_instruction: "Be concise".into(),
            temperature: 0.7,
            top_p: 0.95,
            top_k: 40,
            max_output_tokens: 4096,
            thinking_mode: mode,
            thinking_level: ThinkingLevel::High,
            thinking_budget: 2048,
            include_thoughts: true,
            enable_google_search: true,
        }
    }

    #[test]
    fn base_url_defaults_to_google_https_endpoint() {
        assert_eq!(normalize_base_url("  ").unwrap(), DEFAULT_BASE_URL);
    }

    #[test]
    fn base_url_rejects_plain_http_and_embedded_credentials() {
        assert!(normalize_base_url("http://example.com").is_err());
        assert!(normalize_base_url("https://user:pass@example.com").is_err());
        assert!(normalize_base_url("https://example.com?key=leak").is_err());
        assert!(normalize_base_url("https://example.com/path").is_err());
    }

    #[test]
    fn base_url_accepts_custom_https_endpoint() {
        assert_eq!(
            normalize_base_url("https://api.example.com/").unwrap(),
            "https://api.example.com"
        );
    }

    #[test]
    fn model_validation_rejects_path_traversal_and_unsupported_gemini_3_budget() {
        let mut unsafe_model = sample_settings(ThinkingMode::Dynamic);
        unsafe_model.model = "../other-model".into();
        assert!(build_request_body(&[], &unsafe_model).is_err());

        let mut unsupported = sample_settings(ThinkingMode::Off);
        unsupported.model = "gemini-3.1-pro-preview".into();
        assert!(build_request_body(&[], &unsupported).is_err());
    }

    #[test]
    fn thinking_level_excludes_budget() {
        let cfg = sample_settings(ThinkingMode::Level);
        let body = build_request_body(&[], &cfg).unwrap();
        let tc = body.pointer("/generationConfig/thinkingConfig").unwrap();
        assert_eq!(tc.get("thinkingLevel").unwrap(), "high");
        assert!(tc.get("thinkingBudget").is_none());
        assert_eq!(tc.get("includeThoughts").unwrap(), true);
    }

    #[test]
    fn thinking_budget_excludes_level() {
        let cfg = sample_settings(ThinkingMode::Budget);
        let body = build_request_body(&[], &cfg).unwrap();
        let tc = body.pointer("/generationConfig/thinkingConfig").unwrap();
        assert_eq!(tc.get("thinkingBudget").unwrap(), 2048);
        assert!(tc.get("thinkingLevel").is_none());
    }

    #[test]
    fn thinking_off_omits_include_thoughts() {
        let cfg = sample_settings(ThinkingMode::Off);
        let body = build_request_body(&[], &cfg).unwrap();
        let tc = body.pointer("/generationConfig/thinkingConfig").unwrap();
        assert_eq!(tc.get("thinkingBudget").unwrap(), 0);
        assert!(tc.get("includeThoughts").is_none());
        assert!(tc.get("thinkingLevel").is_none());
    }

    #[test]
    fn thinking_dynamic_omits_level_and_budget() {
        let cfg = sample_settings(ThinkingMode::Dynamic);
        let body = build_request_body(&[], &cfg).unwrap();
        let tc = body.pointer("/generationConfig/thinkingConfig").unwrap();
        assert_eq!(tc.get("includeThoughts").unwrap(), true);
        assert!(tc.get("thinkingLevel").is_none());
        assert!(tc.get("thinkingBudget").is_none());
    }

    #[test]
    fn sse_event_buffer_joins_multiple_data_lines() {
        let mut event = SseEventBuffer::default();
        assert!(event.push_line(r#"data: {"value": "hello", "#).is_none());
        assert!(event.push_line(r#"data: "count": 2}"#).is_none());
        let payload = event.push_line("").unwrap();
        assert_eq!(payload, "{\"value\": \"hello\", \n\"count\": 2}");
        assert!(event.take().is_none());
    }

    #[test]
    fn model_catalog_parser_keeps_only_generate_content_models() {
        let value = json!({
            "models": [
                {
                    "name": "models/gemini-4-hydrogen",
                    "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                    "name": "models/text-embedding-004",
                    "supportedGenerationMethods": ["embedContent"]
                },
                {
                    "name": "models/gemini-4-hydrogen",
                    "supportedGenerationMethods": ["generateContent"]
                }
            ]
        });
        assert_eq!(
            parse_models_response(&value),
            vec!["gemini-4-hydrogen".to_string()]
        );
    }

    #[test]
    fn sse_parser_separates_thought_and_text() {
        let raw = r#"{"candidates":[{"content":{"parts":[{"text":"Step 1","thought":true},{"text":"Hello!"}]}}],"usageMetadata":{"promptTokenCount":12,"thoughtsTokenCount":34,"candidatesTokenCount":56}}"#;
        let parsed = parse_sse_json_payload(raw).unwrap();
        assert_eq!(parsed.thought_delta, "Step 1");
        assert_eq!(parsed.text_delta, "Hello!");
        assert_eq!(parsed.usage, Some((12, 34, 56)));
    }

    #[test]
    fn sse_byte_splitter_handles_split_vietnamese_utf8() {
        let full = format!("data: {}\r\n", r#"{"text":"Tiếng Việt mượt mà 🚀"}"#);
        let split_at = full
            .as_bytes()
            .iter()
            .position(|byte| *byte == 0xE1)
            .unwrap()
            + 1;
        let mut reader = ByteSseLineReader::new();
        assert!(reader.push_bytes(&full.as_bytes()[..split_at]).is_empty());
        let lines = reader.push_bytes(&full.as_bytes()[split_at..]);
        assert_eq!(lines.len(), 1);
        assert_eq!(
            lines[0],
            format!("data: {}", r#"{"text":"Tiếng Việt mượt mà 🚀"}"#)
        );
    }

    #[test]
    fn sse_byte_splitter_flushes_crlf_and_unterminated_final_line() {
        let mut reader = ByteSseLineReader::new();
        assert_eq!(reader.push_bytes(b"data: first\r\n"), vec!["data: first"]);
        assert_eq!(reader.push_bytes(b"data: last\r"), Vec::<String>::new());
        assert_eq!(reader.flush_remaining().as_deref(), Some("data: last"));
    }
}
