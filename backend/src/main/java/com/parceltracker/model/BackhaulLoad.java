package com.parceltracker.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "backhaul_loads")
public class BackhaulLoad {
    @Id
    private String id;

    @NotBlank
    @Size(max = 500)
    private String description;

    @Size(max = 50)
    @Column(name = "freight_type", length = 50)
    private String freightType;

    @Size(max = 50)
    @Column(length = 50)
    private String equipment;

    @Column(name = "temperature_c", precision = 6, scale = 2)
    private BigDecimal temperatureC;

    @Positive
    @Column(name = "pallet_count")
    private Integer palletCount;

    @Column(name = "dangerous_goods", nullable = false)
    private boolean dangerousGoods;

    @Size(max = 100)
    @Column(name = "dangerous_goods_class", length = 100)
    private String dangerousGoodsClass;

    @NotBlank
    private String origin;

    @NotBlank
    private String destination;

    @Positive
    @Column(name = "weight_kg", nullable = false)
    private double weightKg;

    @Positive
    @Column(name = "height_cm", nullable = false)
    private double heightCm;

    @Positive
    @Column(name = "width_cm", nullable = false)
    private double widthCm;

    @Positive
    @Column(name = "length_cm", nullable = false)
    private double lengthCm;

    @NotNull
    @Column(name = "pickup_at", nullable = false)
    private Instant pickupAt;

    @Column(name = "pickup_window_end")
    private Instant pickupWindowEnd;

    @Column(name = "delivery_window_start")
    private Instant deliveryWindowStart;

    @NotNull
    @Column(name = "deliver_by", nullable = false)
    private Instant deliverBy;

    @NotNull
    @DecimalMin("0.00")
    @Column(name = "requested_rate", nullable = false)
    private BigDecimal requestedRate;

    @Column(name = "shipper_email", nullable = false)
    private String shipperEmail;

    @Column(name = "mass_accurate", nullable = false)
    private boolean massAccurate;

    @Column(name = "schedule_safe", nullable = false)
    private boolean scheduleSafe;

    @Column(name = "primary_duty_acknowledged", nullable = false)
    private boolean primaryDutyAcknowledged;

    @Column(nullable = false)
    private String status;

    @Size(max = 500)
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getFreightType() { return freightType; }
    public void setFreightType(String freightType) { this.freightType = freightType; }
    public String getEquipment() { return equipment; }
    public void setEquipment(String equipment) { this.equipment = equipment; }
    public BigDecimal getTemperatureC() { return temperatureC; }
    public void setTemperatureC(BigDecimal temperatureC) { this.temperatureC = temperatureC; }
    public Integer getPalletCount() { return palletCount; }
    public void setPalletCount(Integer palletCount) { this.palletCount = palletCount; }
    public boolean isDangerousGoods() { return dangerousGoods; }
    public void setDangerousGoods(boolean dangerousGoods) { this.dangerousGoods = dangerousGoods; }
    public String getDangerousGoodsClass() { return dangerousGoodsClass; }
    public void setDangerousGoodsClass(String dangerousGoodsClass) { this.dangerousGoodsClass = dangerousGoodsClass; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public double getWeightKg() { return weightKg; }
    public void setWeightKg(double weightKg) { this.weightKg = weightKg; }
    public double getHeightCm() { return heightCm; }
    public void setHeightCm(double heightCm) { this.heightCm = heightCm; }
    public double getWidthCm() { return widthCm; }
    public void setWidthCm(double widthCm) { this.widthCm = widthCm; }
    public double getLengthCm() { return lengthCm; }
    public void setLengthCm(double lengthCm) { this.lengthCm = lengthCm; }
    public Instant getPickupAt() { return pickupAt; }
    public void setPickupAt(Instant pickupAt) { this.pickupAt = pickupAt; }
    public Instant getPickupWindowEnd() { return pickupWindowEnd; }
    public void setPickupWindowEnd(Instant pickupWindowEnd) { this.pickupWindowEnd = pickupWindowEnd; }
    public Instant getDeliveryWindowStart() { return deliveryWindowStart; }
    public void setDeliveryWindowStart(Instant deliveryWindowStart) { this.deliveryWindowStart = deliveryWindowStart; }
    public Instant getDeliverBy() { return deliverBy; }
    public void setDeliverBy(Instant deliverBy) { this.deliverBy = deliverBy; }
    public BigDecimal getRequestedRate() { return requestedRate; }
    public void setRequestedRate(BigDecimal requestedRate) { this.requestedRate = requestedRate; }
    public String getShipperEmail() { return shipperEmail; }
    public void setShipperEmail(String shipperEmail) { this.shipperEmail = shipperEmail; }
    public boolean isMassAccurate() { return massAccurate; }
    public void setMassAccurate(boolean massAccurate) { this.massAccurate = massAccurate; }
    public boolean isScheduleSafe() { return scheduleSafe; }
    public void setScheduleSafe(boolean scheduleSafe) { this.scheduleSafe = scheduleSafe; }
    public boolean isPrimaryDutyAcknowledged() { return primaryDutyAcknowledged; }
    public void setPrimaryDutyAcknowledged(boolean primaryDutyAcknowledged) { this.primaryDutyAcknowledged = primaryDutyAcknowledged; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
