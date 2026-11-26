package com.mockora.registration;

public record UserView(
        String username,
        String description,
        int enabled,
        String createdAt
) {}
