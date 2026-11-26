package com.mockora.registration;

public record RegisterClientRequest(
        String clientName,
        String description
) {}
