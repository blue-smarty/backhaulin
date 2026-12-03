package com.parceltracker.repository;

import com.parceltracker.model.SiteConfiguration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SiteConfigurationRepository extends JpaRepository<SiteConfiguration, Boolean> {
}
