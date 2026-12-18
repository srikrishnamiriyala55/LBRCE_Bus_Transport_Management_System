import React, {useEffect, useMemo, useState} from 'react';
import api from '../utils/axios';
import SearchField from '../components/common/SearchField';
import DataTable from '../components/common/DataTable';
import Modal from '../components/common/Modal';
import LoadingSpinner from '../components/common/LoadingSpinner';
import {useToast} from '../components/common/Toast';
import {DEPARTMENTS} from '../utils/academicOptions';

const empty={employeeId:'',name:'',department:'',designation:'',email:'',phoneNumber:'',address:'',emergencyContact:'',gender:'',dateOfBirth:'',busId:'',boardingPointId:'',status:'ACTIVE'};
const designations=['Professor','Associate Professor','Assistant Professor','Lecturer','Head of Department','Principal','Director','Administrative Staff','Technical Staff','Other'];
export default function FacultyManagementPage({role}){
 const base=`/${role}/faculty`;
 const [rows,setRows]=useState([]),[options,setOptions]=useState(null),[year,setYear]=useState(''),[loading,setLoading]=useState(true),[error,setError]=useState('');
 const [search,setSearch]=useState(''),[bus,setBus]=useState(''),[department,setDepartment]=useState(''),[status,setStatus]=useState('');
 const [form,setForm]=useState(empty),[editing,setEditing]=useState(null),[open,setOpen]=useState(false),[saving,setSaving]=useState(false),[revision,setRevision]=useState(0);
 const [points,setPoints]=useState(null),[pointsError,setPointsError]=useState(''),[pointsRevision,setPointsRevision]=useState(0);
 const {addToast}=useToast();
 const selectedYear = year || String(options?.academicYearId ?? '');
 useEffect(() => {
  const controller = new AbortController();
  setLoading(true);
  setError('');
  api.get(`${base}/overview`, {signal: controller.signal, params: {compact: true, academicYearId: year || undefined}})
   .then(({data}) => {
    if (controller.signal.aborted) return;
    setRows(data.records);
    setOptions(data.options);
   })
   .catch(error => {
    if (!controller.signal.aborted) setError(error.response?.data?.message || 'Unable to load faculty transport records');
   })
   .finally(() => {
    if (!controller.signal.aborted) setLoading(false);
   });
  return () => controller.abort();
 }, [base, year, revision]);
 useEffect(() => {
  if (!open || !form.busId || !selectedYear) return;
  const controller = new AbortController();
  api.get(`${base}/boarding-points`, {
   signal: controller.signal, params: { academicYearId: selectedYear, busId: form.busId },
  }).then(({data}) => {
   if (!controller.signal.aborted) setPoints(data);
  }).catch(error => {
   if (!controller.signal.aborted) setPointsError(error.response?.data?.message || 'Unable to load boarding points');
  });
  return () => controller.abort();
 }, [base, open, selectedYear, form.busId, pointsRevision]);

 const filtered=useMemo(()=>{
  const term = search.trim().toLowerCase();
  return rows.filter(row => (!bus || String(row.busId) === bus) &&
    (!department || row.department === department) && (!status || row.status === status) &&
    (!term || Object.values(row).some(value => value != null && String(value).toLowerCase().includes(term))));
 },[rows,bus,department,status,search]);
 const edit=row=>{
  setPoints(null);
  setPointsError('');
  setEditing(row?.id??null);
  setForm(row?Object.fromEntries(Object.keys(empty).map(key=>[key,row[key]??''])):{...empty,busId:options?.buses[0]?.id??''});
  setOpen(true);
 };
 const selectBus = busId => {
  setPoints(null);
  setPointsError('');
  setForm(previous => ({...previous, busId, boardingPointId: ''}));
 };
 const availablePoints = points?.filter(point => point.status === 'ACTIVE' || point.id === Number(form.boardingPointId));
 const save=async(event)=>{event.preventDefault();setSaving(true);try{const body={...form,busId:Number(form.busId),boardingPointId:Number(form.boardingPointId),dateOfBirth:form.dateOfBirth||null};await api[editing?'put':'post'](`${base}${editing?`/${editing}`:''}`,body,{params:{academicYearId:selectedYear}});addToast('Faculty details and bus capacity updated','success');setOpen(false);setRevision(n=>n+1);}catch(e){addToast(e.response?.data?.message||'Unable to save faculty record','error');}finally{setSaving(false);}};
 const input=(key,label,type='text',required=true)=><label className="block text-sm font-medium" key={key}>{label}{required?' *':''}<input className="input-field mt-1" type={type} required={required} maxLength={key.toLowerCase().includes('contact')||key==='phoneNumber'?10:key==='address'?500:255} pattern={key==='phoneNumber'||key==='emergencyContact'?'[0-9]{10}':key==='employeeId'?'[A-Za-z0-9_-]{1,100}':undefined} value={form[key]} onChange={e=>setForm({...form,[key]:e.target.value})}/></label>;
 const columns=[{key:'employeeId',label:'Employee ID'},{key:'name',label:'Faculty Name'},{key:'department',label:'Department'},{key:'designation',label:'Designation'},{key:'email',label:'Email'},{key:'phoneNumber',label:'Phone'},{key:'busNumber',label:'Bus'},{key:'boardingPoint',label:'Boarding Point'},{key:'status',label:'Seat Status'},{key:'createdAt',label:'Registered',render:r=>new Date(r.createdAt).toLocaleDateString('en-IN')},{key:'actions',label:'Actions',render:r=>options?.editable?<button className="text-blue-700 hover:underline" onClick={()=>edit(r)}>Edit / Release seat</button>:<span>Historical record</span>}];
 return <div className="space-y-5"><div className="flex flex-wrap items-center justify-between gap-3"><div><h2 className="text-2xl font-bold">Faculty Transport</h2><p className="text-sm text-gray-500">Each active faculty allocation occupies one bus seat for the selected academic year.</p></div><button className="btn-primary" disabled={loading||!options?.editable||!options?.buses.length} onClick={()=>edit(null)}>{role === 'admin' ? 'Add Faculty' : 'Register Faculty'}</button></div>
 <label className="block text-sm font-medium">Academic Year<select className="input-field mt-1 max-w-xs" value={selectedYear} onChange={e=>{setYear(e.target.value);setBus('');}}>{options?.years.map(y=><option key={y.id} value={y.id}>{y.yearName}{y.active?' (Active)':''}</option>)}</select></label>
 {loading?<LoadingSpinner message="Loading faculty transport…"/>:error?<div className="card" role="alert">{error}<button className="btn-secondary ml-3" onClick={()=>setRevision(n=>n+1)}>Retry</button></div>:<>
 {!options?.editable&&<p className="rounded bg-blue-50 p-3 text-sm">Historical faculty allocations are read-only. Register a new allocation in the active academic year for renewal.</p>}
 {role !== 'admin' && <div className="grid gap-3 md:grid-cols-3">{options?.buses.map(b=><div key={b.id} className="card"><h3 className="font-bold">{b.busNumber}</h3><p>{b.students+b.faculty} filled / {b.capacity} capacity</p><p className="text-sm text-gray-600">{b.students} students + {b.faculty} faculty · {Math.max(0,b.capacity-b.students-b.faculty)} vacant</p></div>)}</div>}
 <div className="card space-y-3"><div className="grid gap-3 md:grid-cols-4"><SearchField aria-label="Search faculty" placeholder="Search by faculty name, ID, department or bus…" value={search} onChange={e=>setSearch(e.target.value)}/><select className="input-field" aria-label="Filter bus" value={bus} onChange={e=>setBus(e.target.value)}><option value="">All assigned buses</option>{options?.buses.map(b=><option key={b.id} value={b.id}>{b.busNumber}</option>)}</select><select className="input-field" aria-label="Filter department" value={department} onChange={e=>setDepartment(e.target.value)}><option value="">All departments</option>{DEPARTMENTS.map(d=><option key={d}>{d}</option>)}</select><select className="input-field" aria-label="Filter faculty status" value={status} onChange={e=>setStatus(e.target.value)}><option value="">All statuses</option><option>ACTIVE</option><option>INACTIVE</option></select></div><p className="text-sm">{filtered.length} of {rows.length} records</p><DataTable columns={columns} data={filtered} searchable={false}/></div></>}
 <Modal isOpen={open} onClose={()=>!saving&&setOpen(false)} title={editing?'Edit Faculty Transport':'Register Faculty Transport'}><form onSubmit={save} className="space-y-4"><div className="grid gap-3 sm:grid-cols-2">{input('employeeId','Employee ID')}{input('name','Full Name')}<label className="text-sm font-medium">Department *<select required className="input-field mt-1" value={form.department} onChange={e=>setForm({...form,department:e.target.value})}><option value="">Select department</option>{DEPARTMENTS.map(d=><option key={d}>{d}</option>)}</select></label><label className="text-sm font-medium">Designation *<select required className="input-field mt-1" value={designations.includes(form.designation)?form.designation:form.designation?'Other':''} onChange={e=>setForm({...form,designation:e.target.value})}><option value="">Select designation</option>{designations.map(d=><option key={d}>{d}</option>)}</select></label>{(form.designation==='Other'||(form.designation&&!designations.includes(form.designation)))&&input('designation','Specify Designation')}{input('email','Email','email')}{input('phoneNumber','Phone Number','tel')}{input('address','Address')}{input('emergencyContact','Emergency Phone','tel',false)}{input('dateOfBirth','Date of Birth','date',false)}<label className="text-sm font-medium">Gender<select className="input-field mt-1" value={form.gender} onChange={e=>setForm({...form,gender:e.target.value})}><option value="">Select gender</option>{['MALE','FEMALE','OTHER'].map(g=><option key={g}>{g}</option>)}</select></label>
 <label className="text-sm font-medium">Bus *<select required disabled={!!editing} className="input-field mt-1" value={form.busId} onChange={e=>selectBus(e.target.value)}><option value="">Select bus</option>{options?.buses.map(b=><option key={b.id} value={b.id}>{b.busNumber}</option>)}</select></label>
 <div>
  <label className="text-sm font-medium">Boarding Point *
   <select required disabled={!availablePoints?.length} className="input-field mt-1" value={form.boardingPointId} onChange={e=>setForm({...form,boardingPointId:e.target.value})}>
    <option value="">{!form.busId ? 'Select a bus first' : pointsError ? 'Could not load boarding points' : !availablePoints ? 'Loading boarding points…' : availablePoints.length ? 'Select boarding point' : 'No active boarding points'}</option>
    {availablePoints?.map(point => <option key={point.id} value={point.id}>{point.stationName}</option>)}
   </select>
  </label>
  {pointsError && <div className="mt-1 text-sm text-red-700" role="alert">{pointsError} <button type="button" className="text-blue-700 underline" onClick={() => {setPointsError('');setPointsRevision(value => value+1);}}>Retry</button></div>}
 </div>
 <label className="text-sm font-medium">Seat Status *<select className="input-field mt-1" value={form.status} onChange={e=>setForm({...form,status:e.target.value})}><option value="ACTIVE">Active — occupies one seat</option><option value="INACTIVE">Inactive — releases seat</option></select></label></div><div className="flex justify-end gap-3"><button type="button" disabled={saving} className="btn-secondary" onClick={()=>setOpen(false)}>Cancel</button><button disabled={saving || !availablePoints?.length} className="btn-primary">{saving?'Saving...':'Save Faculty'}</button></div></form></Modal>
 </div>;
}
