package com.agentic.orchestrator.chat;

import com.agentic.orchestrator.support.ScriptedLlm;
import com.agentic.orchestrator.support.TestLlmConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.agentic.orchestrator.support.ScriptedLlm.call;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestLlmConfig.class)
class ChatApiTest {

    @Autowired MockMvc mvc;
    @Autowired ScriptedLlm llm;

    @BeforeEach
    void reset() {
        llm.reset();
    }

    @Test
    void chatEndpointReturnsTheEnvelope() throws Exception {
        llm.thenCalls(call("getCustomerAccounts", "{}")).thenText("You have two accounts.");
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":\"C001\",\"message\":\"show my accounts\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.answer").value("You have two accounts."))
                .andExpect(jsonPath("$.data.intents[0]").value("GET_CUSTOMER_ACCOUNTS"))
                .andExpect(jsonPath("$.data.conversationId").exists());
    }

    @Test
    void blankMessageAndUnknownCustomerAreRejected() throws Exception {
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"customerId\":\"C001\",\"message\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"customerId\":\"NOPE\",\"message\":\"hi\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void streamEndpointSendsStatusTokenAndDoneEvents() throws Exception {
        llm.thenCalls(call("getCustomerProfile", "{}")).thenText("Hello Aarav");
        MvcResult started = mvc.perform(post("/api/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":\"C001\",\"message\":\"my profile\"}"))
                .andExpect(request().asyncStarted()).andReturn();
        started.getAsyncResult(10_000);
        String body = mvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString();
        assertTrue(body.contains("event:status"), body);
        assertTrue(body.contains("event:token"), body);
        assertTrue(body.contains("event:done"), body);
        assertTrue(body.contains("Hello Aarav"), body);
    }

    @Test
    void domainEndpointsEnforceOwnershipAndMasking() throws Exception {
        mvc.perform(get("/api/accounts").param("customerId", "C001"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].accountNumber").value(org.hamcrest.Matchers.matchesPattern("XXXXXX\\d{4}")));
        mvc.perform(get("/api/accounts/ACC-1003").param("customerId", "C001")).andExpect(status().isNotFound());
        mvc.perform(get("/api/transactions/failed").param("customerId", "C001"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("FAILED"));
        mvc.perform(get("/api/customers/C001")).andExpect(status().isOk()).andExpect(jsonPath("$.data.fullName").value("Aarav Sharma"));
    }

    @Test
    void statementDownloadReturnsAPdf() throws Exception {
        String id = "STM-10001";
        MvcResult list = mvc.perform(get("/api/statements/accounts/ACC-1001").param("customerId", "C001")).andExpect(status().isOk()).andReturn();
        String json = list.getResponse().getContentAsString();
        String first = json.substring(json.indexOf("\"statementId\":\"") + 15);
        first = first.substring(0, first.indexOf('"'));
        mvc.perform(get("/api/statements/" + first + "/download").param("customerId", "C001"))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF));
        mvc.perform(get("/api/statements/" + first + "/download").param("customerId", "C002")).andExpect(status().isNotFound());
    }

    @Test
    void uiPageAndCustomerListAreServed() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("BankFlow AI")));
        mvc.perform(get("/api/ui/customers")).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(10));
    }
}