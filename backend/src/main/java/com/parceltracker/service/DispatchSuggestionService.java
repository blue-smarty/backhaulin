package com.parceltracker.service;

import static com.parceltracker.service.BackhaulRules.EMPTY_LEG_MAX_AGE;
import static com.parceltracker.service.BackhaulRules.FATIGUE_RECORD_MAX_AGE;
import static com.parceltracker.service.BackhaulRules.fatigueIsCurrent;
import static com.parceltracker.service.BackhaulRules.laneKey;
import static com.parceltracker.service.BackhaulRules.laneMatches;
import static com.parceltracker.service.BackhaulRules.truckFits;

import com.parceltracker.model.BackhaulEmptyLeg;
import com.parceltracker.model.BackhaulFatigueRecord;
import com.parceltracker.model.BackhaulLaneRate;
import com.parceltracker.model.BackhaulLoad;
import com.parceltracker.model.BackhaulTruck;
import com.parceltracker.repository.BackhaulEmptyLegRepository;
import com.parceltracker.repository.BackhaulFatigueRecordRepository;
import com.parceltracker.repository.BackhaulLaneRateRepository;
import com.parceltracker.repository.BackhaulLoadRepository;
import com.parceltracker.repository.BackhaulTruckRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchSuggestionService {
    private final BackhaulLoadRepository loads;
    private final BackhaulEmptyLegRepository emptyLegs;
    private final BackhaulLaneRateRepository laneRates;
    private final BackhaulTruckRepository trucks;
    private final BackhaulFatigueRecordRepository fatigueRecords;

    public record DispatchSuggestion(String loadId, String emptyLegId, String courierId,
                                     String origin, String destination, BigDecimal requestedRate,
                                     BigDecimal laneMinimumRate, BigDecimal suggestedRate,
                                     Instant pickupAt, Instant availableAt, int score,
                                     int rateFitScore, int operationalFitScore,
                                     List<String> offerRequirements) {}

    private record CandidateReadiness(BackhaulFatigueRecord fatigue) {}

    public DispatchSuggestionService(BackhaulLoadRepository loads, BackhaulEmptyLegRepository emptyLegs,
                                     BackhaulLaneRateRepository laneRates, BackhaulTruckRepository trucks,
                                     BackhaulFatigueRecordRepository fatigueRecords) {
        this.loads = loads;
        this.emptyLegs = emptyLegs;
        this.laneRates = laneRates;
        this.trucks = trucks;
        this.fatigueRecords = fatigueRecords;
    }

    @Transactional(readOnly = true)
    public List<DispatchSuggestion> dispatchSuggestions() {
        Instant now = Instant.now();
        List<BackhaulEmptyLeg> availableLegs =
                emptyLegs.findByStatusAndAvailableAtAfterOrderByAvailableAtAsc(
                        "AVAILABLE", now.minus(EMPTY_LEG_MAX_AGE));
        List<DispatchSuggestion> suggestions = new ArrayList<>();

        for (BackhaulLoad load : loads.findByStatusOrderByCreatedAtDesc("OPEN")) {
            if (load.getPickupAt() == null || !load.getPickupAt().isAfter(now)
                    || load.getRequestedRate() == null || load.getRequestedRate().signum() < 0) {
                continue;
            }
            BackhaulLaneRate floor = laneRates.findById(laneKey(load.getOrigin(), load.getDestination()))
                    .orElse(null);
            if (floor == null || floor.getMinimumRate() == null) continue;

            for (BackhaulEmptyLeg leg : availableLegs) {
                CandidateReadiness readiness = suggestionReadiness(load, leg, floor, now);
                if (readiness == null) continue;
                BackhaulFatigueRecord fatigue = readiness.fatigue();
                BigDecimal suggestedRate = load.getRequestedRate().max(floor.getMinimumRate());
                int rateFit = rateFitScore(load.getRequestedRate(), floor.getMinimumRate());
                int operationalFit = operationalFitScore(leg, fatigue, now);
                suggestions.add(new DispatchSuggestion(load.getId(), leg.getId(), leg.getCourierId(),
                        load.getOrigin(), load.getDestination(), load.getRequestedRate(),
                        floor.getMinimumRate(), suggestedRate, load.getPickupAt(), leg.getAvailableAt(),
                        rateFit + operationalFit, rateFit, operationalFit,
                        List.of("Provide route-access evidence and a feasible planned/elapsed duration; "
                                + "offer creation rechecks all constraints.")));
            }
        }
        suggestions.sort(Comparator.comparingInt(DispatchSuggestion::score).reversed()
                .thenComparing(DispatchSuggestion::pickupAt)
                .thenComparing(DispatchSuggestion::loadId)
                .thenComparing(DispatchSuggestion::emptyLegId));
        return List.copyOf(suggestions);
    }

    private CandidateReadiness suggestionReadiness(BackhaulLoad load, BackhaulEmptyLeg leg,
                                                    BackhaulLaneRate floor, Instant now) {
        if (!"OPEN".equals(load.getStatus()) || !"AVAILABLE".equals(leg.getStatus())
                || leg.getAvailableAt() == null
                || leg.getAvailableAt().isBefore(now.minus(EMPTY_LEG_MAX_AGE))
                || load.getPickupAt().isBefore(leg.getAvailableAt())
                || !laneMatches(load, leg)) {
            return null;
        }
        BackhaulTruck truck = trucks.findById(leg.getCourierId()).orElse(null);
        if (truck == null || !truckFits(load, truck)) return null;
        BackhaulFatigueRecord fatigue =
                fatigueRecords.findFirstByCourierIdOrderByRecordedAtDesc(leg.getCourierId()).orElse(null);
        boolean eligible = fatigueIsCurrent(fatigue, now)
                && "STANDARD".equals(fatigue.getHoursOption()) && fatigue.isFitToDrive()
                && fatigue.getAvailableWorkHours24h() > 0 && fatigue.getAvailableWorkHours24h() <= 12
                && fatigue.getAvailableWorkHours7d() > 0 && fatigue.getAvailableWorkHours7d() <= 72
                && fatigue.getHoursUntilRest() > 0
                && floor.getMinimumRate() != null;
        return eligible ? new CandidateReadiness(fatigue) : null;
    }

    private int rateFitScore(BigDecimal requestedRate, BigDecimal minimumRate) {
        if (requestedRate.compareTo(minimumRate) >= 0) return 60;
        if (minimumRate.signum() == 0) return 60;
        return requestedRate.multiply(BigDecimal.valueOf(60))
                .divide(minimumRate, 0, java.math.RoundingMode.HALF_UP).intValue();
    }

    private int operationalFitScore(BackhaulEmptyLeg leg, BackhaulFatigueRecord fatigue, Instant now) {
        long legAgeSeconds = Math.max(0, Duration.between(leg.getAvailableAt(), now).getSeconds());
        long fatigueAgeSeconds = Math.max(0, Duration.between(fatigue.getRecordedAt(), now).getSeconds());
        double legFreshness = 1.0 - Math.min(1.0, (double) legAgeSeconds / EMPTY_LEG_MAX_AGE.getSeconds());
        double fatigueFreshness = 1.0 - Math.min(1.0,
                (double) fatigueAgeSeconds / FATIGUE_RECORD_MAX_AGE.getSeconds());
        double availableWorkHours = Math.min(fatigue.getAvailableWorkHours24h(),
                Math.min(fatigue.getAvailableWorkHours7d(), fatigue.getHoursUntilRest()));
        int freshnessScore = (int) Math.round((legFreshness + fatigueFreshness) * 10);
        int workMarginScore = (int) Math.round(Math.min(1.0, availableWorkHours / 12.0) * 20);
        return freshnessScore + workMarginScore;
    }
}
