"""One-time, backed-up demo fleet replacement. Credentials come from environment.

Run without --apply to prepare/review SQL. Historical snapshots and fee ledgers
are preserved. Mapping fallback is for the existing demonstration allocations;
it is not evidence of a student's real-world boarding location.
"""
import argparse
import csv
import datetime
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
CATALOG = json.loads((ROOT / 'frontend/src/data/collegeTransportCatalog.json').read_text(encoding='utf-8'))
MYSQL = shutil.which('mysql')
ARGS = ['--host=' + os.environ['BTMS_DB_HOST'], '--port=' + os.environ['BTMS_DB_PORT'],
        '--user=' + os.environ['BTMS_DB_USER'], '--ssl-mode=REQUIRED', '--connect-timeout=20',
        '--default-character-set=utf8mb4', '--database=' + os.environ['BTMS_DB_NAME']]

def query(sql):
    result = subprocess.run([MYSQL, *ARGS, '--xml', '--execute=' + sql], check=True, capture_output=True)
    xml = re.sub(r'<\?xml[^>]*\?>', '', result.stdout.decode('utf-8'))
    return [{f.attrib['name']: f.text for f in row} for row in ET.fromstring('<results>'+xml+'</results>').findall('.//row')]

def quote(value):
    return "'" + str(value).replace('\\', '\\\\').replace("'", "''") + "'"

def normalized(value):
    return re.sub('[^A-Z0-9]', '', value.upper())

def client_backup(path):
    """Portable SQL backup through the working mysql client, one data snapshot."""
    assert query('SELECT COUNT(*) n FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA=DATABASE()')[0]['n'] == '0', 'Trigger backup needs mysqldump'
    tables=query("SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE' ORDER BY TABLE_NAME")
    definitions=query(';'.join('SHOW CREATE TABLE `'+row['TABLE_NAME']+'`' for row in tables))
    definitions={row['Table']:row['Create Table'] for row in definitions}
    all_fields=query("SELECT TABLE_NAME,COLUMN_NAME AS Field FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND EXTRA NOT LIKE '%VIRTUAL GENERATED%' AND EXTRA NOT LIKE '%STORED GENERATED%' ORDER BY TABLE_NAME,ORDINAL_POSITION")
    encoding=query("SELECT HEX(CAST(15000 AS BINARY)) number_hex,HEX(CAST(UNHEX('00FF') AS BINARY)) blob_hex")[0]
    assert encoding == {'number_hex':'3135303030','blob_hex':'00FF'}, 'Backup encoding check failed'
    header=['SET FOREIGN_KEY_CHECKS=0;', 'SET NAMES utf8mb4;']
    commands=['SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ;', 'START TRANSACTION WITH CONSISTENT SNAPSHOT;']
    for row in tables:
        name=row['TABLE_NAME']
        assert re.fullmatch('[a-z_]+', name)
        ddl=definitions[name]
        header.extend([f'DROP TABLE IF EXISTS `{name}`;',ddl+';'])
        fields=[field for field in all_fields if field['TABLE_NAME']==name]
        columns=','.join('`'+f['Field']+'`' for f in fields)
        values=[]
        for field in fields:
            column='`'+field['Field']+'`'
            values.append(f"IF({column} IS NULL,'NULL',CONCAT('UNHEX(',CHAR(39),HEX(CAST({column} AS BINARY)),CHAR(39),')'))")
        prefix=quote(f'INSERT INTO `{name}` ({columns}) VALUES (')
        commands.append('SELECT CONCAT('+prefix+','+(',\',\','.join(values))+",');') FROM `"+name+'`;')
    commands.append('COMMIT;')
    result=subprocess.run([MYSQL,*ARGS,'--batch','--raw','--skip-column-names'],input='\n'.join(commands).encode(),check=True,capture_output=True,timeout=90)
    path.write_bytes(('\n'.join(header)+'\n').encode()+result.stdout+b'\nSET FOREIGN_KEY_CHECKS=1;\n')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apply', action='store_true')
    parser.add_argument('--client-backup', action='store_true', help='Use mysql-client consistent-snapshot backup when mysqldump is incompatible')
    args = parser.parse_args()
    buses = query('SELECT * FROM bus ORDER BY id')
    points = query('SELECT * FROM boarding_points ORDER BY bus_id,order_index,id')
    routes = CATALOG['routes']
    assert len(routes) == 36 and all(r['stops'] for r in routes)
    # One-to-one route replacements preserve bus IDs and existing in-charge assignments.
    replacements = dict(zip(['BUS101','BUS102','BUS103','BUS104','BUS105','BUS106','BUS107',
                             'BUS108','BUS109','BUS110','BUS111','BUS113','BUS114'],
                            ['S8','J3','J4','S15','S1','J9','J17','S9','J12','J1','S10','S12','S11']))
    assert set(b['bus_number'] for b in buses) == set(replacements), 'Fleet changed; review mapping before rerunning'
    stamp = datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
    output = ROOT / 'tmp' / ('official-transport-' + stamp)
    output.mkdir(parents=True)
    sql = ["SET @fee_count=(SELECT COUNT(*) FROM fee);", "SET @payment_count=(SELECT COUNT(*) FROM payment);",
           "SET @paid=(SELECT COALESCE(SUM(paid_amount),0) FROM fee);",
           "SET @total=(SELECT COALESCE(SUM(total_amount),0) FROM fee);",
           "SET @allocation_count=(SELECT COUNT(*) FROM transport_allocation);",
           "SET @application_count=(SELECT COUNT(*) FROM bus_application);",
           "SET @pass_count=(SELECT COUNT(*) FROM bus_pass);"]
    report = []
    existing = {replacements[b['bus_number']]: b for b in buses}
    fk = query("SELECT TABLE_NAME,COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE REFERENCED_TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME='boarding_points'")
    for route in routes:
        code = route['code']
        stops = route['stops']
        bus = existing.get(code)
        start = stops[0]['name']
        if bus:
            sql.append(f"UPDATE bus SET bus_number={quote(code)},starting_point={quote(start)},ending_point='LBRCE',updated_at=NOW() WHERE id={int(bus['id'])};")
            sql.append(f"SET @bus={int(bus['id'])};")
        else:
            # Retain the application's existing 50-seat configuration; college must verify capacity.
            sql.append(f"INSERT INTO bus(bus_number,starting_point,ending_point,total_seats,available_seats,status,created_at,updated_at) VALUES({quote(code)},{quote(start)},'LBRCE',50,50,'ACTIVE',NOW(),NOW());")
            sql.append('SET @bus=LAST_INSERT_ID();')
        old = [p for p in points if bus and p['bus_id'] == bus['id']]
        # Temporary names allow canonical stops to be inserted without unique-name collisions.
        for point in old:
            sql.append(f"UPDATE boarding_points SET station_name=CONCAT('__IMPORT_OLD_',id) WHERE id={int(point['id'])};")
        for index, stop in enumerate(stops):
            status = 'INACTIVE' if stop['review'] else 'ACTIVE'
            sql.append(f"INSERT INTO boarding_points(bus_id,station_name,fee_amount,order_index,status,created_at,updated_at) VALUES(@bus,{quote(stop['name'])},{stop['fee']},{index},{quote(status)},NOW(),NOW());")
            sql.append(f'SET @point_{index}=LAST_INSERT_ID();')
        valid = [i for i,s in enumerate(stops) if not s['review']]
        for index, point in enumerate(old):
            exact = next((i for i in valid if normalized(stops[i]['name']) == normalized(point['station_name'])), None)
            target = exact if exact is not None else valid[index % len(valid)]
            report.append([point['id'],bus['bus_number'],point['station_name'],code,stops[target]['name'],
                           'exact-name' if exact is not None else 'demo-reassignment'])
            for ref in fk:
                table, column = ref['TABLE_NAME'], ref['COLUMN_NAME']
                assert re.fullmatch('[a-z_]+', table) and re.fullmatch('[a-z_]+', column)
                sql.append(f"UPDATE `{table}` SET `{column}`=@point_{target} WHERE `{column}`={int(point['id'])};")
            sql.append(f"DELETE FROM boarding_points WHERE id={int(point['id'])};")
    # Refresh only the current-year transport labels so current passes show the new fleet.
    # Past-year snapshots and all financial totals/payment references remain unchanged.
    for table in ['bus_application','transport_allocation']:
        sql.append(f"UPDATE {table} a JOIN academic_year y ON y.id=a.academic_year_id AND y.active=1 JOIN bus b ON b.id=a.bus_id JOIN boarding_points p ON p.id=a.boarding_point_id SET a.bus_number_snapshot=b.bus_number,a.starting_point_snapshot=b.starting_point,a.ending_point_snapshot=b.ending_point,a.boarding_point_snapshot=p.station_name;")
    sql.append("UPDATE bus b SET available_seats=total_seats-(SELECT COUNT(*) FROM transport_allocation a JOIN academic_year y ON y.id=a.academic_year_id AND y.active=1 WHERE a.bus_id=b.id AND a.status='ACTIVE');")
    assertions = [
        "(SELECT COUNT(*) FROM fee)<>@fee_count", "(SELECT COUNT(*) FROM payment)<>@payment_count",
        "(SELECT COALESCE(SUM(paid_amount),0) FROM fee)<>@paid", "(SELECT COALESCE(SUM(total_amount),0) FROM fee)<>@total",
        "(SELECT COUNT(*) FROM transport_allocation)<>@allocation_count", "(SELECT COUNT(*) FROM bus_application)<>@application_count",
        "(SELECT COUNT(*) FROM bus_pass)<>@pass_count", "(SELECT COUNT(*) FROM bus)<>36",
        "EXISTS(SELECT 1 FROM bus_application a JOIN boarding_points p ON p.id=a.boarding_point_id WHERE a.bus_id<>p.bus_id)",
        "EXISTS(SELECT 1 FROM transport_allocation a JOIN boarding_points p ON p.id=a.boarding_point_id WHERE a.bus_id<>p.bus_id)",
        "EXISTS(SELECT 1 FROM bus WHERE available_seats<0)"
    ]
    sql.append("IF " + ' OR '.join(assertions) + " THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Transport migration validation failed'; END IF;")
    full = 'DELIMITER $$\nCREATE PROCEDURE migrate_official_fleet()\nBEGIN\nDECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;\nSTART TRANSACTION;\n' + '\n'.join(sql) + '\nCOMMIT;\nEND$$\nDELIMITER ;\nCALL migrate_official_fleet();\nDROP PROCEDURE migrate_official_fleet;\n'
    (output / 'migration.sql').write_text(full, encoding='utf-8')
    with (output / 'boarding-point-mapping.csv').open('w',newline='',encoding='utf-8') as file:
        writer=csv.writer(file);writer.writerow(['old_point_id','old_bus','old_stop','new_bus','new_stop','method']);writer.writerows(report)
    mapping = {str(row[0]): row for row in report}
    students = query('SELECT a.id allocation_id,s.student_id roll_number,a.academic_year_id,a.boarding_point_id FROM transport_allocation a JOIN student s ON s.id=a.student_id ORDER BY a.id')
    with (output / 'student-route-mapping.csv').open('w',newline='',encoding='utf-8') as file:
        writer=csv.writer(file);writer.writerow(['allocation_id','roll_number','academic_year_id','old_bus','old_stop','new_bus','new_stop','method'])
        for student in students:
            row=mapping[student['boarding_point_id']]
            writer.writerow([student['allocation_id'],student['roll_number'],student['academic_year_id'],*row[1:]])
    incharges = {row['id']: row for row in query('SELECT id,teacher_id,name FROM incharge')}
    with (output / 'bus-incharge-mapping.csv').open('w',newline='',encoding='utf-8') as file:
        writer=csv.writer(file);writer.writerow(['old_bus','official_bus','incharge_id','teacher_id','incharge_name','assignment'])
        for route in routes:
            bus=existing.get(route['code'])
            person=incharges.get(bus.get('incharge_id')) if bus else None
            writer.writerow([bus['bus_number'] if bus else '',route['code'],person['id'] if person else '',
                             person['teacher_id'] if person else '',person['name'] if person else '',
                             'Preserved existing assignment' if person else 'Needs college assignment'])
    print(f'Prepared {len(routes)} routes / {sum(len(r["stops"]) for r in routes)} stops. Review: {output}')
    if args.apply:
        backup = output / 'before.sql'
        dump_args = [arg for arg in ARGS if not arg.startswith(('--database=', '--connect-timeout='))]
        if args.client_backup:
            client_backup(backup)
        else:
            subprocess.run([shutil.which('mysqldump'),*dump_args,'--single-transaction','--no-tablespaces','--set-gtid-purged=OFF','--column-statistics=0','--hex-blob','--skip-lock-tables','--result-file='+str(backup),os.environ['BTMS_DB_NAME']],check=True,timeout=90)
        assert backup.stat().st_size > 1000
        # Encrypt the sensitive backup to this Windows user's account before mutation.
        command = "$p='" + str(backup).replace("'","''") + "'; Add-Type -AssemblyName System.Security; [IO.File]::WriteAllBytes($p+'.dpapi',[Security.Cryptography.ProtectedData]::Protect([IO.File]::ReadAllBytes($p),$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)); if ((Get-Item -LiteralPath ($p+'.dpapi')).Length -gt 1000) { Remove-Item -LiteralPath $p } else { throw 'Backup encryption failed' }"
        subprocess.run(['powershell','-NoProfile','-Command',command],check=True)
        subprocess.run([MYSQL,*ARGS],input=full.encode('utf-8'),check=True)
        print('Committed. Encrypted backup and mapping report:',output)

if __name__ == '__main__':
    main()
