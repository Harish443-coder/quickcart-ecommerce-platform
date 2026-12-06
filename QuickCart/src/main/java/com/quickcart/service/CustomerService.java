package com.quickcart.service;

import com.quickcart.dto.AuthDtos.UserResponse;
import com.quickcart.dto.CustomerDtos.AddressRequest;
import com.quickcart.dto.CustomerDtos.AddressResponse;
import com.quickcart.dto.CustomerDtos.AdminCustomerResponse;
import com.quickcart.dto.CustomerDtos.ChangePasswordRequest;
import com.quickcart.dto.CustomerDtos.UpdateProfileRequest;
import com.quickcart.entity.CustomerAddress;
import com.quickcart.entity.Order;
import com.quickcart.entity.OrderStatus;
import com.quickcart.entity.User;
import com.quickcart.exception.ResourceNotFoundException;
import com.quickcart.repository.CustomerAddressRepository;
import com.quickcart.repository.OrderRepository;
import com.quickcart.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService {

    private final UserRepository userRepository;
    private final CustomerAddressRepository addressRepository;
    private final OrderRepository orderRepository;
    private final PasswordEncoder passwordEncoder;

    public CustomerService(
            UserRepository userRepository,
            CustomerAddressRepository addressRepository,
            OrderRepository orderRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
        this.orderRepository = orderRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // --- Profile & Password ---
    @Transactional
    public UserResponse updateProfile(String email, UpdateProfileRequest request) {
        User user = findUserByEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPhone(request.phone() != null ? request.phone().trim() : null);
        user.setAddress(request.address() != null ? request.address().trim() : null);

        User saved = userRepository.save(user);
        return toUserResponse(saved);
    }

    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        User user = findUserByEmail(email);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new IllegalArgumentException("New password must be different from current password");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
    }

    // --- Saved Delivery Addresses ---
    @Transactional(readOnly = true)
    public List<AddressResponse> getMyAddresses(String email) {
        User user = findUserByEmail(email);
        return addressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId())
                .stream()
                .map(this::toAddressResponse)
                .toList();
    }

    @Transactional
    public AddressResponse addAddress(String email, AddressRequest request) {
        User user = findUserByEmail(email);
        List<CustomerAddress> existing = addressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId());

        boolean makeDefault = Boolean.TRUE.equals(request.isDefault()) || existing.isEmpty();
        if (makeDefault) {
            clearDefaultFlag(existing);
        }

        CustomerAddress addr = new CustomerAddress();
        addr.setUser(user);
        applyAddressFields(addr, request, makeDefault);

        return toAddressResponse(addressRepository.save(addr));
    }

    @Transactional
    public AddressResponse updateAddress(String email, Long addressId, AddressRequest request) {
        User user = findUserByEmail(email);
        CustomerAddress addr = addressRepository.findByIdAndUserId(addressId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with id: " + addressId));

        boolean makeDefault = Boolean.TRUE.equals(request.isDefault());
        if (makeDefault) {
            List<CustomerAddress> existing = addressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId());
            clearDefaultFlag(existing);
        }

        applyAddressFields(addr, request, makeDefault || Boolean.TRUE.equals(addr.getIsDefault()));
        return toAddressResponse(addressRepository.save(addr));
    }

    @Transactional
    public void deleteAddress(String email, Long addressId) {
        User user = findUserByEmail(email);
        CustomerAddress addr = addressRepository.findByIdAndUserId(addressId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with id: " + addressId));

        boolean wasDefault = Boolean.TRUE.equals(addr.getIsDefault());
        addressRepository.delete(addr);

        if (wasDefault) {
            List<CustomerAddress> remaining = addressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId());
            if (!remaining.isEmpty()) {
                remaining.get(0).setIsDefault(true);
                addressRepository.save(remaining.get(0));
            }
        }
    }

    // --- Admin Customer Oversight ---
    @Transactional(readOnly = true)
    public List<AdminCustomerResponse> getAllUsersForAdmin() {
        return userRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(user -> {
                    List<Order> orders = orderRepository.findByUserIdWithItemsOrderByCreatedAtDesc(user.getId());
                    BigDecimal totalSpent = orders.stream()
                            .filter(o -> o.getStatus() != OrderStatus.CANCELLED)
                            .map(Order::getTotalAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    return new AdminCustomerResponse(
                            user.getId(),
                            user.getFullName(),
                            user.getEmail(),
                            user.getPhone(),
                            user.getRole().name(),
                            Boolean.TRUE.equals(user.getActive()),
                            orders.size(),
                            totalSpent,
                            user.getCreatedAt()
                    );
                })
                .toList();
    }

    @Transactional
    public AdminCustomerResponse updateUserStatus(String adminEmail, Long targetUserId, boolean active) {
        User admin = findUserByEmail(adminEmail);
        if (admin.getId().equals(targetUserId) && !active) {
            throw new IllegalArgumentException("You cannot deactivate your own administrator account");
        }

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + targetUserId));

        target.setActive(active);
        User saved = userRepository.save(target);

        List<Order> orders = orderRepository.findByUserIdWithItemsOrderByCreatedAtDesc(saved.getId());
        BigDecimal totalSpent = orders.stream()
                .filter(o -> o.getStatus() != OrderStatus.CANCELLED)
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new AdminCustomerResponse(
                saved.getId(),
                saved.getFullName(),
                saved.getEmail(),
                saved.getPhone(),
                saved.getRole().name(),
                Boolean.TRUE.equals(saved.getActive()),
                orders.size(),
                totalSpent,
                saved.getCreatedAt()
        );
    }

    private void applyAddressFields(CustomerAddress addr, AddressRequest req, boolean isDefault) {
        addr.setLabel(req.label() != null && !req.label().isBlank() ? req.label().trim() : "Home");
        addr.setRecipientName(req.recipientName().trim());
        addr.setPhone(req.phone().trim());
        addr.setStreetAddress(req.streetAddress().trim());
        addr.setCity(req.city().trim());
        addr.setState(req.state().trim());
        addr.setPostalCode(req.postalCode().trim());
        addr.setIsDefault(isDefault);
    }

    private void clearDefaultFlag(List<CustomerAddress> addresses) {
        for (CustomerAddress a : addresses) {
            if (Boolean.TRUE.equals(a.getIsDefault())) {
                a.setIsDefault(false);
                addressRepository.save(a);
            }
        }
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getAddress(),
                user.getRole().name()
        );
    }

    private AddressResponse toAddressResponse(CustomerAddress a) {
        String formatted = String.format("%s (%s) — %s, %s, %s - %s",
                a.getRecipientName(), a.getPhone(), a.getStreetAddress(),
                a.getCity(), a.getState(), a.getPostalCode());
        return new AddressResponse(
                a.getId(),
                a.getLabel(),
                a.getRecipientName(),
                a.getPhone(),
                a.getStreetAddress(),
                a.getCity(),
                a.getState(),
                a.getPostalCode(),
                formatted,
                Boolean.TRUE.equals(a.getIsDefault())
        );
    }
}