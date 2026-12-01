package com.parceltracker.service;

import com.parceltracker.model.BackhaulComplianceCheck;
import com.parceltracker.model.BackhaulEmptyLeg;
import com.parceltracker.model.BackhaulFatigueRecord;
import com.parceltracker.model.BackhaulLoad;
import com.parceltracker.model.BackhaulLaneRate;
import com.parceltracker.model.BackhaulLaneRateHistory;
import com.parceltracker.model.BackhaulOffer;
import com.parceltracker.model.BackhaulTruck;
import com.parceltracker.repository.BackhaulComplianceCheckRepository;
import com.parceltracker.repository.BackhaulEmptyLegRepository;
import com.parceltracker.repository.BackhaulFatigueRecordRepository;
import com.parceltracker.repository.BackhaulLoadRepository;
import com.parceltracker.repository.BackhaulLaneRateRepository;
import com.parceltracker.repository.BackhaulLaneRateHistoryRepository;
import com.parceltracker.repository.BackhaulOfferRepository;
import com.parceltracker.repository.BackhaulTruckRepository;
import com.parceltracker.repository.CourierAccountRepository;
import com.parceltracker.repository.CustomerAccountRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BackhaulService {
    private static final Duration FATIGUE_RECORD_MAX_AGE = Duration.ofHours(1);
    private static final Duration EMPTY_LEG_MAX_AGE = Duration.ofHours(4);
    private final BackhaulTruckRepository trucks;
    private final BackhaulLoadRepository loads;
    private final BackhaulEmptyLegRepository emptyLegs;
    private final BackhaulFatigueRecordRepository fatigueRecords;
    private final BackhaulOfferRepository offers;
    private final BackhaulComplianceCheckRepository checks;
    private final BackhaulLaneRateRepository laneRates;
    private final BackhaulLaneRateHistoryRepository laneRateHistory;
    private final CourierAccountRepository couriers;
    private final CustomerAccountRepository customers;

    public record OfferCreationResult(BackhaulOffer offer, String result, List<String> reasons) {}

    public record DispatchSuggestion(String loadId, String emptyLegId, String courierId,
                                     String origin, String destination, BigDecimal requestedRate,
                                     BigDecimal laneMinimumRate, BigDecimal suggestedRate,
                                     Instant pickupAt, Instant availableAt, int score,
                                     int rateFitScore, int operationalFitScore,
                                     List<String> offerRequirements) {}

    private record CandidateReadiness(BackhaulFatigueRecord fatigue) {}

    public BackhaulService(BackhaulTruckRepository trucks, BackhaulLoadRepository loads,
                           BackhaulEmptyLegRepository emptyLegs,
                           BackhaulFatigueRecordRepository fatigueRecords,
                           BackhaulOfferRepository offers,
                           BackhaulComplianceCheckRepository checks,
                           BackhaulLaneRateRepository laneRates,
                           BackhaulLaneRateHistoryRepository laneRateHistory,
                           CourierAccountRepository couriers,
                           CustomerAccountRepository customers) {
        this.trucks = trucks;
        this.loads = loads;
        this.emptyLegs = emptyLegs;
        this.fatigueRecords = fatigueRecords;
        this.offers = offers;
        this.checks = checks;
        this.laneRates = laneRates;
        this.laneRateHistory = laneRateHistory;
        this.couriers = couriers;
        this.customers = customers;
    }

    @Transactional
    public BackhaulTruck saveTruck(String courierId, BackhaulTruck truck) {
        if (!couriers.existsById(courierId)) throw new NoSuchElementException("Courier not found");
        if (!finitePositive(truck.getTareKg()) || !finitePositive(truck.getCombinationTareKg())
                || !finitePositive(truck.getGvmKg()) || !finitePositive(truck.getGcmKg())
                || !finitePositive(truck.getPayloadKg()) || !finitePositive(truck.getMaxHeightCm())
                || !finitePositive(truck.getMaxWidthCm()) || !finitePositive(truck.getMaxLengthCm())
                || truck.getCombinationTareKg() < truck.getTareKg()
                || truck.getPayloadKg() > truck.getGvmKg() - truck.getTareKg()
                || truck.getGcmKg() < truck.getCombinationTareKg()
                || truck.getPayloadKg() > truck.getGcmKg() - truck.getCombinationTareKg()) {
            throw new IllegalArgumentException("Truck tare, payload, GVM and GCM values are inconsistent.");
        }
        truck.setCourierId(courierId);
        truck.setEquipment(truck.getEquipment().trim());
        truck.setHomeBase(truck.getHomeBase().trim());
        truck.setUpdatedAt(Instant.now());
        return trucks.save(truck);
    }

    public List<BackhaulTruck> listTrucks() {
        return trucks.findAll();
    }

    @Transactional
    public BackhaulLaneRate setLaneRateFloor(String origin, String destination, BigDecimal minimumRate, String actor) {
        String cleanOrigin = origin.trim();
        String cleanDestination = destination.trim();
        String id = laneKey(cleanOrigin, cleanDestination);
        BackhaulLaneRate lane = laneRates.findById(id).orElseGet(BackhaulLaneRate::new);
        BigDecimal previousRate = lane.getMinimumRate();
        lane.setId(id);
        lane.setOrigin(cleanOrigin);
        lane.setDestination(cleanDestination);
        lane.setMinimumRate(minimumRate);
        lane.setUpdatedBy(actor);
        lane.setUpdatedAt(Instant.now());
        BackhaulLaneRate saved = laneRates.save(lane);
        BackhaulLaneRateHistory history = new BackhaulLaneRateHistory();
        history.setLaneRateId(id);
        history.setPreviousRate(previousRate);
        history.setNewRate(minimumRate);
        history.setChangedBy(actor);
        history.setChangedAt(Instant.now());
        laneRateHistory.save(history);
        return saved;
    }

    public List<BackhaulLaneRate> listLaneRateFloors() {
        return laneRates.findAll();
    }

    public List<BackhaulLaneRateHistory> laneRateHistory(String origin, String destination) {
        return laneRateHistory.findByLaneRateIdOrderByChangedAtDesc(laneKey(origin, destination));
    }

    @Transactional
    public BackhaulLoad postLoad(BackhaulLoad request, String shipperEmail) {
        if (shipperEmail == null || !customers.existsById(shipperEmail.toLowerCase(Locale.ROOT))) {
            throw new NoSuchElementException("Shipper account not found");
        }
        Instant now = Instant.now();
        if (request.getPickupAt() == null || request.getDeliverBy() == null
                || !request.getDeliverBy().isAfter(request.getPickupAt())) {
            throw new IllegalArgumentException("Delivery deadline must be later than pickup time.");
        }
        if (request.getPickupWindowEnd() == null || !request.getPickupWindowEnd().isAfter(request.getPickupAt())
                || request.getPickupWindowEnd().isAfter(request.getDeliverBy())
                || request.getDeliveryWindowStart() == null
                || request.getDeliveryWindowStart().isBefore(request.getPickupAt())
                || !request.getDeliverBy().isAfter(request.getDeliveryWindowStart())) {
            throw new IllegalArgumentException("Pickup and delivery windows must have valid start and end times.");
        }
        if (!request.getPickupAt().isAfter(now)) {
            throw new IllegalArgumentException("Pickup time must be in the future.");
        }
        if (!finitePositive(request.getWeightKg()) || !finitePositive(request.getHeightCm())
                || !finitePositive(request.getWidthCm()) || !finitePositive(request.getLengthCm())
                || request.getRequestedRate() == null || request.getRequestedRate().signum() < 0) {
            throw new IllegalArgumentException("Load mass, dimensions and requested rate must be valid positive values.");
        }
        if (request.getFreightType() == null || request.getFreightType().isBlank()
                || request.getEquipment() == null || request.getEquipment().isBlank()
                || request.getPalletCount() == null || request.getPalletCount() <= 0) {
            throw new IllegalArgumentException("Freight type, equipment and a positive pallet count are required.");
        }
        if (request.isDangerousGoods()
                && (request.getDangerousGoodsClass() == null || request.getDangerousGoodsClass().isBlank())) {
            throw new IllegalArgumentException("Dangerous goods class or UN number is required.");
        }
        BackhaulLoad load = new BackhaulLoad();
        load.setId(UUID.randomUUID().toString());
        load.setShipperEmail(shipperEmail.toLowerCase(Locale.ROOT));
        load.setDescription(request.getDescription().trim());
        load.setFreightType(request.getFreightType().trim());
        load.setEquipment(request.getEquipment().trim());
        load.setTemperatureC(request.getTemperatureC());
        load.setPalletCount(request.getPalletCount());
        load.setDangerousGoods(request.isDangerousGoods());
        load.setDangerousGoodsClass(request.isDangerousGoods()
                ? request.getDangerousGoodsClass().trim() : null);
        load.setOrigin(request.getOrigin().trim());
        load.setDestination(request.getDestination().trim());
        load.setWeightKg(request.getWeightKg());
        load.setHeightCm(request.getHeightCm());
        load.setWidthCm(request.getWidthCm());
        load.setLengthCm(request.getLengthCm());
        load.setPickupAt(request.getPickupAt());
        load.setPickupWindowEnd(request.getPickupWindowEnd());
        load.setDeliveryWindowStart(request.getDeliveryWindowStart());
        load.setDeliverBy(request.getDeliverBy());
        load.setRequestedRate(request.getRequestedRate());
        load.setMassAccurate(request.isMassAccurate());
        load.setScheduleSafe(request.isScheduleSafe());
        load.setPrimaryDutyAcknowledged(request.isPrimaryDutyAcknowledged());
        boolean declarationsComplete = load.isMassAccurate() && load.isScheduleSafe()
                && load.isPrimaryDutyAcknowledged();
        load.setStatus(declarationsComplete ? "PENDING_REVIEW" : "ON_HOLD");
        load.setCreatedAt(now);
        load.setUpdatedAt(now);
        BackhaulLoad saved = loads.save(load);
        if (declarationsComplete) {
            recordCheck(saved.getId(), null, null, shipperEmail, "REVIEW_PENDING",
                    "Load is awaiting dispatcher review.",
                    "freightType=" + saved.getFreightType() + ";equipment=" + saved.getEquipment()
                            + ";dangerousGoods=" + saved.isDangerousGoods());
        } else {
            recordCheck(saved.getId(), null, null, shipperEmail, "BLOCKED",
                    "One or more shipper CoR declarations were not confirmed.",
                    "massAccurate=" + saved.isMassAccurate() + ";scheduleSafe=" + saved.isScheduleSafe()
                            + ";primaryDutyAcknowledged=" + saved.isPrimaryDutyAcknowledged());
        }
        return saved;
    }

    public List<BackhaulLoad> listLoadsForReview() {
        return loads.findByStatusOrderByCreatedAtDesc("PENDING_REVIEW");
    }

    @Transactional
    public BackhaulLoad reviewLoad(String loadId, String decision, String reason, String reviewer) {
        BackhaulLoad load = loads.findById(loadId)
                .orElseThrow(() -> new NoSuchElementException("Backhaul load not found"));
        if (!"PENDING_REVIEW".equals(load.getStatus())) {
            throw new IllegalArgumentException("Only loads awaiting review can be approved or rejected.");
        }
        if ("APPROVE".equals(decision)) {
            load.setStatus("OPEN");
            load.setRejectionReason(null);
            recordCheck(loadId, null, null, reviewer, "REVIEW_APPROVED",
                    "Dispatcher approved the load for matching.", "loadId=" + loadId);
        } else if ("REJECT".equals(decision)) {
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("A rejection reason is required.");
            }
            if (reason.length() > 500) {
                throw new IllegalArgumentException("Rejection reason must be 500 characters or fewer.");
            }
            String rejectionReason = reason.trim();
            load.setStatus("REJECTED");
            load.setRejectionReason(rejectionReason);
            recordCheck(loadId, null, null, reviewer, "REVIEW_REJECTED", rejectionReason,
                    "loadId=" + loadId);
        } else {
            throw new IllegalArgumentException("Review decision must be APPROVE or REJECT.");
        }
        load.setUpdatedAt(Instant.now());
        return loads.save(load);
    }

    public List<BackhaulLoad> listOpenLoads() {
        return loads.findByStatusOrderByCreatedAtDesc("OPEN");
    }

    public List<BackhaulLoad> listShipperLoads(String shipperEmail) {
        return loads.findByShipperEmailOrderByCreatedAtDesc(shipperEmail);
    }

    @Transactional
    public BackhaulFatigueRecord recordFatigue(String courierId, BackhaulFatigueRecord request) {
        if (!couriers.existsById(courierId)) throw new NoSuchElementException("Courier not found");
        if (!"STANDARD".equals(request.getHoursOption())) {
            throw new IllegalArgumentException("This release evaluates Standard Hours only.");
        }
        if (!Double.isFinite(request.getAvailableWorkHours24h())
                || !Double.isFinite(request.getAvailableWorkHours7d())
                || !Double.isFinite(request.getHoursUntilRest())
                || request.getAvailableWorkHours24h() < 0 || request.getAvailableWorkHours24h() > 12
                || request.getAvailableWorkHours7d() < 0 || request.getAvailableWorkHours7d() > 72
                || request.getHoursUntilRest() < 0 || request.getHoursUntilRest() > 12) {
            throw new IllegalArgumentException("Reported work and rest availability is outside configured Standard Hours limits.");
        }
        BackhaulFatigueRecord record = new BackhaulFatigueRecord();
        record.setId(UUID.randomUUID().toString());
        record.setCourierId(courierId);
        record.setHoursOption(request.getHoursOption());
        record.setAvailableWorkHours24h(request.getAvailableWorkHours24h());
        record.setAvailableWorkHours7d(request.getAvailableWorkHours7d());
        record.setHoursUntilRest(request.getHoursUntilRest());
        record.setFitToDrive(request.isFitToDrive());
        record.setWorkDiaryReference(request.getWorkDiaryReference().trim());
        record.setRecordedAt(Instant.now());
        return fatigueRecords.save(record);
    }

    public List<BackhaulEmptyLeg> listEmptyLegs() {
        return emptyLegs.findByStatusAndAvailableAtAfterOrderByAvailableAtAsc(
                "AVAILABLE", Instant.now().minus(EMPTY_LEG_MAX_AGE));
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

    @Transactional
    public OfferCreationResult createOffer(String loadId, String emptyLegId, BigDecimal offeredRate,
                                          double plannedWorkHours, double expectedElapsedHours,
                                          String routeAccessReference,
                                          Instant expiresAt, String dispatcher) {
        Instant now = Instant.now();
        BackhaulLoad load = loads.findById(loadId).orElseThrow(() -> new NoSuchElementException("Backhaul load not found"));
        BackhaulEmptyLeg emptyLeg = emptyLegs.findById(emptyLegId)
                .orElseThrow(() -> new NoSuchElementException("Empty leg not found"));
        BackhaulTruck truck = trucks.findById(emptyLeg.getCourierId())
                .orElse(null);
        BackhaulFatigueRecord fatigue = fatigueRecords
                .findFirstByCourierIdOrderByRecordedAtDesc(emptyLeg.getCourierId()).orElse(null);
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
        BackhaulLoad load = loads.findById(offer.getLoadId()).orElseThrow(() -> new NoSuchElementException("Backhaul load not found"));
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

    public List<BackhaulComplianceCheck> checksForLoad(String loadId) {
        if (!loads.existsById(loadId)) throw new NoSuchElementException("Backhaul load not found");
        return checks.findByLoadIdOrderByCheckedAtDesc(loadId);
    }

    @Transactional
    public BackhaulEmptyLeg createEmptyLeg(String courierId, String origin, String destination) {
        Instant now = Instant.now();
        couriers.findForUpdate(courierId)
                .orElseThrow(() -> new NoSuchElementException("Courier not found"));
        BackhaulTruck truck = trucks.findById(courierId)
                .orElseThrow(() -> new NoSuchElementException("Truck not found"));
        if (!truck.isActive()) throw new IllegalArgumentException("Truck must be active.");
        if (origin == null || origin.isBlank() || destination == null || destination.isBlank()) {
            throw new IllegalArgumentException("Origin and destination are required.");
        }
        emptyLegs.findByCourierIdAndStatus(courierId, "AVAILABLE").ifPresent(existing -> {
            if (!existing.getAvailableAt().isBefore(now.minus(EMPTY_LEG_MAX_AGE))) {
                throw new IllegalArgumentException("Courier already has an available empty leg.");
            }
            existing.setStatus("EXPIRED");
            emptyLegs.saveAndFlush(existing);
        });
        BackhaulEmptyLeg leg = new BackhaulEmptyLeg();
        leg.setId(UUID.randomUUID().toString());
        leg.setCourierId(courierId);
        leg.setOrigin(origin.trim());
        leg.setDestination(destination.trim());
        leg.setAvailableAt(now);
        leg.setStatus("AVAILABLE");
        leg.setCreatedAt(now);
        return emptyLegs.save(leg);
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

    private static boolean sameLocation(String first, String second) {
        return first != null && second != null
                && first.trim().toLowerCase(Locale.ROOT).equals(second.trim().toLowerCase(Locale.ROOT));
    }

    private static boolean fatigueAllows(BackhaulFatigueRecord fatigue, BackhaulOffer offer, Instant now) {
        return fatigueIsCurrent(fatigue, now) && "STANDARD".equals(fatigue.getHoursOption())
                && fatigue.isFitToDrive()
                && offer.getPlannedWorkHours() <= fatigue.getAvailableWorkHours24h()
                && offer.getPlannedWorkHours() <= fatigue.getAvailableWorkHours7d()
                && offer.getPlannedWorkHours() <= fatigue.getHoursUntilRest();
    }

    private static boolean fatigueIsCurrent(BackhaulFatigueRecord fatigue, Instant now) {
        return fatigue != null && fatigue.getRecordedAt() != null
                && !fatigue.getRecordedAt().isBefore(now.minus(FATIGUE_RECORD_MAX_AGE));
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

    private static boolean truckFits(BackhaulLoad load, BackhaulTruck truck) {
        return truck.isActive()
                && load.getWeightKg() <= truck.getPayloadKg()
                && truck.getTareKg() + load.getWeightKg() <= truck.getGvmKg()
                && truck.getCombinationTareKg() + load.getWeightKg() <= truck.getGcmKg()
                && load.getHeightCm() <= truck.getMaxHeightCm()
                && load.getWidthCm() <= truck.getMaxWidthCm()
                && load.getLengthCm() <= truck.getMaxLengthCm();
    }

    private static boolean laneMatches(BackhaulLoad load, BackhaulEmptyLeg leg) {
        return sameLocation(load.getOrigin(), leg.getOrigin())
                && sameLocation(load.getDestination(), leg.getDestination());
    }

    private static String laneKey(String origin, String destination) {
        return origin.trim().toLowerCase(Locale.ROOT) + "|" + destination.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean finitePositive(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
