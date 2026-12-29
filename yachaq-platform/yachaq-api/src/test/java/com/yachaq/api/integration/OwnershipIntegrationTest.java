package com.yachaq.api.integration;

import com.yachaq.api.YachaqApiApplication;
import com.yachaq.api.audit.AuditService;
import com.yachaq.api.auth.JwtTokenService;
import com.yachaq.core.domain.AuditReceipt;
import com.yachaq.core.domain.AuditReceipt.ActorType;
import com.yachaq.core.domain.AuditReceipt.EventType;
import com.yachaq.core.domain.ConsentContract;
import com.yachaq.core.domain.DSProfile;
import com.yachaq.core.domain.Device;
import com.yachaq.core.domain.Device.DeviceType;
import com.yachaq.core.domain.DeviceAttestation;
import com.yachaq.core.domain.DeviceAttestation.AttestationStatus;
import com.yachaq.core.domain.DeviceAttestation.AttestationType;
import com.yachaq.core.domain.DeviceAttestation.Platform;
import com.yachaq.core.repository.ConsentContractRepository;
import com.yachaq.core.repository.DSProfileRepository;
import com.yachaq.core.repository.DeviceAttestationRepository;
import com.yachaq.core.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP ownership tests: a second DS must get 403 on another DS's
 * audit, settlement, and attestation resources.
 */
@SpringBootTest(
    classes = YachaqApiApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@ActiveProfiles("test")
class OwnershipIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private DSProfileRepository dsProfileRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceAttestationRepository attestationRepository;

    @Autowired
    private ConsentContractRepository consentContractRepository;

    @Autowired
    private AuditService auditService;

    private String baseUrl;
    private HttpHeaders ownerHeaders;
    private HttpHeaders otherHeaders;
    private UUID ownerDsId;

    @BeforeEach
    void setUp() {
        baseUrl = "http://localhost:" + port + "/api/v1";

        ownerDsId = dsProfileRepository.save(new DSProfile(
                "owner-ds-" + UUID.randomUUID(), DSProfile.DSAccountType.DS_IND)).getId();
        UUID otherDsId = dsProfileRepository.save(new DSProfile(
                "other-ds-" + UUID.randomUUID(), DSProfile.DSAccountType.DS_IND)).getId();

        ownerHeaders = bearerHeaders(ownerDsId);
        otherHeaders = bearerHeaders(otherDsId);
    }

    private HttpHeaders bearerHeaders(UUID dsId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(jwtTokenService.issueTokens(
                dsId, UUID.randomUUID(),
                Set.of("consent:read", "consent:write", "audit:read", "wallet:read"))
                .accessToken());
        return headers;
    }

    private Device saveOwnedDevice() {
        return deviceRepository.save(Device.enroll(
                ownerDsId, "pubkey-" + UUID.randomUUID(), DeviceType.MOBILE_ANDROID));
    }

    private ConsentContract saveOwnedContract(UUID requesterId) {
        return consentContractRepository.save(ConsentContract.create(
                ownerDsId, requesterId, UUID.randomUUID(),
                "scope-" + UUID.randomUUID(), "purpose-" + UUID.randomUUID(),
                Instant.now(), Instant.now().plus(30, ChronoUnit.DAYS), BigDecimal.TEN));
    }

    // ==================== Audit ====================

    @Test
    void auditReceipts_secondDsGets403() {
        Device device = saveOwnedDevice();
        AuditReceipt receipt = auditService.appendReceipt(
                EventType.DEVICE_ATTESTATION, ownerDsId, ActorType.DS,
                device.getId(), "device", "details-hash");

        // The owner can read the receipt.
        ResponseEntity<Object> ownerResponse = restTemplate.exchange(
                baseUrl + "/audit/receipts/" + receipt.getId(),
                HttpMethod.GET, new HttpEntity<>(ownerHeaders), Object.class);
        assertThat(ownerResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

        // A second DS gets 403 on every receipt read and verification path.
        ResponseEntity<Object> getReceipt = restTemplate.exchange(
                baseUrl + "/audit/receipts/" + receipt.getId(),
                HttpMethod.GET, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(getReceipt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Object> verifyReceipt = restTemplate.exchange(
                baseUrl + "/audit/receipts/" + receipt.getId() + "/verify",
                HttpMethod.POST, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(verifyReceipt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Object> byResource = restTemplate.exchange(
                baseUrl + "/audit/receipts/resource/" + device.getId(),
                HttpMethod.GET, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(byResource.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void auditConsentReceipts_secondDsGets403() {
        ConsentContract contract = saveOwnedContract(UUID.randomUUID());

        ResponseEntity<Object> response = restTemplate.exchange(
                baseUrl + "/audit/receipts/consent/" + contract.getId(),
                HttpMethod.GET, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // ==================== Settlement ====================

    @Test
    void settlement_secondDsGets403() {
        ConsentContract contract = saveOwnedContract(UUID.randomUUID());

        ResponseEntity<Object> history = restTemplate.exchange(
                baseUrl + "/settlement/consent/" + contract.getId(),
                HttpMethod.GET, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(history.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        String body = """
            {
              "consentContractId": "%s",
              "dsId": "%s",
              "escrowAccountId": "%s",
              "amount": 10
            }
            """.formatted(contract.getId(), contractDsIdClaim(otherHeaders), UUID.randomUUID());

        ResponseEntity<Object> process = restTemplate.exchange(
                baseUrl + "/settlement/process",
                HttpMethod.POST, new HttpEntity<>(body, otherHeaders), Object.class);
        assertThat(process.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private UUID contractDsIdClaim(HttpHeaders otherHeaders) {
        String token = otherHeaders.getFirst(HttpHeaders.AUTHORIZATION).substring("Bearer ".length());
        return jwtTokenService.validateAccessToken(token).dsId();
    }

    // ==================== Attestation ====================

    @Test
    void attestation_secondDsGets403() {
        Device device = saveOwnedDevice();
        DeviceAttestation attestation = attestationRepository.save(DeviceAttestation.create(
                device.getId(), Platform.ANDROID, AttestationType.SAFETYNET,
                "proof-" + UUID.randomUUID(), "hash", "nonce-" + UUID.randomUUID()));

        ResponseEntity<Object> verify = restTemplate.exchange(
                baseUrl + "/attestation/" + attestation.getId() + "/verify",
                HttpMethod.POST, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(verify.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Object> status = restTemplate.exchange(
                baseUrl + "/attestation/device/" + device.getId() + "/status",
                HttpMethod.GET, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Object> refresh = restTemplate.exchange(
                baseUrl + "/attestation/device/" + device.getId() + "/refresh",
                HttpMethod.POST, new HttpEntity<>(otherHeaders), Object.class);
        assertThat(refresh.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        String collectBody = """
            {
              "deviceId": "%s",
              "platform": "ANDROID",
              "attestationProof": "proof-value",
              "nonce": "nonce-%s"
            }
            """.formatted(device.getId(), UUID.randomUUID());

        ResponseEntity<Object> collect = restTemplate.exchange(
                baseUrl + "/attestation/collect",
                HttpMethod.POST, new HttpEntity<>(collectBody, otherHeaders), Object.class);
        assertThat(collect.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
