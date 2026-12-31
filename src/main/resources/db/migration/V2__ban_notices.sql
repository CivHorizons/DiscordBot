CREATE TABLE ban_notice (
    ban_id     uuid,
    discord_id bigint,
    sent_at    timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (ban_id, discord_id)
);
COMMENT ON TABLE ban_notice IS 'A message telling a Discord account about a ban';
COMMENT ON COLUMN ban_notice.ban_id IS 'The ban''s id in the game''s player_ban';
COMMENT ON COLUMN ban_notice.sent_at IS 'When it was sent, even if the account doesn''t accept messages';
