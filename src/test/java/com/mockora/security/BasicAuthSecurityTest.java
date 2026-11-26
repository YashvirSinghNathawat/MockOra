package com.mockora.security;

import com.mockora.domain.User;
import com.mockora.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Base64;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:sqlite::memory:",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class BasicAuthSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private BCryptPasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
    }

    @Test
    void basicAuth_returns401WhenNoCredentialsProvided() throws Exception {
        mockMvc.perform(get("/odatav4/trippin/Airlines"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void basicAuth_returns401WhenUsernameIsUnknown() throws Exception {
        String credentials = Base64.getEncoder().encodeToString("unknown:password".getBytes());
        mockMvc.perform(get("/odatav4/trippin/Airlines")
                        .header("Authorization", "Basic " + credentials))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void basicAuth_returns401WhenPasswordIsWrong() throws Exception {
        User user = new User();
        user.setUsername("alice");
        user.setPassword(passwordEncoder.encode("correct"));
        user.setEnabled(1);
        userRepository.save(user);

        String credentials = Base64.getEncoder().encodeToString("alice:wrong".getBytes());
        mockMvc.perform(get("/odatav4/trippin/Airlines")
                        .header("Authorization", "Basic " + credentials))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void basicAuth_returns401WhenUserIsDisabled() throws Exception {
        User user = new User();
        user.setUsername("bob");
        user.setPassword(passwordEncoder.encode("secret"));
        user.setEnabled(0);
        userRepository.save(user);

        String credentials = Base64.getEncoder().encodeToString("bob:secret".getBytes());
        mockMvc.perform(get("/odatav4/trippin/Airlines")
                        .header("Authorization", "Basic " + credentials))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void basicAuth_allowsRequestWhenCredentialsAreValid() throws Exception {
        User user = new User();
        user.setUsername("carol");
        user.setPassword(passwordEncoder.encode("pass123"));
        user.setEnabled(1);
        userRepository.save(user);

        String credentials = Base64.getEncoder().encodeToString("carol:pass123".getBytes());
        mockMvc.perform(get("/odatav4/trippin/Airlines")
                        .header("Authorization", "Basic " + credentials))
                .andExpect(status().is(not(equalTo(401))));
    }

    @Test
    void registrationEndpoints_remainOpenWithNoAuth() throws Exception {
        mockMvc.perform(get("/clients"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/register/client")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().is(not(equalTo(401))));
    }
}
