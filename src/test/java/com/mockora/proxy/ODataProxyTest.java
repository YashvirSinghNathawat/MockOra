package com.mockora.proxy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.mockora.domain.Client;
import com.mockora.domain.User;
import com.mockora.repository.ClientRepository;
import com.mockora.repository.UserRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:sqlite::memory:",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ODataProxyTest {

    static WireMockServer wireMock = new WireMockServer(wireMockConfig().dynamicPort());

    @BeforeAll
    static void startWireMock() {
        wireMock.start();
        WireMock.configureFor("localhost", wireMock.port());
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @DynamicPropertySource
    static void upstreamBaseUrl(DynamicPropertyRegistry registry) {
        registry.add("mockora.upstream.base-url",
                () -> "http://localhost:" + wireMock.port() + "/TripPin/");
    }

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ClientRepository clientRepository;

    @Autowired
    BCryptPasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        wireMock.resetAll();
        wireMock.stubFor(any(urlMatching("/TripPin/.*"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"value\":[]}")));

        userRepository.deleteAll();
        clientRepository.deleteAll();
    }

    @Test
    void proxy_forwardsGetRequestToUpstream() {
        saveUser("user1", "pass1");

        ResponseEntity<String> response = restTemplate
                .withBasicAuth("user1", "pass1")
                .getForEntity(localUrl("/odatav4/trippin/Airlines"), String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("{\"value\":[]}");
        wireMock.verify(getRequestedFor(urlMatching("/TripPin/Airlines")));
    }

    @Test
    void proxy_stripsAuthorizationHeaderFromUpstreamRequest() {
        saveUser("user1", "pass1");

        restTemplate.withBasicAuth("user1", "pass1")
                .getForEntity(localUrl("/odatav4/trippin/Airlines"), String.class);

        wireMock.verify(getRequestedFor(urlMatching("/TripPin/Airlines"))
                .withoutHeader("Authorization"));
    }

    @Test
    void proxy_preservesQueryStringParameters() {
        saveUser("user1", "pass1");

        restTemplate.withBasicAuth("user1", "pass1")
                .getForEntity(localUrl("/odatav4/trippin/Airlines?$top=5&$select=Name"), String.class);

        wireMock.verify(getRequestedFor(urlPathEqualTo("/TripPin/Airlines"))
                .withQueryParam("$top", equalTo("5"))
                .withQueryParam("$select", equalTo("Name")));
    }

    @Test
    void proxy_preservesContentTypeAndAcceptHeaders() {
        saveUser("user1", "pass1");

        HttpHeaders headers = new HttpHeaders();
        headers.set("Accept", "application/json");
        HttpEntity<Void> entity = new HttpEntity<>(null, headers);

        restTemplate.withBasicAuth("user1", "pass1")
                .exchange(localUrl("/odatav4/trippin/Airlines"),
                        HttpMethod.GET, entity, String.class);

        wireMock.verify(getRequestedFor(urlMatching("/TripPin/Airlines"))
                .withHeader("Accept", equalTo("application/json")));
    }

    @Test
    void proxy_forwardsPostRequestWithBody() {
        saveUser("user1", "pass1");

        wireMock.stubFor(post(urlMatching("/TripPin/Airlines"))
                .willReturn(aResponse().withStatus(201).withBody("{\"created\":true}")));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> entity = new HttpEntity<>("{\"Name\":\"TestAir\"}", headers);

        ResponseEntity<String> response = restTemplate.withBasicAuth("user1", "pass1")
                .exchange(localUrl("/odatav4/trippin/Airlines"),
                        HttpMethod.POST, entity, String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        wireMock.verify(postRequestedFor(urlMatching("/TripPin/Airlines"))
                .withRequestBody(equalToJson("{\"Name\":\"TestAir\"}"))
                .withHeader("Content-Type", containing("application/json")));
    }

    @Test
    void proxy_returnsUpstreamStatusCodeUnchanged() {
        saveUser("user1", "pass1");

        wireMock.stubFor(get(urlMatching("/TripPin/NotFound"))
                .willReturn(aResponse().withStatus(404).withBody("Not Found")));

        ResponseEntity<String> response = restTemplate.withBasicAuth("user1", "pass1")
                .getForEntity(localUrl("/odatav4/trippin/NotFound"), String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
    }

    @Test
    @SuppressWarnings("unchecked")
    void proxy_worksWithBearerToken() {
        Client client = new Client();
        client.setClientId("proxy-client");
        client.setClientSecret(passwordEncoder.encode("proxy-secret"));
        client.setEnabled(1);
        clientRepository.save(client);

        HttpHeaders tokenHeaders = new HttpHeaders();
        tokenHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> tokenBody = new LinkedMultiValueMap<>();
        tokenBody.add("grant_type", "client_credentials");
        tokenBody.add("client_id", "proxy-client");
        tokenBody.add("client_secret", "proxy-secret");
        ResponseEntity<Map> tokenResponse = restTemplate.postForEntity(
                localUrl("/oauth2/token"),
                new HttpEntity<>(tokenBody, tokenHeaders), Map.class);
        String token = (String) tokenResponse.getBody().get("access_token");

        HttpHeaders reqHeaders = new HttpHeaders();
        reqHeaders.setBearerAuth(token);
        ResponseEntity<String> response = restTemplate.exchange(
                localUrl("/odatav4/trippin/Airlines"),
                HttpMethod.GET, new HttpEntity<>(reqHeaders), String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        wireMock.verify(getRequestedFor(urlMatching("/TripPin/Airlines"))
                .withoutHeader("Authorization"));
    }

    private void saveUser(String username, String password) {
        User user = new User();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(password));
        user.setEnabled(1);
        userRepository.save(user);
    }

    private String localUrl(String path) {
        return "http://localhost:" + port + path;
    }
}
