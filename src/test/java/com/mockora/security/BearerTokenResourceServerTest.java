package com.mockora.security;

import com.mockora.domain.Client;
import com.mockora.domain.User;
import com.mockora.repository.ClientRepository;
import com.mockora.repository.UserRepository;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:sqlite::memory:",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class BearerTokenResourceServerTest {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    ClientRepository clientRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    BCryptPasswordEncoder passwordEncoder;

    @Autowired
    JWKSource<SecurityContext> jwkSource;

    @BeforeEach
    void setUp() {
        clientRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void bearerToken_returns401WhenNoAuthProvided() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                "http://localhost:" + port + "/odatav4/trippin/Airlines", String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void bearerToken_returns401WhenTokenIsExpired() throws Exception {
        String token = buildJwt("test-client", "http://localhost:" + port, List.of("mockora"),
                Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600));
        ResponseEntity<String> response = getWithBearer(token);
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void bearerToken_returns401WhenTokenHasWrongAudience() throws Exception {
        String token = buildJwt("test-client", "http://localhost:" + port, List.of("wrong-audience"),
                Instant.now().minusSeconds(10), Instant.now().plusSeconds(3600));
        ResponseEntity<String> response = getWithBearer(token);
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void bearerToken_returns401WhenTokenHasWrongIssuer() throws Exception {
        String token = buildJwt("test-client", "http://evil.com", List.of("mockora"),
                Instant.now().minusSeconds(10), Instant.now().plusSeconds(3600));
        ResponseEntity<String> response = getWithBearer(token);
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void bearerToken_returns401WhenSignatureIsTampered() throws Exception {
        String token = buildJwt("test-client", "http://localhost:" + port, List.of("mockora"),
                Instant.now().minusSeconds(10), Instant.now().plusSeconds(3600));
        String tampered = token.substring(0, token.lastIndexOf('.') + 1) + "invalidsignature";
        ResponseEntity<String> response = getWithBearer(tampered);
        assertThat(response.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void basicAuth_stillWorksAlongsideBearer() {
        User user = new User();
        user.setUsername("testuser");
        user.setPassword(passwordEncoder.encode("testpass"));
        user.setEnabled(1);
        userRepository.save(user);

        ResponseEntity<String> response = restTemplate
                .withBasicAuth("testuser", "testpass")
                .getForEntity("http://localhost:" + port + "/odatav4/trippin/Airlines", String.class);
        assertThat(response.getStatusCode().value()).isNotEqualTo(401);
    }

    @Test
    @SuppressWarnings("unchecked")
    void bearerToken_allowsAccessWithValidToken() {
        Client client = new Client();
        client.setClientId("valid-client");
        client.setClientSecret(passwordEncoder.encode("valid-secret"));
        client.setEnabled(1);
        clientRepository.save(client);

        HttpHeaders tokenHeaders = new HttpHeaders();
        tokenHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> tokenBody = new LinkedMultiValueMap<>();
        tokenBody.add("grant_type", "client_credentials");
        tokenBody.add("client_id", "valid-client");
        tokenBody.add("client_secret", "valid-secret");
        ResponseEntity<Map> tokenResponse = restTemplate.postForEntity(
                "http://localhost:" + port + "/oauth2/token",
                new HttpEntity<>(tokenBody, tokenHeaders), Map.class);
        String token = (String) tokenResponse.getBody().get("access_token");

        ResponseEntity<String> response = getWithBearer(token);
        assertThat(response.getStatusCode().value()).isNotEqualTo(401);
    }

    // --- helpers ---

    private String buildJwt(String subject, String issuer, List<String> audience,
                             Instant iat, Instant exp) throws Exception {
        RSAKey rsaKey = (RSAKey) ((ImmutableJWKSet<SecurityContext>) jwkSource).getJWKSet().getKeys().get(0);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(subject)
                .issuer(issuer)
                .audience(audience)
                .issueTime(Date.from(iat))
                .expirationTime(Date.from(exp))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).build(),
                claims);
        jwt.sign(new RSASSASigner(rsaKey));
        return jwt.serialize();
    }

    private ResponseEntity<String> getWithBearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(
                "http://localhost:" + port + "/odatav4/trippin/Airlines",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class);
    }
}
