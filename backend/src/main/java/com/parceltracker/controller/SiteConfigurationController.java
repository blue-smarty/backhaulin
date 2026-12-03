package com.parceltracker.controller;

import com.parceltracker.model.SiteConfiguration;
import com.parceltracker.repository.SiteConfigurationRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/site-config")
public class SiteConfigurationController {
    private final SiteConfigurationRepository configurations;

    public SiteConfigurationController(SiteConfigurationRepository configurations) {
        this.configurations = configurations;
    }

    public record ConfigurationRequest(
            @NotBlank @Size(max = 80) String brandName,
            @NotNull @Size(max = 2048) @Pattern(regexp = "^(https?://[^\\s]+)?$") String logoUrl,
            @NotNull @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String accentColor,
            @NotBlank @Size(max = 160) String landingHeading,
            @NotBlank @Size(max = 400) String landingCopy,
            @NotBlank @Size(max = 160) String workspaceHeading,
            @NotBlank @Size(max = 400) String workspaceCopy,
            @NotBlank @Size(max = 200) String footerMessage,
            @NotNull @Pattern(regexp = "standard|wide|narrow") String layoutWidth) {}

    @GetMapping
    public SiteConfiguration getConfiguration() {
        return configurations.findById(true).orElseGet(SiteConfiguration::new);
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public SiteConfiguration updateConfiguration(@Valid @RequestBody ConfigurationRequest request) {
        SiteConfiguration configuration = configurations.findById(true).orElseGet(SiteConfiguration::new);
        configuration.setBrandName(request.brandName().trim());
        configuration.setLogoUrl(request.logoUrl().trim());
        configuration.setAccentColor(request.accentColor());
        configuration.setLandingHeading(request.landingHeading().trim());
        configuration.setLandingCopy(request.landingCopy().trim());
        configuration.setWorkspaceHeading(request.workspaceHeading().trim());
        configuration.setWorkspaceCopy(request.workspaceCopy().trim());
        configuration.setFooterMessage(request.footerMessage().trim());
        configuration.setLayoutWidth(request.layoutWidth());
        return configurations.save(configuration);
    }
}
