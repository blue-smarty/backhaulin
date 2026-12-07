package com.parceltracker.service;

import static com.parceltracker.service.BackhaulRules.EMPTY_LEG_MAX_AGE;
import static com.parceltracker.service.BackhaulRules.FATIGUE_RECORD_MAX_AGE;
import static com.parceltracker.service.BackhaulRules.fatigueAllows;
import static com.parceltracker.service.BackhaulRules.fatigueIsCurrent;
import static com.parceltracker.service.BackhaulRules.laneKey;
import static com.parceltracker.service.BackhaulRules.laneMatches;
import static com.parceltracker.service.BackhaulRules.sameLocation;
import static com.parceltracker.service.BackhaulRules.truckFits;

import com.parceltracker.model.BackhaulComplianceCheck;
import com.parceltracker.model.BackhaulEmptyLeg;
import com.parceltracker.model.BackhaulFatigueRecord;
import com.parceltracker.model.BackhaulLaneRate;
import com.parceltracker.model.BackhaulLoad;
import com.parceltracker.model.BackhaulOffer;
import com.parceltracker.model.BackhaulTruck;
import com.parceltracker.repository.BackhaulComplianceCheckRepository;
import com.parceltracker.repository.BackhaulEmptyLegRepository;
import com.parceltracker.repository.BackhaulFatigueRecordRepository;
import com.parceltracker.repository.BackhaulLaneRateRepository;
import com.parceltracker.repository.BackhaulLoadRepository;
import com.parceltracker.repository.BackhaulOfferRepository;
import com.parceltracker.repository.BackhaulTruckRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BackhaulOfferService {
    private final BackhaulLoadRepository loads;
    private final BackhaulEmptyLegRepository emptyLegs;
    private final BackhaulTruckRepository trucks;
    private final BackhaulFatigueRecordRepository fatigueRecords;
    private final BackhaulLaneRateRepository laneRates;
    private final BackhaulOfferRepository offers;
    private final BackhaulComplianceCheckRepository checks;

    public record OfferCreationResult(BackhaulOffer offer, String result, List<String> reasons) {}

    public BackhaulOfferService(BackhaulLoadRepository loads, BackhaulEmptyLegRepository emptyLegs,
                                BackhaulTruckRepository trucks,
                                BackhaulFatigueRecordRepository fatigueRecords,
                                BackhaulLaneRateRepository laneRates, BackhaulOfferRepository offers,
                                BackhaulComplianceCheckRepository checks) {
        this.loads = loads;
        this.emptyLegs = emptyLegs;
        this.trucks = trucks;
        this.fatigueRecords = fatigueRecords;
        this.laneRates = laneRates;
        this.offers = offers;
        this.checks = checks;
    }

    @Transactional
    public OfferCreationResult createOffer(String loadId, String emptyLegId, BigDecimal offeredRate,
                                          double plannedWorkHours, double expectedElapsedHours,
                                          String routeAccessReference,
                                          Instant expiresAt, String dispatcher) {
        Instant now = Instant.now();
        BackhaulLoad load = loads.findById(loadId)
                .orElseThrow(() -> new NoSuchElementException("Backhaul load not found"));
        BackhaulEmptyLeg emptyLeg = emptyLegs.findById(emptyLegId)
                .orElseThrow(() -> new NoSuchElementException("Empty leg not found"));
        BackhaulTruck truck = trucks.findById(emptyLeg.getCourierId()).orElse(null);
        BackhaulFatigueRecord fatigue =
                fatigueRecords.findFirstByCourierIdOrderByRecordedAtDesc(emptyLeg.getCourierId()).orElse(null);
        BackhaulLaneRate laneRate = laneRates.findById(laneKey(load.getOrigin(), load.getDestination())).orElse(null);

        List<String> reasons = new ArrayList<>();
        if (!"OPEN".equals(load.getStatus())) reasons.add("Load is not open for matching.");
        if (!"AVAILABLE".equals(emptyLeg.getStatus())) reasons.add("Truck empty leg is no longer available.");
        if (truck == null || !truck.isActive()) reasons.add("No active truck profile is registered for this courier.");
        if (truck != null) {
            if (load.getWeightKg() > truck.getPayloadKg()) reasons.add("Load exceeds the truck's rated payload.");
            if (truck.getTareKg() + load.getWeightKg() > truck.getGvmKg()) reasons.add("Load plus tare exceeds the truck GVM.");
            if (truck.getCombinationTareKg() + load.getWeightKg() > truck.getGcmKg()) {
                reasons.add("Load plus combination tare exceeds the truck GCM.");
            }
            if (load.getHeightCm() > truck.getMaxHeightCm()) reasons.add("Load exceeds the registered height envelope.");
            if (load.getWidthCm() > truck.getMaxWidthCm()) reasons.add("Load exceeds the registered width envelope.");
            if (load.getLengthCm() > truck.getMaxLengthCm()) reasons.add("Load exceeds the registered length envelope.");
        }
        if (!fatigueIsCurrent(fatigue, now)) {
            reasons.add("A current driver work-diary availability record is required.");
        } else {
            if (!"STANDARD".equals(fatigue.getHoursOption())) {
                reasons.add("Driver availability was not recorded under Standard Hours.");
            }
            if (!fatigue.isFitToDrive()) reasons.add("Driver has not declared fit to drive.");
            if (plannedWorkHours > fatigue.getAvailableWorkHours24h()) reasons.add("Plan exceeds reported available work time in 24 hours.");
            if (plannedWorkHours > fatigue.getAvailableWorkHours7d()) reasons.add("Plan exceeds reported available work time in 7 days.");
            if (plannedWorkHours > fatigue.getHoursUntilRest()) reasons.add("Plan runs past the reported next required rest break.");
            if (plannedWorkHours > 12 || fatigue.getAvailableWorkHours24h() > 12
                    || fatigue.getAvailableWorkHours7d() > 72) {
                reasons.add("Plan conflicts with the configured Standard Hours ceilings.");
            }
        }
        if (!sameLocation(load.getOrigin(), emptyLeg.getOrigin())) {
            reasons.add("Load origin does not match the empty-leg location.");
        }
        if (!sameLocation(load.getDestination(), emptyLeg.getDestination())) {
            reasons.add("Load destination does not match the empty-leg destination.");
        }
        if (routeAccessReference == null || routeAccessReference.isBlank()) {
            reasons.add("External heavy-vehicle route-access evidence is required.");
        }
        if (laneRate == null) {
            reasons.add("A dispatcher-approved minimum rate is not configured for this lane.");
        } else if (offeredRate != null && offeredRate.compareTo(laneRate.getMinimumRate()) < 0) {
            reasons.add("Offer is below the approved lane rate floor.");
        }
        if (expiresAt == null || !expiresAt.isAfter(now) || !expiresAt.isBefore(load.getPickupAt())) {
            reasons.add("Offer expiry must be in the future and before the load pickup time.");
        } else if (expiresAt.isAfter(now.plus(FATIGUE_RECORD_MAX_AGE))) {
            reasons.add("Offer expiry cannot outlast the one-hour fatigue availability window.");
        }
        if (load.getPickupAt().isBefore(emptyLeg.getAvailableAt())) {
            reasons.add("Load pickup is scheduled before the truck becomes available.");
        }
        if (emptyLeg.getAvailableAt().isBefore(now.minus(EMPTY_LEG_MAX_AGE))) {
            reasons.add("The empty leg is stale and cannot be offered.");
        }
        if (!Double.isFinite(plannedWorkHours) || plannedWorkHours <= 0) {
            reasons.add("Planned work hours must be a finite positive value.");
        }
        if (!Double.isFinite(expectedElapsedHours) || expectedElapsedHours <= 0
                || plannedWorkHours > expectedElapsedHours) {
            reasons.add("Expected elapsed time must be positive and at least the planned work time.");
        } else if (expectedElapsedHours > 168) {
            reasons.add("Proposed road-plan duration exceeds the seven-day planning window.");
        } else if (load.getPickupAt().plusMillis(Math.round(expectedElapsedHours * 3_600_000))
                .isAfter(load.getDeliverBy())) {
            reasons.add("Proposed road-plan duration misses the shipper's delivery deadline.");
        }
        if (offeredRate == null || offeredRate.signum() < 0) reasons.add("Offer rate must not be negative.");

        String facts = "loadId=" + loadId + ";emptyLegId=" + emptyLegId
                + ";courierId=" + emptyLeg.getCourierId()
                + ";plannedWorkHours=" + plannedWorkHours
                + ";expectedElapsedHours=" + expectedElapsedHours
                + ";fatigueRecordId=" + (fatigue == null ? "missing" : fatigue.getId())
                + ";laneRateId=" + (laneRate == null ? "missing" : laneRate.getId())
                + ";routeAccessReference=" + (routeAccessReference == null ? "" : routeAccessReference.trim());
        if (!reasons.isEmpty()) {
            recordCheck(loadId, null, emptyLeg.getCourierId(), dispatcher, "BLOCKED",
                    String.join(" | ", reasons), facts);
            return new OfferCreationResult(null, "BLOCKED", List.copyOf(reasons));
        }

        BackhaulOffer offer = new BackhaulOffer();
        offer.setId(UUID.randomUUID().toString());
        offer.setLoadId(loadId);
        offer.setEmptyLegId(emptyLegId);
        offer.setOfferedRate(offeredRate);
        offer.setPlannedWorkHours(plannedWorkHours);
        offer.setExpectedElapsedHours(expectedElapsedHours);
        offer.setRouteAccessReference(routeAccessReference.trim());
        offer.setExpiresAt(expiresAt);
        offer.setStatus("OFFERED");
        offer.setCreatedBy(dispatcher);
        offer.setCreatedAt(now);
        BackhaulOffer saved = offers.save(offer);
        recordCheck(loadId, saved.getId(), emptyLeg.getCourierId(), dispatcher, "CHECKS_PASSED",
                "Automated checks passed; route-access evidence was recorded but not independently verified.",
                facts + ";offerId=" + saved.getId());
        return new OfferCreationResult(saved, "CHECKS_PASSED",
                List.of("Route-access evidence was recorded but not independently verified."));
    }

    @Transactional
    public List<BackhaulOffer> offersForShipper(String shipperEmail) {
        expireStaleOffers();
        List<String> loadIds = loads.findByShipperEmailOrderByCreatedAtDesc(shipperEmail).stream()
                .map(BackhaulLoad::getId).toList();
        return loadIds.isEmpty() ? List.of() : offers.findByLoadIdInOrderByCreatedAtDesc(loadIds);
    }

    @Transactional
    public List<BackhaulOffer> listActiveOffers() {
        expireStaleOffers();
        return offers.findByStatusInOrderByCreatedAtDesc(List.of("OFFERED", "COUNTERED"));
    }

    @Transactional
    public BackhaulOffer decideOffer(String offerId, String shipperEmail, String decision, BigDecimal counterRate) {
        expireStaleOffers();
        BackhaulOffer offer = offers.findById(offerId).orElseThrow(() -> new NoSuchElementException("Offer not found"));
        BackhaulLoad load = loads.findById(offer.getLoadId())
                .orElseThrow(() -> new NoSuchElementException("Backhaul load not found"));
        if (!load.getShipperEmail().equalsIgnoreCase(shipperEmail)) throw new NoSuchElementException("Offer not found");
        if (!"OFFERED".equals(offer.getStatus()) || !offer.getExpiresAt().isAfter(Instant.now())) {
            throw new IllegalArgumentException("Offer is no longer active.");
        }
        Instant now = Instant.now();
        switch (decision) {
            case "ACCEPT" -> {
                if (!"OPEN".equals(load.getStatus())) {
                    throw new IllegalArgumentException("Load is no longer available for matching.");
                }
                BackhaulEmptyLeg emptyLeg = emptyLegs.findById(offer.getEmptyLegId())
                        .orElseThrow(() -> new NoSuchElementException("Empty leg not found"));
                BackhaulFatigueRecord fatigue = fatigueRecords
                        .findFirstByCourierIdOrderByRecordedAtDesc(emptyLeg.getCourierId()).orElse(null);
                BackhaulTruck truck = trucks.findById(emptyLeg.getCourierId()).orElse(null);
                BackhaulLaneRate floor = laneRates.findById(laneKey(load.getOrigin(), load.getDestination())).orElse(null);
                if (!"AVAILABLE".equals(emptyLeg.getStatus())
                        || emptyLeg.getAvailableAt().isBefore(now.minus(EMPTY_LEG_MAX_AGE))
                        || !fatigueAllows(fatigue, offer, now) || truck == null || !truck.isActive()
                        || !truckFits(load, truck) || !laneMatches(load, emptyLeg) || floor == null
                        || offer.getOfferedRate().compareTo(floor.getMinimumRate()) < 0) {
                    offer.setStatus("EXPIRED");
                    offer.setDecidedAt(now);
                    offers.save(offer);
                    recordCheck(load.getId(), offer.getId(), emptyLeg.getCourierId(), shipperEmail, "BLOCKED",
                            "Driver availability, truck capacity or lane rate changed before acceptance.",
                            "fatigueRecordId=" + (fatigue == null ? "missing" : fatigue.getId())
                                    + ";truckProfileAvailable=" + (truck != null)
                                    + ";laneRateAvailable=" + (floor != null));
                    return offer;
                }
                offer.setStatus("ACCEPTED");
                load.setStatus("MATCHED");
                emptyLeg.setStatus("MATCHED");
                emptyLegs.save(emptyLeg);
                recordCheck(load.getId(), offer.getId(), emptyLeg.getCourierId(), shipperEmail, "MATCHED",
                        "Shipper accepted the offer.", "offerId=" + offer.getId());
            }
            case "DECLINE" -> offer.setStatus("DECLINED");
            case "COUNTER" -> {
                if (counterRate == null || counterRate.signum() < 0) {
                    throw new IllegalArgumentException("A non-negative counter rate is required.");
                }
                offer.setCounterRate(counterRate);
                offer.setStatus("COUNTERED");
            }
            default -> throw new IllegalArgumentException("Decision must be ACCEPT, DECLINE, or COUNTER.");
        }
        offer.setDecidedAt(now);
        load.setUpdatedAt(now);
        loads.save(load);
        return offers.save(offer);
    }

    @Transactional
    public BackhaulOffer respondToCounter(String offerId, String decision, String dispatcher) {
        expireStaleOffers();
        BackhaulOffer offer = offers.findById(offerId).orElseThrow(() -> new NoSuchElementException("Offer not found"));
        if (!"COUNTERED".equals(offer.getStatus()) || !offer.getExpiresAt().isAfter(Instant.now())) {
            throw new IllegalArgumentException("Counteroffer is no longer active.");
        }
        Instant now = Instant.now();
        if ("DECLINE".equals(decision)) {
            offer.setStatus("DECLINED");
            offer.setDecidedAt(now);
            recordCheck(offer.getLoadId(), offer.getId(), null, dispatcher, "COUNTER_DECLINED",
                    "Dispatcher declined the shipper counteroffer.", "offerId=" + offer.getId());
            return offers.save(offer);
        }
        if (!"ACCEPT".equals(decision)) {
            throw new IllegalArgumentException("Counter decision must be ACCEPT or DECLINE.");
        }
        BackhaulLoad load = loads.findById(offer.getLoadId())
                .orElseThrow(() -> new NoSuchElementException("Backhaul load not found"));
        BackhaulEmptyLeg emptyLeg = emptyLegs.findById(offer.getEmptyLegId())
                .orElseThrow(() -> new NoSuchElementException("Empty leg not found"));
        BackhaulFatigueRecord fatigue = fatigueRecords
                .findFirstByCourierIdOrderByRecordedAtDesc(emptyLeg.getCourierId()).orElse(null);
        BackhaulTruck truck = trucks.findById(emptyLeg.getCourierId()).orElse(null);
        if (!"OPEN".equals(load.getStatus()) || !"AVAILABLE".equals(emptyLeg.getStatus())
                || emptyLeg.getAvailableAt().isBefore(now.minus(EMPTY_LEG_MAX_AGE))
                || !fatigueAllows(fatigue, offer, now) || truck == null || !truck.isActive()
                || !truckFits(load, truck) || !laneMatches(load, emptyLeg)) {
            offer.setStatus("EXPIRED");
            offer.setDecidedAt(now);
            offers.save(offer);
            recordCheck(load.getId(), offer.getId(), emptyLeg.getCourierId(), dispatcher, "BLOCKED",
                    "Counteroffer could not be accepted because the load, truck or fatigue window is no longer available.",
                    "fatigueRecordId=" + (fatigue == null ? "missing" : fatigue.getId()));
            return offer;
        }
        BackhaulLaneRate floor = laneRates.findById(laneKey(load.getOrigin(), load.getDestination())).orElse(null);
        if (floor == null || offer.getCounterRate() == null
                || offer.getCounterRate().compareTo(floor.getMinimumRate()) < 0) {
            offer.setStatus("DECLINED");
            offer.setDecidedAt(now);
            BackhaulOffer declined = offers.save(offer);
            recordCheck(load.getId(), offer.getId(), emptyLeg.getCourierId(), dispatcher, "BLOCKED",
                    "Shipper counter rate is below the current approved lane floor.",
                    "counterRate=" + offer.getCounterRate() + ";laneRateId=" + (floor == null ? "missing" : floor.getId()));
            return declined;
        }
        offer.setOfferedRate(offer.getCounterRate());
        offer.setStatus("ACCEPTED");
        offer.setDecidedAt(now);
        load.setStatus("MATCHED");
        load.setUpdatedAt(now);
        emptyLeg.setStatus("MATCHED");
        loads.save(load);
        emptyLegs.save(emptyLeg);
        recordCheck(load.getId(), offer.getId(), emptyLeg.getCourierId(), dispatcher, "MATCHED",
                "Dispatcher accepted shipper counteroffer after rechecking the fatigue window.",
                "fatigueRecordId=" + fatigue.getId() + ";acceptedRate=" + offer.getOfferedRate());
        return offers.save(offer);
    }

    @Transactional
    public void expireStaleOffers() {
        Instant now = Instant.now();
        for (String status : List.of("OFFERED", "COUNTERED")) {
            for (BackhaulOffer offer : offers.findByStatusAndExpiresAtBefore(status, now)) {
                offer.setStatus("EXPIRED");
                offer.setDecidedAt(now);
                offers.save(offer);
            }
        }
    }

    private void recordCheck(String loadId, String offerId, String courierId, String actor,
                             String result, String reasons, String facts) {
        BackhaulComplianceCheck check = new BackhaulComplianceCheck();
        check.setLoadId(loadId);
        check.setOfferId(offerId);
        check.setCourierId(courierId);
        check.setCheckedBy(actor);
        check.setResult(result);
        check.setReasons(reasons);
        check.setFacts(facts);
        check.setCheckedAt(Instant.now());
        checks.save(check);
    }
}
