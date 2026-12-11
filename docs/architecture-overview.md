# BankFlow AI: Architecture Overview

A component view of the system, in plain terms. For the detailed flows see `system-design.md`.

## 1. The big picture

```
┌─────────────────────────────────────────────────────────────────────────────────┐
│                               CUSTOMER CHANNEL                                  │
│   ┌───────────────────────────────────────────────────────────────────────┐     │
│   │  Web Chat UI   (customer picker · chat · confirm buttons · downloads) │     │
│   └───────────────────────────────────────────────────────────────────────┘     │
└───────────────────────────────────────┬─────────────────────────────────────────┘
                                        │  REST + live streaming (SSE)
┌───────────────────────────────────────▼─────────────────────────────────────────┐
│                                 CHAT SERVICE                                    │
│   ┌──────────────────┐   ┌──────────────────────┐   ┌───────────────────────┐   │
│   │ Chat API         │   │ Conversation Memory  │   │ Customer Directory    │   │
│   │ (ask, confirm,   │   │ (who said what,      │   │ (who is signed in)    │   │
│   │  cancel, stream) │   │  recent context)     │   │                       │   │
│   └──────────────────┘   └──────────────────────┘   └───────────────────────┘   │
└───────────────────────────────────────┬─────────────────────────────────────────┘
                                        │
┌───────────────────────────────────────▼─────────────────────────────────────────┐
│                           AI ORCHESTRATION ENGINE                               │
│                                                                                 │
│   ┌────────────────────┐        ┌──────────────────────────────────────┐        │
│   │  AI Brain          │◄──────►│  OpenAI language model               │        │
│   │  (Orchestrator)    │        │  understands the request, chooses    │        │
│   │  runs the turn     │        │  which tools to use, writes answer   │        │
│   └─────────┬──────────┘        └──────────────────────────────────────┘        │
│             │                                                                   │
│   ┌─────────▼──────────┐  ┌───────────────────┐  ┌───────────────────────────┐  │
│   │  Tool Catalogue    │  │ Safety Checks     │  │ Confirmation Desk         │  │
│   │  (what the AI may  │  │ (valid inputs,    │  │ (holds changes until the  │  │
│   │   call, and how)   │  │  customer locked) │  │  customer says yes)       │  │
│   └─────────┬──────────┘  └───────────────────┘  └───────────────────────────┘  │
│             │                                                                   │
│   ┌─────────▼────────────────────────────────────────────────────────────────┐  │
│   │  Tool Runner   runs tools in parallel · timeout · retry · circuit breaker│  │
│   └──────────────────────────────────────────────────────────────────────────┘  │
└───────────────────────────────────────┬─────────────────────────────────────────┘
                                        │  calls only registered tools
┌───────────────────────────────────────▼─────────────────────────────────────────┐
│                          BANKING SERVICES  (one module each)                    │
│                                                                                 │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────────┐ ┌──────────┐           │
│  │ Customer │ │ Accounts │ │  Credit  │ │ Transactions │ │Statements│           │
│  │ Profile  │ │          │ │  Cards   │ │              │ │  + PDF   │           │
│  └──────────┘ └──────────┘ └──────────┘ └──────┬───────┘ └────┬─────┘           │
│  ┌──────────────────────┐ ┌──────────────┐     │ read-only    │                 │
│  │ Payments and Refunds │ │   Disputes   │◄────┴──────────────┘                  │
│  └──────────────────────┘ └──────────────┘   (they ask Transactions, they       │
│                                               never read its tables)             │
└───────────────────────────────────────┬─────────────────────────────────────────┘
                                        │
┌───────────────────────────────────────▼─────────────────────────────────────────┐
│                               PLATFORM SERVICES                                 │
│  ┌────────────────────┐  ┌───────────────────┐  ┌────────────────────────────┐  │
│  │ PostgreSQL         │  │ Short-term store  │  │ Audit and Monitoring       │  │
│  │ bankflow_db        │  │ Redis or memory   │  │ audit trail · logs ·       │  │
│  │ (all business data)│  │ (status, repeat   │  │ health and metrics         │  │
│  │                    │  │  request guard)   │  │                            │  │
│  └────────────────────┘  └───────────────────┘  └────────────────────────────┘  │
└─────────────────────────────────────────────────────────────────────────────────┘
```

## 2. The same view as a component diagram

```mermaid
flowchart TB
    subgraph CH[Customer channel]
        UI[Web chat UI]
    end

    subgraph CS[Chat service]
        API[Chat API]
        MEM[Conversation memory]
        DIR[Customer directory]
    end

    subgraph AI[AI orchestration engine]
        BRAIN[AI brain<br/>orchestrator]
        LLM[OpenAI model]
        CAT[Tool catalogue]
        SAFE[Safety checks]
        DESK[Confirmation desk]
        RUN[Tool runner<br/>parallel, timeout, retry, circuit breaker]
    end

    subgraph BS[Banking services]
        PRO[Customer profile]
        ACC[Accounts]
        CRD[Credit cards]
        TXN[Transactions]
        STM[Statements and PDF]
        PAY[Payments and refunds]
        DSP[Disputes]
    end

    subgraph PL[Platform services]
        DB[(PostgreSQL)]
        KV[(Redis or memory)]
        AUD[Audit and monitoring]
    end

    UI --> API
    API --> BRAIN
    API --> DESK
    BRAIN <--> LLM
    BRAIN --- MEM
    BRAIN --- DIR
    BRAIN --> CAT
    BRAIN --> RUN
    RUN --> SAFE
    RUN --> DESK
    RUN --> PRO & ACC & CRD & TXN & STM & PAY & DSP
    STM -. asks .-> TXN
    PAY -. asks .-> TXN
    DSP -. asks .-> TXN
    PRO & ACC & CRD & TXN & STM & PAY & DSP --> DB
    MEM --> DB
    DESK --> DB
    RUN --> KV
    RUN --> AUD
    AUD --> DB
```

## 3. What each component does

| Component | Role |
|---|---|
| **Web chat UI** | The customer picks a profile and chats. Shows answers, tables, confirmation cards and statement downloads. |
| **Chat API** | Entry point for questions, confirm and cancel buttons, and the live answer stream. |
| **Conversation memory** | Stores each conversation per customer and gives the AI the recent context, so follow-ups like "which of these failed?" work. |
| **AI brain (orchestrator)** | Runs one turn: sends the request and available tools to the model, runs what the model asks for, and returns the final answer. |
| **OpenAI model** | Understands the request, picks the tools and their inputs, and writes the answer from real results. It does not hold data or identity. |
| **Tool catalogue** | The list of things the AI is allowed to do, each with a description and the inputs it needs. New services register here. |
| **Safety checks** | Validates every input, removes any customer ID the model supplies, and keeps the request locked to the signed-in customer. |
| **Confirmation desk** | Holds any change (address, card block, refund, dispute) until the customer confirms. The decision never passes through the model. |
| **Tool runner** | Runs independent tools at the same time, applies timeouts, retries and a circuit breaker per service, and records each step. |
| **Banking services** | Seven separate modules, each with its own tables and rules. They only return data for the customer who is asking. |
| **PostgreSQL** | All business data, conversations, approvals and audit records. |
| **Redis or memory** | Short-lived state such as execution status and the guard that stops a refund from being created twice. |
| **Audit and monitoring** | Records who asked what and which services were called. Provides logs, health and metrics. |

## 4. Reading the picture

- **Left to right of a request:** UI, Chat API, AI brain, model, tool runner, banking service, database, and back to the customer as one answer.
- **Where the AI decides:** only inside the AI orchestration engine. The model chooses tools from the catalogue. Nothing outside the catalogue can run.
- **Where the customer is identified:** at the Chat API. From there the customer ID travels with the request and is never taken from the model.
- **Where changes happen:** only in the banking services, and only after the confirmation desk has the customer's yes.
- **Adding a new service:** build a module (for example Loans), register its tools in the catalogue. The AI brain, runner and chat service do not change.
