-- Support per-student/per-year history and latest-record lookups without loading entities.
CREATE INDEX idx_application_student_year_id ON bus_application (student_id, academic_year_id, id);
CREATE INDEX idx_allocation_student_year_id ON transport_allocation (student_id, academic_year_id, id);
CREATE INDEX idx_pass_student_year_id ON bus_pass (student_id, academic_year_id, id);
