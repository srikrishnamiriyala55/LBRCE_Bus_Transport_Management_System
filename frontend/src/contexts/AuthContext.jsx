import React, { createContext, useContext, useState, useEffect } from 'react';
import api from '../utils/axios';

const AuthContext = createContext(null);

function expiresAt(token) {
  try {
    const encoded = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const claims = JSON.parse(atob(encoded));
    if (claims.purpose === 'ACCESS' && Number.isFinite(claims.exp)) return claims.exp * 1000;
  } catch {
    // Discard unreadable sessions during sign-in or restoration.
  }
  return 0;
}

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const storedUser = localStorage.getItem('user');
    const token = localStorage.getItem('token');
    if (storedUser && token && storedUser !== 'undefined' && storedUser !== 'null') {
      try {
        // Decode JWT payload (base64) and check expiry client-side
        // This prevents showing protected pages to users with expired tokens
        const isExpired = expiresAt(token) <= Date.now();
        if (isExpired) {
          localStorage.removeItem('user');
          localStorage.removeItem('token');
        } else {
          const parsedUser = JSON.parse(storedUser);
          if (['STUDENT', 'ADMIN', 'INCHARGE'].includes(parsedUser?.role)) {
            setUser(parsedUser);
          } else {
            localStorage.removeItem('user');
            localStorage.removeItem('token');
          }
        }
      } catch {
        localStorage.removeItem('user');
        localStorage.removeItem('token');
      }
    } else if (storedUser || token) {
      localStorage.removeItem('user');
      localStorage.removeItem('token');
    }
    setLoading(false);
    // A different tab may now belong to a different account, even with the same role.
    const syncSession = (event) => {
      if (event.storageArea === localStorage && [null, 'token', 'user'].includes(event.key)) {
        window.location.reload();
      }
    };
    window.addEventListener('storage', syncSession);
    return () => window.removeEventListener('storage', syncSession);
  }, []);

  const storeSession = ({ token, user }) => {
    if (!['STUDENT', 'INCHARGE', 'ADMIN'].includes(user?.role) || !token || expiresAt(token) <= Date.now()) {
      throw new Error('Invalid sign-in response');
    }
    localStorage.setItem('token', token);
    localStorage.setItem('user', JSON.stringify(user));
    setUser(user);
    return user;
  };

  useEffect(() => {
    if (!user) return;
    const token = localStorage.getItem('token');
    if (!token) return;
    const deadline = expiresAt(token);
    let timer;
    const checkExpiry = () => {
      window.clearTimeout(timer);
      if (localStorage.getItem('token') !== token) return;
      const remaining = deadline - Date.now();
      if (remaining <= 0) {
        localStorage.removeItem('user');
        localStorage.removeItem('token');
        setUser(null);
      } else {
        timer = window.setTimeout(checkExpiry, Math.min(remaining, 2147483647));
      }
    };
    checkExpiry();
    window.addEventListener('pageshow', checkExpiry);
    document.addEventListener('visibilitychange', checkExpiry);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener('pageshow', checkExpiry);
      document.removeEventListener('visibilitychange', checkExpiry);
    };
  }, [user]);

  const login = async (rollNumber, password) => {
    const response = await api.post('/auth/login', { rollNumber, password });
    return response.data.otpRequired ? response.data : storeSession(response.data);
  };

  const completeOtpLogin = async (challengeToken, otp) => {
    const response = await api.post('/auth/login/verify-otp', { challengeToken, otp });
    return storeSession(response.data);
  };

  const logout = () => {
    localStorage.removeItem('token');
    localStorage.removeItem('user');
    setUser(null);
  };

  if (loading) {
    return <div>Loading...</div>;
  }

  return (
    <AuthContext.Provider value={{ user, login, completeOtpLogin, logout, isAuthenticated: !!user }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => useContext(AuthContext);
