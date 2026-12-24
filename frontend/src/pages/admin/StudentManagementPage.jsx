import StudyFilters from '../../components/common/StudyFilters';
import SearchField from '../../components/common/SearchField';
import React, { useEffect, useState, useRef, useCallback } from 'react';
import { Edit2, Eye, Plus, Trash2 } from 'lucide-react';
import api from '../../utils/axios';
import DataTable from '../../components/common/DataTable';
import StatusBadge from '../../components/common/StatusBadge';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import StudentFormModal, { emptyStudentForm, studentFormFromProfile } from '../../components/students/StudentFormModal';
import StudentDetailModal from '../../components/students/StudentDetailModal';
import { useToast } from '../../components/common/Toast';

export default function StudentManagementPage() {
  const [students, setStudents] = useState([]);
  const [loading, setLoading] = useState(true);
  const [total, setTotal] = useState(0);
  const [nextOffset, setNextOffset] = useState(null);
  const [loadingMore, setLoadingMore] = useState(false);
  const [search, setSearch] = useState('');
  const [studyYear, setStudyYear] = useState('');
  const [branch, setBranch] = useState('');
  const [academicYears, setAcademicYears] = useState([]);
  const [academicYearId, setAcademicYearId] = useState('');
  const [yearsLoaded, setYearsLoaded] = useState(false);
  const [modal, setModal] = useState(false);
  const [editing, setEditing] = useState(null);
  const [viewingStudent, setViewingStudent] = useState(null);
  const [studentAction, setStudentAction] = useState(null);
  const { addToast } = useToast();

  // Debounced search: 300ms after last keystroke before hitting the server
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const debounceTimer = useRef(null);
  useEffect(() => () => clearTimeout(debounceTimer.current), []);
  const requestVersion = useRef(0);

  useEffect(() => {
    let active = true;
    api.get('/admin/academic-years').then((r) => {
      if (!active) return;
      const years = r.data || [];
      setAcademicYears(years);
      const activeYear = years.find((year) => year.active);
      setAcademicYearId(String(activeYear?.id || (years[0]?.id ?? '')));
      setYearsLoaded(true);
    }).catch(() => {
      if (!active) return;
      addToast('Failed to load academic years', 'error');
      setYearsLoaded(true);
    });
    return () => { active = false; };
  }, [addToast]);

  const handleSearchChange = (e) => {
    const v = e.target.value;
    setSearch(v);
    clearTimeout(debounceTimer.current);
    debounceTimer.current = setTimeout(() => setDebouncedSearch(v), 300);
  };

  const load = useCallback(async (signal, offset = 0) => {
    const version = ++requestVersion.current;
    setLoading(offset === 0);
    setLoadingMore(offset > 0);
    try {
      const r = await api.get('/admin/students', {
        signal,
        params: {
          offset,
          search: debouncedSearch.trim() || undefined,
          branch: branch || undefined,
          studyYear: studyYear || undefined,
          academicYearId: academicYearId || undefined
        }
      });
      if (signal?.aborted || version !== requestVersion.current) return;
      const dataList = Array.isArray(r.data) ? r.data : (r.data?.content || []);
      setStudents(previous => offset === 0 ? dataList : [...previous, ...dataList]);
      setTotal(r.data?.totalElements ?? offset + dataList.length);
      setNextOffset(Number(r.headers['x-next-offset']) || null);
      setLoading(false);
    } catch (e) {
      if (signal?.aborted || version !== requestVersion.current || e.code === 'ERR_CANCELED') {
        return;
      }
      if (offset === 0) {
        setStudents([]);
        setTotal(0);
        setNextOffset(null);
      }
      addToast(e.response?.data?.message || 'Failed to load students', 'error');
      if (version === requestVersion.current) setLoading(false);
    } finally {
      if (version === requestVersion.current) setLoadingMore(false);
    }
  }, [debouncedSearch, branch, studyYear, academicYearId, addToast]);

  useEffect(() => {
    if (!yearsLoaded) return;
    const controller = new AbortController();
    load(controller.signal);
    return () => controller.abort();
  }, [yearsLoaded, load]);

  const open = (s) => {
    setEditing(s || null);
    setModal(true);
  };

  const save = async (form, photo) => {
    try {
      const data = new FormData();
      const payload = { ...form, year: Number(form.year), semester: Number(form.semester) };
      if (editing) delete payload.password;
      data.append('student', new Blob([JSON.stringify(payload)], { type: 'application/json' }));
      if (photo) data.append('photo', photo);
      if (editing) await api.put(`/admin/students/${editing.id}`, data);
      else await api.post('/admin/students', data);
      addToast(`Student ${editing ? 'updated' : 'created'} successfully`, 'success');
      setModal(false);
      setEditing(null);
      load(new AbortController().signal);
    } catch (e) {
      addToast(e.response?.data?.message || 'Failed to save student', 'error');
      throw e;
    }
  };

  const changeStatus = async (s, status, confirmation) => {
    try {
      await api.put(`/admin/students/${s.id}/status`, { status, confirmation });
      addToast(`Student ${status.toLowerCase()}`, 'success');
      setStudentAction(null);
      load(new AbortController().signal);
    } catch (e) {
      if (status === 'INACTIVE') throw e;
      addToast(e.response?.data?.message || 'Status update failed', 'error');
    }
  };

  const archive = async (s, confirmation) => {
    await api.delete(`/admin/students/${s.id}`, { data: { confirmation } });
    addToast('Student archived. Historical records are retained.', 'success');
    setStudentAction(null);
    load(new AbortController().signal);
  };

  const columns = [
    { key: 'rollNumber', label: 'Roll Number', render: (r) => <span className="font-bold text-blue-900">{r.rollNumber}</span> },
    { key: 'name', label: 'Student Name' },
    { key: 'academic', label: 'Branch / Year / Sem', render: (r) => `${r.branch || '—'} / ${r.year || '—'} / ${r.semester || '—'}` },
    {
      key: 'contact',
      label: 'Phone / Email',
      render: (r) => (
        <div>
          <div>{r.phoneNumber || '—'}</div>
          <div className="text-xs text-gray-500">{r.email || '—'}</div>
        </div>
      )
    },
    { key: 'status', label: 'Status', render: (r) => <StatusBadge status={r.status || 'ACTIVE'} /> },
    {
      key: 'actions',
      label: 'Actions',
      render: (r) => (
        <div className="flex items-center gap-2">
          <button
            type="button"
            title="View student profile & transport records"
            className="p-1.5 text-blue-700 hover:text-blue-900 transition-colors"
            onClick={() => setViewingStudent(r)}
          >
            <Eye size={16} />
          </button>
          <button
            type="button"
            title="Edit student"
            className="p-1.5 text-indigo-700 hover:text-indigo-900 transition-colors"
            onClick={() => open(r)}
          >
            <Edit2 size={16} />
          </button>
          {r.status !== 'ARCHIVED' && <button
            type="button"
            className={r.status === 'ACTIVE' ? 'text-xs text-amber-700 font-medium' : 'text-xs text-green-700 font-medium'}
            onClick={() => r.status === 'ACTIVE'
              ? setStudentAction({ student: r, action: 'Deactivate' })
              : changeStatus(r, 'ACTIVE')}
          >
            {r.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
          </button>}
          {r.status !== 'ARCHIVED' && <button
            type="button"
            title="Archive student"
            className="p-1.5 text-red-600 hover:text-red-800 transition-colors"
            onClick={() => setStudentAction({ student: r, action: 'Archive' })}
          >
            <Trash2 size={16} />
          </button>}
        </div>
      )
    }
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-2xl font-bold text-gray-800">Student Directory</h2>
          <p className="text-sm text-gray-500">{total} student academic record(s) displayed for the selected year</p>
        </div>
        <button onClick={() => open(null)} className="btn-primary flex items-center gap-2">
          <Plus size={18} /> Register Student
        </button>
      </div>

      <div className="card space-y-4">
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <SearchField value={search} onChange={handleSearchChange} placeholder="Search by roll number, name, email or phone…" />
          <StudyFilters branch={branch} setBranch={setBranch} studyYear={studyYear} setStudyYear={setStudyYear} />
          <select className="input-field" aria-label="Filter by academic year" value={academicYearId} onChange={(e) => setAcademicYearId(e.target.value)}>
            <option value="">All academic years</option>
            {academicYears.map((year) => <option key={year.id} value={year.id}>{year.yearName}{year.active ? ' (Active)' : ''}</option>)}
          </select>
        </div>

        <DataTable columns={columns} data={students} loading={loading} searchable={false}
          scrollKey={JSON.stringify([debouncedSearch, branch, studyYear, academicYearId])}
          loadMore={nextOffset ? () => load(undefined, nextOffset) : undefined} loadingMore={loadingMore} />
      </div>

      {studentAction && (
        <ConfirmDialog isOpen title={`${studentAction.action} Student`} confirmText={studentAction.action}
          pendingText={studentAction.action === 'Archive' ? 'Archiving student…' : 'Deactivating student…'}
          message={`${studentAction.action} ${studentAction.student.name || studentAction.student.rollNumber}? This disables sign-in and closes active transport access. Academic and payment history will be retained.`}
          confirmationPhrase={studentAction.student.rollNumber ? `${studentAction.action} ${studentAction.student.rollNumber}` : ''}
          onCancel={() => setStudentAction(null)}
          onConfirm={phrase => studentAction.action === 'Archive'
            ? archive(studentAction.student, phrase)
            : changeStatus(studentAction.student, 'INACTIVE', phrase)} />
      )}

      <StudentFormModal
        isOpen={modal}
        onClose={() => setModal(false)}
        title={editing ? 'Edit Student' : 'Register Student'}
        initial={editing ? studentFormFromProfile(editing) : emptyStudentForm}
        mode={editing ? 'adminEdit' : 'create'}
        onSubmit={save}
      />

      <StudentDetailModal
        isOpen={Boolean(viewingStudent)}
        onClose={() => setViewingStudent(null)}
        studentId={viewingStudent?.id}
        initialStudent={viewingStudent}
      />
    </div>
  );
}
