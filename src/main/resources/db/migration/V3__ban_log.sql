CREATE TABLE ban_log (
    started_at timestamptz NOT NULL
);
COMMENT ON TABLE ban_log IS 'The public ban log, in a single row';
COMMENT ON COLUMN ban_log.started_at IS 'Bans given before this aren''t in the log';
INSERT INTO ban_log (started_at) VALUES (now());

CREATE TABLE ban_log_entry (
    ban_id     uuid PRIMARY KEY,
    message_id bigint  NOT NULL,
    shows_lift boolean NOT NULL
);
COMMENT ON TABLE ban_log_entry IS 'A message about a ban in the public ban log';
COMMENT ON COLUMN ban_log_entry.ban_id IS 'The ban''s id in the game''s player_ban';
COMMENT ON COLUMN ban_log_entry.shows_lift IS 'Whether the message says that the ban was lifted';
