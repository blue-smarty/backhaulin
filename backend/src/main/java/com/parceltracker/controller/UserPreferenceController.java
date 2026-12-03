package com.parceltracker.controller;

import com.parceltracker.model.UserPreference;
import com.parceltracker.repository.UserPreferenceRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/preferences")
@PreAuthorize("isAuthenticated()")
public class UserPreferenceController {
    private final UserPreferenceRepository preferences;

    public UserPreferenceController(UserPreferenceRepository preferences) {
        this.preferences = preferences;
    }

    public record PreferenceRequest(
            @NotNull @Pattern(regexp = "light|dark") String theme,
            @NotNull @Pattern(regexp = "comfortable|compact") String layout) {}

    @GetMapping
    public UserPreference getPreferences(Authentication authentication) {
        return preferences.findById(authentication.getName())
                .orElseGet(() -> defaultPreferences(authentication.getName()));
    }

    @PutMapping
    public UserPreference savePreferences(@Valid @RequestBody PreferenceRequest request,
                                          Authentication authentication) {
        UserPreference preference = preferences.findById(authentication.getName())
                .orElseGet(() -> defaultPreferences(authentication.getName()));
        preference.setTheme(request.theme());
        preference.setLayout(request.layout());
        return preferences.save(preference);
    }

    private UserPreference defaultPreferences(String username) {
        UserPreference preference = new UserPreference();
        preference.setUsername(username);
        return preference;
    }
}
