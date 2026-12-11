package com.agentic.orchestrator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binds all openai.* keys from application.properties.
 * Values come from environment variables so the API key never lives in source code.
 */
@ConfigurationProperties(prefix = "openai")
public class OpenAiProperties {

    private String apiKey         = "";
    private String baseUrl        = "https://api.openai.com/v1";
    private String model          = "gpt-4o-mini";
    private int    timeoutSeconds = 120;
    private int    maxTokens      = 2048;

    public String getApiKey()               { return apiKey; }
    public void   setApiKey(String v)       { this.apiKey = v; }

    public String getBaseUrl()              { return baseUrl; }
    public void   setBaseUrl(String v)      { this.baseUrl = v; }

    public String getModel()                { return model; }
    public void   setModel(String v)        { this.model = v; }

    public int    getTimeoutSeconds()       { return timeoutSeconds; }
    public void   setTimeoutSeconds(int v)  { this.timeoutSeconds = v; }

    public int    getMaxTokens()            { return maxTokens; }
    public void   setMaxTokens(int v)       { this.maxTokens = v; }
}