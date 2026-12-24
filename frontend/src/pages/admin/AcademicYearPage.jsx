import React, { useState, useEffect } from 'react';
import { Plus, CheckCircle } from 'lucide-react';
import api from '../../utils/axios';
import DataTable from '../../components/common/DataTable';
import Modal from '../../components/common/Modal';
import PendingButton from '../../components/common/PendingButton';
import usePendingAction from '../../hooks/usePendingAction';
import StatusBadge from '../../components/common/StatusBadge';
import { useToast } from '../../components/common/Toast';

const AcademicYearPage = () => {
  const [years, setYears] = useState([]);
  const [loading, setLoading] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const { pending: activating, run: activateYear } = usePendingAction();
  const [form, setForm] = useState({
    yearName: '',
    startDate: '',
    endDate: ''
  });

  const { addToast } = useToast();

  useEffect(() => {
    fetchYears();
  }, []);

  const fetchYears = async () => {
    setLoading(true);
    try {
      const res = await api.get('/admin/academic-years');
      setYears(res.data);
    } catch (err) {
      addToast('Failed to load academic years', 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleCreate = (e) => {
    e.preventDefault();
    return activateYear(async () => {
      if (!window.confirm('Activate this new academic year? Current allocations and passes will be archived. Every student must submit a new or renewal bus application.')) return;
      try {
        await api.post('/admin/academic-years', form);
        addToast('Academic year activated. Students must submit new or renewal applications.', 'success');
        setModalOpen(false);
        fetchYears();
      } catch (err) {
        addToast(err.response?.data?.message || 'Failed to create academic year', 'error');
      }
    });
  };

  const columns = [
    { key: 'yearName', label: 'Academic Year', render: (row) => <span className="font-bold text-blue-900">{row.yearName}</span> },
    { key: 'startDate', label: 'Start Date', render: (row) => row.startDate || '—' },
    { key: 'endDate', label: 'End Date', render: (row) => row.endDate || '—' },
    {
      key: 'active',
      label: 'Status',
      render: (row) => (
        row.active ? (
          <span className="inline-flex items-center gap-1 text-xs font-semibold bg-green-100 text-green-800 px-2.5 py-0.5 rounded-full">
            <CheckCircle size={12} /> Active Term
          </span>
        ) : (
          <span className="text-xs font-medium bg-gray-100 text-gray-600 px-2.5 py-0.5 rounded-full">
            Archived
          </span>
        )
      )
    }
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:justify-between sm:items-center gap-3">
        <div>
          <h2 className="text-2xl font-bold text-gray-800">Academic Years</h2>
          <p className="text-gray-500 text-sm">Configure institutional academic sessions and transit cycles</p>
        </div>
        <button onClick={() => setModalOpen(true)} className="btn-primary flex items-center gap-2">
          <Plus size={18} /> New Academic Year
        </button>
      </div>

      <div className="card">
        <DataTable columns={columns} data={years} loading={loading} searchable searchPlaceholder="Search by academic year…" />
      </div>

      <Modal isOpen={modalOpen} onClose={activating ? undefined : () => setModalOpen(false)} title="Create New Academic Year">
        <form onSubmit={handleCreate} className="space-y-4">
          <fieldset disabled={activating} className="min-w-0 space-y-4">
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Session / Year Name *</label>
              <input
                type="text"
                required
                placeholder="e.g. 2025-26"
                className="input-field"
                value={form.yearName}
                onChange={(e) => setForm({ ...form, yearName: e.target.value })}
              />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Start Date</label>
                <input
                  type="date"
                  className="input-field"
                  value={form.startDate}
                  onChange={(e) => setForm({ ...form, startDate: e.target.value })}
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">End Date</label>
                <input
                  type="date"
                  className="input-field"
                  value={form.endDate}
                  onChange={(e) => setForm({ ...form, endDate: e.target.value })}
                />
              </div>
            </div>

            <p className="text-xs text-amber-800 bg-amber-50 p-3 rounded border border-amber-200">
              Activating a new year archives the previous year&apos;s active allocations and passes. Student accounts remain, but every student must be registered for the new academic year and submit a new or renewal bus application.
            </p>
          </fieldset>

          <div className="flex justify-end gap-3 mt-6">
            <button type="button" disabled={activating} onClick={() => setModalOpen(false)} className="btn-secondary">Cancel</button>
            <PendingButton type="submit" pending={activating} pendingText="Activating academic year…">Create &amp; Activate</PendingButton>
          </div>
        </form>
      </Modal>
    </div>
  );
};

export default AcademicYearPage;
