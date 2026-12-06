package com.quickcart.config;

import com.quickcart.entity.Role;
import com.quickcart.entity.User;
import com.quickcart.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        String adminEmail = "admin@quickcart.com";
        boolean adminExists = userRepository.findAll().stream()
            .anyMatch(user -> adminEmail.equalsIgnoreCase(user.getEmail()));
        if (!adminExists) {
            User admin = new User();
            admin.setFullName("QuickCart Admin");
            admin.setEmail(adminEmail);
            admin.setPasswordHash(passwordEncoder.encode("Admin@123"));
            admin.setRole(Role.ADMIN);
            admin.setActive(true);
            userRepository.save(admin);
        }
    }
}