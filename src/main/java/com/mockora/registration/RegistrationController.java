package com.mockora.registration;

import com.mockora.domain.Client;
import com.mockora.domain.User;
import com.mockora.repository.ClientRepository;
import com.mockora.repository.UserRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@RestController
public class RegistrationController {

    private final ClientRepository clientRepository;
    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final SecureRandom secureRandom = new SecureRandom();

    public RegistrationController(ClientRepository clientRepository,
                                  UserRepository userRepository,
                                  BCryptPasswordEncoder passwordEncoder) {
        this.clientRepository = clientRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping("/register/client")
    public ResponseEntity<RegisterClientResponse> registerClient(
            @RequestBody RegisterClientRequest request) {
        String clientId = UUID.randomUUID().toString();
        String plainSecret = generateSecret();

        Client client = new Client();
        client.setClientId(clientId);
        client.setClientSecret(passwordEncoder.encode(plainSecret));
        client.setDescription(request.clientName() != null ? request.clientName() : request.description());
        clientRepository.save(client);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RegisterClientResponse(clientId, plainSecret));
    }

    @GetMapping("/clients")
    public List<ClientView> getClients() {
        return clientRepository.findAll().stream()
                .map(c -> new ClientView(c.getClientId(), c.getDescription(), c.getEnabled(), c.getCreatedAt()))
                .toList();
    }

    @DeleteMapping("/clients/{clientId}")
    public ResponseEntity<Void> deleteClient(@PathVariable String clientId) {
        if (!clientRepository.existsById(clientId)) {
            return ResponseEntity.notFound().build();
        }
        clientRepository.deleteById(clientId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/register/user")
    public ResponseEntity<Void> registerUser(@Valid @RequestBody RegisterUserRequest request) {
        if (userRepository.existsById(request.username())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        User user = new User();
        user.setUsername(request.username());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setDescription(request.description());
        userRepository.save(user);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @GetMapping("/users")
    public List<UserView> getUsers() {
        return userRepository.findAll().stream()
                .map(u -> new UserView(u.getUsername(), u.getDescription(), u.getEnabled(), u.getCreatedAt()))
                .toList();
    }

    @DeleteMapping("/users/{username}")
    public ResponseEntity<Void> deleteUser(@PathVariable String username) {
        if (!userRepository.existsById(username)) {
            return ResponseEntity.notFound().build();
        }
        userRepository.deleteById(username);
        return ResponseEntity.noContent().build();
    }

    private String generateSecret() {
        byte[] bytes = new byte[24];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
