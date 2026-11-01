"""Create approved temporary in-charge accounts for currently unassigned buses.

Requires the same database environment as migrate_official_transport.py,
plus BTMS_INCHARGE_PASSWORD and BTMS_INCHARGE_MAILBOX. No secrets are stored.
"""
import csv
import datetime
import os
from pathlib import Path
import re
import subprocess
import migrate_official_transport as db

def main():
    buses=db.query("SELECT id,bus_number FROM bus WHERE incharge_id IS NULL AND status='ACTIVE' ORDER BY bus_number")
    if not buses:
        print('All active buses already have in-charges; no accounts created.');return
    mailbox=os.environ['BTMS_INCHARGE_MAILBOX']
    local,domain=mailbox.split('@')
    if domain.lower()!='gmail.com':raise ValueError('This setup uses approved Gmail plus-address aliases')
    existing=db.query('SELECT teacher_id FROM incharge')
    next_id=max([int(row['teacher_id'][3:]) for row in existing if re.fullmatch(r'TCH\d+',row['teacher_id'])]+[0])+1
    cache=db.ROOT/'backend/.maven-repo'
    crypto=next(cache.glob('org/springframework/security/spring-security-crypto/*/*.jar'))
    logging=list(cache.glob('commons-logging/commons-logging/*/*.jar'))
    jars=[str(crypto)]+[str(p) for p in logging]
    if not logging:
        jars += [str(p) for p in cache.glob('org/springframework/spring-jcl/*/*.jar')]
    result=subprocess.run(['java','--class-path',os.pathsep.join(jars),str(db.ROOT/'scripts/InchargePasswordTool.java'),str(len(buses))],capture_output=True,text=True,check=True)
    hashes=[line.strip() for line in result.stdout.splitlines() if line.startswith('$2')]
    assert len(hashes)==len(buses)
    folder=db.ROOT/'tmp'/('new-incharges-'+datetime.datetime.now().strftime('%Y%m%d-%H%M%S'))
    folder.mkdir(parents=True)
    backup=folder/'before.sql'
    db.client_backup(backup)
    command="$p='"+str(backup).replace("'","''")+"'; Add-Type -AssemblyName System.Security; [IO.File]::WriteAllBytes($p+'.dpapi',[Security.Cryptography.ProtectedData]::Protect([IO.File]::ReadAllBytes($p),$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)); if((Get-Item -LiteralPath ($p+'.dpapi')).Length -gt 1000){Remove-Item -LiteralPath $p}else{throw 'Backup failed'}"
    subprocess.run(['powershell','-NoProfile','-Command',command],check=True)
    statements=["SET @year=(SELECT id FROM academic_year WHERE active=1);", "IF @year IS NULL THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Active year required'; END IF;"]
    rows=[]
    for index,(bus,password_hash) in enumerate(zip(buses,hashes)):
        teacher='TCH'+str(next_id+index).zfill(3)
        email=local+'+btms-'+teacher.lower()+'@'+domain
        name='Transport In-charge '+bus['bus_number']
        values=[teacher,name,'7386349999',email,password_hash,'LBRCE Campus, L.B. Reddy Nagar, Mylavaram - 521230','CSE','Assistant Professor','ACTIVE']
        statements.append('INSERT INTO incharge(teacher_id,name,phone_number,email,password,address,department,designation,status,created_at,updated_at) VALUES('+','.join(db.quote(v) for v in values)+',NOW(),NOW());')
        statements.append('SET @incharge=LAST_INSERT_ID();')
        statements.append(f"UPDATE bus SET incharge_id=@incharge,updated_at=NOW() WHERE id={int(bus['id'])} AND incharge_id IS NULL;")
        statements.append("IF ROW_COUNT()<>1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Bus assignment changed; retry'; END IF;")
        statements.append(f"INSERT INTO bus_incharge_assignment(bus_id,incharge_id,academic_year_id,assigned_at,status,assigned_by) VALUES({int(bus['id'])},@incharge,@year,NOW(),'ACTIVE','ADMIN_SETUP');")
        rows.append([teacher,email,bus['bus_number'],name,'Temporary profile: verify department, designation and phone before real use'])
    sql='DELIMITER $$\nCREATE PROCEDURE create_transport_incharges()\nBEGIN\nDECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;\nSTART TRANSACTION;\n'+'\n'.join(statements)+'\nCOMMIT;\nEND$$\nDELIMITER ;\nCALL create_transport_incharges();\nDROP PROCEDURE create_transport_incharges;\n'
    subprocess.run([db.MYSQL,*db.ARGS],input=sql.encode(),check=True)
    with (folder/'accounts.csv').open('w',newline='',encoding='utf-8') as file:
        writer=csv.writer(file);writer.writerow(['user_id','otp_email','bus','name','profile_note']);writer.writerows(rows)
    print(f'Created {len(rows)} accounts: {rows[0][0]} through {rows[-1][0]}. Encrypted backup and account list: {folder}')

if __name__=='__main__':main()
