import React, { useId, useRef, useState } from 'react';
import Modal from './Modal';

const ConfirmDialog = ({ isOpen, ...props }) => (
  isOpen ? <ConfirmationForm key={props.confirmationPhrase ?? props.title} {...props} /> : null
);

function ConfirmationForm({ onConfirm, onCancel, title, message, confirmText = 'Confirm', cancelText = 'Cancel',
  confirmationPhrase, confirmDisabled = false }) {
  const [confirmation, setConfirmation] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const pending = useRef(false);
  const inputId = useId();
  const typedConfirmation = confirmationPhrase !== undefined;
  const matches = !typedConfirmation || (Boolean(confirmationPhrase) && confirmation === confirmationPhrase);

  const submit = async event => {
    event.preventDefault();
    if (pending.current || confirmDisabled || !matches) return;
    pending.current = true;
    setSubmitting(true);
    setError('');
    try {
      await onConfirm(confirmation);
    } catch (failure) {
      setError(failure.response?.data?.message || 'The action failed. Please try again.');
    } finally {
      pending.current = false;
      setSubmitting(false);
    }
  };

  return (
    <Modal isOpen onClose={submitting ? undefined : onCancel} title={title} size="sm" centered={typedConfirmation}>
      <form onSubmit={submit} className="space-y-4">
        {typeof message === 'string'
          ? <p className="text-gray-600">{message}</p>
          : <div className="text-gray-600">{message}</div>}
        {typedConfirmation && (
          <div>
            <label htmlFor={inputId} id={`${inputId}-instruction`} className="mb-2 block text-sm text-gray-700">
              {confirmationPhrase ? <>Type <strong className="font-mono text-gray-900">{confirmationPhrase}</strong> to confirm.</>
                : 'The student roll number is unavailable.'}
            </label>
            <input id={inputId} aria-label="Confirmation phrase" aria-describedby={`${inputId}-instruction`}
              className="input-field" value={confirmation} onChange={event => setConfirmation(event.target.value)}
              autoComplete="off" autoCapitalize="off" spellCheck={false}
              disabled={submitting || !confirmationPhrase} required autoFocus />
          </div>
        )}
        {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
        <div className="flex justify-end gap-3">
          <button type="button" onClick={onCancel} disabled={submitting} className="btn-secondary">
            {cancelText}
          </button>
          <button type="submit" disabled={submitting || confirmDisabled || !matches} className="btn-danger disabled:opacity-50">
            {confirmText}
          </button>
        </div>
      </form>
    </Modal>
  );
}

export default ConfirmDialog;
