package com.parceltracker.service;

import com.parceltracker.model.CourierAccount;
import com.parceltracker.model.DriverApplication;
import com.parceltracker.repository.CourierAccountRepository;
import com.parceltracker.repository.DispatcherAccountRepository;
import com.parceltracker.repository.DriverApplicationRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DriverApplicationService {
    private final DriverApplicationRepository applications;
    private final CourierAccountRepository couriers;
    private final DispatcherAccountRepository dispatchers;
    private final PasswordEncoder encoder;
    private final String admin;

    public DriverApplicationService(DriverApplicationRepository applications, CourierAccountRepository couriers,
            DispatcherAccountRepository dispatchers, PasswordEncoder encoder,
            @Value("${backhaulin.admin.username:}") String admin) {
        this.applications = applications;
        this.couriers = couriers;
        this.dispatchers = dispatchers;
        this.encoder = encoder;
        this.admin = admin;
    }

    private boolean usernameInUse(String id) {
        return id.equalsIgnoreCase(admin) || couriers.existsByCourierIdIgnoreCase(id) || dispatchers.existsById(id);
    }

    @Transactional
    public void submit(String id, String password, String email, String name, String number,
            String state, String licenceClass, LocalDate expiry) {
        id = id.trim().toLowerCase(Locale.ROOT);
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must not exceed 72 UTF-8 bytes.");
        }
        if (usernameInUse(id) || applications.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Driver ID is already in use or awaiting review.");
        }
        applications.saveAndFlush(new DriverApplication(id, encoder.encode(password), email.trim(), name.trim(),
                number.trim(), state, licenceClass.trim(), expiry));
    }

    @Transactional
    public void review(String id, boolean approve) {
        DriverApplication application = applications.findForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found."));
        if (approve) {
            if (usernameInUse(application.getCourierId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Driver ID is already in use.");
            }
            couriers.saveAndFlush(new CourierAccount(application.getCourierId(), application.getPasswordHash()));
        }
        applications.delete(application);
    }
}
