import { useState, type FormEvent, type ReactNode } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../features/auth/AuthContext';
import { Button, InlineError, SelectInput, TextInput } from '../components/ui';
import { ApiError } from '../services/http';
import { browserTimezone, COMMON_TIMEZONES } from '../utils/format';

function AuthCard({ title, subtitle, children, footer }: { title: string; subtitle?: string; children: ReactNode; footer?: ReactNode }) {
  return (
    <div className="auth-page">
      <div className="auth-panel">
        <div className="auth-brand">
          <span className="brand-mark" aria-hidden="true">
            ▲
          </span>
          <span>AssetProof</span>
        </div>
        <h1>{title}</h1>
        {subtitle && <p className="auth-subtitle">{subtitle}</p>}
        {children}
        {footer && <div className="auth-footer">{footer}</div>}
      </div>
      <aside className="auth-aside" aria-hidden="true">
        <h2>Every asset, every inspection, on record.</h2>
        <ul>
          <li>Recurring maintenance that creates its own work orders</li>
          <li>Technician submissions with manager sign-off</li>
          <li>Full service history for every piece of equipment</li>
          <li>Ask Claude to do it for you through MCP</li>
        </ul>
      </aside>
    </div>
  );
}

const PASSWORD_HINT = 'At least 8 characters with a letter and a number';

function passwordProblem(password: string): string | undefined {
  if (password.length < 8) return 'Use at least 8 characters';
  if (!/[A-Za-z]/.test(password) || !/\d/.test(password)) return 'Include at least one letter and one number';
  return undefined;
}

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const user = await login(email.trim(), password);
      const from = (location.state as { from?: string } | null)?.from;
      navigate(user.mustChangePassword ? '/change-password' : from || '/', { replace: true });
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthCard
      title="Sign in"
      subtitle="Welcome back. Sign in to manage your equipment."
      footer={
        <>
          New organisation? <Link to="/register">Register here</Link>
        </>
      }
    >
      <form onSubmit={onSubmit} noValidate className="form-stack">
        <TextInput label="Email" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <TextInput
          label="Password"
          type="password"
          autoComplete="current-password"
          required
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
        <InlineError error={error} />
        <Button type="submit" variant="primary" loading={busy} disabled={!email || !password} className="btn-block">
          Sign in
        </Button>
      </form>
    </AuthCard>
  );
}

export function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();
  const [form, setForm] = useState({
    organisationName: '',
    adminName: '',
    adminEmail: '',
    password: '',
    confirm: '',
    country: 'India',
    timezone: browserTimezone(),
  });
  const [touched, setTouched] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value });

  const fieldErrors = error instanceof ApiError ? error.fieldErrors() : {};
  const pwProblem = touched ? passwordProblem(form.password) : undefined;
  const confirmProblem = touched && form.confirm !== form.password ? 'Passwords do not match' : undefined;
  const timezones = COMMON_TIMEZONES.includes(form.timezone) ? COMMON_TIMEZONES : [form.timezone, ...COMMON_TIMEZONES];

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setTouched(true);
    if (passwordProblem(form.password) || form.password !== form.confirm) return;
    setBusy(true);
    setError(null);
    try {
      await register({
        organisationName: form.organisationName.trim(),
        adminName: form.adminName.trim(),
        adminEmail: form.adminEmail.trim(),
        password: form.password,
        country: form.country.trim(),
        timezone: form.timezone,
      });
      navigate('/', { replace: true });
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthCard
      title="Register your organisation"
      subtitle="Create your AssetProof account. You will be the organisation's Admin."
      footer={
        <>
          Already registered? <Link to="/login">Sign in</Link>
        </>
      }
    >
      <form onSubmit={onSubmit} noValidate className="form-stack">
        <TextInput label="Organisation name" required value={form.organisationName} onChange={set('organisationName')} error={fieldErrors.organisationName} maxLength={150} />
        <div className="form-row">
          <TextInput label="Your name" required value={form.adminName} onChange={set('adminName')} error={fieldErrors.adminName} maxLength={150} />
          <TextInput label="Email" type="email" required value={form.adminEmail} onChange={set('adminEmail')} error={fieldErrors.adminEmail} autoComplete="email" />
        </div>
        <div className="form-row">
          <TextInput label="Password" type="password" required value={form.password} onChange={set('password')} error={pwProblem} hint={PASSWORD_HINT} autoComplete="new-password" />
          <TextInput label="Confirm password" type="password" required value={form.confirm} onChange={set('confirm')} error={confirmProblem} autoComplete="new-password" />
        </div>
        <div className="form-row">
          <TextInput label="Country" required value={form.country} onChange={set('country')} error={fieldErrors.country} />
          <SelectInput label="Time zone" required value={form.timezone} onChange={set('timezone')} options={timezones.map((t) => ({ value: t, label: t }))} />
        </div>
        <InlineError error={error} />
        <Button
          type="submit"
          variant="primary"
          loading={busy}
          className="btn-block"
          disabled={!form.organisationName || !form.adminName || !form.adminEmail || !form.password}
        >
          Create organisation
        </Button>
      </form>
    </AuthCard>
  );
}

export function ChangePasswordPage() {
  const { user, changePassword, logout } = useAuth();
  const navigate = useNavigate();
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [confirm, setConfirm] = useState('');
  const [touched, setTouched] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const forced = !!user?.mustChangePassword;

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setTouched(true);
    if (passwordProblem(next) || next !== confirm) return;
    setBusy(true);
    setError(null);
    try {
      await changePassword(current, next);
      navigate('/', { replace: true });
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthCard
      title={forced ? 'Set your own password' : 'Change password'}
      subtitle={
        forced
          ? 'You signed in with a temporary password from your Admin. Choose a new password to continue.'
          : 'Changing your password signs you out on other devices.'
      }
      footer={
        <button type="button" className="link-button" onClick={() => void logout()}>
          Sign out instead
        </button>
      }
    >
      <form onSubmit={onSubmit} noValidate className="form-stack">
        <TextInput
          label={forced ? 'Temporary password' : 'Current password'}
          type="password"
          required
          value={current}
          onChange={(e) => setCurrent(e.target.value)}
          autoComplete="current-password"
        />
        <TextInput
          label="New password"
          type="password"
          required
          value={next}
          onChange={(e) => setNext(e.target.value)}
          error={touched ? passwordProblem(next) : undefined}
          hint={PASSWORD_HINT}
          autoComplete="new-password"
        />
        <TextInput
          label="Confirm new password"
          type="password"
          required
          value={confirm}
          onChange={(e) => setConfirm(e.target.value)}
          error={touched && confirm !== next ? 'Passwords do not match' : undefined}
          autoComplete="new-password"
        />
        <InlineError error={error} />
        <Button type="submit" variant="primary" loading={busy} disabled={!current || !next} className="btn-block">
          Save new password
        </Button>
      </form>
    </AuthCard>
  );
}
