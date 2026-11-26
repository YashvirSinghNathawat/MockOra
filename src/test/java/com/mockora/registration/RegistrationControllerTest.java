package com.mockora.registration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockora.domain.Client;
import com.mockora.domain.User;
import com.mockora.repository.ClientRepository;
import com.mockora.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:sqlite::memory:",
        "spring.datasource.driver-class-name=org.sqlite.JDBC",
        "spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class RegistrationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @BeforeEach
    void setUp() {
        clientRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void registerClient_returns201WithClientIdAndSecret() throws Exception {
        MvcResult result = mockMvc.perform(post("/register/client")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();

        RegisterClientResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), RegisterClientResponse.class);
        assertThat(response.clientId()).isNotBlank();
        assertThat(response.clientSecret()).isNotBlank();
    }

    @Test
    void registerClient_hashesSecretInDatabase() throws Exception {
        MvcResult result = mockMvc.perform(post("/register/client")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();

        RegisterClientResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), RegisterClientResponse.class);

        Client saved = clientRepository.findById(response.clientId()).orElseThrow();
        assertThat(saved.getClientSecret()).isNotEqualTo(response.clientSecret());
        assertThat(encoder.matches(response.clientSecret(), saved.getClientSecret())).isTrue();
    }

    @Test
    void registerClient_acceptsOptionalClientName() throws Exception {
        MvcResult result = mockMvc.perform(post("/register/client")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientName\":\"My App\"}"))
                .andExpect(status().isCreated())
                .andReturn();

        RegisterClientResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), RegisterClientResponse.class);
        Client saved = clientRepository.findById(response.clientId()).orElseThrow();
        assertThat(saved.getDescription()).isEqualTo("My App");
    }

    @Test
    void registerClient_acceptsOptionalDescription() throws Exception {
        MvcResult result = mockMvc.perform(post("/register/client")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"some desc\"}"))
                .andExpect(status().isCreated())
                .andReturn();

        RegisterClientResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), RegisterClientResponse.class);
        Client saved = clientRepository.findById(response.clientId()).orElseThrow();
        assertThat(saved.getDescription()).isEqualTo("some desc");
    }

    @Test
    void registerClient_generatesUniqueClientIds() throws Exception {
        MvcResult r1 = mockMvc.perform(post("/register/client")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated()).andReturn();
        MvcResult r2 = mockMvc.perform(post("/register/client")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated()).andReturn();

        String id1 = objectMapper.readValue(r1.getResponse().getContentAsString(), RegisterClientResponse.class).clientId();
        String id2 = objectMapper.readValue(r2.getResponse().getContentAsString(), RegisterClientResponse.class).clientId();
        assertThat(id1).isNotEqualTo(id2);
    }

    @Test
    void registerUser_returns201AndPersistsUser() throws Exception {
        mockMvc.perform(post("/register/user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"u1\",\"password\":\"p1\"}"))
                .andExpect(status().isCreated());

        User saved = userRepository.findById("u1").orElseThrow();
        assertThat(saved.getUsername()).isEqualTo("u1");
        assertThat(encoder.matches("p1", saved.getPassword())).isTrue();
    }

    @Test
    void registerUser_hashesPassword() throws Exception {
        mockMvc.perform(post("/register/user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"u1\",\"password\":\"p1\"}"))
                .andExpect(status().isCreated());

        User saved = userRepository.findById("u1").orElseThrow();
        assertThat(saved.getPassword()).isNotEqualTo("p1");
    }

    @Test
    void registerUser_returns409WhenUsernameAlreadyExists() throws Exception {
        User existing = new User();
        existing.setUsername("u1");
        existing.setPassword("hashed");
        userRepository.save(existing);

        mockMvc.perform(post("/register/user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"u1\",\"password\":\"p1\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void registerUser_returns400WhenUsernameMissing() throws Exception {
        mockMvc.perform(post("/register/user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"p1\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void registerUser_returns400WhenPasswordMissing() throws Exception {
        mockMvc.perform(post("/register/user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"u1\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getClients_returnsAllClients() throws Exception {
        Client c1 = new Client(); c1.setClientId("id1"); c1.setClientSecret("h1");
        Client c2 = new Client(); c2.setClientId("id2"); c2.setClientSecret("h2");
        clientRepository.saveAll(java.util.List.of(c1, c2));

        mockMvc.perform(get("/clients"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.length()").value(2))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[*].clientId", org.hamcrest.Matchers.containsInAnyOrder("id1", "id2")));
    }

    @Test
    void getClients_doesNotExposeClientSecret() throws Exception {
        Client c = new Client(); c.setClientId("id1"); c.setClientSecret("hashed");
        clientRepository.save(c);

        String body = mockMvc.perform(get("/clients"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("clientSecret");
    }

    @Test
    void deleteClient_returns204AndRemovesClient() throws Exception {
        Client c = new Client(); c.setClientId("id1"); c.setClientSecret("hashed");
        clientRepository.save(c);

        mockMvc.perform(delete("/clients/id1"))
                .andExpect(status().isNoContent());
        assertThat(clientRepository.findById("id1")).isEmpty();
    }

    @Test
    void deleteClient_returns404WhenNotFound() throws Exception {
        mockMvc.perform(delete("/clients/nonexistent"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getUsers_returnsAllUsers() throws Exception {
        User u1 = new User(); u1.setUsername("u1"); u1.setPassword("h1");
        User u2 = new User(); u2.setUsername("u2"); u2.setPassword("h2");
        userRepository.saveAll(java.util.List.of(u1, u2));

        mockMvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.length()").value(2))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[*].username", org.hamcrest.Matchers.containsInAnyOrder("u1", "u2")));
    }

    @Test
    void getUsers_doesNotExposePassword() throws Exception {
        User u = new User(); u.setUsername("u1"); u.setPassword("hashed");
        userRepository.save(u);

        String body = mockMvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("password");
    }

    @Test
    void deleteUser_returns204AndRemovesUser() throws Exception {
        User u = new User(); u.setUsername("u1"); u.setPassword("hashed");
        userRepository.save(u);

        mockMvc.perform(delete("/users/u1"))
                .andExpect(status().isNoContent());
        assertThat(userRepository.findById("u1")).isEmpty();
    }

    @Test
    void deleteUser_returns404WhenNotFound() throws Exception {
        mockMvc.perform(delete("/users/nonexistent"))
                .andExpect(status().isNotFound());
    }
}
