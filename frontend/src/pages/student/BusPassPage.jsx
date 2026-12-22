import React, { useState, useEffect } from 'react';
import api from '../../utils/axios';
import LoadingSpinner from '../../components/common/LoadingSpinner';
import PassCard from '../../components/passes/PassCard';
import { useToast } from '../../components/common/Toast';
import { Download, Printer } from 'lucide-react';
import { downloadElementAsPdf } from '../../utils/pdfDownload';
import useProtectedPhoto from '../../hooks/useProtectedPhoto';

const BusPassPage = () => {
  const [pass, setPass] = useState(null);
  const [loading, setLoading] = useState(true);
  const [downloading, setDownloading] = useState(false);
  const { addToast } = useToast();
  const { photoUrl, photoLoading } = useProtectedPhoto(pass?.photoAvailable ? '/student/pass/photo' : null);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    api.get('/student/pass', { signal })
      .then(({ data }) => { if (!signal.aborted) setPass(data); })
      .catch(error => { if (!signal.aborted) console.error(error); })
      .finally(() => { if (!signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, []);

  const downloadPass = async () => {
    setDownloading(true);
    try {
      const response = await api.get('/student/pass/download', { responseType: 'blob' });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement('a');
      link.href = url;
      link.download = `bus-pass-${pass.rollNumber}.pdf`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(url);
      addToast('Bus pass downloaded successfully', 'success');
    } catch (error) {
      console.warn('API download failed, falling back to client-side capture:', error);
      try {
        if (photoLoading) {
          addToast('The pass download failed. Please retry once the photo has loaded.', 'error');
          return;
        }
        await downloadElementAsPdf('bus-pass', `bus-pass-${pass.rollNumber}`);
        addToast('Bus pass downloaded successfully', 'success');
      } catch (fallbackError) {
        console.error('PDF generation failed:', fallbackError);
        addToast('Unable to generate PDF, please try again', 'error');
      }
    } finally {
      setDownloading(false);
    }
  };

  if (loading) return <LoadingSpinner />;

  if (!pass) {
    return (
      <div className="card text-center py-12">
        <h3 className="text-xl font-medium text-gray-800 mb-2">No Active Bus Pass</h3>
        <p className="text-gray-500 max-w-md mx-auto">
          You currently do not have an active bus pass. To generate a pass, your bus application must be approved and you must pay at least 50% of the transport fee.
        </p>
      </div>
    );
  }

  return (
    <div className="student-pass-page max-w-2xl mx-auto space-y-6">
      <div className="no-print grid grid-cols-2 sm:flex sm:justify-end gap-3 mb-4">
        <button
          id="btn-download-pass"
          disabled={downloading}
          onClick={downloadPass}
          className="btn-primary flex items-center justify-center gap-2 disabled:opacity-60"
        >
          <Download size={16} /> {downloading ? 'Generating PDF...' : 'Download PDF'}
        </button>
        <button
          id="btn-print-pass"
          disabled={photoLoading}
          onClick={() => window.print()}
          className="btn-secondary flex items-center gap-2 disabled:opacity-60"
        >
          <Printer size={16} /> Print
        </button>
      </div>

      <PassCard pass={pass} photoUrl={photoUrl} photoLoading={photoLoading} />
    </div>
  );
};

export default BusPassPage;
