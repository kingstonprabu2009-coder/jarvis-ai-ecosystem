CREATE TABLE IF NOT EXISTS daily_neuron_usage (
  user_id TEXT NOT NULL,
  day TEXT NOT NULL,
  actual_neurons INTEGER NOT NULL DEFAULT 0,
  reserved_neurons INTEGER NOT NULL DEFAULT 0,
  audio_seconds REAL NOT NULL DEFAULT 0,
  input_tokens INTEGER NOT NULL DEFAULT 0,
  output_tokens INTEGER NOT NULL DEFAULT 0, estimated_token_requests INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL,
  PRIMARY KEY (user_id, day)
);
