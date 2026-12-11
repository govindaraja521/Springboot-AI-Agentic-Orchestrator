package com.agentic.orchestrator.workflow.profile;

import com.agentic.orchestrator.tools.Schema;
import com.agentic.orchestrator.tools.SimpleTool;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.agentic.orchestrator.workflow.profile.ProfileDtos.*;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** Tools exposed by the Customer Profile workflow. */
@Component
public class ProfileTools implements ToolProvider {

    private static final String DOMAIN = "profile";
    private final ProfileService service;

    public ProfileTools(ProfileService service) {
        this.service = service;
    }

    @Override
    public List<ToolDefinition> tools() {
        Schema addressSchema = Schema.object()
                .enumeration("addressType", "Which address to change.", true, "RESIDENTIAL", "COMMUNICATION")
                .string("line1", "House/flat number and street.", true)
                .string("line2", "Area or landmark.", false)
                .string("city", "City.", true)
                .string("state", "State.", true)
                .string("postalCode", "6-digit postal code.", true)
                .string("country", "Country, defaults to India.", false);
        Schema contactSchema = Schema.object()
                .string("email", "New email address.", false)
                .string("mobile", "New 10-digit mobile number.", false);

        return List.of(
            SimpleTool.read("getCustomerProfile", DOMAIN,
                    "Get the customer's profile: name, segment, masked email and mobile, notification preferences and KYC status.")
                .handler((ctx, a) -> service.getProfile(ctx.customerId())),

            SimpleTool.read("getCustomerAddresses", DOMAIN,
                    "Get the customer's residential and communication addresses.")
                .handler((ctx, a) -> service.getAddresses(ctx.customerId())),

            SimpleTool.read("getKycStatus", DOMAIN, "Get the customer's KYC verification status.")
                .handler((ctx, a) -> service.getKyc(ctx.customerId())),

            SimpleTool.write("updateCustomerAddress", DOMAIN,
                    "Change the residential or communication address. Ask the customer for every required field that is missing before calling.")
                .params(addressSchema)
                .preview((ctx, a) -> service.previewAddressUpdate(ctx.customerId(), address(a)))
                .handler((ctx, a) -> service.updateAddress(ctx.customerId(), address(a))),

            SimpleTool.write("updateCustomerContact", DOMAIN,
                    "Change the customer's email address and/or mobile number.")
                .params(contactSchema)
                .preview((ctx, a) -> service.previewContactUpdate(ctx.customerId(), contact(a)))
                .handler((ctx, a) -> service.updateContact(ctx.customerId(), contact(a)))
        );
    }

    private static AddressUpdate address(JsonNode a) {
        return new AddressUpdate(AddressType.valueOf(text(a, "addressType")), text(a, "line1"), text(a, "line2"),
                text(a, "city"), text(a, "state"), text(a, "postalCode"), text(a, "country"));
    }

    private static ContactUpdate contact(JsonNode a) {
        return new ContactUpdate(text(a, "email"), text(a, "mobile"));
    }

    static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }
}

