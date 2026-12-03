package com.parceltracker.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parceltracker.model.SiteConfiguration;
import com.parceltracker.repository.SiteConfigurationRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SiteConfigurationControllerTest {
    private final SiteConfigurationRepository repository = mock(SiteConfigurationRepository.class);
    private final SiteConfigurationController controller = new SiteConfigurationController(repository);

    @Test
    void missingConfigurationReturnsDefaults() {
        when(repository.findById(true)).thenReturn(Optional.empty());

        SiteConfiguration configuration = controller.getConfiguration();

        assertEquals("backhaulin", configuration.getBrandName());
        assertEquals("#087e83", configuration.getAccentColor());
        assertEquals("standard", configuration.getLayoutWidth());
    }

    @Test
    void savesGlobalSettings() {
        when(repository.findById(true)).thenReturn(Optional.empty());
        when(repository.save(any(SiteConfiguration.class))).thenAnswer(invocation -> invocation.getArgument(0));
        SiteConfigurationController.ConfigurationRequest request =
                new SiteConfigurationController.ConfigurationRequest(
                        "Acme", "", "#123456", "Welcome", "Choose a portal.",
                        "Operations", "Coordinate freight.", "Support only.", "wide");

        controller.updateConfiguration(request);

        ArgumentCaptor<SiteConfiguration> capture = ArgumentCaptor.forClass(SiteConfiguration.class);
        verify(repository).save(capture.capture());
        assertEquals("Acme", capture.getValue().getBrandName());
        assertEquals("#123456", capture.getValue().getAccentColor());
        assertEquals("wide", capture.getValue().getLayoutWidth());
    }
}
