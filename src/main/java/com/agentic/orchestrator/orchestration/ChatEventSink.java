package com.agentic.orchestrator.orchestration;

/** Receives progress events while a chat turn runs, for streaming over SSE. */
public interface ChatEventSink {

    ChatEventSink NONE = new ChatEventSink() {
        @Override public void token(String text) {}
        @Override public void status(String message) {}
    };

    void token(String text);

    void status(String message);
}