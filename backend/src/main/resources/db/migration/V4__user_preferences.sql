CREATE TABLE user_preferences (
    username varchar(255) PRIMARY KEY,
    theme varchar(10) NOT NULL DEFAULT 'light' CHECK (theme IN ('light', 'dark')),
    layout varchar(12) NOT NULL DEFAULT 'comfortable' CHECK (layout IN ('comfortable', 'compact'))
);
