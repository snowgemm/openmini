use crate::{
    ChatMessage, ConversationSummary, OpenMiniError, Preset, ThinkingLevel, ThinkingMode,
    DEFAULT_CONVERSATION_TITLE,
};
use rusqlite::{params, Connection, OptionalExtension};
use std::sync::Mutex;
use std::time::{SystemTime, UNIX_EPOCH};
use uuid::Uuid;

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn mode_to_str(m: &ThinkingMode) -> &'static str {
    match m {
        ThinkingMode::Dynamic => "dynamic",
        ThinkingMode::Level => "level",
        ThinkingMode::Budget => "budget",
        ThinkingMode::Off => "off",
    }
}

fn str_to_mode(s: &str) -> ThinkingMode {
    match s {
        "level" => ThinkingMode::Level,
        "budget" => ThinkingMode::Budget,
        "off" => ThinkingMode::Off,
        _ => ThinkingMode::Dynamic,
    }
}

fn level_to_str(l: &ThinkingLevel) -> &'static str {
    match l {
        ThinkingLevel::Minimal => "minimal",
        ThinkingLevel::Low => "low",
        ThinkingLevel::Medium => "medium",
        ThinkingLevel::High => "high",
    }
}

fn str_to_level(s: &str) -> ThinkingLevel {
    match s {
        "minimal" => ThinkingLevel::Minimal,
        "low" => ThinkingLevel::Low,
        "high" => ThinkingLevel::High,
        _ => ThinkingLevel::Medium,
    }
}

pub struct Storage {
    conn: Mutex<Connection>,
}

impl Storage {
    pub fn open(db_path: &str) -> Result<Self, OpenMiniError> {
        let conn = Connection::open(db_path).map_err(|e| OpenMiniError::Storage {
            details: format!("Cannot open SQLite DB: {e}"),
        })?;
        conn.execute_batch(
            "
            PRAGMA journal_mode = WAL;
            PRAGMA synchronous = NORMAL;
            PRAGMA busy_timeout = 5000;
            PRAGMA foreign_keys = ON;
            CREATE TABLE IF NOT EXISTS conversations (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS messages (
                id TEXT PRIMARY KEY,
                conversation_id TEXT NOT NULL,
                role TEXT NOT NULL,
                thought TEXT NOT NULL DEFAULT '',
                content TEXT NOT NULL,
                model TEXT NOT NULL DEFAULT '',
                created_at_ms INTEGER NOT NULL,
                FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE CASCADE
            );
            CREATE INDEX IF NOT EXISTS idx_messages_conv_time
                ON messages(conversation_id, created_at_ms);
            CREATE TABLE IF NOT EXISTS presets (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                description TEXT NOT NULL DEFAULT '',
                model TEXT NOT NULL,
                system_instruction TEXT NOT NULL DEFAULT '',
                temperature REAL NOT NULL DEFAULT 0.7,
                thinking_mode TEXT NOT NULL DEFAULT 'dynamic',
                thinking_level TEXT NOT NULL DEFAULT 'medium',
                thinking_budget INTEGER NOT NULL DEFAULT 4096,
                include_thoughts INTEGER NOT NULL DEFAULT 1,
                enable_google_search INTEGER NOT NULL DEFAULT 0
            );
            ",
        )
        .map_err(|e| OpenMiniError::Storage {
            details: format!("Schema init failed: {e}"),
        })?;

        let storage = Self {
            conn: Mutex::new(conn),
        };
        storage.seed_default_presets_if_empty()?;
        Ok(storage)
    }

    fn lock_conn(&self) -> Result<std::sync::MutexGuard<'_, Connection>, OpenMiniError> {
        self.conn.lock().map_err(|_| OpenMiniError::Storage {
            details: "SQLite connection lock poisoned".to_string(),
        })
    }

    fn seed_default_presets_if_empty(&self) -> Result<(), OpenMiniError> {
        let count: i64 = {
            let conn = self.lock_conn()?;
            conn.query_row("SELECT COUNT(*) FROM presets", [], |r| r.get(0))
                .unwrap_or(0)
        };
        if count == 0 {
            let defaults = vec![
                Preset {
                    id: "preset_balanced".into(),
                    name: "Cân bằng (Flash)".into(),
                    description: "Nhanh, bật Thinking tự động & hiển thị suy luận.".into(),
                    model: "gemini-3.8-flash".into(),
                    system_instruction: "Trả lời ngắn gọn, rõ ràng và trung thực bằng tiếng Việt.".into(),
                    temperature: 0.7,
                    thinking_mode: ThinkingMode::Dynamic,
                    thinking_level: ThinkingLevel::Medium,
                    thinking_budget: 4096,
                    include_thoughts: true,
                    enable_google_search: false,
                },
                Preset {
                    id: "preset_deep_think".into(),
                    name: "Suy luận sâu (Pro)".into(),
                    description: "Dành cho code, toán và phân tích kỹ thuật phức tạp.".into(),
                    model: "gemini-3.1-pro".into(),
                    system_instruction: "Bạn là kỹ sư phần mềm cao cấp. Phân tích kỹ trước khi kết luận và kiểm tra mọi giả định.".into(),
                    temperature: 0.4,
                    thinking_mode: ThinkingMode::Level,
                    thinking_level: ThinkingLevel::High,
                    thinking_budget: 4096,
                    include_thoughts: true,
                    enable_google_search: false,
                },
                Preset {
                    id: "preset_fast_no_think".into(),
                    name: "Siêu tốc (Tắt Thinking)".into(),
                    description: "Phản hồi tức thì cho câu hỏi ngắn và dịch thuật.".into(),
                    model: "gemini-2.5-flash".into(),
                    system_instruction: "Trả lời trực tiếp, súc tích nhất có thể.".into(),
                    temperature: 0.5,
                    thinking_mode: ThinkingMode::Level,
                    thinking_level: ThinkingLevel::Minimal,
                    thinking_budget: 0,
                    include_thoughts: false,
                    enable_google_search: false,
                },
            ];
            for p in defaults {
                self.save_preset(&p)?;
            }
        }
        // Keep built-in presets compatible with current Gemini model access.
        {
            let conn = self.lock_conn()?;
            conn.execute(
                "UPDATE presets
                 SET model = CASE
                     WHEN id = 'preset_deep_think' THEN 'gemini-3.1-pro'
                     ELSE 'gemini-3.8-flash'
                 END,
                 thinking_mode = CASE
                     WHEN thinking_mode IN ('budget', 'off') THEN 'level'
                     ELSE thinking_mode
                 END,
                 thinking_level = CASE
                     WHEN thinking_mode = 'off' THEN 'minimal'
                     WHEN thinking_mode = 'budget' THEN 'high'
                     ELSE thinking_level
                 END,
                 thinking_budget = 0
                 WHERE id IN ('preset_balanced', 'preset_deep_think', 'preset_fast_no_think')
                   AND model LIKE 'gemini-2.5%'",
                [],
            )
            .map_err(|e| OpenMiniError::Storage {
                details: format!("Preset model migration failed: {e}"),
            })?;
        }
        Ok(())
    }

    pub fn list_conversations(&self) -> Result<Vec<ConversationSummary>, OpenMiniError> {
        let conn = self.lock_conn()?;
        let mut stmt = conn
            .prepare(
                "SELECT c.id, c.title, c.updated_at_ms, COUNT(m.id)
                 FROM conversations c
                 LEFT JOIN messages m ON m.conversation_id = c.id
                 GROUP BY c.id
                 ORDER BY c.updated_at_ms DESC",
            )
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;

        let rows = stmt
            .query_map([], |row| {
                Ok(ConversationSummary {
                    id: row.get(0)?,
                    title: row.get(1)?,
                    updated_at_ms: row.get(2)?,
                    message_count: row.get::<_, i64>(3)? as u32,
                })
            })
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;

        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?);
        }
        Ok(out)
    }

    pub fn get_conversation_title(
        &self,
        conversation_id: &str,
    ) -> Result<Option<String>, OpenMiniError> {
        let conn = self.lock_conn()?;
        conn.query_row(
            "SELECT title FROM conversations WHERE id = ?1",
            params![conversation_id],
            |row| row.get(0),
        )
        .optional()
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })
    }

    pub fn create_conversation(&self, title: &str) -> Result<ConversationSummary, OpenMiniError> {
        let conn = self.lock_conn()?;
        let id = Uuid::new_v4().to_string();
        let ts = now_ms();
        let clean_title = if title.trim().is_empty() {
            DEFAULT_CONVERSATION_TITLE
        } else {
            title.trim()
        };
        conn.execute(
            "INSERT INTO conversations (id, title, updated_at_ms) VALUES (?1, ?2, ?3)",
            params![id, clean_title, ts],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;

        Ok(ConversationSummary {
            id,
            title: clean_title.to_string(),
            updated_at_ms: ts,
            message_count: 0,
        })
    }

    pub fn rename_conversation(
        &self,
        conversation_id: &str,
        title: &str,
    ) -> Result<(), OpenMiniError> {
        let conn = self.lock_conn()?;
        conn.execute(
            "UPDATE conversations SET title = ?1, updated_at_ms = ?2 WHERE id = ?3",
            params![title.trim(), now_ms(), conversation_id],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;
        Ok(())
    }

    pub fn delete_conversation(&self, conversation_id: &str) -> Result<(), OpenMiniError> {
        let conn = self.lock_conn()?;
        conn.execute(
            "DELETE FROM conversations WHERE id = ?1",
            params![conversation_id],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;
        Ok(())
    }

    pub fn insert_message(
        &self,
        conversation_id: &str,
        role: &str,
        thought: &str,
        content: &str,
        model: &str,
    ) -> Result<ChatMessage, OpenMiniError> {
        let conn = self.lock_conn()?;
        let id = Uuid::new_v4().to_string();
        let ts = now_ms();
        conn.execute(
            "INSERT INTO messages (id, conversation_id, role, thought, content, model, created_at_ms)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
            params![id, conversation_id, role, thought, content, model, ts],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;
        conn.execute(
            "UPDATE conversations SET updated_at_ms = ?1 WHERE id = ?2",
            params![ts, conversation_id],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;

        Ok(ChatMessage {
            id,
            conversation_id: conversation_id.to_string(),
            role: role.to_string(),
            thought: thought.to_string(),
            content: content.to_string(),
            model: model.to_string(),
            created_at_ms: ts,
        })
    }

    pub fn replace_trailing_model_message(
        &self,
        conversation_id: &str,
        thought: &str,
        content: &str,
        model: &str,
    ) -> Result<ChatMessage, OpenMiniError> {
        let mut conn = self.lock_conn()?;
        let tx = conn.transaction().map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;

        let last_msg: Option<(String, String)> = tx
            .query_row(
                "SELECT id, role FROM messages WHERE conversation_id = ?1 ORDER BY created_at_ms DESC, rowid DESC LIMIT 1",
                params![conversation_id],
                |row| Ok((row.get(0)?, row.get(1)?)),
            )
            .optional()
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;

        if let Some((id, role)) = last_msg {
            if role == "model" {
                tx.execute("DELETE FROM messages WHERE id = ?1", params![id])
                    .map_err(|e| OpenMiniError::Storage {
                        details: e.to_string(),
                    })?;
            }
        }

        let id = Uuid::new_v4().to_string();
        let ts = now_ms();
        tx.execute(
            "INSERT INTO messages (id, conversation_id, role, thought, content, model, created_at_ms)
             VALUES (?1, ?2, 'model', ?3, ?4, ?5, ?6)",
            params![id, conversation_id, thought, content, model, ts],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;
        tx.execute(
            "UPDATE conversations SET updated_at_ms = ?1 WHERE id = ?2",
            params![ts, conversation_id],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;
        tx.commit().map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;

        Ok(ChatMessage {
            id,
            conversation_id: conversation_id.to_string(),
            role: "model".to_string(),
            thought: thought.to_string(),
            content: content.to_string(),
            model: model.to_string(),
            created_at_ms: ts,
        })
    }

    pub fn get_messages(&self, conversation_id: &str) -> Result<Vec<ChatMessage>, OpenMiniError> {
        let conn = self.lock_conn()?;
        let mut stmt = conn
            .prepare(
                "SELECT id, conversation_id, role, thought, content, model, created_at_ms
                 FROM messages
                 WHERE conversation_id = ?1
                 ORDER BY created_at_ms ASC, rowid ASC",
            )
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;

        let rows = stmt
            .query_map(params![conversation_id], |row| {
                Ok(ChatMessage {
                    id: row.get(0)?,
                    conversation_id: row.get(1)?,
                    role: row.get(2)?,
                    thought: row.get(3)?,
                    content: row.get(4)?,
                    model: row.get(5)?,
                    created_at_ms: row.get(6)?,
                })
            })
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;

        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?);
        }
        Ok(out)
    }

    pub fn clear_messages(&self, conversation_id: &str) -> Result<(), OpenMiniError> {
        let conn = self.lock_conn()?;
        conn.execute(
            "DELETE FROM messages WHERE conversation_id = ?1",
            params![conversation_id],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;
        Ok(())
    }

    pub fn list_presets(&self) -> Result<Vec<Preset>, OpenMiniError> {
        let conn = self.lock_conn()?;
        let mut stmt = conn
            .prepare(
                "SELECT id, name, description, model, system_instruction, temperature,
                        thinking_mode, thinking_level, thinking_budget, include_thoughts, enable_google_search
                 FROM presets
                 ORDER BY rowid ASC",
            )
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;

        let rows = stmt
            .query_map([], |row| {
                Ok(Preset {
                    id: row.get(0)?,
                    name: row.get(1)?,
                    description: row.get(2)?,
                    model: row.get(3)?,
                    system_instruction: row.get(4)?,
                    temperature: row.get::<_, f64>(5)? as f32,
                    thinking_mode: str_to_mode(&row.get::<_, String>(6)?),
                    thinking_level: str_to_level(&row.get::<_, String>(7)?),
                    thinking_budget: row.get::<_, i64>(8)? as u32,
                    include_thoughts: row.get::<_, i64>(9)? != 0,
                    enable_google_search: row.get::<_, i64>(10)? != 0,
                })
            })
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;

        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?);
        }
        Ok(out)
    }

    pub fn save_preset(&self, preset: &Preset) -> Result<(), OpenMiniError> {
        let conn = self.lock_conn()?;
        let id = if preset.id.trim().is_empty() {
            Uuid::new_v4().to_string()
        } else {
            preset.id.clone()
        };
        conn.execute(
            "INSERT INTO presets (
                id, name, description, model, system_instruction, temperature,
                thinking_mode, thinking_level, thinking_budget, include_thoughts, enable_google_search
             ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)
             ON CONFLICT(id) DO UPDATE SET
                name = excluded.name,
                description = excluded.description,
                model = excluded.model,
                system_instruction = excluded.system_instruction,
                temperature = excluded.temperature,
                thinking_mode = excluded.thinking_mode,
                thinking_level = excluded.thinking_level,
                thinking_budget = excluded.thinking_budget,
                include_thoughts = excluded.include_thoughts,
                enable_google_search = excluded.enable_google_search",
            params![
                id,
                preset.name.trim(),
                preset.description.trim(),
                preset.model.trim(),
                preset.system_instruction,
                preset.temperature as f64,
                mode_to_str(&preset.thinking_mode),
                level_to_str(&preset.thinking_level),
                preset.thinking_budget as i64,
                if preset.include_thoughts { 1 } else { 0 },
                if preset.enable_google_search { 1 } else { 0 },
            ],
        )
        .map_err(|e| OpenMiniError::Storage {
            details: e.to_string(),
        })?;
        Ok(())
    }

    pub fn delete_preset(&self, preset_id: &str) -> Result<(), OpenMiniError> {
        let conn = self.lock_conn()?;
        conn.execute("DELETE FROM presets WHERE id = ?1", params![preset_id])
            .map_err(|e| OpenMiniError::Storage {
                details: e.to_string(),
            })?;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sqlite_crud_and_cascade_delete_work_end_to_end() {
        let path = format!("/tmp/openmini_test_{}.db", Uuid::new_v4());
        let storage = Storage::open(&path).unwrap();
        let presets = storage.list_presets().unwrap();
        assert!(presets.len() >= 3);

        let conv = storage.create_conversation("Test Chat").unwrap();
        storage
            .insert_message(&conv.id, "user", "", "Hi", "gemini-2.5-flash")
            .unwrap();
        storage
            .insert_message(
                &conv.id,
                "model",
                "Thinking...",
                "Hello!",
                "gemini-2.5-flash",
            )
            .unwrap();

        let msgs = storage.get_messages(&conv.id).unwrap();
        assert_eq!(msgs.len(), 2);
        assert_eq!(msgs[1].thought, "Thinking...");

        storage
            .replace_trailing_model_message(
                &conv.id,
                "Updated thought",
                "Updated answer",
                "gemini-2.5-flash",
            )
            .unwrap();
        let replaced = storage.get_messages(&conv.id).unwrap();
        assert_eq!(replaced.len(), 2);
        assert_eq!(replaced[1].content, "Updated answer");

        // Verify ON DELETE CASCADE removes child messages
        storage.delete_conversation(&conv.id).unwrap();
        assert!(storage.get_messages(&conv.id).unwrap().is_empty());

        let _ = std::fs::remove_file(&path);
        let _ = std::fs::remove_file(format!("{path}-wal"));
        let _ = std::fs::remove_file(format!("{path}-shm"));
    }
}
