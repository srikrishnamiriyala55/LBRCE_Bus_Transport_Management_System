import { Download } from 'lucide-react';
import api from '../../utils/axios';
import usePendingAction from '../../hooks/usePendingAction';
import PendingButton from '../common/PendingButton';
import { useToast } from '../common/Toast';

export default function PaymentReceiptButton({ payment, portal = 'student', fallback = null }) {
  const { pending: downloading, run } = usePendingAction();
  const { addToast } = useToast();
  if (payment.status !== 'SUCCESS' || !payment.id || !(payment.amount > 0)) return fallback;

  const download = () => run(async () => {
    try {
      const { data } = await api.get(`/${portal}/payments/${payment.id}/receipt`, { responseType: 'blob' });
      const url = URL.createObjectURL(data);
      const link = document.createElement('a');
      link.href = url;
      link.download = `fee-receipt-BTMS-${payment.id}.pdf`;
      document.body.appendChild(link);
      try {
        link.click();
      } finally {
        link.remove();
        URL.revokeObjectURL(url);
      }
    } catch (error) {
      addToast(error.response?.status === 404 ? 'This payment receipt is unavailable.' : 'Unable to download the payment receipt. Please try again.', 'error');
    }
  });

  return (
    <PendingButton className="inline-flex items-center gap-1 whitespace-nowrap text-sm font-semibold text-blue-700 hover:underline"
      onClick={download} pending={downloading} pendingText="Downloading receipt…">
      <Download size={15} aria-hidden="true" /> Download receipt
    </PendingButton>
  );
}
