package com.mockora.repository;

import com.mockora.domain.Client;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.TestPropertySource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:sqlite::memory:",
        "spring.datasource.driver-class-name=org.sqlite.JDBC",
        "spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ClientRepositoryTest {

    @Autowired
    private ClientRepository clientRepository;

    @Test
    void savesAndFindsClient() {
        Client client = new Client();
        client.setClientId("my-client");
        client.setClientSecret("hashed-secret");
        clientRepository.save(client);

        Optional<Client> found = clientRepository.findById("my-client");

        assertThat(found).isPresent();
        assertThat(found.get().getClientId()).isEqualTo("my-client");
    }

    @Test
    void findByIdReturnsEmptyWhenNotFound() {
        Optional<Client> found = clientRepository.findById("does-not-exist");

        assertThat(found).isEmpty();
    }

    @Test
    void enabledDefaultsToTrue() {
        Client client = new Client();
        client.setClientId("enabled-client");
        client.setClientSecret("secret");
        clientRepository.save(client);

        Optional<Client> found = clientRepository.findById("enabled-client");

        assertThat(found).isPresent();
        assertThat(found.get().getEnabled()).isEqualTo(1);
    }

    @Test
    void storesHashedSecret() {
        Client client = new Client();
        client.setClientId("secret-client");
        client.setClientSecret("$2a$10$hashedvalue");
        clientRepository.save(client);

        Optional<Client> found = clientRepository.findById("secret-client");

        assertThat(found).isPresent();
        assertThat(found.get().getClientSecret()).isEqualTo("$2a$10$hashedvalue");
    }
}
