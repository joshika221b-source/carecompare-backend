INSERT INTO labs(name,locality,verified,home_charge) VALUES
('Palar Prism Diagnostics','Tambaram',true,90),
('Coral Banyan Labs','Adyar',true,150),
('North Arc Biocare','Anna Nagar',true,120),
('Lotus Loom Diagnostics','T. Nagar',true,100),
('Marshlight Labs','Velachery',true,80),
('Pearl Kite Diagnostics','Mylapore',true,125),
('Cedar Wave Labs','Porur',true,null),
('Indigo Palm Pathology','Guindy',true,75),
('Amber Reef Diagnostics','Thoraipakkam',true,110),
('Blue Petal Labs','Chromepet',true,60);

CREATE TEMP TABLE catalog(name text, alias text, base_price numeric, duration int) ON COMMIT DROP;
INSERT INTO catalog VALUES
('Complete Blood Count','CBC',300,6),
('Glycated Haemoglobin','HbA1c',450,12),
('Liver Function Test','LFT',650,12),
('Thyroid Stimulating Hormone','TSH',250,12),
('Fasting Blood Glucose','FBS',100,4),
('Lipid Profile','Lipids',500,12),
('Vitamin D 25 Hydroxy','Vit D',1100,24),
('Thyroid Profile','T3 T4 TSH',550,12),
('Kidney Function Test','KFT',600,12),
('Urine Routine Examination','CUE',150,6),
('Vitamin B12','B12',800,24),
('Serum Creatinine','Cr',180,6),
('Uric Acid','UA',200,6),
('Serum Calcium','Ca',190,6),
('C Reactive Protein','CRP',400,12),
('Erythrocyte Sedimentation Rate','ESR',150,6),
('Serum Ferritin','Ferritin',650,24),
('Iron Studies','Iron panel',700,24),
('Postprandial Blood Glucose','PPBS',110,4),
('Random Blood Glucose','RBS',90,4),
('Serum Electrolytes','Na K Cl',450,6),
('Total Bilirubin','TBIL',160,6),
('Alanine Aminotransferase','SGPT',200,6),
('Aspartate Aminotransferase','SGOT',200,6),
('Dengue NS1 Antigen','NS1',850,12),
('Malaria Parasite Smear','MP',250,6),
('Hepatitis B Surface Antigen','HBsAg',450,12),
('Prostate Specific Antigen','PSA',800,24),
('Serum Magnesium','Mg',350,12),
('Urine Culture and Sensitivity','Urine CS',700,48);
INSERT INTO diagnostic_tests(name) SELECT name FROM catalog ORDER BY ctid;
INSERT INTO test_aliases SELECT id,alias FROM diagnostic_tests JOIN catalog USING(name);
INSERT INTO lab_tests
 SELECT l.id,t.id,round(base_price*(80+mod(l.id*17+t.id*11+l.id*t.id,46))/500)*5,
 duration+mod(l.id*3+t.id,7)
 FROM labs l CROSS JOIN diagnostic_tests t JOIN catalog c ON c.name=t.name;

WITH bundles(lab_id,name,ids) AS (VALUES
 (1,'Sugar Monitor',ARRAY[2,5,19]),(2,'Heart Check',ARRAY[5,6]),
 (3,'Vitamin Duo',ARRAY[7,11]),(4,'Organ Health',ARRAY[3,9]),
 (5,'Annual Basic',ARRAY[1,2,3,4,5,6]),(6,'Anaemia Screen',ARRAY[1,17,18]),
 (7,'Bone Health',ARRAY[7,14]),(8,'Renal Basic',ARRAY[10,12,13]),
 (9,'Fever Panel',ARRAY[1,25,26]),(10,'Glucose Pair',ARRAY[5,19]),
 (1,'Inflammation Panel',ARRAY[1,15,16]),(2,'Wellness Trio',ARRAY[1,4,7]),
 (3,'Liver Enzymes',ARRAY[23,24]),(4,'Mineral Check',ARRAY[14,29]),
 (5,'Metabolic Panel',ARRAY[2,6,8])
), added AS (
 INSERT INTO packages(lab_id,name,price,hours)
 SELECT lab_id,name,round(sum(price)*0.78),max(hours)
 FROM bundles JOIN lab_tests USING(lab_id) WHERE test_id=ANY(ids)
 GROUP BY lab_id,name RETURNING id,lab_id,name
)
INSERT INTO package_tests SELECT id,unnest(ids) FROM added JOIN bundles USING(lab_id,name);
