package com.parceltracker.repository;

import com.parceltracker.model.BackhaulEmptyLeg;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BackhaulEmptyLegRepository extends JpaRepository<BackhaulEmptyLeg, String> {
    Optional<BackhaulEmptyLeg> findByCourierIdAndStatus(String courierId, String status);
    List<BackhaulEmptyLeg> findByStatusAndAvailableAtAfterOrderByAvailableAtAsc(String status,
                                                                                 java.time.Instant cutoff);
}
