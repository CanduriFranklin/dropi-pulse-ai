# DropiPulse AI — COD Campaign & Delivery Risk Auditor

Multi-agent AI system for **Cash-on-Delivery (COD)** e-commerce operations on **Dropi**, built with **Kotlin**, **Spring Boot**, **Apache Kafka**, **Java 25 Virtual Threads**, **PostgreSQL 18**, **IBM watsonx (`ibm/granite-4-h-small`)**, and the **Dropi MCP Server** (`[https://mcp.dropi.co/mcp](https://mcp.dropi.co/mcp)`).

---

## Architecture & Multi-Agent Pipeline

1. **MCP Read-Only Logistics Gateway (`DropiMcpClientAdapter` & `DropiContextEnricherService`)**
   - Strictly enforces read-only catalog and shipping queries (`search_products`, `get_product_details`, `check_inventory`, `calculate_shipping`, `get_order_status`, `list_orders`, `get_cities`, `get_carriers`, `get_wallet_balance`).
   - Blocks economic order mutations (`create_order`, `cancel_order`, `update_order`, `delete_order`) and stores zero buyer PII.

2. **Agent 1 — Event-Driven COD Order Auditor (`EventDrivenOrderAuditUseCase`)**
   - Consumes order events asynchronously from Apache Kafka topic `dropi.orders.audit-requested` using Java Virtual Threads (`Executors.newVirtualThreadPerTaskExecutor()`).
   - Evaluates net unit margin in USD (`salePrice - supplierCost - shippingCost - adSpend`), buyer delivery rate, and MCP shipping context to classify risk (`LOW`, `MEDIUM`, `HIGH`) and recommend operational actions (`APPROVE_DISPATCH`, `VERIFY_WHATSAPP_FIRST`, `HOLD_OR_PAUSE_CAMPAIGN`).
   - Persists deterministic + AI-reasoned verdicts idempotently into PostgreSQL 18 (`order_audit_verdicts`).

3. **Agent 2 — Verdict Enricher Agent (`VerdictEnricherAgentUseCase`)**
   - Audits recent verdicts stored in PostgreSQL 18, validates rule-to-risk coherence, computes a calibrated `confidenceScore` (`0.10`–`0.99`), and generates executive cash-impact notes via **IBM watsonx (`ibm/granite-4-h-small`)** logged in `agent_interaction_logs`.

4. **Agent 3 — Strategic COD Chat Advisor (`ChatAdvisorAgentUseCase`)**
   - Aggregates historical verdicts by campaign (`LOW` / `MEDIUM` / `HIGH`, average USD net margin, and delivery percentage) so sellers can query portfolio risk and budget allocation in natural language with grounded metrics.

---

## Environment Variables (Zero Hardcoded Secrets)

powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/dropi_pulse_db"
$env:DB_USER = "postgres"
$env:DB_PASSWORD = "<YOUR_POSTGRES_PASSWORD>"
$env:KAFKA_BOOTSTRAP_SERVERS = "localhost:9092"
$env:WATSONX_API_KEY = "<YOUR_IBM_WATSONX_API_KEY>"
$env:WATSONX_ENDPOINT = "[https://us-south.ml.cloud.ibm.com](https://us-south.ml.cloud.ibm.com)"
$env:WATSONX_PROJECT_ID = "<YOUR_WATSONX_PROJECT_ID>"
$env:WATSONX_MODEL_ID = "ibm/granite-4-h-small"
$env:DROPI_MCP_TOKEN = "<OPTIONAL_DROPI_MCP_BEARER_TOKEN>"


---

## Database Schema & Local Execution

1. **Initialize PostgreSQL 18 schema:**
   powershell
   psql -U postgres -h localhost -p 5432 -d dropi_pulse_db -f sql/02_agent_interaction_logs.sql
   

2. **Run test suite:**
   powershell
   gradle test
   

3. **Start the Spring Boot service:**
   powershell
   gradle bootRun
   

---

## REST API Endpoints

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `GET` | `/api/v1/hackathon/mcp-tools` | Lists allowed read-only Dropi MCP tools |
| `POST` | `/api/v1/hackathon/audit-demo` | Synchronous parallel batch COD audit |
| `POST` | `/api/v1/hackathon/kafka-audit-demo` | Publishes COD audit events to Kafka (`Agent 1`) |
| `GET` | `/api/v1/hackathon/verdicts?limit=10` | Retrieves persisted audit verdicts from PostgreSQL 18 |
| `POST` | `/api/v1/hackathon/enrich-recent?limit=5` | Enriches recent verdicts with `ibm/granite-4-h-small` (`Agent 2`) |
| `POST` | `/api/v1/hackathon/chat-advisor` | Answers strategic COD portfolio questions (`Agent 3`) |
