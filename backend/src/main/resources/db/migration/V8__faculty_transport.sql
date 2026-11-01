CREATE TABLE faculty_transport (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 employee_id VARCHAR(100) NOT NULL,
 name VARCHAR(255) NOT NULL, department VARCHAR(50) NOT NULL,
 designation VARCHAR(100) NOT NULL, email VARCHAR(255) NOT NULL,
 phone_number VARCHAR(20) NOT NULL, address VARCHAR(500) NOT NULL,
 emergency_contact VARCHAR(20), gender VARCHAR(30), date_of_birth DATE,
 bus_id BIGINT NOT NULL, boarding_point_id BIGINT NOT NULL,
 academic_year_id BIGINT NOT NULL,
 bus_number VARCHAR(255) NOT NULL, boarding_point VARCHAR(255) NOT NULL,
 status VARCHAR(20) NOT NULL, created_by VARCHAR(100) NOT NULL,
 created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL,
 CONSTRAINT uk_faculty_transport_year UNIQUE(employee_id,academic_year_id),
 CONSTRAINT fk_faculty_bus FOREIGN KEY(bus_id) REFERENCES bus(id),
 CONSTRAINT fk_faculty_point FOREIGN KEY(boarding_point_id) REFERENCES boarding_points(id),
 CONSTRAINT fk_faculty_year FOREIGN KEY(academic_year_id) REFERENCES academic_year(id),
 INDEX idx_faculty_capacity(bus_id,academic_year_id,status)
);
