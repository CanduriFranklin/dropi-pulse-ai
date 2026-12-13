CREATE TABLE IF NOT EXISTS public.agent_interaction_logs (
    id BIGSERIAL PRIMARY KEY,
    interaction_id VARCHAR(64) NOT NULL UNIQUE,
    idempotency_key VARCHAR(160) NOT NULL UNIQUE,
    agent_name VARCHAR(64) NOT NULL,
    order_id VARCHAR(64),
    campaign_id VARCHAR(128),
    request_payload TEXT NOT NULL,
    response_payload TEXT NOT NULL,
    confidence_score NUMERIC(4,3) NOT NULL CHECK (confidence_score >= 0.000 AND confidence_score <= 1.000),
    confidence_reason VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_agent_interaction_logs_agent_created
    ON public.agent_interaction_logs (agent_name, created_at DESC);
