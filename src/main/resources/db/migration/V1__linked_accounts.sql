CREATE TABLE linked_account (
    code_id     uuid PRIMARY KEY,
    discord_id  bigint      NOT NULL,
    player_id   uuid        NOT NULL,
    linked_at   timestamptz NOT NULL DEFAULT now(),
    unlinked_at timestamptz,
    CHECK (unlinked_at >= linked_at)
);
CREATE UNIQUE INDEX linked_account_discord ON linked_account (discord_id) WHERE unlinked_at IS NULL;
CREATE UNIQUE INDEX linked_account_player ON linked_account (player_id) WHERE unlinked_at IS NULL;
COMMENT ON TABLE linked_account IS 'A Discord account and the player it belongs to, kept after the link is removed';
COMMENT ON COLUMN linked_account.code_id IS 'The id of the code they linked with, in the game''s discord_link_code';
COMMENT ON COLUMN linked_account.player_id IS 'The player''s id in the game''s player table';
COMMENT ON COLUMN linked_account.unlinked_at IS 'When the link was removed, or null if it still stands';
