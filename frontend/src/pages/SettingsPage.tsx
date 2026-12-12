import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { authApi, organisationApi } from '../services/api';
import { API_BASE_URL } from '../services/http';
import { useAuth, useCurrentUser } from '../features/auth/AuthContext';
import { Button, Card, ConfirmDialog, DetailList, ErrorState, InlineError, Loading, PageHeader, SelectInput, TextInput } from '../components/ui';
import { useToast } from '../components/Toast';
import { can, ROLE_LABELS } from '../utils/permissions';
import { COMMON_TIMEZONES, formatDateTime } from '../utils/format';

function OrganisationCard() {
  const user = useCurrentUser();
  const { refresh } = useAuth();
  const notify = useToast();
  const queryClient = useQueryClient();
  const org = useQuery({ queryKey: ['organisation'], queryFn: organisationApi.get });
  const [form, setForm] = useState<{ name: string; country: string; timezone: string } | null>(null);
  const save = useMutation({
    mutationFn: () => organisationApi.update(form!),
    onSuccess: (o) => {
      queryClient.setQueryData(['organisation'], o);
      void refresh();
      notify('Organisation updated');
      setForm(null);
    },
  });
  if (org.isLoading) return <Loading />;
  if (org.error || !org.data) return <ErrorState error={org.error} />;
  const editable = can(user, 'manageOrganisation');
  return (
    <Card
      title="Organisation"
      actions={editable && !form && <Button size="sm" onClick={() => setForm({ name: org.data.name, country: org.data.country, timezone: org.data.timezone })}>Edit</Button>}
    >
      {form ? (
        <div className="form-stack">
          <TextInput label="Name" required value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} maxLength={150} />
          <div className="form-row">
            <TextInput label="Country" required value={form.country} onChange={(e) => setForm({ ...form, country: e.target.value })} />
            <SelectInput
              label="Time zone"
              value={form.timezone}
              onChange={(e) => setForm({ ...form, timezone: e.target.value })}
              options={(COMMON_TIMEZONES.includes(form.timezone) ? COMMON_TIMEZONES : [form.timezone, ...COMMON_TIMEZONES]).map((t) => ({ value: t, label: t }))}
              hint="Used to decide when work is due and overdue."
            />
          </div>
          <InlineError error={save.error} />
          <div className="button-row">
            <Button onClick={() => setForm(null)}>Cancel</Button>
            <Button variant="primary" loading={save.isPending} onClick={() => save.mutate()} disabled={!form.name.trim() || !form.country.trim()}>
              Save
            </Button>
          </div>
        </div>
      ) : (
        <DetailList
          items={[
            { label: 'Name', value: org.data.name },
            { label: 'Country', value: org.data.country },
            { label: 'Time zone', value: org.data.timezone },
            { label: 'Registered', value: formatDateTime(org.data.createdAt) },
          ]}
        />
      )}
    </Card>
  );
}

function ClaudeConnectionCard() {
  const notify = useToast();
  const [token, setToken] = useState<{ token: string; expiresAt: string } | null>(null);
  const [confirmRevoke, setConfirmRevoke] = useState(false);
  const endpoint = `${API_BASE_URL || window.location.origin}/mcp`;
  const issue = useMutation({ mutationFn: authApi.issueMcpToken, onSuccess: (t) => setToken(t) });
  const revoke = useMutation({
    mutationFn: authApi.revokeMcpTokens,
    onSuccess: () => {
      setToken(null);
      setConfirmRevoke(false);
      notify('All Claude connection tokens revoked');
    },
  });
  const command = token ? `claude mcp add --transport http assetproof ${endpoint} --header "Authorization: Bearer ${token.token}"` : '';
  return (
    <Card title="Connect Claude">
      <p>
        Claude can work in AssetProof for you, such as registering equipment, creating schedules, assigning work or reviewing submissions.
        It acts as you, with your role and location permissions, and every change it makes is recorded in the audit history.
      </p>
      <DetailList items={[{ label: 'MCP endpoint', value: <code>{endpoint}</code> }, { label: 'Transport', value: 'Streamable HTTP, Bearer token' }]} />
      {token ? (
        <>
          <div className="alert alert-warning">Copy this token now. It is shown only once and is valid until {formatDateTime(token.expiresAt)}. Treat it like a password.</div>
          <div className="secret-box">
            <code className="wrap">{token.token}</code>
            <Button size="sm" onClick={() => void navigator.clipboard?.writeText(token.token).then(() => notify('Token copied'))}>
              Copy
            </Button>
          </div>
          <p className="hint">Claude Code command:</p>
          <div className="secret-box">
            <code className="wrap">{command}</code>
            <Button size="sm" onClick={() => void navigator.clipboard?.writeText(command).then(() => notify('Command copied'))}>
              Copy
            </Button>
          </div>
        </>
      ) : null}
      <InlineError error={issue.error} />
      <div className="button-row">
        <Button variant="primary" loading={issue.isPending} onClick={() => issue.mutate()}>
          {token ? 'Generate another token' : 'Generate connection token'}
        </Button>
        <Button variant="ghost" onClick={() => setConfirmRevoke(true)}>
          Revoke all tokens
        </Button>
      </div>
      <ConfirmDialog
        open={confirmRevoke}
        title="Revoke Claude access"
        message="Every Claude connection token you have issued stops working immediately. You can generate a new one afterwards."
        confirmLabel="Revoke tokens"
        danger
        loading={revoke.isPending}
        error={revoke.error}
        onConfirm={() => revoke.mutate()}
        onClose={() => setConfirmRevoke(false)}
      />
    </Card>
  );
}

export function SettingsPage() {
  const user = useCurrentUser();
  return (
    <>
      <PageHeader title="Settings" />
      <div className="detail-grid">
        <Card title="Your account" actions={<Link to="/change-password" className="btn btn-secondary btn-sm">Change password</Link>}>
          <DetailList
            items={[
              { label: 'Name', value: user.fullName },
              { label: 'Email', value: user.email },
              { label: 'Role', value: ROLE_LABELS[user.role] },
            ]}
          />
        </Card>
        <OrganisationCard />
        <div className="span-2">
          <ClaudeConnectionCard />
        </div>
      </div>
    </>
  );
}
