import { useRef, useState } from 'react';

export default function usePendingAction() {
  const running = useRef(false);
  const [pending, setPending] = useState(false);

  const run = async (action) => {
    if (running.current) return;
    running.current = true;
    setPending(true);
    try {
      return await action();
    } finally {
      running.current = false;
      setPending(false);
    }
  };

  return { pending, run };
}
