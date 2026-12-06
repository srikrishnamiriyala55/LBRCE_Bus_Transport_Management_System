import { useEffect, useState } from 'react';
import api from '../../utils/axios';
import DataTable from '../../components/common/DataTable';

const columns = [
  { key: 'busNumber', label: 'Bus Number' },
  { key: 'totalSeats', label: 'Total Capacity' },
  { key: 'studentCount', label: 'Students' },
  { key: 'facultyCount', label: 'Faculty' },
  { key: 'availableSeats', label: 'Vacancy', render: bus => bus.status === 'ACTIVE' ? bus.availableSeats : '—' },
  { key: 'status', label: 'Bus Status' },
];

export default function BusCapacityPage() {
  const [buses, setBuses] = useState([]);
  const [years, setYears] = useState([]);
  const [yearId, setYearId] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    api.get('/admin/academic-years', { signal: controller.signal })
      .then(({ data }) => setYears(data))
      .catch(() => { if (!controller.signal.aborted) setYears([]); });
    return () => controller.abort();
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError('');
    api.get('/admin/buses', { params: { academicYearId: yearId || undefined }, signal: controller.signal })
      .then(({ data }) => { if (!controller.signal.aborted) setBuses(data); })
      .catch(() => { if (!controller.signal.aborted) setError('Unable to load bus capacity.'); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [revision, yearId]);

  const activeYearName = years.find(year => year.active)?.yearName;
  const totals = buses.reduce((sum, bus) => {
    if (bus.status === 'ACTIVE') {
      sum.capacity += bus.totalSeats ?? 0;
      sum.vacancy += bus.availableSeats ?? 0;
    }
    sum.students += bus.studentCount ?? 0;
    sum.faculty += bus.facultyCount ?? 0;
    return sum;
  }, { capacity: 0, students: 0, faculty: 0, vacancy: 0 });

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-2xl font-bold">Bus Capacity</h2>
          <p className="text-sm text-gray-600">Allocations use the selected academic year. Capacity and vacancy use the current fleet and seat limits.</p>
        </div>
        <button type="button" disabled={loading} className="btn-secondary" onClick={() => setRevision(value => value + 1)}>Refresh</button>
      </div>
      <label className="block max-w-xs text-sm font-medium">
        Academic Year
        <select className="input-field mt-1" value={yearId} onChange={event => setYearId(event.target.value)}>
          <option value="">{activeYearName || 'Active academic year'}{activeYearName && ' (Active)'}</option>
          {years.filter(year => !year.active).map(year => <option key={year.id} value={year.id}>{year.yearName}</option>)}
        </select>
      </label>
      {!loading && !error && (
        <dl className="grid grid-cols-2 gap-3 lg:grid-cols-4">
          {Object.entries({ 'Total Capacity': totals.capacity, 'Total Students': totals.students, 'Total Faculty': totals.faculty, 'Total Vacancy': totals.vacancy }).map(([label, count]) => (
            <div className="card" key={label}><dt className="text-sm text-gray-600">{label}</dt><dd className="mt-1 text-2xl font-bold">{count}</dd></div>
          ))}
        </dl>
      )}
      <div className="card">
        {error ? <p role="alert">{error}</p> : (
          <DataTable columns={columns} data={buses} loading={loading} searchable searchPlaceholder="Search by bus number or status…" />
        )}
      </div>
    </section>
  );
}
