import React, { useEffect, useState } from 'react';
import api from '../../utils/axios';
import LoadingSpinner from '../../components/common/LoadingSpinner';
import { useToast } from '../../components/common/Toast';
import useProtectedPhoto from '../../hooks/useProtectedPhoto';

const StudentProfilePage = () => {
  const [profile, setProfile] = useState(null);
  const [loading, setLoading] = useState(true);
  const { addToast } = useToast();
  const { photoUrl, photoLoading, onPhotoError } = useProtectedPhoto(profile?.photoAvailable ? '/student/profile/photo' : null);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;

    api.get('/student/profile', {signal})
      .then(({data}) => {
        if (signal.aborted) return;
        setProfile(data);
      })
      .catch(() => { if (!signal.aborted) addToast('Failed to load profile', 'error'); })
      .finally(() => { if (!signal.aborted) setLoading(false); });

    return () => controller.abort();
  }, [addToast]);

  if (loading) return <LoadingSpinner />;

  return (
    <div className="card mx-auto max-w-5xl">
      <div className="flex flex-col sm:flex-row sm:justify-between sm:items-center gap-3 mb-6">
        <h2 className="text-xl font-bold text-gray-800">Student Profile</h2>
        <p className="text-sm text-gray-500">Profile information is maintained by the transport office.</p>
      </div>
      <div className="mb-6 flex items-center gap-4">
        <div className="flex h-28 w-28 shrink-0 items-center justify-center overflow-hidden rounded-full border bg-gray-50 text-xs text-gray-500">
          {photoUrl ? <img src={photoUrl} alt="Student profile" decoding="async" className="h-full w-full object-cover" onError={onPhotoError} />
            : photoLoading ? <span role="status">Loading photo…</span> : 'Photo unavailable'}
        </div>
        <p className="text-sm text-gray-500">Your registration photo is managed by the transport office.</p>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        <div>
          <label className="block text-sm font-medium text-gray-500">Name</label>
          <p className="mt-1 text-gray-900 font-medium">{profile?.name}</p>
        </div>
        <div>
          <label className="block text-sm font-medium text-gray-500">Roll Number</label>
          <p className="mt-1 text-gray-900 font-medium">{profile?.rollNumber}</p>
        </div>
        <div>
          <label className="block text-sm font-medium text-gray-500">Email</label>
          <p className="mt-1 text-gray-900 font-medium">{profile?.email}</p>
        </div>
        
        <div>
          <label className="block text-sm font-medium text-gray-500 mb-1">Phone Number</label>
          <p className="mt-1 text-gray-900 font-medium">{profile?.phoneNumber || profile?.phone || 'N/A'}</p>
        </div>
        <div><label className="block text-sm font-medium text-gray-500">Department</label><p className="mt-1 text-gray-900 font-medium">{profile?.branch || '—'}</p></div>
        <div><label className="block text-sm font-medium text-gray-500">Year / Semester</label><p className="mt-1 text-gray-900 font-medium">{profile?.year || '—'} / {profile?.semester || '—'}</p></div>
        <div><label className="block text-sm font-medium text-gray-500">Date of Birth</label><p className="mt-1 text-gray-900 font-medium">{profile?.dob || '—'}</p></div>
        <div><label className="block text-sm font-medium text-gray-500">Gender</label><p className="mt-1 text-gray-900 font-medium">{profile?.gender || '—'}</p></div>
        <div><label className="block text-sm font-medium text-gray-500">Blood Group</label><p className="mt-1 text-gray-900 font-medium">{profile?.bloodGroup || '—'}</p></div>
        <div><label className="block text-sm font-medium text-gray-500">Account Status</label><p className="mt-1 text-gray-900 font-medium">{profile?.status || '—'}</p></div>
        <div><label className="block text-sm font-medium text-gray-500">Parent / Guardian Name</label><p className="mt-1 text-gray-900 font-medium">{profile?.parentName || '—'}</p></div>
        <div className="md:col-span-2">
          <label className="block text-sm font-medium text-gray-500 mb-1">Address</label>
          <p className="mt-1 text-gray-900 font-medium">{profile?.address || 'N/A'}</p>
        </div>
        <div>
          <label className="block text-sm font-medium text-gray-500 mb-1">Parent Phone Number</label>
          <p className="mt-1 text-gray-900 font-medium">{profile?.parentPhoneNumber || 'N/A'}</p>
        </div>
      </div>
    </div>
  );
};

export default StudentProfilePage;
