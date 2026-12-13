package de.toengi.cili;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.toengi.cili.model.entity.Customer;
import de.toengi.cili.model.entity.User;
import de.toengi.cili.model.enums.UserRole;
import de.toengi.cili.repository.CustomerRepository;
import de.toengi.cili.repository.MailflowInstanceRepository;
import de.toengi.cili.repository.MailflowStepStatusRepository;
import de.toengi.cili.repository.UserRepository;
import de.toengi.cili.security.CiliUserDetails;
import de.toengi.cili.security.JwtTokenProvider;
import de.toengi.cili.service.MailflowStepProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MailflowIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired UserRepository userRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired MailflowInstanceRepository instanceRepository;
    @Autowired MailflowStepStatusRepository stepRepository;
    @Autowired MailflowStepProcessor stepProcessor;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private User sponsorA;
    private String tokenA;
    private String adminToken;
    private Customer customer;

    @BeforeEach
    void setUp() {
        stepRepository.deleteAll();
        instanceRepository.deleteAll();
        customerRepository.deleteAll();
        userRepository.deleteAll();

        sponsorA = userRepository.save(User.builder()
                .username("sponsorA").email("sponsora@test.com").passwordHash("x").build());
        tokenA = jwtTokenProvider.generateAccessToken(new CiliUserDetails(sponsorA));
        User admin = userRepository.save(User.builder()
                .username("admin-test").email("admin-test@test.com").passwordHash("x")
                .role(UserRole.ADMIN).build());
        adminToken = jwtTokenProvider.generateAccessToken(new CiliUserDetails(admin));

        customer = customerRepository.save(Customer.builder()
                .name("Anna Beispiel").email("anna-" + UUID.randomUUID() + "@example.com")
                .sponsorUserId(sponsorA.getId()).consentGranted(true)
                .consentGrantedAt(LocalDateTime.now())
                .unsubscribeToken(UUID.randomUUID().toString())
                .build());
    }

    @Test
    void listAvailable_returnsEmptyByDefault() throws Exception {
        mockMvc.perform(get("/api/mailflows").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void startFlow_unknownFlowName_returns404() throws Exception {
        String body = objectMapper.writeValueAsString(new StartReq("does-not-exist"));

        mockMvc.perform(post("/api/customers/{id}/mailflows", customer.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void nonAdmin_cannotUseMailflowEndpoints_evenForOwnCustomer() throws Exception {
        // Mailflows hängen an der Kundenverwaltung und sind damit Admin-only
        String body = objectMapper.writeValueAsString(new StartReq("onboarding"));

        mockMvc.perform(get("/api/mailflows").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/customers/{id}/mailflows", customer.getId())
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/customers/{id}/mailflows", customer.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());
    }

    @Test
    void listInstances_noInstancesYet_returnsEmptyList() throws Exception {
        mockMvc.perform(get("/api/customers/{id}/mailflows", customer.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void sendStepNow_nonAdmin_returns403() throws Exception {
        var instance = instanceRepository.save(de.toengi.cili.model.entity.MailflowInstance.builder()
                .customerId(customer.getId()).flowName("onboarding")
                .startedAt(LocalDateTime.now()).createdByUserId(sponsorA.getId()).build());
        var step = stepRepository.save(de.toengi.cili.model.entity.MailflowStepStatus.builder()
                .instanceId(instance.getId()).stepId("welcome")
                .scheduledFor(java.time.LocalDate.now().plusDays(30))
                .status(de.toengi.cili.model.enums.MailflowStepState.PENDING).build());

        mockMvc.perform(post("/api/customers/{customerId}/mailflows/{instanceId}/steps/{stepId}/send-now",
                        customer.getId(), instance.getId(), step.getStepId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());
    }

    @Test
    void sendStepNow_asAdmin_ignoresScheduledDate() throws Exception {
        customer.setConsentGranted(false);
        customer.setConsentRevokedAt(LocalDateTime.now());
        customerRepository.save(customer);

        var instance = instanceRepository.save(de.toengi.cili.model.entity.MailflowInstance.builder()
                .customerId(customer.getId()).flowName("onboarding")
                .startedAt(LocalDateTime.now()).createdByUserId(sponsorA.getId()).build());
        var step = stepRepository.save(de.toengi.cili.model.entity.MailflowStepStatus.builder()
                .instanceId(instance.getId()).stepId("welcome")
                .scheduledFor(java.time.LocalDate.now().plusDays(30))
                .status(de.toengi.cili.model.enums.MailflowStepState.PENDING).build());

        mockMvc.perform(post("/api/customers/{customerId}/mailflows/{instanceId}/steps/{stepId}/send-now",
                        customer.getId(), instance.getId(), step.getStepId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].status").value("SKIPPED"));

        var reloaded = stepRepository.findById(step.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(de.toengi.cili.model.enums.MailflowStepState.SKIPPED);
    }

    @Test
    void deleteInstance_completedInstance_deletesInstanceAndSteps() throws Exception {
        var instance = instanceRepository.save(de.toengi.cili.model.entity.MailflowInstance.builder()
                .customerId(customer.getId()).flowName("onboarding")
                .startedAt(LocalDateTime.now()).createdByUserId(sponsorA.getId()).build());
        var step = stepRepository.save(de.toengi.cili.model.entity.MailflowStepStatus.builder()
                .instanceId(instance.getId()).stepId("welcome")
                .scheduledFor(java.time.LocalDate.now())
                .status(de.toengi.cili.model.enums.MailflowStepState.SENT).build());

        mockMvc.perform(delete("/api/customers/{customerId}/mailflows/{instanceId}",
                        customer.getId(), instance.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        assertThat(instanceRepository.findById(instance.getId())).isEmpty();
        assertThat(stepRepository.findById(step.getId())).isEmpty();
    }

    @Test
    void deleteInstance_runningInstance_deletesInstanceAndSteps() throws Exception {
        var instance = instanceRepository.save(de.toengi.cili.model.entity.MailflowInstance.builder()
                .customerId(customer.getId()).flowName("onboarding")
                .startedAt(LocalDateTime.now()).createdByUserId(sponsorA.getId()).build());
        var step = stepRepository.save(de.toengi.cili.model.entity.MailflowStepStatus.builder()
                .instanceId(instance.getId()).stepId("welcome")
                .scheduledFor(java.time.LocalDate.now())
                .status(de.toengi.cili.model.enums.MailflowStepState.PENDING).build());

        mockMvc.perform(delete("/api/customers/{customerId}/mailflows/{instanceId}",
                        customer.getId(), instance.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        assertThat(instanceRepository.findById(instance.getId())).isEmpty();
        assertThat(stepRepository.findById(step.getId())).isEmpty();
    }

    @Test
    void deleteInstance_nonAdmin_returns403EvenForOwnCustomer() throws Exception {

        var instance = instanceRepository.save(de.toengi.cili.model.entity.MailflowInstance.builder()
                .customerId(customer.getId()).flowName("onboarding")
                .startedAt(LocalDateTime.now()).createdByUserId(sponsorA.getId()).build());
        stepRepository.save(de.toengi.cili.model.entity.MailflowStepStatus.builder()
                .instanceId(instance.getId()).stepId("welcome")
                .scheduledFor(java.time.LocalDate.now())
                .status(de.toengi.cili.model.enums.MailflowStepState.SENT).build());

        mockMvc.perform(delete("/api/customers/{customerId}/mailflows/{instanceId}",
                        customer.getId(), instance.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());
        assertThat(instanceRepository.findById(instance.getId())).isPresent();
    }

    @Test
    void processDueSteps_customerOptedOut_marksAllDueStepsSkipped() {
        customer.setConsentGranted(false);
        customer.setConsentRevokedAt(LocalDateTime.now());
        customerRepository.save(customer);

        var instance = instanceRepository.save(de.toengi.cili.model.entity.MailflowInstance.builder()
                .customerId(customer.getId()).flowName("onboarding")
                .startedAt(LocalDateTime.now()).createdByUserId(sponsorA.getId()).build());
        var step = stepRepository.save(de.toengi.cili.model.entity.MailflowStepStatus.builder()
                .instanceId(instance.getId()).stepId("welcome")
                .scheduledFor(java.time.LocalDate.now())
                .status(de.toengi.cili.model.enums.MailflowStepState.PENDING).build());

        stepProcessor.processDueSteps();

        var reloaded = stepRepository.findById(step.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(de.toengi.cili.model.enums.MailflowStepState.SKIPPED);
    }

    private record StartReq(String flowName) {}
}
