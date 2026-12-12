import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { locationApi, type LocationInput } from '../services/api';
import { ApiError } from '../services/http';
import { useCurrentUser } from '../features/auth/AuthContext';
import { useLocations } from '../hooks/useData';
import { Badge, Button, Card, EmptyState, ErrorState, InlineError, Loading, Modal, PageHeader, SelectInput, TextInput } from '../components/ui';
import { useToast } from '../components/Toast';
import { can } from '../utils/permissions';
import { COMMON_TIMEZONES } from '../utils/format';
import type { Location } from '../types/api';

function LocationModal({ location, onClose }: { location?: Location; onClose: () => void }) {
  const user = useCurrentUser();
  const notify = useToast();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<LocationInput>({
    name: location?.name ?? '',
    address: location?.address ?? '',
    city: location?.city ?? '',
    region: location?.region ?? '',
    country: location?.country ?? 'India',
    timezone: location?.timezone ?? '',
    status: location?.status ?? 'ACTIVE',
  });
  const set = (k: keyof LocationInput) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value });
  const mutation = useMutation({
    mutationFn: () => {
      const body: LocationInput = { ...form, name: form.name.trim(), country: form.country.trim(), timezone: form.timezone || undefined };
      return location ? locationApi.update(location.id, body) : locationApi.create(body);
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['locations'] });
      notify(location ? 'Location updated' : 'Location created');
      onClose();
    },
  });
  const errors = mutation.error instanceof ApiError ? mutation.error.fieldErrors() : {};
  return (
    <Modal
      open
      title={location ? `Edit ${location.name}` : 'Add location'}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" loading={mutation.isPending} disabled={!form.name.trim() || !form.country.trim()} onClick={() => mutation.mutate()}>
            {location ? 'Save changes' : 'Create location'}
          </Button>
        </>
      }
    >
      <div className="form-stack">
        <TextInput label="Name" required value={form.name} onChange={set('name')} maxLength={150} error={errors.name} placeholder="e.g. North campus" />
        <TextInput label="Address" value={form.address ?? ''} onChange={set('address')} />
        <div className="form-row">
          <TextInput label="City" value={form.city ?? ''} onChange={set('city')} maxLength={100} />
          <TextInput label="State or region" value={form.region ?? ''} onChange={set('region')} maxLength={100} />
        </div>
        <div className="form-row">
          <TextInput label="Country" required value={form.country} onChange={set('country')} maxLength={100} error={errors.country} />
          <SelectInput
            label="Time zone"
            value={form.timezone ?? ''}
            onChange={set('timezone')}
            placeholder={`Organisation default (${user.organisationTimezone})`}
            options={COMMON_TIMEZONES.map((t) => ({ value: t, label: t }))}
          />
        </div>
        {location && user.role === 'ADMIN' && (
          <SelectInput label="Status" value={form.status ?? 'ACTIVE'} onChange={set('status')} options={[{ value: 'ACTIVE', label: 'Active' }, { value: 'DEACTIVATED', label: 'Deactivated' }]} hint="Deactivated locations cannot receive new assets." />
        )}
        <InlineError error={mutation.error} />
      </div>
    </Modal>
  );
}

/** Locations (FR-003). Admins create and manage all; Managers edit their assigned locations. */
export function LocationsPage() {
  const user = useCurrentUser();
  const locations = useLocations();
  const [editing, setEditing] = useState<Location | 'new' | null>(null);
  return (
    <>
      <PageHeader
        title="Locations"
        subtitle={user.role === 'ADMIN' ? 'Facilities, campuses and branches in your organisation' : 'Locations you are assigned to'}
        actions={
          can(user, 'createLocations') && (
            <Button variant="primary" onClick={() => setEditing('new')}>
              + Add location
            </Button>
          )
        }
      />
      <Card>
        {locations.isLoading ? (
          <Loading />
        ) : locations.error ? (
          <ErrorState error={locations.error} onRetry={() => void locations.refetch()} />
        ) : locations.data && locations.data.length > 0 ? (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th scope="col">Name</th>
                  <th scope="col">Address</th>
                  <th scope="col">Time zone</th>
                  <th scope="col">Status</th>
                  <th scope="col"><span className="sr-only">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                {locations.data.map((l) => (
                  <tr key={l.id}>
                    <td><strong>{l.name}</strong></td>
                    <td className="muted">{[l.address, l.city, l.region, l.country].filter(Boolean).join(', ')}</td>
                    <td>{l.timezone ?? <span className="muted">Organisation default</span>}</td>
                    <td>{l.status === 'ACTIVE' ? <Badge tone="success">Active</Badge> : <Badge tone="muted">Deactivated</Badge>}</td>
                    <td className="row-actions">
                      {can(user, 'editLocations') && (
                        <Button size="sm" variant="ghost" onClick={() => setEditing(l)}>
                          Edit
                        </Button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState
            title="No locations yet"
            message={user.role === 'ADMIN' ? 'Add your first facility. Assets and users are organised by location.' : 'Ask your Admin to assign you to a location.'}
            action={can(user, 'createLocations') ? <Button variant="primary" onClick={() => setEditing('new')}>Add a location</Button> : undefined}
          />
        )}
      </Card>
      {editing && <LocationModal location={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)} />}
    </>
  );
}
