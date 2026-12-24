import SearchField from '../../components/common/SearchField';
import React, { useState, useEffect, useMemo } from 'react';
import { Plus, Edit2, Trash2 } from 'lucide-react';
import api from '../../utils/axios';
import DataTable from '../../components/common/DataTable';
import Modal from '../../components/common/Modal';
import ConfirmDialog from '../../components/common/ConfirmDialog';
import PendingButton from '../../components/common/PendingButton';
import usePendingAction from '../../hooks/usePendingAction';
import StatusBadge from '../../components/common/StatusBadge';
import { useToast } from '../../components/common/Toast';
import collegeTransport from '../../data/collegeTransportCatalog.json';

const BusManagementPage = () => {
  const [buses, setBuses] = useState([]);
  const [searchText, setSearchText] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [busFilter, setBusFilter] = useState('');
  const [pointFilter, setPointFilter] = useState('');
  const [routeBus, setRouteBus] = useState(null);
  const [incharges, setIncharges] = useState([]);
  const [boardingPoints, setBoardingPoints] = useState([]);
  const [loading, setLoading] = useState(true);

  // Add/Edit Bus Modal
  const [busModalOpen, setBusModalOpen] = useState(false);
  const [editingBus, setEditingBus] = useState(null);
  const { pending: savingBus, run: saveBus } = usePendingAction();
  const { pending: assigning, run: saveAssignment } = usePendingAction();
  const [unassigningBus, setUnassigningBus] = useState(null);
  const [startingPointSelection, setStartingPointSelection] = useState('');
  const [busForm, setBusForm] = useState({
    busNumber: '',
    totalSeats: 50,
    startingPoint: '',
    endingPoint: ''
  });

  // Deactivate Confirm
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [busToDelete, setBusToDelete] = useState(null);
  const [assignmentBus, setAssignmentBus] = useState(null);
  const [selectedInchargeId, setSelectedInchargeId] = useState('');

  const { addToast } = useToast();

  useEffect(() => {
    fetchBuses();
    api.get('/admin/incharges').then(r => setIncharges(r.data)).catch(() => {});
    api.get('/admin/boarding-points').then(r => setBoardingPoints(r.data)).catch(() => {
      addToast('Failed to load existing boarding points', 'error');
    });
  }, []);

  const stopsByBus = useMemo(() => {
    const groups = new Map();
    for (const point of boardingPoints) {
      if (!groups.has(point.busId)) groups.set(point.busId, []);
      groups.get(point.busId).push(point);
    }
    for (const stops of groups.values()) {
      stops.sort((a, b) => (a.orderIndex ?? 0) - (b.orderIndex ?? 0) || a.id - b.id);
    }
    return groups;
  }, [boardingPoints]);

  const filteredBuses = useMemo(() => {
    const term = searchText.trim().toLowerCase();
    return buses.filter((bus) => {
      const matchesSearch = !term ||
        (bus.busNumber || '').toLowerCase().includes(term) ||
        (bus.startingPoint || '').toLowerCase().includes(term) ||
        (bus.endingPoint || '').toLowerCase().includes(term) ||
        (bus.inchargeName || '').toLowerCase().includes(term) ||
        stopsByBus.get(bus.id)?.some(point => (point.stationName || '').toLowerCase().includes(term));
      const matchesStatus = !statusFilter || bus.status === statusFilter;
      return matchesSearch && matchesStatus && (!busFilter || String(bus.id) === busFilter) &&
        (!pointFilter || stopsByBus.get(bus.id)?.some(point => point.stationName === pointFilter));
    });
  }, [buses, stopsByBus, searchText, statusFilter, busFilter, pointFilter]);

  const routeStops = (busId) => stopsByBus.get(busId) || [];
  const selectedRoute = useMemo(() => collegeTransport.routes.find(route => route.code === routeBus?.busNumber), [routeBus]);
  const publishedTimes = useMemo(() => new Map(selectedRoute?.stops.map(stop => [stop.name, stop.time])), [selectedRoute]);
  const stationNames = useMemo(() => [...new Set(boardingPoints.map(point => point.stationName).filter(Boolean))].sort(), [boardingPoints]);

  const existingStartingPoints = useMemo(() => Array.from(
    new Map(
      boardingPoints
        .filter((point) => point.status === 'ACTIVE' && point.stationName?.trim())
        .map((point) => [point.stationName.trim().toLowerCase(), point.stationName.trim()])
    ).values()
  ).sort((left, right) => left.localeCompare(right)), [boardingPoints]);

  const fetchBuses = async () => {
    setLoading(true);
    try {
      const res = await api.get('/admin/buses');
      setBuses(res.data);
    } catch (err) {
      addToast('Failed to load buses', 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleOpenBusModal = (bus = null) => {
    if (bus) {
      const matchingPoint = existingStartingPoints.find(
        (point) => point.toLowerCase() === (bus.startingPoint || '').trim().toLowerCase()
      );
      setEditingBus(bus);
      setStartingPointSelection(matchingPoint || (bus.startingPoint ? 'NEW' : ''));
      setBusForm({
        busNumber: bus.busNumber,
        totalSeats: bus.totalSeats || 50,
        startingPoint: bus.startingPoint || '',
        endingPoint: bus.endingPoint || ''
      });
    } else {
      setEditingBus(null);
      setStartingPointSelection('');
      setBusForm({
        busNumber: '',
        totalSeats: 50,
        startingPoint: '',
        endingPoint: 'LBRCE Campus'
      });
    }
    setBusModalOpen(true);
  };

  const handleSaveBus = (e) => {
    e.preventDefault();
    if (!busForm.startingPoint.trim()) {
      addToast('Select or enter a starting point', 'error');
      return;
    }
    return saveBus(async () => {
      try {
        const request = {
          ...busForm,
          startingPoint: busForm.startingPoint.trim(),
          endingPoint: busForm.endingPoint.trim()
        };
        if (editingBus) {
          await api.put(`/admin/buses/${editingBus.id}`, request);
          addToast('Bus updated successfully', 'success');
        } else {
          await api.post('/admin/buses', request);
          addToast('Bus created successfully', 'success');
        }
        setBusModalOpen(false);
        fetchBuses();
      } catch (err) {
        addToast(err.response?.data?.message || 'Failed to save bus', 'error');
      }
    });
  };

  const handleDeleteBus = async () => {
    try {
      await api.delete(`/admin/buses/${busToDelete.id}`);
      addToast('Bus deactivated', 'success');
      setConfirmOpen(false);
      fetchBuses();
    } catch (err) {
      addToast(err.response?.data?.message || 'Failed to deactivate bus', 'error');
    }
  };

  const assignmentsByIncharge = useMemo(() => {
    const counts = new Map();
    for (const bus of buses) counts.set(bus.inchargeId, (counts.get(bus.inchargeId) || 0) + 1);
    return counts;
  }, [buses]);

  const openAssignment = (bus) => {
    setAssignmentBus(bus);
    setSelectedInchargeId(bus.inchargeId ? String(bus.inchargeId) : '');
  };

  const assignIncharge = (event) => {
    event.preventDefault();
    if (!assignmentBus || !selectedInchargeId) return;
    return saveAssignment(async () => {
      try {
        await api.put(`/admin/buses/${assignmentBus.id}/incharge`, { inchargeId: Number(selectedInchargeId) });
        addToast('In-Charge assigned', 'success');
        setAssignmentBus(null);
        fetchBuses();
      } catch (err) {
        addToast(err.response?.data?.message || 'Assignment failed', 'error');
      }
    });
  };

  const unassignIncharge = async () => {
    await api.delete(`/admin/buses/${unassigningBus.id}/incharge`);
    addToast('In-Charge unassigned', 'success');
    setUnassigningBus(null);
    fetchBuses();
  };

  const columns = [
    { key: 'busNumber', label: 'Bus Number', render: (row) => <span className="font-bold text-blue-900">{row.busNumber}</span> },
    { key: 'startingPoint', label: 'Starting Point', render: (row) => row.startingPoint || 'N/A' },
    { key: 'endingPoint', label: 'Ending Point', render: (row) => row.endingPoint || 'N/A' },
    { key: 'route', label: 'Route / Boarding Points', render: row => (
      <button className="max-w-sm whitespace-normal text-left text-blue-700 hover:underline" onClick={() => setRouteBus(row)}>
        {routeStops(row.id).filter(point => point.status === 'ACTIVE').map(point => point.stationName).join(' → ') || 'View route'}
      </button>
    ) },
    { key: 'capacity', label: 'Occupied / Capacity', render: (row) => <div>{row.occupiedSeats || 0} / {row.totalSeats || 0} seats<p className="text-xs text-gray-500">{row.studentCount || 0} students + {row.facultyCount || 0} faculty</p></div> },
    { key: 'inchargeName', label: 'In-Charge', render: row => row.inchargeName || 'Unassigned' },
    { key: 'status', label: 'Status', render: (row) => <StatusBadge status={row.status} /> },
    {
      key: 'actions',
      label: 'Actions',
      render: (row) => (
        <div className="flex items-center gap-2">
          <button onClick={() => handleOpenBusModal(row)} className="p-1.5 text-gray-700 hover:bg-gray-100 rounded" title="Edit Bus">
            <Edit2 size={16} />
          </button>
          <button onClick={() => openAssignment(row)} className="text-xs text-blue-700 hover:underline">{row.inchargeName ? 'Change' : 'Assign'}</button>
          {row.inchargeName && <button type="button" onClick={() => setUnassigningBus(row)} className="text-xs text-red-600 hover:underline">Unassign</button>}
          <button onClick={() => { setBusToDelete(row); setConfirmOpen(true); }} className="p-1.5 text-red-600 hover:bg-red-50 rounded" title="Deactivate Bus">
            <Trash2 size={16} />
          </button>
        </div>
      )
    }
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:justify-between sm:items-center gap-3">
        <div>
          <h2 className="text-2xl font-bold text-gray-800">Bus Fleet Management</h2>
          <p className="text-gray-500 text-sm">Manage college buses, ordered boarding points and fares.</p>
          <a className="text-sm text-blue-700 hover:underline" href={collegeTransport.source} target="_blank" rel="noopener noreferrer">College published routes &amp; fares</a>
        </div>
        <button onClick={() => handleOpenBusModal()} className="btn-primary flex items-center gap-2">
          <Plus size={18} /> Add New Bus
        </button>
      </div>

      <div className="card">
        <div className="mb-4 grid grid-cols-1 gap-3 sm:grid-cols-3">
          <SearchField className="sm:col-span-2" placeholder="Search bus number, route or in-charge..."
              value={searchText}
              onChange={(e) => setSearchText(e.target.value)}
              aria-label="Search buses"
            />
          <select
            className="input-field"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            aria-label="Filter by status"
          >
            <option value="">All Statuses</option>
            <option value="ACTIVE">Active</option>
            <option value="INACTIVE">Inactive</option>
          </select>
        </div>
        {!loading && <p className="mb-2 text-xs text-gray-500">{filteredBuses.length} bus(es) found{searchText || statusFilter ? ' matching filters' : ''}</p>}
        <div className="mb-4 grid gap-3 sm:grid-cols-3">
          <select className="input-field" aria-label="Filter by bus" value={busFilter} onChange={e => setBusFilter(e.target.value)}>
            <option value="">All buses</option>
            {[...buses].sort((a,b) => a.busNumber.localeCompare(b.busNumber, undefined, {numeric:true})).map(bus => <option key={bus.id} value={bus.id}>{bus.busNumber} — {bus.startingPoint}</option>)}
          </select>
          <select className="input-field" aria-label="Filter by boarding point" value={pointFilter} onChange={e => setPointFilter(e.target.value)}>
            <option value="">All boarding points</option>
            {stationNames.map(name => <option key={name} value={name}>{name}</option>)}
          </select>
          <button className="btn-secondary" onClick={() => {setSearchText(''); setStatusFilter(''); setBusFilter(''); setPointFilter('');}}>Clear filters</button>
        </div>
        <DataTable columns={columns} data={filteredBuses} loading={loading} searchable={false} />
      </div>

      {/* Add/Edit Bus Modal */}
      <Modal isOpen={Boolean(routeBus)} onClose={() => setRouteBus(null)} title={`${routeBus?.busNumber || ''} — Route & Fares`}>
        <p className="mb-4">{routeBus?.startingPoint} → {routeBus?.endingPoint}</p>
        {selectedRoute && <p className="mb-3 text-sm text-gray-600">{selectedRoute.title}. Pickup times below are as published by the college; confirm operational timings with transport staff.</p>}
        <DataTable searchable={false} data={routeBus ? routeStops(routeBus.id) : []} columns={[
          {key:'orderIndex', label:'Stop', render: row => (row.orderIndex ?? 0) + 1},
          {key:'stationName', label:'Boarding point'},
          {key:'pickupTime', label:'Published pickup time', render: row => publishedTimes.get(row.stationName) || 'Not published'},
          {key:'feeAmount', label:'Annual fare (INR)', render: row => row.feeAmount == null ? 'Not configured' : `₹${Number(row.feeAmount).toLocaleString('en-IN')}`},
          {key:'status', label:'Status', render: row => <StatusBadge status={row.status} />}
        ]} />
      </Modal>
      <Modal isOpen={busModalOpen} onClose={savingBus ? undefined : () => setBusModalOpen(false)} title={editingBus ? 'Edit Bus' : 'Add New Bus'}>
        <form onSubmit={handleSaveBus} className="space-y-4">
          <fieldset disabled={savingBus} className="min-w-0 space-y-4">
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Bus Registration / Number *</label>
              <input
                type="text"
                required
                placeholder="e.g. AP 16 TX 1234 / Bus 12"
                className="input-field"
                value={busForm.busNumber}
                onChange={(e) => setBusForm({ ...busForm, busNumber: e.target.value })}
              />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Total Seats *</label>
                <input
                  type="number"
                  min="10"
                  max="100"
                  required
                  className="input-field"
                  value={busForm.totalSeats}
                  onChange={(e) => setBusForm({ ...busForm, totalSeats: parseInt(e.target.value) || 0 })}
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Starting Point *</label>
                <select
                  className="input-field"
                  required
                  value={startingPointSelection}
                  onChange={(e) => {
                    const selection = e.target.value;
                    setStartingPointSelection(selection);
                    setBusForm({ ...busForm, startingPoint: selection === 'NEW' ? '' : selection });
                  }}
                >
                  <option value="">Select a starting point</option>
                  {existingStartingPoints.map((point) => (
                    <option key={point.toLowerCase()} value={point}>{point}</option>
                  ))}
                  <option value="NEW">+ Add new boarding point</option>
                </select>
                {startingPointSelection === 'NEW' && (
                  <input
                    type="text"
                    placeholder="Enter new boarding point"
                    className="input-field mt-2"
                    required
                    maxLength={255}
                    autoFocus
                    value={busForm.startingPoint}
                    onChange={(e) => setBusForm({ ...busForm, startingPoint: e.target.value })}
                  />
                )}
              </div>
            </div>

            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Destination / Ending Point *</label>
              <input
                type="text"
                placeholder="e.g. LBRCE Campus, Mylavaram"
                className="input-field"
                required
                value={busForm.endingPoint}
                onChange={(e) => setBusForm({ ...busForm, endingPoint: e.target.value })}
              />
            </div>

          </fieldset>
          <div className="flex justify-end gap-3 mt-6">
            <button type="button" disabled={savingBus} onClick={() => setBusModalOpen(false)} className="btn-secondary">Cancel</button>
            <PendingButton type="submit" pending={savingBus} pendingText="Saving bus…">{editingBus ? 'Save Changes' : 'Create Bus'}</PendingButton>
          </div>
        </form>
      </Modal>

      {/* Confirm Dialog */}
      <ConfirmDialog
        isOpen={confirmOpen}
        title="Deactivate Bus"
        pendingText="Deactivating bus…"
        message={`Are you sure you want to deactivate bus ${busToDelete?.busNumber}?`}
        onConfirm={handleDeleteBus}
        onCancel={() => setConfirmOpen(false)}
      />

      {unassigningBus && <ConfirmDialog isOpen title="Unassign In-Charge"
        message={`Remove the current In-Charge from ${unassigningBus.busNumber}?`}
        confirmText="Unassign" pendingText="Unassigning in-charge…"
        onConfirm={unassignIncharge} onCancel={() => setUnassigningBus(null)} />}

      <Modal isOpen={Boolean(assignmentBus)} onClose={assigning ? undefined : () => setAssignmentBus(null)} title="Assign In-Charge">
        <form onSubmit={assignIncharge} className="space-y-4">
          <p className="text-sm text-gray-600">Select an active In-charge for <strong>{assignmentBus?.busNumber}</strong>.</p>
          <div>
            <label htmlFor="inchargeAssignment" className="block text-sm font-medium text-gray-700 mb-1">In-Charge *</label>
            <select id="inchargeAssignment" required disabled={assigning} className="input-field" value={selectedInchargeId} onChange={(event) => setSelectedInchargeId(event.target.value)}>
              <option value="">Select In-Charge</option>
              {incharges.map((incharge) => {
                const count = assignmentsByIncharge.get(incharge.id) || 0;
                const isCurrent = assignmentBus?.inchargeId === incharge.id;
                const unavailable = incharge.status !== 'ACTIVE' || (count > 0 && !isCurrent);
                return <option key={incharge.id} value={incharge.id} disabled={unavailable}>
                  {incharge.teacherId} — {incharge.name} ({count} {count === 1 ? 'bus' : 'buses'} assigned){incharge.status !== 'ACTIVE' ? ' — Inactive' : unavailable ? ' — Unavailable' : ''}
                </option>;
              })}
            </select>
            <p className="mt-1 text-xs text-gray-500">An In-charge already assigned to another bus is shown but cannot be selected.</p>
          </div>
          <div className="flex justify-end gap-3">
            <button type="button" disabled={assigning} onClick={() => setAssignmentBus(null)} className="btn-secondary">Cancel</button>
            <PendingButton type="submit" pending={assigning} pendingText="Assigning in-charge…" disabled={!selectedInchargeId}>Assign In-Charge</PendingButton>
          </div>
        </form>
      </Modal>
    </div>
  );
};

export default BusManagementPage;
