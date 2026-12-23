UPDATE labs SET wheelchair_accessible=id IN (1,2,4,10), has_lift=id IN (1,3,4),
 covered_pincodes=CASE id WHEN 1 THEN ARRAY['600045','600063'] WHEN 2 THEN ARRAY['600020']
 WHEN 3 THEN ARRAY['600040'] WHEN 4 THEN ARRAY['600017'] ELSE ARRAY['600063','600045'] END,
 subsidised=id IN (1,3) WHERE (id,name) IN ((1,'Palar Prism Diagnostics'),(2,'Coral Banyan Labs'),(3,'North Arc Biocare'),(4,'Lotus Loom Diagnostics'),(10,'Blue Petal Labs'));
INSERT INTO public_schemes(name,description,eligibility,benefits,location,official_url,scheme_type,is_demo,verified)
VALUES ('National Free Diagnostic Service Initiative','Reference only. Check availability with the public facility.','Confirm locally','Supports diagnostic services at public facilities. Test menus vary.','India','https://www.nhm.gov.in/New-update-2024-25/guidlines/Operational%20Guidelines_FDSI.pdf','REFERENCE',false,true);
INSERT INTO public_schemes(name,description,eligibility,benefits,location,pincode,scheme_type,is_demo,verified)
SELECT 'Fictional '||area||' Support Centre','Demo only. Check official sources for real assistance.','No eligibility assessment','Simulated diagnostic discount',area,pin,'DEMO_CENTRE',true,false
FROM (VALUES ('Perungalathur','600063'),('Tambaram','600045'),('Adyar','600020'),('Anna Nagar','600040')) a(area,pin);
INSERT INTO sponsorships(amount,contribution_type,anonymous) VALUES (500,'DIAGNOSTIC_SUPPORT',true),(750,'DIAGNOSTIC_SUPPORT',true),(250,'DIAGNOSTIC_SUPPORT',true);
UPDATE diagnostic_tests d SET explanation=v.info, measures=v.items, preparation=v.prep,source_url='https://medlineplus.gov/lab-tests/'||v.slug||'/'
FROM (VALUES
('Complete Blood Count','Counts different types of cells in blood.',ARRAY['Red blood cells','White blood cells','Platelets'],'Usually no special preparation for this test alone.','complete-blood-count-cbc'),
('Glycated Haemoglobin','Reflects average blood sugar over roughly three months.',ARRAY['Haemoglobin with glucose attached'],'Usually no fasting for this test alone.','hemoglobin-a1c-hba1c-test'),
('Liver Function Test','A group of blood measurements related to liver function.',ARRAY['Enzymes','Proteins'],'Ask the lab whether fasting is needed.','liver-function-tests'),
('Thyroid Stimulating Hormone','Measures a signal that helps control thyroid activity.',ARRAY['TSH'],'Check instructions with the ordering clinician.','tsh-thyroid-stimulating-hormone-test'),
('Fasting Blood Glucose','Measures blood sugar after a period without food.',ARRAY['Blood glucose'],'Confirm the fasting period with the laboratory.','blood-glucose-test')
) v(name,info,items,prep,slug) WHERE d.name=v.name;
INSERT INTO test_aliases SELECT id,'Fasting Blood Sugar' FROM diagnostic_tests WHERE name='Fasting Blood Glucose' ON CONFLICT DO NOTHING;
