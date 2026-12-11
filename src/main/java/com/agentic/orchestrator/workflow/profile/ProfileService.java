package com.agentic.orchestrator.workflow.profile;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.util.Masking;
import com.agentic.orchestrator.workflow.profile.ProfileDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Customer Profile workflow. Owns customers, addresses, contacts and change history. */
@Service
public class ProfileService implements com.agentic.orchestrator.common.CustomerDirectory {

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern MOBILE = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern POSTAL = Pattern.compile("^\\d{6}$");

    private final CustomerRepository customers;
    private final CustomerAddressRepository addresses;
    private final CustomerContactRepository contacts;
    private final ProfileChangeHistoryRepository history;

    public ProfileService(CustomerRepository customers, CustomerAddressRepository addresses,
                          CustomerContactRepository contacts, ProfileChangeHistoryRepository history) {
        this.customers = customers;
        this.addresses = addresses;
        this.contacts = contacts;
        this.history = history;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean exists(String customerId) {
        return customers.existsById(customerId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerSummary> all() {
        return customers.findAll(org.springframework.data.domain.Sort.by("id")).stream()
                .map(c -> new CustomerSummary(c.getId(), c.getFullName())).toList();
    }

    @Transactional(readOnly = true)
    public ProfileView getProfile(String customerId) {
        Customer c = customer(customerId);
        CustomerContact contact = contacts.findByCustomerId(customerId).orElse(null);
        return new ProfileView(c.getId(), c.getFullName(), c.getDateOfBirth(), c.getSegment(),
                contact == null ? null : Masking.email(contact.getEmail()),
                contact == null ? null : Masking.mobile(contact.getMobile()),
                c.getPreferredLanguage(), c.isNotifyEmail(), c.isNotifySms(), c.getStatementDelivery(),
                c.getKycStatus());
    }

    @Transactional(readOnly = true)
    public List<AddressView> getAddresses(String customerId) {
        customer(customerId);
        return addresses.findByCustomerId(customerId).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public KycView getKyc(String customerId) {
        Customer c = customer(customerId);
        return new KycView(c.getId(), c.getKycStatus(), c.getKycVerifiedAt());
    }

    @Transactional(readOnly = true)
    public List<ProfileChangeHistory> recentChanges(String customerId) {
        return history.findTop10ByCustomerIdOrderByChangedAtDesc(customerId);
    }

    /** Validates the change and describes it. Modifies nothing. */
    @Transactional(readOnly = true)
    public Map<String, Object> previewAddressUpdate(String customerId, AddressUpdate u) {
        customer(customerId);
        validate(u);
        AddressView current = addresses.findByCustomerIdAndAddressType(customerId, u.addressType())
                .map(this::view).orElse(null);
        AddressView proposed = new AddressView(u.addressType().name(), u.line1().trim(), blankToNull(u.line2()),
                u.city().trim(), u.state().trim(), u.postalCode().trim(), country(u), null);
        return Map.of("action", "Update " + u.addressType().name().toLowerCase() + " address",
                "current", current == null ? "none on file" : current, "proposed", proposed);
    }

    @Transactional
    public AddressView updateAddress(String customerId, AddressUpdate u) {
        customer(customerId);
        validate(u);
        CustomerAddress a = addresses.findByCustomerIdAndAddressType(customerId, u.addressType()).orElseGet(() -> {
            CustomerAddress n = new CustomerAddress();
            n.setId(customerId + "-ADDR-" + u.addressType().name());
            n.setCustomerId(customerId);
            n.setAddressType(u.addressType());
            return n;
        });
        String old = a.getLine1() == null ? null : format(view(a));
        a.setLine1(u.line1().trim());
        a.setLine2(blankToNull(u.line2()));
        a.setCity(u.city().trim());
        a.setState(u.state().trim());
        a.setPostalCode(u.postalCode().trim());
        a.setCountry(country(u));
        a.setUpdatedAt(Instant.now());
        addresses.save(a);
        record(customerId, "ADDRESS_" + u.addressType(), old, format(view(a)));
        return view(a);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewContactUpdate(String customerId, ContactUpdate u) {
        customer(customerId);
        validate(u);
        CustomerContact c = contacts.findByCustomerId(customerId).orElseThrow(() -> DomainException.notFound("Contact record"));
        Map<String, Object> current = new java.util.LinkedHashMap<>();
        Map<String, Object> proposed = new java.util.LinkedHashMap<>();
        if (u.email() != null) {
            current.put("email", Masking.email(c.getEmail()));
            proposed.put("email", u.email().trim());
        }
        if (u.mobile() != null) {
            current.put("mobile", Masking.mobile(c.getMobile()));
            proposed.put("mobile", normalizeMobile(u.mobile()));
        }
        return Map.of("action", "Update contact details", "current", current, "proposed", proposed);
    }

    @Transactional
    public Map<String, Object> updateContact(String customerId, ContactUpdate u) {
        customer(customerId);
        validate(u);
        CustomerContact c = contacts.findByCustomerId(customerId).orElseThrow(() -> DomainException.notFound("Contact record"));
        if (u.email() != null) {
            record(customerId, "EMAIL", Masking.email(c.getEmail()), Masking.email(u.email().trim()));
            c.setEmail(u.email().trim());
        }
        if (u.mobile() != null) {
            String m = normalizeMobile(u.mobile());
            record(customerId, "MOBILE", Masking.mobile(c.getMobile()), Masking.mobile(m));
            c.setMobile(m);
        }
        c.setUpdatedAt(Instant.now());
        contacts.save(c);
        return Map.of("email", Masking.email(c.getEmail()), "mobile", Masking.mobile(c.getMobile()));
    }

    private void validate(AddressUpdate u) {
        if (u.addressType() == null) throw new DomainException("Address type must be RESIDENTIAL or COMMUNICATION.");
        if (isBlank(u.line1()) || u.line1().trim().length() < 5) throw new DomainException("Address line 1 is required (at least 5 characters).");
        if (isBlank(u.city())) throw new DomainException("City is required.");
        if (isBlank(u.state())) throw new DomainException("State is required.");
        if (isBlank(u.postalCode()) || !POSTAL.matcher(u.postalCode().trim()).matches()) {
            throw new DomainException("Postal code must be 6 digits.");
        }
    }

    private void validate(ContactUpdate u) {
        if (u.email() == null && u.mobile() == null) throw new DomainException("Provide an email address, a mobile number, or both.");
        if (u.email() != null && !EMAIL.matcher(u.email().trim()).matches()) throw new DomainException("The email address is not valid.");
        if (u.mobile() != null && !MOBILE.matcher(normalizeMobile(u.mobile())).matches()) {
            throw new DomainException("The mobile number must be a 10-digit Indian number.");
        }
    }

    private static String normalizeMobile(String m) {
        String d = m.replaceAll("[^0-9]", "");
        return d.length() == 12 && d.startsWith("91") ? d.substring(2) : d;
    }

    private Customer customer(String customerId) {
        return customers.findById(customerId).orElseThrow(() -> DomainException.notFound("Customer"));
    }

    private AddressView view(CustomerAddress a) {
        return new AddressView(a.getAddressType().name(), a.getLine1(), a.getLine2(), a.getCity(), a.getState(),
                a.getPostalCode(), a.getCountry(), a.getUpdatedAt());
    }

    private static String format(AddressView a) {
        return String.join(", ", java.util.stream.Stream.of(a.line1(), a.line2(), a.city(), a.state(), a.postalCode(), a.country())
                .filter(s -> s != null && !s.isBlank()).toList());
    }

    private void record(String customerId, String type, String oldV, String newV) {
        ProfileChangeHistory h = new ProfileChangeHistory();
        h.setCustomerId(customerId);
        h.setChangeType(type);
        h.setOldValue(oldV);
        h.setNewValue(newV);
        h.setChangedAt(Instant.now());
        history.save(h);
    }

    private static String country(AddressUpdate u) {
        return isBlank(u.country()) ? "India" : u.country().trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String blankToNull(String s) {
        return isBlank(s) ? null : s.trim();
    }
}

