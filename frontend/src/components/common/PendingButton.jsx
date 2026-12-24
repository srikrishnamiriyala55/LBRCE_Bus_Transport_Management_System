import React from 'react';
import { Loader2 } from 'lucide-react';

export default function PendingButton({ pending = false, pendingText = 'Processing…', disabled, children,
  className = 'btn-primary', type = 'button', ...props }) {
  return (
    <>
      <button {...props} type={type} disabled={disabled || pending} aria-busy={pending}
        className={`${className} disabled:cursor-not-allowed disabled:opacity-60`}>
        {pending ? (
          <span className="inline-flex items-center gap-2 align-middle">
            <Loader2 size={16} className="motion-safe:animate-spin" aria-hidden="true" />
            {pendingText}
          </span>
        ) : children}
      </button>
      <span className="sr-only" role="status">{pending ? pendingText : ''}</span>
    </>
  );
}
