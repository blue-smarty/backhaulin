package com.parceltracker.controller;

import com.parceltracker.model.BackhaulFatigueRecord;
import com.parceltracker.model.BackhaulLoad;
import com.parceltracker.model.BackhaulTruck;
import com.parceltracker.model.BackhaulEmptyLeg;
import com.parceltracker.model.BackhaulOffer;
import com.parceltracker.model.BackhaulComplianceCheck;
import com.parceltracker.model.BackhaulLaneRate;
import com.parceltracker.model.BackhaulLaneRateHistory;
import com.parceltracker.service.BackhaulService;
import com.parceltracker.service.BackhaulOfferService;
import com.parceltracker.service.DispatchSuggestionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/backhaul")
public class BackhaulController {
    private final BackhaulService service;
    private final BackhaulOfferService offerService;
    private final DispatchSuggestionService suggestionService;

    public BackhaulController(BackhaulService service, BackhaulOfferService offerService,
                              DispatchSuggestionService suggestionService) {
        this.service = service;
        this.offerService = offerService;
        this.suggestionService = suggestionService;
    }

    public record TruckRequest(
            @NotBlank @Size(max = 120) String equipment,
            @NotBlank @Size(max = 255) String homeBase,
            @Positive double tareKg,
            @Positive double combinationTareKg,
            @Positive double gvmKg,
            @Positive double gcmKg,
            @Positive double payloadKg,
            @Positive double maxHeightCm,
            @Positive double maxWidthCm,
            @Positive double maxLengthCm,
            boolean active) {}

    public record LoadRequest(
            @NotBlank @Size(max = 500) String description,
            @NotBlank @Size(max = 50) String freightType,
            @NotBlank @Size(max = 50) String equipment,
            @Digits(integer = 4, fraction = 2) BigDecimal temperatureC,
            @NotNull @Positive Integer palletCount,
            boolean dangerousGoods,
            @Size(max = 100) String dangerousGoodsClass,
            @NotBlank @Size(max = 255) String origin,
            @NotBlank @Size(max = 255) String destination,
            @Positive @DecimalMax("1000000") double weightKg,
            @Positive @DecimalMax("1000000") double heightCm,
            @Positive @DecimalMax("1000000") double widthCm,
            @Positive @DecimalMax("1000000") double lengthCm,
            @NotNull Instant pickupAt,
            @NotNull Instant pickupWindowEnd,
            @NotNull Instant deliveryWindowStart,
            @NotNull Instant deliverBy,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal requestedRate,
            boolean massAccurate,
            boolean scheduleSafe,
            boolean primaryDutyAcknowledged,
            String shipperEmail) {}

    public record ReviewRequest(
            @NotBlank @Pattern(regexp = "APPROVE|REJECT") String decision,
            @Size(max = 500) String reason) {}

    public record FatigueRequest(
            @Pattern(regexp = "STANDARD") String hoursOption,
            @DecimalMin("0") @DecimalMax("12") double availableWorkHours24h,
            @DecimalMin("0") @DecimalMax("72") double availableWorkHours7d,
            @DecimalMin("0") @DecimalMax("12") double hoursUntilRest,
            boolean fitToDrive,
            @NotBlank @Size(max = 255) String workDiaryReference) {}

    public record OfferRequest(
            @NotBlank String loadId,
            @NotBlank String emptyLegId,
            @NotNull @Digits(integer = 10, fraction = 2) BigDecimal offeredRate,
            @Positive double plannedWorkHours,
            @Positive double expectedElapsedHours,
            @Size(max = 255) String routeAccessReference,
            @NotNull Instant expiresAt) {}

    public record DecisionRequest(
            @NotBlank @Pattern(regexp = "ACCEPT|DECLINE|COUNTER") String decision,
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal counterRate) {}

    public record CounterDecisionRequest(@NotBlank @Pattern(regexp = "ACCEPT|DECLINE") String decision) {}

    public record LaneRateRequest(
            @NotBlank @Size(max = 255) String origin,
            @NotBlank @Size(max = 255) String destination,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal minimumRate) {}

    public record EmptyLegRequest(@NotBlank @Size(max = 255) String courierId,
            @NotBlank @Size(max = 255) String origin,
            @NotBlank @Size(max = 255) String destination) {}

    @PutMapping("/trucks/{courierId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public BackhaulTruck saveTruck(@PathVariable String courierId, @Valid @RequestBody TruckRequest request) {
        BackhaulTruck truck = new BackhaulTruck();
        truck.setEquipment(request.equipment());
        truck.setHomeBase(request.homeBase());
        truck.setTareKg(request.tareKg());
        truck.setCombinationTareKg(request.combinationTareKg());
        truck.setGvmKg(request.gvmKg());
        truck.setGcmKg(request.gcmKg());
        truck.setPayloadKg(request.payloadKg());
        truck.setMaxHeightCm(request.maxHeightCm());
        truck.setMaxWidthCm(request.maxWidthCm());
        truck.setMaxLengthCm(request.maxLengthCm());
        truck.setActive(request.active());
        return service.saveTruck(courierId, truck);
    }

    @GetMapping("/trucks")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulTruck> trucks() {
        return service.listTrucks();
    }

    @PutMapping("/rate-floors")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public BackhaulLaneRate setRateFloor(@Valid @RequestBody LaneRateRequest request,
                                         Authentication authentication) {
        return service.setLaneRateFloor(request.origin(), request.destination(),
                request.minimumRate(), authentication.getName());
    }

    @GetMapping("/rate-floors")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulLaneRate> rateFloors() {
        return service.listLaneRateFloors();
    }

    @GetMapping("/rate-floors/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulLaneRateHistory> rateHistory(@org.springframework.web.bind.annotation.RequestParam String origin,
                                                     @org.springframework.web.bind.annotation.RequestParam String destination) {
        return service.laneRateHistory(origin, destination);
    }

    @PostMapping("/loads")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER', 'CUSTOMER')")
    public ResponseEntity<BackhaulLoad> postLoad(@Valid @RequestBody LoadRequest request,
                                                 Authentication authentication) {
        BackhaulLoad load = new BackhaulLoad();
        load.setDescription(request.description());
        load.setFreightType(request.freightType());
        load.setEquipment(request.equipment());
        load.setTemperatureC(request.temperatureC());
        load.setPalletCount(request.palletCount());
        load.setDangerousGoods(request.dangerousGoods());
        load.setDangerousGoodsClass(request.dangerousGoodsClass());
        load.setOrigin(request.origin());
        load.setDestination(request.destination());
        load.setWeightKg(request.weightKg());
        load.setHeightCm(request.heightCm());
        load.setWidthCm(request.widthCm());
        load.setLengthCm(request.lengthCm());
        load.setPickupAt(request.pickupAt());
        load.setPickupWindowEnd(request.pickupWindowEnd());
        load.setDeliveryWindowStart(request.deliveryWindowStart());
        load.setDeliverBy(request.deliverBy());
        load.setRequestedRate(request.requestedRate());
        load.setMassAccurate(request.massAccurate());
        load.setScheduleSafe(request.scheduleSafe());
        load.setPrimaryDutyAcknowledged(request.primaryDutyAcknowledged());
        String shipper = isStaff(authentication) ? request.shipperEmail() : authentication.getName();
        return ResponseEntity.status(HttpStatus.CREATED).body(service.postLoad(load, shipper));
    }

    @GetMapping("/loads")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulLoad> openLoads() {
        return service.listOpenLoads();
    }

    @GetMapping("/loads/review")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulLoad> loadsForReview() {
        return service.listLoadsForReview();
    }

    @PostMapping("/loads/{loadId}/review")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public BackhaulLoad reviewLoad(@PathVariable String loadId, @Valid @RequestBody ReviewRequest request,
                                   Authentication authentication) {
        return service.reviewLoad(loadId, request.decision(), request.reason(), authentication.getName());
    }

    @GetMapping("/loads/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<BackhaulLoad> myLoads(Authentication authentication) {
        return service.listShipperLoads(authentication.getName());
    }

    @GetMapping("/empty-legs")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulEmptyLeg> emptyLegs() {
        return service.listEmptyLegs();
    }

    @GetMapping("/offers/suggestions")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<DispatchSuggestionService.DispatchSuggestion> dispatchSuggestions() {
        return suggestionService.dispatchSuggestions();
    }

    @PostMapping("/empty-legs")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public ResponseEntity<BackhaulEmptyLeg> createEmptyLeg(@Valid @RequestBody EmptyLegRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.createEmptyLeg(request.courierId().trim(), request.origin(), request.destination()));
    }

    @PostMapping("/fatigue")
    @PreAuthorize("hasRole('COURIER')")
    public BackhaulFatigueRecord fatigue(@Valid @RequestBody FatigueRequest request,
                                         Authentication authentication) {
        BackhaulFatigueRecord record = new BackhaulFatigueRecord();
        record.setHoursOption(request.hoursOption());
        record.setAvailableWorkHours24h(request.availableWorkHours24h());
        record.setAvailableWorkHours7d(request.availableWorkHours7d());
        record.setHoursUntilRest(request.hoursUntilRest());
        record.setFitToDrive(request.fitToDrive());
        record.setWorkDiaryReference(request.workDiaryReference());
        return service.recordFatigue(authentication.getName(), record);
    }

    @PostMapping("/offers")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public BackhaulOfferService.OfferCreationResult createOffer(@Valid @RequestBody OfferRequest request,
                                                                 Authentication authentication) {
        return offerService.createOffer(request.loadId(), request.emptyLegId(), request.offeredRate(),
                request.plannedWorkHours(), request.expectedElapsedHours(),
                request.routeAccessReference(), request.expiresAt(),
                authentication.getName());
    }

    @GetMapping("/offers")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulOffer> activeOffers() {
        return offerService.listActiveOffers();
    }

    @GetMapping("/offers/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<BackhaulOffer> myOffers(Authentication authentication) {
        return offerService.offersForShipper(authentication.getName());
    }

    @PostMapping("/offers/{offerId}/decision")
    @PreAuthorize("hasRole('CUSTOMER')")
    public BackhaulOffer decide(@PathVariable String offerId, @Valid @RequestBody DecisionRequest request,
                                Authentication authentication) {
        return offerService.decideOffer(offerId, authentication.getName(), request.decision(), request.counterRate());
    }

    @PostMapping("/offers/{offerId}/counter-decision")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public BackhaulOffer decideCounter(@PathVariable String offerId,
                                       @Valid @RequestBody CounterDecisionRequest request,
                                       Authentication authentication) {
        return offerService.respondToCounter(offerId, request.decision(), authentication.getName());
    }

    @GetMapping("/loads/{loadId}/checks")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public List<BackhaulComplianceCheck> checks(@PathVariable String loadId) {
        return service.checksForLoad(loadId);
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(NoSuchElementException error) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
    }

    private static boolean isStaff(Authentication authentication) {
        return authentication.getAuthorities().stream().anyMatch(authority ->
                authority.getAuthority().equals("ROLE_ADMIN")
                        || authority.getAuthority().equals("ROLE_DISPATCHER"));
    }
}
