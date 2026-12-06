import React, { useEffect, useState } from 'react';
import { Outlet } from 'react-router-dom';
import { LayoutDashboard, User, FileText, ClipboardList, CreditCard, Ticket, ArrowLeftRight, Bell, History } from 'lucide-react';
import DashboardLayout from '../../components/layout/DashboardLayout';
import api from '../../utils/axios';

const StudentLayout = () => {
  const [capabilities, setCapabilities] = useState(null);
  useEffect(() => {
    api.get('/student/dashboard').then(r => setCapabilities(r.data.data || r.data))
      .catch(() => setCapabilities({ canApply: false, canTransfer: false }));
  }, []);
  const allocated = capabilities?.transportationStatus === 'ALLOCATED';
  const menuItems = [
    { path: '/dashboard', label: 'Dashboard', icon: LayoutDashboard },
    ...(capabilities?.canApply ? [{ path: '/apply', label: 'Apply for Bus', icon: FileText }] : []),
    { path: '/applications', label: 'Applications', icon: ClipboardList },
    // Fees can include previous-year balances and pass history remains useful
    // even when the student has no allocation in the currently active year.
    { path: '/fees', label: 'Fees', icon: CreditCard },
    { path: '/pass', label: 'Bus Pass', icon: Ticket },
    ...(allocated ? [{ path: '/transfers', label: 'Transfers', icon: ArrowLeftRight }] : []),
    { path: '/notifications', label: 'Notifications', icon: Bell },
    { path: '/history', label: 'My Academic & Transportation History', icon: History },
    { path: '/profile', label: 'Profile', icon: User },
  ];

  return (
    <DashboardLayout menuItems={menuItems} basePath="/student" title="Student Portal">
      <Outlet />
    </DashboardLayout>
  );
};

export default StudentLayout;
