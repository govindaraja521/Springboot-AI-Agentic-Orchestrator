package com.agentic.orchestrator.workflow.profile;

import java.time.Instant;
import java.time.LocalDate;

public final class ProfileDtos {

    private ProfileDtos() {}

    public record ProfileView(String customerId, String fullName, LocalDate dateOfBirth, String segment,
                              String email, String mobile, String preferredLanguage,
                              boolean emailNotifications, boolean smsNotifications, String statementDelivery,
                              KycStatus kycStatus) {}

    public record AddressView(String addressType, String line1, String line2, String city, String state,
                              String postalCode, String country, Instant updatedAt) {}

    public record KycView(String customerId, KycStatus status, Instant verifiedAt) {}

    public record AddressUpdate(AddressType addressType, String line1, String line2, String city, String state,
                                String postalCode, String country) {}

    public record ContactUpdate(String email, String mobile) {}
}
