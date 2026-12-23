import { Children, useEffect, useState } from 'react';
import api from '../../utils/axios';
import LoadingSpinner from '../../components/common/LoadingSpinner';
import { useToast } from '../../components/common/Toast';
import { useAuth } from '../../contexts/AuthContext';
import PaymentReceiptButton from '../../components/payments/PaymentReceiptButton';

export default function StudentHistoryPage() {
  const [history, setHistory] = useState([]);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [historyError, setHistoryError] = useState(false);
  const [selectedYearId, setSelectedYearId] = useState('');
  const { addToast } = useToast();
  const { user } = useAuth();

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    api.get('/student/history', { signal })
      .then(({ data }) => {
        if (signal.aborted) return;
        const years = data || [];
        setHistory(years);
        setSelectedYearId(String((years.find(year => year.active) || years[0])?.academicYearId || ''));
      })
      .catch(() => { if (!signal.aborted) setHistoryError(true); })
      .finally(() => { if (!signal.aborted) setHistoryLoading(false); });
    return () => controller.abort();
  }, []);

  const selectedHistory = history.find(year => String(year.academicYearId) === selectedYearId);

  const downloadHistoricalPass = async pass => {
    try {
      const { data } = await api.get(`/student/passes/${pass.id}/download`, { responseType: 'blob' });
      const url = URL.createObjectURL(data);
      const link = document.createElement('a');
      link.href = url;
      link.download = `bus-pass-${pass.academicYear || selectedHistory?.academicYear || 'history'}-${pass.rollNumber || user?.rollNumber || 'student'}.pdf`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      addToast(error.response?.data?.message || 'Unable to download historical pass', 'error');
    }
  };

  return (
    <section className="card mx-auto max-w-5xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <h2 className="text-xl font-bold text-gray-800">My Academic & Transportation History</h2>
        <label className="block text-sm font-medium text-gray-700 sm:min-w-56">
          Academic Year
          <select className="input-field mt-1" disabled={!history.length} value={selectedYearId}
            onChange={event => setSelectedYearId(event.target.value)}>
            {history.map(year => (
              <option key={year.academicYearId} value={year.academicYearId}>
                {year.academicYear}{year.active ? ' (Active)' : ''}
              </option>
            ))}
          </select>
        </label>
      </div>
      {historyLoading ? <LoadingSpinner message="Loading history…" /> : historyError ? <p role="alert">Unable to load transportation history.</p> : !selectedHistory ? <p className="rounded-lg bg-gray-50 p-6 text-center text-gray-500">No historical records are available.</p> : <>
        <div className="grid gap-3 sm:grid-cols-3">
          <HistoryValue label="Department" value={selectedHistory.branch} />
          <HistoryValue label="Study Year" value={selectedHistory.year} />
          <HistoryValue label="Semester" value={selectedHistory.semester} />
        </div>
        <HistorySection title="Bus Applications" empty="No bus application in this academic year">
          {selectedHistory.applications?.map(item=><HistoryRow key={item.id} title={`${item.busNumber || 'Bus'} · ${item.boardingPointName || 'No boarding point'}`} details={`${item.startingPoint || '—'} → ${item.endingPoint || '—'}`} status={item.status}/>) }
        </HistorySection>
        <HistorySection title="Bus Allocations" empty="No bus was allocated in this academic year">
          {selectedHistory.allocations?.map(item=><HistoryRow key={item.id} title={`${item.busNumber || 'Bus'} · ${item.boardingPoint || '—'}`} details={`${item.startingPoint || '—'} → ${item.endingPoint || '—'} · In-charge: ${item.inchargeName || '—'}`} status={item.status}/>) }
        </HistorySection>
        <HistorySection title="Fee Details" empty="No transportation fee was generated">
          {selectedHistory.fees?.map(item=><HistoryRow key={item.id} title={`Total ₹${item.totalAmount || 0} · Paid ₹${item.paidAmount || 0}`} details={`Pending fee: ₹${item.remainingAmount || 0}`} status={item.status}/>) }
        </HistorySection>
        <HistorySection title="Payment Transactions" empty="No payment transactions in this academic year">
          {selectedHistory.payments?.map(item=><HistoryRow key={item.id} title={`₹${item.amount || 0} · ${item.orderId || 'Reference unavailable'}`} details={item.paidAt || item.createdAt || '—'} status={item.status} action={<PaymentReceiptButton payment={item} />}/>) }
        </HistorySection>
        <HistorySection title="Bus Passes" empty="No bus pass was generated">
          {selectedHistory.passes?.map(item=><HistoryRow key={item.id} title={item.passNumber} details={`${item.busNumber || '—'} · ${item.boardingPoint || '—'} · Valid until ${item.validUntil || '—'}`} status={item.status} action={<button type="button" className="text-xs font-semibold text-blue-700 underline" onClick={()=>downloadHistoricalPass(item)}>Download</button>}/>) }
        </HistorySection>
        <HistorySection title="Bus Transfers" empty="No transfer requests in this academic year">
          {selectedHistory.transfers?.map(item=><HistoryRow key={item.id} title={`${item.currentBusNumber || '—'} → ${item.requestedBusNumber || '—'}`} details={item.reason || 'No reason recorded'} status={item.status}/>) }
        </HistorySection>
      </>}
    </section>
  );
}

function HistoryValue({ label, value }) {
  return (
    <div className="rounded-lg border bg-gray-50 p-3">
      <p className="text-xs uppercase tracking-wide text-gray-500">{label}</p>
      <p className="mt-1 font-semibold text-gray-900">{value ?? '—'}</p>
    </div>
  );
}

function HistorySection({ title, empty, children }) {
  const items = Children.toArray(children);
  return (
    <section>
      <h3 className="mb-2 font-bold text-gray-800">{title}</h3>
      {items.length
        ? <div className="divide-y rounded-lg border">{items}</div>
        : <p className="rounded-lg bg-gray-50 p-3 text-sm text-gray-500">{empty}</p>}
    </section>
  );
}

function HistoryRow({ title, details, status, action }) {
  return (
    <div className="flex flex-col gap-1 p-3 sm:flex-row sm:items-center sm:justify-between">
      <div>
        <p className="font-medium text-gray-900">{title || '—'}</p>
        <p className="text-sm text-gray-500">{details || '—'}</p>
      </div>
      <div className="flex items-center gap-3">
        <span className="w-fit rounded-full bg-blue-50 px-2.5 py-1 text-xs font-semibold text-blue-800">{status || '—'}</span>
        {action}
      </div>
    </div>
  );
}
