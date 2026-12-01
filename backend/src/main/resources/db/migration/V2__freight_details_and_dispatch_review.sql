ALTER TABLE backhaul_loads
    ADD COLUMN freight_type varchar(50),
    ADD COLUMN equipment varchar(50),
    ADD COLUMN temperature_c numeric(6,2),
    ADD COLUMN pallet_count integer,
    ADD COLUMN dangerous_goods boolean NOT NULL DEFAULT false,
    ADD COLUMN dangerous_goods_class varchar(100),
    ADD COLUMN pickup_window_end timestamptz,
    ADD COLUMN delivery_window_start timestamptz,
    ADD COLUMN rejection_reason varchar(500),
    ADD CONSTRAINT backhaul_loads_pallet_count_positive
        CHECK (pallet_count IS NULL OR pallet_count > 0),
    ADD CONSTRAINT backhaul_loads_dangerous_goods_class_required
        CHECK (NOT dangerous_goods OR (dangerous_goods_class IS NOT NULL AND btrim(dangerous_goods_class) <> '')),
    ADD CONSTRAINT backhaul_loads_pickup_window_valid
        CHECK (pickup_window_end IS NULL OR (pickup_window_end > pickup_at AND pickup_window_end <= deliver_by)),
    ADD CONSTRAINT backhaul_loads_delivery_window_valid
        CHECK (delivery_window_start IS NULL
            OR (delivery_window_start >= pickup_at AND delivery_window_start < deliver_by));
