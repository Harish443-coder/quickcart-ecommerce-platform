package com.quickcart.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class CustomerDtos {

    private CustomerDtos() {}

    public record UpdateProfileRequest(
            @NotBlank(message = "Full name is required")
            @Size(max = 100, message = "Full name must not exceed 100 characters")
            String fullName,

            @Size(max = 20, message = "Phone must not exceed 20 characters")
            String phone,

            @Size(max = 255, message = "Address must not exceed 255 characters")
            String address
    ) {}

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required")
            String currentPassword,

            @NotBlank(message = "New password is required")
            @Size(min = 6, max = 100, message = "New password must be between 6 and 100 characters")
            String newPassword
    ) {}

    public record AddressRequest(
            @Size(max = 50, message = "Label must not exceed 50 characters")
            String label,

            @NotBlank(message = "Recipient name is required")
            @Size(max = 100, message = "Recipient name must not exceed 100 characters")
            String recipientName,

            @NotBlank(message = "Phone number is required")
            @Size(max = 20, message = "Phone must not exceed 20 characters")
            String phone,

            @NotBlank(message = "Street address is required")
            @Size(max = 255, message = "Street address must not exceed 255 characters")
            String streetAddress,

            @NotBlank(message = "City is required")
            @Size(max = 100, message = "City must not exceed 100 characters")
            String city,

            @NotBlank(message = "State is required")
            @Size(max = 100, message = "State must not exceed 100 characters")
            String state,

            @NotBlank(message = "Postal code is required")
            @Size(max = 20, message = "Postal code must not exceed 20 characters")
            String postalCode,

            Boolean isDefault
    ) {}

    public record AddressResponse(
            Long id,
            String label,
            String recipientName,
            String phone,
            String streetAddress,
            String city,
            String state,
            String postalCode,
            String formattedAddress,
            boolean isDefault
    ) {}

    public record AdminCustomerResponse(
            Long id,
            String fullName,
            String email,
            String phone,
            String role,
            boolean active,
            int orderCount,
            BigDecimal totalSpent,
            LocalDateTime createdAt
    ) {}

    public record UpdateUserStatusRequest(
            @NotNull(message = "Active status is required")
            Boolean active
    ) {}
}