package com.parceltracker.controller;

import com.parceltracker.model.CourierAccount;
import com.parceltracker.repository.CourierAccountRepository;
import com.parceltracker.repository.DispatcherAccountRepository;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/couriers")
public class AdminCourierController {
    private static final Pattern ID = Pattern.compile("^[a-z0-9._-]{3,40}$");
    private final CourierAccountRepository couriers;
    private final DispatcherAccountRepository dispatchers;
    private final PasswordEncoder encoder;
    private final String admin;

    public record CreateRequest(String courierId, String password) {}
    public record Summary(String courierId) {}

    public AdminCourierController(CourierAccountRepository couriers, DispatcherAccountRepository dispatchers,
            PasswordEncoder encoder, @Value("${backhaulin.admin.username:}") String admin) {
        this.couriers = couriers;
        this.dispatchers = dispatchers;
        this.encoder = encoder;
        this.admin = admin;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Summary create(@RequestBody CreateRequest request) {
        String id = request.courierId() == null ? "" : request.courierId().trim().toLowerCase(Locale.ROOT);
        if (!ID.matcher(id).matches() || request.password() == null || request.password().length() < 12
                || request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid courier ID or password.");
        }
        if (id.equalsIgnoreCase(admin) || couriers.existsByCourierIdIgnoreCase(id) || dispatchers.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is already in use.");
        }
        couriers.save(new CourierAccount(id, encoder.encode(request.password())));
        return new Summary(id);
    }
}
