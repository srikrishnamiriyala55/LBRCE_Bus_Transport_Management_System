import React, { useId, useState } from 'react';
import usePendingAction from '../../hooks/usePendingAction';
import Modal from './Modal';
import PendingButton from './PendingButton';

const ConfirmDialog = ({ isOpen, ...props }) => (
  isOpen ? <ConfirmationForm key={props.confirmationPhrase ?? props.title} {...props} /> : null
);

function ConfirmationForm({ onConfirm, onCancel, title, message, confirmText = 'Confirm', cancelText = 'Cancel',
  confirmationPhrase, confirmDisabled = false, pendingText }) {
  const [confirmation, setConfirmation] = useState('');
  const [error, setError] = useState('');
  const { pending: submitting, run } = usePendingAction();
  const inputId = useId();
  const typedConfirmation = confirmationPhrase !== undefined;
  const matches = !typedConfirmation || (Boolean(confirmationPhrase) && confirmation === confirmationPhrase);

  const submit = event => {
    event.preventDefault();
    if (confirmDisabled || !matches) return;
    return run(async () => {
      setError('');
      try {
        await onConfirm(confirmation);
      } catch (failure) {
        setError(failure.response?.data?.message || 'The action failed. Please try again.');
      }
    });
  };

  return (
    <Modal isOpen onClose={submitting ? undefined : onCancel} title={title} size="sm" centered={typedConfirmation}>
      <form onSubmit={submit} className="space-y-4">
        <fieldset disabled={submitting} className="min-w-0 space-y-4">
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
                disabled={!confirmationPhrase} required autoFocus />
            </div>
          )}
        </fieldset>
        {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
        <div className="flex justify-end gap-3">
          <button type="button" onClick={onCancel} disabled={submitting} className="btn-secondary">
            {cancelText}
          </button>
          <PendingButton type="submit" pending={submitting} pendingText={pendingText}
            disabled={confirmDisabled || !matches} className="btn-danger">
            {confirmText}
          </PendingButton>
        </div>
      </form>
    </Modal>
  );
}

export default ConfirmDialog;
