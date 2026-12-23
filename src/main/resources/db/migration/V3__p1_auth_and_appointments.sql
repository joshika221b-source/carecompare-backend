ALTER TABLE packages ADD active boolean NOT NULL DEFAULT true;
CREATE TABLE users (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 full_name text NOT NULL, email text NOT NULL UNIQUE CHECK(email=lower(email)),
 phone text NOT NULL, password_hash text NOT NULL,
 role text NOT NULL CHECK(role IN ('PATIENT','LAB_ADMIN','SUPER_ADMIN')),
 lab_id bigint REFERENCES labs, CHECK((role='LAB_ADMIN')=(lab_id IS NOT NULL)),
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE appointment_slots (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, lab_id bigint NOT NULL REFERENCES labs,
 start_time timestamptz NOT NULL, end_time timestamptz NOT NULL CHECK(end_time>start_time),
 active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(id,lab_id)
);
CREATE INDEX slot_schedule ON appointment_slots(lab_id,start_time) WHERE active;
CREATE TABLE appointments (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 patient_id bigint NOT NULL REFERENCES users, lab_id bigint NOT NULL REFERENCES labs,
 slot_id bigint NOT NULL, FOREIGN KEY(slot_id,lab_id) REFERENCES appointment_slots(id,lab_id),
 start_time timestamptz NOT NULL, end_time timestamptz NOT NULL,
 booking_reference uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),
 total_amount numeric(16,2) NOT NULL CHECK(total_amount>=0),
 status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','CONFIRMED','COMPLETED','CANCELLED')),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 cancelled_at timestamptz, CHECK((status='CANCELLED')=(cancelled_at IS NOT NULL))
);
CREATE UNIQUE INDEX one_booking ON appointments(slot_id) WHERE status<>'CANCELLED';
CREATE INDEX patient_history ON appointments(patient_id,start_time);
CREATE INDEX incoming ON appointments(lab_id,start_time);
CREATE TABLE appointment_items (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 appointment_id bigint NOT NULL REFERENCES appointments,
 test_id bigint REFERENCES diagnostic_tests, package_id bigint REFERENCES packages,
 CHECK(num_nonnulls(test_id,package_id)=1),
 name text NOT NULL, price numeric(12,2) NOT NULL CHECK(price>=0),
 members bigint[] NOT NULL
);
CREATE INDEX booked_items ON appointment_items(appointment_id);
CREATE TABLE price_history (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 lab_id bigint NOT NULL, test_id bigint NOT NULL,
 FOREIGN KEY(lab_id,test_id) REFERENCES lab_tests,
 previous_price numeric(12,2) NOT NULL, new_price numeric(12,2) NOT NULL CHECK(new_price>=0),
 changed_by bigint NOT NULL REFERENCES users, changed_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX price_changes ON price_history(lab_id,test_id,changed_at);
