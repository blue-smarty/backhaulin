package com.parceltracker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parceltracker.model.BackhaulComplianceCheck;
import com.parceltracker.model.BackhaulEmptyLeg;
import com.parceltracker.model.BackhaulFatigueRecord;
import com.parceltracker.model.BackhaulLaneRate;
import com.parceltracker.model.BackhaulLoad;
import com.parceltracker.model.BackhaulOffer;
import com.parceltracker.model.BackhaulTruck;
import com.parceltracker.model.CourierAccount;
import com.parceltracker.repository.BackhaulComplianceCheckRepository;
import com.parceltracker.repository.BackhaulEmptyLegRepository;
import com.parceltracker.repository.BackhaulFatigueRecordRepository;
import com.parceltracker.repository.BackhaulLaneRateHistoryRepository;
import com.parceltracker.repository.BackhaulLaneRateRepository;
import com.parceltracker.repository.BackhaulLoadRepository;
import com.parceltracker.repository.BackhaulOfferRepository;
import com.parceltracker.repository.BackhaulTruckRepository;
import com.parceltracker.repository.CourierAccountRepository;
import com.parceltracker.repository.CustomerAccountRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BackhaulServiceTest {
    private final BackhaulTruckRepository trucks = mock(BackhaulTruckRepository.class);
    private final BackhaulLoadRepository loads = mock(BackhaulLoadRepository.class);
    private final BackhaulEmptyLegRepository emptyLegs = mock(BackhaulEmptyLegRepository.class);
    private final BackhaulFatigueRecordRepository fatigueRecords = mock(BackhaulFatigueRecordRepository.class);
    private final BackhaulOfferRepository offers = mock(BackhaulOfferRepository.class);
    private final BackhaulComplianceCheckRepository checks = mock(BackhaulComplianceCheckRepository.class);
    private final BackhaulLaneRateRepository laneRates = mock(BackhaulLaneRateRepository.class);
    private final BackhaulLaneRateHistoryRepository laneRateHistory = mock(BackhaulLaneRateHistoryRepository.class);
    private final CourierAccountRepository couriers = mock(CourierAccountRepository.class);
    private final CustomerAccountRepository customers = mock(CustomerAccountRepository.class);
    private final BackhaulService service = new BackhaulService(trucks, loads, emptyLegs, fatigueRecords,
            checks, laneRates, laneRateHistory, couriers, customers);
    private final BackhaulOfferService offerService = new BackhaulOfferService(loads, emptyLegs, trucks,
            fatigueRecords, laneRates, offers, checks);
    private final DispatchSuggestionService suggestionService = new DispatchSuggestionService(
            loads, emptyLegs, laneRates, trucks, fatigueRecords);

    @Test
    void createsManualLegAndExpiresPriorStaleLeg() {
        BackhaulEmptyLeg stale = emptyLeg("old", "lane", Instant.now().minusSeconds(5 * 3600));
        when(couriers.findForUpdate("courier-1")).thenReturn(Optional.of(new CourierAccount()));
        when(trucks.findById("courier-1")).thenReturn(Optional.of(truck()));
        when(emptyLegs.findByCourierIdAndStatus("courier-1", "AVAILABLE")).thenReturn(Optional.of(stale));
        when(emptyLegs.save(any(BackhaulEmptyLeg.class))).thenAnswer(call -> call.getArgument(0));

        BackhaulEmptyLeg leg = service.createEmptyLeg("courier-1", " Brisbane ", " Sydney ");

        assertEquals("EXPIRED", stale.getStatus());
        verify(emptyLegs).saveAndFlush(stale);
        assertEquals("Brisbane", leg.getOrigin());
        assertEquals("Sydney", leg.getDestination());
        assertEquals("AVAILABLE", leg.getStatus());
        assertEquals("courier-1", leg.getCourierId());
    }

    @Test
    void rejectsDuplicateOrInactiveManualLegs() {
        when(couriers.findForUpdate("courier-1")).thenReturn(Optional.of(new CourierAccount()));
        BackhaulTruck truck = truck();
        when(trucks.findById("courier-1")).thenReturn(Optional.of(truck));
        when(emptyLegs.findByCourierIdAndStatus("courier-1", "AVAILABLE"))
                .thenReturn(Optional.of(emptyLeg("a", "b", Instant.now())));
        assertThrows(IllegalArgumentException.class, () -> service.createEmptyLeg("courier-1", "a", "b"));
        truck.setActive(false);
        assertThrows(IllegalArgumentException.class, () -> service.createEmptyLeg("courier-1", "a", "b"));
    }

    @Test
    void matchingUsesLegDestinationRatherThanTruckHomeBase() {
        Instant now = Instant.now();
        BackhaulTruck truck = truck();
        truck.setHomeBase("different city");
        when(loads.findById("load-1")).thenReturn(Optional.of(load("brisbane", "canberra", now)));
        when(emptyLegs.findById("leg-1")).thenReturn(Optional.of(emptyLeg("brisbane", "canberra", now)));
        when(trucks.findById("courier-1")).thenReturn(Optional.of(truck));
        when(fatigueRecords.findFirstByCourierIdOrderByRecordedAtDesc("courier-1")).thenReturn(Optional.of(fatigue(now)));
        when(laneRates.findById("brisbane|canberra")).thenReturn(Optional.of(laneRate("brisbane|canberra", "500.00")));
        when(offers.save(any(BackhaulOffer.class))).thenAnswer(call -> call.getArgument(0));

        var result = offerService.createOffer("load-1", "leg-1", new BigDecimal("600.00"), 1.0, 1.5,
                "route-ref", now.plusSeconds(1800), "dispatcher");
        assertEquals("CHECKS_PASSED", result.result());
        assertTrue(result.offer() != null);
    }

    @Test
    void ranksSuggestionsByRequestedRateFitWithoutCreatingOffers() {
        Instant now = Instant.now();
        BackhaulLoad betterFit = load("brisbane", "canberra", now);
        betterFit.setId("load-better-fit");
        betterFit.setRequestedRate(new BigDecimal("400.00"));
        BackhaulLoad worseFit = load("brisbane", "canberra", now);
        worseFit.setId("load-worse-fit");
        worseFit.setRequestedRate(new BigDecimal("250.00"));
        BackhaulEmptyLeg leg = emptyLeg("brisbane", "canberra", now);
        BackhaulLaneRate floor = laneRate("brisbane|canberra", "500.00");
        when(loads.findByStatusOrderByCreatedAtDesc("OPEN")).thenReturn(List.of(worseFit, betterFit));
        when(emptyLegs.findByStatusAndAvailableAtAfterOrderByAvailableAtAsc(eq("AVAILABLE"), any()))
                .thenReturn(List.of(leg));
        when(laneRates.findById("brisbane|canberra")).thenReturn(Optional.of(floor));
        when(trucks.findById("courier-1")).thenReturn(Optional.of(truck()));
        when(fatigueRecords.findFirstByCourierIdOrderByRecordedAtDesc("courier-1"))
                .thenReturn(Optional.of(fatigue(now)));

        List<DispatchSuggestionService.DispatchSuggestion> suggestions = suggestionService.dispatchSuggestions();

        assertEquals(2, suggestions.size());
        assertEquals("load-better-fit", suggestions.get(0).loadId());
        assertTrue(suggestions.get(0).score() > suggestions.get(1).score());
        assertEquals(new BigDecimal("500.00"), suggestions.get(0).suggestedRate());
        assertEquals(1, suggestions.get(0).offerRequirements().size());
        verifyNoInteractions(offers, checks);
    }

    @Test
    void excludesLaneTruckAndFatigueIneligibleSuggestions() {
        Instant now = Instant.now();
        BackhaulLoad load = load("brisbane", "canberra", now);
        load.setRequestedRate(new BigDecimal("500.00"));
        BackhaulEmptyLeg wrongLane = emptyLeg("brisbane", "sydney", now);
        wrongLane.setId("wrong-lane");
        BackhaulEmptyLeg unsuitableTruck = emptyLeg("brisbane", "canberra", now);
        unsuitableTruck.setId("unsuitable-truck");
        unsuitableTruck.setCourierId("courier-2");
        BackhaulEmptyLeg staleFatigue = emptyLeg("brisbane", "canberra", now);
        staleFatigue.setId("stale-fatigue");
        staleFatigue.setCourierId("courier-3");
        BackhaulTruck tooSmall = truck();
        tooSmall.setPayloadKg(200);
        BackhaulFatigueRecord expiredFatigue = fatigue(now.minusSeconds(3700));
        when(loads.findByStatusOrderByCreatedAtDesc("OPEN")).thenReturn(List.of(load));
        when(emptyLegs.findByStatusAndAvailableAtAfterOrderByAvailableAtAsc(eq("AVAILABLE"), any()))
                .thenReturn(List.of(wrongLane, unsuitableTruck, staleFatigue));
        when(laneRates.findById("brisbane|canberra"))
                .thenReturn(Optional.of(laneRate("brisbane|canberra", "500.00")));
        when(trucks.findById("courier-2")).thenReturn(Optional.of(tooSmall));
        when(trucks.findById("courier-3")).thenReturn(Optional.of(truck()));
        when(fatigueRecords.findFirstByCourierIdOrderByRecordedAtDesc("courier-3"))
                .thenReturn(Optional.of(expiredFatigue));

        assertTrue(suggestionService.dispatchSuggestions().isEmpty());
        verifyNoInteractions(offers, checks);
    }

    @Test
    void createsOfferOnlyAfterTruckFatigueLaneAndRouteEvidenceChecksPass() {
        Instant now = Instant.now();
        BackhaulLoad load = load("brisbane", "canberra", now);
        BackhaulEmptyLeg leg = emptyLeg("brisbane", "canberra", now);
        BackhaulTruck truck = truck();
        BackhaulFatigueRecord fatigue = fatigue(now);
        BackhaulLaneRate floor = laneRate("brisbane|canberra", "500.00");
        when(loads.findById("load-1")).thenReturn(Optional.of(load));
        when(emptyLegs.findById("leg-1")).thenReturn(Optional.of(leg));
        when(trucks.findById("courier-1")).thenReturn(Optional.of(truck));
        when(fatigueRecords.findFirstByCourierIdOrderByRecordedAtDesc("courier-1")).thenReturn(Optional.of(fatigue));
        when(laneRates.findById("brisbane|canberra")).thenReturn(Optional.of(floor));
        when(offers.save(any(BackhaulOffer.class))).thenAnswer(call -> call.getArgument(0));
        when(checks.save(any(BackhaulComplianceCheck.class))).thenAnswer(call -> call.getArgument(0));

        var result = offerService.createOffer("load-1", "leg-1", new BigDecimal("600.00"), 1.0, 1.5,
                "NHVR-JP-REF-123", now.plusSeconds(1800), "dispatcher");

        assertEquals("CHECKS_PASSED", result.result());
        assertEquals("OFFERED", result.offer().getStatus());
        assertEquals(1, result.reasons().size());
        ArgumentCaptor<BackhaulComplianceCheck> audit = ArgumentCaptor.forClass(BackhaulComplianceCheck.class);
        verify(checks).save(audit.capture());
        assertEquals("CHECKS_PASSED", audit.getValue().getResult());
        assertEquals("dispatcher", audit.getValue().getCheckedBy());
    }

    @Test
    void blocksOverweightLoadAndPersistsTheReasonInTheComplianceTrail() {
        Instant now = Instant.now();
        BackhaulLoad load = load("brisbane", "canberra", now);
        load.setWeightKg(900);
        when(loads.findById("load-1")).thenReturn(Optional.of(load));
        when(emptyLegs.findById("leg-1")).thenReturn(Optional.of(emptyLeg("brisbane", "canberra", now)));
        when(trucks.findById("courier-1")).thenReturn(Optional.of(truck()));
        when(fatigueRecords.findFirstByCourierIdOrderByRecordedAtDesc("courier-1"))
                .thenReturn(Optional.of(fatigue(now)));
        when(laneRates.findById("brisbane|canberra")).thenReturn(Optional.of(laneRate("brisbane|canberra", "500.00")));
        when(checks.save(any(BackhaulComplianceCheck.class))).thenAnswer(call -> call.getArgument(0));

        var result = offerService.createOffer("load-1", "leg-1", new BigDecimal("600.00"), 1.0, 1.5,
                "NHVR-JP-REF-123", now.plusSeconds(1800), "dispatcher");

        assertEquals("BLOCKED", result.result());
        assertNull(result.offer());
        org.junit.jupiter.api.Assertions.assertTrue(result.reasons().stream()
                .anyMatch(reason -> reason.contains("rated payload")));
        ArgumentCaptor<BackhaulComplianceCheck> audit = ArgumentCaptor.forClass(BackhaulComplianceCheck.class);
        verify(checks).save(audit.capture());
        assertEquals("BLOCKED", audit.getValue().getResult());
        org.junit.jupiter.api.Assertions.assertTrue(audit.getValue().getReasons().contains("rated payload"));
    }

    @Test
    void postsDetailedLoadIntoDispatcherReviewBeforeMatching() {
        when(customers.existsById("shipper@example.com")).thenReturn(true);
        when(loads.save(any(BackhaulLoad.class))).thenAnswer(call -> call.getArgument(0));
        when(checks.save(any(BackhaulComplianceCheck.class))).thenAnswer(call -> call.getArgument(0));

        Instant now = Instant.now();
        BackhaulLoad request = new BackhaulLoad();
        request.setDescription("Refrigerated produce");
        request.setFreightType("Refrigerated");
        request.setEquipment("Refrigerated");
        request.setTemperatureC(new BigDecimal("-2.5"));
        request.setPalletCount(18);
        request.setDangerousGoods(true);
        request.setDangerousGoodsClass("Class 3, UN 1203");
        request.setOrigin("Brisbane");
        request.setDestination("Canberra");
        request.setWeightKg(400);
        request.setHeightCm(100);
        request.setWidthCm(100);
        request.setLengthCm(200);
        request.setPickupAt(now.plusSeconds(3600));
        request.setPickupWindowEnd(now.plusSeconds(7200));
        request.setDeliveryWindowStart(now.plusSeconds(10800));
        request.setDeliverBy(now.plusSeconds(14400));
        request.setRequestedRate(new BigDecimal("800.00"));
        request.setMassAccurate(true);
        request.setScheduleSafe(true);
        request.setPrimaryDutyAcknowledged(true);

        BackhaulLoad posted = service.postLoad(request, "SHIPPER@example.com");

        assertEquals("PENDING_REVIEW", posted.getStatus());
        assertEquals("Refrigerated", posted.getFreightType());
        assertEquals(new BigDecimal("-2.5"), posted.getTemperatureC());
        assertEquals(18, posted.getPalletCount());
        assertEquals("Class 3, UN 1203", posted.getDangerousGoodsClass());
        assertEquals(now.plusSeconds(7200), posted.getPickupWindowEnd());

        when(loads.findById(posted.getId())).thenReturn(Optional.of(posted));
        BackhaulLoad approved = service.reviewLoad(posted.getId(), "APPROVE", null, "dispatcher");
        assertEquals("OPEN", approved.getStatus());
        ArgumentCaptor<BackhaulComplianceCheck> audit = ArgumentCaptor.forClass(BackhaulComplianceCheck.class);
        verify(checks, org.mockito.Mockito.times(2)).save(audit.capture());
        assertEquals("REVIEW_PENDING", audit.getAllValues().get(0).getResult());
        assertEquals("REVIEW_APPROVED", audit.getAllValues().get(1).getResult());
    }

    @Test
    void rejectionRequiresAndRecordsAReason() {
        BackhaulLoad pending = new BackhaulLoad();
        pending.setId("load-review");
        pending.setStatus("PENDING_REVIEW");
        when(loads.findById("load-review")).thenReturn(Optional.of(pending));
        when(loads.save(any(BackhaulLoad.class))).thenAnswer(call -> call.getArgument(0));
        when(checks.save(any(BackhaulComplianceCheck.class))).thenAnswer(call -> call.getArgument(0));

        BackhaulLoad rejected = service.reviewLoad("load-review", "REJECT", "Missing load restraint details", "dispatcher");

        assertEquals("REJECTED", rejected.getStatus());
        assertEquals("Missing load restraint details", rejected.getRejectionReason());
        ArgumentCaptor<BackhaulComplianceCheck> audit = ArgumentCaptor.forClass(BackhaulComplianceCheck.class);
        verify(checks).save(audit.capture());
        assertEquals("REVIEW_REJECTED", audit.getValue().getResult());
        assertEquals("dispatcher", audit.getValue().getCheckedBy());
    }

    private static BackhaulLoad load(String origin, String destination, Instant now) {
        BackhaulLoad load = new BackhaulLoad();
        load.setId("load-1");
        load.setOrigin(origin);
        load.setDestination(destination);
        load.setWeightKg(400);
        load.setHeightCm(100);
        load.setWidthCm(100);
        load.setLengthCm(200);
        load.setPickupAt(now.plusSeconds(7200));
        load.setDeliverBy(now.plusSeconds(14400));
        load.setStatus("OPEN");
        return load;
    }

    private static BackhaulEmptyLeg emptyLeg(String origin, String destination, Instant now) {
        BackhaulEmptyLeg leg = new BackhaulEmptyLeg();
        leg.setId("leg-1");
        leg.setCourierId("courier-1");
        leg.setOrigin(origin);
        leg.setDestination(destination);
        leg.setStatus("AVAILABLE");
        leg.setAvailableAt(now.minusSeconds(30));
        return leg;
    }

    private static BackhaulTruck truck() {
        BackhaulTruck truck = new BackhaulTruck();
        truck.setActive(true);
        truck.setHomeBase("canberra");
        truck.setTareKg(5000);
        truck.setCombinationTareKg(7000);
        truck.setGvmKg(10000);
        truck.setGcmKg(20000);
        truck.setPayloadKg(500);
        truck.setMaxHeightCm(300);
        truck.setMaxWidthCm(250);
        truck.setMaxLengthCm(600);
        return truck;
    }

    private static BackhaulFatigueRecord fatigue(Instant now) {
        BackhaulFatigueRecord record = new BackhaulFatigueRecord();
        record.setId("fatigue-1");
        record.setHoursOption("STANDARD");
        record.setRecordedAt(now);
        record.setFitToDrive(true);
        record.setAvailableWorkHours24h(8);
        record.setAvailableWorkHours7d(40);
        record.setHoursUntilRest(5);
        return record;
    }

    private static BackhaulLaneRate laneRate(String id, String amount) {
        BackhaulLaneRate rate = new BackhaulLaneRate();
        rate.setId(id);
        rate.setMinimumRate(new BigDecimal(amount));
        return rate;
    }
}
