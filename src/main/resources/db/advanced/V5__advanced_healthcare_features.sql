ALTER TABLE labs ADD wheelchair_accessible boolean, ADD has_lift boolean,
 ADD covered_pincodes text[] NOT NULL DEFAULT '{}', ADD subsidised boolean NOT NULL DEFAULT false,
 ADD verification_at timestamptz, ADD verification_by bigint REFERENCES users;
CREATE INDEX coverage ON labs USING gin(covered_pincodes);
ALTER TABLE diagnostic_tests ADD explanation text, ADD preparation text, ADD measures text[], ADD source_url text;
ALTER TABLE users ADD enabled boolean NOT NULL DEFAULT true, ADD demo boolean NOT NULL DEFAULT false;
UPDATE users SET demo=true WHERE email IN ('patient@carecompare.com','labadmin@carecompare.com','superadmin@carecompare.com')
 AND password_hash='$2a$12$bQyTw1kNcYjYCe.XftijFu8D1qeyk/NeDoF3GgrPHtfCJ67GD4i6y';
ALTER TABLE appointments ADD pass_code text UNIQUE, ADD booking_group_reference uuid,
 ADD retry_key text, ADD request_signature text, ADD UNIQUE(patient_id,retry_key), ADD UNIQUE(id,patient_id,lab_id);
UPDATE appointments SET pass_code='CC-'||gen_random_uuid() WHERE status='CONFIRMED';
CREATE INDEX booking_groups ON appointments(patient_id,booking_group_reference);
CREATE INDEX booking_dates ON appointments(created_at);
CREATE TABLE prescriptions (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, patient_id bigint NOT NULL REFERENCES users,
 extraction_status text NOT NULL CHECK(extraction_status IN ('PENDING_CONFIRMATION','CONFIRMED')),
 extraction_method text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), confirmed_at timestamptz
);
CREATE INDEX prescription_owner ON prescriptions(patient_id,id DESC);
CREATE TABLE prescription_tests (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, prescription_id bigint NOT NULL REFERENCES prescriptions,
 diagnostic_test_id bigint NOT NULL REFERENCES diagnostic_tests, matched_text text,
 match_status text NOT NULL, confidence_score numeric(3,2) CHECK(confidence_score BETWEEN 0 AND 1),
 confirmed boolean NOT NULL DEFAULT false, created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(prescription_id,diagnostic_test_id)
);
CREATE TABLE reviews (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, patient_id bigint NOT NULL, lab_id bigint NOT NULL,
 appointment_id bigint NOT NULL UNIQUE, FOREIGN KEY(appointment_id,patient_id,lab_id) REFERENCES appointments(id,patient_id,lab_id),
 rating int NOT NULL CHECK(rating BETWEEN 1 AND 5), comment varchar(1000),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX review_feed ON reviews(lab_id,id DESC);
CREATE TABLE notifications (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, user_id bigint NOT NULL REFERENCES users,
 type text NOT NULL, title text NOT NULL, message text NOT NULL, reference_type text NOT NULL, reference_id bigint NOT NULL,
 is_read boolean NOT NULL DEFAULT false, created_at timestamptz NOT NULL DEFAULT now(), read_at timestamptz,
 UNIQUE(user_id,type,reference_type,reference_id)
);
CREATE INDEX inbox ON notifications(user_id,id DESC);
CREATE TABLE test_price_watches (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, patient_id bigint NOT NULL REFERENCES users,
 diagnostic_test_id bigint NOT NULL REFERENCES diagnostic_tests, lab_id bigint REFERENCES labs,
 target_price numeric(12,2) NOT NULL CHECK(target_price>0), active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), triggered_at timestamptz,
 FOREIGN KEY(lab_id,diagnostic_test_id) REFERENCES lab_tests
);
CREATE UNIQUE INDEX active_watch ON test_price_watches(patient_id,diagnostic_test_id,coalesce(lab_id,0)) WHERE active;
CREATE INDEX watch_event ON test_price_watches(diagnostic_test_id,target_price) WHERE active;
CREATE TABLE slot_waitlists (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, patient_id bigint NOT NULL REFERENCES users,
 lab_id bigint NOT NULL, slot_id bigint NOT NULL, FOREIGN KEY(slot_id,lab_id) REFERENCES appointment_slots(id,lab_id),
 status text NOT NULL DEFAULT 'WAITING' CHECK(status IN ('WAITING','NOTIFIED','LEFT')),
 created_at timestamptz NOT NULL DEFAULT now(), notified_at timestamptz
);
CREATE UNIQUE INDEX active_wait ON slot_waitlists(slot_id,patient_id) WHERE status='WAITING';
CREATE INDEX patient_wait ON slot_waitlists(patient_id);
CREATE TABLE public_schemes (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, name text NOT NULL UNIQUE, description text NOT NULL,
 eligibility text NOT NULL, benefits text NOT NULL, location text NOT NULL, pincode text,
 official_url text, scheme_type text NOT NULL, is_demo boolean NOT NULL, verified boolean NOT NULL,
 active boolean NOT NULL DEFAULT true, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE sponsorships (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, sponsor_user_id bigint REFERENCES users,
 amount numeric(12,2) NOT NULL CHECK(amount>0), contribution_type text NOT NULL,
 status text NOT NULL DEFAULT 'SIMULATED' CHECK(status='SIMULATED'), anonymous boolean NOT NULL,
 is_demo boolean NOT NULL DEFAULT true CHECK(is_demo), created_at timestamptz NOT NULL DEFAULT now()
);
