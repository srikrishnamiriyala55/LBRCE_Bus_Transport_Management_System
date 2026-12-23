import { useState } from 'react';
import { Download } from 'lucide-react';
import api from '../../utils/axios';
import { useToast } from '../common/Toast';

export default function PaymentReceiptButton({ payment }) {
  const [downloading, setDownloading] = useState(false);
  const { addToast } = useToast();
  if (payment.status !== 'SUCCESS' || !payment.id || !(payment.amount > 0)) return null;

  const download = async () => {
    if (downloading) return;
    setDownloading(true);
    try {
      const { data } = await api.get(`/student/payments/${payment.id}/receipt`, { responseType: 'blob' });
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
    } finally {
      setDownloading(false);
    }
  };

  return (
    <button type="button" className="inline-flex items-center gap-1 text-sm font-semibold text-blue-700 hover:underline disabled:opacity-50"
      onClick={download} disabled={downloading}>
      <Download size={15} aria-hidden="true" /> {downloading ? 'Downloading…' : 'Download receipt'}
    </button>
  );
}
