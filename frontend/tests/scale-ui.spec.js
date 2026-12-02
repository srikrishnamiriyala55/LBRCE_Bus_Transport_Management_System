import { test, expect } from '@playwright/test';
import assert from 'node:assert/strict';

test('all 8,000 records are searchable and reachable with bounded DOM rows', async ({ page }) => {
 const errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{localStorage.setItem('user',JSON.stringify({id:1,role:'ADMIN',name:'Scale Test'}));localStorage.setItem('token','e30.'+btoa(JSON.stringify({exp:Math.floor(Date.now()/1000)+3600,purpose:'ACCESS'}))+'.test');});
 const students=Array.from({length:8000},(_,i)=>({id:i+1,rollNumber:'AUD'+String(i+1).padStart(5,'0'),name:'Audit Student '+(i+1),branch:'CSE',year:3,semester:6,phoneNumber:'9000000000',email:'student@example.invalid',status:'ACTIVE'}));
 await page.route('**/api/**',async route=>{const u=new URL(route.request().url());let body=[];
 if(u.pathname.endsWith('/academic-years'))body=[{id:1,yearName:'2025-26',active:false},{id:2,yearName:'2026-27',active:true}];
 else if(u.pathname.endsWith('/students'))body=students.filter(s=>!u.searchParams.get('search')||s.rollNumber.includes(u.searchParams.get('search')));
 else if(u.pathname.endsWith('/applications/summary'))body={registered:8000,total:8000,APPROVED:8000};
 else if(u.pathname.endsWith('/applications'))body=students.filter(s=>!u.searchParams.get('search')||s.rollNumber.includes(u.searchParams.get('search'))).map(s=>({id:s.id,studentName:s.name,rollNumber:s.rollNumber,studentRollNumber:s.rollNumber,busNumber:'AUDIT001',boardingPoint:'Point 1',academicYear:'2026-27',status:'APPROVED',appliedAt:'2026-12-01T10:00:00'}));
 await route.fulfill({json:body});});
 for(const path of ['/admin/students','/admin/applications']){
  await page.goto(path); await page.locator('table[aria-rowcount="8001"]').waitFor();
  const count=await page.locator('tbody tr[data-index]').count();assert(count>0&&count<100,'Virtual rows bounded: '+count);
  const scroller=page.getByRole('region',{name:'Scrollable data table, 8000 matching records'});
  await scroller.evaluate(e=>e.scrollTop=e.scrollHeight);await page.waitForTimeout(400); await page.getByText('AUD08000',{exact:true}).waitFor();
  const input=page.locator('input[placeholder^="Search"]').first();await input.fill('AUD08000');
  await page.locator('table[aria-rowcount="2"]').waitFor();await page.getByText('AUD08000',{exact:true}).waitFor();
  console.log(JSON.stringify({path,totalRecords:8000,mountedRows:count,lastRowReachable:true,lastRowSearch:true}));
 }
 await expect(errors).toEqual([]);
});
