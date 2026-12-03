CREATE TABLE driver_applications (
    courier_id varchar(40) PRIMARY KEY,
    password_hash varchar(255) NOT NULL,
    contact_email varchar(200) NOT NULL,
    licence_name varchar(100) NOT NULL,
    licence_number varchar(100) NOT NULL,
    licence_state varchar(3) NOT NULL,
    licence_class varchar(30) NOT NULL,
    licence_expiry date NOT NULL,
    submitted_at timestamptz NOT NULL
);
