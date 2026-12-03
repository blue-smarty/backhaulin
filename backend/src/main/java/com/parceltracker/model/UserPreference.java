package com.parceltracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_preferences")
public class UserPreference {
    @Id
    private String username;

    @Column(nullable = false, length = 10)
    private String theme = "light";

    @Column(nullable = false, length = 12)
    private String layout = "comfortable";

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getTheme() { return theme; }
    public void setTheme(String theme) { this.theme = theme; }
    public String getLayout() { return layout; }
    public void setLayout(String layout) { this.layout = layout; }
}
