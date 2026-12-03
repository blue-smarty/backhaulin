package com.parceltracker.controller;

import com.parceltracker.model.DriverApplication;
import com.parceltracker.repository.DriverApplicationRepository;
import com.parceltracker.service.DriverApplicationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class DriverApplicationController {
    private final DriverApplicationService service;
    private final DriverApplicationRepository applications;

    public record Request(
            @NotBlank @Pattern(regexp = "^[a-zA-Z0-9._-]{3,40}$") String courierId,
            @NotBlank @Size(min = 12, max = 72) String password,
            @NotBlank @Email @Size(max = 200) String email,
            @NotBlank @Size(max = 100) String licenceName,
            @NotBlank @Size(max = 100) String licenceNumber,
            @NotBlank @Pattern(regexp = "ACT|NSW|NT|QLD|SA|TAS|VIC|WA") String licenceState,
            @NotBlank @Size(max = 30) String licenceClass,
            @NotNull LocalDate licenceExpiry) {}
    public record Review(@NotBlank @Pattern(regexp = "APPROVE|REJECT") String decision) {}
    public record Summary(String courierId, String email, String licenceName, String licenceNumber,
            String licenceState, String licenceClass, LocalDate licenceExpiry, Instant submittedAt) {
        static Summary from(DriverApplication app) {
            return new Summary(app.getCourierId(), app.getContactEmail(), app.getLicenceName(),
                    app.getLicenceNumber(), app.getLicenceState(), app.getLicenceClass(),
                    app.getLicenceExpiry(), app.getSubmittedAt());
        }
    }

    public DriverApplicationController(DriverApplicationService service, DriverApplicationRepository applications) {
        this.service = service;
        this.applications = applications;
    }

    @PostMapping("/api/auth/driver-applications")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> submit(@Valid @RequestBody Request request) {
        service.submit(request.courierId(), request.password(), request.email(), request.licenceName(),
                request.licenceNumber(), request.licenceState(), request.licenceClass(), request.licenceExpiry());
        return Map.of("message", "Application submitted for administrator review.");
    }

    @GetMapping("/api/admin/driver-applications")
    public ResponseEntity<List<Summary>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(applications.findAll().stream().map(Summary::from).toList());
    }

    @PostMapping("/api/admin/driver-applications/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void review(@PathVariable String id, @Valid @RequestBody Review request) {
        service.review(id, "APPROVE".equals(request.decision()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("error", error.getReason()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleConflict(DataIntegrityViolationException error) {
        if (!(error.getMostSpecificCause() instanceof SQLException sqlError) || !"23505".equals(sqlError.getSQLState())) {
            throw error;
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "Driver ID is already in use or awaiting review."));
    }
}
