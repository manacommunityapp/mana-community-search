CREATE TABLE IF NOT EXISTS search_index (
    id              BIGSERIAL PRIMARY KEY,
    community_id    BIGINT       NOT NULL,
    module          VARCHAR(60)  NOT NULL,
    entity_id       VARCHAR(100) NOT NULL,
    title           VARCHAR(500) NOT NULL,
    subtitle        VARCHAR(500),
    description     TEXT,
    tags            TEXT,
    image_url       VARCHAR(1000),
    deep_link_type  VARCHAR(60)  NOT NULL,
    deep_link_id    VARCHAR(100) NOT NULL,
    visibility      VARCHAR(30)  NOT NULL DEFAULT 'COMMUNITY',
    owner_user_id   BIGINT,
    metadata        TEXT,
    search_vector   TSVECTOR,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    indexed_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_search_community_module_entity UNIQUE (community_id, module, entity_id)
);

CREATE INDEX IF NOT EXISTS idx_search_index_community_active ON search_index (community_id, is_active, visibility);
CREATE INDEX IF NOT EXISTS idx_search_index_vector ON search_index USING GIN (search_vector);

CREATE OR REPLACE FUNCTION search_index_vector_trigger() RETURNS trigger AS $$
BEGIN
    NEW.search_vector :=
        setweight(to_tsvector('english', coalesce(NEW.title, '')), 'A') ||
        setweight(to_tsvector('english', coalesce(NEW.subtitle, '')), 'B') ||
        setweight(to_tsvector('english', coalesce(NEW.tags, '')), 'B') ||
        setweight(to_tsvector('english', coalesce(NEW.description, '')), 'C');
    RETURN NEW;
END
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_search_index_vector ON search_index;
CREATE TRIGGER trg_search_index_vector
    BEFORE INSERT OR UPDATE ON search_index
    FOR EACH ROW EXECUTE FUNCTION search_index_vector_trigger();
