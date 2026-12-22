import { useEffect, useState } from 'react';
import api from '../utils/axios';

export default function useProtectedPhoto(path, revision = 0) {
  const [result, setResult] = useState(null);

  useEffect(() => {
    setResult(null);
    if (!path) return;
    const controller = new AbortController();
    const { signal } = controller;
    let photoUrl;

    api.get(path, { signal, responseType: 'blob' })
      .then(({ data }) => {
        if (signal.aborted) return;
        if (!data?.size || !['image/jpeg', 'image/png'].includes(data.type)) {
          setResult({ path, photoUrl: '' });
          return;
        }
        photoUrl = URL.createObjectURL(data);
        setResult({ path, photoUrl });
      })
      .catch(error => {
        if (!signal.aborted) setResult({ path, photoUrl: '', missing: error.response?.status === 404 });
      });

    return () => {
      controller.abort();
      if (photoUrl) URL.revokeObjectURL(photoUrl);
    };
  }, [path, revision]);

  const resolved = Boolean(path && result?.path === path);
  return {
    photoUrl: resolved ? result.photoUrl : '',
    photoLoading: Boolean(path) && !resolved,
    photoMissing: resolved && result.missing === true,
    onPhotoError: () => setResult({ path, photoUrl: '' }),
  };
}
