package com.parceltracker.service;

import com.parceltracker.model.BackhaulEmptyLeg;
import com.parceltracker.model.BackhaulFatigueRecord;
import com.parceltracker.model.BackhaulLoad;
import com.parceltracker.model.BackhaulOffer;
import com.parceltracker.model.BackhaulTruck;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

final class BackhaulRules {
    static final Duration FATIGUE_RECORD_MAX_AGE = Duration.ofHours(1);
    static final Duration EMPTY_LEG_MAX_AGE = Duration.ofHours(4);

    private BackhaulRules() {}

    static boolean sameLocation(String first, String second) {
        return first != null && second != null
                && first.trim().toLowerCase(Locale.ROOT).equals(second.trim().toLowerCase(Locale.ROOT));
    }

    static boolean fatigueAllows(BackhaulFatigueRecord fatigue, BackhaulOffer offer, Instant now) {
        return fatigueIsCurrent(fatigue, now) && "STANDARD".equals(fatigue.getHoursOption())
                && fatigue.isFitToDrive()
                && offer.getPlannedWorkHours() <= fatigue.getAvailableWorkHours24h()
                && offer.getPlannedWorkHours() <= fatigue.getAvailableWorkHours7d()
                && offer.getPlannedWorkHours() <= fatigue.getHoursUntilRest();
    }

    static boolean fatigueIsCurrent(BackhaulFatigueRecord fatigue, Instant now) {
        return fatigue != null && fatigue.getRecordedAt() != null
                && !fatigue.getRecordedAt().isBefore(now.minus(FATIGUE_RECORD_MAX_AGE));
    }

    static boolean truckFits(BackhaulLoad load, BackhaulTruck truck) {
        return truck.isActive()
                && load.getWeightKg() <= truck.getPayloadKg()
                && truck.getTareKg() + load.getWeightKg() <= truck.getGvmKg()
                && truck.getCombinationTareKg() + load.getWeightKg() <= truck.getGcmKg()
                && load.getHeightCm() <= truck.getMaxHeightCm()
                && load.getWidthCm() <= truck.getMaxWidthCm()
                && load.getLengthCm() <= truck.getMaxLengthCm();
    }

    static boolean laneMatches(BackhaulLoad load, BackhaulEmptyLeg leg) {
        return sameLocation(load.getOrigin(), leg.getOrigin())
                && sameLocation(load.getDestination(), leg.getDestination());
    }

    static String laneKey(String origin, String destination) {
        return origin.trim().toLowerCase(Locale.ROOT) + "|" + destination.trim().toLowerCase(Locale.ROOT);
    }

    static boolean finitePositive(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
