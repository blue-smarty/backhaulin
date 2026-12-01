package com.parceltracker.controller;

import com.parceltracker.dto.RegistrationRequest;
import com.parceltracker.model.CustomerAccount;
import com.parceltracker.repository.CustomerAccountRepository;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final CustomerAccountRepository customers;
    private final PasswordEncoder encoder;
    private final String admin;

    public AuthController(CustomerAccountRepository customers, PasswordEncoder encoder,
                          @Value("${backhaulin.admin.username:}") String admin) {
        this.customers = customers;
        this.encoder = encoder;
        this.admin = admin;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(@Valid @RequestBody RegistrationRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            return ResponseEntity.badRequest().body(Map.of("error", "Password must not exceed 72 UTF-8 bytes."));
        }
        if (email.equalsIgnoreCase(admin) || customers.existsById(email)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Account already exists."));
        }
        CustomerAccount account = customers.save(new CustomerAccount(email, request.name().trim(),
                encoder.encode(request.password())));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("username", account.getEmail(),
                "name", account.getDisplayName(), "role", "CUSTOMER"));
    }

    @GetMapping("/me")
    public Map<String, String> me(Authentication authentication) {
        String role = authentication.getAuthorities().iterator().next().getAuthority().replaceFirst("^ROLE_", "");
        String name = "CUSTOMER".equals(role)
                ? customers.findById(authentication.getName()).map(CustomerAccount::getDisplayName)
                        .orElse(authentication.getName())
                : authentication.getName();
        return Map.of("username", authentication.getName(), "role", role, "name", name);
    }
}
