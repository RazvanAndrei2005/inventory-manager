package com.inventory.manager.integration;

import com.inventory.manager.dto.LoginRequestDto;
import com.inventory.manager.dto.RegisterRequestDto;
import com.inventory.manager.entity.LowStockAlertSettings;
import com.inventory.manager.repository.AdminAuditLogRepository;
import com.inventory.manager.repository.CategoryRepository;
import com.inventory.manager.repository.LowStockAlertRepository;
import com.inventory.manager.repository.LowStockAlertSettingsRepository;
import com.inventory.manager.repository.OrderRepository;
import com.inventory.manager.repository.ProductImageRepository;
import com.inventory.manager.repository.ProductRepository;
import com.inventory.manager.repository.RefreshTokenRepository;
import com.inventory.manager.repository.UserRepository;
import com.inventory.manager.security.RevokedAccessTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    private static final Set<String> SEEDED_USERNAMES = Set.of("admin", "manager");

    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    static {
        postgres.start();
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected RefreshTokenRepository refreshTokenRepository;

    @Autowired
    protected OrderRepository orderRepository;

    @Autowired
    protected ProductRepository productRepository;

    @Autowired
    protected ProductImageRepository productImageRepository;

    @Autowired
    protected CategoryRepository categoryRepository;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected AdminAuditLogRepository adminAuditLogRepository;

    @Autowired
    protected LowStockAlertRepository lowStockAlertRepository;

    @Autowired
    protected LowStockAlertSettingsRepository lowStockAlertSettingsRepository;

    @Autowired
    protected RevokedAccessTokenService revokedAccessTokenService;

    @BeforeEach
    void cleanDatabase() {
        revokedAccessTokenService.clearAll();
        lowStockAlertRepository.deleteAll();
        lowStockAlertSettingsRepository.save(new LowStockAlertSettings(
                LowStockAlertSettings.SINGLETON_ID,
                true,
                LowStockAlertSettings.DEFAULT_THRESHOLD,
                null,
                java.time.Instant.now()
        ));
        adminAuditLogRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        orderRepository.deleteAll();
        productImageRepository.deleteAll();
        productRepository.deleteAll();
        categoryRepository.deleteAll();
        userRepository.findAll().stream()
                .filter(user -> !SEEDED_USERNAMES.contains(user.getUsername()))
                .forEach(userRepository::delete);
    }

    protected String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequestDto(username, password))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asString();
    }

    protected String registerAndGetToken(String username, String email, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequestDto(username, email, password))))
                .andExpect(status().isCreated());
        return loginAndGetToken(username, password);
    }
}
