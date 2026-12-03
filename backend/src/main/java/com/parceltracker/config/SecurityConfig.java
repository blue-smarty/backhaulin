package com.parceltracker.config;

import com.parceltracker.repository.CourierAccountRepository;
import com.parceltracker.repository.CustomerAccountRepository;
import com.parceltracker.repository.DispatcherAccountRepository;
import jakarta.servlet.DispatcherType;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers.frameOptions(frame -> frame.deny()))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/", "/login.html", "/shipper-login.html", "/admin/login.html",
                                "/dispatcher-login.html", "/driver-login.html", "/backhaul.html", "/styles.css",
                                "/driver-register.html", "/driver-register.js",
                                "/ocr/tesseract.min.js", "/ocr/worker.min.js", "/ocr/tesseract-core-lstm.wasm.js",
                                "/ocr/tesseract-core-simd-lstm.wasm.js", "/ocr/eng.traineddata.gz",
                                "/common.js", "/auth.js", "/backhaul.js", "/api/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/driver-applications").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/site-config").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/site-config").authenticated()
                        .requestMatchers("/api/auth/me", "/api/backhaul/**", "/api/preferences", "/api/preferences/**")
                        .authenticated()
                        .anyRequest().denyAll())
                .httpBasic(Customizer.withDefaults())
                .build();
    }

    @Bean
    UserDetailsService userDetailsService(CourierAccountRepository couriers, CustomerAccountRepository customers,
            DispatcherAccountRepository dispatchers, PasswordEncoder encoder,
            @Value("${backhaulin.admin.username:}") String admin,
            @Value("${backhaulin.admin.password:}") String password) {
        if (admin.isBlank() || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Configure an admin username and a password of 12 characters to 72 UTF-8 bytes");
        }
        String adminHash = encoder.encode(password);
        return username -> {
            if (admin.equalsIgnoreCase(username)) {
                return User.withUsername(admin).password(adminHash).roles("ADMIN").build();
            }
            return dispatchers.findById(username.toLowerCase(Locale.ROOT))
                    .map(a -> User.withUsername(a.getUsername()).password(a.getPasswordHash()).roles("DISPATCHER").build())
                    .or(() -> couriers.findById(username)
                            .map(a -> User.withUsername(a.getCourierId()).password(a.getPasswordHash()).roles("COURIER").build()))
                    .or(() -> customers.findById(username.toLowerCase(Locale.ROOT))
                            .map(a -> User.withUsername(a.getEmail()).password(a.getPasswordHash()).roles("CUSTOMER").build()))
                    .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        };
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
