import { useEffect, useState } from 'react';
import api from '../../utils/axios';
import LoadingSpinner from '../../components/common/LoadingSpinner';

export default function InchargeProfilePage() {
  const [profile, setProfile] = useState(null);
  const [profileError, setProfileError] = useState(false);
  const [photoUrl, setPhotoUrl] = useState('');
  const [photoLoading, setPhotoLoading] = useState(true);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    let objectUrl;

    api.get('/incharge/profile', { signal }).then(({ data }) => {
      if (!signal.aborted) setProfile(data);
    }).catch(() => {
      if (!signal.aborted) setProfileError(true);
    });

    api.get('/incharge/profile/photo', { signal, responseType: 'blob' }).then(({ data }) => {
      if (signal.aborted) return;
      objectUrl = URL.createObjectURL(data);
      setPhotoUrl(objectUrl);
    }).catch(() => {
      if (!signal.aborted) setPhotoUrl('');
    }).finally(() => {
      if (!signal.aborted) setPhotoLoading(false);
    });

    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, []);

  const fields = [
    ['Teacher ID', 'teacherId'], ['Name', 'name'], ['Email', 'email'], ['Phone Number', 'phoneNumber'],
    ['Department', 'department'], ['Designation', 'designation'], ['Address', 'address'], ['Assigned Bus', 'assignedBus'],
  ];

  return (
    <section className="card max-w-3xl">
      <h2 className="mb-5 text-xl font-bold">In-Charge Profile</h2>
      <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-center">
        <div className="flex h-28 w-28 items-center justify-center overflow-hidden rounded-full border bg-gray-50 text-center text-xs text-gray-500">
          {photoUrl ? (
            <img src={photoUrl} alt="In-charge profile photo" decoding="async" className="h-full w-full object-cover"
              onError={() => setPhotoUrl('')} />
          ) : photoLoading ? <span role="status">Loading photo…</span> : 'Photo unavailable'}
        </div>
        <p className="text-xs text-gray-500">Your profile photo is maintained by the transport administrator.</p>
      </div>
      {profileError && <p role="alert" className="text-sm text-red-700">Unable to load profile details.</p>}
      {!profile && !profileError && <LoadingSpinner message="Loading profile details…" />}
      {profile && (
        <dl className="grid gap-4 md:grid-cols-2">
          {fields.map(([label, key]) => (
            <div key={key}>
              <dt className="text-xs uppercase text-gray-500">{label}</dt>
              <dd className="break-words font-medium">{profile[key] || '—'}</dd>
            </div>
          ))}
        </dl>
      )}
    </section>
  );
}
