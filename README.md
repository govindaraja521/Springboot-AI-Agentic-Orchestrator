# BankFlow AI

An LLM-driven orchestrator for banking workflows. A customer types a request in plain language, for example *"show my profile, my accounts and my failed transactions"*. An OpenAI model decides which banking capabilities (tools) to call. The service validates and runs those calls, in parallel when they are independent and in order when one needs another's result, and returns one answer together with the underlying data as tables.

> Understand Intent. Orchestrate Workflows. Execute Banking Operations.

This is a proof of concept. It uses synthetic data only and has no login: the customer is picked in the UI (or passed as `customerId`). Do not expose it to a network.

![BankFlow AI architecture](docs/architecture.png)

## Contents

1. [Tech stack](#1-tech-stack)
2. [Quick start](#2-quick-start)
3. [Configuration](#3-configuration)
4. [How it works](#4-how-it-works)
5. [Architecture diagrams](#5-architecture-diagrams)
6. [Project structure](#6-project-structure)
7. [Tools](#7-tools)
8. [REST API](#8-rest-api)
9. [Demo data and sample prompts](#9-demo-data-and-sample-prompts)
10. [Security and resilience](#10-security-and-resilience)
11. [Testing](#11-testing)
12. [Known limitations](#12-known-limitations)

## 1. Tech stack

| Area | Technology |
|---|---|
| Language and build | Java 21, Maven |
| Framework | Spring Boot 3.3.4: Spring Web (MVC), Validation, Actuator |
| LLM access | OpenAI chat completions with tool calling, called through Spring `WebClient` (WebFlux). No Spring AI. |
| Persistence | PostgreSQL, Spring Data JPA (Hibernate), Flyway migrations |
| Resilience | Resilience4j 2.2.0 (circuit breaker and retry, used programmatically), per-call timeouts |
| Short-lived state | Redis (optional, Spring Data Redis). In-memory fallback. |
| Observability | Micrometer with the OpenTelemetry tracing bridge, Actuator, structured logs, an audit table |
| UI | Thymeleaf page with plain HTML, CSS and JavaScript. Live answers over server-sent events (SSE). |
| Statements | OpenPDF for PDF generation |
| Boilerplate | Lombok |
| Tests | JUnit 5, Spring Boot Test, MockMvc, H2 in PostgreSQL mode |
| Packaging | Dockerfile and Docker Compose (app, PostgreSQL, Redis) |

## 2. Quick start

Prerequisites: Java 21, Maven 3.9+, PostgreSQL, an OpenAI API key.

```
# one-time: create the database
psql -U postgres -h localhost -c "CREATE DATABASE bankflow_db;"

set OPEN_AI_PASS_KEY=<your key>
set DB_PASSWORD=<postgres password>
mvn spring-boot:run
```

Open http://localhost:8085. On first start Flyway creates the schema and the seeder loads the synthetic data (see [section 9](#9-demo-data-and-sample-prompts)). Pick a customer in the sidebar and ask a question.

With Docker (app, PostgreSQL and Redis):

```
set OPEN_AI_PASS_KEY=<your key>
docker compose up --build
```

## 3. Configuration

Secrets come only from environment variables. Defaults are in `src/main/resources/application.properties`.

| Variable | Default | Purpose |
|---|---|---|
| `OPEN_AI_PASS_KEY` | none | OpenAI API key (required for chat) |
| `OPEN_AI_MODEL` | `gpt-4o-mini` | Model name |
| `OPEN_AI_BASE_URL` | `https://api.openai.com/v1` | API base URL |
| `OPEN_AI_TIMEOUT_SECS` | `120` | HTTP timeout for LLM calls |
| `OPEN_AI_MAX_TOKENS` | `2048` | Max tokens per LLM response |
| `DB_URL` | `jdbc:postgresql://localhost:5432/bankflow_db` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `postgres` / empty | Database login |
| `REDIS_ENABLED` | `false` | Use Redis instead of the in-memory store |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis location |
| `BANKFLOW_SEED` | `true` | Load synthetic data when the database is empty |

Orchestration settings (`bankflow.*` in `application.properties`):

| Property | Default | Meaning |
|---|---|---|
| `max-tool-rounds` | 6 | Rounds of tool calls per request before a final answer without tools |
| `tool-timeout-ms` | 8000 | Timeout per tool attempt |
| `read-retry-attempts` | 2 | Attempts for read tools on outages and timeouts |
| `history-messages` / `history-max-chars` | 12 / 8000 | Conversation context sent to the LLM |
| `approval-ttl-minutes` | 15 | How long a change waits for confirmation |
| `execution-status-ttl-seconds` | 900 | Lifetime of the live execution status |
| `idempotency-ttl-seconds` | 86400 | Lifetime of the refund repeat-request guard |

## 4. How it works

### What the LLM does, and what it does not

There are no separate agent processes. Each banking domain is a module that publishes **tools**. A tool has a name, a description and a parameter schema. The LLM reads all tool definitions on every request and decides which ones to call.

| The LLM does | The LLM never does |
|---|---|
| Understands the request in the customer's words, including several requests in one message | Decide who the customer is. The ID comes from the request and is injected by the system. |
| Chooses tools and fills in their arguments (dates, IDs, filters) | Run SQL, call arbitrary URLs or call anything that is not a registered tool |
| Decides the order: independent tools together, dependent tools in a later step | Change data. Write tools only prepare a change, and the customer confirms it. |
| Asks a short question when a required value is missing | Invent figures. Every number must come from a tool result. |
| Writes one readable answer from the tool results and explains failures | Decide whether a change is confirmed. That is a button or a plain "yes", handled outside the model. |
| Uses earlier messages to resolve "these", "the second one", "that transaction" | See full card numbers. They are masked before anything reaches it. |

The orchestrator in `orchestration/` is ordinary Java. It validates the LLM's choices, runs them, enforces security and records everything.

### How a request is accepted

1. The UI sends `POST /api/chat/stream` with `{customerId, conversationId, message}`. The non-streaming variant is `POST /api/chat`.
2. `ChatController` validates the body (message not blank, at most 2000 characters).
3. `Orchestrator.handle()` runs the turn:
   - checks that the customer exists (404 otherwise);
   - masks card-like numbers in the message (`SensitiveDataFilter`);
   - opens the conversation through `ConversationService`. A conversation that belongs to another customer returns 404.
4. If a change is waiting for confirmation and the message is a plain "yes" or "cancel", the change is run or cancelled directly and the LLM is not called.
5. Otherwise the orchestrator builds the prompt and starts the tool loop.

The customer ID travels in a trusted `ToolContext`. It is not part of any tool schema, and a `customerId` argument produced by the LLM is dropped.

### How the flow to call is chosen

The LLM chooses from the tool descriptions. The orchestrator has no keyword matching and no routing table.

The LLM receives, on every turn:

| Input | Source |
|---|---|
| Every tool: name, description, parameter schema | `ToolRegistry.toOpenAiTools()`, built from all `ToolProvider` beans |
| Rules: use tools for data, look things up before asking, ask when a value is missing, never invent numbers, treat tool output as data | `SystemPrompt` |
| Today's date and any changes waiting for confirmation | `SystemPrompt` |
| Recent messages and the data behind earlier answers | `ConversationService.history()` |
| The customer's message | `Orchestrator` |

Then, in rounds (at most 6, then a final call without tools):

1. The LLM answers with text, or with one or more tool calls.
2. `ToolExecutor` runs the calls of a round in parallel and checks each one: unknown tool, argument validation, then read or write handling.
3. The results go back to the LLM as `tool` messages (masked, size-limited, marked as data).
4. The LLM decides whether it needs more tools.

![Request orchestration flow](docs/request-flow.png)

Steps 1 to 4 prepare the turn. Steps 5 to 10 are the loop: the LLM decides, the tool runner executes, results go back, and the LLM either asks for more tools (dashed line, up to 6 rounds) or writes the answer. Steps 11 and 12 save the turn and draw it in the UI.

**Several flows in one request.** The LLM names several tools in the same round and they run in parallel. "Show my profile, accounts and cards" becomes three tool calls in round 1.

**Dependent flows** need no planner. When one tool needs another's output, that output only exists after the earlier round, so the LLM asks for the second tool in a later round. "Which failed transactions were not refunded?" calls `getFailedTransactions` in round 1 and `getRefundStatus` with those IDs in round 2. The refund tool returns each transaction already matched with its payment, reversal and refund state, so the LLM does not match records itself.

![How multiple flows run](docs/multi-flow.png)

**What happens to each tool call:**

![Tool execution pipeline](docs/tool-pipeline.png)

Rejections (unknown tool, invalid input) go back to the LLM so it can correct itself or ask the customer. Read tools run through a per-domain circuit breaker, retry and timeout. Write tools only prepare a change and wait for the customer.

### How the LLM integration works

- **Client:** `OpenAiChatClient` (`orchestration/llm`) implements the small `LlmClient` interface. It calls `POST /chat/completions` through the `openAiWebClient` bean configured in `OpenAiClientConfig`.
- **Request:** model and `max_tokens` from `OpenAiProperties`, temperature 0.1, the message list, and the tool list with `tool_choice: auto`. Streaming adds `stream: true` and requests usage numbers.
- **Messages sent:**
  - `system`: the rules from `SystemPrompt`;
  - earlier `user` and `assistant` messages, plus a hidden internal `system` message after an answer that holds the data behind it;
  - the new `user` message;
  - during the loop: the assistant message with `tool_calls`, then one `tool` message per call with its result.
- **Response:** either `content` (text) or `tool_calls`, returned as an `LlmResult` with token counts.
- **Streaming:** `chatStream` reads the SSE stream, passes text pieces to the UI and assembles tool-call fragments.
- **Failure:** a missing key, an HTTP error or a timeout raises `LlmUnavailableException`. The orchestrator then returns a menu of supported actions built from the tool registry, and marks the turn `FAILED`.
- **Tokens:** prompt and completion tokens are summed per turn, stored on the execution record and logged.

The LLM sits behind an interface, so tests replace it with a scripted version that needs no network or key.

### How the response reaches the UI

The response has a written answer and the structured data behind it.

```
ChatResponse
  answer               text written by the LLM (markdown)
  status               COMPLETED | PARTIALLY_COMPLETED | FAILED | CANCELLED
  intents              tool names as labels, for example GET_FAILED_TRANSACTIONS
  toolsCalled          tool, domain, status, duration
  data                 the real result of each successful tool (lists and objects)
  pendingActions       changes waiting for confirmation, with a preview
  unavailableServices  services that did not answer
  usage                prompt and completion tokens
```

The UI (`static/js/chat.js`) reads `POST /api/chat/stream` as server-sent events: `status` (progress line), `token` (answer text as it arrives), `done` (the full `ChatResponse`) and `error`. When `done` arrives, the answer bubble is replaced by the final answer.

| Part | How it is shown |
|---|---|
| Answer text | A small markdown renderer: headings, lists, bold, tables, links. A statement link becomes a "Download statement (PDF)" button. |
| Structured data | A collapsible "Details from your accounts" panel under the answer. Every tool that ran gets its own section, so a request that touched several flows shows several sections. |
| Lists of records | A table with readable headings, ₹ amounts in Indian format, formatted dates and masked numbers in a monospace font. |
| Single records | A grid of labelled cards. Nested maps (for example spend by category) become sub-sections. |
| Statuses | Colored pills: green for completed, active or refunded; red for failed, blocked or not refunded; amber for pending or in progress; blue for open or reversed. |
| Services used | Small tags with the tool name and duration. Failed or unavailable ones are red. |
| Partial failure | A banner naming the unavailable services. Data from the other services stays. |
| Pending changes | A confirmation card with the proposed change and Confirm and Cancel buttons. |

The UI does not print raw JSON. Values are formatted from `data`. The server and the UI also strip any internal-context text if the model repeats it.

### Write actions and confirmation

Write tools (update address or contact, block card, request replacement, refund request, raise dispute, add dispute information) are never run from the LLM's call.

1. `ToolExecutor` validates the call, checks the business rules in `tool.preview()` (ownership, card status, refund eligibility, duplicates) and stores an `ApprovalRequest` with a preview. Nothing changes yet.
2. The LLM tells the customer what will change, and the UI shows a confirmation card.
3. The customer presses Confirm or types "yes". `ConfirmationService` claims the approval (optimistic lock, so a double click runs it once) and calls `ToolExecutor.executeApproved()`. Writes are never retried.
4. The result is reported and audited. "Cancel" or "no" cancels without any change. Approvals expire after 15 minutes.

Customers have no tool to change balances, transaction amounts, statement figures or card numbers.

## 5. Architecture diagrams

The request flow, tool pipeline and multi-flow diagrams are in [section 4](#4-how-it-works). Each image in `docs/` has an editable `.svg` next to it.

### System architecture

![System architecture](docs/architecture.png)

### Tool framework: how a module plugs in

![Tool framework](docs/tool-framework.png)

### Execution and approval states

![Execution and approval states](docs/execution-states.png)

### Data model

![Data model](docs/data-model.png)

Text versions with more detail: [`docs/system-design.md`](docs/system-design.md) and [`docs/architecture-overview.md`](docs/architecture-overview.md).

## 6. Project structure

```
src/main/java/com/agentic/orchestrator
  chat/            REST and SSE controller, UI controller, conversation memory
  orchestration/   orchestrator, tool executor, confirmation, approvals, execution tracking,
                   resilience, fault simulation, system prompt, masking
    llm/           LlmClient interface and the OpenAI chat completions client
  tools/           tool registry, schema builder, argument validator, tool definitions
  workflow/        one package per domain: entity, repository, service, controller, tools
    profile, account, card, transaction, statement, payment, dispute
  audit/           tool execution audit trail
  admin/           demo helpers: customer list, outage simulation, audit view
  common/          ApiResponse envelope, exceptions, masking, key/value store (memory or Redis)
  config/          OpenAI and orchestration properties, WebClient, executor
  seed/            synthetic data loader
src/main/resources
  db/migration/    Flyway schema (V1__schema.sql)
  templates/       Thymeleaf page
  static/          chat UI (css, js, favicon)
src/test           unit, integration and live-evaluation tests
docs/              diagrams (png and svg) and design notes
Dockerfile, docker-compose.yml
```

Domain modules do not read each other's tables. They talk through small interfaces such as `TransactionLookup`, so a module can later become its own service. To add a service, add a package with a `ToolProvider` bean. The orchestrator core does not change.

| Question | Where to look |
|---|---|
| Where is the LLM called? | `orchestration/llm/OpenAiChatClient` (`chat`, `chatStream`), driven by the loop in `Orchestrator.handle()` |
| Where are tools run? | `orchestration/ToolExecutor` (`executeRound`, `executeOne`, `executeApproved`) |
| Where is a tool defined? | `workflow/<domain>/<Domain>Tools` |
| Where is the business logic? | `workflow/<domain>/<Domain>Service` |
| Where is the system prompt? | `orchestration/SystemPrompt` |

## 7. Tools

| Domain | Read tools | Write tools (need confirmation) |
|---|---|---|
| profile | getCustomerProfile, getCustomerAddresses, getKycStatus | updateCustomerAddress, updateCustomerContact |
| accounts | getCustomerAccounts, getAccountDetails, getAccountBalance, getAccountLimits | |
| cards | getCustomerCreditCards, getCreditCardDetails, getCreditCardSummary | blockCreditCard, requestCardReplacement |
| transactions | getCustomerTransactions, getFailedTransactions, getPendingTransactions, getTransactionDetails, getTransactionsByIds, findDuplicateTransactions, analyzeSpending | |
| statements | getCustomerStatements, getStatementSummary | |
| payments | getFailedPaymentDetails, getPaymentDetails, getRefundStatus, listRefunds, getRefundDetails | createRefundRequest |
| disputes | getCustomerDisputes, getDisputeDetails | createTransactionDispute, addDisputeInformation |

## 8. REST API

All responses use the `ApiResponse` envelope (`success`, `data`, `error`, `timestamp`). Domain endpoints take `customerId` as a query parameter.

**Chat**

| Method and path | Purpose |
|---|---|
| `POST /api/chat` | One chat turn, returns `ChatResponse` |
| `POST /api/chat/stream` | Same, as server-sent events (`status`, `token`, `done`, `error`) |
| `POST /api/chat/approvals/{id}/confirm` and `/cancel` | Decide a waiting change |
| `GET /api/chat/conversations` | The customer's recent conversations |
| `GET /api/chat/conversations/{id}/messages` | Messages of a conversation |
| `GET /api/chat/executions/{id}` | Status and steps of a turn |

**Domains**

| Domain | Endpoints |
|---|---|
| Profile | `GET /api/customers/{id}`, `GET .../addresses`, `PUT .../addresses`, `PUT .../contact`, `GET .../kyc` |
| Accounts | `GET /api/accounts`, `GET /api/accounts/{id}`, `GET .../balance`, `GET .../limits` |
| Cards | `GET /api/cards`, `GET /api/cards/{id}`, `GET .../summary`, `POST .../block`, `POST .../replacement` |
| Transactions | `GET /api/transactions`, `.../failed`, `.../pending`, `.../search`, `.../{id}` |
| Statements | `GET /api/statements/accounts/{id}`, `.../cards/{id}`, `.../{statementId}`, `.../{statementId}/download` (PDF) |
| Payments and refunds | `GET /api/payments`, `GET /api/payments/{id}`, `GET /api/refunds`, `GET /api/refunds/{id}`, `POST /api/refunds` |
| Disputes | `POST /api/disputes`, `GET /api/disputes`, `GET /api/disputes/{id}`, `POST .../documents` |

The direct write endpoints (address, contact, card block, refund, dispute) are the domain APIs. The confirmation step applies to changes made through the chat.

**Demo helpers** (bank-side simulation, no authentication)

| Endpoint | Purpose |
|---|---|
| `POST /api/admin/refunds/{id}/status?status=APPROVED\|COMPLETED\|REJECTED` | Move a refund through its lifecycle |
| `POST /api/admin/disputes/{id}/status?status=...&resolution=...` | Move a dispute through its lifecycle |
| `POST /api/admin/faults/{domain}?enabled=true` | Make a domain time out, to show partial results |
| `GET /api/admin/faults`, `GET /api/admin/audit?customerId=` | Active faults, audit trail |
| `GET /api/ui/customers` | Customer list for the UI |

Actuator exposes `/actuator/health`, `/actuator/info` and `/actuator/metrics`.

## 9. Demo data and sample prompts

The seeder loads deterministic synthetic data when the database is empty:

| Data | Amount |
|---|---|
| Customers | 10 (`C001` to `C010`), each with residential and communication addresses and contact details |
| Bank accounts | 23 (`ACC-1001` and up) |
| Credit cards | 19 (`CARD-2001` and up), only masked last four digits stored |
| Transactions | 262: successful, failed, pending and reversed, over about 100 days |
| Payments, refunds | A payment per debit, with failure reasons, reversal states and some refund requests |
| Statements | Monthly, last three months, for every account and card |
| Disputes | 4 in different states |

Notable data: `C001` (Aarav Sharma) has a card ending 1234 and a duplicate charge, and has failed transactions without a refund. Every customer has at least two failed transactions. `C004` has KYC pending, `C009` has KYC expired, and `C006` has a blocked card.

Sample prompts:

- Show my account details and balance
- Show my profile, all my bank accounts and credit cards
- Show all my failed transactions from the last 30 days
- Which failed transactions haven't been refunded?
- Show my latest credit card statement
- Analyze my spending over the last three months
- Why did my payment fail?
- Show my last five transactions, then: Which of these failed?
- Find duplicate transactions
- Update my residential address to Hyderabad
- Block my credit card ending in 1234
- Show my profile, accounts, cards and transactions (switch on a "demo outage" in the sidebar first to see a partial answer)

## 10. Security and resilience

Because this is a proof of concept there is no JWT, login or roles. The customer is chosen in the UI. The controls that do exist:

- **Customer isolation:** the customer ID is injected by the system, never taken from the LLM. Every query is filtered by it, and ownership of accounts, cards, transactions, statements and disputes is checked.
- **Input validation:** tool arguments are checked for types, enums, dates and unknown fields. Request bodies are validated.
- **Sensitive data:** account and card numbers are masked in every response. Full numbers and CVV are never stored. Long digit runs in messages and tool results are masked before reaching the LLM or the conversation store.
- **Prompt injection:** tool results are sent as data, marked as untrusted in the system prompt, size-limited and masked. They cannot add tools or change the customer.
- **Safe writes:** a change runs only after the customer confirms, outside the LLM, once, and without retry. Refund requests are idempotent per customer and transaction.
- **Resilience:** each domain has its own circuit breaker and retry, and every tool call has a timeout. If one service is down, the others still answer and the response names the missing service.
- **Traceability:** every tool call is stored in `workflow_step_executions` and `tool_execution_audit`. Each turn logs its intents, tools, latency and token use.

## 11. Testing

```
mvn test
```

43 tests run on H2 in PostgreSQL mode with the same Flyway migrations. The LLM is replaced by a script, so most tests check what the engine does with the model's decisions:

- parallel and dependent execution, and the round limit;
- customer isolation and ownership checks, and that a model-supplied `customerId` is ignored;
- argument validation and unknown tools;
- confirmation, cancellation and a repeated "yes";
- partial failure, the circuit breaker and the LLM-down menu;
- conversation memory and follow-ups;
- masking of typed card numbers;
- the REST layer, the SSE stream and the PDF download;
- domain rules: seed volumes, masking, duplicates, spending totals, refund idempotency, disputes.

`LiveEvaluationTest` sends the sample queries in `src/test/resources/eval/queries.json` to the real model and checks that it picks the expected tools. It runs only when `OPEN_AI_PASS_KEY` is set and makes real API calls, so without the key 42 tests run and 1 is skipped. Because a live model is not deterministic, an occasional miss is possible.

## 12. Known limitations

- Proof of concept: no authentication, and the admin and demo endpoints are open.
- Verified on H2 only. The Flyway migrations and the seeder have not been run against a real PostgreSQL in the tests, so run the app once against `bankflow_db` to confirm.
- Redis support is off by default and has not been run against a real Redis. Without it the short-lived state is held in memory and lost on restart.
- The Dockerfile and `docker-compose.yml` have not been run.
- The domain modules run inside one application. Their interfaces are ready for separation, but there are no network calls between them yet.
- The LLM client is a direct OpenAI chat completions call with tool calling. Other providers would need a new `LlmClient` implementation.
- Conversation context is a recent-message window, not a semantic search of older history.
