package com.parceltracker.service;

import static com.parceltracker.service.BackhaulRules.EMPTY_LEG_MAX_AGE;
import static com.parceltracker.service.BackhaulRules.finitePositive;
import static com.parceltracker.service.BackhaulRules.laneKey;

import com.parceltracker.model.BackhaulComplianceCheck;
import com.parceltracker.model.BackhaulEmptyLeg;
import com.parceltracker.model.BackhaulFatigueRecord;
import com.parceltracker.model.BackhaulLaneRate;
import com.parceltracker.model.BackhaulLaneRateHistory;
import com.parceltracker.model.BackhaulLoad;
import com.parceltracker.model.BackhaulTruck;
import com.parceltracker.repository.BackhaulComplianceCheckRepository;
import com.parceltracker.repository.BackhaulEmptyLegRepository;
import com.parceltracker.repository.BackhaulFatigueRecordRepository;
import com.parceltracker.repository.BackhaulLaneRateHistoryRepository;
import com.parceltracker.repository.BackhaulLaneRateRepository;
import com.parceltracker.repository.BackhaulLoadRepository;
import com.parceltracker.repository.BackhaulTruckRepository;
import com.parceltracker.repository.CourierAccountRepository;
import com.parceltracker.repository.CustomerAccountRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BackhaulService {
    private final BackhaulTruckRepository trucks;
    private final BackhaulLoadRepository loads;
    private final BackhaulEmptyLegRepository emptyLegs;
    private final BackhaulFatigueRecordRepository fatigueRecords;
    private final BackhaulComplianceCheckRepository checks;
    private final BackhaulLaneRateRepository laneRates;
    private final BackhaulLaneRateHistoryRepository laneRateHistory;
    private final CourierAccountRepository couriers;
    private final CustomerAccountRepository customers;

    public BackhaulService(BackhaulTruckRepository trucks, BackhaulLoadRepository loads,
                           BackhaulEmptyLegRepository emptyLegs,
                           BackhaulFatigueRecordRepository fatigueRecords,
                           BackhaulComplianceCheckRepository checks,
                           BackhaulLaneRateRepository laneRates,
                           BackhaulLaneRateHistoryRepository laneRateHistory,
                           CourierAccountRepository couriers,
                           CustomerAccountRepository customers) {
        this.trucks = trucks;
        this.loads = loads;
        this.emptyLegs = emptyLegs;
        this.fatigueRecords = fatigueRecords;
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
