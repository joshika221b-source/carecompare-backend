INSERT INTO users(full_name,email,phone,role,lab_id,password_hash)
SELECT 'Demo '||r, replace(lower(r),'_','')||'@carecompare.com','9000000000',r,
 CASE WHEN r='LAB_ADMIN' THEN 1 END,
 '$2a$12$bQyTw1kNcYjYCe.XftijFu8D1qeyk/NeDoF3GgrPHtfCJ67GD4i6y'
FROM unnest(ARRAY['PATIENT','LAB_ADMIN','SUPER_ADMIN']) r;
INSERT INTO appointment_slots(lab_id,start_time,end_time)
SELECT id,t,t+interval '30 minutes' FROM labs CROSS JOIN
 (SELECT ((now() AT TIME ZONE 'Asia/Kolkata')::date+d+time '10:00') AT TIME ZONE 'Asia/Kolkata' t
 FROM generate_series(1,7) d) days;
