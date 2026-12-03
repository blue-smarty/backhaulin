package com.parceltracker.repository;

import com.parceltracker.model.DriverApplication;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DriverApplicationRepository extends JpaRepository<DriverApplication, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select application from DriverApplication application where application.courierId = :id")
    Optional<DriverApplication> findForUpdate(@Param("id") String id);
}
