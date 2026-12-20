-- Adds the cookies table to the database to enable the 2fa skip
CREATE TABLE "Cookies" (
    id         UUID PRIMARY KEY,
    username   TEXT   NOT NULL,
    token      TEXT   NOT NULL,   -- should be encrypted(and is)
    expiration BIGINT NOT NULL,   -- epoch seconds
    useragent  TEXT   NOT NULL
);

CREATE INDEX Cookies_username_idx ON "Cookies" (username);
