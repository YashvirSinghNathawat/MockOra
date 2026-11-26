package com.mockora.registration;

import jakarta.validation.constraints.NotBlank;

public record RegisterUserRequest(
        @NotBlank String username,
        @NotBlank String password,
        String description
) {}
