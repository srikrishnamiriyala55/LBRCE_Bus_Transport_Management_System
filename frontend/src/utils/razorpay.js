let checkoutLoading;

export function loadRazorpayCheckout() {
  if (window.Razorpay) return Promise.resolve();
  if (checkoutLoading) return checkoutLoading;
  checkoutLoading = new Promise((resolve, reject) => {
    const script = document.createElement('script');
    const finish = (loaded) => {
      clearTimeout(timeout);
      script.onload = script.onerror = null;
      if (loaded && window.Razorpay) {
        resolve();
      } else {
        script.remove();
        reject(new Error('Unable to load secure payment checkout. Please try again.'));
      }
    };
    const timeout = window.setTimeout(() => finish(false), 30000);
    script.src = 'https://checkout.razorpay.com/v1/checkout.js';
    script.async = true;
    script.onload = () => finish(true);
    script.onerror = () => finish(false);
    document.body.appendChild(script);
  }).finally(() => { checkoutLoading = undefined; });
  return checkoutLoading;
}

export const apiMessage = (error, fallback) => error?.response?.data?.message || error?.message || fallback;

export function notifyPaymentOutcome(addToast, payment) {
  if (payment.status === 'SUCCESS') {
    addToast('Payment verified and credited to the fee balance.', 'success');
  } else if (payment.status === 'REFUNDED') {
    addToast('Razorpay confirmed the full refund. The fee balance was not changed.', 'info');
  } else {
    addToast(payment.failureReason || 'This payment is awaiting reconciliation.', 'info');
  }
}

export const openRazorpayCheckout = async ({ order, onSuccess, onFailure, onDismiss }) => {
  await loadRazorpayCheckout();
  const checkout = new window.Razorpay({
    key: order.keyId,
    order_id: order.orderId,
    amount: order.amountPaise,
    currency: order.currency,
    name: order.name,
    description: order.description,
    prefill: {
      name: order.prefillName || '',
      email: order.prefillEmail || '',
      contact: order.prefillContact || ''
    },
    theme: { color: '#1d4ed8' },
    modal: { ondismiss: () => onDismiss?.() },
    handler: onSuccess
  });
  checkout.on('payment.failed', response => onFailure(
    response?.error?.description || 'Payment failed. No fee balance was changed.',
    response?.error || {}
  ));
  checkout.open();
};
