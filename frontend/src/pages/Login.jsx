import React, { useState, useEffect, useRef } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import api from '../utils/axios';
import { ArrowLeft, ArrowRight, BusFront, CheckCircle2, Eye, EyeOff, Loader2, LockKeyhole, MapPin, UserRound, UserPlus } from 'lucide-react';
import campusAerial from '../assets/transport/campus-aerial.jpg';
import { DEPARTMENTS, PASSWORD_HELP, PASSWORD_PATTERN, normalizePhone, semestersForYear, yearsForDepartment } from '../utils/academicOptions';
import './auth-page.css';

const registrationSuccess = 'Account created. You can sign in and apply for a bus. Your documents will be reviewed with your application.';
const registrationVerificationExpired = 'Email verification expired. Request a new OTP to continue.';

const Login = () => {
  const { pathname, state } = useLocation();
  const isRegistering = pathname === '/signup';
  const [rollNumber, setRollNumber] = useState(state?.registeredRollNumber || '');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [success, setSuccess] = useState(state?.registeredRollNumber ? registrationSuccess : '');
  const [rollNumberStatus, setRollNumberStatus] = useState('idle');
  const [photo, setPhoto] = useState(null);
  const [collegeId, setCollegeId] = useState(null);
  const [registrationOtp, setRegistrationOtp] = useState('');
  const [registrationOtpSent, setRegistrationOtpSent] = useState(false);
  const [registrationSecondsRemaining, setRegistrationSecondsRemaining] = useState(0);
  const [registrationOtpAction, setRegistrationOtpAction] = useState('');
  const [registrationOtpError, setRegistrationOtpError] = useState('');
  const [registrationToken, setRegistrationToken] = useState('');
  const [loginChallenge, setLoginChallenge] = useState(null);
  const [loginOtp, setLoginOtp] = useState('');
  const [loginOtpTimer, setLoginOtpTimer] = useState(0);
  const [signingIn, setSigningIn] = useState(false);
  const loginRequest = useRef(false);
  const loginDeadline = useRef(0);
  const registrationDeadline = useRef(0);
  const registrationEmailInput = useRef(null);
  const [registration, setRegistration] = useState({
    rollNumber: '', name: '', email: '', phoneNumber: '', branch: '',
    year: '', semester: '', dob: '', gender: '', address: '', bloodGroup: '',
    parentName: '', parentPhoneNumber: '', password: '', confirmPassword: ''
  });

  const registrationCountdownActive = registrationSecondsRemaining > 0;
  const loginCountdownActive = loginOtpTimer > 0;
  const registrationVerified = Boolean(registrationToken) && registrationCountdownActive;
  const verificationExpired = Boolean(registrationToken) && !registrationCountdownActive;
  const emailVerificationMessage = registrationOtpError || (verificationExpired ? registrationVerificationExpired : '');

  // Registration counts down first to code expiry and then to form submission expiry.
  useEffect(() => {
    if (!registrationCountdownActive && !loginCountdownActive) return;
    const updateCountdowns = () => {
      setRegistrationSecondsRemaining(Math.max(0, Math.ceil((registrationDeadline.current - Date.now()) / 1000)));
      setLoginOtpTimer(Math.max(0, Math.ceil((loginDeadline.current - Date.now()) / 1000)));
    };
    const interval = window.setInterval(updateCountdowns, 1000);
    document.addEventListener('visibilitychange', updateCountdowns);
    return () => {
      window.clearInterval(interval);
      document.removeEventListener('visibilitychange', updateCountdowns);
    };
  }, [registrationCountdownActive, loginCountdownActive]);

  const formatTimer = (seconds) => {
    const m = Math.floor(seconds / 60).toString().padStart(2, '0');
    const s = (seconds % 60).toString().padStart(2, '0');
    return `${m}:${s}`;
  };

  const calculateAge = (dobString) => {
    if (!dobString) return 0;
    const birthDate = new Date(dobString);
    if (Number.isNaN(birthDate.getTime())) return 0;
    const today = new Date();
    let age = today.getFullYear() - birthDate.getFullYear();
    const m = today.getMonth() - birthDate.getMonth();
    if (m < 0 || (m === 0 && today.getDate() < birthDate.getDate())) {
      age--;
    }
    return age;
  };

  const getMaxDob = () => {
    const d = new Date();
    d.setFullYear(d.getFullYear() - 17);
    return d.toISOString().split('T')[0];
  };
  
  const { login, completeOtpLogin } = useAuth();
  const navigate = useNavigate();

  useEffect(() => { window.scrollTo(0, 0); }, [pathname]);

  const navigateForRole = (user) => {
    // After a 401, axios.js saves the current URL so we can redirect back after login
    const from = state?.from;
    const savedRedirect = from?.pathname ? from.pathname + (from.search || '') + (from.hash || '') : sessionStorage.getItem('redirectAfterLogin');
    if (savedRedirect) {
      sessionStorage.removeItem('redirectAfterLogin');
      if (savedRedirect.startsWith(`/${user.role?.toLowerCase()}/`)) {
        navigate(savedRedirect, { replace: true });
        return;
      }
    }
    if (user.role === 'STUDENT') navigate('/student/dashboard');
    else if (user.role === 'INCHARGE') navigate('/incharge/dashboard');
    else if (user.role === 'ADMIN') navigate('/admin/dashboard');
  };

  const handleLogin = async (e) => {
    e.preventDefault();
    if (loginRequest.current) return;
    loginRequest.current = true;
    setError('');
    setIsLoading(true);
    try {
      const result = await login(rollNumber, password);
      if (result.otpRequired) {
        setLoginChallenge(result);
        startLoginCountdown(result.otpExpiresInSeconds);
        setPassword('');
        setSuccess('A 6-digit verification code was sent to your registered email.');
      }
      else navigateForRole(result);
    } catch (err) {
      setError(err.response?.data?.message || 'Login failed. Please check your credentials.');
    } finally {
      loginRequest.current = false;
      setIsLoading(false);
    }
  };

  const verifyLoginOtp = async (event) => {
    event.preventDefault();
    if (loginRequest.current || signingIn) return;
    setError('');
    if (Date.now() >= loginDeadline.current) {
      setError('The OTP has expired. Please request a new OTP.');
      return;
    }
    loginRequest.current = true;
    setIsLoading(true);
    try {
      const user = await completeOtpLogin(loginChallenge.otpChallengeToken, loginOtp);
      // Leave the OTP form immediately, even while the dashboard chunk is loading.
      setSigningIn(true);
      setLoginChallenge(null);
      setSuccess('');
      navigateForRole(user);
    } catch (err) {
      setError(err.response?.data?.message || 'Verification could not be completed. Check your connection and try again.');
    } finally {
      loginRequest.current = false;
      setIsLoading(false);
    }
  };

  const resendLoginOtp = async () => {
    if (loginRequest.current) return;
    loginRequest.current = true;
    setError('');
    setIsLoading(true);
    try {
      const response = await api.post('/auth/login/resend-otp', { challengeToken: loginChallenge.otpChallengeToken });
      setLoginChallenge(current => ({ ...current, otpChallengeToken: response.data.challengeToken }));
      setLoginOtp('');
      startLoginCountdown(response.data.otpExpiresInSeconds);
      setSuccess('A new OTP was sent.');
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to resend OTP.');
    } finally {
      loginRequest.current = false;
      setIsLoading(false);
    }
  };

  const startLoginCountdown = (seconds = 300) => {
    loginDeadline.current = Date.now() + seconds * 1000;
    setLoginOtpTimer(seconds);
  };

  const startRegistrationCountdown = (seconds) => {
    registrationDeadline.current = Date.now() + seconds * 1000;
    setRegistrationSecondsRemaining(seconds);
  };

  const resetRegistrationVerification = (message = '') => {
    registrationDeadline.current = 0;
    setRegistrationSecondsRemaining(0);
    setRegistrationToken('');
    setRegistrationOtp('');
    setRegistrationOtpSent(false);
    setRegistrationOtpError(message);
  };

  const sendRegistrationOtp = async () => {
    if (registrationOtpAction || isLoading) return;
    setRegistrationOtpError('');
    const emailToVerify = registration.email ? registration.email.trim().toLowerCase() : '';
    if (!emailToVerify) {
      setRegistrationOtpError('Enter your email to receive a verification code.');
      return;
    }
    const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!emailPattern.test(emailToVerify)) {
      setRegistrationOtpError('Enter a valid email address.');
      return;
    }
    if (verificationExpired) resetRegistrationVerification();
    setRegistrationOtpAction('sending');
    try {
      const availability = await api.get('/auth/register/student/email-exists', {
        params: { email: emailToVerify }
      });
      if (availability.data?.exists) {
        setRegistrationOtpError('An account with this email already exists. Sign in or use another email.');
        return;
      }
      await api.post('/auth/registration-otp/send', { email: emailToVerify });
      setRegistrationOtp('');
      setRegistrationOtpSent(true);
      startRegistrationCountdown(300);
    } catch (err) {
      setRegistrationOtpError(err.response?.data?.message || 'Unable to send OTP.');
    } finally {
      setRegistrationOtpAction('');
    }
  };

  const verifyRegistrationOtp = async () => {
    if (registrationOtpAction || isLoading || registrationOtp.length !== 6) return;
    setRegistrationOtpError('');
    if (Date.now() >= registrationDeadline.current) {
      setRegistrationOtpError('This code has expired. Request a new code with Resend OTP.');
      return;
    }
    setRegistrationOtpAction('verifying');
    try {
      const result = await api.post('/auth/registration-otp/verify', {
        email: registration.email.trim().toLowerCase(),
        otp: registrationOtp
      });
      const { verificationToken, expiresInSeconds = 300 } = result.data;
      setRegistrationToken(verificationToken);
      startRegistrationCountdown(expiresInSeconds);
    } catch (err) {
      setRegistrationOtpError(err.response?.data?.message || 'Invalid or expired OTP.');
    } finally {
      setRegistrationOtpAction('');
    }
  };

  const updateRegistration = (event) => {
    const { name, value } = event.target;
    const nextValue = ['phoneNumber', 'parentPhoneNumber'].includes(name) ? normalizePhone(value) : name === 'rollNumber' ? value.toUpperCase() : value;
    if (name === 'email') resetRegistrationVerification();
    if (name === 'dob' && value) {
      const age = calculateAge(value);
      if (age < 17) {
        setError(`Student must be at least 17 years old to register. (Calculated age: ${age} ${age === 1 ? 'year' : 'years'})`);
      } else {
        if (error && error.includes('17 years')) setError('');
      }
    }
    setRegistration((current) => ({
      ...current,
      [name]: nextValue,
      ...(name === 'year' ? { semester: '' } : {}),
      ...(name === 'branch' ? { year: '', semester: '' } : {})
    }));
  };

  const handleRegistration = async (event) => {
    event.preventDefault();
    if (isLoading || registrationOtpAction) return;
    setError('');
    setSuccess('');
    if (registration.password !== registration.confirmPassword) {
      setError('Passwords do not match.');
      return;
    }
    if (registrationToken && Date.now() >= registrationDeadline.current) {
      resetRegistrationVerification(registrationVerificationExpired);
      registrationEmailInput.current?.focus();
      return;
    }
    if (!registrationVerified || !photo || !collegeId) {
      setError('Verify your email and upload your profile photo and college ID.');
      return;
    }
    if ([photo, collegeId].some(file => file.size > 2 * 1024 * 1024)) {
      setError('Each image must be no larger than 2 MB.');
      return;
    }
    if (!registration.dob) {
      setError('Date of birth is required.');
      return;
    }
    const age = calculateAge(registration.dob);
    if (age < 17) {
      setError(`Student must be at least 17 years old to register. (Calculated age: ${age} ${age === 1 ? 'year' : 'years'}). Please select a valid date of birth.`);
      return;
    }
    setIsLoading(true);
    try {
      setRollNumberStatus('checking');
      const candidate = registration.rollNumber.trim().toUpperCase();
      const availability = await api.get('/auth/register/student/roll-number-exists', { params: { rollNumber: candidate } });
      if (availability.data.exists) {
        setRollNumberStatus('exists');
        setError(`User with roll number ${candidate} already exists.`);
        return;
      }
      setRollNumberStatus('available');
      const { confirmPassword, ...payload } = registration;
      payload.year = Number(payload.year);
      payload.semester = Number(payload.semester);
      payload.emailVerificationToken = registrationToken;
      const formData = new FormData();
      formData.append('student', new Blob([JSON.stringify(payload)], { type: 'application/json' }));
      formData.append('photo', photo);
      formData.append('collegeId', collegeId);
      await api.post('/auth/register/student', formData);
      const studentId = registration.rollNumber.trim().toUpperCase();
      navigate('/login', { replace: true, state: { registeredRollNumber: studentId } });
    } catch (err) {
      const failure = err.response?.data;
      if (failure?.code === 'REGISTRATION_VERIFICATION_REQUIRED' ||
          failure?.message === 'Email verification expired. Request a new OTP.') {
        resetRegistrationVerification(failure.message);
        registrationEmailInput.current?.focus();
      } else {
        setError(failure?.message || 'Unable to create the account. Please try again.');
      }
    } finally {
      setIsLoading(false);
    }
  };

  const showFormLogo = isRegistering || (!loginChallenge && !signingIn);

  return (
    <div className="auth-page">
      <header className="auth-header">
        <div className="auth-container auth-header-inner">
          <Link to="/" className="auth-brand">
            <img src="/logo.jpg" alt="" width="44" height="44" />
            <span><strong>LBRCE</strong><small>College Transport</small></span>
          </Link>
          <Link to="/" className="auth-home"><ArrowLeft size={16} aria-hidden="true" /> Home</Link>
        </div>
      </header>

      <main className={`auth-container auth-layout${isRegistering ? ' auth-layout-register' : ''}`}>
        {!isRegistering && <aside className="auth-story" aria-label="LBRCE campus">
          <img className="auth-story-image" src={campusAerial} alt="Aerial view of the LBRCE campus in Mylavaram" width="1499" height="547" />
          <div className="auth-story-content">
            <p className="auth-story-label"><BusFront size={18} aria-hidden="true" /> LBRCE College Transport</p>
            <blockquote>A familiar route.<br /><em>A fresh start.</em></blockquote>
            <p className="auth-story-location"><MapPin size={16} aria-hidden="true" /> LBRCE campus, Mylavaram</p>
          </div>
        </aside>}

        <section className="auth-panel" aria-labelledby="auth-title">
          <div className="auth-panel-inner">
            <div className={showFormLogo ? 'auth-heading auth-heading-centered' : 'auth-heading'}>
              {showFormLogo && <img className="auth-form-logo" src="/logo.jpg" alt="LBRCE college logo" width="96" height="96" />}
              <h1 id="auth-title">{isRegistering ? 'Create your student account' : loginChallenge ? 'Verify your sign-in' : 'Sign in to your account'}</h1>
              {!loginChallenge && <p>{isRegistering ? 'Have your college ID and a profile photo ready.' : 'Access your LBRCE transport portal.'}</p>}
            </div>

        {error && (
          <div role="alert" className="mb-4 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-700">
            {error}
          </div>
        )}

        {success && <div role="status" className="mb-4 rounded-lg border border-green-200 bg-green-50 p-3 text-sm text-green-800">{success}</div>}

        {signingIn ? <p role="status" className="text-center text-sm text-blue-700">Opening your dashboard…</p> : loginChallenge ? <form onSubmit={verifyLoginOtp} className="space-y-5">
          <p className="text-sm text-gray-600">Verify the code sent to <strong>{loginChallenge.user?.email}</strong>.</p>
          <div className={`rounded-md border px-3 py-2 text-center text-sm font-medium ${loginOtpTimer > 0 ? 'border-amber-200 bg-amber-50 text-amber-800' : 'border-red-200 bg-red-50 text-red-700'}`}>
            {isLoading ? 'Processing your request…' : loginOtpTimer > 0 ? <>OTP expires in <span className="font-mono text-base">{formatTimer(loginOtpTimer)}</span></> : 'OTP expired. Request a new OTP.'}
          </div>
          <label htmlFor="loginOtp" className="sr-only">Email verification code</label>
          <input id="loginOtp" autoFocus required autoComplete="one-time-code" inputMode="numeric" pattern="[0-9]{6}" maxLength="6" className="input-field" placeholder="Enter 6-digit OTP" value={loginOtp} onChange={e=>setLoginOtp(e.target.value.replace(/\D/g,''))}/>
          <button type="submit" disabled={isLoading || loginOtp.length !== 6 || loginOtpTimer === 0} className="w-full btn-primary py-3 disabled:cursor-not-allowed disabled:opacity-60">{isLoading?'Verifying...':'Verify and Sign In'}</button>
          <button type="button" disabled={isLoading} onClick={resendLoginOtp} className="w-full text-sm text-blue-700 hover:text-blue-900 disabled:opacity-50">Resend OTP</button>
          <button type="button" disabled={isLoading} className="w-full text-sm text-blue-700" onClick={()=>{loginDeadline.current=0;setLoginChallenge(null);setLoginOtp('');setLoginOtpTimer(0);setError('');setSuccess('');}}>Back to sign in</button>
        </form> : !isRegistering ? <form onSubmit={handleLogin} className="space-y-5">
          <div>
            <label htmlFor="loginId" className="auth-field-label">Roll Number / User ID</label>
            <div className="auth-icon-field">
              <UserRound size={18} aria-hidden="true" />
              <input id="loginId" type="text" required autoComplete="username" className="input-field"
                placeholder="Enter your ID" value={rollNumber} onChange={e => setRollNumber(e.target.value)} />
            </div>
          </div>
          
          <div>
            <div className="auth-field-label flex items-center justify-between gap-2">
              <label htmlFor="loginPassword">Password</label>
              <button type="button" className="auth-text-link text-xs" onClick={() => alert('Please contact administrator to reset password.')}>
                Forgot Password?
              </button>
            </div>
            <div className="auth-icon-field auth-password-field">
              <LockKeyhole size={18} aria-hidden="true" />
              <input
                id="loginPassword"
                type={showPassword ? 'text' : 'password'}
                required
                autoComplete="current-password"
                className="input-field"
                placeholder="Enter your password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
              <button
                type="button"
                className="auth-password-toggle"
                aria-label={showPassword ? 'Hide password' : 'Show password'}
                onClick={() => setShowPassword(value => !value)}
              >
                {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </div>
          </div>

          <button
            type="submit"
            disabled={isLoading}
            className="auth-submit w-full btn-primary flex justify-center items-center gap-2"
          >
            {isLoading ? <><Loader2 className="animate-spin" size={20} aria-hidden="true" /> Checking sign-in…</> : <>Sign In <ArrowRight size={18} aria-hidden="true" /></>}
          </button>
          <p className="auth-switch">New student? <Link to="/signup" className="auth-text-link">Create Student Account</Link></p>
        </form> : <form onSubmit={handleRegistration} className="auth-register-form">
          <fieldset className="auth-form-section">
            <legend>Student details</legend>
            <div className="auth-form-grid">
            <div><label htmlFor="registerStudentId" className="block text-sm font-medium text-gray-700 mb-1">Student ID *</label><input id="registerStudentId" name="rollNumber" value={registration.rollNumber} onChange={updateRegistration} className={`input-field uppercase ${rollNumberStatus === 'exists' ? 'border-red-500 focus:ring-red-500' : ''}`} placeholder="e.g. 21761A0501" maxLength="30" aria-describedby="rollNumberStatus" required />{rollNumberStatus === 'exists' && <span id="rollNumberStatus" className="mt-1 block text-xs text-red-600">User with roll number {registration.rollNumber.trim().toUpperCase()} already exists.</span>}</div>
            <div><label htmlFor="registerName" className="block text-sm font-medium text-gray-700 mb-1">Full Name *</label><input id="registerName" name="name" value={registration.name} onChange={updateRegistration} className="input-field" placeholder="Student full name" maxLength="100" required /></div>
            <div className="auth-form-wide">
              <label htmlFor="registerEmail" className="block text-sm font-medium text-gray-700 mb-1">Email *</label>
              <div className="auth-verification-row">
                <input
                  id="registerEmail"
                  ref={registrationEmailInput}
                  type="email"
                  name="email"
                  value={registration.email}
                  onChange={updateRegistration}
                  autoComplete="email"
                  className="input-field"
                  placeholder="student@lbrce.ac.in"
                  maxLength="120"
                  required
                  readOnly={Boolean(registrationOtpAction || isLoading)}
                  aria-describedby={emailVerificationMessage ? 'registrationOtpError' : registrationVerified ? 'registrationVerified' : undefined}
                />
                {(!registrationOtpSent || verificationExpired) && <button
                  type="button"
                  onClick={sendRegistrationOtp}
                  disabled={isLoading || Boolean(registrationOtpAction)}
                  className="btn-primary auth-verify-button"
                >
                  {registrationOtpAction === 'sending' ? 'Sending code…' : verificationExpired ? 'Send new OTP' : 'Verify email'}
                </button>}
              </div>
              {!registrationToken && registrationOtpSent && (
                <div className="auth-otp-panel">
                  <label htmlFor="registrationOtp" className="auth-field-label">Email verification code (OTP)</label>
                  <p id="registrationOtpGuide" className="text-sm text-gray-600">Enter the 6-digit code sent to your email.</p>
                  <div className="auth-verification-row">
                    <input
                      id="registrationOtp"
                      autoComplete="one-time-code"
                      inputMode="numeric"
                      maxLength="6"
                      autoFocus
                      readOnly={Boolean(registrationOtpAction)}
                      value={registrationOtp}
                      onChange={e => setRegistrationOtp(e.target.value.replace(/\D/g, ''))}
                      onKeyDown={event => {
                        if (event.key === 'Enter') {
                          event.preventDefault();
                          verifyRegistrationOtp();
                        }
                      }}
                      aria-describedby={registrationOtpError ? 'registrationOtpGuide registrationOtpError' : 'registrationOtpGuide'}
                      className="input-field"
                      placeholder="6-digit code"
                    />
                    <button
                      type="button"
                      onClick={verifyRegistrationOtp}
                      disabled={isLoading || Boolean(registrationOtpAction) || registrationOtp.length !== 6 || !registrationCountdownActive}
                      className="btn-primary auth-verify-button"
                    >
                      {registrationOtpAction === 'verifying' ? 'Verifying…' : 'Verify OTP'}
                    </button>
                  </div>
                  <div className="auth-otp-actions">
                    {registrationCountdownActive ? (
                      <p className="auth-otp-expiry">Expires in <span className="font-mono">{formatTimer(registrationSecondsRemaining)}</span></p>
                    ) : (
                      <p className="auth-otp-expiry is-expired">Code expired</p>
                    )}
                    <button
                      type="button"
                      onClick={sendRegistrationOtp}
                      disabled={isLoading || Boolean(registrationOtpAction)}
                      className="auth-text-link auth-otp-resend"
                    >
                      {registrationOtpAction === 'sending' ? 'Sending code…' : 'Resend OTP'}
                    </button>
                  </div>
                </div>
              )}
              {emailVerificationMessage && <p id="registrationOtpError" role="alert" className="mt-2 text-sm text-red-700">{emailVerificationMessage}</p>}
              {registrationVerified && <>
                <p id="registrationVerified" role="status" className="auth-email-verified"><CheckCircle2 size={17} aria-hidden="true" /> Email verified</p>
                <p className="mt-1 text-sm text-gray-600">Submit within <span className="font-mono">{formatTimer(registrationSecondsRemaining)}</span>.</p>
              </>}
            </div>
            <div><label htmlFor="registerPhone" className="block text-sm font-medium text-gray-700 mb-1">Phone Number *</label><input id="registerPhone" type="tel" inputMode="numeric" name="phoneNumber" value={registration.phoneNumber} onChange={updateRegistration} className="input-field" placeholder="Exactly 10 digits" pattern="[0-9]{10}" minLength="10" maxLength="10" required /></div>
            <div>
              <label htmlFor="registerDob" className="block text-sm font-medium text-gray-700 mb-1">Date of Birth *</label>
              <input
                id="registerDob"
                type="date"
                name="dob"
                value={registration.dob}
                max={getMaxDob()}
                onChange={updateRegistration}
                className="input-field"
                required
              />
              {registration.dob && (
                <span className={`mt-1 block text-xs ${calculateAge(registration.dob) < 17 ? 'text-red-600 font-semibold' : 'text-gray-500'}`}>
                  Age: {calculateAge(registration.dob)} years {calculateAge(registration.dob) < 17 ? '(Minimum 17 years required)' : ''}
                </span>
              )}
            </div>
            <div><label htmlFor="registerGender" className="block text-sm font-medium text-gray-700 mb-1">Gender *</label><select id="registerGender" name="gender" value={registration.gender} onChange={updateRegistration} className="input-field" required><option value="">Select</option><option value="MALE">Male</option><option value="FEMALE">Female</option><option value="OTHER">Other</option></select></div>
            <div><label htmlFor="registerBloodGroup" className="block text-sm font-medium text-gray-700 mb-1">Blood Group *</label><select id="registerBloodGroup" name="bloodGroup" value={registration.bloodGroup} onChange={updateRegistration} className="input-field" required><option value="">Select</option>{['A+','A-','B+','B-','AB+','AB-','O+','O-'].map(value => <option key={value}>{value}</option>)}</select></div>
            </div>
          </fieldset>
          <fieldset className="auth-form-section">
            <legend>Academic details</legend>
            <div className="auth-form-grid auth-form-grid-three">
            <div><label htmlFor="registerBranch" className="block text-sm font-medium text-gray-700 mb-1">Department *</label><select id="registerBranch" name="branch" value={registration.branch} onChange={updateRegistration} className="input-field" required><option value="">Select department</option>{DEPARTMENTS.map(value=><option key={value} value={value}>{value}</option>)}</select></div>
              <div><label htmlFor="registerYear" className="block text-sm font-medium text-gray-700 mb-1">Year *</label><select id="registerYear" name="year" value={registration.year} onChange={updateRegistration} className="input-field" disabled={!registration.branch} required><option value="">Select</option>{yearsForDepartment(registration.branch).map(value => <option key={value} value={value}>{value}</option>)}</select></div>
              <div><label htmlFor="registerSemester" className="block text-sm font-medium text-gray-700 mb-1">Semester *</label><select id="registerSemester" name="semester" value={registration.semester} onChange={updateRegistration} className="input-field" disabled={!registration.year} required><option value="">Select</option>{semestersForYear(registration.year).map(value => <option key={value} value={value}>{value}</option>)}</select></div>
            </div>
          </fieldset>
          <fieldset className="auth-form-section">
            <legend>Guardian and address</legend>
            <div className="auth-form-grid">
            <div><label htmlFor="registerParentName" className="block text-sm font-medium text-gray-700 mb-1">Parent / Guardian Name *</label><input id="registerParentName" name="parentName" value={registration.parentName} onChange={updateRegistration} className="input-field" maxLength="100" required /></div>
            <div><label htmlFor="registerParentPhone" className="block text-sm font-medium text-gray-700 mb-1">Parent Phone Number *</label><input id="registerParentPhone" type="tel" inputMode="numeric" name="parentPhoneNumber" value={registration.parentPhoneNumber} onChange={updateRegistration} className="input-field" pattern="[0-9]{10}" minLength="10" maxLength="10" placeholder="Exactly 10 digits" required /></div>
            <div className="auth-form-wide"><label htmlFor="registerAddress" className="block text-sm font-medium text-gray-700 mb-1">Residential Address *</label><textarea id="registerAddress" name="address" value={registration.address} onChange={updateRegistration} className="input-field min-h-24" maxLength="500" required /></div>
            </div>
          </fieldset>
          <fieldset className="auth-form-section">
            <legend>Documents</legend>
            <div className="auth-form-grid">
            <label className="auth-upload">
              Student photo *
              <input required type="file" accept="image/jpeg,image/png" className="input-field mt-1"
                onChange={event => setPhoto(event.target.files?.[0] || null)} />
              <span className="mt-1 block text-xs text-gray-500">JPEG or PNG, up to 2 MB. Used on your profile and bus pass.</span>
            </label>
            <label className="auth-upload">
              College ID card *
              <input required type="file" accept="image/jpeg,image/png" className="input-field mt-1"
                onChange={event => setCollegeId(event.target.files?.[0] || null)} />
              <span className="mt-1 block text-xs text-gray-500">JPEG or PNG, up to 2 MB and 8 megapixels. Staff review this card with your bus application.</span>
            </label>
            </div>
          </fieldset>
          <fieldset className="auth-form-section">
            <legend>Password</legend>
            <div className="auth-form-grid">
            <div><label htmlFor="registerPassword" className="block text-sm font-medium text-gray-700 mb-1">Password *</label><input id="registerPassword" type={showPassword ? 'text' : 'password'} name="password" value={registration.password} onChange={updateRegistration} className="input-field" minLength="8" maxLength="72" pattern={PASSWORD_PATTERN} title={PASSWORD_HELP} autoComplete="new-password" required /><span className="mt-1 block text-xs text-gray-500">{PASSWORD_HELP}</span></div>
            <div><label htmlFor="registerConfirmPassword" className="block text-sm font-medium text-gray-700 mb-1">Confirm Password *</label><input id="registerConfirmPassword" type={showPassword ? 'text' : 'password'} name="confirmPassword" value={registration.confirmPassword} onChange={updateRegistration} className="input-field" minLength="8" maxLength="72" pattern={PASSWORD_PATTERN} title={PASSWORD_HELP} autoComplete="new-password" required /></div>
            </div>
            <label className="mt-3 flex items-center gap-2 text-sm text-gray-600"><input type="checkbox" checked={showPassword} onChange={() => setShowPassword(value => !value)} /> Show passwords</label>
          </fieldset>
          <div className="auth-form-actions">
            {!registrationVerified && <p className="text-sm text-gray-600"><a href="#registerEmail" className="auth-text-link">Verify your email</a> to create your account.</p>}
            <button type="submit" disabled={isLoading || !registrationVerified || !photo || !collegeId || Boolean(registrationOtpAction)} className="auth-submit w-full btn-primary flex justify-center items-center gap-2 disabled:cursor-not-allowed disabled:opacity-60">{isLoading ? <><Loader2 className="animate-spin" size={20} aria-hidden="true" /> Creating account…</> : <><UserPlus size={18} aria-hidden="true" /> Create Account</>}</button>
            <p className="auth-switch">Already registered? <Link to="/login" className="auth-text-link">Back to sign in</Link></p>
          </div>
        </form>}
          </div>
        </section>
      </main>
    </div>
  );
};

export default Login;
