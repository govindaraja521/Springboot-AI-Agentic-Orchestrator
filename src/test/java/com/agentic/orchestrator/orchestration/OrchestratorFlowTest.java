package com.agentic.orchestrator.orchestration;

import com.agentic.orchestrator.audit.ToolExecutionAudit;
import com.agentic.orchestrator.audit.ToolExecutionAuditRepository;
import com.agentic.orchestrator.chat.ChatResponse;
import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.orchestration.execution.ExecutionTracker;
import com.agentic.orchestrator.support.ScriptedLlm;
import com.agentic.orchestrator.support.TestLlmConfig;
import com.agentic.orchestrator.workflow.card.CardService;
import com.agentic.orchestrator.workflow.card.CardStatus;
import com.agentic.orchestrator.workflow.profile.ProfileService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;

import static com.agentic.orchestrator.support.ScriptedLlm.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end flows through the real orchestrator, tools, services and database.
 * Only the LLM is replaced by a script, so each test shows what the engine does with the model's decisions.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestLlmConfig.class)
class OrchestratorFlowTest {

    @Autowired Orchestrator orchestrator;
    @Autowired ScriptedLlm llm;
    @Autowired FaultInjectionService faults;
    @Autowired CardService cards;
    @Autowired ProfileService profile;
    @Autowired ExecutionTracker tracker;
    @Autowired ToolExecutionAuditRepository audit;

    @BeforeEach
    void setUp() {
        llm.reset();
    }

    @AfterEach
    void tearDown() {
        faults.set("transactions", false);
        faults.set("disputes", false);
    }

    private ChatResponse chat(String customer, String conversation, String message) {
        return orchestrator.handle(customer, conversation, message, ChatEventSink.NONE);
    }

    @Test
    void flow1_accountQueryReturnsOwnedMaskedAccounts() {
        llm.thenCalls(call("getCustomerAccounts", "{}")).thenText("You have these accounts.");
        ChatResponse r = chat("C001", null, "Show my account details and balance");

        assertEquals("COMPLETED", r.status());
        assertEquals(List.of("GET_CUSTOMER_ACCOUNTS"), r.intents());
        JsonNode accounts = toolData(llm.seen.get(1), 0);
        assertTrue(accounts.size() >= 2);
        accounts.forEach(a -> assertTrue(a.path("accountNumber").asText().matches("XXXXXX\\d{4}")));
    }

    @Test
    void flow2_independentWorkflowsRunInTheSameRound() {
        llm.thenCalls(call("getCustomerProfile", "{}"), call("getCustomerAccounts", "{}"), call("getCustomerCreditCards", "{}"))
                .thenText("Here is everything.");
        ChatResponse r = chat("C002", null, "Show my profile, all my bank accounts and credit cards");

        assertEquals("COMPLETED", r.status());
        assertEquals(3, r.toolsCalled().size());
        assertEquals(3, r.data().size());
        List<JsonNode> toolMsgs = toolMessages(llm.seen.get(1));
        assertEquals(3, toolMsgs.size());
        assertTrue(toolMsgs.stream().allMatch(m -> "SUCCESS".equals(m.path("status").asText())));
        assertEquals(2, llm.seen.size(), "one planning call and one answer call");
    }

    @Test
    void flow5_dependentCallsRunInLaterRoundUsingEarlierResults() {
        llm.thenCalls(call("getFailedTransactions", "{\"days\":365}"))
                .then(messages -> {
                    JsonNode failed = toolData(messages, 0);
                    assertTrue(failed.size() > 0);
                    StringBuilder ids = new StringBuilder();
                    failed.forEach(t -> ids.append(ids.length() == 0 ? "" : ",").append('"').append(t.path("transactionId").asText()).append('"'));
                    return calls(call("getRefundStatus", "{\"transactionIds\":[" + ids + "]}"));
                })
                .thenText("These failed transactions have no refund.");
        ChatResponse r = chat("C001", null, "Which failed transactions haven't been refunded?");

        assertEquals(List.of("GET_FAILED_TRANSACTIONS", "GET_REFUND_STATUS"), r.intents());
        JsonNode statuses = toolData(llm.seen.get(2), 1);
        boolean attention = false;
        for (JsonNode s : statuses) attention |= s.path("needsAttention").asBoolean();
        assertTrue(attention, "C001 has at least one failed transaction without a completed refund");
    }

    @Test
    void customerIdFromTheModelIsIgnoredAndForeignAccountsAreRefused() {
        String foreign = "ACC-1003"; // belongs to C002
        llm.thenCalls(call("getCustomerAccounts", "{\"customerId\":\"C002\"}"), call("getAccountBalance", "{\"accountId\":\"" + foreign + "\"}"))
                .thenText("done");
        ChatResponse r = chat("C001", null, "Show accounts of C002");

        List<JsonNode> msgs = toolMessages(llm.seen.get(1));
        assertEquals("SUCCESS", msgs.get(0).path("status").asText());
        msgs.get(0).path("data").forEach(a -> assertNotEquals(foreign, a.path("accountId").asText()));
        assertEquals("FAILED", msgs.get(1).path("status").asText());
        assertNull(msgs.get(1).get("data"));
        assertEquals("COMPLETED", r.status());
    }

    @Test
    void invalidAndUnknownToolCallsAreReportedBackToTheModel() {
        llm.thenCalls(call("getAccountBalance", "{}"), call("dropAllTables", "{}"), call("getCustomerAccounts", "{\"sql\":\"select 1\"}"))
                .thenText("Which account do you mean?");
        ChatResponse r = chat("C001", null, "balance");

        List<JsonNode> msgs = toolMessages(llm.seen.get(1));
        assertEquals("INVALID", msgs.get(0).path("status").asText());
        assertEquals("UNKNOWN_TOOL", msgs.get(1).path("status").asText());
        assertEquals("INVALID", msgs.get(2).path("status").asText());
        assertEquals("Which account do you mean?", r.answer());
    }

    @Test
    void flow9_cardIsBlockedOnlyAfterExplicitConfirmation() {
        llm.thenCalls(call("blockCreditCard", "{\"lastFour\":\"1234\"}")).thenText("Please confirm: block the card ending 1234?");
        ChatResponse proposal = chat("C001", null, "Block my credit card ending in 1234");

        assertEquals(1, proposal.pendingActions().size());
        assertEquals("AWAITING_CONFIRMATION", proposal.toolsCalled().get(0).status());
        assertEquals(CardStatus.ACTIVE, cards.details("C001", "CARD-2001").status(), "nothing changes before confirmation");

        ChatResponse done = chat("C001", proposal.conversationId(), "yes");
        assertEquals(2, llm.seen.size(), "the confirmation does not go through the LLM");
        assertTrue(done.answer().startsWith("Done"), done.answer());
        assertEquals(CardStatus.BLOCKED, cards.details("C001", "CARD-2001").status());

        List<ToolExecutionAudit> trail = audit.findByCustomerIdOrderByCreatedAtDesc("C001", PageRequest.of(0, 50));
        assertTrue(trail.stream().anyMatch(a -> a.getToolName().equals("blockCreditCard") && a.isWriteOperation() && a.getStatus().equals("SUCCESS")));

        llm.thenText("Nothing is waiting for confirmation.");
        ChatResponse again = chat("C001", proposal.conversationId(), "yes");
        assertTrue(llm.seen.size() >= 1);
        assertFalse(again.answer().startsWith("Done"), "a second yes must not run the action twice");
    }

    @Test
    void cancellingLeavesTheCardUntouched() {
        String cardId = cards.list("C003").get(0).cardId();
        llm.thenCalls(call("blockCreditCard", "{\"cardId\":\"" + cardId + "\"}")).thenText("Confirm?");
        ChatResponse proposal = chat("C003", null, "Block my card");
        ChatResponse cancelled = chat("C003", proposal.conversationId(), "cancel");

        assertEquals("CANCELLED", cancelled.status());
        assertEquals(CardStatus.ACTIVE, cards.details("C003", cardId).status());
    }

    @Test
    void flow3_addressUpdateAsksForMissingFieldsThenAppliesAfterConfirmation() {
        llm.thenCalls(call("updateCustomerAddress", "{\"addressType\":\"RESIDENTIAL\",\"city\":\"Hyderabad\"}"))
                .thenText("What is the street address, state and postal code?");
        ChatResponse ask = chat("C007", null, "Update my residential address to Hyderabad");
        assertEquals("INVALID", toolMessages(llm.seen.get(1)).get(0).path("status").asText());
        assertTrue(ask.pendingActions().isEmpty());

        llm.reset();
        llm.thenCalls(call("updateCustomerAddress",
                        "{\"addressType\":\"RESIDENTIAL\",\"line1\":\"Plot 5, Jubilee Hills\",\"city\":\"Hyderabad\",\"state\":\"Telangana\",\"postalCode\":\"500033\"}"))
                .thenText("Confirm the new address?");
        ChatResponse proposal = chat("C007", ask.conversationId(), "Plot 5, Jubilee Hills, Telangana, 500033");
        assertEquals(1, proposal.pendingActions().size());
        assertTrue(profile.getAddresses("C007").stream().noneMatch(a -> a.line1().equals("Plot 5, Jubilee Hills")));

        ChatResponse done = chat("C007", ask.conversationId(), "Yes");
        assertTrue(done.answer().startsWith("Done"), done.answer());
        assertTrue(profile.getAddresses("C007").stream().anyMatch(a -> a.line1().equals("Plot 5, Jubilee Hills") && a.city().equals("Hyderabad")));
        assertFalse(profile.recentChanges("C007").isEmpty());
    }

    @Test
    void flow10_followUpTurnCarriesTheEarlierResultsAsContext() {
        llm.thenCalls(call("getCustomerTransactions", "{\"limit\":5}")).thenText("Here are your last five transactions.");
        ChatResponse first = chat("C001", null, "Show my last five transactions");
        assertEquals(5, first.data().size() == 1 ? ((List<?>) first.data().get(0).data()).size() : -1);

        llm.reset();
        llm.then(messages -> {
            String all = messages.toString();
            assertTrue(all.contains("Show my last five transactions"));
            assertTrue(all.contains("Data behind the previous answer"));
            assertTrue(all.contains("TXN-"), "earlier transaction IDs are available for the follow-up");
            return text("Two of them failed.");
        });
        ChatResponse second = chat("C001", first.conversationId(), "Which of these failed?");
        assertEquals("Two of them failed.", second.answer());
    }

    @Test
    void conversationsAreBoundToTheirCustomer() {
        llm.thenText("Hello");
        ChatResponse r = chat("C001", null, "hi");
        DomainException e = assertThrows(DomainException.class, () -> chat("C002", r.conversationId(), "show what C001 said"));
        assertEquals(404, e.getStatus().value());
    }

    @Test
    void flow12_oneServiceTimesOutAndTheRestIsStillReturned() {
        faults.set("transactions", true);
        llm.thenCalls(call("getCustomerProfile", "{}"), call("getCustomerAccounts", "{}"),
                        call("getCustomerCreditCards", "{}"), call("getCustomerTransactions", "{}"))
                .thenText("Here is your profile, accounts and cards.");
        ChatResponse r = chat("C001", null, "Show my profile, accounts, cards and transactions");

        assertEquals("PARTIALLY_COMPLETED", r.status());
        assertEquals(List.of("transactions"), r.unavailableServices());
        assertEquals(3, r.data().size());
        assertTrue(r.answer().contains("Note: I could not retrieve information from the following service(s): transactions"));
        List<JsonNode> msgs = toolMessages(llm.seen.get(1));
        assertEquals("UNAVAILABLE", msgs.get(3).path("status").asText());
        assertEquals("PARTIALLY_COMPLETED", tracker.find(r.executionId(), "C001").getStatus().name());
    }

    @Test
    void circuitBreakerOpensAfterRepeatedFailures() {
        faults.set("disputes", true);
        String last = null;
        for (int i = 0; i < 6; i++) {
            llm.reset();
            llm.thenCalls(call("getCustomerDisputes", "{}")).thenText("x");
            chat("C001", null, "my disputes " + i);
            last = toolMessages(llm.seen.get(1)).get(0).path("message").asText();
        }
        assertTrue(last.contains("circuit open"), last);
    }

    @Test
    void llmOutageReturnsTheMenuOfSupportedActions() {
        llm.unavailable();
        ChatResponse r = chat("C001", null, "anything");
        assertTrue(r.fallback());
        assertEquals("FAILED", r.status());
        assertTrue(r.answer().contains("Transactions"));
        assertTrue(r.answer().contains("Cards"));
    }

    @Test
    void toolLoopStopsAtTheRoundLimit() {
        for (int i = 0; i < 6; i++) llm.thenCalls(call("getCustomerProfile", "{}"));
        llm.thenText("Stopping.");
        ChatResponse r = chat("C001", null, "loop");
        assertEquals("Stopping.", r.answer());
        assertEquals(7, llm.seen.size(), "six tool rounds plus the final call without tools");
    }

    @Test
    void cardNumbersTypedByTheCustomerNeverReachTheModel() {
        llm.thenText("ok");
        chat("C001", null, "my card is 4111 1111 1111 1111 please check");
        String sent = llm.seen.get(0).toString();
        assertFalse(sent.contains("4111 1111 1111 1111"));
        assertTrue(sent.contains("XXXX1111"));
    }

    private static JsonNode toolData(List<JsonNode> messages, int index) {
        return toolMessages(messages).get(index).path("data");
    }
}