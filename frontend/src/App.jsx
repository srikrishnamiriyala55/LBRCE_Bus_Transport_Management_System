import React, { lazy, Suspense } from 'react';
const BusCapacityPage = lazy(() => import('./pages/admin/BusCapacityPage'));
const FacultyManagementPage = lazy(() => import('./pages/FacultyManagementPage'));
import { Routes, Route, Navigate } from 'react-router-dom';
import ProtectedRoute from './components/ProtectedRoute';
const Home = lazy(() => import('./pages/Home'));
const Login = lazy(() => import('./pages/Login'));
const VerifyPassPage = lazy(() => import('./pages/VerifyPassPage'));
import { ToastProvider } from './components/common/Toast';

// Layouts
const StudentLayout = lazy(() => import('./pages/student/StudentLayout'));
const InchargeLayout = lazy(() => import('./pages/incharge/InchargeLayout'));
const AdminLayout = lazy(() => import('./pages/admin/AdminLayout'));

// Student Pages
const StudentDashboardPage = lazy(() => import('./pages/student/StudentDashboardPage'));
const StudentProfilePage = lazy(() => import('./pages/student/StudentProfilePage'));
const StudentHistoryPage = lazy(() => import('./pages/student/StudentHistoryPage'));
const BusApplicationPage = lazy(() => import('./pages/student/BusApplicationPage'));
const ApplicationHistoryPage = lazy(() => import('./pages/student/ApplicationHistoryPage'));
const FeeViewPage = lazy(() => import('./pages/student/FeeViewPage'));
const BusPassPage = lazy(() => import('./pages/student/BusPassPage'));
const TransferPage = lazy(() => import('./pages/student/TransferPage'));
const NotificationsPage = lazy(() => import('./pages/student/NotificationsPage'));

// Incharge Pages
const InchargeDashboardPage = lazy(() => import('./pages/incharge/InchargeDashboardPage'));
const ApplicationManagementPage = lazy(() => import('./pages/incharge/ApplicationManagementPage'));
const StudentListPage = lazy(() => import('./pages/incharge/StudentListPage'));
const TransferManagementPage = lazy(() => import('./pages/incharge/TransferManagementPage'));
const InchargeDataPage = lazy(() => import('./pages/incharge/InchargeDataPage'));
const InchargeReportsPage = lazy(() => import('./pages/incharge/InchargeReportsPage'));
const InchargeProfilePage = lazy(() => import('./pages/incharge/InchargeProfilePage'));

// Admin Pages
const AdminDashboardPage = lazy(() => import('./pages/admin/AdminDashboardPage'));
const BusManagementPage = lazy(() => import('./pages/admin/BusManagementPage'));
const BoardingPointManagementPage = lazy(() => import('./pages/admin/BoardingPointManagementPage'));
const InchargeManagementPage = lazy(() => import('./pages/admin/InchargeManagementPage'));
const StudentManagementPage = lazy(() => import('./pages/admin/StudentManagementPage'));
const AdminApplicationsPage = lazy(() => import('./pages/admin/AdminApplicationsPage'));
const FeeManagementPage = lazy(() => import('./pages/admin/FeeManagementPage'));
const AcademicYearPage = lazy(() => import('./pages/admin/AcademicYearPage'));
const AuditLogsPage = lazy(() => import('./pages/admin/AuditLogsPage'));
const AdminDataPage = lazy(() => import('./pages/admin/AdminDataPage'));
const AdminReportsPage = lazy(() => import('./pages/admin/AdminReportsPage'));
const AdminProfilePage = lazy(() => import('./pages/admin/AdminProfilePage'));

function App() {
  return (
    <ToastProvider>
      <Suspense fallback={<div className="p-8 text-center text-gray-500" role="status">Loading page...</div>}>
      <Routes>
        <Route path="/" element={<Home />} />
        <Route path="/login" element={<Login key="login" />} />
        <Route path="/signup" element={<Login key="signup" />} />
        <Route path="/verify-pass" element={<VerifyPassPage />} />

        {/* Student Routes */}
        <Route path="/student" element={<ProtectedRoute allowedRoles={['STUDENT']}><StudentLayout /></ProtectedRoute>}>
          <Route path="dashboard" element={<StudentDashboardPage />} />
          <Route path="profile" element={<StudentProfilePage />} />
          <Route path="apply" element={<BusApplicationPage />} />
          <Route path="applications" element={<ApplicationHistoryPage />} />
          <Route path="fees" element={<FeeViewPage />} />
          <Route path="pass" element={<BusPassPage />} />
          <Route path="transfers" element={<TransferPage />} />
          <Route path="notifications" element={<NotificationsPage />} />
          <Route path="history" element={<StudentHistoryPage />} />
          <Route path="" element={<Navigate to="/student/dashboard" replace />} />
        </Route>

        {/* Incharge Routes */}
        <Route path="/incharge" element={<ProtectedRoute allowedRoles={['INCHARGE']}><InchargeLayout /></ProtectedRoute>}>
          <Route path="dashboard" element={<InchargeDashboardPage />} />
          <Route path="applications" element={<ApplicationManagementPage />} />
          <Route path="students" element={<StudentListPage />} />
          <Route path="faculty" element={<FacultyManagementPage role="incharge" />} />
          <Route path="transfers" element={<TransferManagementPage />} />
          <Route path="fees" element={<InchargeDataPage key="fees" type="fees" />} />
          <Route path="payments" element={<InchargeDataPage key="payments" type="payments" />} />
          <Route path="passes" element={<InchargeDataPage key="passes" type="passes" />} />
          <Route path="notifications" element={<InchargeDataPage key="notifications" type="notifications" />} />
          <Route path="reports" element={<InchargeReportsPage />} />
          <Route path="profile" element={<InchargeProfilePage />} />
          <Route path="" element={<Navigate to="/incharge/dashboard" replace />} />
        </Route>

        {/* Admin Routes */}
        <Route path="/admin" element={<ProtectedRoute allowedRoles={['ADMIN']}><AdminLayout /></ProtectedRoute>}>
          <Route path="dashboard" element={<AdminDashboardPage />} />
          <Route path="buses" element={<BusManagementPage />} />
          <Route path="boarding-points" element={<BoardingPointManagementPage />} />
          <Route path="incharges" element={<InchargeManagementPage />} />
          <Route path="students" element={<StudentManagementPage />} />
          <Route path="faculty" element={<FacultyManagementPage role="admin" />} />
          <Route path="bus-capacity" element={<BusCapacityPage />} />
          <Route path="applications" element={<AdminApplicationsPage />} />
          <Route path="fees" element={<FeeManagementPage />} />
          <Route path="academic-years" element={<AcademicYearPage />} />
          <Route path="audit-logs" element={<AuditLogsPage />} />
          <Route path="transfers" element={<AdminDataPage key="transfers" type="transfers" />} />
          <Route path="payments" element={<AdminDataPage key="payments" type="payments" />} />
          <Route path="passes" element={<AdminDataPage key="passes" type="passes" />} />
          <Route path="notifications" element={<AdminDataPage key="notifications" type="notifications" />} />
          <Route path="reports" element={<AdminReportsPage />} />
          <Route path="profile" element={<AdminProfilePage />} />
          <Route path="" element={<Navigate to="/admin/dashboard" replace />} />
        </Route>

        {/* Catch all */}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
      </Suspense>
    </ToastProvider>
  );
}

export default App;
