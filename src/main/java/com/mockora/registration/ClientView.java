package com.mockora.registration;

public record ClientView(
        String clientId,
        String description,
        int enabled,
        String createdAt
) {}
