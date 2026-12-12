import { useState } from 'react';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { userApi } from '../services/api';
import { ApiError } from '../services/http';
import { useCurrentUser } from '../features/auth/AuthContext';
import { useDebounced, useLocations } from '../hooks/useData';
import { Badge, Button, Card, ConfirmDialog, EmptyState, ErrorState, InlineError, Loading, Modal, PageHeader, Pagination, SelectInput, TextInput } from '../components/ui';
import { useToast } from '../components/Toast';
import { ROLE_LABELS } from '../utils/permissions';
import { formatDateTime } from '../utils/format';
import type { Role, User } from '../types/api';

const ROLES: Role[] = ['ADMIN', 'MANAGER', 'TECHNICIAN', 'VIEWER'];

function TemporaryPasswordNotice({ email, password, onClose }: { email: string; password: string; onClose: () => void }) {
  const [copied, setCopied] = useState(false);
  return (
    <Modal open title="Temporary password" onClose={onClose} footer={<Button variant="primary" onClick={onClose}>Done</Button>}>
      <p>
        Give this temporary password to <strong>{email}</strong> through a secure channel. It is shown only once. They must choose
        their own password when they first sign in.
      </p>
      <div className="secret-box">
        <code>{password}</code>
        <Button
          size="sm"
          onClick={() => {
            void navigator.clipboard?.writeText(password).then(() => setCopied(true));
          }}
        >
          {copied ? 'Copied' : 'Copy'}
        </Button>
      </div>
    </Modal>
  );
}

function UserModal({ user, onClose, onTempPassword }: { user?: User; onClose: () => void; onTempPassword: (email: string, pw: string) => void }) {
  const queryClient = useQueryClient();
  const locations = useLocations();
  const [form, setForm] = useState({
    fullName: user?.fullName ?? '',
    email: user?.email ?? '',
    role: (user?.role ?? 'TECHNICIAN') as Role,
    temporaryPassword: '',
    locationIds: user?.locationIds ?? ([] as string[]),
  });
  const mutation = useMutation({
    mutationFn: async () => {
      if (!user) {
        const created = await userApi.create({
          fullName: form.fullName.trim(),
          email: form.email.trim(),
          role: form.role,
          temporaryPassword: form.temporaryPassword || undefined,
          locationIds: form.role === 'ADMIN' ? [] : form.locationIds,
        });
        onTempPassword(created.user.email, created.temporaryPassword);
        return;
      }
      if (user.fullName !== form.fullName.trim() || user.role !== form.role) {
        await userApi.update(user.id, { fullName: form.fullName.trim(), role: form.role });
      }
      if (form.role !== 'ADMIN' && [...form.locationIds].sort().join() !== [...user.locationIds].sort().join()) {
        await userApi.setLocations(user.id, form.locationIds);
      }
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['users'] });
      void queryClient.invalidateQueries({ queryKey: ['technicians'] });
      onClose();
    },
  });
  const errors = mutation.error instanceof ApiError ? mutation.error.fieldErrors() : {};
  const toggleLocation = (id: string) =>
    setForm((f) => ({ ...f, locationIds: f.locationIds.includes(id) ? f.locationIds.filter((x) => x !== id) : [...f.locationIds, id] }));
  const needsLocations = form.role !== 'ADMIN';

  return (
    <Modal
      open
      title={user ? `Edit ${user.fullName}` : 'Add user'}
      onClose={onClose}
      wide
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" loading={mutation.isPending} onClick={() => mutation.mutate()} disabled={!form.fullName.trim() || !form.email.trim()}>
            {user ? 'Save changes' : 'Create user'}
          </Button>
        </>
      }
    >
      <div className="form-stack">
        <div className="form-row">
          <TextInput label="Full name" required value={form.fullName} maxLength={150} onChange={(e) => setForm({ ...form, fullName: e.target.value })} error={errors.fullName} />
          <TextInput label="Email" type="email" required value={form.email} disabled={!!user} onChange={(e) => setForm({ ...form, email: e.target.value })} error={errors.email} />
        </div>
        <div className="form-row">
          <SelectInput label="Role" required value={form.role} onChange={(e) => setForm({ ...form, role: e.target.value as Role })} options={ROLES.map((r) => ({ value: r, label: ROLE_LABELS[r] }))} />
          {!user && (
            <TextInput
              label="Temporary password"
              value={form.temporaryPassword}
              onChange={(e) => setForm({ ...form, temporaryPassword: e.target.value })}
              hint="Leave blank to generate one. The user must change it at first sign-in."
              autoComplete="new-password"
            />
          )}
        </div>
        {needsLocations ? (
          <fieldset className="checkbox-group">
            <legend>Location access</legend>
            {locations.data?.length === 0 && <p className="hint">Create a location first.</p>}
            {locations.data?.map((l) => (
              <label key={l.id} className="checkbox">
                <input type="checkbox" checked={form.locationIds.includes(l.id)} onChange={() => toggleLocation(l.id)} />
                {l.name}
              </label>
            ))}
            {form.locationIds.length === 0 && <small className="hint">Without a location this user cannot see any assets or work.</small>}
          </fieldset>
        ) : (
          <p className="hint">Admins have access to every location in the organisation.</p>
        )}
        <InlineError error={mutation.error} />
      </div>
    </Modal>
  );
}

/** User management (SRS 12.2 User Management, FR-004). Admin only. */
export function UsersPage() {
  const me = useCurrentUser();
  const notify = useToast();
  const queryClient = useQueryClient();
  const locations = useLocations();
  const [search, setSearch] = useState('');
  const debounced = useDebounced(search);
  const [role, setRole] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<User | 'new' | null>(null);
  const [temp, setTemp] = useState<{ email: string; password: string } | null>(null);
  const [confirm, setConfirm] = useState<{ user: User; action: 'deactivate' | 'reactivate' | 'reset' } | null>(null);

  const query = useQuery({
    queryKey: ['users', { search: debounced, role, status, page }],
    queryFn: () => userApi.list({ search: debounced || undefined, role: (role || undefined) as Role | undefined, status: (status || undefined) as User['status'] | undefined, page, size: 20 }),
    placeholderData: keepPreviousData,
  });
  const action = useMutation({
    mutationFn: async (c: NonNullable<typeof confirm>) => {
      if (c.action === 'reset') {
        const r = await userApi.resetPassword(c.user.id);
        setTemp({ email: r.user.email, password: r.temporaryPassword });
      } else {
        await userApi.setStatus(c.user.id, c.action === 'deactivate' ? 'DEACTIVATED' : 'ACTIVE');
        notify(c.action === 'deactivate' ? 'User deactivated' : 'User reactivated');
      }
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['users'] });
      setConfirm(null);
    },
  });
  const locationName = (id: string) => locations.data?.find((l) => l.id === id)?.name ?? '…';

  return (
    <>
      <PageHeader
        title="Users"
        subtitle="People in your organisation, their roles and location access"
        actions={
          <Button variant="primary" onClick={() => setEditing('new')}>
            + Add user
          </Button>
        }
      />
      <Card>
        <div className="filters">
          <input type="search" className="filter-search" placeholder="Search name or email" aria-label="Search users" value={search} onChange={(e) => { setSearch(e.target.value); setPage(0); }} />
          <select aria-label="Role" value={role} onChange={(e) => { setRole(e.target.value); setPage(0); }}>
            <option value="">All roles</option>
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {ROLE_LABELS[r]}
              </option>
            ))}
          </select>
          <select aria-label="Status" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">Any status</option>
            <option value="ACTIVE">Active</option>
            <option value="DEACTIVATED">Deactivated</option>
          </select>
        </div>
        {query.isLoading ? (
          <Loading />
        ) : query.error ? (
          <ErrorState error={query.error} onRetry={() => void query.refetch()} />
        ) : query.data && query.data.items.length > 0 ? (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th scope="col">Name</th>
                    <th scope="col">Role</th>
                    <th scope="col">Locations</th>
                    <th scope="col">Status</th>
                    <th scope="col">Last sign-in</th>
                    <th scope="col"><span className="sr-only">Actions</span></th>
                  </tr>
                </thead>
                <tbody>
                  {query.data.items.map((u) => (
                    <tr key={u.id} className={u.status === 'DEACTIVATED' ? 'row-muted' : undefined}>
                      <td>
                        <strong>{u.fullName}</strong>
                        {u.id === me.id && <span className="muted"> (you)</span>}
                        <div className="cell-sub">{u.email}</div>
                      </td>
                      <td>{ROLE_LABELS[u.role]}</td>
                      <td>{u.role === 'ADMIN' ? <span className="muted">All locations</span> : u.locationIds.length ? u.locationIds.map(locationName).join(', ') : <span className="muted">None</span>}</td>
                      <td>
                        {u.status === 'DEACTIVATED' ? <Badge tone="muted">Deactivated</Badge> : u.mustChangePassword ? <Badge tone="warning">Awaiting first sign-in</Badge> : <Badge tone="success">Active</Badge>}
                      </td>
                      <td className="nowrap">{u.lastLoginAt ? formatDateTime(u.lastLoginAt) : '—'}</td>
                      <td className="row-actions">
                        <Button size="sm" variant="ghost" onClick={() => setEditing(u)}>
                          Edit
                        </Button>
                        <Button size="sm" variant="ghost" onClick={() => setConfirm({ user: u, action: 'reset' })} disabled={u.status === 'DEACTIVATED'}>
                          Reset password
                        </Button>
                        {u.id !== me.id &&
                          (u.status === 'DEACTIVATED' ? (
                            <Button size="sm" onClick={() => setConfirm({ user: u, action: 'reactivate' })}>
                              Reactivate
                            </Button>
                          ) : (
                            <Button size="sm" variant="danger" onClick={() => setConfirm({ user: u, action: 'deactivate' })}>
                              Deactivate
                            </Button>
                          ))}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={query.data.page} totalPages={query.data.totalPages} totalItems={query.data.totalItems} onChange={setPage} />
          </>
        ) : (
          <EmptyState title="No users found" />
        )}
      </Card>
      {editing && <UserModal user={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)} onTempPassword={(email, password) => setTemp({ email, password })} />}
      {temp && <TemporaryPasswordNotice email={temp.email} password={temp.password} onClose={() => setTemp(null)} />}
      {confirm && (
        <ConfirmDialog
          open
          title={confirm.action === 'reset' ? 'Reset password' : confirm.action === 'deactivate' ? 'Deactivate user' : 'Reactivate user'}
          message={
            confirm.action === 'reset'
              ? `${confirm.user.fullName} will be signed out everywhere and must sign in with a new temporary password.`
              : confirm.action === 'deactivate'
                ? `${confirm.user.fullName} will be signed out and can no longer sign in. Their work history is kept.`
                : `${confirm.user.fullName} will be able to sign in again.`
          }
          confirmLabel={confirm.action === 'reset' ? 'Issue temporary password' : confirm.action === 'deactivate' ? 'Deactivate' : 'Reactivate'}
          danger={confirm.action === 'deactivate'}
          loading={action.isPending}
          error={action.error}
          onConfirm={() => action.mutate(confirm)}
          onClose={() => {
            setConfirm(null);
            action.reset();
          }}
        />
      )}
    </>
  );
}
