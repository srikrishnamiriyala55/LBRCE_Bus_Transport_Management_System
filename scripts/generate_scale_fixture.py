"""Generate synthetic SQL for an EMPTY disposable database; never connects to a database.

Usage: python scripts/generate_scale_fixture.py > tmp/performance-synthetic-8000.sql
Import only into the isolated test server on 127.0.0.1:13307 after creating the schema.
"""
import sys

HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy"
BRANCHES = ["CSE", "ECE", "IT", "MBA"]


def emit(table, columns, rows):
    if rows:
        print(f"INSERT INTO {table}({columns}) VALUES" + ",".join(rows) + ";")


def main():
    print("-- SYNTHETIC TEST DATA ONLY: empty isolated database on port 13307")
    print("SET NAMES utf8mb4; START TRANSACTION;")
    emit("academic_year", "id,year_name,active,start_date,end_date,created_at", [
        "(1,'2025-26',0,'2025-06-01','2026-05-31',NOW())",
        "(2,'2026-27',1,'2026-06-01','2027-05-31',NOW())"])
    emit("admin", "id,admin_id,name,email,password,status,created_at", [
        f"(1,'auditadmin','Audit Admin','admin@example.invalid','{HASH}','ACTIVE',NOW())"])
    for bus in range(1, 161):
        emit("incharge", "id,teacher_id,name,email,phone_number,address,department,designation,password,status,created_at", [
            f"({bus},'AUDT{bus:03}','Audit Incharge {bus}','teacher{bus}@example.invalid','9000000000','Test campus','CSE','Professor','{HASH}','ACTIVE',NOW())"])
        emit("bus", "id,bus_number,incharge_id,starting_point,ending_point,total_seats,available_seats,status,created_at", [
            f"({bus},'AUDIT{bus:03}',{bus},'Origin {bus}','Test Campus',60,10,'ACTIVE',NOW())"])
        emit("boarding_points", "id,bus_id,station_name,fee_amount,order_index,status,created_at,updated_at", [
            f"({bus},{bus},'Point {bus}',20000,0,'ACTIVE',NOW(),NOW())"])
        emit("bus_incharge_assignment", "bus_id,incharge_id,academic_year_id,assigned_at,status,assigned_by", [
            f"({bus},{bus},{year},NOW(),'ACTIVE','TEST')" for year in (1, 2)])
    # Batch inserts keep the generated file and database import reasonably small.
    for start in range(1, 8001, 500):
        groups = {key: [] for key in ("student", "academic", "application", "allocation", "fee", "pass", "payment")}
        for student in range(start, min(start + 500, 8001)):
            branch = BRANCHES[student % 4]
            study_year, semester = (2, 4) if branch == "MBA" else (3, 6)
            bus = (student - 1) // 50 + 1
            paid = (student % 3) * 10000
            fee_status = ["PENDING", "PARTIALLY_PAID", "PAID"][student % 3]
            # Synthetic BLOB payload exercises exclusion from list queries, not photo rendering.
            photo = "CONCAT(UNHEX('89504e470d0a1a0a'),REPEAT('x',16384))" if student <= 500 else "NULL"
            groups["student"].append(f"({student},'AUD{student:05}','Audit Student {student}','audit{student}@example.invalid','9000000000','2005-01-01','OTHER','Test Address','{branch}',{study_year},{semester},'O+','Test Parent','9000000001','ACTIVE','{HASH}',{photo},'image/png',NOW(),NOW())")
            for year in (1, 2):
                record = student + (year - 1) * 8000
                state = "ACTIVE" if year == 2 else "INACTIVE"
                snapshot = f"'Snapshot Student {student}','SNAP{student:05}'"
                route = f"'SNAPBUS{bus}','Historical Origin','Historical Campus','Historical Stop',20000"
                groups["academic"].append(f"({student},{year},'{branch}',{study_year},{semester},'ACTIVE',NOW(),NOW())")
                groups["application"].append(f"({record},{student},{bus},{bus},{year},'APPROVED',NOW(),NOW(),NOW(),{snapshot},{route})")
                groups["allocation"].append(f"({record},{student},{bus},{bus},{year},{record},'{state}',NOW(),NOW(),NOW(),{snapshot},'{branch}',{study_year},{semester},'9000000000',{route})")
                groups["fee"].append(f"({record},{student},{year},{record},20000,{paid},'{fee_status}',{int(paid > 0)},NOW(),NOW())")
                if paid:
                    groups["pass"].append(f"({record},{student},{record},{year},'AUDPASS{record}','audit-token-{record}','{state}','2025-06-01','2027-05-31',NOW(),NOW())")
                    groups["payment"].append(f"({record},{student},{record},{paid},'AUDORDER{record}','AUDTX{record}','SUCCESS','ADMIN_MANUAL',NOW(),NOW(),NOW())")
        emit("student", "id,student_id,name,email,phone_number,dob,gender,address,branch,year,semester,blood_group,parent_name,parent_phone_number,status,password,photo_data,photo_content_type,created_at,updated_at", groups["student"])
        emit("student_academic_details", "student_id,academic_year_id,branch,study_year,semester,status,created_at,updated_at", groups["academic"])
        emit("bus_application", "id,student_id,bus_id,boarding_point_id,academic_year_id,status,applied_at,created_at,updated_at,student_name_snapshot,roll_number_snapshot,bus_number_snapshot,starting_point_snapshot,ending_point_snapshot,boarding_point_snapshot,annual_fee_snapshot", groups["application"])
        emit("transport_allocation", "id,student_id,bus_id,boarding_point_id,academic_year_id,application_id,status,allocated_at,created_at,updated_at,student_name_snapshot,roll_number_snapshot,branch_snapshot,study_year_snapshot,semester_snapshot,phone_number_snapshot,bus_number_snapshot,starting_point_snapshot,ending_point_snapshot,boarding_point_snapshot,annual_fee_snapshot", groups["allocation"])
        emit("fee", "id,student_id,academic_year_id,allocation_id,total_amount,paid_amount,status,pass_eligible,created_at,updated_at", groups["fee"])
        emit("bus_pass", "id,student_id,allocation_id,academic_year_id,pass_number,verification_token,status,valid_from,valid_until,generated_at,created_at", groups["pass"])
        emit("payment", "id,student_id,fee_id,amount,order_id,transaction_id,status,gateway_name,paid_at,created_at,updated_at", groups["payment"])
    print("COMMIT;")


if __name__ == "__main__":
    main()
