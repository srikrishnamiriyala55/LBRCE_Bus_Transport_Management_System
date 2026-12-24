import React, { useState, useEffect } from 'react';
import { useNavigate, useOutletContext } from 'react-router-dom';
import api from '../../utils/axios';
import { useToast } from '../../components/common/Toast';
import LoadingSpinner from '../../components/common/LoadingSpinner';
import PendingButton from '../../components/common/PendingButton';
import usePendingAction from '../../hooks/usePendingAction';

const BusApplicationPage = () => {
  const [buses, setBuses] = useState([]);
  const [boardingPoints, setBoardingPoints] = useState([]);
  const [selectedBus, setSelectedBus] = useState('');
  const [selectedPoint, setSelectedPoint] = useState('');
  const [loading, setLoading] = useState(true);
  const [loadingPoints, setLoadingPoints] = useState(false);
  const [submissionError, setSubmissionError] = useState('');
  const { pending: submitting, run: submitApplication } = usePendingAction();
  const { dashboard: { data: eligibility, loading: checkingEligibility }, refreshDashboard } = useOutletContext();
  const canApply = eligibility?.canApply === true;
  const navigate = useNavigate();
  const { addToast } = useToast();

  useEffect(() => {
    if (!canApply) return;
    const controller = new AbortController();
    const signal = controller.signal;
    async function loadApplication() {
      try {
        const response = await api.get('/student/buses', {signal});
        if (!signal.aborted) setBuses(response.data);
      } catch (error) {
        if (!signal.aborted) addToast(error.response?.data?.message || 'Failed to load application options', 'error');
      } finally {
        if (!signal.aborted) setLoading(false);
      }
    }
    loadApplication();
    return () => controller.abort();
  }, [canApply, addToast]);

  useEffect(() => {
    if (!canApply || !selectedBus) return;
    const controller = new AbortController();
    api.get(`/student/buses/${selectedBus}/boarding-points`, {signal: controller.signal})
      .then(response => { if (!controller.signal.aborted) setBoardingPoints(response.data); })
      .catch(() => { if (!controller.signal.aborted) addToast('Failed to load boarding points', 'error'); })
      .finally(() => { if (!controller.signal.aborted) setLoadingPoints(false); });
    return () => controller.abort();
  }, [canApply, selectedBus, addToast]);

  const handleBusChange = (event) => {
    setSelectedPoint('');
    setBoardingPoints([]);
    setLoadingPoints(Boolean(event.target.value));
    setSelectedBus(event.target.value);
  };

  const validSelection = Boolean(selectedBus && boardingPoints.some(point => String(point.id) === selectedPoint));

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!canApply || loadingPoints || !validSelection) return;
    return submitApplication(async () => {
      setSubmissionError('');
      try {
        await api.post('/student/applications', {
          busId: Number(selectedBus),
          boardingPointId: Number(selectedPoint)
        });
        addToast('Application submitted successfully', 'success');
        refreshDashboard();
        navigate('/student/applications');
      } catch (err) {
        setSubmissionError(err.response?.data?.message || 'Failed to submit application. Please try again.');
      }
    });
  };

  if (checkingEligibility || (canApply && loading)) return <LoadingSpinner />;

  if (!canApply) return (
    <div className="card max-w-4xl mx-auto">
      <h2 className="text-xl font-bold text-gray-800 mb-3">Bus Application Unavailable</h2>
      <p className="text-gray-600">{eligibility?.transportationStatus === 'ALLOCATED'
        ? 'A bus is already allocated to you. Use the Transfers page if you need to change your bus.'
        : eligibility?.hasActiveApplication
          ? 'Your application is already pending or approved. Track it from the Applications page.'
          : 'Bus applications are not currently available. Please contact the transport office.'}</p>
      <button type="button" onClick={() => navigate('/student/applications')} className="btn-secondary mt-5">View Applications</button>
    </div>
  );

  return (
    <div className="card max-w-2xl mx-auto">
      <h2 className="text-xl font-bold text-gray-800 mb-6">Apply for Bus Service</h2>
      
      <form onSubmit={handleSubmit} className="space-y-6">
        <fieldset disabled={submitting} className="space-y-4 border-t pt-6">
          <legend className="pr-2 text-base font-semibold text-gray-800">Transport Selection</legend>
          <div>
            <label htmlFor="application-bus" className="block text-sm font-medium text-gray-700 mb-1">Select Bus</label>
            <select id="application-bus"
              className="input-field"
              value={selectedBus}
              onChange={handleBusChange}
              required
            >
              <option value="">-- Choose a Bus --</option>
              {buses.map(bus => (
                <option key={bus.id} value={bus.id}>
                  {bus.busNumber} — {bus.startingPoint} to {bus.endingPoint} ({bus.availableSeats} seats available)
                </option>
              ))}
            </select>
          </div>

          {selectedBus && (
            <div>
              <label htmlFor="application-stop" className="block text-sm font-medium text-gray-700 mb-1">Select Boarding Point</label>
              <select id="application-stop" className="input-field" value={selectedPoint}
                onChange={(e) => setSelectedPoint(e.target.value)} disabled={loadingPoints || !boardingPoints.length} required>
                <option value="">{loadingPoints ? 'Loading boarding points…' : '-- Choose a Boarding Point --'}</option>
                {boardingPoints.map(point => (
                  <option key={point.id} value={point.id}>{point.stationName} (Fee: ₹{point.feeAmount})</option>
                ))}
              </select>
            </div>
          )}
        </fieldset>

        {submissionError && <p role="alert" className="text-sm text-red-700">{submissionError}</p>}
        <PendingButton type="submit" pending={submitting} pendingText="Submitting application…"
          disabled={loadingPoints || !validSelection} className="btn-primary w-full">
          Submit Application
        </PendingButton>
      </form>
    </div>
  );
};

export default BusApplicationPage;
