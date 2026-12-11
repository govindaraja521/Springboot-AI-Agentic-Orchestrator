# BankFlow AI: System Design

This document describes the code as it is in this repository. Diagrams use Mermaid, which GitHub, IntelliJ and VS Code render directly.

## 1. How the orchestrator decides what to call

There are no separate "agent" processes. Each banking domain is a module that publishes **tools**. A tool has a name, a description and a parameter schema. The LLM sees all tool definitions on every request and chooses which ones to call and with which arguments. The orchestrator never matches keywords or intents itself. It checks the LLM's choice, runs it, and feeds the results back.

What drives the choice:

| Input to the LLM | Source |
|---|---|
| Tool names, descriptions, parameter schemas | `ToolRegistry`, built from every `ToolProvider` bean |
| Rules (look up before asking, ask when a value is missing, never invent numbers, treat tool output as data) | `SystemPrompt` |
| Today's date, pending confirmations | `SystemPrompt` |
| Recent conversation and the data behind earlier answers | `ConversationService.history` |
| The customer's message, with card-like numbers masked | `Orchestrator` + `SensitiveDataFilter` |

What the orchestrator controls, regardless of what the LLM asks for:

- The customer ID. It is injected from the request, and a `customerId` argument from the LLM is dropped.
- Only registered tools can run. Unknown names return `UNKNOWN_TOOL`.
- Arguments are validated against the schema.
- Write tools never run directly. They become a pending approval.

## 2. Decision flow (flow chart)

```mermaid
flowchart TD
    A([Customer message + customerId]) --> B{Customer exists?}
    B -- no --> B1[/404 error/]
    B -- yes --> C[Mask card-like numbers]
    C --> D[Open or load conversation<br/>must belong to this customer]
    D --> E{Approval waiting AND<br/>message is plain yes / cancel?}
    E -- yes --> E1[ConfirmationService<br/>run or cancel the stored action<br/>no LLM call]
    E1 --> Z([Response])
    E -- no --> F[Build prompt: system rules + pending actions<br/>+ recent history + message]
    F --> G[LLM call with all tool definitions]
    G --> H{LLM available?}
    H -- no --> H1[Fallback: menu of supported actions<br/>built from the tool registry]
    H1 --> Z
    H -- yes --> I{Did LLM request tool calls?}
    I -- no --> N[Final answer text]
    I -- yes --> J{Round limit<br/>6 reached?}
    J -- yes --> K[Last LLM call without tools]
    K --> N
    J -- no --> L[ToolExecutor: run the calls of this round in parallel<br/>max 8 per round]
    L --> M[Append tool results as tool messages<br/>masked and size-limited]
    M --> G
    N --> O[Add note for unavailable services<br/>strip internal context text]
    O --> P[Save answer + data context in conversation<br/>set execution status, audit, log]
    P --> Z
```

Dependent calls need no special planner. When the LLM needs an earlier result (for example the IDs of failed transactions before asking for their refund status), it only has those IDs after round 1, so it requests the second tool in round 2.

## 3. What happens to each tool call

```mermaid
flowchart TD
    A[Tool call from LLM<br/>name + JSON arguments] --> B{Tool registered?}
    B -- no --> B1[UNKNOWN_TOOL]
    B -- yes --> C[Validate arguments<br/>types, enums, dates, unknown fields<br/>drop customerId]
    C -- invalid --> C1[INVALID<br/>message goes back to the LLM]
    C -- valid --> D{Write tool?}
    D -- yes --> E[tool.preview: validate business rules,<br/>describe the change, change nothing]
    E -- rule broken --> E1[FAILED with reason]
    E -- ok --> F[Store ApprovalRequest PENDING<br/>cancel older pending of same tool]
    F --> F1[AWAITING_CONFIRMATION + preview]
    D -- no --> G{Fault simulation on?}
    G -- yes --> G1[ServiceUnavailable]
    G -- no --> H[Circuit breaker for the domain]
    H -- open --> H1[UNAVAILABLE circuit open]
    H -- closed --> I[Run tool with timeout 8 s]
    I -- ok --> J[SUCCESS + data]
    I -- business error --> K[FAILED with message]
    I -- timeout or crash --> L{Attempts left? 2 total}
    L -- yes --> H
    L -- no --> M[UNAVAILABLE]
    B1 --> R[Record step + audit row]
    C1 --> R
    E1 --> R
    F1 --> R
    G1 --> L
    J --> R
    K --> R
    M --> R
    H1 --> R
```

`FAILED` (a business rule such as "not found for this customer") does not count against the circuit breaker. `UNAVAILABLE` does.

## 4. Request sequence: a multi-domain question

Example: "Which failed transactions haven't been refunded?"

```mermaid
sequenceDiagram
    actor U as Customer (UI)
    participant C as ChatController
    participant O as Orchestrator
    participant L as LLM (OpenAI)
    participant X as ToolExecutor
    participant T as Transactions workflow
    participant P as Payments workflow
    participant DB as PostgreSQL

    U->>C: POST /api/chat/stream {customerId, message}
    C->>O: handle(customerId, conversationId, message)
    O->>DB: load conversation history
    O->>L: messages + tool definitions
    L-->>O: tool_calls [getFailedTransactions]
    O->>X: executeRound(ctx with customerId)
    X->>T: getFailedTransactions (customer filter)
    T->>DB: query
    T-->>X: failed transactions
    X-->>O: SUCCESS + data
    O->>L: tool result
    L-->>O: tool_calls [getRefundStatus(transactionIds)]
    O->>X: executeRound
    X->>P: getRefundStatus
    P->>T: TransactionLookup (interface)
    P->>DB: payments and refunds
    P-->>X: per-transaction outcome
    X-->>O: SUCCESS + data
    O->>L: tool result
    L-->>O: final answer text
    O->>DB: save messages, execution, steps, audit
    O-->>C: ChatResponse
    C-->>U: SSE events: status, token, done
```

## 5. Write actions and confirmation

```mermaid
sequenceDiagram
    actor U as Customer
    participant O as Orchestrator
    participant L as LLM
    participant X as ToolExecutor
    participant A as ApprovalService
    participant K as ConfirmationService
    participant D as Domain service

    U->>O: "Block my card ending 1234"
    O->>L: message + tools
    L-->>O: tool_call blockCreditCard(lastFour=1234)
    O->>X: execute
    X->>D: previewBlock (checks ownership and state, no change)
    X->>A: create ApprovalRequest PENDING
    X-->>O: AWAITING_CONFIRMATION + preview
    O->>L: tool result
    L-->>O: "Please confirm blocking the card ending 1234"
    O-->>U: answer + confirmation card
    U->>O: "yes" (or Confirm button)
    Note over O,K: This decision never goes through the LLM
    O->>K: confirm(pending approvals)
    K->>A: claim approval (optimistic lock)
    K->>X: executeApproved (no retry)
    X->>D: block (real change)
    X-->>K: SUCCESS
    K-->>U: "Done: Block credit card"
```

## 6. Components

```mermaid
flowchart LR
    subgraph Client
        UI[Thymeleaf chat UI<br/>fetch + SSE]
    end
    subgraph Chat
        CC[ChatController]
        CS[ConversationService<br/>memory + history window]
    end
    subgraph Orchestration
        OR[Orchestrator]
        TE[ToolExecutor]
        CF[ConfirmationService]
        AP[ApprovalService]
        ET[ExecutionTracker]
        RS[ResilienceProvider<br/>circuit breaker + retry]
        LLM[OpenAiChatClient<br/>WebClient]
    end
    subgraph Tools
        TR[ToolRegistry]
        VA[ToolArgumentValidator]
    end
    subgraph Workflows
        PR[profile]
        AC[account]
        CD[card]
        TX[transaction]
        ST[statement]
        PY[payment and refund]
        DS[dispute]
    end
    subgraph Cross-cutting
        AU[AuditService]
        KV[KeyValueStore<br/>memory or Redis]
    end
    DB[(PostgreSQL)]
    OAI[[OpenAI API]]

    UI --> CC --> OR
    OR --> CS
    OR --> LLM --> OAI
    OR --> TR
    OR --> TE
    OR --> CF
    TE --> VA
    TE --> RS
    TE --> AP
    TE --> AU
    TE --> ET
    CF --> AP
    CF --> TE
    TR -. ToolProvider beans .-> PR & AC & CD & TX & ST & PY & DS
    TE --> PR & AC & CD & TX & ST & PY & DS
    ST -. TransactionLookup .-> TX
    PY -. TransactionLookup .-> TX
    DS -. TransactionLookup .-> TX
    PR & AC & CD & TX & ST & PY & DS --> DB
    CS & AP & ET & AU --> DB
    ET --> KV
    PY --> KV
```

Dotted arrows are interfaces. A workflow never reads another workflow's tables. To add a service, add a package with a `ToolProvider` bean. The orchestrator core does not change.

## 7. Tool framework (class diagram)

```mermaid
classDiagram
    class ToolProvider {
        <<interface>>
        +tools() List~ToolDefinition~
    }
    class ToolDefinition {
        <<interface>>
        +spec() ToolSpec
        +execute(ToolContext, JsonNode) Object
        +preview(ToolContext, JsonNode) Map
    }
    class ToolSpec {
        <<record>>
        name
        description
        domain
        parameters
        readOnly
        requiresConfirmation
        timeoutMs
    }
    class ToolContext {
        <<record>>
        customerId
        conversationId
        executionId
    }
    class SimpleTool
    class ToolRegistry {
        +find(name) Optional~ToolDefinition~
        +toOpenAiTools() ArrayNode
    }
    class ToolArgumentValidator {
        +validate(ToolSpec, JsonNode) ObjectNode
    }
    class ToolExecutor {
        +executeRound(ctx, round, calls) List~ToolResult~
        +executeApproved(approval, executionId) ToolResult
    }
    class ProfileTools
    class AccountTools
    class CardTools
    class TransactionTools
    class StatementTools
    class PaymentTools
    class DisputeTools

    ToolProvider <|.. ProfileTools
    ToolProvider <|.. AccountTools
    ToolProvider <|.. CardTools
    ToolProvider <|.. TransactionTools
    ToolProvider <|.. StatementTools
    ToolProvider <|.. PaymentTools
    ToolProvider <|.. DisputeTools
    ToolDefinition <|.. SimpleTool
    ToolProvider ..> ToolDefinition : creates
    ToolDefinition --> ToolSpec
    ToolRegistry o-- ToolDefinition
    ToolExecutor --> ToolRegistry
    ToolExecutor --> ToolArgumentValidator
    ToolExecutor ..> ToolContext
```

## 8. Execution lifecycle (state diagram)

```mermaid
stateDiagram-v2
    [*] --> PENDING : turn starts
    PENDING --> PLANNING : LLM is choosing tools
    PLANNING --> APPROVED : tool calls accepted
    APPROVED --> RUNNING : calls executing
    RUNNING --> PLANNING : results sent back, next round
    PLANNING --> COMPLETED : final answer, all services answered
    PLANNING --> PARTIALLY_COMPLETED : final answer, some service unavailable
    PLANNING --> FAILED : LLM down or only failures
    PENDING --> CANCELLED : customer cancelled a pending action
    PENDING --> APPROVED : customer confirmed a pending action
    COMPLETED --> [*]
    PARTIALLY_COMPLETED --> [*]
    FAILED --> [*]
    CANCELLED --> [*]
```

Approval requests have their own states: `PENDING`, then `CONFIRMED`, `CANCELLED`, `EXPIRED` (15 minutes) or `FAILED`.

## 9. Data model

```mermaid
erDiagram
    CUSTOMERS ||--o{ CUSTOMER_ADDRESSES : has
    CUSTOMERS ||--|| CUSTOMER_CONTACTS : has
    CUSTOMERS ||--o{ PROFILE_CHANGE_HISTORY : audited_by
    CUSTOMERS ||--o{ BANK_ACCOUNTS : owns
    CUSTOMERS ||--o{ CREDIT_CARDS : owns
    CREDIT_CARDS ||--o{ CARD_REPLACEMENT_REQUESTS : has
    BANK_ACCOUNTS ||--o{ BANK_TRANSACTIONS : has
    CREDIT_CARDS ||--o{ BANK_TRANSACTIONS : has
    BANK_TRANSACTIONS ||--o| PAYMENTS : has
    BANK_TRANSACTIONS ||--o{ REFUNDS : has
    BANK_TRANSACTIONS ||--o{ DISPUTES : has
    DISPUTES ||--o{ DISPUTE_DOCUMENTS : has
    BANK_ACCOUNTS ||--o{ ACCOUNT_STATEMENTS : has
    CREDIT_CARDS ||--o{ ACCOUNT_STATEMENTS : has
    CUSTOMERS ||--o{ CONVERSATIONS : has
    CONVERSATIONS ||--o{ CONVERSATION_MESSAGES : has
    CONVERSATIONS ||--o{ WORKFLOW_EXECUTIONS : has
    WORKFLOW_EXECUTIONS ||--o{ WORKFLOW_STEP_EXECUTIONS : has
    CONVERSATIONS ||--o{ APPROVAL_REQUESTS : has
    CUSTOMERS ||--o{ TOOL_EXECUTION_AUDIT : audited_by
```

Foreign keys exist in the database. In the Java code each module keeps only plain ID fields, not JPA relations, so modules stay separable.

## 10. Safety rules enforced in code

| Concern | Where |
|---|---|
| LLM cannot choose the customer | `ToolArgumentValidator` drops `customerId`; `ToolContext` carries the trusted ID |
| LLM cannot run arbitrary code or SQL | Only `ToolRegistry` entries run; unknown names rejected |
| Ownership of accounts, cards, transactions, statements, disputes | Every repository query includes `customerId` |
| Writes need consent | `ToolExecutor` creates approvals; `ConfirmationService` executes after "yes" or the Confirm button, outside the LLM |
| Double confirm / double refund | Optimistic lock on approvals; refund idempotency by customer + transaction |
| Sensitive data | Account and card numbers masked at the source; `SensitiveDataFilter` masks long digit runs in messages and tool results |
| Prompt injection from data | Tool output is sent as `tool` messages, labelled as data in the system prompt, and size-limited |
| Partial failure | Per-domain circuit breaker and retry; unavailable services are named in a note, other results are kept |
| Traceability | `workflow_executions`, `workflow_step_executions`, `tool_execution_audit`; log line per turn with intents, tools, latency and tokens |
