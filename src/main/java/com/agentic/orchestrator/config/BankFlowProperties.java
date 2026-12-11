package com.agentic.orchestrator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binds all bankflow.* keys from application.properties.
 */
@ConfigurationProperties(prefix = "bankflow")
public class BankFlowProperties {

    private boolean seedEnabled = true;
    private int maxToolRounds = 6;
    private long toolTimeoutMs = 8000;
    private int readRetryAttempts = 2;
    private int historyMessages = 12;
    private int historyMaxChars = 8000;
    private int approvalTtlMinutes = 15;
    private int executionStatusTtlSeconds = 900;
    private int idempotencyTtlSeconds = 86400;
    private final Redis redis = new Redis();

    public boolean isSeedEnabled()                    { return seedEnabled; }
    public void setSeedEnabled(boolean v)             { this.seedEnabled = v; }
    public int getMaxToolRounds()                     { return maxToolRounds; }
    public void setMaxToolRounds(int v)               { this.maxToolRounds = v; }
    public long getToolTimeoutMs()                    { return toolTimeoutMs; }
    public void setToolTimeoutMs(long v)              { this.toolTimeoutMs = v; }
    public int getReadRetryAttempts()                 { return readRetryAttempts; }
    public void setReadRetryAttempts(int v)           { this.readRetryAttempts = v; }
    public int getHistoryMessages()                   { return historyMessages; }
    public void setHistoryMessages(int v)             { this.historyMessages = v; }
    public int getHistoryMaxChars()                   { return historyMaxChars; }
    public void setHistoryMaxChars(int v)             { this.historyMaxChars = v; }
    public int getApprovalTtlMinutes()                { return approvalTtlMinutes; }
    public void setApprovalTtlMinutes(int v)          { this.approvalTtlMinutes = v; }
    public int getExecutionStatusTtlSeconds()         { return executionStatusTtlSeconds; }
    public void setExecutionStatusTtlSeconds(int v)   { this.executionStatusTtlSeconds = v; }
    public int getIdempotencyTtlSeconds()             { return idempotencyTtlSeconds; }
    public void setIdempotencyTtlSeconds(int v)       { this.idempotencyTtlSeconds = v; }
    public Redis getRedis()                           { return redis; }

    public static class Redis {
        private boolean enabled = false;
        public boolean isEnabled()        { return enabled; }
        public void setEnabled(boolean v) { this.enabled = v; }
    }
}
