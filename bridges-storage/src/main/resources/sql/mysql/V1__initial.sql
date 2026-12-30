CREATE TABLE players (
    uuid CHAR(36) PRIMARY KEY,
    username VARCHAR(16) NOT NULL,
    first_seen BIGINT NOT NULL,
    last_seen BIGINT NOT NULL,
    coins BIGINT NOT NULL DEFAULT 0 CHECK (coins >= 0),
    experience BIGINT NOT NULL DEFAULT 0,
    level INT NOT NULL DEFAULT 1,
    selected_kit VARCHAR(48),
    language VARCHAR(8) NOT NULL,
    last_win_day VARCHAR(10) NOT NULL DEFAULT ''
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_players_username ON players (username);
CREATE INDEX idx_players_level ON players (level);

CREATE TABLE player_statistics (
    uuid CHAR(36) PRIMARY KEY,
    wins BIGINT NOT NULL DEFAULT 0,
    losses BIGINT NOT NULL DEFAULT 0,
    kills BIGINT NOT NULL DEFAULT 0,
    deaths BIGINT NOT NULL DEFAULT 0,
    assists BIGINT NOT NULL DEFAULT 0,
    matches BIGINT NOT NULL DEFAULT 0,
    bridges_crossed BIGINT NOT NULL DEFAULT 0,
    blocks_placed BIGINT NOT NULL DEFAULT 0,
    blocks_mined BIGINT NOT NULL DEFAULT 0,
    ores_mined BIGINT NOT NULL DEFAULT 0,
    damage_dealt BIGINT NOT NULL DEFAULT 0,
    damage_received BIGINT NOT NULL DEFAULT 0,
    playtime BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_statistics_wins ON player_statistics (wins);
CREATE INDEX idx_statistics_kills ON player_statistics (kills);

CREATE TABLE player_kits (
    uuid CHAR(36) NOT NULL,
    kit VARCHAR(48) NOT NULL,
    expires_at BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (uuid, kit),
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE player_cosmetics (
    uuid CHAR(36) NOT NULL,
    cosmetic VARCHAR(48) NOT NULL,
    acquired_at BIGINT NOT NULL,
    PRIMARY KEY (uuid, cosmetic),
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE player_settings (
    uuid CHAR(36) NOT NULL,
    setting VARCHAR(48) NOT NULL,
    setting_value VARCHAR(128) NOT NULL,
    PRIMARY KEY (uuid, setting),
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE economy_transactions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_key VARCHAR(190) NOT NULL UNIQUE,
    uuid CHAR(36) NOT NULL,
    amount BIGINT NOT NULL,
    balance_after BIGINT NOT NULL,
    reason VARCHAR(64) NOT NULL,
    created_at BIGINT NOT NULL,
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_transactions_player ON economy_transactions (uuid, created_at);

CREATE TABLE matches (
    match_id VARCHAR(36) PRIMARY KEY,
    arena VARCHAR(48) NOT NULL,
    map VARCHAR(48) NOT NULL,
    mode VARCHAR(48) NOT NULL,
    started_at BIGINT NOT NULL,
    ended_at BIGINT NOT NULL,
    winner_team INT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_matches_ended ON matches (ended_at);

CREATE TABLE match_participants (
    match_id VARCHAR(36) NOT NULL,
    uuid CHAR(36) NOT NULL,
    team INT NOT NULL,
    kit VARCHAR(48),
    won INT NOT NULL,
    kills INT NOT NULL,
    deaths INT NOT NULL,
    assists INT NOT NULL,
    coins BIGINT NOT NULL,
    PRIMARY KEY (match_id, uuid),
    FOREIGN KEY (match_id) REFERENCES matches (match_id),
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_participants_player ON match_participants (uuid);

CREATE TABLE match_events (
    match_id VARCHAR(36) NOT NULL,
    sequence INT NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    actor VARCHAR(36),
    target VARCHAR(36),
    seconds INT NOT NULL,
    PRIMARY KEY (match_id, sequence),
    FOREIGN KEY (match_id) REFERENCES matches (match_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE achievements (
    id VARCHAR(48) PRIMARY KEY,
    statistic VARCHAR(32) NOT NULL,
    target BIGINT NOT NULL,
    reward BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE player_achievements (
    uuid CHAR(36) NOT NULL,
    achievement VARCHAR(48) NOT NULL,
    unlocked_at BIGINT NOT NULL,
    PRIMARY KEY (uuid, achievement),
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE quests (
    id VARCHAR(48) PRIMARY KEY,
    period VARCHAR(8) NOT NULL,
    statistic VARCHAR(32) NOT NULL,
    target BIGINT NOT NULL,
    reward BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE player_quests (
    uuid CHAR(36) NOT NULL,
    quest VARCHAR(48) NOT NULL,
    period_key VARCHAR(10) NOT NULL,
    progress BIGINT NOT NULL DEFAULT 0,
    claimed INT NOT NULL DEFAULT 0,
    PRIMARY KEY (uuid, quest),
    FOREIGN KEY (uuid) REFERENCES players (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
