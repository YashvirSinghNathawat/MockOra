package com.mockora.repository;

import com.mockora.domain.User;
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
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void savesAndFindsUser() {
        User user = new User();
        user.setUsername("alice");
        user.setPassword("hashed-password");
        userRepository.save(user);

        Optional<User> found = userRepository.findById("alice");

        assertThat(found).isPresent();
        assertThat(found.get().getUsername()).isEqualTo("alice");
    }

    @Test
    void findByUsernameReturnsEmptyWhenNotFound() {
        Optional<User> found = userRepository.findById("nobody");

        assertThat(found).isEmpty();
    }

    @Test
    void enabledDefaultsToTrue() {
        User user = new User();
        user.setUsername("enabled-user");
        user.setPassword("password");
        userRepository.save(user);

        Optional<User> found = userRepository.findById("enabled-user");

        assertThat(found).isPresent();
        assertThat(found.get().getEnabled()).isEqualTo(1);
    }

    @Test
    void storesHashedPassword() {
        User user = new User();
        user.setUsername("hashed-user");
        user.setPassword("$2a$10$hashedvalue");
        userRepository.save(user);

        Optional<User> found = userRepository.findById("hashed-user");

        assertThat(found).isPresent();
        assertThat(found.get().getPassword()).isEqualTo("$2a$10$hashedvalue");
    }
}
