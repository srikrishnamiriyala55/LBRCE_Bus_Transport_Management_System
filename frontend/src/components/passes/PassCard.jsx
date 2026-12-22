import React from 'react';
import { QRCodeSVG } from 'qrcode.react';
import './pass-card.css';

const PUBLIC_VERIFY_BASE = 'https://lbrce-btms-web.onrender.com/verify-pass?token=';

const FRONTEND_VERIFY_BASE =
  import.meta.env.VITE_PASS_FRONTEND_VERIFY_URL ||
  (typeof window !== 'undefined' &&
   window.location.hostname !== 'localhost' &&
   window.location.hostname !== '127.0.0.1'
    ? `${window.location.origin}/verify-pass?token=`
    : PUBLIC_VERIFY_BASE);

export default function PassCard({ pass, photoUrl, photoLoading }) {
  const qrValue =
    pass.verificationUrl ||
    (pass.verificationToken ? FRONTEND_VERIFY_BASE + pass.verificationToken : '');
  const status = pass.status?.toUpperCase();
  const statusClass = status === 'ACTIVE' ? 'pass-status-active' : status ? 'pass-status-inactive' : undefined;

  const item = (label, value) => (
    <div className="pass-detail-item">
      <dt className="pass-detail-label">{label}</dt>
      <dd className="pass-detail-value">{value || '—'}</dd>
    </div>
  );

  return (
    <article id="bus-pass" className="pass-card" aria-label="Digital bus pass">
      <div className="pass-header">
        <img src="/logo.jpg" alt="LBRCE Logo" className="pass-logo" />
        <div>
          <h2 className="pass-college-name">LAKIREDDY BALI REDDY COLLEGE OF ENGINEERING</h2>
          <p className="pass-subtitle">DIGITAL BUS PASS</p>
        </div>
      </div>

      <div className="pass-top-section">
        <div className="pass-photo-wrap">
          {photoUrl ? (
            <img
              src={photoUrl}
              alt={`${pass.studentName} photo`}
              decoding="async"
              className="pass-photo"
            />
          ) : photoLoading ? (
            <div role="status" className="pass-photo-placeholder">Loading photo…</div>
          ) : (
            <div className="pass-photo-placeholder">Photo unavailable</div>
          )}
        </div>
        <div className="pass-id-info">
          <p className="pass-detail-label">Pass Number</p>
          <p className="pass-pass-number">{pass.passNumber || '—'}</p>
          <p className="pass-status">
            <span className="pass-detail-label">Status:</span>{' '}
            <span className={statusClass}>{status?.replaceAll('_', ' ') || '—'}</span>
          </p>
        </div>
        {qrValue && (
          <figure className="pass-qr">
            <QRCodeSVG value={qrValue} size={124} level="M" marginSize={4} title="Bus pass verification QR code" />
            <figcaption>Scan to verify</figcaption>
          </figure>
        )}
      </div>

      <dl className="pass-details-grid">
        {item('Student Name', pass.studentName)}
        {item('Roll Number', pass.rollNumber)}
        {item('Branch', pass.branch)}
        {item('Year / Semester', `${pass.year || '—'} / ${pass.semester || '—'}`)}
        {item('Phone Number', pass.phoneNumber)}
        {item('Bus Number', pass.busNumber)}
        {item('Starting Point', pass.startingPoint)}
        {item('Ending Point', pass.endingPoint)}
        {item('Boarding Point', pass.boardingPoint)}
        {item('Academic Year', pass.academicYear)}
        {item('Valid From', pass.validFrom)}
        {item('Valid Until', pass.validUntil)}
      </dl>

      <p className="pass-footer">
        System-generated digital bus pass.{qrValue && ' Verify authenticity by scanning the QR code.'}
      </p>
    </article>
  );
}
