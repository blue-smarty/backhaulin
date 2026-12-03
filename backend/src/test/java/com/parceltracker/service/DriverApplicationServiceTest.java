package com.parceltracker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.parceltracker.model.CourierAccount;
import com.parceltracker.model.DriverApplication;
import com.parceltracker.repository.CourierAccountRepository;
import com.parceltracker.repository.DispatcherAccountRepository;
import com.parceltracker.repository.DriverApplicationRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class DriverApplicationServiceTest {
    private final DriverApplicationRepository applications = mock(DriverApplicationRepository.class);
    private final CourierAccountRepository couriers = mock(CourierAccountRepository.class);
    private final DispatcherAccountRepository dispatchers = mock(DispatcherAccountRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final DriverApplicationService service =
            new DriverApplicationService(applications, couriers, dispatchers, encoder, "admin");
    private final LocalDate expiry = LocalDate.of(2030, 12, 31);

    @Test
    void submissionStoresOnlyPasswordHashAndDoesNotCreateAnAccount() {
        when(encoder.encode("long-password")).thenReturn("hashed");
        service.submit("Driver-1", "long-password", " driver@example.com ", " Driver Name ",
                " 12345 ", "NSW", " HC ", expiry);
        ArgumentCaptor<DriverApplication> capture = ArgumentCaptor.forClass(DriverApplication.class);
        verify(applications).saveAndFlush(capture.capture());
        assertEquals("driver-1", capture.getValue().getCourierId());
        assertEquals("hashed", capture.getValue().getPasswordHash());
        assertEquals("12345", capture.getValue().getLicenceNumber());
        verify(couriers, never()).saveAndFlush(any());
    }

    @Test
    void approvalCreatesTheAccountAndDeletesTheApplication() {
        DriverApplication application = application();
        when(applications.findForUpdate("driver-1")).thenReturn(Optional.of(application));
        service.review("driver-1", true);
        ArgumentCaptor<CourierAccount> capture = ArgumentCaptor.forClass(CourierAccount.class);
        verify(couriers).saveAndFlush(capture.capture());
        assertEquals("driver-1", capture.getValue().getCourierId());
        assertEquals("hashed", capture.getValue().getPasswordHash());
        verify(applications).delete(application);
    }

    @Test
    void rejectionDeletesTheApplicationWithoutCreatingAnAccount() {
        DriverApplication application = application();
        when(applications.findForUpdate("driver-1")).thenReturn(Optional.of(application));
        service.review("driver-1", false);
        verify(applications).delete(application);
        verifyNoInteractions(couriers);
    }

    @Test
    void cannotApproveIfTheIdWasTakenDuringReview() {
        when(applications.findForUpdate("driver-1")).thenReturn(Optional.of(application()));
        when(dispatchers.existsById("driver-1")).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> service.review("driver-1", true));
        verify(applications, never()).delete(any());
        verify(couriers, never()).saveAndFlush(any());
    }

    private DriverApplication application() {
        return new DriverApplication("driver-1", "hashed", "driver@example.com", "Driver Name",
                "12345", "NSW", "HC", expiry);
    }
}
