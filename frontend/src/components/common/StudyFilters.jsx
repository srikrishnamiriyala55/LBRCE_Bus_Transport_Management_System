import { DEPARTMENTS } from '../../utils/academicOptions';

export default function StudyFilters({ branch, setBranch, studyYear, setStudyYear }) {
  return (
    <>
      <select className="input-field" aria-label="Filter by department" value={branch} onChange={e => setBranch(e.target.value)}>
        <option value="">All departments</option>
        {DEPARTMENTS.map(department => <option key={department}>{department}</option>)}
      </select>
      <select className="input-field" aria-label="Filter by study year" value={studyYear} onChange={e => setStudyYear(e.target.value)}>
        <option value="">All study years</option>
        {[1, 2, 3, 4].map(year => <option key={year} value={year}>Year {year}</option>)}
      </select>
    </>
  );
}
