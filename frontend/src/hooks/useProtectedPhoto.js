import { useEffect, useState } from 'react';
import api from '../utils/axios';

export default function useProtectedPhoto(path) {
  const [result, setResult] = useState(null);

  useEffect(() => {
    if (!path) return;
    const controller = new AbortController();
    const { signal } = controller;
    let photoUrl;

    api.get(path, { signal, responseType: 'blob' })
      .then(({ data }) => {
        if (signal.aborted) return;
        photoUrl = URL.createObjectURL(data);
        setResult({ path, photoUrl });
      })
      .catch(() => {
        if (!signal.aborted) setResult({ path, photoUrl: '' });
      });

    return () => {
      controller.abort();
      if (photoUrl) URL.revokeObjectURL(photoUrl);
    };
  }, [path]);

  const resolved = result?.path === path;
  return { photoUrl: resolved ? result.photoUrl : '', photoLoading: Boolean(path) && !resolved };
}
