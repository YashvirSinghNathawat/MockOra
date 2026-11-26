package com.mockora.security;

import com.mockora.domain.Client;
import com.mockora.repository.ClientRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:sqlite::memory:",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ClientCredentialsTokenTest {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    ClientRepository clientRepository;

    @Autowired
    BCryptPasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        clientRepository.deleteAll();
    }

    @Test
    void tokenEndpoint_returns401WhenClientIdIsUnknown() {
        ResponseEntity<String> response = postToken("unknown-client", "any-secret");
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void tokenEndpoint_returns401WhenClientSecretIsWrong() {
        saveClient("my-client", "correct-secret", 1);
        ResponseEntity<String> response = postToken("my-client", "wrong-secret");
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void tokenEndpoint_returns401WhenClientIsDisabled() {
        saveClient("disabled-client", "secret", 0);
        ResponseEntity<String> response = postToken("disabled-client", "secret");
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    @SuppressWarnings("unchecked")
    void tokenEndpoint_issuesJwtOnValidCredentials_formBody() {
        saveClient("form-client", "form-secret", 1);
        ResponseEntity<Map> response = postTokenAsMap("form-client", "form-secret");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKey("access_token");
        assertThat(response.getBody().get("token_type")).isEqualTo("Bearer");
    }

    @Test
    @SuppressWarnings("unchecked")
    void tokenEndpoint_issuesJwtOnValidCredentials_basicAuthHeader() {
        saveClient("basic-client", "basic-secret", 1);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        String credentials = Base64.getEncoder()
                .encodeToString("basic-client:basic-secret".getBytes(StandardCharsets.UTF_8));
        headers.set("Authorization", "Basic " + credentials);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("grant_type", "client_credentials");

        ResponseEntity<Map> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/oauth2/token",
                new HttpEntity<>(body, headers),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKey("access_token");
    }

    @Test
    @SuppressWarnings("unchecked")
    void issuedJwt_containsRequiredClaims() throws Exception {
        saveClient("claims-client", "claims-secret", 1);
        ResponseEntity<Map> response = postTokenAsMap("claims-client", "claims-secret");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        String jwt = (String) response.getBody().get("access_token");
        String[] parts = jwt.split("\\.");
        String payloadJson = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);

        assertThat(payloadJson).contains("\"sub\"");
        assertThat(payloadJson).contains("claims-client");
        assertThat(payloadJson).contains("\"aud\"");
        assertThat(payloadJson).contains("mockora");
        assertThat(payloadJson).contains("\"iss\"");
        assertThat(payloadJson).contains("\"iat\"");
        assertThat(payloadJson).contains("\"exp\"");

        // verify TTL = 3600s
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        Map<String, Object> claims = mapper.readValue(payloadJson, Map.class);
        long iat = ((Number) claims.get("iat")).longValue();
        long exp = ((Number) claims.get("exp")).longValue();
        assertThat(exp - iat).isEqualTo(3600L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void jwksEndpoint_returnsPublicKey() {
        ResponseEntity<Map> response = restTemplate.getForEntity(
                "http://localhost:" + port + "/oauth2/jwks", Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> keys = (List<Map<String, Object>>) response.getBody().get("keys");
        assertThat(keys).isNotEmpty();
        assertThat(keys.get(0).get("kty")).isEqualTo("RSA");
    }

    @Test
    @SuppressWarnings("unchecked")
    void discoveryEndpoint_returnsExpectedFields() {
        ResponseEntity<Map> response = restTemplate.getForEntity(
                "http://localhost:" + port + "/.well-known/openid-configuration", Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKeys("issuer", "token_endpoint", "jwks_uri");
    }

    // --- helpers ---

    private void saveClient(String clientId, String plainSecret, int enabled) {
        Client client = new Client();
        client.setClientId(clientId);
        client.setClientSecret(passwordEncoder.encode(plainSecret));
        client.setEnabled(enabled);
        clientRepository.save(client);
    }

    private ResponseEntity<String> postToken(String clientId, String secret) {
        RestTemplate plain = new RestTemplate(new HttpComponentsClientHttpRequestFactory());
        plain.setErrorHandler(new org.springframework.web.client.DefaultResponseErrorHandler() {
            @Override public boolean hasError(org.springframework.http.client.ClientHttpResponse r) { return false; }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("grant_type", "client_credentials");
        body.add("client_id", clientId);
        body.add("client_secret", secret);
        return plain.exchange(
                "http://localhost:" + port + "/oauth2/token",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                String.class);
    }

    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> postTokenAsMap(String clientId, String secret) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("grant_type", "client_credentials");
        body.add("client_id", clientId);
        body.add("client_secret", secret);
        return restTemplate.postForEntity(
                "http://localhost:" + port + "/oauth2/token",
                new HttpEntity<>(body, headers),
                Map.class);
    }
}
