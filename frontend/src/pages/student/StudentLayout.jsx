import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Outlet, useLocation } from 'react-router-dom';
import { LayoutDashboard, User, FileText, ClipboardList, CreditCard, Ticket, ArrowLeftRight, Bell, History } from 'lucide-react';
import DashboardLayout from '../../components/layout/DashboardLayout';
import api from '../../utils/axios';

const StudentLayout = () => {
  const { pathname } = useLocation();
  const [dashboard, setDashboard] = useState({ data: null, loading: true, error: null });
  const request = useRef(null);
  const started = useRef(false);
  const dashboardPage = ['/student/dashboard', '/student/apply', '/student/transfers'].includes(pathname) ? pathname : null;

  const refreshDashboard = useCallback(() => {
    started.current = true;
    request.current?.abort();
    const controller = new AbortController();
    const { signal } = controller;
    request.current = controller;
    setDashboard(previous => previous.data ? previous : { data: null, loading: true, error: null });
    api.get('/student/dashboard', { signal }).then(({ data }) => {
      if (!signal.aborted) setDashboard({ data: data.data || data, loading: false, error: null });
    }).catch(() => {
      if (!signal.aborted) setDashboard({ data: null, loading: false, error: 'Failed to load dashboard data' });
    }).finally(() => {
      if (request.current === controller) request.current = null;
    });
  }, []);

  useEffect(() => () => {
    request.current?.abort();
    request.current = null;
    started.current = false;
  }, []);

  useEffect(() => {
    if (!request.current && (dashboardPage || !started.current)) refreshDashboard();
  }, [dashboardPage, refreshDashboard]);

  const capabilities = dashboard.data;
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
      <Outlet context={{ dashboard, refreshDashboard }} />
    </DashboardLayout>
  );
};

export default StudentLayout;
