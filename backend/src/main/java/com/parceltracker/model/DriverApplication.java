package com.parceltracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "driver_applications")
public class DriverApplication implements Persistable<String> {
    @Id
    @Column(name = "courier_id", length = 40)
    private String courierId;
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;
    @Column(name = "contact_email", nullable = false, length = 200)
    private String contactEmail;
    @Column(name = "licence_name", nullable = false, length = 100)
    private String licenceName;
    @Column(name = "licence_number", nullable = false, length = 100)
    private String licenceNumber;
    @Column(name = "licence_state", nullable = false, length = 3)
    private String licenceState;
    @Column(name = "licence_class", nullable = false, length = 30)
    private String licenceClass;
    @Column(name = "licence_expiry", nullable = false)
    private LocalDate licenceExpiry;
    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;
    @Transient
    private boolean newApplication = true;

    protected DriverApplication() {}

    public DriverApplication(String courierId, String passwordHash, String contactEmail, String licenceName,
            String licenceNumber, String licenceState, String licenceClass, LocalDate licenceExpiry) {
        this.courierId = courierId;
        this.passwordHash = passwordHash;
        this.contactEmail = contactEmail;
        this.licenceName = licenceName;
        this.licenceNumber = licenceNumber;
        this.licenceState = licenceState;
        this.licenceClass = licenceClass;
        this.licenceExpiry = licenceExpiry;
        this.submittedAt = Instant.now();
    }

    public String getCourierId() { return courierId; }
    @Override
    @Transient
    public String getId() { return courierId; }
    @Override
    @Transient
    public boolean isNew() { return newApplication; }
    @PostLoad
    @PostPersist
    void markNotNew() { newApplication = false; }
    public String getPasswordHash() { return passwordHash; }
    public String getContactEmail() { return contactEmail; }
    public String getLicenceName() { return licenceName; }
    public String getLicenceNumber() { return licenceNumber; }
    public String getLicenceState() { return licenceState; }
    public String getLicenceClass() { return licenceClass; }
    public LocalDate getLicenceExpiry() { return licenceExpiry; }
    public Instant getSubmittedAt() { return submittedAt; }
}
