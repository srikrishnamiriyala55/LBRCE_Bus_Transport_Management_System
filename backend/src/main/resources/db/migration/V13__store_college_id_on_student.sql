ALTER TABLE student ADD COLUMN college_id_image MEDIUMBLOB NULL;

-- Preserve existing uploads if the earlier review workflow was used.
UPDATE student s
JOIN student_identity_proof p ON p.student_id = s.id
SET s.college_id_image = p.image_data
WHERE s.college_id_image IS NULL AND OCTET_LENGTH(p.image_data) > 0;

-- Keep prior review metadata without retaining duplicate copies of the card.
UPDATE student_identity_proof p
JOIN student s ON s.id = p.student_id
SET p.image_data = NULL, p.content_type = NULL
WHERE p.image_data IS NOT NULL AND p.image_data = s.college_id_image;
