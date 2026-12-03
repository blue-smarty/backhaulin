package com.parceltracker.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parceltracker.model.UserPreference;
import com.parceltracker.repository.UserPreferenceRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.Authentication;

class UserPreferenceControllerTest {
    private final UserPreferenceRepository repository = mock(UserPreferenceRepository.class);
    private final UserPreferenceController controller = new UserPreferenceController(repository);
    private final Authentication authentication = mock(Authentication.class);

    @Test
    void missingPreferencesUseTheAuthenticatedUsersDefaults() {
        when(authentication.getName()).thenReturn("dispatcher");
        when(repository.findById("dispatcher")).thenReturn(Optional.empty());

        UserPreference preferences = controller.getPreferences(authentication);

        assertEquals("dispatcher", preferences.getUsername());
        assertEquals("light", preferences.getTheme());
        assertEquals("comfortable", preferences.getLayout());
    }

    @Test
    void savesPreferencesToTheAuthenticatedAccount() {
        when(authentication.getName()).thenReturn("dispatcher");
        when(repository.findById("dispatcher")).thenReturn(Optional.empty());
        when(repository.save(any(UserPreference.class))).thenAnswer(invocation -> invocation.getArgument(0));

        controller.savePreferences(new UserPreferenceController.PreferenceRequest("dark", "compact"), authentication);

        ArgumentCaptor<UserPreference> capture = ArgumentCaptor.forClass(UserPreference.class);
        verify(repository).save(capture.capture());
        assertEquals("dispatcher", capture.getValue().getUsername());
        assertEquals("dark", capture.getValue().getTheme());
        assertEquals("compact", capture.getValue().getLayout());
    }
}
