import {
  useEffect,
  useId,
  useRef,
  type ButtonHTMLAttributes,
  type InputHTMLAttributes,
  type ReactNode,
  type SelectHTMLAttributes,
  type TextareaHTMLAttributes,
} from 'react';
import type { AssetStatus, Priority, WorkOrderStatus } from '../types/api';
import { humanize, STATUS_LABELS } from '../utils/format';
import { ApiError } from '../services/http';

// ------------------------------------------------------------------ buttons

type Variant = 'primary' | 'secondary' | 'danger' | 'ghost';

export function Button({
  variant = 'secondary',
  loading = false,
  size,
  children,
  disabled,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant; loading?: boolean; size?: 'sm' }) {
  return (
    <button
      type="button"
      {...rest}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      className={`btn btn-${variant}${size ? ' btn-sm' : ''}${rest.className ? ' ' + rest.className : ''}`}
    >
      {loading && <span className="spinner spinner-inline" aria-hidden="true" />}
      {children}
    </button>
  );
}

// ------------------------------------------------------------------ badges

const statusTone: Record<WorkOrderStatus, string> = {
  OPEN: 'neutral',
  ASSIGNED: 'info',
  IN_PROGRESS: 'progress',
  ON_HOLD: 'warning',
  SUBMITTED: 'review',
  COMPLETED: 'success',
  CANCELLED: 'muted',
};

export function StatusBadge({ status }: { status: WorkOrderStatus }) {
  return <span className={`badge badge-${statusTone[status]}`}>{STATUS_LABELS[status]}</span>;
}

export function OverdueBadge() {
  return <span className="badge badge-danger">Overdue</span>;
}

const priorityTone: Record<Priority, string> = { LOW: 'muted', MEDIUM: 'neutral', HIGH: 'warning', CRITICAL: 'danger' };

export function PriorityBadge({ priority }: { priority: Priority }) {
  return (
    <span className={`badge badge-outline badge-${priorityTone[priority]}`}>
      <span className="dot" aria-hidden="true" />
      {humanize(priority)}
    </span>
  );
}

const assetTone: Record<AssetStatus, string> = { ACTIVE: 'success', DEACTIVATED: 'warning', RETIRED: 'muted' };

export function AssetStatusBadge({ status }: { status: AssetStatus }) {
  return <span className={`badge badge-${assetTone[status]}`}>{humanize(status)}</span>;
}

export function Badge({ tone = 'neutral', children }: { tone?: string; children: ReactNode }) {
  return <span className={`badge badge-${tone}`}>{children}</span>;
}

// ------------------------------------------------------------------ page states

export function Loading({ label = 'Loading…' }: { label?: string }) {
  return (
    <div className="state state-loading" role="status">
      <span className="spinner" aria-hidden="true" />
      <span>{label}</span>
    </div>
  );
}

export function EmptyState({ title, message, action }: { title: string; message?: string; action?: ReactNode }) {
  return (
    <div className="state state-empty">
      <div className="state-icon" aria-hidden="true">
        ○
      </div>
      <h3>{title}</h3>
      {message && <p>{message}</p>}
      {action}
    </div>
  );
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const e = error instanceof ApiError ? error : null;
  const title =
    e?.status === 403
      ? 'You do not have access to this'
      : e?.status === 404
        ? 'Not found'
        : e?.status === 0
          ? 'Cannot reach the server'
          : 'Something went wrong';
  return (
    <div className="state state-error" role="alert">
      <h3>{title}</h3>
      <p>{e?.message ?? 'An unexpected error occurred.'}</p>
      {onRetry && e?.status !== 403 && e?.status !== 404 && (
        <Button onClick={onRetry}>Try again</Button>
      )}
    </div>
  );
}

export function InlineError({ error }: { error: unknown }) {
  if (!error) return null;
  const message = error instanceof Error ? error.message : 'Something went wrong';
  const details = error instanceof ApiError ? error.details : [];
  return (
    <div className="alert alert-error" role="alert">
      <strong>{message}</strong>
      {details.length > 0 && (
        <ul>
          {details.map((d) => (
            <li key={d.field + d.message}>
              {humanize(d.field)}: {d.message}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// ------------------------------------------------------------------ layout pieces

export function PageHeader({
  title,
  subtitle,
  actions,
  breadcrumb,
}: {
  title: ReactNode;
  subtitle?: ReactNode;
  actions?: ReactNode;
  breadcrumb?: ReactNode;
}) {
  return (
    <header className="page-header">
      <div>
        {breadcrumb && <div className="breadcrumb">{breadcrumb}</div>}
        <h1>{title}</h1>
        {subtitle && <p className="page-subtitle">{subtitle}</p>}
      </div>
      {actions && <div className="page-actions">{actions}</div>}
    </header>
  );
}

export function Card({ title, actions, children, className }: { title?: ReactNode; actions?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={`card${className ? ' ' + className : ''}`}>
      {(title || actions) && (
        <div className="card-header">
          {title && <h2>{title}</h2>}
          {actions && <div className="card-actions">{actions}</div>}
        </div>
      )}
      <div className="card-body">{children}</div>
    </section>
  );
}

export function Pagination({
  page,
  totalPages,
  totalItems,
  onChange,
}: {
  page: number;
  totalPages: number;
  totalItems: number;
  onChange: (page: number) => void;
}) {
  if (totalPages <= 1) return <div className="pagination-summary">{totalItems} result{totalItems === 1 ? '' : 's'}</div>;
  return (
    <nav className="pagination" aria-label="Pagination">
      <span className="pagination-summary">
        {totalItems} results · page {page + 1} of {totalPages}
      </span>
      <Button size="sm" onClick={() => onChange(page - 1)} disabled={page <= 0}>
        Previous
      </Button>
      <Button size="sm" onClick={() => onChange(page + 1)} disabled={page >= totalPages - 1}>
        Next
      </Button>
    </nav>
  );
}

export function DetailList({ items }: { items: { label: string; value: ReactNode }[] }) {
  return (
    <dl className="detail-list">
      {items.map((i) => (
        <div key={i.label}>
          <dt>{i.label}</dt>
          <dd>{i.value === undefined || i.value === null || i.value === '' ? '—' : i.value}</dd>
        </div>
      ))}
    </dl>
  );
}

// ------------------------------------------------------------------ form fields

export function Field({
  label,
  error,
  hint,
  required,
  children,
  htmlFor,
}: {
  label: string;
  error?: string;
  hint?: string;
  required?: boolean;
  children: ReactNode;
  htmlFor?: string;
}) {
  return (
    <div className={`field${error ? ' field-invalid' : ''}`}>
      <label htmlFor={htmlFor}>
        {label}
        {required && <span className="required" aria-hidden="true"> *</span>}
      </label>
      {children}
      {hint && !error && <small className="hint">{hint}</small>}
      {error && <small className="field-error">{error}</small>}
    </div>
  );
}

export function TextInput({ label, error, hint, ...rest }: InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string; hint?: string }) {
  const id = useId();
  return (
    <Field label={label} error={error} hint={hint} required={rest.required} htmlFor={id}>
      <input id={id} {...rest} aria-invalid={!!error || undefined} />
    </Field>
  );
}

export function TextArea({ label, error, hint, ...rest }: TextareaHTMLAttributes<HTMLTextAreaElement> & { label: string; error?: string; hint?: string }) {
  const id = useId();
  return (
    <Field label={label} error={error} hint={hint} required={rest.required} htmlFor={id}>
      <textarea id={id} rows={3} {...rest} aria-invalid={!!error || undefined} />
    </Field>
  );
}

export function SelectInput({
  label,
  error,
  hint,
  options,
  placeholder,
  ...rest
}: SelectHTMLAttributes<HTMLSelectElement> & {
  label: string;
  error?: string;
  hint?: string;
  placeholder?: string;
  options: { value: string; label: string }[];
}) {
  const id = useId();
  return (
    <Field label={label} error={error} hint={hint} required={rest.required} htmlFor={id}>
      <select id={id} {...rest} aria-invalid={!!error || undefined}>
        {placeholder !== undefined && <option value="">{placeholder}</option>}
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </Field>
  );
}

// ------------------------------------------------------------------ modal

export function Modal({
  title,
  open,
  onClose,
  children,
  footer,
  wide,
}: {
  title: string;
  open: boolean;
  onClose: () => void;
  children: ReactNode;
  footer?: ReactNode;
  wide?: boolean;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;
  // Focus is moved into the dialog only when it opens (not on every re-render) and restored on close.
  useEffect(() => {
    if (!open) return;
    const previouslyFocused = document.activeElement as HTMLElement | null;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onCloseRef.current();
    };
    document.addEventListener('keydown', onKey);
    const first = ref.current?.querySelector<HTMLElement>('input, select, textarea, button:not(.modal-close)');
    first?.focus();
    return () => {
      document.removeEventListener('keydown', onKey);
      previouslyFocused?.focus?.();
    };
  }, [open]);
  if (!open) return null;
  return (
    <div className="modal-backdrop" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className={`modal${wide ? ' modal-wide' : ''}`} role="dialog" aria-modal="true" aria-label={title} ref={ref}>
        <div className="modal-header">
          <h2>{title}</h2>
          <button type="button" className="modal-close" onClick={onClose} aria-label="Close">
            ×
          </button>
        </div>
        <div className="modal-body">{children}</div>
        {footer && <div className="modal-footer">{footer}</div>}
      </div>
    </div>
  );
}

export function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel,
  danger,
  loading,
  error,
  onConfirm,
  onClose,
  children,
}: {
  open: boolean;
  title: string;
  message: ReactNode;
  confirmLabel: string;
  danger?: boolean;
  loading?: boolean;
  error?: unknown;
  onConfirm: () => void;
  onClose: () => void;
  children?: ReactNode;
}) {
  return (
    <Modal
      open={open}
      title={title}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant={danger ? 'danger' : 'primary'} onClick={onConfirm} loading={loading}>
            {confirmLabel}
          </Button>
        </>
      }
    >
      <p>{message}</p>
      {children}
      <InlineError error={error} />
    </Modal>
  );
}
